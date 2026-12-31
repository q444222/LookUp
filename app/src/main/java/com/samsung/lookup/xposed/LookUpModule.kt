package com.samsung.lookup.xposed

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import com.samsung.lookup.R
import com.samsung.lookup.data.LookUpBridgeProvider
import com.samsung.lookup.data.LookUpConfig
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

class LookUpModule : IXposedHookLoadPackage {

    companion object {
        private const val MODULE_PKG = "com.samsung.lookup"
        private const val TAG = "LookUpLSPosed"
        private const val SYNTHETIC_ITEM_ID = 0x5A100C01

        private val ourItems: MutableMap<MenuItem, WeakReference<() -> Unit>> =
            Collections.synchronizedMap(WeakHashMap<MenuItem, WeakReference<() -> Unit>>())

        @Volatile
        private var lastSyntheticTap: WeakReference<() -> Unit>? = null

        @Volatile
        private var cachedConfig: LookUpConfig = LookUpConfig()

        @Volatile
        private var lastConfigFetchMs: Long = 0L

        @Volatile
        private var captureUntilMs: Long = 0L

        @Volatile
        private var onCaptured: ((String) -> Unit)? = null

        @Volatile
        private var bridgeUnavailableUntilMs: Long = 0L
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == MODULE_PKG) {
            runCatching {
                XposedHelpers.findAndHookMethod(
                    "$MODULE_PKG.xposed.ModuleStatus",
                    lpparam.classLoader,
                    "isModuleActive",
                    XC_MethodReplacement.returnConstant(true)
                )
            }
            return
        }

        // Skip system_server ('android') and SystemUI (clipboard is intercepted before IPC)
        if (lpparam.packageName == "android" || lpparam.packageName == "com.android.systemui") {
            return
        }

