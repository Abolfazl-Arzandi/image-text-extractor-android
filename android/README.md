# Image Tools — Android

Android (Kotlin + Jetpack Compose) version of the desktop Image Tools app:
extract text from images/PDFs, generate images and video, vision, chat,
speech-to-text/text-to-speech, text tools and Jev decisions — with
NVIDIA, Cloudflare Workers AI and the OpenCode inference API as switchable
providers in every section.

- Black & white Material 3 theme; green is used only for each screen's
  primary action button.
- API keys (NVIDIA, Cloudflare Account ID + token, OpenCode) are managed in
  the **Settings** tab and stored only on the device. Activity logs live
  there too.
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

## Build

The APK is built by GitHub Actions (`.github/workflows/android.yml`):
push to `main` (or run the workflow manually) and download the
`image-tools-android-debug` artifact.

Local build (optional): open this `android/` folder in Android Studio,
or run `./gradlew :app:assembleDebug` with JDK 17 and Android SDK 35.
