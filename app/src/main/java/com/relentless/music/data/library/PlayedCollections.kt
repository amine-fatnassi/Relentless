package com.relentless.music.data.library

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * When music was last played from each playlist or album (by id, "VL" dropped), so lists can put the one played last
 * on top. Ones never played keep their own order.
 */
class PlayedCollections(context: Context) {
    private val prefs = context.getSharedPreferences("played_collections", Context.MODE_PRIVATE)
    private val _at = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap())
    val at: StateFlow<Map<String, Long>> = _at

    fun played(id: String) {
        val key = id.removePrefix("VL")
        val now = System.currentTimeMillis()
        _at.value = _at.value + (key to now)
        prefs.edit { putLong(key, now) }
    }
}

/** [list] with the most recently played first; the rest (never played) keep their order. */
fun <T> List<T>.byLastPlayed(at: Map<String, Long>, id: (T) -> String): List<T> =
    sortedByDescending { at[id(it).removePrefix("VL")] ?: 0L }
