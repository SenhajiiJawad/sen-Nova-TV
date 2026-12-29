private var selectedCategory: String = "All"

private fun setupCategoryListeners() {
    findViewById<View>(R.id.btnCategoryAll).setOnClickListener {
        selectedCategory = "All"
        applyFilters()
    }
    findViewById<View>(R.id.btnCategoryFav).setOnClickListener {
        selectedCategory = "Favoris"
        applyFilters()
    }
    findViewById<View>(R.id.btnCategoryMostWatched).setOnClickListener {
        selectedCategory = "MostWatched"
        applyFilters()
    }
    findViewById<View>(R.id.btnCategoryIslam).setOnClickListener {
        selectedCategory = "Islam"
        applyFilters()
    }
    findViewById<View>(R.id.btnCategorySport).setOnClickListener {
        selectedCategory = "Sport"
        applyFilters()
    }
}

private fun applyFilters() {
    val filtered = when (selectedCategory) {
        "All" -> allChannels
        "Favoris" -> allChannels.filter { it.isFavorite } // أو منطق المفضلة لديك
        "MostWatched" -> allChannels.take(30) // أول 30 قناة الأكثر مشاهدة
        "Islam" -> allChannels.filter { 
            it.group.contains("Islam", true) || 
            it.group.contains("إسلام", true) || 
            it.name.contains("Quran", true) || 
            it.name.contains("قرآن", true) || 
            it.name.contains("Sunnah", true)
        }
        "Sport" -> allChannels.filter { 
            it.group.contains("Sport", true) || 
            it.group.contains("رياضة", true) || 
            it.name.contains("Sport", true) || 
            it.name.contains("beIN", true)
        }
        else -> allChannels.filter { it.group == selectedCategory }
    }
    
    channelsAdapter.updateData(filtered)
}
