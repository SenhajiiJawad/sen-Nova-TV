package com.senhaji.jsennova

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var tvDate: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvTotal: TextView

    private val clockRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            val currentLocale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
            tvDate.text = SimpleDateFormat("EEEE، d MMMM yyyy", currentLocale).format(now)
            tvTime.text = SimpleDateFormat("HH:mm:ss", Locale.US).format(now)
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        tvDate = findViewById(R.id.tvDate)
        tvTime = findViewById(R.id.tvTime)
        tvTotal = findViewById(R.id.tvChannelTotal)

        val btnLive = findViewById<View>(R.id.btnLiveTv)
        btnLive.setOnClickListener {
            val target = if (Prefs.getThemeMode(this) == Prefs.THEME_GRID) {
                GridTvActivity::class.java
            } else {
                LiveTvActivity::class.java
            }
            startActivity(Intent(this, target))
        }
        btnLive.requestFocus()

        findViewById<View>(R.id.btnGridTv).setOnClickListener {
            startActivity(Intent(this, GridTvActivity::class.java))
        }
        findViewById<View>(R.id.btnMovies).setOnClickListener {
            Toast.makeText(this, getString(R.string.coming_soon, getString(R.string.movies)), Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.btnSeries).setOnClickListener {
            Toast.makeText(this, getString(R.string.coming_soon, getString(R.string.series)), Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.btnSports).setOnClickListener {
            val i = Intent(this, LiveTvActivity::class.java)
            i.putExtra("search_filter", "sport")
            startActivity(i)
        }
        findViewById<View>(R.id.btnRefresh).setOnClickListener { loadCatalog(force = true) }
        findViewById<View>(R.id.btnSubscribe).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FirebaseRepo.SUBSCRIBE_URL)))
        }
        findViewById<View>(R.id.btnExit).setOnClickListener { finishAffinity() }
        findViewById<View>(R.id.btnTheme).setOnClickListener { showThemeDialog() }
        findViewById<View>(R.id.btnLanguage).setOnClickListener { showLanguageDialog() }

        loadCatalog(force = false)
    }

    private fun showThemeDialog() {
        val items = arrayOf(getString(R.string.theme_classic), getString(R.string.theme_grid))
        val checked = if (Prefs.getThemeMode(this) == Prefs.THEME_GRID) 1 else 0
        AlertDialog.Builder(this, R.style.JsenNovaDialog)
            .setTitle(getString(R.string.choose_theme))
            .setSingleChoiceItems(items, checked) { dialog, which ->
                Prefs.setThemeMode(this, if (which == 1) Prefs.THEME_GRID else Prefs.THEME_CLASSIC)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showLanguageDialog() {
        val languages = arrayOf("العربية", "Français", "English", "Español")
        val codes = arrayOf("ar", "fr", "en", "es")
        val currentTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val checkedIndex = codes.indexOfFirst { currentTag.startsWith(it) }.takeIf { it >= 0 } ?: 0
        AlertDialog.Builder(this, R.style.JsenNovaDialog)
            .setTitle(getString(R.string.choose_language))
            .setSingleChoiceItems(languages, checkedIndex) { dialog, which ->
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(codes[which]))
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun loadCatalog(force: Boolean) {
        tvTotal.text = getString(R.string.loading_channels)
        scope.launch {
            val list = FirebaseRepo.loadCatalog(this@HomeActivity, force)
            tvTotal.text = if (list.isNotEmpty()) {
                getString(R.string.channels_ready, list.size)
            } else {
                getString(R.string.server_error)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(clockRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(clockRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
