package com.shelfguard.app.core.update

object VersionComparator {

    /**
     * Compare whether [remoteVersion] is strictly newer than [currentVersion].
     * Supports formats like "v1.0.1", "1.0.1", "1.2.0-beta", "v2.0"
     */
    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val cleanRemote = cleanVersion(remoteVersion)
        val cleanCurrent = cleanVersion(currentVersion)

        val remoteParts = cleanRemote.split(".").map { it.toIntOrNull() ?: 0 }
        val currentParts = cleanCurrent.split(".").map { it.toIntOrNull() ?: 0 }

        val maxLength = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLength) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun cleanVersion(version: String): String {
        var v = version.trim()
        if (v.startsWith("v", ignoreCase = true)) {
            v = v.substring(1)
        }
        // Take part before '-' if any (e.g., 1.0.1-beta -> 1.0.1)
        val dashIndex = v.indexOf('-')
        if (dashIndex > 0) {
            v = v.substring(0, dashIndex)
        }
        return v
    }
}
