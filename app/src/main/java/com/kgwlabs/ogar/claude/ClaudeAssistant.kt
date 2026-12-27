package com.kgwlabs.ogar.claude

import android.util.Log
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.FolderContents
import com.kgwlabs.ogar.drawer.FolderSuggestion
import com.kgwlabs.ogar.drawer.JsonStore
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

const val NANOS_IN_DOLLAR = 1_000_000_000L
private const val MAX_LOG_ENTRIES = 20

/** One line of the log. [text] is everything that was sent, word for word. */
@Serializable
data class SentRequest(
    val timeMillis: Long,
    val appCount: Int,
    val text: String,
    /** The highest possible cost until Claude's answer tells the real one. */
    val costNanos: Long,
    val isAnswered: Boolean = false,
)

@Serializable
data class ClaudeRecord(
    val limitDollars: Int = LIMIT_DOLLARS.last,
    /** The month of [spentNanos], such as `2027-01`. */
    val month: String = "",
    val spentNanos: Long = 0,
    /** Package keys of apps that the user does not want to be sent. */
    val excluded: Set<String> = emptySet(),
    /** The user agreed once to what goes with every command. */
    val areCommandsAllowed: Boolean = false,
    /** Calendars that Claude may see when a command needs them. */
    val calendarIds: Set<Long> = emptySet(),
    /** Newest first. */
    val log: List<SentRequest> = emptyList(),
) {
    fun spentIn(month: YearMonth): Long = if (this.month == month.toString()) spentNanos else 0

    fun withSpent(month: YearMonth, change: Long) =
        copy(month = month.toString(), spentNanos = (spentIn(month) + change).coerceAtLeast(0))

    companion object {
        /** Up to the price of a monthly Claude Pro plan. */
        val LIMIT_DOLLARS = 1..20
    }
}

/** A plan waiting for the user's decision. */
data class ClaudePlan(val suggestions: List<FolderSuggestion>, val isFromScratch: Boolean)

sealed interface ClaudeWork {
    data object None : ClaudeWork
    data object Asking : ClaudeWork
    data class Failed(val problem: ClaudeProblem) : ClaudeWork
    data class Ready(val plan: ClaudePlan) : ClaudeWork
}

sealed interface CommandWork {
    data object None : CommandWork
    data object Asking : CommandWork
    data class Failed(val problem: ClaudeProblem) : CommandWork
    data class Answered(val answer: CommandAnswer) : CommandWork
}

data class ClaudeState(
    val hasKey: Boolean = false,
    val record: ClaudeRecord = ClaudeRecord(),
    val spentNanos: Long = 0,
    val work: ClaudeWork = ClaudeWork.None,
    val command: CommandWork = CommandWork.None,
    val calendars: List<CalendarInfo> = emptyList(),
)

/** What to sort and what the user agreed to send. */
data class SortingTask(
    val apps: List<AppEntry>,
    val folders: List<FolderContents>,
    val excluded: Set<String>,
    val language: String,
    val isFromScratch: Boolean,
) {
    val request: ClaudeRequest by lazy(LazyThreadSafetyMode.PUBLICATION) { folderRequest(apps, folders, excluded, language) }
}

interface ClaudeActions {
    fun setKey(key: String)
    fun deleteKey()
    fun setLimit(dollars: Int)
    fun clearLog()
    /** Sends the task at once, so it must come from a button that says what will be sent. */
    fun sort(task: SortingTask)
    /** Drops the plan, the error or the unfinished request. */
    fun reset()
    fun allowCommands(areAllowed: Boolean)
    /** Sends the command at once. */
    fun ask(command: Command)
    fun resetCommand()
    fun findCalendars()
    fun showCalendar(id: Long, isVisible: Boolean)
}

