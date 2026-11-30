package com.shelfguard.app.core.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordHasherTest {

    @Test
    fun testPasswordHashingIsDeterministic() {
        val hash1 = PasswordHasher.hashPassword("secret123")
        val hash2 = PasswordHasher.hashPassword("secret123")
        assertEquals(hash1, hash2)
        assertEquals(64, hash1.length) // SHA-256 produces 64 hex characters
    }

    @Test
    fun testDifferentPasswordsProduceDifferentHashes() {
        val hash1 = PasswordHasher.hashPassword("passwordA")
        val hash2 = PasswordHasher.hashPassword("passwordB")
        assertNotEquals(hash1, hash2)
    }

    @Test
    fun testHashContainsOnlyHexCharacters() {
        val hash = PasswordHasher.hashPassword("admin@888")
        assertTrue(hash.matches(Regex("^[0-9a-f]{64}$")))
    }
}
