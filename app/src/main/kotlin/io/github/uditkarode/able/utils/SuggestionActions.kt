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
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.list.listItems
import io.github.uditkarode.able.R
import io.github.uditkarode.able.model.discovery.TrackSuggestion
import io.github.uditkarode.able.model.song.Song
import io.github.uditkarode.able.services.DownloadService
import io.github.uditkarode.able.services.MusicService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The action menu for a catalog suggestion (and any [Song] resolved from
 * one): play now / add to queue / download. Shared by the Player's
 * discovery surfaces and the song-row overflow menu ([SongActionMenu]).
 */
object SuggestionActions {
    private const val TAG = "SuggestionActions"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Choice menu for a tapped suggestion: play now / add to queue / download. */
    fun show(activity: Activity, suggestion: TrackSuggestion) {
        MaterialDialog(activity).show {
            title(text = "${suggestion.name} - ${suggestion.artist}")
            listItems(items = listOf(
                activity.getString(R.string.disc_play_now),
                activity.getString(R.string.disc_add_to_queue),
                activity.getString(R.string.disc_add_to_download)
            )) { _, index, _ ->
                when (index) {
                    0 -> resolve(activity, suggestion) { song ->
                        val svc = MusicService.instance ?: return@resolve
                        svc.playSongNow(song) // queue-adjacent insert + start playing
                    }
                    1 -> resolve(activity, suggestion) { song ->
                        MusicService.instance?.addToPlayQueue(song) // notifies queueChanged
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.disc_added_to_queue, song.name),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    2 -> resolve(activity, suggestion) { song -> enqueueDownload(activity, song) }
                }
            }
        }
    }

    /** Resolves a suggestion on YouTube Music, then runs the action with the Song. */
    fun resolve(activity: Activity, suggestion: TrackSuggestion, action: (Song) -> Unit) {
        scope.launch(Dispatchers.Main) {
            val song = withContext(Dispatchers.IO) {
                try { TrackResolver.resolve(suggestion) } catch (e: Exception) {
                    Log.e(TAG, "Resolution failed for ${suggestion.name}", e); null
                }
            }
            if (song == null)
                Toast.makeText(activity, R.string.disc_yt_fail, Toast.LENGTH_SHORT).show()
            else
                action(song)
        }
    }

    /** Adds a resolved song to the DownloadService queue (same flow as MainActivity). */
    fun enqueueDownload(activity: Activity, song: Song) {
        if ((song.isLocal && song.filePath.isNotBlank()) ||
            Shared.isInLibrary(Shared.getIdFromLink(song.youtubeLink))
        ) {
            Toast.makeText(activity, R.string.dl_already_library, Toast.LENGTH_SHORT).show()
            return
        }
        if (DownloadService.isAlreadyQueued(song.youtubeLink)) {
            Toast.makeText(activity, R.string.disc_dl_already, Toast.LENGTH_SHORT).show()
            return
        }
        val list = ArrayList<String>().apply {
            add(song.name)
            add(song.youtubeLink)
            add(song.artist)
            add(Shared.upscaleThumbnailUrl(song.ytmThumbnail))
        }
        val intent = Intent(activity, DownloadService::class.java)
            .putStringArrayListExtra("song", list)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            activity.startForegroundService(intent)
        else
            activity.startService(intent)
        Toast.makeText(activity, R.string.disc_dl_added, Toast.LENGTH_SHORT).show()
    }
}
