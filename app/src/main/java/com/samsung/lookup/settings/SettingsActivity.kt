package com.samsung.lookup.settings

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.samsung.lookup.data.LookUpDatabase
import com.samsung.lookup.data.LookUpPrefs
import com.samsung.lookup.ui.LookUpPopupActivity
import com.samsung.lookup.xposed.ModuleStatus

class SettingsActivity : AppCompatActivity() {

    private var isDark = false
    private var bgColor = Color.parseColor("#F6F6F8")
    private var cardColor = Color.WHITE
    private var primaryText = Color.parseColor("#111318")
    private var secondaryText = Color.parseColor("#636A75")
    private var accentColor = Color.parseColor("#387AFF")
    private var dividerColor = Color.parseColor("#12000000")

    private lateinit var rootContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        resolveColors()
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        resolveColors()
        buildUi()
    }

    private fun resolveColors() {
        isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val cfg = LookUpPrefs.load(this)
        accentColor = runCatching { Color.parseColor(cfg.accentColorHex) }
            .getOrDefault(Color.parseColor("#387AFF"))
        if (isDark) {
            bgColor = Color.parseColor("#010101")
            cardColor = Color.parseColor("#17171A")
            primaryText = Color.parseColor("#F5F6F8")
            secondaryText = Color.parseColor("#9BA1AB")
            dividerColor = Color.parseColor("#1FFFFFFF")
        } else {
            bgColor = Color.parseColor("#F6F6F8")
            cardColor = Color.parseColor("#FFFFFF")
            primaryText = Color.parseColor("#111318")
            secondaryText = Color.parseColor("#636A75")
            dividerColor = Color.parseColor("#12000000")
        }
    }

    private fun buildUi() {
        val cfg = LookUpPrefs.load(this)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            fitsSystemWindows = true
        }
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f).toInt(), dp(24f).toInt(), dp(16f).toInt(), dp(36f).toInt())
        }

        // One UI 9.0 Large Header
        rootContainer.addView(TextView(this).apply {
            text = "Look Up"
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8f).toInt(), dp(12f).toInt(), dp(8f).toInt(), dp(4f).toInt())
        })
        rootContainer.addView(TextView(this).apply {
            text = "iOS-style dictionary & knowledge popup for One UI 9.0"
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(8f).toInt(), 0, dp(8f).toInt(), dp(16f).toInt())
        })

        // Status & Test Card
        val statusCard = makeCard()
        val moduleActive = ModuleStatus.isModuleActive()
        statusCard.addView(makeInfoRow(
            "LSPosed Module",
            if (moduleActive) "Active" else "Inactive — Enable in LSPosed Manager",
            if (moduleActive) Color.parseColor("#2E7D32") else Color.parseColor("#D32F2F")
        ))
        statusCard.addView(makeDivider())
        statusCard.addView(makeInfoRow(
            "Offline Dictionary",
            "Built-in WordNet 3.0 (206,992 entries) + Local Cache",
            accentColor
        ))
        statusCard.addView(makeDivider())
        statusCard.addView(makeClickableRow("Preview Look Up Popup", "Test with sample word “ephemeral”") {
            startActivity(Intent(this, LookUpPopupActivity::class.java).apply {
                putExtra(Intent.EXTRA_PROCESS_TEXT, "ephemeral")
            })
        })
        rootContainer.addView(statusCard)

        // Section: General & Menu Integration
        rootContainer.addView(makeSectionTitle("TEXT SELECTION & FUNCTIONALITY"))
        val funcCard = makeCard()
        funcCard.addView(makeSwitchRow("Enable Look Up", "Show Look Up in text selection toolbar", cfg.enabled) { v ->
            LookUpPrefs.edit(this) { putBoolean("enabled", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeClickableRow("Menu Label", cfg.menuLabel) {
            promptTextInput("Menu Label", cfg.menuLabel) { value ->
                LookUpPrefs.edit(this) { putString("menuLabel", value.ifBlank { "Look Up" }) }
                buildUi()
            }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeChoiceRow(
            "Menu Icon",
            cfg.menuIcon,
            listOf("search" to "Search", "book" to "Dictionary Book", "sparkle" to "Sparkle", "translate" to "Translate")
        ) { LookUpPrefs.edit(this) { putString("menuIcon", it) }; buildUi() })
        funcCard.addView(makeDivider())
        funcCard.addView(makeChoiceRow(
            "Menu Position",
            cfg.menuPosition,
            listOf(
                "primary_end" to "Collapsed Bar (End)",
                "primary_start" to "Collapsed Bar (Start)",
                "overflow" to "Expanded Overflow (⋮)",
                "auto" to "System Auto"
            )
        ) { LookUpPrefs.edit(this) { putString("menuPosition", it) }; buildUi() })
        funcCard.addView(makeDivider())
        funcCard.addView(makeChoiceRow(
            "Preferred Dictionary Backend",
            cfg.preferredBackend,
            listOf(
                "auto" to "Auto (Online + Offline WordNet + Cache)",
                "online" to "Online Dictionary First",
                "offline" to "Offline Only (WordNet + Cache)"
            )
        ) { LookUpPrefs.edit(this) { putString("preferredBackend", it) }; buildUi() })
        funcCard.addView(makeDivider())
        funcCard.addView(makeChoiceRow(
            "Preferred Search Engine",
            cfg.preferredSearchEngine,
            listOf("google" to "Google", "samsung_internet" to "Samsung Internet", "duckduckgo" to "DuckDuckGo")
        ) { LookUpPrefs.edit(this) { putString("preferredSearchEngine", it) }; buildUi() })
        funcCard.addView(makeDivider())
        funcCard.addView(makeSwitchRow("Online Lookup", "Fetch live definitions, Wikipedia & translations", cfg.onlineLookupEnabled) { v ->
            LookUpPrefs.edit(this) { putBoolean("onlineLookupEnabled", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeSwitchRow("Pronunciation Audio", "Play spoken pronunciation or offline TTS", cfg.enablePronunciation) { v ->
            LookUpPrefs.edit(this) { putBoolean("enablePronunciation", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeSwitchRow("Auto Language Detection", "Detect script & language offline", cfg.enableAutoLangDetect) { v ->
            LookUpPrefs.edit(this) { putBoolean("enableAutoLangDetect", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeSwitchRow("Translation Card", "Translate non-${cfg.targetLanguage.uppercase()} words (online)", cfg.enableTranslation) { v ->
            LookUpPrefs.edit(this) { putBoolean("enableTranslation", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeSwitchRow("Offline Definitions & Cache", "Cache looked-up words locally", cfg.enableOfflineDefinitions) { v ->
            LookUpPrefs.edit(this) { putBoolean("enableOfflineDefinitions", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeSwitchRow("Search History", "Save looked-up words in History", cfg.enableSearchHistory) { v ->
            LookUpPrefs.edit(this) { putBoolean("enableSearchHistory", v) }
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeClickableRow("Per-App Controls", "${cfg.disabledPackages.size} app(s) excluded") {
            startActivity(Intent(this, AppScopeActivity::class.java))
        })
        funcCard.addView(makeDivider())
        funcCard.addView(makeClickableRow("History & Favorites", "View saved words and recent lookups") {
            startActivity(Intent(this, HistoryFavoritesActivity::class.java))
        })
        rootContainer.addView(funcCard)

        // Section: Appearance
        rootContainer.addView(makeSectionTitle("APPEARANCE & ONE UI 9.0"))
        val appCard = makeCard()
        appCard.addView(makeChoiceRow(
            "Visual Style",
            cfg.visualStyle,
            listOf("oneui" to "Samsung One UI 9.0", "ios" to "Apple iOS Look Up")
        ) { LookUpPrefs.edit(this) { putString("visualStyle", it) }; buildUi() })
        appCard.addView(makeDivider())
        appCard.addView(makeChoiceRow(
            "Theme",
            cfg.themeMode,
            listOf("system" to "Follow System", "light" to "Light Mode", "dark" to "Dark Mode")
        ) { LookUpPrefs.edit(this) { putString("themeMode", it) }; buildUi() })
        appCard.addView(makeDivider())
        appCard.addView(makeSwitchRow("Background Blur", "Real-time window blur behind popup", cfg.blurEnabled) { v ->
            LookUpPrefs.edit(this) { putBoolean("blurEnabled", v) }
        })
        appCard.addView(makeDivider())
        appCard.addView(makeSliderRow("Popup Opacity", "${(cfg.popupOpacity * 100).toInt()}%", cfg.popupOpacity * 100f, 60f, 100f, 1f) { v ->
            LookUpPrefs.edit(this) { putFloat("popupOpacity", v / 100f) }
        })
        appCard.addView(makeDivider())
        appCard.addView(makeSliderRow("Corner Radius", "${cfg.cornerRadiusDp} dp", cfg.cornerRadiusDp.toFloat(), 16f, 36f, 2f) { v ->
            LookUpPrefs.edit(this) { putInt("cornerRadiusDp", v.toInt()) }
        })
        appCard.addView(makeDivider())
        appCard.addView(makeSliderRow("Popup Width", "${cfg.popupWidthPercent}%", cfg.popupWidthPercent.toFloat(), 75f, 98f, 1f) { v ->
            LookUpPrefs.edit(this) { putInt("popupWidthPercent", v.toInt()) }
        })
        appCard.addView(makeDivider())
        appCard.addView(makeSliderRow("Max Height", "${cfg.popupMaxHeightPercent}%", cfg.popupMaxHeightPercent.toFloat(), 40f, 85f, 1f) { v ->
            LookUpPrefs.edit(this) { putInt("popupMaxHeightPercent", v.toInt()) }
        })
        appCard.addView(makeDivider())
        appCard.addView(makeSliderRow("Font Size", "${cfg.fontSizeSp} sp", cfg.fontSizeSp.toFloat(), 13f, 20f, 1f) { v ->
            LookUpPrefs.edit(this) { putInt("fontSizeSp", v.toInt()) }
        })
        appCard.addView(makeDivider())
        appCard.addView(makeChoiceRow(
            "Font Style",
            cfg.fontStyle,
            listOf(
                "system" to "Preserve System Font",
                "default" to "One UI Sans",
                "sans_medium" to "Medium",
                "serif" to "Editorial Serif"
            )
        ) { LookUpPrefs.edit(this) { putString("fontStyle", it) }; buildUi() })
        appCard.addView(makeDivider())
        appCard.addView(makeAccentPickerRow(cfg.accentColorHex))
        appCard.addView(makeDivider())
        appCard.addView(makeChoiceRow(
            "Animation Style",
            cfg.animationStyle,
            listOf("spring" to "Spring", "fade" to "Fade & Scale", "slide" to "Slide Up")
        ) { LookUpPrefs.edit(this) { putString("animationStyle", it) }; buildUi() })
        appCard.addView(makeDivider())
        appCard.addView(makeChoiceRow(
            "Animation Speed",
            cfg.animationSpeed,
            listOf("fast" to "Fast", "normal" to "Normal", "slow" to "Slow")
        ) { LookUpPrefs.edit(this) { putString("animationSpeed", it) }; buildUi() })
        rootContainer.addView(appCard)

        // Section: Diagnostics
        rootContainer.addView(makeSectionTitle("DIAGNOSTICS"))
        val diagCard = makeCard()
        diagCard.addView(makeSwitchRow("Debug Logging", "Write hook diagnostics to LSPosed logs", cfg.debugLogging) { v ->
            LookUpPrefs.edit(this) { putBoolean("debugLogging", v) }
        })
        diagCard.addView(makeDivider())
        diagCard.addView(makeClickableRow("Restart SystemUI", "Apply SystemUI hook changes immediately (requires root)") {
            AlertDialog.Builder(this)
                .setTitle("Restart SystemUI?")
                .setMessage("Your screen will briefly flicker while SystemUI restarts.")
                .setPositiveButton("Restart") { _, _ ->
                    Thread {
                        val ok = runCatching {
                            val p = Runtime.getRuntime().exec(
                                arrayOf("su", "-c", "pkill -f com.android.systemui || killall com.android.systemui")
                            )
                            p.waitFor() == 0
                        }.getOrDefault(false)
                        runOnUiThread {
                            if (!ok) {
                                Toast.makeText(this, "Root access required to restart SystemUI", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }.start()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })
        diagCard.addView(makeDivider())
        diagCard.addView(makeClickableRow("Restart All Scoped Apps", "Force-stop all apps in Look Up's LSPosed scope (requires root)") {
            AlertDialog.Builder(this)
                .setTitle("Restart All Scoped Apps?")
                .setMessage("All apps currently enabled in Look Up's LSPosed scope will be restarted so hook changes take effect immediately.")
                .setPositiveButton("Restart All") { _, _ ->
                    Thread {
                        val result = restartAllScopedApps()
                        runOnUiThread {
                            Toast.makeText(this, result, Toast.LENGTH_LONG).show()
                        }
                    }.start()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })
        diagCard.addView(makeDivider())
        diagCard.addView(makeClickableRow("Clear Offline Cache", "Remove locally cached definitions") {
            LookUpDatabase(this).clearCache()
            Toast.makeText(this, "Offline cache cleared", Toast.LENGTH_SHORT).show()
        })
        rootContainer.addView(diagCard)

        scroll.addView(rootContainer)
        setContentView(scroll)
    }

    private fun makeCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(cardColor)
            cornerRadius = dp(24f)
        }
        setPadding(dp(18f).toInt(), dp(6f).toInt(), dp(18f).toInt(), dp(6f).toInt())
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16f).toInt() }
    }

    private fun makeSectionTitle(title: String): TextView = TextView(this).apply {
        text = title
        setTextColor(secondaryText)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setPadding(dp(12f).toInt(), dp(4f).toInt(), dp(12f).toInt(), dp(8f).toInt())
    }

    private fun makeInfoRow(title: String, value: String, valueColor: Int): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            addView(TextView(context).apply {
                text = title
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            })
            addView(TextView(context).apply {
                text = value
                setTextColor(valueColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            })
        }
    }

    private fun makeSwitchRow(title: String, subtitle: String, checked: Boolean, onChanged: (Boolean) -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f).toInt(), 0, dp(10f).toInt())
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(context).apply {
                    text = title
                    setTextColor(primaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                })
                addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(secondaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                })
            })
            addView(MaterialSwitch(context).apply {
                isChecked = checked
                thumbTintList = ColorStateList.valueOf(Color.WHITE)
                trackTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(accentColor, ColorUtils.setAlphaComponent(secondaryText, 70))
                )
                setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
            })
        }
    }

    private fun makeClickableRow(title: String, subtitle: String, onClick: () -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            setOnClickListener { onClick() }
            addView(TextView(context).apply {
                text = title
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            })
            addView(TextView(context).apply {
                text = subtitle
                setTextColor(accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            })
        }
    }

    private fun makeChoiceRow(
        title: String,
        currentKey: String,
        options: List<Pair<String, String>>,
        onSelect: (String) -> Unit
    ): View {
        val currentLabel = options.firstOrNull { it.first == currentKey }?.second ?: currentKey
        return makeClickableRow(title, currentLabel) {
            val labels = options.map { it.second }.toTypedArray()
            val idx = options.indexOfFirst { it.first == currentKey }.coerceAtLeast(0)
            AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, idx) { dialog, which ->
                    onSelect(options[which].first)
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun makeSliderRow(
        title: String,
        valueText: String,
        value: Float,
        from: Float,
        to: Float,
        step: Float,
        onCommit: (Float) -> Unit
    ): View {
        val valueLabel = TextView(this).apply {
            text = valueText
            setTextColor(accentColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10f).toInt(), 0, dp(6f).toInt())
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(TextView(context).apply {
                    text = title
                    setTextColor(primaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(valueLabel)
            })
            addView(Slider(context).apply {
                valueFrom = from
                valueTo = to
                stepSize = step
                val clamped = value.coerceIn(from, to)
                val snapped = (from + Math.round((clamped - from) / step) * step).coerceIn(from, to)
                this.value = snapped
                thumbTintList = ColorStateList.valueOf(accentColor)
                trackActiveTintList = ColorStateList.valueOf(accentColor)
                addOnChangeListener { _, v, _ ->
                    valueLabel.text = "${v.toInt()}"
                }
                addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                    override fun onStartTrackingTouch(slider: Slider) {}
                    override fun onStopTrackingTouch(slider: Slider) {
                        onCommit(slider.value)
                    }
                })
            })
        }
    }

    private fun makeAccentPickerRow(currentHex: String): View {
        val colors = listOf("#387AFF", "#007AFF", "#00BFA5", "#7C4DFF", "#FF5252", "#FF9100")
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            addView(TextView(context).apply {
                text = "Accent Color"
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(0, 0, 0, dp(10f).toInt())
            })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                colors.forEach { hex ->
                    val c = Color.parseColor(hex)
                    val selected = hex.equals(currentHex, ignoreCase = true)
                    addView(View(context).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(c)
                            if (selected) setStroke(dp(3f).toInt(), primaryText)
                        }
                        val sz = dp(32f).toInt()
                        layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(12f).toInt() }
                        setOnClickListener {
                            LookUpPrefs.edit(this@SettingsActivity) { putString("accentColorHex", hex) }
                            resolveColors()
                            buildUi()
                        }
                    })
                }
            })
        }
    }

    private fun promptTextInput(title: String, initial: String, onSave: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial)
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(dp(20f).toInt(), dp(12f).toInt(), dp(20f).toInt(), dp(12f).toInt())
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Save") { _, _ -> onSave(input.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun makeDivider(): View = View(this).apply {
        setBackgroundColor(dividerColor)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f).toInt())
    }

    private fun restartAllScopedApps(): String {
        val tmpDb = java.io.File(cacheDir, "lspd_scope_tmp.db")
        return runCatching {
            val uid = applicationInfo.uid
            val copyCmd = "cp /data/adb/lspd/config/modules_config.db '${tmpDb.absolutePath}' && chown $uid:$uid '${tmpDb.absolutePath}' && chmod 600 '${tmpDb.absolutePath}'"
            val p1 = Runtime.getRuntime().exec(arrayOf("su", "-c", copyCmd))
            if (p1.waitFor() != 0 || !tmpDb.exists()) {
                return "Root access required or LSPosed config DB not found"
            }

            val pkgs = mutableListOf<String>()
            android.database.sqlite.SQLiteDatabase.openDatabase(
                tmpDb.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            ).use { db ->
                db.rawQuery(
                    "SELECT DISTINCT app_pkg_name FROM scope WHERE module_pkg_name = ?",
                    arrayOf(packageName)
                ).use { c ->
                    while (c.moveToNext()) {
                        val pkg = c.getString(0)
                        if (!pkg.isNullOrBlank() && pkg != packageName && pkg != "android") {
                            pkgs.add(pkg)
                        }
                    }
                }
            }
            tmpDb.delete()

            if (pkgs.isEmpty()) {
                return "No scoped apps enabled for Look Up in LSPosed"
            }

            val hasSysUi = pkgs.remove("com.android.systemui")
            val cmds = pkgs.map { "am force-stop '$it'" }.toMutableList()
            if (hasSysUi) {
                cmds.add("pkill -f com.android.systemui || killall com.android.systemui")
            }
            val p2 = Runtime.getRuntime().exec(arrayOf("su", "-c", cmds.joinToString("; ")))
            p2.waitFor()
            val total = pkgs.size + if (hasSysUi) 1 else 0
            "Restarted $total scoped app(s)"
        }.getOrElse { e ->
            runCatching { tmpDb.delete() }
            "Failed to restart scoped apps: ${e.message}"
        }
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
}
