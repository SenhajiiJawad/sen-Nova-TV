package com.senhaji.jsennova

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LiveTvActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var allChannels: List<JsenChannel> = emptyList()
    private var filteredChannels: List<JsenChannel> = emptyList()
    private var currentGroupId: String = "all"
    private var currentChannel: JsenChannel? = null
    private var currentServerList: List<String> = emptyList()
    private var currentServerIndex: Int = 0
    private var isFullscreen: Boolean = false

    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var topNav: View
    private lateinit var rvCountries: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private lateinit var divider1: View
    private lateinit var divider2: View
    private lateinit var infoBar: View
    private lateinit var playerSection: View
    private lateinit var loadingOverlay: View
    private lateinit var tvError: TextView
    private lateinit var tvCurrentChannel: TextView
    private lateinit var tvCurrentMeta: TextView
    private lateinit var tvClock: TextView
    private lateinit var btnFav: TextView
    private lateinit var serverRow: LinearLayout
    private lateinit var etSearch: EditText

    private val clockRunnable = object : Runnable {
        override fun run() {
            tvClock.text = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_tv)

        topNav = findViewById(R.id.topNav)
        rvCountries = findViewById(R.id.rvCountries)
        rvChannels = findViewById(R.id.rvChannels)
        divider1 = findViewById(R.id.divider1)
        divider2 = findViewById(R.id.divider2)
        infoBar = findViewById(R.id.infoBar)
        playerSection = findViewById(R.id.playerSection)
        loadingOverlay = findViewById(R.id.loadingOverlay)
        tvError = findViewById(R.id.tvErrorOverlay)
        tvCurrentChannel = findViewById(R.id.tvCurrentChannel)
        tvCurrentMeta = findViewById(R.id.tvCurrentMeta)
        tvClock = findViewById(R.id.tvLiveClock)
        btnFav = findViewById(R.id.btnFav)
        serverRow = findViewById(R.id.serverRow)
        etSearch = findViewById(R.id.etSearch)

        findViewById<View>(R.id.navHome).setOnClickListener { finish() }
        findViewById<View>(R.id.btnFullscreen).setOnClickListener { toggleFullscreen(!isFullscreen) }
        findViewById<View>(R.id.videoContainer).setOnClickListener { toggleFullscreen(!isFullscreen) }
        btnFav.setOnClickListener {
            val ch = currentChannel ?: return@setOnClickListener
            val added = Prefs.toggleFavorite(this, ch.id)
            btnFav.text = if (added) getString(R.string.in_favorites) else getString(R.string.favorites)
            Toast.makeText(this, getString(if (added) R.string.added_fav else R.string.removed_fav), Toast.LENGTH_SHORT).show()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isFullscreen) toggleFullscreen(false) else finish()
            }
        })

        channelAdapter = ChannelAdapter(mutableListOf()) { ch, _ ->
            if (currentChannel?.id == ch.id) toggleFullscreen(!isFullscreen) else playChannel(ch, 0)
        }
        rvCountries.layoutManager = LinearLayoutManager(this)
        rvChannels.layoutManager = LinearLayoutManager(this)
        rvChannels.adapter = channelAdapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { applyFilter() }
            override fun afterTextChanged(s: Editable?) {}
        })

        initPlayer()

        intent.getStringExtra("search_filter")?.let { if (it.isNotBlank()) etSearch.setText(it) }
        scope.launch {
            allChannels = FirebaseRepo.loadCatalog(this@LiveTvActivity, false)
            applyFilter()
            val savedId = Prefs.getLastChannelId(this@LiveTvActivity)
            allChannels.firstOrNull { it.id == savedId }?.let { playChannel(it, Prefs.getLastServerIndex(this@LiveTvActivity)) }
        }
    }

    private fun initPlayer() {
        val playerView = findViewById<PlayerView>(R.id.playerView)
        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    loadingOverlay.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                    if (state == Player.STATE_READY) tvError.visibility = View.GONE
                }
                override fun onPlayerError(error: PlaybackException) {
                    if (currentServerIndex + 1 < currentServerList.size) playServerAt(currentServerIndex + 1)
                    else { loadingOverlay.visibility = View.GONE; tvError.visibility = View.VISIBLE }
                }
            })
        }
    }

    private fun applyFilter() {
        val q = etSearch.text.toString().trim().lowercase()
        val favs = Prefs.getFavorites(this)
        filteredChannels = allChannels.filter { ch ->
            if (q.isNotEmpty()) ch.name.lowercase().contains(q) || ch.group.lowercase().contains(q)
            else when (currentGroupId) {
                "all" -> true
                "favorites" -> favs.contains(ch.id)
                else -> ch.group == currentGroupId
            }
        }
        channelAdapter.submit(filteredChannels)
    }

    private fun playChannel(ch: JsenChannel, serverIdx: Int) {
        currentChannel = ch
        channelAdapter.activeChannelId = ch.id
        currentServerList = if (Prefs.isPro(this) && ch.hdServers.isNotEmpty()) ch.hdServers + ch.sdServers else ch.sdServers
        currentServerIndex = serverIdx.coerceIn(0, (currentServerList.size - 1).coerceAtLeast(0))
        Prefs.setLastSession(this, currentGroupId, ch.id, currentServerIndex)
        tvCurrentChannel.text = ch.name
        buildServerButtons()
        if (currentServerList.isNotEmpty()) playServerAt(currentServerIndex) else tvError.visibility = View.VISIBLE
    }

    private fun playServerAt(idx: Int) {
        currentServerIndex = idx
        tvCurrentMeta.text = "${currentChannel?.group ?: ""} • ${idx + 1}/${currentServerList.size}"
        loadingOverlay.visibility = View.VISIBLE
        tvError.visibility = View.GONE
        buildServerButtons()
        player?.apply {
            stop()
            setMediaItem(MediaItem.fromUri(currentServerList[idx]))
            prepare()
            playWhenReady = true
        }
    }

    private fun buildServerButtons() {
        serverRow.removeAllViews()
        for (i in 0 until currentServerList.size.coerceAtMost(6)) {
            val btn = TextView(this).apply {
                text = "S${i + 1}"
                textSize = 11f
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundResource(R.drawable.bg_server_btn)
                setPadding(18, 8, 18, 8)
                isFocusable = true
                isClickable = true
                isSelected = (i == currentServerIndex)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 8 }
                setOnClickListener { playServerAt(i) }
            }
            serverRow.addView(btn)
        }
    }

    private fun toggleFullscreen(full: Boolean) {
        isFullscreen = full
        val v = if (full) View.GONE else View.VISIBLE
        topNav.visibility = v
        rvCountries.visibility = v
        rvChannels.visibility = v
        divider1.visibility = v
        divider2.visibility = v
        infoBar.visibility = v
        (playerSection.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.weight = if (full) 100f else 50f
            playerSection.layoutParams = it
        }
    }

    override fun onResume() { super.onResume(); handler.post(clockRunnable) }
    override fun onPause() { handler.removeCallbacks(clockRunnable); player?.pause(); super.onPause() }
    override fun onDestroy() { scope.cancel(); player?.release(); player = null; super.onDestroy() }
}
