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

import android.app.Activity
import android.graphics.Color
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.input.getInputLayout
import com.afollestad.materialdialogs.input.input
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.uditkarode.able.R
import io.github.uditkarode.able.model.Playlist
import io.github.uditkarode.able.model.song.Song

/**
 * Save an arbitrary [Song] into one of the user's playlists: a bottom sheet
 * listing the playlists with a trailing "+" row that creates a new one on
 * the fly (the only row when no playlist exists yet). Saving stores the
 * song reference (name, artist, link, artwork) — never a download.
 *
 * Extracted from the Player's save button so the song-row overflow menu
 * ([SongActionMenu]) can offer the same flow from any list.
 */
object PlaylistPickerSheet {

    fun show(activity: Activity, song: Song) {
        val sheet = BottomSheetDialog(activity)
        val content = activity.layoutInflater.inflate(R.layout.sheet_add_to_playlist, null)
        sheet.setContentView(content)
        sheet.behavior.peekHeight =
            (activity.resources.displayMetrics.heightPixels * 0.55f).toInt()
        val rv = content.findViewById<RecyclerView>(R.id.sheet_rv)

        fun render() {
            rv.layoutManager = LinearLayoutManager(activity)
            rv.adapter = PlaylistPickerAdapter(
                activity,
                Shared.getPlaylists(),
                onPick = { playlist ->
                    Shared.addToPlaylist(playlist, song, activity)
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.playlist_added, playlist.name.replace(".json", "")),
                        Toast.LENGTH_SHORT
                    ).show()
                    sheet.dismiss()
                },
                onCreate = {
                    MaterialDialog(activity).show {
                        title(text = activity.getString(R.string.playlist_namei))
                        input(activity.getString(R.string.name_s)) { _, charSequence ->
                            val name = charSequence.toString().trim()
                            if (name.isBlank()) return@input
                            // createPlaylist overwrites; only create when new.
                            if (!Shared.playlistExists("$name.json"))
                                Shared.createPlaylist(name, activity)
                            Shared.getPlaylists().firstOrNull { it.name == "$name.json" }
                                ?.let { playlist ->
                                    Shared.addToPlaylist(playlist, song, activity)
                                    Toast.makeText(
                                        activity,
                                        activity.getString(R.string.playlist_added, name),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            render() // sheet stays open with the updated list
                        }
                        getInputLayout().boxBackgroundColor = Color.parseColor("#000000")
                    }
                }
            )
        }
        render()
        sheet.show()
    }

    /**
     * Rows of the add-to-playlist sheet: one entry per user playlist, then a
     * final "+" row to create a new playlist. With no playlists at all, the
     * "+" row is the only content.
     */
    private class PlaylistPickerAdapter(
        private val activity: Activity,
        private val playlists: List<Playlist>,
        private val onPick: (Playlist) -> Unit,
        private val onCreate: () -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val typePlaylist = 0
        private val typeCreate = 1

        override fun getItemCount(): Int = playlists.size + 1

        override fun getItemViewType(position: Int): Int =
            if (position < playlists.size) typePlaylist else typeCreate

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = activity.layoutInflater.inflate(R.layout.row_playlist_picker, parent, false)
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val creating = getItemViewType(position) == typeCreate
            holder.itemView.findViewById<android.widget.ImageView>(R.id.row_icon)
                .setImageResource(if (creating) R.drawable.ic_add else R.drawable.pl_playlist)
            holder.itemView.findViewById<android.widget.TextView>(R.id.row_text).text =
                if (creating) activity.getString(R.string.crp)
                else playlists[position].name.replace(".json", "")
            holder.itemView.setOnClickListener {
                if (creating) onCreate() else onPick(playlists[position])
            }
        }
    }
}
