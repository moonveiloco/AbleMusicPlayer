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
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.uditkarode.able.R
import io.github.uditkarode.able.adapters.DiscographyAdapter
import io.github.uditkarode.able.model.discovery.AlbumSuggestion
import io.github.uditkarode.able.model.discovery.TrackSuggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList.YouTube
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Collections.singletonList

/**
 * Artist discography as a bottom sheet (albums newest-first, collapsible,
 * then leftover top tracks as singles). Shared by the Player's artist tap
 * and the song-row overflow menu ([SongActionMenu]); the Search tab's
 * in-place drill-down reuses [ytDiscography] for its keyless fallback.
 */
object DiscographySheet {
    private const val TAG = "DiscographySheet"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    data class Discography(
        val artistName: String,
        val artistImage: String,
        val albums: List<AlbumSuggestion>,
        val singles: List<TrackSuggestion>
    )

    /**
     * Menu entry: load the artist's discography and show the sheet. Works
     * keyless: the Last.fm cascade is skipped without an API key and the
     * YouTube Music albums+singles fallback takes over (same tiers as the
     * Search drill-down).
     */
    fun show(activity: Activity, artistName: String) {
        if (artistName.isBlank()) {
            Toast.makeText(activity, R.string.disc_unknown_artist, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch(Dispatchers.Main) {
            val overlay = SpinnerOverlay.show(activity)
            val discography = withContext(Dispatchers.IO) { load(artistName) }
            SpinnerOverlay.hide(overlay)
            if (discography == null) {
                Toast.makeText(activity, R.string.disc_no_discography, Toast.LENGTH_SHORT).show()
                return@launch
            }
            present(activity, discography) { SuggestionActions.show(activity, it) }
        }
    }

    /**
     * Loads the discography of [artistName]: the Last.fm cascade when a key
     * is configured (albums newest first, leftover top tracks as singles),
     * otherwise — or when Last.fm yields nothing — the artist's YouTube
     * Music albums+singles playlists. Invoke from a background dispatcher.
     * Returns null when no discography is available at all.
     */
    suspend fun load(artistName: String): Discography? {
        // Artist photo (resolveArtistImage) runs next to the discography
        // fetches so it doesn't add latency to the sheet.
        var albums = emptyList<AlbumSuggestion>()
        var singles = emptyList<TrackSuggestion>()
        if (ApiKeyProvider.hasLastFmKey) {
            try {
                val loaded = LastFmClient.artistTopAlbums(artistName).mapNotNull { album ->
                    try { LastFmClient.albumTracks(artistName, album.name, album.image) }
                    catch (e: Exception) { Log.e(TAG, "Album tracks failed for ${album.name}", e); null }
                }
                val albumTrackNames = loaded.flatMap { it.tracks }
                    .map { it.name.lowercase() }
                    .toSet()
                singles = try { LastFmClient.artistTopTracks(artistName) }
                    catch (e: Exception) { emptyList<TrackSuggestion>() }
                    .filter { it.name.lowercase() !in albumTrackNames }
                // Albums first, newest first; undated albums last (popularity order).
                albums = loaded.sortedWith(
                    compareByDescending<AlbumSuggestion> { it.year != 0 }
                        .thenByDescending { it.year }
                )
            } catch (e: Exception) { Log.e(TAG, "Last.fm discography failed", e) }
        }
        // Tier 2: the artist's YouTube Music albums+singles playlists —
        // works keyless and for artists Last.fm doesn't know.
        if (albums.isEmpty() && singles.isEmpty()) albums = ytDiscography(artistName)
        if (albums.isEmpty() && singles.isEmpty()) return null
        val artistImage = try { LastFmClient.resolveArtistImage(artistName) }
            catch (e: Exception) { Log.e(TAG, "Artist image failed", e); "" }
        return Discography(artistName, artistImage, albums, singles)
    }

    /**
     * Bottom sheet hosting the artist header (photo + name, rendered by the
     * adapter) and the discography list; track taps run [onTrackPressed]
     * (the suggestion action menu: play now / add to queue / download).
     */
    fun present(
        activity: Activity,
        discography: Discography,
        onTrackPressed: (TrackSuggestion) -> Unit
    ) {
        val sheet = BottomSheetDialog(activity)
        val content = activity.layoutInflater.inflate(R.layout.sheet_discography, null)
        sheet.setContentView(content)
        sheet.behavior.peekHeight =
            (activity.resources.displayMetrics.heightPixels * 0.55f).toInt()
        val rv = content.findViewById<RecyclerView>(R.id.sheet_rv)
        rv.layoutManager = LinearLayoutManager(activity)
        rv.adapter = DiscographyAdapter(
            discography.artistName, discography.artistImage,
            discography.albums, discography.singles, onTrackPressed
        )
        sheet.show()
    }

    /**
     * The artist's YouTube Music albums and singles as a discography
     * (drill-down fallback when Last.fm doesn't know the artist or no key is
     * configured): a MUSIC_ALBUMS search, then parallel track enumeration of
     * the first 8 playlists so the cards expand inline like the Last.fm ones.
     * Blocking — invoke from a background dispatcher.
     */
    suspend fun ytDiscography(artist: String): List<AlbumSuggestion> = try {
        val extractor = YouTube.getSearchExtractor(
            artist, singletonList(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS), ""
        )
        extractor.fetchPage()
        val albums = extractor.initialPage.items.mapNotNull { it as? PlaylistInfoItem }.take(8)
        coroutineScope {
            albums.map { item ->
                async {
                    val tracks = try { playlistTracks(item.url) }
                        catch (e: Exception) {
                            Log.e(TAG, "Playlist tracks failed for ${item.name}", e)
                            emptyList<TrackSuggestion>()
                        }
                    AlbumSuggestion(
                        name = item.name,
                        artist = artist,
                        image = Shared.getBestThumbnail(item.thumbnails, item.url),
                        tracks = tracks
                    )
                }
            }.awaitAll()
        }
    } catch (e: Exception) {
        Log.e(TAG, "YT discography failed", e)
        emptyList()
    }

    /** Track list of one YouTube playlist (playlist contents are videos). */
    fun playlistTracks(url: String): List<TrackSuggestion> {
        val extractor = YouTube.getPlaylistExtractor(url)
        extractor.fetchPage()
        return extractor.initialPage.items.mapNotNull { it as? StreamInfoItem }
            .map { ex ->
                TrackSuggestion(
                    name = ex.name,
                    artist = ex.uploaderName ?: "",
                    image = Shared.getBestThumbnail(ex.thumbnails, ex.url)
                )
            }
    }
}
