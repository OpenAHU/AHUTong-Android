package com.ahu.ahutong.cli

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock

/** FIFO admission: a read owns one slot, an exclusive request drains all three.
 *
 * Hold admission while acquiring slots so later reads cannot starve an already
 * queued writer. Never hold session refresh locks here: reads may need them for
 * renewal. Slots cover dispatch AND response encoding, including blocking IO.
 */
internal class CliRequestScheduler {
    private val admission = Mutex()
    private val slots = Semaphore(READ_LIMIT)
    private val activeReads = AtomicInteger()

    internal data class Admission(
        val parallelRead: Boolean,
        val activeReadsAtStart: Int,
        val startedAtNanos: Long
    )

    suspend fun <T> execute(parallelRead: Boolean, action: suspend (Admission) -> T): T {
        var acquired = 0
        var countedRead = false
        try {
            admission.withLock {
                repeat(if (parallelRead) 1 else READ_LIMIT) {
                    slots.acquire()
                    acquired++
                }
            }
            val readers = if (parallelRead) activeReads.incrementAndGet() else 0
            countedRead = parallelRead
            return action(Admission(parallelRead, readers, System.nanoTime()))
        } finally {
            if (countedRead) activeReads.decrementAndGet()
            // Includes partial acquisition by a cancelled/timed-out exclusive request.
            repeat(acquired) { slots.release() }
        }
    }

    companion object {
        const val READ_LIMIT = 3
    }
}
