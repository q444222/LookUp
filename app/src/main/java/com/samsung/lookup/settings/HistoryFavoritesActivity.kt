package com.samsung.lookup.settings

import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.samsung.lookup.data.LookUpDatabase
import com.samsung.lookup.ui.LookUpPopupActivity

class HistoryFavoritesActivity : AppCompatActivity() {

    private lateinit var db: LookUpDatabase
    private lateinit var listContainer: LinearLayout
    private var showFavorites = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = LookUpDatabase(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        }

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnHistory = Button(this).apply {
            text = "History"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showFavorites = false; renderList() }
        }
        val btnFavs = Button(this).apply {
            text = "Favorites"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showFavorites = true; renderList() }
        }
        val btnClear = Button(this).apply {
            text = "Clear"
            setOnClickListener { db.clearHistory(); renderList() }
        }
        tabs.addView(btnHistory)
        tabs.addView(btnFavs)
        tabs.addView(btnClear)
        root.addView(tabs)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll)

        setContentView(root)
        renderList()
    }

    private fun renderList() {
        listContainer.removeAllViews()
        val items = if (showFavorites) db.getFavorites() else db.getHistory()
        if (items.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = if (showFavorites) "No favorite words yet." else "No lookup history yet."
                setPadding(dp(8f), dp(24f), dp(8f), dp(8f))
            })
            return
        }
        items.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
                setOnClickListener {
                    startActivity(Intent(this@HistoryFavoritesActivity, LookUpPopupActivity::class.java).apply {
                        putExtra(Intent.EXTRA_PROCESS_TEXT, item.word)
                    })
                }
            }
            row.addView(TextView(this).apply {
                text = item.word
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            })
            if (item.summary.isNotBlank()) {
                row.addView(TextView(this).apply {
                    text = item.summary
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    alpha = 0.7f
                })
            }
            listContainer.addView(row)
        }
    }

    private fun dp(v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
}
