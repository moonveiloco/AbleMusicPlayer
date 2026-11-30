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
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.uditkarode.able.R
import io.github.uditkarode.able.activities.LibraryDetail
import io.github.uditkarode.able.model.song.Song
import io.github.uditkarode.able.services.MusicService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Spotify-style overflow menu of a song row (the "⋮" button): add to
 * playlist, add to queue, go to album, go to artist, similar tracks. All
 * actions funnel into the shared flows ([PlaylistPickerSheet],
 * [MusicService.addToPlayQueue], [DiscographySheet], [SimilarTracksSheet],
 * Deezer album resolution) so every list that shows a song row can offer
 * the exact same capabilities.
 */
object SongActionMenu {
    private const val TAG = "SongActionMenu"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Unwraps a wrapped context (ViewPump etc.) down to the hosting Activity. */
    private fun Context.findActivity(): Activity? {
        var ctx = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun show(context: Context, song: Song) {
        val activity = context.findActivity() ?: return
        val sheet = BottomSheetDialog(activity)
        val content = activity.layoutInflater.inflate(R.layout.sheet_song_menu, null)
        sheet.setContentView(content)

        content.findViewById<TextView>(R.id.menu_song_name).text = song.name
        content.findViewById<TextView>(R.id.menu_song_artist).text =
            song.artist.ifBlank { activity.getString(R.string.song) }

        fun row(id: Int, visible: Boolean = true, onClick: () -> Unit) {
            val view = content.findViewById<View>(id)
            view.visibility = if (visible) View.VISIBLE else View.GONE
            view.setOnClickListener {
                sheet.dismiss()
                onClick()
            }
        }
        row(R.id.menu_add_playlist) { PlaylistPickerSheet.show(activity, song) }
        row(R.id.menu_add_queue) { addToQueue(activity, song) }
        row(R.id.menu_go_album) { goToAlbum(activity, song) }
        // No artist name, no artist page (same gate as the discography flow).
        row(R.id.menu_go_artist, song.artist.isNotBlank()) {
            DiscographySheet.show(activity, song.artist)
        }
        row(R.id.menu_similar) { SimilarTracksSheet.show(activity, song) }

        sheet.show()
    }

    /** Appends the song to the running player's queue (end of the user queue). */
    private fun addToQueue(activity: Activity, song: Song) {
        val svc = MusicService.instance
        if (svc == null) {
            Toast.makeText(activity, R.string.disc_play_first, Toast.LENGTH_SHORT).show()
            return
        }
        svc.addToPlayQueue(song)
        Toast.makeText(
            activity,
            activity.getString(R.string.disc_added_to_queue, song.name),
            Toast.LENGTH_SHORT
        ).show()
    }

    /**
     * Album page of [song]: with a real local album tag the songs of that
     * album are shown in [LibraryDetail] (the same filter the Library uses
     * for its ALBUMS grouping); otherwise the album is resolved via the
     * keyless Deezer API and shown as a tracklist sheet.
     */
    private fun goToAlbum(activity: Activity, song: Song) {
        scope.launch(Dispatchers.Main) {
            val overlay = SpinnerOverlay.show(activity)
            try {
                val albumKey = Shared.metaKey(song.album)
                if (albumKey.isNotBlank()) {
                    val songs = withContext(Dispatchers.IO) {
                        val all = ArrayList<Song>()
                        all += Shared.getSongList(Constants.ableSongDir, activity)
                        all += Shared.getLocalSongs(activity)
                        all.filter { Shared.metaKey(it.album) == albumKey }
                    }
                    // Album exists locally → LibraryDetail; an empty filter falls
                    // through to the catalog resolution.
                    if (songs.isNotEmpty()) {
                        LibraryDetail.pendingSongs = ArrayList(songs)
                        activity.startActivity(
                            Intent(activity, LibraryDetail::class.java)
                                .putExtra("title", song.album)
                        )
                        return@launch
                    }
                }
                val album = withContext(Dispatchers.IO) {
                    try { DeezerClient.albumForTrack(song.artist, song.name) }
                    catch (e: Exception) {
                        android.util.Log.e(TAG, "Deezer album lookup failed for '${song.name}'", e)
                        null
                    }
                }
                if (album == null) {
                    Toast.makeText(activity, R.string.album_not_found, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                AlbumSheet.show(activity, album) { suggestion ->
                    SuggestionActions.show(activity, suggestion)
                }
            } finally {
                SpinnerOverlay.hide(overlay)
            }
        }
    }
}
