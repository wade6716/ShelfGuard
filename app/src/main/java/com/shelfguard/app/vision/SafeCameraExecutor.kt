package com.shelfguard.app.vision

import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-thread camera analysis executor that gracefully executes cleanup callbacks
 * inline on the caller thread if shutdown has already occurred, preventing
 * RejectedExecutionException crashes during tab switches or dialog dismissals.
 */
class SafeCameraExecutor(
    private val delegate: ExecutorService = Executors.newSingleThreadExecutor()
) : Executor {

    private val isShutDown = AtomicBoolean(false)

    override fun execute(command: Runnable) {
        if (isShutDown.get() || delegate.isShutdown) {
            runFallbackSafely(command)
            return
        }
        try {
            delegate.execute(command)
        } catch (_: RejectedExecutionException) {
            runFallbackSafely(command)
        }
    }

    fun shutdown() {
        isShutDown.set(true)
        try {
            delegate.shutdown()
        } catch (_: Throwable) {
        }
    }

    fun isShutdown(): Boolean = isShutDown.get() || delegate.isShutdown

    private fun runFallbackSafely(command: Runnable) {
        try {
            command.run()
        } catch (_: Throwable) {
        }
    }
}
