package com.kgwlabs.ogar.claude

import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.Folder
import com.kgwlabs.ogar.drawer.FolderContents
import com.kgwlabs.ogar.drawer.JsonStore
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.YearMonth
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClaudeTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val apps = listOf("Kurier A", "Kurier B", "Paczkomat", "Kropki", "Szachy", "Łamigłówki", "Bank")
        .mapIndexed { index, label -> AppEntry("test.app$index", "Main", label) }
    private val folders = listOf(FolderContents(Folder("p", "Paczki"), listOf(AppEntry("test.poczta", "Main", "Poczta"))))
    private val plan = """{"folders":[{"name":"paczki","apps":[1,2,99]},{"name":"Gry","apps":[4,5,6,1]},{"name":"Banki","apps":[7]}]}"""
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val store by lazy { JsonStore(File(directory.root, "claude.json"), ClaudeRecord.serializer(), ClaudeRecord()) }

    private fun task(excluded: Set<String> = emptySet()) = SortingTask(apps, folders, excluded, "Polish", isFromScratch = false)

    @Test
    fun `answer becomes a plan without made-up, repeated and lonely apps`() {
        val result = readFolderPlan(plan, apps, folders)!!
        assertEquals(listOf("Gry" to null, "Paczki" to "p"), result.map { it.name to it.folderId })
        assertEquals(listOf("Kropki", "Łamigłówki", "Szachy"), result[0].apps.map { it.label })
        assertEquals(listOf("Kurier A", "Kurier B"), result[1].apps.map { it.label })
        assertNull(readFolderPlan("Sorry", apps, folders))
    }

    @Test
    fun `apps held back are not sent, also as examples in folders`() {
        val request = task(excluded = setOf("0:test.poczta")).request
        assertFalse("Poczta" in request.text)
        assertTrue("- Paczki" in request.text)
        assertTrue("7. Bank (test.app6)" in request.text)
    }

    @Test
    fun `key is encrypted in its file`() {
        val file = File(directory.root, "key")
        val vault = KeyVault(file) { secret }
        assertNull(vault.read())
        vault.write("sk-ant-test")
        assertEquals("sk-ant-test", vault.read())
        assertFalse("sk-ant" in file.readBytes().decodeToString())
        assertNull(KeyVault(file) { KeyGenerator.getInstance("AES").generateKey() }.read())
        vault.delete()
        assertNull(vault.read())
    }

    private fun assistant(scope: CoroutineScope, client: ClaudeClient) = ClaudeAssistant(
        scope = scope,
        vault = KeyVault(File(directory.root, "key")) { secret }.apply { write("sk-ant-test") },
        store = store,
        client = client,
        month = { YearMonth.of(2027, 1) },
    )

    private fun result(client: ClaudeClient): ClaudeState = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val assistant = assistant(scope, client)
        assistant.sort(task(excluded = setOf("0:test.poczta")))
        withTimeout(10_000) { assistant.state.first { it.work is ClaudeWork.Failed || it.work is ClaudeWork.Ready } }
    }

    @Test
    fun `cost and sent text are recorded`() {
        val state = result { _, _ -> ClaudeReply(plan, 700_000) }
        assertEquals(2, (state.work as ClaudeWork.Ready).plan.suggestions.size)
        val record = store.read()
        assertEquals(700_000, record.spentIn(YearMonth.of(2027, 1)))
        assertEquals(0, record.spentIn(YearMonth.of(2027, 2)))
        assertEquals(setOf("0:test.poczta"), record.excluded)
        assertTrue(record.log.single().isAnswered)
        assertTrue(task(setOf("0:test.poczta")).request.text in record.log.single().text)
    }

    @Test
    fun `nothing is sent above the limit`() {
        store.write(ClaudeRecord(limitDollars = 1, month = "2027-01", spentNanos = NANOS_IN_DOLLAR - 1))
        val state = result { _, _ -> error("Sent") }
        assertEquals(ClaudeWork.Failed(ClaudeProblem.LIMIT), state.work)
        assertEquals(NANOS_IN_DOLLAR - 1, state.spentNanos)
        assertTrue(state.record.log.isEmpty())
    }

    @Test
    fun `only a request that may be charged counts after a failure`() {
        assertEquals(0, result { _, _ -> throw ClaudeException(ClaudeProblem.OFFLINE) }.spentNanos)
        val state = result { _, _ -> throw ClaudeException(ClaudeProblem.TIMEOUT) }
        assertEquals(task(setOf("0:test.poczta")).request.maxCostNanos, state.spentNanos)
    }

    @Test
    fun `cancelled request leaves no plan and stays counted`() = runBlocking {
        val sent = CompletableDeferred<Unit>()
        val assistant = assistant(CoroutineScope(Dispatchers.Default)) { _, _ ->
            sent.complete(Unit)
            awaitCancellation()
        }
        assistant.sort(task())
        withTimeout(10_000) { sent.await() }
        assistant.reset()
        assertEquals(ClaudeWork.None, assistant.state.value.work)
        assertEquals(task().request.maxCostNanos, assistant.state.value.spentNanos)
    }

    /** Runs the real library against a local server that pretends to be the API. */
    private fun ask(status: Int, response: String): Pair<Result<ClaudeReply>, String> {
        var received = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { exchange ->
            received = exchange.requestHeaders.getFirst("authorization") + "\n" + exchange.requestBody.readBytes().decodeToString()
            exchange.responseHeaders.add("content-type", "application/json")
            val bytes = response.encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val client = ApiClaudeClient("http://127.0.0.1:${server.address.port}")
            return runBlocking { runCatching { client.ask("sk-ant-test", task().request) } } to received
        } finally {
            server.stop(0)
        }
    }

    private fun message(stopReason: String) = """
        {"id":"msg_1","type":"message","role":"assistant","model":"claude-haiku-5-5","stop_reason":"$stopReason","stop_sequence":null,
        "content":[{"type":"thinking","thinking":"","signature":"x"},{"type":"text","text":"{\"folders\":[]}","citations":null}],
        "usage":{"input_tokens":1000,"output_tokens":200}}
    """.trimIndent()

    private fun problem(status: Int, type: String, text: String = "No"): ClaudeProblem {
        val body = """{"type":"error","error":{"type":"$type","message":"$text"}}"""
        return (ask(status, body).first.exceptionOrNull() as ClaudeException).problem
    }

    @Test
    fun `request has the key, the model and the schema of the answer`() {
        val (reply, received) = ask(200, message("end_turn"))
        assertEquals(ClaudeReply("""{"folders":[]}""", 200_000), reply.getOrThrow())
        assertEquals("Bearer sk-ant-test", received.substringBefore('\n'))
        val body = Json.parseToJsonElement(received.substringAfter('\n')).jsonObject
        assertEquals("claude-haiku-5-5", body.getValue("model").jsonPrimitive.content)
        assertEquals(1, body.getValue("messages").jsonArray.size)
        val format = body.getValue("output_config").jsonObject.getValue("format").jsonObject
        assertEquals("json_schema", format.getValue("type").jsonPrimitive.content)
        assertEquals("object", format.getValue("schema").jsonObject.getValue("type").jsonPrimitive.content)
    }

    @Test
    fun `unfinished answer still costs`() {
        assertEquals(ClaudeReply(null, 200_000), ask(200, message("max_tokens")).first.getOrThrow())
        assertEquals(ClaudeReply(null, 200_000), ask(200, message("refusal")).first.getOrThrow())
    }

    @Test
    fun `errors say what the user can do`() {
        assertEquals(ClaudeProblem.KEY, problem(401, "authentication_error"))
        assertEquals(ClaudeProblem.CREDIT, problem(400, "invalid_request_error", "Your credit balance is too low"))
        assertEquals(ClaudeProblem.BUSY, problem(429, "rate_limit_error"))
        assertEquals(ClaudeProblem.BUSY, problem(529, "overloaded_error"))
        assertEquals(ClaudeProblem.OTHER, problem(400, "invalid_request_error"))
        val offline = runBlocking { runCatching { ApiClaudeClient("http://127.0.0.1:1").ask("sk-ant-test", task().request) } }
        assertEquals(ClaudeProblem.OFFLINE, (offline.exceptionOrNull() as ClaudeException).problem)
    }
}
