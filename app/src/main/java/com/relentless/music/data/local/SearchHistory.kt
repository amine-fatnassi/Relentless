package com.relentless.music.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What was searched, newest first, kept on the phone (never sent anywhere). */
class SearchHistory(context: Context) {
    private val prefs = context.getSharedPreferences("search_history", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(prefs.getString(KEY, "").orEmpty().split('\n').filter { it.isNotBlank() })
    val items: StateFlow<List<String>> = _items

    fun add(query: String) {
        val q = query.trim().takeIf { it.isNotEmpty() } ?: return
        save(listOf(q) + _items.value.filterNot { it.equals(q, ignoreCase = true) })
    }

    fun remove(query: String) = save(_items.value - query)
    fun clear() = save(emptyList())

    private fun save(list: List<String>) {
        _items.value = list.take(MAX)
        prefs.edit().putString(KEY, _items.value.joinToString("\n")).apply()
    }

    private companion object { const val KEY = "items"; const val MAX = 30 }
}