/** Guards the key, the spending limit and the log of everything sent to Claude. */
class ClaudeAssistant(
    private val scope: CoroutineScope,
    private val vault: KeyVault,
    private val store: JsonStore<ClaudeRecord>,
    private val calendar: CalendarSource? = null,
    private val client: ClaudeClient = ApiClaudeClient(),
    private val now: () -> Long = System::currentTimeMillis,
    private val month: () -> YearMonth = YearMonth::now,
) : ClaudeActions {
    private val lock = Mutex()
    private var record = ClaudeRecord()
    private var work: Job? = null
    private var commandWork: Job? = null

    private val mutableState = MutableStateFlow(ClaudeState())
    val state: StateFlow<ClaudeState> = mutableState.asStateFlow()

    private val stored: Job = scope.launch {
        val hasKey = withContext(Dispatchers.IO) {
            record = store.read()
            vault.read() != null
        }
        mutableState.update { it.copy(hasKey = hasKey, record = record, spentNanos = record.spentIn(month())) }
    }

    override fun setKey(key: String) {
        scope.launch {
            val isSaved = withContext(Dispatchers.IO) {
                try {
                    vault.write(key.trim())
                    true
                } catch (e: IOException) {
                    Log.w("Ogar", "Cannot save the API key", e)
                    false
                } catch (e: GeneralSecurityException) {
                    Log.w("Ogar", "Cannot save the API key", e)
                    false
                }
            }
            mutableState.update { it.copy(hasKey = isSaved) }
        }
    }

    override fun deleteKey() {
        reset()
        resetCommand()
        scope.launch {
            withContext(Dispatchers.IO) { vault.delete() }
            mutableState.update { it.copy(hasKey = false) }
        }
    }

    override fun setLimit(dollars: Int) {
        scope.launch { save { it.copy(limitDollars = dollars.coerceIn(ClaudeRecord.LIMIT_DOLLARS)) } }
    }

    override fun clearLog() {
        scope.launch { save { it.copy(log = emptyList()) } }
    }

    override fun reset() {
        work?.cancel()
        mutableState.update { it.copy(work = ClaudeWork.None) }
    }

    override fun sort(task: SortingTask) {
        if (task.apps.isEmpty() || state.value.work == ClaudeWork.Asking) return
        mutableState.update { it.copy(work = ClaudeWork.Asking) }
        work = scope.launch {
            val result = try {
                ClaudeWork.Ready(ClaudePlan(askForPlan(task), task.isFromScratch))
            } catch (e: ClaudeException) {
                // After a cancelled request nobody waits for the error.
                ensureActive()
                Log.w("Ogar", "Claude did not sort the apps", e)
                ClaudeWork.Failed(e.problem)
            }
            mutableState.update { it.copy(work = result) }
        }
    }

    override fun allowCommands(areAllowed: Boolean) {
        scope.launch { save { it.copy(areCommandsAllowed = areAllowed) } }
    }

    override fun resetCommand() {
        commandWork?.cancel()
        mutableState.update { it.copy(command = CommandWork.None) }
    }

    override fun ask(command: Command) {
        if (state.value.command == CommandWork.Asking) return
        mutableState.update { it.copy(command = CommandWork.Asking) }
        commandWork = scope.launch {
            val result = try {
                CommandWork.Answered(answerTo(command))
            } catch (e: ClaudeException) {
                ensureActive()
                Log.w("Ogar", "Claude did not take the command", e)
                CommandWork.Failed(e.problem)
            }
            mutableState.update { it.copy(command = result) }
        }
    }

    private suspend fun answerTo(command: Command): CommandAnswer {
        val text = send(command.request, command.apps.size) { it }
        val answer = readCommandAnswer(text, command) ?: throw ClaudeException(ClaudeProblem.ANSWER)
        val days = answer.needsCalendar ?: return answer
        val events = calendar?.events(record.calendarIds, days.first, days.last).orEmpty()
        return answerTo(command.copy(calendar = CalendarPart(days, events)))
    }

    override fun findCalendars() {
        scope.launch {
            val calendars = calendar?.calendars().orEmpty()
            mutableState.update { it.copy(calendars = calendars) }
        }
    }

    override fun showCalendar(id: Long, isVisible: Boolean) {
        scope.launch { save { it.copy(calendarIds = if (isVisible) it.calendarIds + id else it.calendarIds - id) } }
    }

    private suspend fun askForPlan(task: SortingTask): List<FolderSuggestion> {
        val text = send(task.request, task.apps.size) { it.copy(excluded = task.excluded) }
        return readFolderPlan(text, task.apps, task.folders) ?: throw ClaudeException(ClaudeProblem.ANSWER)
    }

    /** [change] is saved together with the entry in the log. */
    private suspend fun send(request: ClaudeRequest, appCount: Int, change: (ClaudeRecord) -> ClaudeRecord): String {
        stored.join()
        val key = withContext(Dispatchers.IO) { vault.read() } ?: throw ClaudeException(ClaudeProblem.KEY)
        // The highest cost is counted first. It stays if the request breaks off and may still be charged.
        val entry = SentRequest(now(), appCount, request.system + "\n\n" + request.text, request.maxCostNanos)
        var isWithinLimit = false
        val isSaved = save {
            isWithinLimit = it.spentIn(month()) + entry.costNanos <= it.limitDollars * NANOS_IN_DOLLAR
            if (!isWithinLimit) return@save it
            change(it).withSpent(month(), entry.costNanos)
                .copy(log = (listOf(entry) + it.log).take(MAX_LOG_ENTRIES))
        }
        if (!isWithinLimit) throw ClaudeException(ClaudeProblem.LIMIT)
        // What cannot be counted and logged is not sent.
        if (!isSaved) throw ClaudeException(ClaudeProblem.OTHER)

        val reply = try {
            client.ask(key, request)
        } catch (e: ClaudeException) {
            if (e.problem != ClaudeProblem.TIMEOUT) settle(entry, entry.copy(costNanos = 0))
            throw e
        }
        settle(entry, entry.copy(costNanos = reply.costNanos, isAnswered = true))
        return reply.text ?: throw ClaudeException(ClaudeProblem.ANSWER)
    }

    private suspend fun settle(entry: SentRequest, settled: SentRequest) {
        save { record ->
            record.withSpent(month(), settled.costNanos - entry.costNanos)
                .copy(log = record.log.map { if (it == entry) settled else it })
        }
    }

    /** Returns false when the change could not be written to the phone. */
    private suspend fun save(change: (ClaudeRecord) -> ClaudeRecord): Boolean {
        stored.join()
        return lock.withLock {
            record = change(record)
            mutableState.update { it.copy(record = record, spentNanos = record.spentIn(month())) }
            withContext(Dispatchers.IO) {
                try {
                    store.write(record)
                    true
                } catch (e: IOException) {
                    Log.w("Ogar", "Cannot save the Claude settings", e)
                    false
                }
            }
        }
    }
}
