package com.shelfguard.app.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class SafeCameraExecutorTest {

    @Test
    fun `executes command normally before shutdown`() {
        val executor = SafeCameraExecutor()
        val latch = CountDownLatch(1)
        val callerThread = Thread.currentThread().id
        val executedOnWorker = AtomicBoolean(false)

        executor.execute {
            executedOnWorker.set(Thread.currentThread().id != callerThread)
            latch.countDown()
        }

        assertTrue(latch.await(2, TimeUnit.SECONDS))
        assertTrue(executedOnWorker.get())
        executor.shutdown()
        assertTrue(executor.isShutdown())
    }

    @Test
    fun `runs fallback inline without throwing RejectedExecutionException after shutdown`() {
        val executor = SafeCameraExecutor()
        executor.shutdown()
        assertTrue(executor.isShutdown())

        val cleanupRan = AtomicBoolean(false)
        // Must never throw RejectedExecutionException and must execute cleanup logic
        executor.execute {
            cleanupRan.set(true)
        }
        assertTrue(cleanupRan.get())
    }

    @Test
    fun `swallows throwables inside fallback cleanup after shutdown`() {
        val executor = SafeCameraExecutor()
        executor.shutdown()

        var reached = false
        executor.execute {
            reached = true
            throw IllegalStateException("simulated cleanup error")
        }
        assertTrue(reached)
        assertFalse(!executor.isShutdown())
    }
}
