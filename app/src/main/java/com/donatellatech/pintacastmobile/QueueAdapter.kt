package com.donatellatech.pintacastmobile

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Filas de la cola: toque = reproducir; asa = arrastrar para mover; deslizar = quitar. */
class QueueAdapter(
    private val onPlay: (Int) -> Unit,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
) : RecyclerView.Adapter<QueueAdapter.Holder>() {

    class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val index: TextView = v.findViewById(R.id.index)
        val title: TextView = v.findViewById(R.id.title)
        val detail: TextView = v.findViewById(R.id.detail)
        val drag: ImageView = v.findViewById(R.id.drag)
    }

    private val items = mutableListOf<QueueEntry>()
    private var current = -1

    @SuppressLint("NotifyDataSetChanged")
    fun submit(q: QueueState) {
        items.clear()
        items.addAll(q.items)
        current = q.current
        notifyDataSetChanged()
    }

    /** Mueve una fila mientras se arrastra (la cola real se actualiza al soltar). */
    fun moveLocal(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices) return
        items.add(to, items.removeAt(from))
        current = when {
            current == from -> to
            from < current && to >= current -> current - 1
            from > current && to <= current -> current + 1
            else -> current
        }
        notifyItemMoved(from, to)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_queue, parent, false))

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(h: Holder, position: Int) {
        val e = items[position]
        val ctx = h.itemView.context
        val isCurrent = position == current
        h.index.text = if (isCurrent) "▶" else (position + 1).toString()
        h.title.text = e.title
        h.title.setTypeface(null, if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
        val parts = mutableListOf<String>()
        if (!e.local) parts.add(ctx.getString(R.string.link))
        if (e.subtitles > 0) parts.add(ctx.resources.getQuantityString(R.plurals.subtitle_count, e.subtitles, e.subtitles))
        h.detail.text = parts.joinToString(" · ")
        h.detail.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onPlay(p)
        }
        h.drag.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) onStartDrag(h)
            false
        }
    }
}
