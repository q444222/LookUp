<p align="center">
  <img src="docs/images/banner.jpg" alt="Look Up for Samsung One UI 9.0" width="100%" />
</p>

<h1 align="center">Look Up - iOS style Dictionary for Samsung One UI 9.0</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Android-17%20(API%2037)-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/One%20UI-9.0-387AFF?style=for-the-badge&logo=samsung&logoColor=white" />
  <img src="https://img.shields.io/badge/LSPosed-Module-7C4DFF?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Offline%20DB-WordNet%203.0-00BFA5?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Version-1.0.5-blue?style=for-the-badge" />
</p>

A standalone **LSPosed** module that brings Apple iPhone's **Look Up** text-selection experience to **Samsung Galaxy** devices running **One UI 9.0 (Android 17)**—featuring a built-in offline English dictionary, live online definitions & Wikipedia cards, audio + TTS pronunciation, and a native One UI 9.0 settings app.

---

## Preview

<p align="center">
  <img src="docs/images/lookup-preview-oneui.jpg" alt="Look Up Popup & One UI 9.0 Settings" width="360" />
</p>

---

## Features

- **System-Wide Text Selection Integration**
  - Injects **Look Up** directly into Android/One UI's floating text selection toolbar (`FloatingActionMode` + `FloatingToolbar` + `LocalFloatingToolbarPopup`) and registers `ACTION_PROCESS_TEXT`.
  - Choose exact placement: **Collapsed Bar (Start)**, **Collapsed Bar (End)**, **Expanded Overflow (⋮)**, or **System Auto**.
  - Works in Chrome, Samsung Internet, Samsung Notes, WhatsApp, Telegram, Reddit, Messages, PDF/e-book readers, and more.
- **Hybrid Offline + Online Dictionary**
  - **Offline (Zero Internet Required)**: Built-in **Princeton WordNet 3.0** SQLite database (`206,992` entries, irregular exception table, morphological stemming) + persistent SQLite cache of previous lookups.
  - **Online (Optional Toggle)**: Live Dictionary API (phonetics, examples, synonyms, antonyms, word origin), Wikipedia / Siri Knowledge summaries, and automatic translation.
- **Privacy & Clipboard Safety**
  - Never copies text on highlight; lookup only runs when you explicitly tap **Look Up**.
  - Extracts text via `PROCESS_TEXT`, `TextView`, `ViewGroup` traversal, `AccessibilityNodeInfo`, and reflection—and preserves/restores your clipboard if a custom view ever requires a fallback copy.
- **iOS & One UI 9.0 Popup Design**
  - Real-time background blur (`Window.setBackgroundBlurRadius`), adaptive positioning near the selected word, swipe-down & tap-outside dismissal, and landscape support.
  - Switch between **Samsung One UI 9.0** and **Apple iOS Look Up** visual styles, **Preserve System Font**, custom accent colors, opacity, corner radius, width/height, and animations.
  - Audio pronunciation with automatic offline `TextToSpeech` fallback, **Retry** button, **Search History**, **Favorites**, and quick search in Google or Samsung Internet.

---

## Verified One UI 9.0 Hook Architecture

| Component | Target | Purpose |
| :--- | :--- | :--- |
| `FloatingActionMode` | Constructor `(Context, Callback2, View, FloatingToolbar)` | Tracks originating `View` per toolbar |
| `FloatingToolbar` | `doShow()` & `getVisibleAndEnabledMenuItems(Menu)` | Injects **Look Up** item, wraps click listener, captures `mContentRect` |
| `LocalFloatingToolbarPopup` | `show(List, OnMenuItemClickListener, Rect)` | Enforces collapsed/overflow ordering on One UI 9.0 |
| `Toast` | `show()` | Suppresses `"Copied"` toast during rare fallback copy |
| `LookUpBridgeProvider` | `content://com.samsung.lookup.bridge` | Syncs live settings & selection coordinates without reboot |

> **Safety**: `android` (System Framework) and `com.android.systemui` are explicitly skipped—zero bootloop or SystemUI crash risk, and no `/system` partition files are modified.

---

## Recommended LSPosed Scope

Enable **Look Up** in **LSPosed Manager** and select:
- `com.samsung.lookup` *(module self-hook for active status)*
- `com.android.chrome`
- `com.sec.android.app.sbrowser`
- `com.samsung.android.app.notes`
- `com.reddit.frontpage`
- `com.whatsapp`
- `org.telegram.messenger` / `tw.nekomimi.nekogram`
- `com.google.android.apps.messaging` / `com.samsung.android.messaging`
- `com.adobe.reader` / `com.amazon.kindle`

> **Do NOT enable** `android` or `com.android.systemui`.

---

## Build From Source

```bash
git clone https://github.com/<your-username>/<your-repo>.git
cd <your-repo>
gradle assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Troubleshooting

- **"Module Inactive" in Settings**: Enable **Look Up** in LSPosed Manager, check `com.samsung.lookup` in its scope, then force-close and reopen **Look Up**.
- **Menu Position didn't update in an app**: Force-stop the target app once after changing **Menu Position** or LSPosed scope (no reboot needed).
- **No background blur**: Check One UI **Settings → Accessibility → Vision enhancements** and ensure *Reduce transparency and blur* is turned off.

---

## License & Attribution

- Source code is licensed under the **MIT License** (see [LICENSE](LICENSE)).
- Built-in offline English dictionary (`app/src/main/assets/wordnet_en.db`) is derived from **Princeton WordNet 3.0** (Copyright © 2006 Princeton University), distributed under the WordNet 3.0 License.
