<div align="center">
<img src="https://github.com/karen-kharatian/Maxima-on-Android/blob/main/app/icon-src/moalogo.png" width="10%" />

# Maxima on Android 5.50.0

<div align="center">

<a href="https://github.com/karen-kharatian/Maxima-on-Android/releases/latest">
  <img src="https://img.shields.io/badge/Download-Latest%20version-1E90FF?style=for-the-badge&logo=android&logoColor=white" height="40" alt="Download latest version">
</a>
&nbsp;
<a href="https://k-soft.itch.io/maxima-on-android/purchase">
  <img src="https://img.shields.io/badge/Donate-FF8C00?style=for-the-badge" height="40" alt="Donate">
</a>

</div>

### A fork of MoA by Yasuaki Honda, developed and maintained by Karen Kharatian.

<small>
Copyright (C) 2012-2019 <a href="https://github.com/YasuakiHonda">Yasuaki Honda</a><br>
Copyright (C) 2026-2027 <a href="https://github.com/karen-kharatian">Karen Kharatian</a><br>
This fork is licensed under GPLv3 or later.
</small>



![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![Target SDK](https://img.shields.io/badge/target%20SDK-37-blue)
![Maxima](https://img.shields.io/badge/Maxima-5.50.0-orange)
![ECL](https://img.shields.io/badge/ECL-26.5.5-lightgrey)
![Gnuplot](https://img.shields.io/badge/Gnuplot-6.0.6-red)
![MathJax](https://img.shields.io/badge/MathJax-4.1.3-green)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)

</div>

---

## ✨ Overview

**Maxima on Android** (MoA) brings the [Maxima](https://maxima.sourceforge.io/) computer algebra system to Android devices. The app runs Maxima, Gnuplot and QEPCAD B as native programs for `arm64-v8a` and `x86_64`, and displays the Maxima manual and MathJax-rendered output in web views.

<img src="https://img.itch.zone/aW1hZ2UvNTU1NDEzNC8zNTA0ODM3OC5wbmc=/original/%2Fml%2FXL.png" width="20%" /><img src="https://img.itch.zone/aW1hZ2UvNTU1NDEzNC8zNTA0ODM3Ny5wbmc=/original/DVmqn%2F.png" width="20%" /><img src="https://img.itch.zone/aW1hZ2UvNTU1NDEzNC8zNTI5NDIyNC5wbmc=/original/s3srfq.png" width="20%" /><img src="https://img.itch.zone/aW1hZ2UvNTU1NDEzNC8zNTE4Njk3My5wbmc=/original/%2ByMNfC.png" width="20%" /><img src="https://img.itch.zone/aW1hZ2UvNTU1NDEzNC8zNTE4Njk2My5wbmc=/original/lB3YH8.png" width="20%" />

## 📋 System Requirements

### Android Device (Runtime)
* **Operating System:** Android 7.0 (API level 24) or higher *(targets API level 37)*
* **CPU Architecture (ABI):** 64-bit devices only — `arm64-v8a` or `x86_64` *(32-bit `armeabi-v7a` and `x86` architectures are not supported)*
* **Memory Page Size:** Compatible with both **4 KB** and **16 KB** memory page sizes

### Development Environment (Build & Testing)
* **Build System:** Android Studio / Gradle **9.9.4** *(wrapper included)*, Android Gradle Plugin **9.5.3**
* **Android SDK:** Compile & Target SDK **37** *(Min SDK **24**)*
* **JDK:** Java **25** for the Gradle daemon *(configured in `gradle/gradle-daemon-jvm.properties`)*; Java **17** source/target compatibility
* **Native Binaries:** Prebuilt native bundle (`moa-native.zip`) is downloaded automatically on first build from the [Maxima-on-Android-native](https://github.com/karen-kharatian/Maxima-on-Android-native) GitHub Release (configured in `app/build.gradle.kts`); **Docker** is only required if building native components locally in that repository

#### Testing
```text
./gradlew testDebugUnitTest          JVM unit tests (app/src/test)
./gradlew lintDebug                  Android Lint; any error fails the build
./gradlew check                      both of the above
```

---

## 🧩 Bundled components

| Component | Original MoA |  This fork  |
|-----------|:------------:|:-----------:|
| Maxima    | 5.41.0       | **5.50.0**  |
| ECL       | 16.1.3       | **26.5.5**  |
| Gnuplot   | 5.2.4        | **6.0.6**   |
| MathJax   | 2.7.5        | **4.1.3**   |
| QEPCAD B  | 1.69         | **1.74**    |
| SACLIB    | 2.2.6        | **2.2.8**   |

---

## 👥 Contributors

### 🛠️ [Karen Kharatian](https://github.com/karen-kharatian/Maxima-on-Android) — maintainer and developer of the fork

Maintains and actively develops this fork, modernizing its architecture, user interface, and build system while keeping bundled components up to date:

**Responsive calculations**
- **Non-blocking UI:** Maxima and QEPCAD B computations now run on a dedicated background worker (`ExecutorService`), keeping the UI responsive even during long-running operations. Users can continue scrolling and zooming, as well as navigate to `Manual`, `Graph`, `Preferences`, and `About` screens without interrupting ongoing computations or causing UI freezes and ANR dialogs.
- **Fast formula output:** The app now uses **MathJax 4** with modern Promise-based rendering. Formulas are rendered remarkably fast, auto-scrolling is much quicker, and the next input prompt appears immediately.
- **Background computation:** Calculations continue running even when the app is minimized, allowing you to switch to other apps and return to the finished result.
- **New session button:** Added a toolbar button to the left of the Reset/Stop button that performs a full session restart. Tapping it forcibly terminates the active Maxima (and QEPCAD B) process even during an ongoing computation, removes temporary plot/QEPCAD files, clears the console output, input field, and queued manual examples, and starts a fresh Maxima process at `(%i1)`.
- **Stop & reset button:** Added a dual-purpose toolbar button next to the overflow menu. While a computation is running, it switches to a stop icon to softly interrupt the active Maxima evaluation (or abort QEPCAD B) without restarting the session, preserving any output already printed and showing `Computation interrupted.` at `%oN`. When idle, it switches to a reset icon that sends `kill(all);` (echoed in `%iN`) without clearing the text currently typed in the input field.
- **Progress & input state:** Added an indeterminate horizontal progress bar above the input field during active computations. While computing, the `Send` button, keyboard `Enter`/`Send` actions, output formula reuse (`%oN`), and the `Sessions` menu item are disabled, while the input field remains editable so you can prepare the next command or insert manual examples in advance.
- **Saved sessions:** Replaced the legacy `Save`, `Restore`, and `Playback` submenu with a dedicated `Sessions` manager accessible from the overflow menu. Save the current session (all `%iN` inputs, results, definitions, and the latest `Graph` output, excluding text in the input field) with an optional, non-unique name stored locally inside the app. Reorder entries with animated up/down controls, rename or delete saved sessions, and tap play to clear the console and restore a session.
- **Full Application Quit:** The `Quit` button is now accessible even during ongoing computations and fully terminates the application, including active Maxima and QEPCAD B child processes. Process termination is handled off the UI thread, allowing the app to close cleanly at any time. Unlike the original version, which only sends the app to the background, the new implementation actually exits the application.

**Interface & theming**
- **Dark Mode:** Added full Dark Mode support — follow the system preference or manually choose a Light or Dark theme.
- **Modernized interface:** Applied numerous UI improvements across the app, added missing menu bars, and removed unnecessary buttons.
- **Pinch-to-zoom (two-finger zoom):** Fixed two issues from the original app where zooming in prevented zooming back out and changing zoom required restarting the app for text wrapping to adjust. Zoom can now be freely increased and decreased, with the page layout reflowing immediately without a restart.
- **Circular send button:** Replaced the text `Enter` button with a circular messenger-style send icon button featuring theme-aware enabled and disabled states.
- **Full-screen command input:** Added a toolbar button with an edit note icon to the left of the overflow menu that opens a dedicated `Command input` screen alongside the existing single-line field. It provides a vertically scrollable, line-wrapped editor with Maxima autocompletion (including on new lines), matching the configured input text size, an `Enter` key for line breaks, and full two-way text synchronization with the main screen. Its toolbar includes a `Clear` button to erase all text, a `Manual` shortcut that returns directly to `Command input` (and loads tapped examples into it), and a `Send` button that submits the command and mirrors the main screen's enabled state.
- **Font size controls:** Improved font size settings in `Preferences` with intuitive sliders, dedicated units (`sp` for input, `px` for MathJax output), and a live text preview.
- **Display overflow:** Added a `Preferences` setting to control how wide MathJax output formulas behave — choose between `Line break` (default) to wrap long expressions onto multiple lines or `Scroll` for horizontal scrolling. Changes apply immediately to already rendered formulas.
- **Save graph as PNG:** Added a save button to the top-right toolbar of the `Graph` screen to export the displayed plot as a PNG image with a white background using the system save dialog (no storage permissions required). The exported image matches the plot canvas resolution, and the default file name includes a timestamp (`maxima-graph-yyyyMMddHHmmss.png`).
- **Rewritten About page:** Completely rewrote the `About` page and removed the outdated `jQuery Mobile` framework, which had previously been used solely for styling it.

**Maxima core**
- **Multi-statement command execution:** You can now enter multiple Maxima statements in a single submission (separated by `;`, `$`, or line-oriented `:` / `?` commands such as `:lisp`). Each statement is echoed and executed sequentially with its own `%iN`/`%oN` prompt so outputs stay in sync and plots open automatically when done. Duplicate terminators and comment-only segments are ignored, strings and nested block comments are respected, and execution pauses safely on interactive prompts (e.g., `asksign`) or interrupts.
- **Updated autocompletion:** Added 281 new entries so autocompletion matches the updated Maxima 5.50.0 core.
- **Versioning scheme:** Adopted the `<Maxima version>-<app revision>` versioning scheme (e.g., `5.50.0-1`) to clearly reflect both the underlying Maxima core version and Android app updates.

**Privacy & security**
- **Zero permissions:** Removed the `INTERNET` permission from the app manifest, leaving the app with no required permissions. External links now open directly in the device's default browser.

**Build system & codebase**
- **Codebase improvements:** Added, updated, and fixed numerous `Java`, `HTML`, and `XML` files, as well as unit tests and supporting resources.
- **Kotlin DSL migration:** Migrated Gradle build scripts from `Groovy DSL` to `Kotlin DSL` and authored the updated build configuration, making further development more efficient.
- **Up-to-date SDK & dependencies:** The app is continuously maintained to target a current Android SDK, and project dependencies are regularly updated.
- **Release optimization:** Enabled code minification and resource shrinking for release builds with ProGuard rules.
- **Cleanup:** Removed obsolete and unnecessary files.

### 🔬 [Szabolcs Rozgonyi](https://github.com/rszabolcs/Maxima-on-Android-AS) — native build instructions

Authored the comprehensive, reproducible native build instructions and Docker cross-compilation pipeline, documenting step by step how to compile all 64-bit native binaries (`arm64-v8a`, `x86_64`) with 16 KB page-size support.

### 🏛️ [Yasuaki Honda](https://github.com/YasuakiHonda/Maxima-on-Android-AS) — original author

Yasuaki Honda is the original author of Maxima on Android and developed it up to version **3.2.1**. He released the code under the **GNU GPL, version 2**.

---

#### 📜 Original Author's Notice

Source code distribution of Maxima on Android
written by Yasuaki Honda (yasuaki.honda@gmail.com)

Copyright 2012,2013,2014,2015,2016,2017,2018,2019 Yasuaki Honda, Chiba, Japan

#### License

Maxima on Android
Copyright 2012, 2013, 2014, 2015, 2016, 2017, 2018, 2019 Yasuaki Honda (yasuaki.honda@gmail.com)

    MaximaOnAndroid is a combination of many open source software.
    All such open source software are governed by their own license terms.
    They appear in other sections of this document.
    The following license is applicable to the Java and HTML source codes
    solely written by the author of MaximaOnAndroid.
    This file is part of MaximaOnAndroid.

    MaximaOnAndroid is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 2 of the License, or
    (at your option) any later version.

    MaximaOnAndroid is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with MaximaOnAndroid.  If not, see http://www.gnu.org/licenses/.
