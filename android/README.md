# Herculus — Android

Android (Kotlin + Jetpack Compose) AI toolbox app (formerly Image Tools):
extract text from images/PDFs, generate images and video, vision, chat,
speech-to-text/text-to-speech, text tools and Jev decisions — with
NVIDIA, Cloudflare Workers AI and the OpenCode inference API as switchable
providers in every section.

- Modern bubbly dark-glass Material 3 theme with tinted 3D icons, floating
  bottom dock, spring-bounce controls, and mint-to-aqua accent CTAs.
- API keys (NVIDIA, Cloudflare Account ID + token, OpenCode) are managed in
  the **Settings** tab and stored only in the app's private `SharedPreferences`.
  Android cloud backup and device-to-device transfer are disabled
  (`allowBackup="false"` + `res/xml/data_extraction_rules.xml`), so keys are
  never uploaded to a backup and never restored onto another device. Activity
  logs live in Settings too and never contain keys or auth headers.
- Each section keeps its own provider and model selection, so switching
  providers never overwrites another provider's settings.
- **Custom providers**: add any OpenAI-compatible or Anthropic-compatible
  endpoint (name, Base URL, API key, model IDs) in Settings. It then appears
  in every section's provider switch. Base URLs are normalized (scheme, `/v1`,
  pasted endpoint suffixes) before requests are sent.
- **Diagnostics**: Settings → Diagnostics runs a connectivity → DNS → TCP →
  HTTPS → authenticated-provider check and reports each step.
- **Logs**: every HTTP request/response (method, URL, status, timing, error
  body, exception) and every failure is logged in full to Settings → Logs and
  `app.log`; the latest error is also shown in a banner on every tab.
  Cleartext HTTP is enabled for local/LAN custom endpoints.
- **Check for update**: Settings → Check for update asks the GitHub Releases
  API for the latest release, compares it with the installed version and, if a
  newer version exists, downloads `ImageTools-Android.apk` automatically with
  progress, then launches the system installer (via `FileProvider`). Updates
  install in place and keep all keys and settings.
- **Stable signing**: all APKs from v1.2 onward are signed with the same
  persistent release key (stored in GitHub Actions secrets), and `versionCode`
  is derived automatically from the version name (`1.2` → `10200`).
- **License**: MIT — see [`../LICENSE`](../LICENSE).

## Build

`appVersionName` in `app/build.gradle.kts` is the single source of truth for
the version (`versionName` and `APP_VERSION` via `BuildConfig`).

The APK is built by GitHub Actions (`.github/workflows/android.yml`):
push to `main` (or run the workflow manually) and download the
`image-tools-android-apk` artifact. The build decodes the signing keystore from
the `ANDROID_KEYSTORE_BASE64` secret, signs with `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`, runs `assembleRelease` and
verifies the result with `apksigner`. Pushing a `v*` tag runs
`.github/workflows/release.yml`, which publishes the same signed
`ImageTools-Android.apk` on GitHub Releases.

Local build (optional): open this `android/` folder in Android Studio,
or run `./gradlew :app:assembleDebug` with JDK 17 and Android SDK 35.
For a release-signed local build, put the keystore and a `keystore.properties`
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) into an untracked
`../signing/` folder and run `./gradlew :app:assembleRelease`.
