/*
    Copyright 2020 Udit Karode <udit.karode@gmail.com>

    This file is part of AbleMusicPlayer.

    AbleMusicPlayer is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, version 3 of the License.

    AbleMusicPlayer is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with AbleMusicPlayer.  If not, see <https://www.gnu.org/licenses/>.
*/

package io.github.uditkarode.able.adapters

import android.annotation.SuppressLint
import android.content.ContentUris
import android.graphics.Typeface
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.github.uditkarode.able.R
import io.github.uditkarode.able.model.song.Song
import io.github.uditkarode.able.utils.Constants
import io.github.uditkarode.able.utils.LastFmClient
import io.github.uditkarode.able.utils.LazyArtLoader
import io.github.uditkarode.able.utils.ViewMode
import java.io.File

/**
 * Adapter for the Library fragment: renders artist or album groups with the
 * same row/grid look as the Search tab (`rv_ytm_result` / `rv_grid_result`),
 * title = group name, subtitle = song count. Artwork goes through
 * [LazyArtLoader]: in artist mode a real photo is resolved exactly like in
 * the Search tab ([LastFmClient.resolveArtistImage], Deezer-backed and
 * keyless) with the group's first available local cover as fallback; in
 * album mode the local cover chain (sidecar `album_art/` file → MediaStore
 * albumart → placeholder) is used directly. Taps invoke [onClick] with the
 * group.
 */
class LibraryGroupAdapter(
    private var items: List<Group>,
    private var artistMode: Boolean,
    private val onClick: (Group) -> Unit
) : RecyclerView.Adapter<LibraryGroupAdapter.VH>() {

    /** A single row in the library list — either an artist or an album. */
    data class Group(val label: String, val songs: List<Song>)

    private val artLoader = LazyArtLoader()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(
            LayoutInflater.from(parent.context).inflate(
                if (ViewMode.isGrid(parent.context)) R.layout.rv_grid_result else R.layout.rv_ytm_result,
                parent, false
            )
        )

    override fun getItemCount() = items.size

    @SuppressLint("SetTextI18n")
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val context = holder.itemView.context
        holder.itemView.tag = position

        holder.name.text = item.label
        holder.count.text = if (item.songs.size == 1)
            context.getString(R.string.one_song)
        else
            context.getString(R.string.song_count, item.songs.size)

        holder.name.typeface =
            Typeface.createFromAsset(context.assets, "fonts/interbold.otf")
        holder.count.typeface =
            Typeface.createFromAsset(context.assets, "fonts/inter.otf")

        if (artistMode) {
            // Photo first, exactly like the Search tab (Deezer via
            // resolveArtistImage, persistent-cache and rate-limit aware);
            // when the artist has no photo the group's first available
            // local cover steps in.
            artLoader.load(
                holder.itemView, holder.art, holder.artProgress, position,
                "lib-artist:${item.label}", "",
                resolve = {
                    LastFmClient.resolveArtistImage(item.label)
                        .takeIf { it.isNotBlank() } ?: localArtUrl(item.songs)
                }
            )
        } else {
            val local = localArtUrl(item.songs)
            if (local.isNotBlank())
                artLoader.load(
                    holder.itemView, holder.art, holder.artProgress, position,
                    "lib-album:${item.label}", local, resolve = { "" }
                )
            else {
                // Nothing to resolve: plain placeholder, no spinner.
                holder.artProgress.visibility = View.GONE
                holder.art.setImageResource(R.drawable.def_albart)
            }
        }

        holder.itemView.setOnClickListener { onClick(item) }
    }

    fun update(newItems: List<Group>, isArtistMode: Boolean) {
        items = newItems
        artistMode = isArtistMode
        notifyDataSetChanged()
    }

    /**
     * Cover URL/file path of the first song in [songs] that has one: the
     * sidecar `album_art/<name>` file for downloads, or MediaStore's
     * `content://media/external/audio/albumart` via the song's albumId —
     * the same chain LibraryDetailAdapter uses. "" when neither applies.
     */
    private fun localArtUrl(songs: List<Song>): String {
        for (song in songs) {
            if (song.filePath.isNotBlank()) {
                val sidecar = File(
                    Constants.ableSongDir.absolutePath + "/album_art",
                    File(song.filePath).nameWithoutExtension
                )
                if (sidecar.exists()) return sidecar.absolutePath
            }
            if (song.albumId != -1L)
                return ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), song.albumId
                ).toString()
        }
        return ""
    }

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val name: TextView = itemView.findViewById(R.id.vid_song)!!
        val count: TextView = itemView.findViewById(R.id.vid_uploader)!!
        val art: ImageView = itemView.findViewById(R.id.vid_albart)!!
        val artProgress: ProgressBar = itemView.findViewById(R.id.vid_art_progress)!!
    }
}
