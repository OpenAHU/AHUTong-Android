package com.ahu.ahutong.feedback

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.data.network.StatusEndpoint
import com.ahu.ahutong.data.preview.BetaJournal
import com.ahu.ahutong.data.preview.sendBetaBatch
import com.ahu.ahutong.data.preview.uploadOnOpen
import com.ahu.ahutong.personalization.action.AppActionId
import io.sentry.Attachment
import io.sentry.Hint
import io.sentry.Sentry
import io.sentry.SentryEnvelope
import io.sentry.SentryItemType
import io.sentry.SentryOptions
import io.sentry.transport.ITransport
import io.sentry.transport.RateLimiter
import com.google.gson.JsonParser
import java.util.Collections
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Exercises the pinned Android SDK's Java core and actual feedback envelope, without a network. */
class SentryFeedbackTransportTest {
    private val envelopes = Collections.synchronizedList(mutableListOf<SentryEnvelope>())
    @Before fun setup() {
        Sentry.init(SentryOptions().apply {
            dsn = "https://public@example.invalid/1"
            isEnableUncaughtExceptionHandler = false
            isEnableShutdownHook = false
            isSendClientReports = false
            setTransportFactory { _, _ -> object : ITransport {
                override fun send(envelope: SentryEnvelope, hint: Hint) { envelopes.add(envelope) }
                override fun flush(timeoutMillis: Long) = Unit
                override fun close() = Unit
                override fun close(isRestarting: Boolean) = Unit
                override fun getRateLimiter(): RateLimiter? = null
                override fun isHealthy() = true
            } }
        })
    }
    @After fun close() { Sentry.close() }

    @Test fun dailyOpenRetriesUntilQueuedAndResetsOnNextLocalDay() {
        var saved: String? = null
        var attempts = 0
        fun open(day: String, queued: Boolean) {
            uploadOnOpen(day, saved, send = {
                attempts++
                queued
            }, save = { saved = it })
        }
        open("2026-12-31", false)
        assertNull(saved)
        open("2026-12-31", true)
        open("2026-12-31", true)
        assertEquals(2, attempts)
        open("2027-01-01", true)
        assertEquals(3, attempts)
        assertEquals("2027-01-01", saved)
    }

    @Test fun onlyIssuesTriggerExtraBatchesAndLocalModeNeverQueues() {
        val journal = BetaJournal(upload = true)
        journal.action(AppActionId.OPEN_SETTINGS)
        journal.operation(StatusEndpoint.AHU_ADWMH, null, 10)
        assertNull(journal.issues.value)
        journal.operation(StatusEndpoint.AHU_ADWMH, AhuError.Timeout, 100)
        assertNotNull(journal.issues.value)
        assertTrue(checkNotNull(journal.drain()).contains("Timeout"))
        assertNull(journal.issues.value)
        journal.applicationError()
        assertNotNull(journal.issues.value)
        journal.clear()
        assertNull(journal.issues.value)
        assertNull(journal.drain())
        val local = BetaJournal(upload = false)
        local.applicationError()
        local.operation(StatusEndpoint.AHU_ADWMH, AhuError.Network, null)
        assertNull(local.issues.value)
        assertNull(local.drain())
    }

    @Test fun automaticServiceResultsNeverIncludeErrorDetails() {
        val journal = BetaJournal(upload = true)
        journal.operation(StatusEndpoint.AHU_ADWMH, AhuError.ProtocolChanged("private-user-data"), 100)
        val summary = checkNotNull(journal.drain())
        assertTrue(summary.contains("AHU_ADWMH: Protocol changed (100 ms)"))
        assertFalse(summary.contains("private-user-data"))
        assertEquals(summary, journal.recent.value.operations.single())
    }

    @Test fun betaBatchesAreBoundedIsolatedAndNeverReplayLocalHistory() {
        val local = BetaJournal(upload = false)
        local.action(AppActionId.OPEN_SETTINGS)
        assertNull(local.drain())
        local.clear()
        assertTrue(local.recent.value.actions.isEmpty())
        val enrolled = BetaJournal(upload = true)
        repeat(80) { enrolled.action(AppActionId.VIEW_SCHEDULE) }
        assertEquals(24, enrolled.recent.value.actions.size)
        val batch = checkNotNull(enrolled.drain())
        assertEquals(64, batch.lines().size)
        assertNull(enrolled.drain())
        Sentry.configureScope {
            it.addAttachment(Attachment("private body".toByteArray(), "network.txt"))
            it.setTag("dau_id", "private-account")
        }
        Sentry.addBreadcrumb("private-url")
        val id = sendBetaBatch(batch)
        val event = envelopes.single { it.header.eventId == id }
        val attachment = event.items.single { it.header.type == SentryItemType.Attachment }
        assertEquals("beta-diagnostics.txt", attachment.header.fileName)
        assertEquals(batch, attachment.data.toString(Charsets.UTF_8))
        val serialized = event.items.joinToString { it.data.toString(Charsets.UTF_8) }
        assertFalse(serialized.contains("private-"))
        assertFalse(serialized.contains("OPEN_SETTINGS"))
    }

    @Test fun feedbackAssociatesExactEventAndAttachmentsDoNotLeakToOtherEvents() {
        Sentry.configureScope { it.addAttachment(Attachment("global secret".toByteArray(), "global.txt")) }
        val transport = SentryFeedbackTransport()
        val errorId = transport.captureError("parser failed password=synthetic-password")!!
        val feedbackId = transport.captureFeedback("无法打开页面", errorId,
            listOf(FeedbackAttachment("runtime.txt", "safe runtime")))!!
        val feedbackEnvelope = envelopes.single { it.header.eventId.toString() == feedbackId }
        val serialized = feedbackEnvelope.items.first { it.header.type != SentryItemType.Attachment }.data.toString(Charsets.UTF_8)
        val json = JsonParser.parseString(serialized).asJsonObject
        assertEquals(errorId, json["contexts"].asJsonObject["feedback"].asJsonObject["associated_event_id"].asString)
        assertEquals(listOf("runtime.txt"), feedbackEnvelope.items.filter { it.header.type == SentryItemType.Attachment }.map { it.header.fileName })
        val errorEnvelope = envelopes.single { it.header.eventId.toString() == errorId }
        assertFalse(errorEnvelope.items.any { it.header.type == SentryItemType.Attachment })
        assertFalse(errorEnvelope.items.joinToString { it.data.toString(Charsets.UTF_8) }.contains("synthetic-password"))
        val unrelatedId = Sentry.captureMessage("unrelated event")
        val unrelated = envelopes.single { it.header.eventId == unrelatedId }
        assertEquals(listOf("global.txt"), unrelated.items.filter { it.header.type == SentryItemType.Attachment }.map { it.header.fileName })
    }
}
