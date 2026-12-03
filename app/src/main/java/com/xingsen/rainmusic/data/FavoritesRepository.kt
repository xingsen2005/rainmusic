package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.favoritesDataStore: DataStore<Preferences> by preferencesDataStore(name = "favorites")

/** 红心收藏与播放队列快照的唯一事实源 */
class FavoritesRepository(private val context: Context) {

    val favoriteIds: Flow<Set<Long>> = context.favoritesDataStore.data.map { prefs ->
        (prefs[KEY_FAVORITES] ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()
    }

    suspend fun isFavorite(id: Long): Boolean =
        (context.favoritesDataStore.data.map { prefs ->
            prefs[KEY_FAVORITES]?.contains(id.toString()) == true
        }).first()

    suspend fun toggle(id: Long) {
        context.favoritesDataStore.edit { prefs ->
            val current = prefs[KEY_FAVORITES] ?: emptySet()
            prefs[KEY_FAVORITES] = if (current.contains(id.toString())) {
                current - id.toString()
            } else {
                current + id.toString()
            }
        }
    }

    companion object {
        private val KEY_FAVORITES = stringSetPreferencesKey("favorite_song_ids")
    }
}
