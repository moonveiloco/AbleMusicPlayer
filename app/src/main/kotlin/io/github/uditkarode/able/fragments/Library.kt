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

package io.github.uditkarode.able.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import io.github.uditkarode.able.R
import io.github.uditkarode.able.activities.LibraryDetail
import io.github.uditkarode.able.adapters.LibraryGroupAdapter
import io.github.uditkarode.able.databinding.LibraryBinding
import io.github.uditkarode.able.model.song.Song
import io.github.uditkarode.able.utils.Constants
import io.github.uditkarode.able.utils.Shared
import io.github.uditkarode.able.utils.ViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The Library fragment. Groups the user's local songs by artist or album and
 * launches [LibraryDetail] when a group is tapped.
 */
class Library : Fragment(), CoroutineScope {
    override val coroutineContext = Dispatchers.Main + SupervisorJob()

    private var _binding: LibraryBinding? = null
    private val binding get() = _binding!!

    private var mode: Mode = Mode.ARTISTS
    private var allSongs: List<Song> = emptyList()
    private var lastGroups: List<LibraryGroupAdapter.Group> = emptyList()
    private var rescanning = false
    private lateinit var adapter: LibraryGroupAdapter

    private enum class Mode { ARTISTS, ALBUMS }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = LibraryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = LibraryGroupAdapter(emptyList(), true) { group ->
            openDetail(group.label)
        }
        binding.libraryRv.adapter = adapter
        applyViewMode()

        binding.libraryViewMode.setOnClickListener {
            ViewMode.toggle(requireContext())
            applyViewMode()
        }

        binding.libraryRescan.setOnClickListener {
            if (rescanning) return@setOnClickListener
            startRescan()
        }

        binding.libraryToggle.check(R.id.library_btn_artists)
        binding.libraryToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            mode = if (checkedId == R.id.library_btn_albums) Mode.ALBUMS else Mode.ARTISTS
            refresh()
        }

        loadSongs()
    }

    override fun onResume() {
        super.onResume()
        // Songs may have been added/removed via downloads or playlist imports.
        loadSongs()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        super.onDestroy()
        coroutineContext.cancelChildren()
    }

    private fun loadSongs() {
        val ctx = context ?: return
        launch(Dispatchers.IO) {
            val loaded = Shared.getSongList(Constants.ableSongDir, ctx)
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.READ_MEDIA_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                loaded.addAll(Shared.getLocalSongs(ctx))
            }
            val sorted = loaded.sortedBy { it.name.uppercase(Locale.getDefault()) }
            launch(Dispatchers.Main) {
                allSongs = sorted
                refresh()
            }
        }
    }

    /** (Re)builds the adapter + layout manager according to the list/grid preference. */
    private fun applyViewMode() {
        if (_binding == null) return
        binding.libraryViewMode.setImageResource(
            ViewMode.toggleIcon(requireContext())
        )
        binding.libraryRv.layoutManager = ViewMode.layoutManagerFor(requireContext())
        adapter = LibraryGroupAdapter(lastGroups, mode == Mode.ARTISTS) { group ->
            openDetail(group.label)
        }
        binding.libraryRv.adapter = adapter
        refresh()
    }

    private fun refresh() {
        if (_binding == null) return
        val groups = allSongs
            .groupBy { groupKey(it, mode) }
            .map { (k, v) -> LibraryGroupAdapter.Group(k, v) }
            .sortedBy { it.label.uppercase(Locale.getDefault()) }
        lastGroups = groups
        adapter.update(groups, mode == Mode.ARTISTS)

        val emptyMsgRes = if (mode == Mode.ALBUMS) R.string.no_albums else R.string.no_artists
        binding.libraryEmptyState.text = getString(emptyMsgRes)
        val isEmpty = groups.isEmpty()
        binding.libraryEmptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.libraryRv.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    /**
     * Grouping key of a song in [mode]: MediaStore's `<unknown>` literals
     * normalize to blank (via [Shared.metaKey]); a song without a real
     * album groups under its own title — the "single" presentation, as
     * YouTube Music shows downloads. [openDetail] filters with this very
     * key, so a group can never open the wrong detail list.
     */
    private fun groupKey(song: Song, mode: Mode): String = when (mode) {
        Mode.ARTISTS -> Shared.metaKey(song.artist).ifBlank { "Unknown" }
        Mode.ALBUMS -> Shared.metaKey(song.album).ifBlank { song.name.trim().ifBlank { "Unknown" } }
    }

    private fun openDetail(label: String) {
        val filtered = ArrayList(allSongs.filter { groupKey(it, mode) == label })
        LibraryDetail.pendingSongs = filtered
        val intent = Intent(requireContext(), LibraryDetail::class.java)
            .putExtra("title", label)
        startActivity(intent)
    }

    /**
     * Repairs the album metadata of the library files (blank/`<unknown>`
     * tags get the Deezer-resolved album written into them, see
     * [Shared.rescanLibrary]), then reloads the list so the new grouping
     * shows up immediately. The button stays disabled while it runs.
     */
    private fun startRescan() {
        val ctx = context ?: return
        rescanning = true
        binding.libraryRescan.isEnabled = false
        binding.libraryRescan.alpha = 0.4f
        Toast.makeText(ctx, R.string.rescan_started, Toast.LENGTH_SHORT).show()
        launch(Dispatchers.IO) {
            val updated = Shared.rescanLibrary(ctx)
            launch(Dispatchers.Main) {
                rescanning = false
                val binding = _binding ?: return@launch
                binding.libraryRescan.isEnabled = true
                binding.libraryRescan.alpha = 1f
                val msg = if (updated == 0) ctx.getString(R.string.rescan_none)
                else ctx.resources.getQuantityString(R.plurals.rescan_done, updated, updated)
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                loadSongs()
            }
        }
    }
}
