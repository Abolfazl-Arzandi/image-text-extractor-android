# Changelog

All notable changes to **Herculus for Android** (formerly Image Tools for Android).

## [1.3] - 2026-12-25

### Added

- **Herculus redesign** - bubbly dark-glass Material 3 UI with luminous tinted
  3D icons, floating dock navigation, spring-bounce controls, mint-to-aqua
  accent buttons, a new 3D Herculus launcher icon, and the app renamed to
  **Herculus**. All features (OCR, image/video generation, chat, vision,
  speech, tools, Ask Jev, custom providers, diagnostics, in-app update check)
  are unchanged.

### Security

- **API keys are excluded from Android backups** - `android:allowBackup="false"`,
  `android:fullBackupContent="false"` and a new
  `res/xml/data_extraction_rules.xml` keep app data out of Google cloud backup
  and device-to-device transfer. Keys stay only in private storage on the
  phone; a reinstall starts with empty settings instead of restoring keys from
  a backup.
- **Repository secret hygiene** - `.gitignore` now also blocks `.env*`,
  `*config*.json`, `secrets*.json`, `*.pem`, `*.key`, `*.p12`, `*.pfx`,
  `*.b64`, `google-services.json`, `.venv/` and IDE/build output. None of the
  GitHub repositories, git history, Actions logs or release/CI APK artifacts
  contain user API keys.

## [1.2] - 2026-12-20

### Added

- **In-app updater** - **Settings → Check for update** queries the GitHub
  Releases API, compares the latest tag with the installed version and, when a
  newer version exists, downloads `ImageTools-Android.apk` automatically with
  live progress. The downloaded file is validated (size + ZIP/APK header) and
  handed to the Android package installer through `FileProvider`, updating the
  app **in place** while keeping all settings and API keys.
- **Install-permission flow** - on the first in-app update, the app opens the
  *Install unknown apps* permission screen for Image Tools, remembers the
  result when you return, and then shows **Install vX.Y update**. Uses
  `REQUEST_INSTALL_PACKAGES` and a non-exported `FileProvider`
  (`cacheDir/updates`).
- **Update logging** - check, version comparison, release metadata, normalized
  asset URL, download progress, installer launch and full errors are all
  written to **Settings → Logs** and the status line.
- **License** - the project is now licensed under the **MIT License**
  (`LICENSE`), reflected in the README.

### Changed

- **Stable release signing** - CI (`android.yml` and `release.yml`) now builds
  `assembleRelease` signed with one persistent keystore stored in GitHub
  Actions secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
  `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) and verifies the APK with
  `apksigner`. Every new version installs over the previous one without
  uninstalling.
- **Automatic versionCode** - derived from `appVersionName` (`1.2` → `10200`)
  in `android/app/build.gradle.kts`; `APP_VERSION` now comes from
  `BuildConfig.VERSION_NAME` so the version lives in one place.
- **Gradle builds** can use a local, git-ignored `signing/` keystore config as
  a fallback for development.

### Notes

- Builds released before v1.2 were signed with a different throwaway debug key
  on every CI run, so moving to v1.2 needs **one final uninstall + reinstall**.
  Every update after that installs in place.

## [1.1] - 2026-12-19

### Added

- **Custom providers** — add any OpenAI-compatible or Anthropic-compatible
  endpoint from Settings (name, Base URL, API key, protocol, model IDs). Every
  section can switch to a custom provider, and each provider keeps its own
  model choice and credentials.
- **Diagnostics** — Settings → Diagnostics tests the active network
  (Wi-Fi/cellular/VPN, internet and validation state), performs DNS → TCP →
  HTTPS reachability probes for the built-in providers, then sends real
  authenticated requests for each saved key and custom provider.
- **Full error reporting** — complete exception chains (class, message and
  causes) are shown in the screen status line and in a persistent
  *Last error* banner above the tabs; nothing is truncated to the first line.
- **HTTP tracing & logs** — every request (method, URL, auth presence, status,
  timing, error body, exception) is written to Settings → Logs and to
  `app.log` in private app storage. Logs can be copied or saved to a file, and
  API keys/authorization headers are never logged.
- **Base URL normalization** — pasted custom endpoints are cleaned
  automatically (`https://` added, trailing slashes and endpoint suffixes such
  as `/chat/completions` or `/messages` stripped, `/v1` appended to bare
  hosts).

### Changed

- **NVIDIA** is available as a switchable provider in Chat, Vision, Tools and
  every other section alongside Cloudflare and OpenCode.
- **HTTP/1.1** is used for all API calls for compatibility behind VPNs,
  carrier NATs and middleboxes, with explicit connect/read/write timeouts and
  clear hints for `401/403`, `404` and `429` responses.
- **Status bar / edge-to-edge** layout fixed so content no longer overlaps the
  system bars.
- Crash handling: uncaught exceptions are logged before the app exits.

### Fixed

- Missing `TextButton` import and related Kotlin compile issues.
- Cleartext HTTP enabled for local/LAN custom endpoints.

## [1.0] — 2026-12-19

### Added

- Initial Android release: Kotlin + Jetpack Compose (Material 3) app with a
  black & white theme and a single green primary action button per screen.
- Sections: **Extract** (OCR for images and PDFs), **Generate** (text-to-image),
  **Video**, **Speech out** (TTS), **Speech in** (STT), **Vision**, **Chat**,
  **Tools**, **Ask Jev**, and **Settings**.
- Built-in providers: **Cloudflare Workers AI**, **OpenCode inference API** and
  **NVIDIA**.
- GitHub Actions workflow that builds the debug APK on every push to `main`.
