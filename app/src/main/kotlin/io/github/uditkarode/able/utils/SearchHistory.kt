/*
    Copyright 2025 AbleMusicPlayer contributors

    This file is part of AbleMusicPlayer.

    AbleMusicPlayer is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, version 3.

    AbleMusicPlayer is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with AbleMusicPlayer.  If not, see <https://www.gnu.org/licenses/>.
*/

package io.github.uditkarode.able.utils

import android.content.Context
import com.google.gson.Gson

/**
 * Recent search queries of the Search tab, persisted as a JSON string array
 * in the same "search" preferences the tab already uses for its mode.
 * Most recent first, deduplicated case-insensitively (a repeated query
 * moves to the top), capped at [CAP] entries. Verbatim storage — the
 * `!`/`?` source prefixes are kept so re-running a recorded query
 * reproduces the exact same search.
 */
object SearchHistory {
    private const val KEY = "search_history"
    private const val CAP = 20

    private fun prefs(context: Context) =
        context.getSharedPreferences("search", Context.MODE_PRIVATE)

    private fun load(context: Context): MutableList<String> = try {
        Gson().fromJson(
            prefs(context).getString(KEY, "[]"),
            Array<String>::class.java
        )?.toMutableList() ?: mutableListOf()
    } catch (_: Exception) {
        mutableListOf()
    }

    private fun save(context: Context, queries: List<String>) {
        prefs(context).edit().putString(KEY, Gson().toJson(queries)).apply()
    }

    /** The recorded queries, most recent first. */
    fun all(context: Context): List<String> = load(context)

    /** Records [query] (most recent first, dedup case-insensitive, cap 20). */
    fun record(context: Context, query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        synchronized(this) {
            val queries = load(context)
            queries.removeAll { it.equals(trimmed, ignoreCase = true) }
            queries.add(0, trimmed)
            while (queries.size > CAP) queries.removeAt(queries.size - 1)
            save(context, queries)
        }
    }

    /** Forgets [query] (case-insensitive match). */
    fun remove(context: Context, query: String) {
        synchronized(this) {
            val queries = load(context)
            queries.removeAll { it.equals(query, ignoreCase = true) }
            save(context, queries)
        }
    }
}
