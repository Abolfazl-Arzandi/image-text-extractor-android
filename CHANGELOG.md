# Changelog

All notable changes to **Image Tools for Android**.

## [1.1] — 2026-12-19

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
