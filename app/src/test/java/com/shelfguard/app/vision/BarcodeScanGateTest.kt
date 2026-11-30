package com.shelfguard.app.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeScanGateTest {

    @Test
    fun `allows different barcode immediately after unlock with zero cross-barcode cooldown`() {
        val gate = BarcodeScanGate(sameBarcodeCooldownMs = 500L)

        assertEquals("6901234567890", gate.tryAcquire("6901234567890", nowMs = 1000L))
        assertTrue(gate.isLocked())

        // While locked, nothing is acquired
        assertNull(gate.tryAcquire("6909999999999", nowMs = 1010L))

        gate.unlock()
        assertFalse(gate.isLocked())

        // Different barcode 1ms later succeeds immediately
        assertEquals("6909999999999", gate.tryAcquire("6909999999999", nowMs = 1011L))
    }

    @Test
    fun `suppresses identical barcode within cooldown window and allows after cooldown`() {
        val gate = BarcodeScanGate(sameBarcodeCooldownMs = 500L)

        assertEquals("6901234567890", gate.tryAcquire(" 6901234567890 ", nowMs = 1000L))
        gate.unlock()

        assertNull(gate.tryAcquire("6901234567890", nowMs = 1499L))
        assertEquals("6901234567890", gate.tryAcquire("6901234567890", nowMs = 1500L))
    }

    @Test
    fun `rejects blank barcode inputs`() {
        val gate = BarcodeScanGate()
        assertNull(gate.tryAcquire(null, nowMs = 1000L))
        assertNull(gate.tryAcquire("   ", nowMs = 1000L))
        assertFalse(gate.isLocked())
    }
}
