package com.ahu.ahutong.data.preview

import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.data.network.NetworkSummary
import com.ahu.ahutong.data.network.StatusEndpoint
import com.ahu.ahutong.data.security.SecureBoxStore
import com.ahu.ahutong.personalization.action.AppActionId
import io.sentry.Attachment
import io.sentry.Hint
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.SentryLevel
import io.sentry.protocol.Message
import io.sentry.protocol.SentryId
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal val isBetaBuild = BuildConfig.VERSION_NAME.contains("-beta")

internal data class BetaTrace(
    val requests: List<String> = emptyList(),
    val actions: List<String> = emptyList(),
    val operations: List<String> = emptyList(),
    val requestCount: Long = 0,
    val failedCount: Long = 0,
    val slowestMs: Long = 0,
    val lastUpload: String = "None"
)

/** A new journal on each consent transition keeps pre-consent and previous-account records out of uploads. */
internal class BetaJournal(val upload: Boolean) {
    private val trace = MutableStateFlow(BetaTrace())
    val recent = trace.asStateFlow()
    private val pending = ArrayDeque<String>()

    private val issuePending = MutableStateFlow<Long?>(null)
    private var issueSequence = 0L
    val issues = issuePending.asStateFlow()

    @Synchronized fun network(summary: NetworkSummary) {
        val line = "${Instant.now()} ${summary.method} ${summary.service} ${summary.status ?: "Failed"} ${summary.elapsedMs} ms"
        val previous = trace.value
        val failed = (summary.status ?: 0) !in 100..399
        trace.value = previous.copy(
            requests = (listOf(line) + previous.requests).take(24),
            requestCount = previous.requestCount + 1,
            failedCount = previous.failedCount + if (failed) 1 else 0,
            slowestMs = maxOf(previous.slowestMs, summary.elapsedMs)
        )
        enqueue(line, failed)
    }

    @Synchronized fun action(action: AppActionId) {
        val line = "${Instant.now()} ${action.stableId}"
        trace.value = trace.value.copy(actions = (listOf(line) + trace.value.actions).take(24))
        enqueue(line)
    }

    @Synchronized fun operation(endpoint: StatusEndpoint, error: AhuError?, latencyMs: Long?) {
        val result = when (error) {
            null -> "OK"
            AhuError.Network -> "Network error"
            AhuError.Timeout -> "Timeout"
            is AhuError.Unauthorized -> "Unauthorized"
            is AhuError.ProtocolChanged -> "Protocol changed"
            is AhuError.Server -> "Server error"
            is AhuError.Unknown -> "Unknown error"
        }
        val timing = latencyMs?.let { " ($it ms)" }.orEmpty()
        val line = "${Instant.now()} ${endpoint.name}: $result$timing"
        trace.value = trace.value.copy(operations = (listOf(line) + trace.value.operations).take(24))
        enqueue(line, error != null)
    }

    @Synchronized fun applicationError() {
        enqueue("${Instant.now()} Application error", issue = true)
    }

    @Synchronized fun uploadAttempt(queued: Boolean) {
        val status = if (queued) "Queued" else "Not queued"
        trace.value = trace.value.copy(lastUpload = "$status at ${Instant.now()}")
    }

    private fun enqueue(line: String, issue: Boolean = false) {
        if (!upload) return
        if (pending.size == 64) pending.removeFirst()
        pending.addLast(line)
        if (issue) issuePending.value = ++issueSequence
    }

    @Synchronized fun drain(): String? {
        issuePending.value = null
        if (pending.isEmpty()) return null
        return pending.joinToString("\n").also { pending.clear() }
    }

    @Synchronized fun clear() {
        issuePending.value = null
        trace.value = BetaTrace()
        pending.clear()
    }
}

internal fun uploadOnOpen(today: String, lastDay: String?, send: () -> Boolean, save: (String) -> Unit) {
    if (lastDay != today && send()) save(today)
}

internal object BetaDiagnostics {
    private val active = MutableStateFlow<BetaJournal?>(null)
    val journal = active.asStateFlow()
    private val reset = MutableStateFlow(0L)
    val resetEpoch = reset.asStateFlow()
    private var owner: EarlyAccessIdentity? = null

    @Synchronized fun clearForAccountChange() {
        stop()
        reset.value++
    }

    @Synchronized fun start(identity: EarlyAccessIdentity, upload: Boolean) {
        stop()
        if (identity.subject == null || identity != CurrentEarlyAccessIdentity.current()) return
        owner = identity
        val current = BetaJournal(upload && !BuildConfig.DEBUG)
        active.value = current
        NetworkSummary.listener = current::network
    }

    @Synchronized fun stop() {
        NetworkSummary.listener = null
        active.value?.clear()
        active.value = null
        owner = null
    }

    fun recordAction(action: AppActionId) { active.value?.action(action) }

    fun operation(endpoint: StatusEndpoint, error: AhuError?, latencyMs: Long?) {
        active.value?.operation(endpoint, error, latencyMs)
    }

    fun applicationError() { active.value?.applicationError() }

    suspend fun monitorForeground(identity: EarlyAccessIdentity) {
        val current = active.value ?: return
        if (!current.upload || BuildConfig.DEBUG) return
        val key = "beta_last_open_${identity.subject ?: return}"
        uploadOnOpen(
            today = LocalDate.now().toString(),
            lastDay = SecureBoxStore.get(key),
            send = { flush(identity, current, opened = true) },
            save = { day -> runCatching { SecureBoxStore.put(key, day) } }
        )
        current.issues.collect { pending ->
            if (pending == null) return@collect
            // Combine failures from the network and operation layers of one request.
            delay(1_000)
            flush(identity, current, opened = false)
        }
    }

    private fun flush(identity: EarlyAccessIdentity, current: BetaJournal, opened: Boolean): Boolean {
        if (!Sentry.isEnabled() || !EarlyAccessManager.hasLegalConsent()) return false
        if (identity != CurrentEarlyAccessIdentity.current() || identity.subject != EarlyAccessManager.eligibleUpdateSubject()) return false
        synchronized(this) {
            if (current !== active.value || owner != identity || !EarlyAccessManager.state.value.isConfirmedFor(identity)) return false
            val lines = current.drain()
            val batch = if (opened) {
                listOfNotNull("${Instant.now()} App opened", lines).joinToString("\n")
            } else lines ?: return false
            val queued = runCatching { sendBetaBatch(batch) != SentryId.EMPTY_ID }.getOrDefault(false)
            current.uploadAttempt(queued)
            return queued
        }
    }
}

private fun EarlyAccessState.isConfirmedFor(identity: EarlyAccessIdentity): Boolean =
    subject == identity.subject && joined == true && choice == EarlyAccessChoice.Yes

internal fun sendBetaBatch(batch: String): SentryId {
    val event = SentryEvent().apply {
        message = Message().apply { formatted = "Beta diagnostics" }
        level = SentryLevel.INFO
        setTag("source", "beta_diagnostics")
    }
    val hint = Hint().apply {
        addAttachment(Attachment(batch.toByteArray(Charsets.UTF_8), "beta-diagnostics.txt", "text/plain"))
    }
    return Sentry.captureEvent(event, hint) { it.clear() }
}
