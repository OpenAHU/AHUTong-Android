package com.ahu.ahutong.cli

import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CliRequestSchedulerTest {
    @Test fun threeReadsOverlapAndFourthWaits() = runTest {
        val scheduler = CliRequestScheduler()
        val release = CompletableDeferred<Unit>()
        val starts = mutableListOf<Int>()
        val jobs = (1..4).map { index -> launch {
            scheduler.execute(true) { admission ->
                starts += index
                assertTrue(admission.activeReadsAtStart in 1..3)
                release.await()
            }
        } }
        runCurrent()
        assertEquals(listOf(1, 2, 3), starts)
        release.complete(Unit)
        jobs.forEach { it.join() }
        assertEquals(listOf(1, 2, 3, 4), starts)
    }

    @Test fun writerWaitsForEveryReadAndLaterReadersCannotPassWriter() = runTest {
        val scheduler = CliRequestScheduler()
        val releases = List(3) { CompletableDeferred<Unit>() }
        var runningReads = 0
        val reads = releases.map { release -> launch {
            scheduler.execute(true) { runningReads++; release.await(); runningReads-- }
        } }
        runCurrent()
        val finishWriter = CompletableDeferred<Unit>()
        var writing = false
        val order = mutableListOf<String>()
        val writer = launch { scheduler.execute(false) {
            assertEquals(0, runningReads)
            writing = true
            order += "writer"
            finishWriter.await()
            writing = false
        } }
        val laterRead = launch { scheduler.execute(true) {
            assertFalse(writing)
            order += "later-read"
        } }
        runCurrent()
        releases[0].complete(Unit)
        releases[1].complete(Unit)
        runCurrent()
        assertTrue(order.isEmpty())
        releases[2].complete(Unit)
        runCurrent()
        assertEquals(listOf("writer"), order)
        finishWriter.complete(Unit)
        (reads + writer + laterRead).forEach { it.join() }
        assertEquals(listOf("writer", "later-read"), order)
    }

    @Test fun cancelledWriterReleasesPartiallyAcquiredSlotsAndAdmission() = runTest {
        val scheduler = CliRequestScheduler()
        val heldRead = CompletableDeferred<Unit>()
        val reader = launch { scheduler.execute(true) { heldRead.await() } }
        runCurrent()
        val writer = launch { scheduler.execute(false) { fail("Cancelled writer ran") } }
        runCurrent() // writer acquired two slots and is waiting for the reader's slot
        writer.cancelAndJoin()
        val release = CompletableDeferred<Unit>()
        var newReads = 0
        val jobs = List(2) { launch { scheduler.execute(true) { newReads++; release.await() } } }
        runCurrent()
        assertEquals(2, newReads)
        release.complete(Unit)
        heldRead.complete(Unit)
        (jobs + reader).forEach { it.join() }
        assertEquals("available", scheduler.execute(false) { "available" })
    }

    @Test fun queuedAndRunningTimeoutsAndExceptionsDoNotLeakSlots() = runTest {
        val scheduler = CliRequestScheduler()
        val finishWriter = CompletableDeferred<Unit>()
        val writer = launch { scheduler.execute(false) { finishWriter.await() } }
        runCurrent()
        assertNull(withTimeoutOrNull(20) { scheduler.execute(true) { "must not run" } })
        finishWriter.complete(Unit)
        writer.join()
        assertNull(withTimeoutOrNull(20) { scheduler.execute(false) { CompletableDeferred<Unit>().await() } })
        try { scheduler.execute(false) { error("Synthetic failure") }; fail("Expected exception") }
        catch (_: IllegalStateException) { }
        val release = CompletableDeferred<Unit>()
        var reads = 0
        val jobs = List(3) { launch { scheduler.execute(true) { reads++; release.await() } } }
        runCurrent()
        assertEquals(3, reads)
        release.complete(Unit)
        jobs.forEach { it.join() }
    }

    @Test fun cancellationDoesNotReleaseSlotsUntilUncancellableWorkFinishes() = runTest {
        val scheduler = CliRequestScheduler()
        val finish = CompletableDeferred<Unit>()
        val reader = launch { scheduler.execute(true) { withContext(NonCancellable) { finish.await() } } }
        runCurrent()
        reader.cancel()
        var writerRan = false
        val writer = launch { scheduler.execute(false) { writerRan = true } }
        runCurrent()
        assertFalse(writerRan)
        finish.complete(Unit)
        reader.join()
        writer.join()
        assertTrue(writerRan)
    }

    @Test fun unknownMailFileIdentityAndPrepareRequestsAreExclusive() {
        val allowed = CliConcurrencyPolicy.commands()
        assertEquals(12, allowed.size)
        allowed.forEach { name -> assertTrue(CliConcurrencyPolicy.allows(
            JsonParser.parseString("""{"version":1,"command":"$name","arguments":{}}""").asJsonObject)) }
        listOf("get_mail", "mail-folders", "mail-detail", "mail-draft-send", "resources", "get_notices",
            "get_evaluation_tasks", "file-upload", "file-info", "file-close", "calendar-export", "payment-qr",
            "login", "logout", "account-forget", "setting-set", "ask", "catalog", "future-read-tool",
            "diagnose_schedule", "diagnose_notices", "diagnose_electricity").forEach { name ->
            assertFalse(name, CliConcurrencyPolicy.allows(JsonParser.parseString(
                """{"version":1,"command":"$name","arguments":{}}""").asJsonObject))
        }
        listOf(""""phase":"prepare"""", """"confirmation":"ticket"""", """"secret":"value"""", """"unknown":true""").forEach { extra ->
            assertFalse(CliConcurrencyPolicy.allows(JsonParser.parseString(
                """{"version":1,"command":"status","arguments":{},$extra}""").asJsonObject))
        }
        listOf("""{"version":1,"command":1}""", """{"version":2,"command":"status"}""",
            """{"version":1,"command":"status","arguments":[]}""").forEach {
            assertFalse(CliConcurrencyPolicy.allows(JsonParser.parseString(it).asJsonObject))
        }
    }

    @Test fun renewalCanCompleteInsideReadAndCliIdentityChangeWaitsForAllReads() = runTest {
        val scheduler = CliRequestScheduler()
        SessionRefreshCoordinator.onAuthenticated()
        val identity = SessionRefreshCoordinator.currentIdentityGeneration()
        val generation = SessionRefreshCoordinator.currentGeneration()
        val renewalStarted = CompletableDeferred<Unit>()
        val releaseRenewal = CompletableDeferred<Unit>()
        var renewals = 0
        val reads = List(3) { async {
            scheduler.execute(true) {
                assertTrue(SessionRefreshCoordinator.refreshIfNeeded(generation) {
                    renewals++
                    renewalStarted.complete(Unit)
                    releaseRenewal.await()
                    SessionRefreshCoordinator.RefreshOutcome.SUCCESS
                })
                assertEquals(identity, SessionRefreshCoordinator.currentIdentityGeneration())
            }
        } }
        renewalStarted.await()
        val approvals = CliApprovals()
        val ticket = approvals.prepare("write", identity)
        var changed = false
        val identityChange = launch { scheduler.execute(false) {
            SessionRefreshCoordinator.onSignedOut()
            changed = true
        } }
        runCurrent()
        assertFalse(changed)
        releaseRenewal.complete(Unit)
        reads.awaitAll()
        identityChange.join()
        assertEquals(1, renewals)
        assertTrue(changed)
        assertFalse(approvals.consume(ticket, "write", SessionRefreshCoordinator.currentIdentityGeneration()))
        SessionRefreshCoordinator.onAuthenticated()
    }
}
