package com.senhaji.jsennova

import android.graphics.BitmapFactory
import android.widget.ImageView
import java.net.URL
import java.util.concurrent.Executors

object ImageLoader {
    private val pool = Executors.newFixedThreadPool(4)

    fun load(iv: ImageView, urlStr: String) {
        if (urlStr.isBlank()) {
            iv.setImageDrawable(null)
            return
        }
        iv.tag = urlStr
        pool.execute {
            try {
                val stream = URL(urlStr).openStream()
                val bmp = BitmapFactory.decodeStream(stream)
                stream.close()
                if (bmp != null && iv.tag == urlStr) {
                    iv.post { if (iv.tag == urlStr) iv.setImageBitmap(bmp) }
                }
            } catch (_: Exception) {}
        }
    }
}
