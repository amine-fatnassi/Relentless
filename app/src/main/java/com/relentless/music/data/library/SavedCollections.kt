package com.relentless.music.data.library

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A playlist or album saved with "Download all": what Downloads groups its songs under. */
@Serializable
data class SavedCollection(
    val id: String,
    val album: Boolean,
    val title: String,
    val subtitle: String,
    val thumbnail: String?,
    val songIds: List<String>,
    val savedAt: Long,
)

class SavedCollections(context: Context) {
    private val prefs = context.getSharedPreferences("saved_collections", Context.MODE_PRIVATE)
    private val ser = ListSerializer(SavedCollection.serializer())
    private val _all = MutableStateFlow(runCatching { Json.decodeFromString(ser, prefs.getString("all", "[]")!!) }.getOrDefault(emptyList()))
    /** Newest first. */
    val all: StateFlow<List<SavedCollection>> = _all

    fun save(c: SavedCollection) = write(listOf(c) + _all.value.filter { it.id != c.id })
    fun remove(id: String) = write(_all.value.filter { it.id != id })

    /** Songs taken out of a saved playlist leave its downloaded group too. */
    fun removeSongs(id: String, songIds: Set<String>) {
        val key = id.removePrefix("VL")
        if (_all.value.none { it.id.removePrefix("VL") == key }) return
        write(_all.value.map { c -> if (c.id.removePrefix("VL") == key) c.copy(songIds = c.songIds.filter { it !in songIds }) else c })
    }

    private fun write(list: List<SavedCollection>) {
        _all.value = list
        prefs.edit { putString("all", Json.encodeToString(ser, list)) }
    }
}
