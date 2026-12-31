package com.samsung.lookup.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import com.samsung.lookup.R
import com.samsung.lookup.backend.LookUpRepository
import com.samsung.lookup.data.LookUpBridgeProvider
import com.samsung.lookup.data.LookUpConfig
import com.samsung.lookup.data.LookUpDatabase
import com.samsung.lookup.data.LookUpPrefs
import com.samsung.lookup.data.LookUpResult
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

class LookUpPopupActivity : AppCompatActivity() {

    private lateinit var config: LookUpConfig
    private lateinit var repository: LookUpRepository
    private lateinit var database: LookUpDatabase

    private lateinit var rootScrim: FrameLayout
    private lateinit var cardContainer: LinearLayout
    private lateinit var dragHandle: View
    private lateinit var wordTitleView: TextView
    private lateinit var phoneticView: TextView
    private lateinit var badgesRow: LinearLayout
    private lateinit var btnSpeak: ImageButton
    private lateinit var btnFavorite: ImageButton
    private lateinit var btnCopy: ImageButton
    private lateinit var btnShare: ImageButton
    private lateinit var btnClose: ImageButton
    private lateinit var progressBar: ProgressBar
    private lateinit var contentColumn: LinearLayout

    private var currentWord: String = ""
    private var currentResult: LookUpResult? = null
    private var isExpanded = false
    private var isClosing = false

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null

    private var selectionRect: Rect? = null
    private var dragStartY = 0f
    private var cardStartTransY = 0f

    // Resolved theme colors
    private var isDark = false
    private var cardBgColor = Color.WHITE
    private var subCardBgColor = Color.parseColor("#F2F4F7")
    private var primaryText = Color.parseColor("#111318")
    private var secondaryText = Color.parseColor("#5C6370")
    private var accentColor = Color.parseColor("#387AFF")
    private var dividerColor = Color.parseColor("#1A000000")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = LookUpPrefs.load(this)
        repository = LookUpRepository(this)
        database = LookUpDatabase(this)

        resolveThemeColors()
        configureWindow()

        currentWord = extractQuery(intent)
        if (currentWord.isBlank()) {
            finish()
            return
        }

        selectionRect = resolveSelectionRect(intent)
        buildPopupView()
        setContentView(rootScrim)
        positionCard()
        animateIn()