        hookTextSelectionToolbar(lpparam)
        hookClipboardCapture()
    }

    /** While a capture is armed, read the copied text and cancel setPrimaryClip before it hits the clipboard. */
    private fun hookClipboardCapture() {
        runCatching {
            XposedHelpers.findAndHookMethod(
                ClipboardManager::class.java,
                "setPrimaryClip",
                android.content.ClipData::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val callback = onCaptured ?: return
                        if (android.os.SystemClock.elapsedRealtime() > captureUntilMs) {
                            onCaptured = null
                            return
                        }
                        val clip = param.args[0] as? android.content.ClipData ?: return
                        if (clip.itemCount == 0) return
                        val item = clip.getItemAt(0)
                        val text = (item.text ?: item.htmlText)?.toString()?.trim()
                        if (text.isNullOrEmpty()) return
                        onCaptured = null
                        param.result = null // never written: no toast, no clipboard history
                        Handler(Looper.getMainLooper()).post { callback(text) }
                    }
                }
            )
        }.onFailure { XposedBridge.log("[$TAG] Clipboard hook failed: ${it.message}") }
    }

    /**
     * Wraps the app's ActionMode callback, so menu taps reach us however the toolbar is drawn.
     * Telegram and its forks ship their own copy of FloatingActionMode.
     */
    private fun hookTextSelectionToolbar(lpparam: XC_LoadPackage.LoadPackageParam) {
        for (name in arrayOf(
            "com.android.internal.view.FloatingActionMode",
            "org.telegram.ui.ActionBar.FloatingActionMode"
        )) {
            runCatching {
                XposedBridge.hookAllConstructors(
                    XposedHelpers.findClass(name, lpparam.classLoader),
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val view = param.args.firstOrNull { it is View } as? View ?: return
                            for (i in param.args.indices) {
                                val cb = param.args[i] as? ActionMode.Callback2 ?: continue
                                param.args[i] = LookUpCallback(cb, view, lpparam.packageName)
                            }
                        }
                    }
                )
                XposedBridge.log("[$TAG] hooked $name in ${lpparam.packageName}")
            }
        }

        val floatingToolbarClass = runCatching {
            XposedHelpers.findClass("com.android.internal.widget.floatingtoolbar.FloatingToolbar", lpparam.classLoader)
        }.getOrNull()

        if (floatingToolbarClass != null) {
            runCatching {
                XposedHelpers.findAndHookMethod(
                    floatingToolbarClass,
                    "setOnMenuItemClickListener",
                    MenuItem.OnMenuItemClickListener::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val inner = param.args[0] as? MenuItem.OnMenuItemClickListener ?: return
                            param.args[0] = MenuItem.OnMenuItemClickListener { item ->
                                val tap = ourItems[item]?.get()
                                    ?: if (item.itemId == SYNTHETIC_ITEM_ID) lastSyntheticTap?.get() else null
                                if (tap != null) {
                                    tap()
                                    true
                                } else {
                                    inner.onMenuItemClick(item)
                                }
                            }
                        }
                    }
                )
            }

            // Enforce ordering & deduplicate right before display
            runCatching {
                XposedHelpers.findAndHookMethod(
                    floatingToolbarClass,
                    "doShow",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val context = runCatching {
                                XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                            }.getOrNull() ?: return
                            val menu = runCatching {
                                XposedHelpers.getObjectField(param.thisObject, "mMenu") as? Menu
                            }.getOrNull() ?: return
                            val tap = lastSyntheticTap?.get() ?: {
                                val container = runCatching {
                                    XposedHelpers.getObjectField(param.thisObject, "mContainerView") as? View
                                }.getOrNull()
                                val focused = container?.rootView?.findFocus()
                                val contentRect = runCatching {
                                    XposedHelpers.getObjectField(param.thisObject, "mContentRect") as? Rect
                                }.getOrNull()
                                val direct = extractSelectionWithoutClipboard(focused)
                                if (!direct.isNullOrEmpty()) {
                                    startPopupActivity(context, direct, contentRect)
                                } else {
                                    val copyItem = findCopyMenuItem(context, menu)
                                    val listener = runCatching {
                                        XposedHelpers.getObjectField(param.thisObject, "mMenuItemClickListener")
                                            as? MenuItem.OnMenuItemClickListener
                                    }.getOrNull()
                                    captureViaCopy(context, focused, copyItem, contentRect) { item ->
                                        if (listener == null || !listener.onMenuItemClick(item)) {
                                            menu.performIdentifierAction(item.itemId, 0)
                                        }
                                    }
                                }
                            }
                            inject(menu, context, lpparam.packageName, tap)
                        }
                    }
                )
            }

            runCatching {
                XposedHelpers.findAndHookMethod(
                    floatingToolbarClass,
                    "getVisibleAndEnabledMenuItems",
                    Menu::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val menu = param.args[0] ?: return
                            val context = runCatching {
                                XposedHelpers.getObjectField(menu, "mContext") as? Context
                            }.getOrNull() ?: return
                            @Suppress("UNCHECKED_CAST")
                            val items = param.result as? MutableList<MenuItem> ?: return
                            val config = getConfig(context)
                            deduplicateLookUpItems(items, config)
                            reorderMenuItems(items, config)
                        }
                    }
                )
            }
        }

        // Enforce ordering, deduplication & click interception in LocalFloatingToolbarPopup.show(...)
        runCatching {
            val popupClass = XposedHelpers.findClass(
                "com.android.internal.widget.floatingtoolbar.LocalFloatingToolbarPopup",
                lpparam.classLoader
            )
            XposedHelpers.findAndHookMethod(
                popupClass,
                "show",
                List::class.java,
                MenuItem.OnMenuItemClickListener::class.java,
                Rect::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val context = runCatching {
                            XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                        }.getOrNull() ?: return
                        val config = getConfig(context)
                        if (!config.enabled || config.disabledPackages.contains(lpparam.packageName)) return
                        @Suppress("UNCHECKED_CAST")
                        val items = param.args[0] as? MutableList<MenuItem> ?: return
                        deduplicateLookUpItems(items, config)
                        reorderMenuItems(items, config)

                        val inner = param.args[1] as? MenuItem.OnMenuItemClickListener ?: return
                        param.args[1] = MenuItem.OnMenuItemClickListener { item ->
                            val tap = ourItems[item]?.get()
                                ?: if (item.itemId == SYNTHETIC_ITEM_ID) lastSyntheticTap?.get() else null
                            if (tap != null) {
                                tap()
                                true
                            } else {
                                inner.onMenuItemClick(item)
                            }
                        }
                    }
                }
            )
        }
    }

    private inner class LookUpCallback(
        private val original: ActionMode.Callback2,
        private val view: View,
        private val packageName: String
    ) : ActionMode.Callback2() {
        private val rect = Rect()
        private var tap: (() -> Unit)? = null

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean =
            original.onCreateActionMode(mode, menu)

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            val changed = original.onPrepareActionMode(mode, menu)
            val handler = tap ?: { lookUp(mode) }.also { tap = it }
            lastSyntheticTap = WeakReference(handler)
            val added = runCatching { inject(menu, view.context, packageName, handler) }.getOrElse {
                XposedBridge.log("[$TAG] inject failed in $packageName: $it")
                false
            }
            return added || changed
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val tapFn = ourItems[item]?.get()
                ?: if (item.itemId == SYNTHETIC_ITEM_ID) (tap ?: lastSyntheticTap?.get()) else null
            if (tapFn != null) {
                tapFn()
                return true
            }
            return original.onActionItemClicked(mode, item)
        }

        private fun lookUp(mode: ActionMode) {
            XposedBridge.log("[$TAG] tapped in $packageName on ${view.javaClass.name}")
            runCatching {
                val context = view.context
                // Text fields: rect is unreliable with the keyboard up, so use the default position
                val editing = view is android.widget.EditText || view.onCheckIsTextEditor()
                val screenH = context.resources.displayMetrics.heightPixels
                val bounds = if (editing || rect.isEmpty || rect.top < 0 || rect.bottom > screenH) null else Rect(rect)
                val direct = extractSelectionWithoutClipboard(view)
                if (!direct.isNullOrEmpty()) {
                    startPopupActivity(context, direct, bounds)
                } else {
                    val copyItem = findCopyMenuItem(context, mode.menu)
                    captureViaCopy(context, view, copyItem, bounds) { item ->
                        if (!original.onActionItemClicked(mode, item)) {
                            mode.menu.performIdentifierAction(item.itemId, 0)
                        }
                    }
                }
            }.onFailure { XposedBridge.log("[$TAG] lookup failed in $packageName: $it") }
        }

        override fun onDestroyActionMode(mode: ActionMode) = original.onDestroyActionMode(mode)

        override fun onGetContentRect(mode: ActionMode, v: View?, outRect: Rect) {
            original.onGetContentRect(mode, v, outRect)
            val origin = IntArray(2)
            view.getLocationOnScreen(origin)
            rect.set(outRect)
            rect.offset(origin[0], origin[1])
        }
    }

    private fun inject(menu: Menu, context: Context, packageName: String, tap: () -> Unit): Boolean {
        val config = getConfig(context)
        val enabled = config.enabled && !config.disabledPackages.contains(packageName)
        if (enabled && !isSelectionMenu(menu)) return false

        val nativeItem = findExistingLookUpItem(menu, config)
        if (!enabled) {
            var hidden = false
            if (nativeItem != null && nativeItem.isVisible) {
                nativeItem.isVisible = false
                hidden = true
            }
            menu.findItem(SYNTHETIC_ITEM_ID)?.let {
                if (it.isVisible) hidden = true
                it.isVisible = false
            }
            return hidden
        }

        // Preserve Android's native ACTION_PROCESS_TEXT item when present (works without clipboard in EditText/text fields)
        if (nativeItem != null && nativeItem.intent?.action == Intent.ACTION_PROCESS_TEXT) {
            menu.findItem(SYNTHETIC_ITEM_ID)?.isVisible = false
            nativeItem.title = config.menuLabel
            nativeItem.isVisible = true
            nativeItem.isEnabled = true
            loadModuleIcon(context, config.menuIcon)?.let { nativeItem.icon = it }
            nativeItem.setShowAsAction(
                when (config.menuPosition) {
                    "primary_start", "primary_end" -> MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT
                    "overflow" -> MenuItem.SHOW_AS_ACTION_NEVER
                    else -> MenuItem.SHOW_AS_ACTION_IF_ROOM or MenuItem.SHOW_AS_ACTION_WITH_TEXT
                }
            )
            return true
        }

        val present = menu.findItem(SYNTHETIC_ITEM_ID)
        val item = present ?: menu.add(Menu.NONE, SYNTHETIC_ITEM_ID, Menu.NONE, config.menuLabel)
        ourItems[item] = WeakReference(tap)
        lastSyntheticTap = WeakReference(tap)
        item.setOnMenuItemClickListener {
            tap()
            true
        }
        item.title = config.menuLabel
        item.isVisible = true
        item.isEnabled = true
        loadModuleIcon(context, config.menuIcon)?.let { item.icon = it }
        item.setShowAsAction(
            when (config.menuPosition) {
                "primary_start", "primary_end" -> MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT
                "overflow" -> MenuItem.SHOW_AS_ACTION_NEVER
                else -> MenuItem.SHOW_AS_ACTION_IF_ROOM or MenuItem.SHOW_AS_ACTION_WITH_TEXT
            }
        )
        if (present == null) XposedBridge.log("[$TAG] button added in $packageName")
        return present == null
    }

    private fun deduplicateLookUpItems(items: MutableList<MenuItem>, config: LookUpConfig) {
        val nativeItem = items.firstOrNull {
            it.itemId != SYNTHETIC_ITEM_ID && (
                it.intent?.component?.packageName == MODULE_PKG ||
                    it.title?.toString()?.trim().equals("Look Up", ignoreCase = true) ||
                    it.title?.toString()?.trim().equals(config.menuLabel, ignoreCase = true)
                )
        } ?: return

        // Native PROCESS_TEXT item exists: remove any synthetic duplicate and style the native one
        items.removeAll { it.itemId == SYNTHETIC_ITEM_ID }
        nativeItem.title = config.menuLabel
        nativeItem.setShowAsAction(
            when (config.menuPosition) {
                "primary_start", "primary_end" -> MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT
                "overflow" -> MenuItem.SHOW_AS_ACTION_NEVER
                else -> MenuItem.SHOW_AS_ACTION_IF_ROOM or MenuItem.SHOW_AS_ACTION_WITH_TEXT
            }
        )
    }

    private fun reorderMenuItems(items: MutableList<MenuItem>, config: LookUpConfig) {
        val idx = items.indexOfFirst { isOurLookUpItem(it, config.menuLabel) }
        if (idx == -1) return
        val item = items.removeAt(idx)
        when (config.menuPosition) {
            "primary_start" -> items.add(0, item)
            "primary_end" -> {
                val shareIdx = items.indexOfFirst {
                    it.itemId == android.R.id.shareText ||
                        it.title?.toString()?.contains("Share", ignoreCase = true) == true
                }
                val insertAt = if (shareIdx >= 0) shareIdx else items.size.coerceAtMost(3)
                items.add(insertAt.coerceIn(0, items.size), item)
            }
            "overflow" -> items.add(item)
            else -> items.add(idx.coerceIn(0, items.size), item)
        }
    }

    private fun isSelectionMenu(menu: Menu): Boolean {
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val id = item.itemId
            if (id == android.R.id.copy || id == android.R.id.cut) {
                return true
            }
            val title = item.title?.toString()?.trim()?.lowercase() ?: ""
            if (title == "copy" || title == "cut") return true
            val intentAction = item.intent?.action
            if (intentAction == Intent.ACTION_PROCESS_TEXT) return true
        }
        return false
    }

    private fun findExistingLookUpItem(menu: Menu, config: LookUpConfig): MenuItem? {
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val pkg = item.intent?.component?.packageName
            if (pkg == MODULE_PKG) return item
            val title = item.title?.toString()?.trim()
            if (title.equals("Look Up", ignoreCase = true) ||
                title.equals(config.menuLabel, ignoreCase = true)
            ) {
                if (item.itemId != SYNTHETIC_ITEM_ID) return item
            }
        }
        return null
    }

    private fun isOurLookUpItem(item: MenuItem, label: String): Boolean {
        if (item.itemId == SYNTHETIC_ITEM_ID) return true
        if (item.intent?.component?.packageName == MODULE_PKG) return true
        return item.title?.toString() == label
    }

    private fun findCopyMenuItem(context: Context, menu: Menu): MenuItem? {
        menu.findItem(android.R.id.copy)?.let { return it }
        val sysCopy = runCatching { context.getString(android.R.string.copy) }.getOrNull()
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val title = item.title?.toString()?.trim() ?: continue
            if (title.equals("Copy", ignoreCase = true) ||
                (sysCopy != null && title.equals(sysCopy, ignoreCase = true))
            ) {
                return item
            }
        }
        // Browsers often use their own IDs, e.g. select_action_menu_copy
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val name = runCatching { context.resources.getResourceEntryName(item.itemId) }.getOrNull()
            if (name != null && name.endsWith("copy", ignoreCase = true)) return item
        }
        return null
    }

    private fun extractSelectionWithoutClipboard(view: View?): String? {
        if (view == null) return null
        if (view is TextView) {
            val start = view.selectionStart
            val end = view.selectionEnd
            if (start >= 0 && end > start && end <= view.text.length) {
                val selected = view.text.subSequence(start, end).toString().trim()
                if (selected.isNotEmpty()) return selected
            }
        }
        val a11yText = runCatching {
            val info = view.createAccessibilityNodeInfo() ?: return@runCatching null
            val start = info.textSelectionStart
            val end = info.textSelectionEnd
            val full = info.text
            if (full != null && start >= 0 && end > start && end <= full.length) {
                full.subSequence(start, end).toString().trim()
            } else null
        }.getOrNull()
        if (!a11yText.isNullOrEmpty()) return a11yText

        val reflected = runCatching {
            view.javaClass.getMethod("getSelectedText").invoke(view)?.toString()?.trim()
        }.getOrNull()
        if (!reflected.isNullOrEmpty()) return reflected

        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val childText = extractSelectionWithoutClipboard(view.getChildAt(i))
                if (!childText.isNullOrEmpty()) return childText
            }
        }
        return null
    }

    private fun captureViaCopy(
        context: Context,
        view: View?,
        copyItem: MenuItem?,
        rect: Rect?,
        triggerCopy: (MenuItem) -> Unit
    ) {
        captureUntilMs = android.os.SystemClock.elapsedRealtime() + 1500L
        onCaptured = { text -> startPopupActivity(context, text, rect) }
        if (copyItem != null) {
            triggerCopy(copyItem)
        } else {
            // No recognisable Copy item: ask the focused view to copy, as a keyboard would
            val now = android.os.SystemClock.uptimeMillis()
            for (action in intArrayOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                view?.dispatchKeyEvent(
                    android.view.KeyEvent(
                        now, now, action, android.view.KeyEvent.KEYCODE_C, 0,
                        android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON
                    )
                )
            }
        }
        Handler(Looper.getMainLooper()).postDelayed({
            if (onCaptured != null && android.os.SystemClock.elapsedRealtime() >= captureUntilMs) {
                onCaptured = null
                XposedBridge.log("[$TAG] Capture failed in ${context.packageName}, copyItem=${copyItem?.title}")
            }
        }, 1600L)
    }

    private fun startPopupActivity(context: Context, text: String, rect: Rect?) {
        runCatching {
            val intent = Intent("com.samsung.lookup.ACTION_LOOKUP").apply {
                setPackage(MODULE_PKG)
                putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                if (rect != null) {
                    putExtra("selection_rect", rect)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        }.onFailure {
            XposedBridge.log("[$TAG] Failed to launch LookUpPopupActivity: ${it.message}")
        }
    }

    private fun getConfig(context: Context): LookUpConfig {
        val now = System.currentTimeMillis()
        if (now - lastConfigFetchMs < 2000L) return cachedConfig

        if (now >= bridgeUnavailableUntilMs) {
            val fromProvider = runCatching {
                context.contentResolver.call(
                    LookUpBridgeProvider.AUTHORITY_URI,
                    LookUpBridgeProvider.METHOD_GET_CONFIG,
                    null,
                    null
                )?.let { LookUpConfig.fromBundle(it) }
            }.onFailure {
                bridgeUnavailableUntilMs = now + 60_000L
            }.getOrNull()

            if (fromProvider != null) {
                cachedConfig = fromProvider
                lastConfigFetchMs = now
                return fromProvider
            }
        }

        val xPrefs = runCatching {
            XSharedPreferences(MODULE_PKG, "lookup_prefs").apply { reload() }
        }.getOrNull()
        if (xPrefs != null) {
            cachedConfig = LookUpConfig(
                enabled = xPrefs.getBoolean("enabled", true),
                menuLabel = xPrefs.getString("menuLabel", "Look Up") ?: "Look Up",
                menuIcon = xPrefs.getString("menuIcon", "search") ?: "search",
                menuPosition = xPrefs.getString("menuPosition", "primary_end") ?: "primary_end",
                debugLogging = xPrefs.getBoolean("debugLogging", false),
                disabledPackages = xPrefs.getStringSet("disabledPackages", emptySet()) ?: emptySet()
            )
            lastConfigFetchMs = now
        }
        return cachedConfig
    }

    private fun loadModuleIcon(context: Context, iconKey: String): Drawable? {
        return runCatching {
            val modCtx = context.createPackageContext(MODULE_PKG, Context.CONTEXT_IGNORE_SECURITY)
            val resId = when (iconKey) {
                "book" -> R.drawable.ic_menu_book
                "sparkle" -> R.drawable.ic_menu_sparkle
                "translate" -> R.drawable.ic_menu_translate
                else -> R.drawable.ic_menu_search
            }
            modCtx.getDrawable(resId)
        }.getOrNull()
    }
}
