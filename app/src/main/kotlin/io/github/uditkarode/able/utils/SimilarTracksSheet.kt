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
import android.util.Log
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.uditkarode.able.R
import io.github.uditkarode.able.adapters.DiscoverResultAdapter
import io.github.uditkarode.able.model.discovery.ArtistSuggestion
import io.github.uditkarode.able.model.discovery.TrackSuggestion
import io.github.uditkarode.able.model.song.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Similar-tracks discovery for an arbitrary [Song]: fetches suggestions via
 * [LastFmClient.similarTracksSmart] (Last.fm cascade with the keyless
 * Deezer radio fallback — no API key required) and presents them in the
 * `sheet_similar` bottom sheet. The Player's discovery button delegates the
 * presentation here; the song-row overflow menu ([SongActionMenu]) uses the
 * no-key entry point.
 */
object SimilarTracksSheet {
    private const val TAG = "SimilarTracksSheet"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * Menu entry: fetch similar tracks for [song] and show the sheet. No
     * key gate: the cascade degrades to the keyless Deezer radio, exactly
     * like the Discover radio at queue end.
     */
    fun show(activity: Activity, song: Song) {
        if (song.artist.isBlank()) {
            Toast.makeText(activity, R.string.disc_unknown_artist, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch(Dispatchers.Main) {
            val overlay = SpinnerOverlay.show(activity)
            val discovery = withContext(Dispatchers.IO) {
                try {
                    LastFmClient.similarTracksSmart(song.artist, song.name)
                } catch (e: Exception) {
                    Log.e(TAG, "Similar tracks failed for '${song.name}'", e)
                    SimilarDiscovery(emptyList(), SimilarSource.NONE)
                }
            }
            SpinnerOverlay.hide(overlay)
            if (discovery.tracks.isEmpty()) {
                Toast.makeText(activity, R.string.disc_no_suggestions, Toast.LENGTH_SHORT).show()
                return@launch
            }
            present(activity, discovery, song.artist,
                onTrackPressed = { SuggestionActions.show(activity, it) },
                onArtistPressed = { DiscographySheet.show(activity, it.name) })
        }
    }

    /**
     * Compact bottom sheet for the suggestions: RecyclerView with the global
     * list/grid preference and an inline toggle, instead of the default
     * full-screen MaterialDialog list. Opens collapsed at ~45% of the screen
     * and can be dragged to full height.
     */
    fun present(
        activity: Activity,
        discovery: SimilarDiscovery,
        artistName: String,
        onTrackPressed: (TrackSuggestion) -> Unit,
        onArtistPressed: (ArtistSuggestion) -> Unit
    ) {
        val sheet = BottomSheetDialog(activity)
        val content = activity.layoutInflater.inflate(R.layout.sheet_similar, null)
        sheet.setContentView(content)
        sheet.behavior.peekHeight =
            (activity.resources.displayMetrics.heightPixels * 0.45f).toInt()
        // The title tells where the suggestions came from: exact/canonicalized
        // similarity, related artists, the seed artist itself or Deezer radio.
        content.findViewById<TextView>(R.id.sheet_title).text = when (discovery.source) {
            SimilarSource.ARTIST_MIX, SimilarSource.DEEZER_RADIO ->
                activity.getString(R.string.disc_inspired_by, artistName)
            SimilarSource.ARTIST_TOP ->
                activity.getString(R.string.disc_more_from, artistName)
            else -> activity.getString(R.string.disc_similar)
        }
        val rv = content.findViewById<RecyclerView>(R.id.sheet_rv)
        val toggle = content.findViewById<ImageView>(R.id.sheet_view_mode)

        fun render() {
            toggle.setImageResource(ViewMode.toggleIcon(activity))
            rv.layoutManager = ViewMode.layoutManagerFor(activity)
            rv.adapter = DiscoverResultAdapter(
                ArrayList<Any>(discovery.tracks),
                onTrackPressed = onTrackPressed,
                onArtistPressed = { artist ->
                    // Don't stack a second bottom sheet over this one.
                    sheet.dismiss()
                    onArtistPressed(artist)
                }
            )
        }
        render()
        toggle.setOnClickListener {
            ViewMode.toggle(activity)
            render()
        }
        sheet.show()
    }
}
