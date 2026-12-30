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

        private val toolbarToView =
            Collections.synchronizedMap(WeakHashMap<Any, WeakReference<View>>())
        private val hookedListeners =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Any, Boolean>()))

        @Volatile
        private var cachedConfig: LookUpConfig = LookUpConfig()

        @Volatile
        private var lastConfigFetchMs: Long = 0L

        @Volatile
        private var suppressCopyToastUntilMs: Long = 0L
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

        // Skip critical system processes to guarantee zero bootloops / SystemUI crashes
        if (lpparam.packageName == "android" || lpparam.packageName == "com.android.systemui") {
            return
        }

        hookTextSelectionToolbar(lpparam)
        hookCopyToastSuppression()
    }

    private fun hookCopyToastSuppression() {
        runCatching {
            XposedHelpers.findAndHookMethod(
                android.widget.Toast::class.java,
                "show",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (System.currentTimeMillis() < suppressCopyToastUntilMs) {
                            param.result = null
                        }
                    }
                }
            )
        }
    }

    private fun hookTextSelectionToolbar(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cl = lpparam.classLoader

        // 1. Track FloatingActionMode -> originatingView & FloatingToolbar
        runCatching {
            val floatingToolbarClass = XposedHelpers.findClass(
                "com.android.internal.widget.floatingtoolbar.FloatingToolbar",
                cl
            )
            XposedHelpers.findAndHookConstructor(
                "com.android.internal.view.FloatingActionMode",
                cl,
                Context::class.java,
                ActionMode.Callback2::class.java,
                View::class.java,
                floatingToolbarClass,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val view = param.args[2] as? View ?: return
                        val toolbar = param.args[3] ?: return
                        toolbarToView[toolbar] = WeakReference(view)
                    }
                }
            )
        }.onFailure {
            logDebug("FloatingActionMode ctor hook skipped in ${lpparam.packageName}: ${it.message}")
        }

        // 2. Hook FloatingToolbar.doShow() (verified in One UI 9.0 / Android 17 framework.jar)
        runCatching {
            val floatingToolbarClass = XposedHelpers.findClass(
                "com.android.internal.widget.floatingtoolbar.FloatingToolbar",
                cl
            )

            XposedHelpers.findAndHookMethod(
                floatingToolbarClass,
                "doShow",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        handleToolbarBeforeShow(param.thisObject, lpparam.packageName)
                    }
                }
            )

            // 3. Hook static FloatingToolbar.getVisibleAndEnabledMenuItems(Menu) using Menu's mContext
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
                        val config = getConfig(context)
                        if (!config.enabled || config.disabledPackages.contains(lpparam.packageName)) {
                            return
                        }
                        @Suppress("UNCHECKED_CAST")
                        val items = param.result as? MutableList<MenuItem> ?: return
                        reorderMenuItems(items, config)
                    }
                }
            )

            // 4. Also hook LocalFloatingToolbarPopup.show(List, OnMenuItemClickListener, Rect)
            //    so ordering holds even when One UI skips tidy() (SUPPORT_WRITING_TOOLKIT)
            runCatching {
                val popupClass = XposedHelpers.findClass(
                    "com.android.internal.widget.floatingtoolbar.LocalFloatingToolbarPopup",
                    cl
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
                            if (!config.enabled || config.disabledPackages.contains(lpparam.packageName)) {
                                return
                            }
                            @Suppress("UNCHECKED_CAST")
                            val items = param.args[0] as? MutableList<MenuItem> ?: return
                            reorderMenuItems(items, config)
                        }
                    }
                )
            }
        }.onFailure {
            logDebug("FloatingToolbar hook failed in ${lpparam.packageName}: ${it.message}")
        }
    }

    private fun handleToolbarBeforeShow(toolbar: Any, packageName: String) {
        val context = XposedHelpers.getObjectField(toolbar, "mContext") as? Context ?: return
        val menu = XposedHelpers.getObjectField(toolbar, "mMenu") as? Menu ?: return
        val contentRect = XposedHelpers.getObjectField(toolbar, "mContentRect") as? Rect
        val listener = XposedHelpers.getObjectField(toolbar, "mMenuItemClickListener")
                as? MenuItem.OnMenuItemClickListener

        val config = getConfig(context)
        val existingProcessTextItem = findExistingLookUpItem(menu)

        if (!config.enabled || config.disabledPackages.contains(packageName)) {
            existingProcessTextItem?.isVisible = false
            menu.findItem(SYNTHETIC_ITEM_ID)?.isVisible = false
            return
        }

        // Only inject into selection-like toolbars (containing Copy, Select all, Share, or PROCESS_TEXT)
        if (!isSelectionMenu(menu)) return

        val targetItem: MenuItem = existingProcessTextItem ?: (
            menu.findItem(SYNTHETIC_ITEM_ID)
                ?: menu.add(Menu.NONE, SYNTHETIC_ITEM_ID, Menu.NONE, config.menuLabel)
        )

        targetItem.title = config.menuLabel
        targetItem.isVisible = true
        targetItem.isEnabled = true

        loadModuleIcon(context, config.menuIcon)?.let { icon ->
            targetItem.icon = icon
        }

        when (config.menuPosition) {
            "primary_start", "primary_end" ->
                targetItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT)
            "overflow" ->
                targetItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            else ->
                targetItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM or MenuItem.SHOW_AS_ACTION_WITH_TEXT)
        }

        // Wrap click listener so we capture selection rect & handle synthetic fallback
        if (listener != null && !hookedListeners.contains(listener)) {
            val wrapped = MenuItem.OnMenuItemClickListener { item ->
                if (contentRect != null) {
                    reportSelectionRect(context, contentRect)
                }
                if (item.itemId == SYNTHETIC_ITEM_ID) {
                    val view = toolbarToView[toolbar]?.get()
                    launchSyntheticLookUp(context, view, menu, listener, contentRect)
                    true
                } else {
                    listener.onMenuItemClick(item)
                }
            }
            hookedListeners.add(wrapped)
            XposedHelpers.setObjectField(toolbar, "mMenuItemClickListener", wrapped)
        }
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
            if (id == android.R.id.copy || id == android.R.id.selectAll || id == android.R.id.cut) {
                return true
            }
            val title = item.title?.toString()?.trim()?.lowercase() ?: ""
            if (title == "copy" || title == "select all") return true
            val intentAction = item.intent?.action
            if (intentAction == Intent.ACTION_PROCESS_TEXT) return true
        }
        return false
    }

    private fun findExistingLookUpItem(menu: Menu): MenuItem? {
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val pkg = item.intent?.component?.packageName
            if (pkg == MODULE_PKG) return item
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

    private fun launchSyntheticLookUp(
        context: Context,
        view: View?,
        menu: Menu,
        originalListener: MenuItem.OnMenuItemClickListener,
        rect: Rect?
    ) {
        // 1-3. Direct TextView / ViewGroup hierarchy / AccessibilityNodeInfo / reflection (no clipboard)
        val directText = extractSelectionWithoutClipboard(view)
        if (!directText.isNullOrEmpty()) {
            startPopupActivity(context, directText, rect)
            return
        }

        // 4. Last-resort fallback ONLY when user explicitly tapped Look Up:
        //    Save existing clipboard, suppress copy toast, trigger Copy, read text, and restore clipboard.
        val copyItem = findCopyMenuItem(context, menu)
        if (copyItem != null) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val savedClip = runCatching { cm?.primaryClip }.getOrNull()
            val savedText = savedClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text

            suppressCopyToastUntilMs = System.currentTimeMillis() + 650L
            originalListener.onMenuItemClick(copyItem)
            val handler = Handler(Looper.getMainLooper())
            fun finishWithClipboardRestore(attemptsLeft: Int) {
                val currentClip = runCatching { cm?.primaryClip }.getOrNull()
                val clipText = currentClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (!clipText.isNullOrEmpty() && clipText != savedText?.toString()?.trim()) {
                    runCatching {
                        if (savedClip != null) {
                            cm?.setPrimaryClip(savedClip)
                        } else {
                            cm?.clearPrimaryClip()
                        }
                    }
                    startPopupActivity(context, clipText, rect)
                } else if (attemptsLeft > 0) {
                    handler.postDelayed({ finishWithClipboardRestore(attemptsLeft - 1) }, 90L)
                } else if (!clipText.isNullOrEmpty()) {
                    startPopupActivity(context, clipText, rect)
                } else {
                    XposedBridge.log("[$TAG] Unable to extract selection in ${context.packageName}")
                }
            }
            handler.postDelayed({ finishWithClipboardRestore(2) }, 75L)
        } else {
            XposedBridge.log("[$TAG] No Copy item or TextView selection found in ${context.packageName}")
        }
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

    private fun reportSelectionRect(context: Context, rect: Rect) {
        runCatching {
            val b = Bundle().apply {
                putInt("left", rect.left)
                putInt("top", rect.top)
                putInt("right", rect.right)
                putInt("bottom", rect.bottom)
            }
            context.contentResolver.call(
                LookUpBridgeProvider.AUTHORITY_URI,
                LookUpBridgeProvider.METHOD_REPORT_RECT,
                null,
                b
            )
        }
    }

    private fun getConfig(context: Context): LookUpConfig {
        val now = System.currentTimeMillis()
        if (now - lastConfigFetchMs < 2000L) return cachedConfig

        val fromProvider = runCatching {
            context.contentResolver.call(
                LookUpBridgeProvider.AUTHORITY_URI,
                LookUpBridgeProvider.METHOD_GET_CONFIG,
                null,
                null
            )?.let { LookUpConfig.fromBundle(it) }
        }.getOrNull()

        if (fromProvider != null) {
            cachedConfig = fromProvider
            lastConfigFetchMs = now
            return fromProvider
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

    private fun logDebug(msg: String) {
        if (cachedConfig.debugLogging) {
            XposedBridge.log("[$TAG] $msg")
        }
    }
}
