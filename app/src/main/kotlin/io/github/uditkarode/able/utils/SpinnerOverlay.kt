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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar

/**
 * Full-screen loading overlay for the song-row menu flows (artist
 * discography, album resolution, similar tracks): an accent-tinted
 * indeterminate spinner over a light scrim that swallows touches while the
 * data is fetched. Shown/hidden on the Main dispatcher; [hide] is a no-op
 * for an already-removed view, so a finished screen can't crash the flow.
 */
object SpinnerOverlay {

    private const val TINT = "#94BCE3"
    private const val SCRIM = 0x44000000

    /** Adds the overlay to the activity's content view. Call on Main. */
    fun show(activity: Activity): View {
        val size = (48 * activity.resources.displayMetrics.density).toInt()
        val overlay = FrameLayout(activity).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(SCRIM)
            isClickable = true
            isFocusable = true
            addView(ProgressBar(activity).apply {
                layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(
                    Color.parseColor(TINT)
                )
            })
        }
        activity.findViewById<FrameLayout>(android.R.id.content).addView(overlay)
        return overlay
    }

    /** Removes the overlay returned by [show]. No-op when already gone. */
    fun hide(overlay: View?) {
        (overlay?.parent as? ViewGroup)?.removeView(overlay)
    }
}