        initTts()
        performLookup(currentWord)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val next = extractQuery(intent)
        if (next.isNotBlank()) {
            currentWord = next
            selectionRect = resolveSelectionRect(intent)
            isExpanded = false
            positionCard()
            performLookup(currentWord)
        }
    }

    private fun extractQuery(intent: Intent?): String {
        val raw = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
            ?: ""
        return raw.trim().take(250)
    }

    @Suppress("DEPRECATION")
    private fun resolveSelectionRect(intent: Intent?): Rect? {
        val fromExtra = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra("selection_rect", Rect::class.java)
        } else {
            intent?.getParcelableExtra("selection_rect")
        }
        if (fromExtra != null && !fromExtra.isEmpty) return fromExtra

        return runCatching {
            val b = contentResolver.call(
                LookUpBridgeProvider.AUTHORITY_URI,
                LookUpBridgeProvider.METHOD_CONSUME_RECT,
                null,
                null
            ) ?: return@runCatching null
            val r = Rect(b.getInt("left"), b.getInt("top"), b.getInt("right"), b.getInt("bottom"))
            if (r.isEmpty) null else r
        }.getOrNull()
    }

    private fun resolveThemeColors() {
        val sysNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        isDark = when (config.themeMode) {
            "dark" -> true
            "light" -> false
            else -> sysNight
        }
        accentColor = runCatching { Color.parseColor(config.accentColorHex) }
            .getOrDefault(Color.parseColor("#387AFF"))

        val isIos = config.visualStyle == "ios"
        val effectiveOpacity = if (isIos) {
            (config.popupOpacity * 0.88f).coerceIn(0.55f, 0.94f)
        } else {
            config.popupOpacity.coerceIn(0.6f, 1.0f)
        }
        val alpha = (effectiveOpacity * 255).roundToInt()

        if (isDark) {
            val base = if (isIos) Color.parseColor("#1E1E22") else Color.parseColor("#17171A")
            cardBgColor = ColorUtils.setAlphaComponent(base, alpha)
            subCardBgColor = if (isIos) Color.parseColor("#2C2C2E") else Color.parseColor("#25282E")
            primaryText = Color.parseColor("#F5F7FA")
            secondaryText = Color.parseColor("#A0A8B4")
            dividerColor = if (isIos) Color.parseColor("#30FFFFFF") else Color.parseColor("#1FFFFFFF")
        } else {
            val base = if (isIos) Color.parseColor("#F2F2F7") else Color.parseColor("#FFFFFF")
            cardBgColor = ColorUtils.setAlphaComponent(base, alpha)
            subCardBgColor = if (isIos) Color.parseColor("#FFFFFF") else Color.parseColor("#F1F4F8")
            primaryText = Color.parseColor("#111318")
            secondaryText = Color.parseColor("#5C6370")
            dividerColor = if (isIos) Color.parseColor("#22000000") else Color.parseColor("#12000000")
        }
    }

    private fun configureWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        if (config.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = if (config.visualStyle == "ios") 68 else 36
            }
        }
    }

    private fun buildPopupView() {
        rootScrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { dismissAnimated() }
        }

        val radiusPx = dp(config.cornerRadiusDp.toFloat())
        val cardDrawable = GradientDrawable().apply {
            setColor(cardBgColor)
            cornerRadius = radiusPx
            setStroke(dp(1f).toInt(), dividerColor)
        }

        cardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardDrawable
            elevation = dp(18f)
            clipToOutline = true
            isClickable = true
            isFocusable = true
            setPadding(0, dp(8f).toInt(), 0, dp(12f).toInt())
        }

        // Drag handle
        dragHandle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(ColorUtils.setAlphaComponent(secondaryText, 90))
                cornerRadius = dp(3f)
            }
        }
        val handleLp = LinearLayout.LayoutParams(dp(40f).toInt(), dp(4.5f).toInt()).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(4f).toInt()
            bottomMargin = dp(8f).toInt()
        }
        cardContainer.addView(dragHandle, handleLp)

        // Header bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f).toInt(), dp(2f).toInt(), dp(12f).toInt(), dp(6f).toInt())
        }

        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        wordTitleView = TextView(this).apply {
            text = currentWord
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp + 7).toFloat())
            typeface = resolveTypeface(bold = true)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        phoneticView = TextView(this).apply {
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1).toFloat())
            typeface = resolveTypeface(bold = false)
            visibility = View.GONE
        }
        titleStack.addView(wordTitleView)
        titleStack.addView(phoneticView)
        header.addView(titleStack)

        btnSpeak = makeIconButton(R.drawable.ic_volume, "Pronounce") { playPronunciation() }
        btnFavorite = makeIconButton(R.drawable.ic_star_outline, "Favorite") { toggleFavorite() }
        btnCopy = makeIconButton(R.drawable.ic_copy, "Copy") { copyCurrentDefinition() }
        btnShare = makeIconButton(R.drawable.ic_share, "Share") { shareCurrentDefinition() }
        btnClose = makeIconButton(R.drawable.ic_close, "Close") { dismissAnimated() }

        if (!config.enablePronunciation) btnSpeak.visibility = View.GONE

        header.addView(btnSpeak)
        header.addView(btnFavorite)
        header.addView(btnCopy)
        header.addView(btnShare)
        header.addView(btnClose)
        cardContainer.addView(header)

        // Swipe-down to dismiss on header + drag handle
        val swipeListener = View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = event.rawY
                    cardStartTransY = cardContainer.translationY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - dragStartY
                    if (dy > 0) {
                        cardContainer.translationY = cardStartTransY + dy
                        cardContainer.alpha = (1f - (dy / dp(260f))).coerceIn(0.45f, 1f)
                        true
                    } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = event.rawY - dragStartY
                    if (dy > dp(90f)) {
                        dismissAnimated()
                        true
                    } else {
                        cardContainer.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(180L)
                            .start()
                        false
                    }
                }
                else -> false
            }
        }
        dragHandle.setOnTouchListener(swipeListener)
        header.setOnTouchListener(swipeListener)

        // Language & source badges row
        badgesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(20f).toInt(), 0, dp(20f).toInt(), dp(8f).toInt())
        }
        cardContainer.addView(badgesRow)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(accentColor)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(3f).toInt()
            )
        }
        cardContainer.addView(progressBar)

        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f).toInt(), dp(8f).toInt(), dp(16f).toInt(), dp(8f).toInt())
        }
        scrollView.addView(contentColumn)
        cardContainer.addView(scrollView)

        rootScrim.addView(cardContainer)
    }

    private fun positionCard() {
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val widthFraction = if (isLandscape) {
            (config.popupWidthPercent / 100f).coerceAtMost(0.62f)
        } else {
            (config.popupWidthPercent / 100f).coerceIn(0.75f, 0.98f)
        }
        val cardW = (screenW * widthFraction).roundToInt()
        val maxH = (screenH * (config.popupMaxHeightPercent / 100f)).roundToInt()

        val lp = FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT)
        val marginEdge = dp(12f).toInt()

        val rect = selectionRect
        if (!isLandscape && rect != null && !rect.isEmpty) {
            val spaceBelow = screenH - rect.bottom - marginEdge * 2
            val spaceAbove = rect.top - marginEdge * 2
            if (spaceBelow >= dp(280f)) {
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.topMargin = (rect.bottom + dp(12f).toInt()).coerceAtMost(screenH - maxH - marginEdge)
            } else if (spaceAbove >= dp(280f)) {
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.bottomMargin = (screenH - rect.top + dp(12f).toInt()).coerceAtMost(screenH - maxH - marginEdge)
            } else {
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.bottomMargin = dp(24f).toInt()
            }
        } else {
            lp.gravity = if (isLandscape) Gravity.CENTER else (Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            lp.bottomMargin = if (isLandscape) 0 else dp(24f).toInt()
        }

        cardContainer.layoutParams = lp
        // Cap scroll height dynamically
        val scroll = cardContainer.getChildAt(cardContainer.childCount - 1) as? ScrollView
        scroll?.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cardContainer.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, l: Int, t: Int, r: Int, b: Int,
                ol: Int, ot: Int, or: Int, ob: Int
            ) {
                if (v.height > maxH) {
                    val s = cardContainer.getChildAt(cardContainer.childCount - 1) as? ScrollView
                    s?.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (maxH - dp(120f).toInt()).coerceAtLeast(dp(180f).toInt())
                    )
                }
            }
        })
    }

    private fun performLookup(word: String) {
        wordTitleView.text = word
        phoneticView.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        contentColumn.removeAllViews()
        badgesRow.removeAllViews()
        updateFavoriteIcon(database.isFavorite(word))

        lifecycleScope.launch {
            val result = repository.lookup(word, config)
            currentResult = result
            progressBar.visibility = View.GONE
            renderResult(result)
        }
    }

    private fun renderResult(r: LookUpResult) {
        wordTitleView.text = r.word
        if (!r.phonetic.isNullOrBlank()) {
            phoneticView.text = r.phonetic
            phoneticView.visibility = View.VISIBLE
        }

        badgesRow.removeAllViews()
        badgesRow.addView(makeBadge(r.languageDisplayName, accentColor))
        val modeLabel = if (r.isOffline) "${r.sourceName} • Offline" else "${r.sourceName} • Online"
        val modeColor = if (r.isOffline) Color.parseColor("#2E7D32") else secondaryText
        badgesRow.addView(makeBadge(modeLabel, modeColor))

        contentColumn.removeAllViews()

        // 1. Dictionary Meanings
        if (r.meanings.isNotEmpty()) {
            val dictCard = makeSectionCard()
            val groupsToShow = if (isExpanded) r.meanings else r.meanings.take(2)
            groupsToShow.forEachIndexed { gIdx, group ->
                if (gIdx > 0) dictCard.addView(makeDivider())
                val posView = TextView(this).apply {
                    text = group.partOfSpeech.uppercase(Locale.getDefault())
                    setTextColor(accentColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 3).toFloat())
                    typeface = resolveTypeface(bold = true)
                    setPadding(0, if (gIdx > 0) dp(8f).toInt() else 0, 0, dp(4f).toInt())
                }
                dictCard.addView(posView)

                val defsToShow = if (isExpanded) group.definitions else group.definitions.take(2)
                defsToShow.forEachIndexed { dIdx, def ->
                    val defView = TextView(this).apply {
                        text = "${dIdx + 1}. ${def.definition}"
                        setTextColor(primaryText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, config.fontSizeSp.toFloat())
                        typeface = resolveTypeface(bold = false)
                        setLineSpacing(dp(2f), 1.05f)
                        setPadding(0, dp(2f).toInt(), 0, dp(4f).toInt())
                    }
                    dictCard.addView(defView)

                    if (!def.example.isNullOrBlank()) {
                        val exView = TextView(this).apply {
                            text = "“${def.example}”"
                            setTextColor(secondaryText)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1.5f))
                            typeface = Typeface.create(resolveTypeface(false), Typeface.ITALIC)
                            setPadding(dp(10f).toInt(), 0, 0, dp(6f).toInt())
                        }
                        dictCard.addView(exView)
                    }

                    if (isExpanded && def.synonyms.isNotEmpty()) {
                        dictCard.addView(makeWordChipsRow("Synonyms", def.synonyms))
                    }
                    if (isExpanded && def.antonyms.isNotEmpty()) {
                        dictCard.addView(makeWordChipsRow("Antonyms", def.antonyms))
                    }
                }
            }

            if (isExpanded && !r.origin.isNullOrBlank()) {
                dictCard.addView(makeDivider())
                dictCard.addView(TextView(this).apply {
                    text = "ORIGIN"
                    setTextColor(accentColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 3).toFloat())
                    typeface = resolveTypeface(bold = true)
                    setPadding(0, dp(8f).toInt(), 0, dp(2f).toInt())
                })
                dictCard.addView(TextView(this).apply {
                    text = r.origin
                    setTextColor(secondaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1).toFloat())
                })
            }

            if (isExpanded && r.relatedWords.isNotEmpty()) {
                dictCard.addView(makeWordChipsRow("Related", r.relatedWords))
            }

            val hasMore = r.meanings.size > 2 ||
                r.meanings.any { it.definitions.size > 2 || it.definitions.any { d -> d.synonyms.isNotEmpty() || d.antonyms.isNotEmpty() } } ||
                !r.origin.isNullOrBlank() ||
                r.relatedWords.isNotEmpty()

            if (hasMore) {
                val expandBtn = TextView(this).apply {
                    text = if (isExpanded) getString(R.string.show_less) else getString(R.string.show_more)
                    setTextColor(accentColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1).toFloat())
                    typeface = resolveTypeface(bold = true)
                    setPadding(0, dp(8f).toInt(), 0, dp(2f).toInt())
                    setOnClickListener {
                        isExpanded = !isExpanded
                        renderResult(r)
                    }
                }
                dictCard.addView(expandBtn)
            }
            contentColumn.addView(dictCard)
        } else {
            val emptyCard = makeSectionCard()
            emptyCard.addView(TextView(this).apply {
                text = getString(R.string.no_results_title)
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, config.fontSizeSp.toFloat())
                typeface = resolveTypeface(bold = true)
            })
            emptyCard.addView(TextView(this).apply {
                text = getString(R.string.no_results_subtitle)
                setTextColor(secondaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1).toFloat())
                setPadding(0, dp(4f).toInt(), 0, 0)
            })
            if (r.suggestions.isNotEmpty()) {
                emptyCard.addView(makeWordChipsRow("Did you mean", r.suggestions))
            }
            contentColumn.addView(emptyCard)
        }

        // 2. Translation Card
        r.translation?.let { tr ->
            val trCard = makeSectionCard()
            trCard.addView(TextView(this).apply {
                text = "TRANSLATION (${tr.sourceLanguage.uppercase()} → ${tr.targetLanguage.uppercase()})"
                setTextColor(accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 3).toFloat())
                typeface = resolveTypeface(bold = true)
                setPadding(0, 0, 0, dp(4f).toInt())
            })
            trCard.addView(TextView(this).apply {
                text = tr.translatedText
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, config.fontSizeSp.toFloat())
            })
            contentColumn.addView(trCard)
        }

        // 3. Wikipedia Card
        r.wikiSummary?.let { wiki ->
            val wikiCard = makeSectionCard()
            wikiCard.addView(TextView(this).apply {
                text = if (config.visualStyle == "ios") "SIRI KNOWLEDGE • ${wiki.title}" else "WIKIPEDIA • ${wiki.title}"
                setTextColor(accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 3).toFloat())
                typeface = resolveTypeface(bold = true)
            })
            if (!wiki.description.isNullOrBlank()) {
                wikiCard.addView(TextView(this).apply {
                    text = wiki.description
                    setTextColor(secondaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 2).toFloat())
                    setPadding(0, dp(2f).toInt(), 0, dp(4f).toInt())
                })
            }
            wikiCard.addView(TextView(this).apply {
                text = wiki.extract
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1).toFloat())
                maxLines = if (isExpanded) 20 else 4
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2f).toInt(), 0, dp(4f).toInt())
            })
            wiki.pageUrl?.let { url ->
                wikiCard.addView(TextView(this).apply {
                    text = "Open Wikipedia article →"
                    setTextColor(accentColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 1).toFloat())
                    typeface = resolveTypeface(bold = true)
                    setPadding(0, dp(4f).toInt(), 0, 0)
                    setOnClickListener { openUrl(url, preferSamsungInternet = false) }
                })
            }
            contentColumn.addView(wikiCard)
        }

        // 4. Quick Action Bar (Samsung Dictionary, Google, Samsung Internet)
        val actionsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(6f).toInt(), 0, dp(2f).toInt())
        }
        val actionsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        if (!r.hasDictionaryContent || (r.isOffline && config.onlineLookupEnabled)) {
            actionsRow.addView(makeActionPill("Retry") {
                isExpanded = false
                performLookup(r.word)
            })
        }
        actionsRow.addView(makeActionPill(getString(R.string.search_google)) {
            val q = URLEncoder.encode(r.word, "UTF-8")
            openUrl("https://www.google.com/search?q=$q", preferSamsungInternet = false)
        })
        actionsRow.addView(makeActionPill(getString(R.string.search_samsung_internet)) {
            val q = URLEncoder.encode(r.word, "UTF-8")
            val searchUrl = when (config.preferredSearchEngine) {
                "duckduckgo" -> "https://duckduckgo.com/?q=$q"
                else -> "https://www.google.com/search?q=$q"
            }
            openUrl(searchUrl, preferSamsungInternet = true)
        })
        actionsScroll.addView(actionsRow)
        contentColumn.addView(actionsScroll)
    }

    private fun makeWordChipsRow(label: String, words: List<String>): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6f).toInt(), 0, dp(2f).toInt())
        }
        wrapper.addView(TextView(this).apply {
            text = label.uppercase(Locale.getDefault())
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 3.5f))
            typeface = resolveTypeface(bold = true)
            setPadding(0, 0, 0, dp(4f).toInt())
        })
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        words.forEach { w ->
            row.addView(makeActionPill(w) {
                isExpanded = false
                performLookup(w)
            })
        }
        scroll.addView(row)
        wrapper.addView(scroll)
        return wrapper
    }

    private fun makeSectionCard(): LinearLayout {
        val isIos = config.visualStyle == "ios"
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(subCardBgColor)
                cornerRadius = dp(if (isIos) 14f else (config.cornerRadiusDp - 6).coerceAtLeast(18).toFloat())
                if (isIos) setStroke(dp(0.75f).toInt(), dividerColor)
            }
            setPadding(dp(14f).toInt(), dp(12f).toInt(), dp(14f).toInt(), dp(12f).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10f).toInt()
            }
        }
    }

    private fun makeBadge(text: String, color: Int): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = resolveTypeface(bold = true)
            background = GradientDrawable().apply {
                setColor(ColorUtils.setAlphaComponent(color, 26))
                cornerRadius = dp(10f)
            }
            setPadding(dp(10f).toInt(), dp(3f).toInt(), dp(10f).toInt(), dp(3f).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6f).toInt()
            }
        }
    }

    private fun makeActionPill(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (config.fontSizeSp - 2).toFloat())
            typeface = resolveTypeface(bold = true)
            background = GradientDrawable().apply {
                setColor(subCardBgColor)
                cornerRadius = dp(16f)
                setStroke(dp(1f).toInt(), dividerColor)
            }
            setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8f).toInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeDivider(): View = View(this).apply {
        setBackgroundColor(dividerColor)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(1f).toInt()
        ).apply {
            topMargin = dp(6f).toInt()
        }
    }

    private fun makeIconButton(resId: Int, desc: String, onClick: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(resId)
            contentDescription = desc
            imageTintList = ColorStateList.valueOf(secondaryText)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(18f)
            }
            val size = dp(36f).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size)
            setPadding(dp(7f).toInt(), dp(7f).toInt(), dp(7f).toInt(), dp(7f).toInt())
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setOnClickListener { onClick() }
        }
    }

    private var pendingTtsSpeak = false

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady && pendingTtsSpeak) {
                pendingTtsSpeak = false
                speakWithTts()
            }
        }
    }

    private fun playPronunciation() {
        val url = currentResult?.audioUrl
        if (!url.isNullOrBlank()) {
            val started = runCatching {
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setDataSource(url)
                    setOnPreparedListener { it.start() }
                    setOnErrorListener { mp, _, _ ->
                        runCatching { mp.release() }
                        mediaPlayer = null
                        speakWithTts()
                        true
                    }
                    prepareAsync()
                }
                true
            }.getOrDefault(false)
            if (started) return
        }
        speakWithTts()
    }

    private fun speakWithTts() {
        if (ttsReady) {
            val langCode = currentResult?.detectedLanguage ?: "en"
            tts?.language = Locale.forLanguageTag(langCode)
            tts?.speak(currentWord, TextToSpeech.QUEUE_FLUSH, null, "lookup_tts")
        } else {
            pendingTtsSpeak = true
        }
    }

    private fun toggleFavorite() {
        val summary = currentResult?.meanings?.firstOrNull()?.definitions?.firstOrNull()?.definition
            ?: currentResult?.wikiSummary?.extract
            ?: ""
        val fav = database.toggleFavorite(currentWord, summary)
        updateFavoriteIcon(fav)
    }

    private fun updateFavoriteIcon(fav: Boolean) {
        btnFavorite.setImageResource(if (fav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
        btnFavorite.imageTintList = ColorStateList.valueOf(
            if (fav) Color.parseColor("#FFB300") else secondaryText
        )
    }

    private fun copyCurrentDefinition() {
        val text = buildShareText()
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(currentWord, text))
        Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun shareCurrentDefinition() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, buildShareText())
        }
        startActivity(Intent.createChooser(intent, "Share Definition"))
    }

    private fun buildShareText(): String {
        val r = currentResult ?: return currentWord
        val sb = StringBuilder(r.word)
        if (!r.phonetic.isNullOrBlank()) sb.append(" (${r.phonetic})")
        r.meanings.firstOrNull()?.let { mg ->
            sb.append("\n[${mg.partOfSpeech}] ")
            mg.definitions.firstOrNull()?.let { sb.append(it.definition) }
        } ?: r.wikiSummary?.let { sb.append("\n").append(it.extract) }
        return sb.toString()
    }

    private fun openUrl(url: String, preferSamsungInternet: Boolean) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (preferSamsungInternet) {
                setPackage("com.sec.android.app.sbrowser")
            }
        }
        runCatching { startActivity(intent) }.onFailure {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
        dismissAnimated()
    }

    private fun resolveTypeface(bold: Boolean): Typeface {
        val base = when (config.fontStyle) {
            "system" -> Typeface.DEFAULT
            "serif" -> Typeface.SERIF
            "sans_medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.SANS_SERIF
        }
        return if (bold) Typeface.create(base, Typeface.BOLD) else base
    }

    private fun animDuration(): Long = when (config.animationSpeed) {
        "fast" -> 150L
        "slow" -> 360L
        else -> 240L
    }

    private fun animateIn() {
        val dur = animDuration()
        cardContainer.alpha = 0f
        when (config.animationStyle) {
            "fade" -> {
                cardContainer.scaleX = 0.96f
                cardContainer.scaleY = 0.96f
                cardContainer.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(dur).setInterpolator(DecelerateInterpolator()).start()
            }
            "slide" -> {
                cardContainer.translationY = dp(48f)
                cardContainer.animate().alpha(1f).translationY(0f)
                    .setDuration(dur).setInterpolator(DecelerateInterpolator()).start()
            }
            else -> { // spring
                cardContainer.scaleX = 0.92f
                cardContainer.scaleY = 0.92f
                cardContainer.translationY = dp(28f)
                cardContainer.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(dur).setInterpolator(OvershootInterpolator(1.05f)).start()
            }
        }
    }

    private fun dismissAnimated() {
        if (isClosing) return
        isClosing = true
        val dur = (animDuration() * 0.75f).toLong()
        cardContainer.animate()
            .alpha(0f)
            .translationY(dp(36f))
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(dur)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finish()
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
            })
            .start()
    }

    override fun onDestroy() {
        mediaPlayer?.release()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
}
