package com.senhaji.jsennova

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class GridTvActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var allChannels: List<JsenChannel> = emptyList()
    private var currentGroupId: String = "all"

    private lateinit var catAdapter: CategoryStripAdapter
    private lateinit var gridAdapter: ChannelAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_grid_tv)

        findViewById<View>(R.id.btnGridBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnGridRefresh).setOnClickListener { loadCatalog(true) }

        val rvCats = findViewById<RecyclerView>(R.id.rvGridCategories)
        val rvGrid = findViewById<RecyclerView>(R.id.rvGridChannels)

        catAdapter = CategoryStripAdapter { group ->
            currentGroupId = group.id
            filterChannels()
        }
        gridAdapter = ChannelAdapter(mutableListOf(), R.layout.item_grid_channel) { ch, _ ->
            Prefs.setLastSession(this, currentGroupId, ch.id, 0)
            startActivity(Intent(this, LiveTvActivity::class.java))
        }

        rvCats.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvCats.adapter = catAdapter

        val isTv = packageManager.hasSystemFeature("android.software.leanback")
        rvGrid.layoutManager = GridLayoutManager(this, if (isTv) 5 else 4)
        rvGrid.adapter = gridAdapter

        loadCatalog(false)
    }

    private fun loadCatalog(force: Boolean) {
        scope.launch {
            allChannels = FirebaseRepo.loadCatalog(this@GridTvActivity, force)
            buildCategories()
            filterChannels()
        }
    }

    private fun buildCategories() {
        val favs = Prefs.getFavorites(this)
        val map = LinkedHashMap<String, Int>()
        for (ch in allChannels) map[ch.group] = (map[ch.group] ?: 0) + 1
        val list = mutableListOf(
            CountryGroup("favorites", getString(R.string.favorites), "", allChannels.count { favs.contains(it.id) }),
            CountryGroup("all", getString(R.string.all_channels), "", allChannels.size)
        )
        map.entries.sortedBy { it.key.lowercase() }.forEach {
            list.add(CountryGroup(it.key, it.key, "", it.value))
        }
        catAdapter.submit(list)
    }

    private fun filterChannels() {
        val favs = Prefs.getFavorites(this)
        val filtered = allChannels.filter { ch ->
            when (currentGroupId) {
                "all" -> true
                "favorites" -> favs.contains(ch.id)
                else -> ch.group == currentGroupId
            }
        }
        gridAdapter.activeChannelId = Prefs.getLastChannelId(this)
        gridAdapter.submit(filtered)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private class CategoryStripAdapter(
        private val onClick: (CountryGroup) -> Unit
    ) : RecyclerView.Adapter<CategoryStripAdapter.VH>() {
        private val items = mutableListOf<CountryGroup>()
        private var activeId = "all"

        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context).inflate(R.layout.item_grid_category, parent, false) as TextView
            return VH(tv)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val g = items[position]
            h.tv.text = "${g.name} (${g.count})"
            h.tv.isSelected = (g.id == activeId)
            h.tv.setOnClickListener {
                activeId = g.id
                notifyDataSetChanged()
                onClick(g)
            }
        }

        override fun getItemCount(): Int = items.size

        fun submit(list: List<CountryGroup>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }
    }
}
