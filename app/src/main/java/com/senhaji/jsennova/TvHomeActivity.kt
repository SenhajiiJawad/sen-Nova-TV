package com.senhaji.jsennova

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.firebase.firestore.FirebaseFirestore

class TvHomeActivity : AppCompatActivity() {

    private val db by lazy { FirebaseFirestore.getInstance() }
    private var player: ExoPlayer? = null

    private lateinit var rvGroups: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private lateinit var playerBar: LinearLayout
    private lateinit var playerView: PlayerView
    private lateinit var tvNowPlaying: TextView
    private lateinit var btnSwitchServer: Button
    private lateinit var btnToggleQuality: Button
    private lateinit var btnChangeCode: Button

    private val groups = mutableListOf<GroupItem>()
    private val allChannels = mutableListOf<ChannelItem>()
    private val filteredChannels = mutableListOf<ChannelItem>()

    private var selectedGroupName: String? = null
    private var currentChannel: ChannelItem? = null
    private var preferHd = true
    private var serverIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tv_home)

        rvGroups = findViewById(R.id.rvGroups)
        rvChannels = findViewById(R.id.rvChannels)
        playerBar = findViewById(R.id.playerBar)
        playerView = findViewById(R.id.playerView)
        tvNowPlaying = findViewById(R.id.tvNowPlaying)
        btnSwitchServer = findViewById(R.id.btnSwitchServer)
        btnToggleQuality = findViewById(R.id.btnToggleQuality)
        btnChangeCode = findViewById(R.id.btnChangeCode)

        rvGroups.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvChannels.layoutManager = GridLayoutManager(this, 5)

        player = ExoPlayer.Builder(this).build()
        playerView.player = player

        btnSwitchServer.setOnClickListener {
            val ch = currentChannel ?: return@setOnClickListener
            val list = ch.serversFor(preferHd)
            if (list.isNotEmpty()) {
                serverIndex = (serverIndex + 1) % list.size
                playUrl(list[serverIndex])
            }
        }

        btnToggleQuality.setOnClickListener {
            preferHd = !preferHd
            btnToggleQuality.text = if (preferHd) getString(R.string.quality_hd) else getString(R.string.quality_sd)
            serverIndex = 0
            currentChannel?.let { playChannel(it) }
        }

        btnChangeCode.setOnClickListener {
            getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE).edit().remove("code8").apply()
            startActivity(Intent(this, GateActivity::class.java).putExtra("force_code", true))
            finish()
        }

        loadGroupsAndChannels()
    }

    private fun loadGroupsAndChannels() {
        db.collection("public_data").document("settings").get()
            .addOnSuccessListener { doc ->
                val enabled = doc.getBoolean("appEnabled") ?: true
                if (!enabled) {
                    startActivity(Intent(this, GateActivity::class.java))
                    finish()
                    return@addOnSuccessListener
                }
                groups.clear()
                groups.add(GroupItem(id = "all", name = getString(R.string.all_groups)))

                val rawGroups = doc.get("groups") as? List<*> ?: emptyList<Any>()
                for (item in rawGroups) {
                    val m = item as? Map<*, *> ?: continue
                    val name = (m["name"] as? String).orEmpty().trim()
                    if (name.isNotEmpty()) {
                        groups.add(
                            GroupItem(
                                id = (m["id"] as? String).orEmpty(),
                                name = name,
                                icon = (m["icon"] as? String).orEmpty(),
                                tier = (m["tier"] as? String) ?: "free"
                            )
                        )
                    }
                }
                rvGroups.adapter = GroupAdapter(groups) { item ->
                    selectedGroupName = if (item.id == "all") null else item.name
                    applyFilter()
                }
            }

        val merged = LinkedHashMap<String, ChannelItem>()
        loadChunked("public_data", "catalog_free", merged) {
            loadChunked("paid_data", "catalog_paid", merged) {
                allChannels.clear()
                allChannels.addAll(merged.values)
                applyFilter()
            }
        }
    }

    private fun loadChunked(
        col: String,
        prefix: String,
        target: LinkedHashMap<String, ChannelItem>,
        onDone: () -> Unit
    ) {
        db.collection(col).document("${prefix}_meta").get()
            .addOnSuccessListener { meta ->
                val count = (meta.getLong("chunkCount") ?: 0L).toInt()
                if (count <= 0) {
                    db.collection(col).document(prefix).get()
                        .addOnSuccessListener { single ->
                            mergeRawChannels(single.get("channels"), target)
                            onDone()
                        }
                        .addOnFailureListener { onDone() }
                    return@addOnSuccessListener
                }
                var done = 0
                for (i in 0 until count) {
                    db.collection(col).document("${prefix}_$i").get()
                        .addOnSuccessListener { chunk ->
                            mergeRawChannels(chunk.get("channels"), target)
                        }
                        .addOnCompleteListener {
                            done++
                            if (done >= count) onDone()
                        }
                }
            }
            .addOnFailureListener { onDone() }
    }

    private fun mergeRawChannels(raw: Any?, target: LinkedHashMap<String, ChannelItem>) {
        val list = raw as? List<*> ?: return
        for (item in list) {
            val m = item as? Map<*, *> ?: continue
            val id = (m["id"] as? String).orEmpty().ifEmpty { (m["name"] as? String).orEmpty() }
            if (id.isEmpty()) continue
            val sd = (m["sdServers"] as? List<*>).orEmpty().mapNotNull { it as? String }
            val hd = (m["hdServers"] as? List<*>).orEmpty().mapNotNull { it as? String }
            val existing = target[id]
            if (existing == null) {
                target[id] = ChannelItem(
                    id = id,
                    name = (m["name"] as? String).orEmpty(),
                    group = (m["group"] as? String) ?: "عام",
                    logo = (m["logo"] as? String).orEmpty(),
                    flag = (m["flag"] as? String).orEmpty(),
                    sdServers = sd.toMutableList(),
                    hdServers = hd.toMutableList()
                )
            } else {
                sd.forEach { if (it !in existing.sdServers) existing.sdServers.add(it) }
                hd.forEach { if (it !in existing.hdServers) existing.hdServers.add(it) }
            }
        }
    }

    private fun applyFilter() {
        filteredChannels.clear()
        val sel = selectedGroupName
        if (sel == null) {
            filteredChannels.addAll(allChannels)
        } else {
            filteredChannels.addAll(allChannels.filter { it.group.equals(sel, ignoreCase = true) })
        }
        rvChannels.adapter = ChannelAdapter(filteredChannels) { ch ->
            currentChannel = ch
            serverIndex = 0
            playChannel(ch)
        }
    }

    private fun playChannel(ch: ChannelItem) {
        val list = ch.serversFor(preferHd)
        if (list.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_stream), Toast.LENGTH_SHORT).show()
            return
        }
        playerBar.visibility = View.VISIBLE
        tvNowPlaying.text = "${ch.name} (${if (preferHd) "HD" else "SD"} • ${serverIndex + 1}/${list.size})"
        playUrl(list[serverIndex % list.size])
    }

    private fun playUrl(url: String) {
        player?.apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
    }
}

private class GroupAdapter(
    private val items: List<GroupItem>,
    private val onClick: (GroupItem) -> Unit
) : RecyclerView.Adapter<GroupAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.ivGroupIcon)
        val name: TextView = v.findViewById(R.id.tvGroupName)
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_group, parent, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.name.text = item.name
        if (item.icon.isNotEmpty()) holder.icon.load(item.icon) else holder.icon.setImageDrawable(null)
        holder.itemView.setOnClickListener { onClick(item) }
    }
}

private class ChannelAdapter(
    private val items: List<ChannelItem>,
    private val onClick: (ChannelItem) -> Unit
) : RecyclerView.Adapter<ChannelAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val logo: ImageView = v.findViewById(R.id.ivLogo)
        val name: TextView = v.findViewById(R.id.tvName)
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.name.text = item.name
        if (item.logo.isNotEmpty()) holder.logo.load(item.logo) else holder.logo.setImageDrawable(null)
        holder.itemView.setOnClickListener { onClick(item) }
    }
}
