package com.senhaji.jsennova

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideOverlayRunnable = Runnable { setOverlaysVisible(false) }

    private lateinit var ivBackdrop: ImageView
    private lateinit var browseContainer: LinearLayout
    private lateinit var playerContainer: View
    private lateinit var playerView: PlayerView
    private lateinit var topOverlay: View
    private lateinit var bottomOverlay: View
    private lateinit var serversRow: LinearLayout
    private lateinit var tvOverlayTitle: TextView
    private lateinit var tvOverlayGroup: TextView
    private lateinit var btnQualityOverlay: Button
    private lateinit var btnExitFullscreen: Button
    private lateinit var rvGroups: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private lateinit var rvOverlayChannels: RecyclerView

    private val groups = mutableListOf<GroupItem>()
    private val allChannels = mutableListOf<ChannelItem>()
    private val filteredChannels = mutableListOf<ChannelItem>()
    private val groupOverlayChannels = mutableListOf<ChannelItem>()

    private var selectedGroupName: String? = null
    private var currentChannel: ChannelItem? = null
    private var playingChannelId: String? = null
    private var preferHd = true
    private var serverIndex = 0
    private var isFullscreenPlayer = false

    private var channelAdapter: ChannelAdapter? = null
    private var overlayAdapter: OverlayChannelAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
   enableImmersiveMode()
        setContentView(R.layout.activity_tv_home)

        ivBackdrop = findViewById(R.id.ivBackdrop)
        browseContainer = findViewById(R.id.layoutBrowseRoot)
        playerContainer = findViewById(R.id.playerContainer)
        playerView = findViewById(R.id.playerView)
        topOverlay = findViewById(R.id.layoutCenterControls)
        bottomOverlay = findViewById(R.id.layoutOverlayBottom)
        serversRow = findViewById(R.id.rvServers)
        tvOverlayTitle = findViewById(R.id.tvOverlayTitle)
        tvOverlayGroup = findViewById(R.id.tvOverlayGroup)
        btnQualityOverlay = findViewById(R.id.btnQualityOverlay)
        btnExitFullscreen = findViewById(R.id.btnTouchBack)
        rvGroups = findViewById(R.id.rvGroups)
        rvChannels = findViewById(R.id.rvChannels)
        rvOverlayChannels = findViewById(R.id.rvOverlayChannels)

        ivBackdrop.setImageResource(R.drawable.bg_nova_wallpaper)

        rvGroups.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvChannels.layoutManager = GridLayoutManager(this, 8)
        rvOverlayChannels.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        player = ExoPlayer.Builder(this).build()
        playerView.player = player
        playerView.useController = false

        playerView.setOnClickListener { bumpOverlayTimer() }
        playerContainer.setOnClickListener { bumpOverlayTimer() }

        btnQualityOverlay?.setOnClickListener {
            preferHd = !preferHd
            btnQualityOverlay?.text = if (preferHd) getString(R.string.quality_hd) else getString(R.string.quality_sd)
            serverIndex = 0
            currentChannel?.let { playChannelFullscreen(it) }
            bumpOverlayTimer()
        }

        btnExitFullscreen.setOnClickListener { exitFullscreenPlayer() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isFullscreenPlayer) exitFullscreenPlayer() else finish()
            }
        })

        loadGroupsAndChannels()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveMode()
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isFullscreenPlayer && event.action == KeyEvent.ACTION_DOWN) {
            bumpOverlayTimer()
        }
        return super.dispatchKeyEvent(event)
    }

    private fun bumpOverlayTimer() {
        setOverlaysVisible(true)
        uiHandler.removeCallbacks(hideOverlayRunnable)
        uiHandler.postDelayed(hideOverlayRunnable, 4500L)
    }

    private fun setOverlaysVisible(visible: Boolean) {
        val vis = if (visible) View.VISIBLE else View.GONE
        topOverlay.visibility = vis
        bottomOverlay.visibility = vis
    }

    private fun exitFullscreenPlayer() {
        isFullscreenPlayer = false
        uiHandler.removeCallbacks(hideOverlayRunnable)
        playerContainer.visibility = View.GONE
        browseContainer.visibility = View.VISIBLE
        enableImmersiveMode()
    }

    private fun loadGroupsAndChannels() {
        db.collection("public_data").document("settings").get()
            .addOnSuccessListener { doc ->
                val bgUrl = doc.getString("backgroundUrl").orEmpty().trim()
                if (bgUrl.isNotEmpty()) {
                    ivBackdrop.load(bgUrl) {
                        crossfade(true)
                        placeholder(R.drawable.bg_nova_wallpaper)
                        error(R.drawable.bg_nova_wallpaper)
                    }
                } else {
                    ivBackdrop.setImageResource(R.drawable.bg_nova_wallpaper)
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
            .addOnFailureListener {
                ivBackdrop.setImageResource(R.drawable.bg_nova_wallpaper)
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
        channelAdapter = ChannelAdapter(filteredChannels, { playingChannelId }) { ch ->
            currentChannel = ch
            serverIndex = 0
            playChannelFullscreen(ch)
        }
        rvChannels.adapter = channelAdapter
    }

    private fun playChannelFullscreen(ch: ChannelItem) {
        val servers = ch.serversFor(preferHd)
        if (servers.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_stream), Toast.LENGTH_SHORT).show()
            return
        }
        playingChannelId = ch.id
        channelAdapter?.notifyDataSetChanged()

        isFullscreenPlayer = true
        browseContainer.visibility = View.GONE
        playerContainer.visibility = View.VISIBLE
        enableImmersiveMode()

        rebuildServersRow(servers)
        rebuildOverlayGroupStrip(ch)
        playUrl(servers[serverIndex % servers.size])
        bumpOverlayTimer()
    }

    private fun rebuildServersRow(servers: List<String>) {
        serversRow.removeAllViews()
        tvOverlayTitle.text = "Serveurs • ${currentChannel?.name.orEmpty()}"
        val sizePx = (40 * resources.displayMetrics.density).toInt()
        val marginPx = (6 * resources.displayMetrics.density).toInt()

        servers.forEachIndexed { index, url ->
            val btn = Button(this).apply {
                text = "${index + 1}"
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 0)
                background = ContextCompat.getDrawable(this@TvHomeActivity, R.drawable.bg_server_circle)
                isSelected = (index == serverIndex)
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    marginEnd = marginPx
                }
                setOnClickListener {
                    serverIndex = index
                    rebuildServersRow(servers)
                    playUrl(url)
                    bumpOverlayTimer()
                }
            }
            serversRow.addView(btn)
        }
    }

    private fun rebuildOverlayGroupStrip(ch: ChannelItem) {
        groupOverlayChannels.clear()
        val sameGroup = allChannels.filter { it.group.equals(ch.group, ignoreCase = true) }
        groupOverlayChannels.addAll(if (sameGroup.isNotEmpty()) sameGroup else filteredChannels)
        tvOverlayGroup.text = ch.group
        overlayAdapter = OverlayChannelAdapter(groupOverlayChannels, { playingChannelId }) { nextCh ->
            currentChannel = nextCh
            serverIndex = 0
            playChannelFullscreen(nextCh)
        }
        rvOverlayChannels.adapter = overlayAdapter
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
        uiHandler.removeCallbacks(hideOverlayRunnable)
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
    private val currentPlayingId: () -> String?,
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
        holder.itemView.isActivated = (item.id == currentPlayingId())
        if (item.logo.isNotEmpty()) holder.logo.load(item.logo) else holder.logo.setImageDrawable(null)
        holder.itemView.setOnClickListener { onClick(item) }
    }
}

private class OverlayChannelAdapter(
    private val items: List<ChannelItem>,
    private val currentPlayingId: () -> String?,
    private val onClick: (ChannelItem) -> Unit
) : RecyclerView.Adapter<OverlayChannelAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val logo: ImageView = v.findViewById(R.id.ivOverlayLogo)
        val name: TextView = v.findViewById(R.id.tvOverlayName)
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_overlay_channel, parent, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.name.text = item.name
        holder.itemView.isActivated = (item.id == currentPlayingId())
        if (item.logo.isNotEmpty()) holder.logo.load(item.logo) else holder.logo.setImageDrawable(null)
        holder.itemView.setOnClickListener { onClick(item) }
    }
}
