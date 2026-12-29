package com.senhaji.jsennova

import android.app.AlertDialog
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ServerStream(
    val label: String,
    val quality: String,
    val url: String
)

data class TvChannelItem(
    val id: String,
    val name: String,
    val group: String,
    val flagCode: String,
    val logoUrl: String?,
    val servers: List<ServerStream>,
    val supportsCatchup: Boolean = false
)

class TvHomeActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var ivBackdrop: ImageView
    private lateinit var layoutBrowseRoot: LinearLayout
    private lateinit var playerContainer: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var layoutBuffering: LinearLayout
    private lateinit var tvBufferingStatus: TextView
    private lateinit var btnTouchBack: ImageButton
    private lateinit var layoutCenterControls: LinearLayout
    private lateinit var btnRewindCatchup: ImageButton
    private lateinit var btnMuteToggle: ImageButton
    private lateinit var btnForwardCatchup: ImageButton
    private lateinit var layoutOverlayBottom: LinearLayout
    private lateinit var tvOverlayTitle: TextView
    private lateinit var tvOverlayGroup: TextView
    private lateinit var tvDateTime: TextView
    private lateinit var rvGroups: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private lateinit var rvServers: RecyclerView
    private lateinit var rvOverlayChannels: RecyclerView

    private lateinit var player: ExoPlayer
    private val uiHandler = Handler(Looper.getMainLooper())
    private var toneGen: ToneGenerator? = null

    private var remoteSoundEnabled = true
    private var isMuted = false
    private var favoritesOnly = false
    private var preferHd = true
    private var isUserInteractingWithOverlay = false
    private var selectedGroup = "All"
    private var playingIndex = -1
    private var serverIndex = 0
    private var currentChannel: TvChannelItem? = null

    private val favoriteIds = mutableSetOf<String>()
    private val allChannels = mutableListOf<TvChannelItem>()
    private val visibleChannels = mutableListOf<TvChannelItem>()
    private val groupsList = mutableListOf("All", "Favoris")

    private lateinit var groupAdapter: SimpleChipAdapter
    private lateinit var channelAdapter: ChannelGridAdapter
    private lateinit var serverAdapter: ServerCircleAdapter
    private lateinit var overlayChannelAdapter: OverlayChannelAdapter

    private val hideOverlayRunnable = Runnable {
        if (isUserInteractingWithOverlay) {
            bumpOverlayTimer()
            return@Runnable
        }
        layoutOverlayBottom.visibility = View.GONE
        layoutCenterControls.visibility = View.GONE
        btnTouchBack.visibility = View.GONE
    }

    private val clockRunnable = object : Runnable {
        override fun run() {
            val sdf = SimpleDateFormat("EEE dd MMM  HH:mm", Locale.getDefault())
            tvDateTime.text = sdf.format(Date())
            uiHandler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveMode()
        setContentView(R.layout.activity_tv_home)

        bindViews()
        initSound()
        loadFavorites()
        setupLists()
        setupPlayer()
        setupActions()
        loadChannelsFromFirestore()
        uiHandler.post(clockRunnable)
    }

    private fun bindViews() {
        drawerLayout = findViewById(R.id.drawerLayout)
        ivBackdrop = findViewById(R.id.ivBackdrop)
        layoutBrowseRoot = findViewById(R.id.layoutBrowseRoot)
        playerContainer = findViewById(R.id.playerContainer)
        playerView = findViewById(R.id.playerView)
        layoutBuffering = findViewById(R.id.layoutBuffering)
        tvBufferingStatus = findViewById(R.id.tvBufferingStatus)
        btnTouchBack = findViewById(R.id.btnTouchBack)
        layoutCenterControls = findViewById(R.id.layoutCenterControls)
        btnRewindCatchup = findViewById(R.id.btnRewindCatchup)
        btnMuteToggle = findViewById(R.id.btnMuteToggle)
        btnForwardCatchup = findViewById(R.id.btnForwardCatchup)
        layoutOverlayBottom = findViewById(R.id.layoutOverlayBottom)
        tvOverlayTitle = findViewById(R.id.tvOverlayTitle)
        tvOverlayGroup = findViewById(R.id.tvOverlayGroup)
        tvDateTime = findViewById(R.id.tvDateTime)
        rvGroups = findViewById(R.id.rvGroups)
        rvChannels = findViewById(R.id.rvChannels)
        rvServers = findViewById(R.id.rvServers)
        rvOverlayChannels = findViewById(R.id.rvOverlayChannels)

        ivBackdrop.setImageResource(R.drawable.bg_nova_wallpaper)
    }

    private fun initSound() {
        val prefs = getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE)
        remoteSoundEnabled = prefs.getBoolean("remote_sound", true)
        toneGen = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 28)
        } catch (_: Exception) {
            null
        }
    }

    private fun playRemoteTick() {
        if (remoteSoundEnabled) {
            try {
                toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 35)
            } catch (_: Exception) {
            }
        }
    }

    private fun loadFavorites() {
        val prefs = getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE)
        favoriteIds.clear()
        favoriteIds.addAll(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
    }

    private fun setupLists() {
        groupAdapter = SimpleChipAdapter(groupsList) { group ->
            favoritesOnly = (group == "Favoris")
            selectedGroup = group
            applyFilters()
        }
        rvGroups.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvGroups.adapter = groupAdapter

        channelAdapter = ChannelGridAdapter(visibleChannels, { playingIndex }) { idx, item ->
            playChannelAt(idx, item)
        }
        rvChannels.layoutManager = GridLayoutManager(this, 8)
        rvChannels.adapter = channelAdapter

        serverAdapter = ServerCircleAdapter(emptyList(), { serverIndex }) { srvIdx ->
            serverIndex = srvIdx
            currentChannel?.let { startServerStream(it, srvIdx) }
            bumpOverlayTimer()
        }
        rvServers.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvServers.adapter = serverAdapter

        overlayChannelAdapter = OverlayChannelAdapter(visibleChannels, { playingIndex }) { idx, item ->
            playChannelAt(idx, item)
        }
        rvOverlayChannels.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvOverlayChannels.adapter = overlayChannelAdapter

        rvOverlayChannels.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                isUserInteractingWithOverlay = newState != RecyclerView.SCROLL_STATE_IDLE
                if (playerContainer.visibility == View.VISIBLE) {
                    bumpOverlayTimer()
                }
            }
        })
    }

    private fun setupPlayer() {
        player = ExoPlayer.Builder(this).build()
        playerView.player = player
        playerView.useController = false

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        layoutBuffering.visibility = View.VISIBLE
                        tvBufferingStatus.text = "جاري التحديث..."
                    }
                    Player.STATE_READY -> {
                        layoutBuffering.visibility = View.GONE
                    }
                    Player.STATE_ENDED, Player.STATE_IDLE -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val ch = currentChannel ?: return
                val nextIdx = serverIndex + 1
                if (nextIdx < ch.servers.size) {
                    serverIndex = nextIdx
                    tvBufferingStatus.text = "تحويل إلى سيرفر ${nextIdx + 1}..."
                    layoutBuffering.visibility = View.VISIBLE
                    startServerStream(ch, nextIdx)
                } else {
                    layoutBuffering.visibility = View.GONE
                    Toast.makeText(this@TvHomeActivity, "تعذر تشغيل القناة من كل السيرفرات", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun setupActions() {
        findViewById<ImageButton>(R.id.btnDrawerMenu).setOnClickListener {
            playRemoteTick()
            drawerLayout.openDrawer(GravityCompat.START)
        }

        findViewById<ImageButton>(R.id.btnRefresh).setOnClickListener {
            playRemoteTick()
            loadChannelsFromFirestore()
        }

        findViewById<ImageButton>(R.id.btnSearch).setOnClickListener {
            playRemoteTick()
            showSearchDialog()
        }

        val btnSoundDrawer = findViewById<Button>(R.id.btnDrawerSoundToggle)
        btnSoundDrawer.text = if (remoteSoundEnabled) "صوت الريموت: مفعل" else "صوت الريموت: متوقف"
        btnSoundDrawer.setOnClickListener {
            remoteSoundEnabled = !remoteSoundEnabled
            getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE)
                .edit().putBoolean("remote_sound", remoteSoundEnabled).apply()
            btnSoundDrawer.text = if (remoteSoundEnabled) "صوت الريموت: مفعل" else "صوت الريموت: متوقف"
            playRemoteTick()
        }

        findViewById<Button>(R.id.btnDrawerFavorites).setOnClickListener {
            favoritesOnly = true
            selectedGroup = "Favoris"
            applyFilters()
            drawerLayout.closeDrawer(GravityCompat.START)
        }

        findViewById<Button>(R.id.btnDrawerRefresh).setOnClickListener {
            loadChannelsFromFirestore()
            drawerLayout.closeDrawer(GravityCompat.START)
        }

        playerView.setOnClickListener { toggleTouchOverlays() }
        playerContainer.setOnClickListener { toggleTouchOverlays() }

        btnTouchBack.setOnClickListener { exitFullscreenPlayer() }

        btnMuteToggle.setOnClickListener {
            isMuted = !isMuted
            player.volume = if (isMuted) 0f else 1f
            btnMuteToggle.setImageResource(
                if (isMuted) android.R.drawable.ic_lock_silent_mode
                else android.R.drawable.ic_lock_silent_mode_off
            )
            bumpOverlayTimer()
        }

        btnRewindCatchup.setOnClickListener {
            seekCatchup(-10 * 60_000L)
            bumpOverlayTimer()
        }

        btnForwardCatchup.setOnClickListener {
            seekCatchup(10 * 60_000L)
            bumpOverlayTimer()
        }
    }

    private fun toggleTouchOverlays() {
        val controlsVisible = layoutCenterControls.visibility == View.VISIBLE
        if (controlsVisible) {
            layoutCenterControls.visibility = View.GONE
            btnTouchBack.visibility = View.GONE
            bumpOverlayTimer()
        } else {
            showPlayerOverlays(touchMode = true)
        }
    }

    private fun seekCatchup(deltaMs: Long) {
        val ch = currentChannel
        if (ch?.supportsCatchup == true && player.duration > 0) {
            val target = (player.currentPosition + deltaMs).coerceIn(0L, player.duration)
            player.seekTo(target)
        } else {
            Toast.makeText(this, "هذه القناة لا تدعم الرجوع الزمني", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply { hint = "اسم القناة..." }
        AlertDialog.Builder(this)
            .setTitle("بحث عن قناة")
            .setView(input)
            .setPositiveButton("بحث") { _, _ ->
                val q = input.text.toString().trim().lowercase(Locale.getDefault())
                visibleChannels.clear()
                if (q.isEmpty()) {
                    applyFilters()
                } else {
                    visibleChannels.addAll(allChannels.filter { it.name.lowercase(Locale.getDefault()).contains(q) })
                    syncPlayingIndexWithCurrentChannel()
                    channelAdapter.notifyDataSetChanged()
                    overlayChannelAdapter.notifyDataSetChanged()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun loadChannelsFromFirestore() {
        FirebaseFirestore.getInstance()
            .collection("channels")
            .get()
            .addOnSuccessListener { snap ->
                allChannels.clear()
                val dynamicGroups = linkedSetOf("All", "Favoris")
                for (doc in snap.documents) {
                    val name = doc.getString("name") ?: continue
                    val group = doc.getString("group") ?: "General"
                    val flag = doc.getString("flag") ?: doc.getString("countryCode") ?: group.take(2).uppercase()
                    val logo = doc.getString("logo")
                    val catchup = doc.getBoolean("catchup") ?: false

                    val parsedServers = mutableListOf<ServerStream>()
                    val rawServers = doc.get("servers")
                    if (rawServers is Iterable<*>) {
                        for (entry in rawServers) {
                            val map = entry as? Map<*, *> ?: continue
                            val url = map["url"] as? String
                            if (url.isNullOrBlank()) continue
                            val quality = (map["quality"] as? String)?.uppercase(Locale.getDefault()) ?: "HD"
                            val label = (map["label"] as? String) ?: "1"
                            parsedServers.add(ServerStream(label, quality, url))
                        }
                    }

                    val servers = if (parsedServers.isNotEmpty()) {
                        parsedServers
                    } else {
                        val fallbackUrl = doc.getString("url")
                        if (fallbackUrl.isNullOrBlank()) continue
                        listOf(ServerStream("1", "HD", fallbackUrl))
                    }

                    dynamicGroups.add(group)
                    allChannels.add(TvChannelItem(doc.id, name, group, flag, logo, servers, catchup))
                }
                groupsList.clear()
                groupsList.addAll(dynamicGroups)
                groupAdapter.notifyDataSetChanged()
                applyFilters()
            }
            .addOnFailureListener {
                Toast.makeText(this, "تعذر تحميل القنوات", Toast.LENGTH_SHORT).show()
            }
    }

    private fun syncPlayingIndexWithCurrentChannel() {
        val activeId = currentChannel?.id ?: return
        val found = visibleChannels.indexOfFirst { it.id == activeId }
        if (found >= 0) {
            playingIndex = found
        }
    }

    private fun applyFilters() {
        val prevId = currentChannel?.id
        visibleChannels.clear()
        val filtered = when {
            favoritesOnly || selectedGroup == "Favoris" -> allChannels.filter { favoriteIds.contains(it.id) }
            selectedGroup == "All" -> allChannels
            else -> allChannels.filter { it.group == selectedGroup }
        }
        visibleChannels.addAll(filtered)
        playingIndex = if (prevId != null) {
            val idx = visibleChannels.indexOfFirst { it.id == prevId }
            if (idx >= 0) idx else playingIndex.coerceIn(-1, visibleChannels.lastIndex)
        } else {
            -1
        }

        channelAdapter.notifyDataSetChanged()
        overlayChannelAdapter.notifyDataSetChanged()
    }

    private fun playChannelAt(index: Int, channel: TvChannelItem) {
        val prevPlaying = playingIndex
        playingIndex = index
        currentChannel = channel
        serverIndex = if (preferHd) 0 else (channel.servers.indexOfFirst { it.quality == "SD" }.takeIf { it >= 0 } ?: 0)

        if (prevPlaying >= 0 && prevPlaying < visibleChannels.size) {
            channelAdapter.notifyItemChanged(prevPlaying)
            overlayChannelAdapter.notifyItemChanged(prevPlaying)
        }
        if (index >= 0 && index < visibleChannels.size) {
            channelAdapter.notifyItemChanged(index)
            overlayChannelAdapter.notifyItemChanged(index)
        }

        layoutBrowseRoot.visibility = View.GONE
        playerContainer.visibility = View.VISIBLE
        tvOverlayTitle.text = channel.name
        tvOverlayGroup.text = channel.group

        serverAdapter.submitList(channel.servers)
        startServerStream(channel, serverIndex)
        showPlayerOverlays(touchMode = false)
    }

    private fun startServerStream(channel: TvChannelItem, srvIdx: Int) {
        val servers = channel.servers
        if (servers.isEmpty()) return
        val safeIdx = srvIdx.coerceIn(0, servers.lastIndex)
        serverIndex = safeIdx
        serverAdapter.notifyDataSetChanged()

        layoutBuffering.visibility = View.VISIBLE
        tvBufferingStatus.text = "جاري التحديث... سيرفر ${safeIdx + 1}"
        player.setMediaItem(MediaItem.fromUri(servers[safeIdx].url))
        player.prepare()
        player.playWhenReady = true
    }

    private fun showPlayerOverlays(touchMode: Boolean) {
        layoutOverlayBottom.visibility = View.VISIBLE
        layoutCenterControls.visibility = if (touchMode) View.VISIBLE else View.GONE
        btnTouchBack.visibility = if (touchMode) View.VISIBLE else View.GONE

        syncPlayingIndexWithCurrentChannel()
        if (playingIndex >= 0 && playingIndex < visibleChannels.size) {
            rvOverlayChannels.scrollToPosition(playingIndex)
            rvOverlayChannels.post {
                val vh = rvOverlayChannels.findViewHolderForAdapterPosition(playingIndex)
                vh?.itemView?.requestFocus()
            }
        }
        bumpOverlayTimer()
    }

    private fun bumpOverlayTimer() {
        uiHandler.removeCallbacks(hideOverlayRunnable)
        uiHandler.postDelayed(hideOverlayRunnable, 5_000L)
    }

    private fun exitFullscreenPlayer() {
        isUserInteractingWithOverlay = false
        uiHandler.removeCallbacks(hideOverlayRunnable)
        player.stop()
        playerContainer.visibility = View.GONE
        layoutBrowseRoot.visibility = View.VISIBLE
        syncPlayingIndexWithCurrentChannel()
        if (playingIndex >= 0 && playingIndex < visibleChannels.size) {
            rvChannels.scrollToPosition(playingIndex)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (playerContainer.visibility == View.VISIBLE) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    isUserInteractingWithOverlay = true
                    bumpOverlayTimer()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isUserInteractingWithOverlay = false
                    bumpOverlayTimer()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    playRemoteTick()
                    if (playerContainer.visibility == View.VISIBLE && layoutOverlayBottom.visibility != View.VISIBLE) {
                        showPlayerOverlays(touchMode = false)
                        return true
                    }
                    if (playerContainer.visibility == View.VISIBLE) {
                        bumpOverlayTimer()
                    }
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        drawerLayout.closeDrawer(GravityCompat.START)
                        return true
                    }
                    if (playerContainer.visibility == View.VISIBLE) {
                        exitFullscreenPlayer()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(hideOverlayRunnable)
        uiHandler.removeCallbacks(clockRunnable)
        player.release()
        toneGen?.release()
        super.onDestroy()
    }

    private class SimpleChipAdapter(
        private val items: List<String>,
        private val onClick: (String) -> Unit
    ) : RecyclerView.Adapter<SimpleChipAdapter.VH>() {
        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                setBackgroundResource(R.drawable.bg_tv_control_btn)
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 13f
                isFocusable = true
                setPadding(28, 14, 28, 14)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 12, 0) }
            }
            return VH(tv)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val label = items[position]
            holder.tv.text = label
            holder.tv.setOnClickListener { onClick(label) }
        }
        override fun getItemCount(): Int = items.size
    }

    private class ChannelGridAdapter(
        private val items: List<TvChannelItem>,
        private val activeIndexProvider: () -> Int,
        private val onClick: (Int, TvChannelItem) -> Unit
    ) : RecyclerView.Adapter<ChannelGridAdapter.VH>() {
        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                setBackgroundResource(R.drawable.bg_card_state)
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 11f
                maxLines = 2
                isFocusable = true
                setPadding(10, 12, 10, 12)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    118
                ).apply { setMargins(4, 4, 4, 4) }
            }
            return VH(tv)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.tv.text = "${position + 1}. ${item.name}"
            holder.tv.isActivated = (position == activeIndexProvider())
            holder.tv.setOnClickListener { onClick(position, item) }
        }
        override fun getItemCount(): Int = items.size
    }

    private class ServerCircleAdapter(
        private var items: List<ServerStream>,
        private val activeServerProvider: () -> Int,
        private val onClick: (Int) -> Unit
    ) : RecyclerView.Adapter<ServerCircleAdapter.VH>() {
        fun submitList(newItems: List<ServerStream>) {
            items = newItems
            notifyDataSetChanged()
        }
        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                setBackgroundResource(R.drawable.bg_server_circle)
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 11f
                gravity = Gravity.CENTER
                isFocusable = true
                layoutParams = RecyclerView.LayoutParams(92, 52).apply { setMargins(0, 0, 10, 0) }
            }
            return VH(tv)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val srv = items[position]
            holder.tv.text = "${srv.label} ${srv.quality}"
            holder.tv.isActivated = (position == activeServerProvider())
            holder.tv.setOnClickListener { onClick(position) }
        }
        override fun getItemCount(): Int = items.size
    }

    private class OverlayChannelAdapter(
        private val items: List<TvChannelItem>,
        private val activeIndexProvider: () -> Int,
        private val onClick: (Int, TvChannelItem) -> Unit
    ) : RecyclerView.Adapter<OverlayChannelAdapter.VH>() {
        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val inflated = runCatching {
                LayoutInflater.from(parent.context).inflate(R.layout.item_overlay_channel, parent, false)
            }.getOrNull()
            val tv: TextView = when (inflated) {
                is TextView -> inflated
                else -> TextView(parent.context).apply {
                    setBackgroundResource(R.drawable.bg_card_state)
                    setTextColor(0xFFFFFFFF.toInt())
                    textSize = 12f
                    gravity = Gravity.CENTER
                    isFocusable = true
                    layoutParams = RecyclerView.LayoutParams(170, 96).apply { setMargins(0, 0, 10, 0) }
                }
            }
            return VH(tv)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.tv.text = "${position + 1}. ${item.name}"
            holder.tv.isActivated = (position == activeIndexProvider())
            holder.tv.setOnClickListener { onClick(position, item) }
        }
        override fun getItemCount(): Int = items.size
    }
}
