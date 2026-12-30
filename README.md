<p align="center">
  <img src="docs/images/banner.jpg" alt="Look Up for Samsung One UI" width="100%" />
</p><h1 align="center">📖 Look Up</h1><p align="center">
  <b>iOS-inspired dictionary lookup for Samsung One UI</b>
</p><p align="center">
  <img src="https://img.shields.io/badge/Version-1.0.5-blue?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Android-17-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/One_UI-9.0-387AFF?style=for-the-badge&logo=samsung&logoColor=white" />
  <img src="https://img.shields.io/badge/LSPosed-Module-7C4DFF?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Offline-WordNet_3.0-00BFA5?style=for-the-badge" />
</p><p align="center">
  <a href="#-features">Features</a> •
  <a href="#-preview">Preview</a> •
  <a href="#-installation">Installation</a> •
  <a href="#-configuration">Configuration</a> •
  <a href="#-build-from-source">Build</a>
</p>---

✨ Overview

Look Up is a standalone LSPosed module that brings an iPhone-inspired dictionary lookup experience to Samsung Galaxy devices.

Highlight a word, tap Look Up, and view its definition in a customizable floating popup without leaving your current application.

With a built-in offline dictionary and optional online sources, Look Up works without requiring Samsung Dictionary.

📸 Preview

<p align="center">
  <img src="docs/images/lookup-preview-oneui.jpg" alt="Look Up popup and One UI settings" width="380" />
</p>---

🚀 Features

📚 Hybrid Dictionary

- Built-in Princeton WordNet 3.0 English dictionary.
- Offline word stemming and irregular word support.
- Persistent caching of previous definitions.
- Optional online dictionary lookup.
- Wikipedia information.
- Synonyms, antonyms and example sentences.
- Word pronunciation.
- Optional Samsung Dictionary integration.

🎨 Customizable Popup

- iOS and Samsung One UI visual styles.
- Background blur.
- Custom accent colours.
- Adjustable opacity and corner radius.
- Adjustable popup dimensions.
- Adaptive positioning near selected text.
- Swipe-down and tap-outside dismissal.
- Dark and light mode.

⚡ Text Selection Integration

- Look Up option in the floating text-selection toolbar.
- Customizable toolbar placement.
- Collapsed toolbar and overflow menu options.
- Support for compatible applications.

⭐ Additional Features

- Search history.
- Favourite words.
- Pronunciation playback.
- Retry failed online requests.

🔒 Privacy & Clipboard

- No automatic copying when highlighting text.
- Online lookup can be disabled.
- Lookup begins when explicitly selected.
- Independent offline dictionary.

---

📱 Compatibility

Component| Target
Device| Samsung Galaxy S24 Ultra
Android| 17
One UI| 9.0
Firmware| S928BXXS6EZL1
Framework| LSPosed
Root| KernelSU
Module version| 1.0.5

Compatibility with other devices and firmware versions may vary.

---

📲 Installation

1. Download the latest APK from "Releases" (https://github.com/q444222/LookUp/releases).
2. Install the APK.
3. Open LSPosed Manager.
4. Enable the Look Up module.
5. Include the apps you want to use Look Up in the module scope.
6. Force-stop and reopen the selected applications.
7. Highlight a word and tap Look Up.

---

⚙️ Configuration

Open the Look Up settings app to customize your experience.

Popup appearance

- Select iOS or One UI style.
- Adjust popup size and position.
- Customize accent colour and opacity.
- Configure blur and corner radius.

Dictionary preferences

- Enable or disable online lookup.
- Configure pronunciation.
- Access search history and favourites.
- Use the built-in offline dictionary without Samsung Dictionary.

Toolbar placement

- System Auto
- Collapsed Bar — Start
- Collapsed Bar — End
- Expanded Overflow Menu

---

📖 Dictionary Sources

Source| Internet required
Princeton WordNet 3.0| No
Cached definitions| No
Online dictionary API| Yes
Wikipedia| Yes
Samsung Dictionary| Optional integration

---

🎯 LSPosed Scope

Enable the module in LSPosed and include the apps you want to use Look Up in the module scope.

---

🛠️ Build from Source

Clone the repository:

git clone https://github.com/q444222/LookUp.git
cd LookUp

Build the debug APK:

gradle assembleDebug

The generated APK can be found in:

app/build/outputs/apk/debug/

---

🧩 Troubleshooting

Look Up does not appear

Check the application's LSPosed scope, then force-stop and reopen the application.

Toolbar position does not update

Restart the affected application after changing the placement settings.

No offline definition

WordNet may not contain every word, phrase, proper noun or specialized term. Enable online lookup for additional results.

---

📜 Credits & Attribution

- "Princeton WordNet 3.0" (https://wordnet.princeton.edu/) — Offline lexical database.
- "LSPosed" (https://github.com/LSPosed/LSPosed) — Module framework.
- "KernelSU" (https://github.com/tiann/KernelSU) — Root environment.

WordNet is copyright © Princeton University and is distributed under its respective license.

---

⚠️ Disclaimer

Look Up is an independent, unofficial customization project. It is not affiliated with, endorsed by, or sponsored by Samsung or Apple.

Compatibility may vary across applications and firmware versions.

---

⭐ Support

If you find this module useful, consider giving the repository a star.

<p align="center">
  <b>Made for the Samsung customization community.</b>
</p>