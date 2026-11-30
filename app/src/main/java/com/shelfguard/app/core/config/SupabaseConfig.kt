package com.shelfguard.app.core.config

import com.shelfguard.app.BuildConfig

object SupabaseConfig {
    val DEFAULT_URL: String get() = BuildConfig.SUPABASE_URL
    val DEFAULT_KEY: String get() = BuildConfig.SUPABASE_KEY
    val isConfigured: Boolean get() = DEFAULT_URL.isNotBlank() && DEFAULT_KEY.isNotBlank()
}
