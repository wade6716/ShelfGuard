package com.shelfguard.app.core.auth

import java.security.MessageDigest

object PasswordHasher {

    fun hashPassword(password: String, salt: String = ""): String {
        val input = "$salt$password"
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
