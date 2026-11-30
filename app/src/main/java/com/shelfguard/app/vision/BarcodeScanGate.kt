package com.shelfguard.app.vision

/**
 * Thread-safe gate for barcode scan deduplication.
 * Enforces zero cooldown across different barcodes while suppressing duplicate triggers
 * for the exact same barcode within [sameBarcodeCooldownMs].
 */
class BarcodeScanGate(
    private val sameBarcodeCooldownMs: Long = 500L
) {
    private var locked: Boolean = false
    private var lastBarcode: String? = null
    private var lastScanTimeMs: Long = 0L

    @Synchronized
    fun tryAcquire(rawBarcode: String?, nowMs: Long = System.currentTimeMillis()): String? {
        val normalized = rawBarcode?.trim()
        if (normalized.isNullOrEmpty() || locked) {
            return null
        }
        if (normalized == lastBarcode && (nowMs - lastScanTimeMs) < sameBarcodeCooldownMs) {
            return null
        }
        locked = true
        lastBarcode = normalized
        lastScanTimeMs = nowMs
        return normalized
    }

    @Synchronized
    fun unlock() {
        locked = false
    }

    @Synchronized
    fun resetAll() {
        locked = false
        lastBarcode = null
        lastScanTimeMs = 0L
    }

    @Synchronized
    fun isLocked(): Boolean = locked
}
