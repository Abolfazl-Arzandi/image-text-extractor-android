<div align="center">

# Image Tools for Android

**Text in. Images out.** — extract text from photos & PDFs, generate images and video, chat with any model, analyze images, convert speech both ways and more — from one sleek, black-and-white Android app.

[![Build Android APK](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/actions/workflows/android.yml/badge.svg)](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/Abolfazl-Arzandi/image-text-extractor-android?color=2EE6A8&label=release)](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/releases/latest)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)](#installation)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Downloads](https://img.shields.io/github/downloads/Abolfazl-Arzandi/image-text-extractor-android/total?color=2EE6A8)](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/releases)

[**⬇️ Download APK**](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/releases/latest/download/ImageTools-Android.apk) · [Releases](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/releases) · [Changelog](CHANGELOG.md) · [Android module docs](android/README.md)

</div>

---

## ✨ What is this?

**Image Tools for Android** is a native **Kotlin + Jetpack Compose** app that puts a whole toolbox of AI utilities in one place. It talks directly to the AI provider **you** choose — **NVIDIA**, **Cloudflare Workers AI**, the **OpenCode inference API**, or **any custom OpenAI‑compatible / Anthropic‑compatible endpoint** you add yourself. No middleman server, no account on our side: your API keys never leave your phone.

The interface is a bold, minimal **black & white Material 3** design with generous padding, soft borders and bubbly icons; the only splash of color is the single green primary action button on each screen.

## 🧰 Toolbox

| Section | What it does | Built-in providers | Custom providers |
| --- | --- | :---: | :---: |
| **Extract** | OCR — pull every line of text out of images **or PDF pages**, copy or save it | NVIDIA · Cloudflare · OpenCode | ✅ |
| **Generate** | Text-to-image with FLUX models, adjustable size, steps, guidance and seed | Cloudflare · OpenCode | ✅ |
| **Video** | Text-to-video generation with progress polling | Cloudflare · OpenCode | ✅ |
| **Speech out** | Text-to-speech — pick from natural voices and play back right away | Cloudflare · OpenCode | ✅ |
| **Speech in** | Speech-to-text transcription of recordings | Cloudflare · OpenCode | ✅ |
| **Vision** | Ask questions about any image | Cloudflare · OpenCode · NVIDIA | ✅ |
| **Chat** | Multi-provider chat with model picker and conversation history | Cloudflare · OpenCode · NVIDIA | ✅ |
| **Tools** | Built-in text utilities (summarize, rewrite, translate, and more) | Cloudflare · OpenCode · NVIDIA | ✅ |
| **Ask Jev** | Second-opinion decision helper on top of OpenCode | OpenCode | — |
| **Settings** | API keys, custom providers, diagnostics, full activity logs | — | — |

> Every section has its **own** provider selector, model picker, and saved preferences. Switching a section from NVIDIA to Cloudflare to your own endpoint **never overwrites** another provider's model choice or credentials.

## 🔌 Providers

| Provider | Credentials | Notes |
| --- | --- | --- |
| **NVIDIA** | `NVIDIA_API_KEY` (nvapi-…) | NIM inference API — chat, vision, OCR and text tools |
| **Cloudflare Workers AI** | Account ID + API token | Images, video, TTS, STT, chat, vision, OCR |
| **OpenCode** | Console API key | One key for chat, tools, images, audio and Ask Jev |
| **Custom** | Name, Base URL, API key, model IDs | Bring **any** OpenAI-compatible or Anthropic-compatible API |

### ➕ Custom providers

1. Open **Settings → Custom providers**.
2. Enter a name, **Base URL**, API key and choose **OpenAI-compatible** or **Anthropic-compatible**.
3. Tap **Fetch models** (hits `GET {base}/models`) or type model IDs manually, then **Save provider**.
4. The provider now appears in the provider switch **of every section**.

Base URLs are normalized automatically: spaces and trailing slashes are trimmed, `https://` is added if you leave it out, pasted endpoint suffixes such as `/chat/completions` or `/messages` are stripped, and `/v1` is appended to a bare host.

## 📲 Installation

1. Download the latest **[ImageTools-Android.apk](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/releases/latest/download/ImageTools-Android.apk)** from the [Releases](https://github.com/Abolfazl-Arzandi/image-text-extractor-android/releases) page.
2. Open the file on your phone and allow *Install unknown apps* for your browser or file manager when prompted.
3. Launch **Image Tools**, open the **Settings** tab and paste your API keys (only the keys you plan to use).
4. Pick a section and start creating.

> **Upgrading:** preview/release APKs are debug-signed, and each CI run can generate a fresh signing key. If Android says *"App not installed"*, uninstall the old copy first, then install the new APK and re-enter your keys.
>
> Requires **Android 8.0 (API 26)** or newer. The app requests only `INTERNET` and `ACCESS_NETWORK_STATE`.

## 🩺 Built-in diagnostics & logging

No more silent failures:

- **Diagnostics** *(Settings → Diagnostics → Test network & providers)* checks the active network (Wi-Fi / cellular / VPN, internet + validation state), **DNS → TCP → HTTPS** reachability for every built-in provider, and then makes a **real authenticated request** for each saved key and custom provider. Every step is shown as `OK` or `FAIL` with the exact exception.
- **Full error messages** are shown in the screen status line, logged verbatim, and surfaced in a **persistent "Last error" banner** above the tabs — no truncation to the first line.
- **Every HTTP call is traced** into the log: method, URL, auth presence, HTTP status, timing, error body and exception (secrets are never logged). Logs live in **Settings → Logs**, can be copied or saved to a file, and are also written to `app.log` in the app's private storage.
- **Clear API error hints** for `401/403` (key / model access), `404` (model or Base URL) and `429` (rate limit / quota), and **HTTP/1.1** is used for maximum compatibility behind VPNs, carrier NATs and middleboxes.

## 🔐 Privacy

- API keys and custom-provider settings are stored **only on your device** in private app storage (`SharedPreferences`).
- Requests go **directly** from your phone to the provider you selected — there is no backend owned by this project.
- The only network endpoints contacted are the ones needed for the features you use (plus the provider diagnostics you trigger yourself).
- Logs never include API keys or authorization headers.

## 🛠️ Build from source

### GitHub Actions (recommended)

Every push that touches `android/**` triggers **[Build Android APK](.github/workflows/android.yml)**, which builds with JDK 17 + Android SDK 35 and uploads the `image-tools-android-debug` artifact.

Pushing a version tag (`v*`) triggers **[Release APK](.github/workflows/release.yml)**, which builds the APK and publishes it automatically as `ImageTools-Android.apk` on a GitHub Release:

```bash
git tag v1.1
git push origin v1.1
```

### Local build

Requirements: **JDK 17** and the **Android SDK (platform 35, build-tools 35.0.0)**.

```bash
cd android
gradle wrapper --gradle-version 8.10.2
./gradlew :app:assembleDebug
# → android/app/build/outputs/apk/debug/app-debug.apk
```

Or simply open the `android/` folder in **Android Studio**.

## 🧱 Tech stack & project layout

- **Language:** Kotlin
- **UI:** Jetpack Compose + Material 3 (single-activity, no fragments)
- **Networking:** OkHttp 4 + `org.json`
- **Concurrency:** Kotlin Coroutines (`Dispatchers.IO` for all network work)
- **Min / target SDK:** 26 / 35 · `compileSdk 35` · `applicationId com.imagetools.app`

```text
.
├── .github/workflows/
│   ├── android.yml          # build debug APK on push to main
│   └── release.yml          # build + publish APK on v* tags
├── android/
│   ├── app/src/main/
│   │   ├── AndroidManifest.xml
│   │   └── java/com/imagetools/app/
│   │       ├── MainActivity.kt   # tab shell, error banner, crash logger
│   │       ├── Theme.kt          # black & white Material 3 palette
│   │       ├── Components.kt     # shared UI: cards, buttons, provider/model pickers
│   │       ├── Icons.kt          # hand-drawn bubble icons
│   │       ├── Store.kt          # Prefs, CustomProvider, error formatting, LogStore
│   │       ├── Api.kt            # OkHttp client, tracing, all provider calls, PDF/image helpers
│   │       ├── Diagnostics.kt    # network + provider self-test
│   │       ├── ScreensCore.kt    # Extract, Generate
│   │       ├── ScreensMedia.kt   # Video, Speech out, Speech in, Vision
│   │       └── ScreensChat.kt    # Chat, Tools, Ask Jev, Settings
│   └── README.md            # module notes
├── CHANGELOG.md
└── README.md
```

## 🧯 Troubleshooting

| Symptom | Fix |
| --- | --- |
| `401` / `403` from a provider | Re-check the key in **Settings**; make sure the selected model is enabled for your account. For NVIDIA/OpenCode, verify the key is active in their console. |
| `404` on a model | Use **Load models** / **Fetch models** and pick an ID from the list. For custom providers check the Base URL. |
| `429` / quota errors | Wait a moment or check your plan/billing with the provider. |
| Custom provider fails | Make sure the Base URL is the API root (e.g. `https://api.openai.com/v1` or your proxy's `/v1`). The app also accepts the full endpoint URL and normalizes it. Run **Diagnostics** to see the exact HTTP response. |
| NVIDIA key shows 403 in Diagnostics | NVIDIA's edge sometimes returns an HTML `403` for unusual requests; retry diagnostics after a few seconds. If the key works in **Load models**, the key is fine. |
| Chat/other section returns nothing | Open **Settings → Logs**: every request is traced. Run **Diagnostics** and check the first `FAIL` line — it names the failing layer (network, DNS, TCP, TLS, HTTP or credentials). |
| "App not installed" when updating | Uninstall the previous version first (different CI signing keys), then reinstall. |

## 🗺️ Releases & versioning

Releases follow the `APP_VERSION` constant (`android/app/src/main/java/com/imagetools/app/Store.kt`) and the Gradle `versionName`. See **[CHANGELOG.md](CHANGELOG.md)** for what's new in each version.

---

<div align="center">

Made with ☕ and Kotlin. If Image Tools saves you time, consider giving the repo a ⭐.

</div>
