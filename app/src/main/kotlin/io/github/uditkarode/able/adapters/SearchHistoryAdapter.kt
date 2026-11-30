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

package io.github.uditkarode.able.adapters

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.github.uditkarode.able.R

/**
 * Recent search queries shown when the search bar takes focus: a section
 * header row (reusing the shared `rv_discover_header` look), then one row
 * per query with a trailing x to forget the entry. Tapping a row re-runs
 * the query through [onRowClick]; the x triggers [onRemove] after the row
 * is gone.
 */
class SearchHistoryAdapter(
    private val queries: MutableList<String>,
    private val onRowClick: (String) -> Unit,
    private val onRemove: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private class HeaderVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val label: TextView = itemView.findViewById(R.id.discover_section_label)
    }

    private class RowVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val query: TextView = itemView.findViewById(R.id.history_query)
        val remove: ImageView = itemView.findViewById(R.id.history_remove)
    }

    override fun getItemCount() = queries.size + 1 // + header row

    override fun getItemViewType(position: Int) =
        if (position == 0) TYPE_HEADER else TYPE_ROW

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER)
            HeaderVH(inflater.inflate(R.layout.rv_discover_header, parent, false))
        else
            RowVH(inflater.inflate(R.layout.row_history, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is HeaderVH) {
            holder.label.text = holder.label.context.getString(R.string.search_history_title)
            return
        }
        holder as RowVH
        val query = queries[position - 1]
        holder.query.text = query
        holder.query.typeface =
            Typeface.createFromAsset(holder.query.context.assets, "fonts/inter.otf")
        holder.itemView.setOnClickListener { onRowClick(query) }
        holder.remove.setOnClickListener {
            val adapterPos = holder.bindingAdapterPosition
            if (adapterPos == RecyclerView.NO_POSITION) return@setOnClickListener
            val row = adapterPos - 1 // header offset
            if (row !in queries.indices) return@setOnClickListener
            val removed = queries.removeAt(row)
            notifyItemRemoved(adapterPos)
            notifyItemRangeChanged(adapterPos, queries.size - adapterPos + 1)
            onRemove(removed)
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_ROW = 1
    }
}
