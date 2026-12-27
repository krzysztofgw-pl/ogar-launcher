package com.kgwlabs.ogar.claude

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import java.io.InterruptedIOException
import java.time.Duration
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** The cheapest model. Sorting names is an easy task. */
const val CLAUDE_MODEL = "claude-haiku-5-5"

/** Prices in billionths of a dollar for one token, for prompts of up to 100,000 tokens. */
private const val INPUT_TOKEN_NANOS = 100L
private const val OUTPUT_TOKEN_NANOS = 500L

/** Room for thinking and a plan with several hundred apps. */
private const val MAX_OUTPUT_TOKENS = 16_000L
private val timeout: Duration = Duration.ofMinutes(3)

data class ClaudeRequest(val system: String, val text: String, val schema: Map<String, Any>) {
    /** The most this request can cost. A token is never shorter than one byte. */
    val maxCostNanos: Long
        get() = (system + text + schema).encodeToByteArray().size * INPUT_TOKEN_NANOS + MAX_OUTPUT_TOKENS * OUTPUT_TOKEN_NANOS
}

enum class ClaudeProblem {
    KEY,
    CREDIT,
    /** The user's own monthly limit. */
    LIMIT,
    BUSY,
    OFFLINE,
    /** Broke off after sending, so it may still be charged. */
    TIMEOUT,
    /** Claude answered, but not with a plan. */
    ANSWER,
    OTHER,
}

/** [text] is null when Claude did not finish the answer. The cost counts either way. */
data class ClaudeReply(val text: String?, val costNanos: Long)

class ClaudeException(val problem: ClaudeProblem, cause: Throwable? = null) : Exception(problem.name, cause)

fun interface ClaudeClient {
    /** Throws [ClaudeException]. */
    suspend fun ask(key: String, request: ClaudeRequest): ClaudeReply
}

class ApiClaudeClient(private val baseUrl: String? = null) : ClaudeClient {
    override suspend fun ask(key: String, request: ClaudeRequest): ClaudeReply = runInterruptible(Dispatchers.IO) {
        try {
            send(key, request)
        } catch (e: AnthropicServiceException) {
            throw ClaudeException(problemOf(e), e)
        } catch (e: AnthropicIoException) {
            val isInterrupted = generateSequence<Throwable>(e) { it.cause }.any { it is InterruptedIOException }
            throw ClaudeException(if (isInterrupted) ClaudeProblem.TIMEOUT else ClaudeProblem.OFFLINE, e)
        } catch (e: AnthropicException) {
            throw ClaudeException(ClaudeProblem.OTHER, e)
        }
    }

    private fun send(key: String, request: ClaudeRequest): ClaudeReply {
        val builder = AnthropicOkHttpClient.builder()
            .apiKey(key)
            .timeout(timeout)
            // A repeated request could cost more than what was counted before sending.
            .maxRetries(0)
        if (baseUrl != null) builder.baseUrl(baseUrl)
        val client = builder.build()
        try {
            val schema = JsonOutputFormat.Schema.builder()
            request.schema.forEach { (name, value) -> schema.putAdditionalProperty(name, JsonValue.from(value)) }
            val message = client.messages().create(
                MessageCreateParams.builder()
                    .model(CLAUDE_MODEL)
                    .maxTokens(MAX_OUTPUT_TOKENS)
                    .system(request.system)
                    .addUserMessage(request.text)
                    .outputConfig(
                        OutputConfig.builder()
                            .effort(OutputConfig.Effort.MEDIUM)
                            .format(JsonOutputFormat.builder().schema(schema.build()).build())
                            .build(),
                    )
                    .build(),
            )
            val usage = message.usage()
            val isFinished = message.stopReason().getOrNull() == StopReason.END_TURN
            return ClaudeReply(
                // Thinking can come first, so the answer is the last block of text.
                text = message.content().mapNotNull { it.text().getOrNull()?.text() }.lastOrNull().takeIf { isFinished },
                costNanos = usage.inputTokens() * INPUT_TOKEN_NANOS + usage.outputTokens() * OUTPUT_TOKEN_NANOS,
            )
        } finally {
            client.close()
        }
    }

    private fun problemOf(e: AnthropicServiceException) = when {
        e is UnauthorizedException || e is PermissionDeniedException -> ClaudeProblem.KEY
        // Too little credit comes as an ordinary bad request, recognizable only by its words.
        e.statusCode() == 402 || "credit balance" in e.message.orEmpty() -> ClaudeProblem.CREDIT
        e is RateLimitException || e.statusCode() >= 500 -> ClaudeProblem.BUSY
        else -> ClaudeProblem.OTHER
    }
}
