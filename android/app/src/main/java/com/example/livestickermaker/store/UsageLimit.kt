package com.example.livestickermaker.store

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class UsageToday(val used: Int, val unlockedByAd: Boolean) {
    val freeLeft: Int get() = (UsageLimit.FREE_PER_DAY - used).coerceAtLeast(0)
}

/** Counts how many stickers were made today, for the free daily limit. */
object UsageLimit {
    /** How many free stickers people can make each day. */
    const val FREE_PER_DAY = 5

    private lateinit var prefs: SharedPreferences
    private val _today = MutableStateFlow(UsageToday(0, false))
    val today: StateFlow<UsageToday> = _today.asStateFlow()

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences("usage", Context.MODE_PRIVATE)
        }
        refresh()
    }

    /** Re-reads today's numbers (the count starts again each day at midnight). */
    fun refresh() {
        val day = LocalDate.now().toString()
        val used = if (prefs.getString("day", "") == day) prefs.getInt("count", 0) else 0
        _today.value = UsageToday(used, prefs.getString("adDay", "") == day)
    }

    fun canMakeSticker(hasUnlimited: Boolean): Boolean {
        refresh()
        val t = _today.value
        return hasUnlimited || t.unlockedByAd || t.used < FREE_PER_DAY
    }

    fun recordSticker() {
        refresh()
        prefs.edit()
            .putString("day", LocalDate.now().toString())
            .putInt("count", _today.value.used + 1)
            .apply()
        refresh()
    }

    /** After watching an ad: no limit for the rest of today. */
    fun unlockForRestOfToday() {
        prefs.edit().putString("adDay", LocalDate.now().toString()).apply()
        refresh()
    }
}
