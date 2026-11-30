package com.shelfguard.app.core.util

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides reactive current local date so ViewModels and dashboards
 * automatically refresh across midnight without recreating the app.
 */
@Singleton
class CurrentDateProvider @Inject constructor() {

    private val _todayFlow = MutableStateFlow(LocalDate.now())
    val todayFlow: StateFlow<LocalDate> = _todayFlow.asStateFlow()

    fun refreshIfNeeded() {
        val now = LocalDate.now()
        if (_todayFlow.value != now) {
            _todayFlow.value = now
        }
    }

    fun todayIsoFlow(): Flow<String> = todayFlow.map { it.toString() }.distinctUntilChanged()

    fun startOfDayMillisFlow(): Flow<Long> = todayFlow
        .map { it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        .distinctUntilChanged()
}
