package com.senhaji.jsennova

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ChannelAdapter(
    private val items: MutableList<JsenChannel>,
    private val layoutRes: Int = R.layout.item_channel,
    private val onClick: (JsenChannel, Int) -> Unit
) : RecyclerView.Adapter<ChannelAdapter.VH>() {

    var activeChannelId: String = ""
        set(value) {
            val oldId = field
            field = value
            val oldIdx = items.indexOfFirst { it.id == oldId }
            val newIdx = items.indexOfFirst { it.id == value }
            if (oldIdx >= 0) notifyItemChanged(oldIdx)
            if (newIdx >= 0) notifyItemChanged(newIdx)
        }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvNum: TextView? = v.findViewById(R.id.tvChNum)
        val ivLogo: ImageView = v.findViewById(R.id.ivChLogo) ?: v.findViewById(R.id.ivGridChLogo)
        val tvName: TextView = v.findViewById(R.id.tvChName) ?: v.findViewById(R.id.tvGridChName)
        val tvBadge: TextView? = v.findViewById(R.id.tvChBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val ch = items[position]
        h.tvNum?.text = (position + 1).toString()
        h.tvName.text = ch.name
        ImageLoader.load(h.ivLogo, ch.logo.ifBlank { ch.flag })
        h.tvBadge?.text = when {
            ch.tier == "paid" -> "🔒"
            ch.hdServers.isNotEmpty() -> "HD"
            else -> ""
        }
        h.itemView.isSelected = (ch.id == activeChannelId)
        h.itemView.setOnClickListener {
            activeChannelId = ch.id
            onClick(ch, position)
        }
    }

    override fun getItemCount(): Int = items.size

    fun submit(newItems: List<JsenChannel>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }
}
