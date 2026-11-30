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
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.uditkarode.able.R
import io.github.uditkarode.able.adapters.DiscoverResultAdapter
import io.github.uditkarode.able.model.discovery.ArtistSuggestion
import io.github.uditkarode.able.model.discovery.TrackSuggestion

/**
 * Tracklist of a catalog album resolved via Deezer (see
 * [DeezerClient.albumForTrack]): title + artist header and the album's
 * tracks rendered with [DiscoverResultAdapter] (rows carry the album cover),
 * list or grid according to the global [ViewMode] preference with the same
 * inline toggle as the similar-tracks sheet. Track taps run
 * [onTrackPressed] (the suggestion action menu).
 */
object AlbumSheet {

    fun show(
        activity: Activity,
        album: DeezerClient.AlbumDetail,
        onTrackPressed: (TrackSuggestion) -> Unit
    ) {
        val sheet = BottomSheetDialog(activity)
        val content = activity.layoutInflater.inflate(R.layout.sheet_album, null)
        sheet.setContentView(content)
        sheet.behavior.peekHeight =
            (activity.resources.displayMetrics.heightPixels * 0.55f).toInt()
        content.findViewById<TextView>(R.id.sheet_title).text = album.title
        content.findViewById<TextView>(R.id.sheet_subtitle).text = album.artist
        val rv = content.findViewById<RecyclerView>(R.id.sheet_rv)
        val toggle = content.findViewById<ImageView>(R.id.sheet_view_mode)

        fun render() {
            toggle.setImageResource(ViewMode.toggleIcon(activity))
            rv.layoutManager = ViewMode.layoutManagerFor(activity)
            rv.adapter = DiscoverResultAdapter(
                ArrayList<Any>(album.tracks),
                onTrackPressed = onTrackPressed,
                onArtistPressed = { artist: ArtistSuggestion ->
                    // Don't stack a second bottom sheet over this one.
                    sheet.dismiss()
                    DiscographySheet.show(activity, artist.name)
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
