package com.samsung.lookup.settings

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import com.samsung.lookup.data.LookUpPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppScopeActivity : AppCompatActivity() {

    data class AppEntry(val name: String, val pkg: String, val icon: android.graphics.drawable.Drawable)

    private var allApps: List<AppEntry> = emptyList()
    private var filtered: List<AppEntry> = emptyList()
    private lateinit var disabledSet: MutableSet<String>
    private lateinit var adapter: AppAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disabledSet = LookUpPrefs.load(this).disabledPackages.toMutableSet()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        }

        val searchBox = EditText(this).apply {
            hint = "Search apps…"
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val q = s?.toString()?.trim()?.lowercase() ?: ""
                    filtered = if (q.isEmpty()) allApps else allApps.filter {
                        it.name.lowercase().contains(q) || it.pkg.lowercase().contains(q)
                    }
                    adapter.notifyDataSetChanged()
                }
            })
        }
        root.addView(searchBox)

        val recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@AppScopeActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        adapter = AppAdapter()
        recycler.adapter = adapter
        root.addView(recycler)
        setContentView(root)

        lifecycleScope.launch {
            allApps = withContext(Dispatchers.IO) {
                val pm = packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName.contains("samsung") || it.packageName.contains("chrome") }
                    .map {
                        AppEntry(
                            pm.getApplicationLabel(it).toString(),
                            it.packageName,
                            pm.getApplicationIcon(it)
                        )
                    }
                    .sortedBy { it.name.lowercase() }
            }
            filtered = allApps
            adapter.notifyDataSetChanged()
        }
    }

    inner class AppAdapter : RecyclerView.Adapter<AppAdapter.VH>() {
        inner class VH(val row: LinearLayout, val icon: ImageView, val title: TextView, val sub: TextView, val sw: MaterialSwitch) :
            RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4f), dp(10f), dp(4f), dp(10f))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val icon = ImageView(parent.context).apply {
                val s = dp(38f)
                layoutParams = LinearLayout.LayoutParams(s, s).apply { marginEnd = dp(12f) }
            }
            val col = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(parent.context).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f) }
            val sub = TextView(parent.context).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.65f }
            col.addView(title)
            col.addView(sub)
            val sw = MaterialSwitch(parent.context)
            row.addView(icon)
            row.addView(col)
            row.addView(sw)
            return VH(row, icon, title, sub, sw)
        }

        override fun getItemCount(): Int = filtered.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val app = filtered[position]
            holder.icon.setImageDrawable(app.icon)
            holder.title.text = app.name
            holder.sub.text = app.pkg
            holder.sw.setOnCheckedChangeListener(null)
            holder.sw.isChecked = !disabledSet.contains(app.pkg)
            holder.sw.setOnCheckedChangeListener { _, enabled ->
                if (enabled) disabledSet.remove(app.pkg) else disabledSet.add(app.pkg)
                LookUpPrefs.edit(this@AppScopeActivity) {
                    putStringSet("disabledPackages", disabledSet.toSet())
                }
            }
        }
    }

    private fun dp(v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
}
