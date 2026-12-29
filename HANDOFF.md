# HANDOFF — QuizGram-Neko

**Last Updated:** 2026-12-29 (UTC)
**Repository:** `https://github.com/BhumiharBrahmin/QuizGram-Neko` (branch: `main`)
**Upstream Base:** `Nekogram/Nekogram` `main` commit `059479b` (`v13.4.6`, `TG_APP_VERSION_CODE=7421`, `TLRPC.LAYER=237`)
**Package Name:** `app.quizgram.neko` (side-by-side install with official Telegram / Nekogram)
**Target Architecture:** `arm64-v8a` only (unless `-PallAbis=true` is passed)
**User / Language:** Keshav (reply concisely in natural Hindi, keep code/paths/identifiers/flags in English backticks).
**Security Rule:** Never commit `api_id`, `api_hash`, keystores, `google-services.json`, `sentry.properties`, or AI API keys to this public repository, and never ask the user to paste secrets in chat.

---

## 1. What Has Been Built and Completed So Far

### Fork & Core Branding / Feature Work (`954b3d1`)
- Forked `Nekogram/Nekogram` (`v13.4.6`, `059479b`) into `BhumiharBrahmin/QuizGram-Neko`, preserving Nekogram's layout, FPS, group join, message copy, stickers, voice chat, and built-in features.
- Rebranded app package to `app.quizgram.neko`, APK prefix to `QuizGram-`, app name to `QuizGram`, settings label to `QuizGram Settings`, and subtitle/shadow text to `Telegram for Keshav · Made by Keshav`.
- **In-app Telegram API credentials setup (`QuizGramConfig`):** Stores user-supplied `api_id` and `api_hash` locally in `SharedPreferences("quizgram_config", MODE_PRIVATE)` (no keys baked into repo/APK). Accessible from `LoginActivity` overflow menu (`⋮` → `API ID / Hash Setup`) and `QuizGram Settings`. Guards QR login, QR scan, `sendCode`, and `exportLoginToken` when credentials are missing, and re-opens the dialog on `API_ID_INVALID` / `API_ID_PUBLISHED_FLOOD`.
- **Multi-provider QuizGram AI (`QuizGramAiClient` + `QuizGramAiActivity`):** Zero-heavy-SDK implementation using `HttpURLConnection`, `org.json`, and a 3-thread `ExecutorService` supporting simultaneous `All 3 | Gemini | OpenAI | Meta` mode, editable models/endpoints, per-response latency (`ms`), and copy buttons.
  - Default models/endpoints (all user-editable):
    - Gemini: `gemini-helium` (`https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`, header `x-goog-api-key`)
    - OpenAI: `gpt-4o-mini` (`https://api.openai.com/v1/chat/completions`)
    - Meta: `muse-spark-1.3` (`https://api.meta.ai/v1/chat/completions` — `api.llama.com` retired July 2026)
  - Wired into `MainTabsActivity` bottom glass bar (`INDEX_AI = 6`, tap opens `QuizGramAiActivity`, long-press opens AI Keys dialog) and `ChatActivity` message menu (`OPTION_ASK_AI = 120`, extracts quiz poll question + options or message text).
- **Safe optional secrets & free CI (`ubuntu-latest`):** Made `google-services.json`, `sentry.properties`, signing keystore, `API_ID`, `API_HASH`, `HELPER_BOT_ID`, `HELPER_BOT_USERNAME`, `SENTRY_DSN`, and `MAPS_API_KEY` optional. Updated `.github/workflows/build.yml` to run on free `ubuntu-latest` with disk cleanup, 4GB swapfile, `JDK 25`, `ccache` (4G), Gradle cache, and `-Xmx6g -XX:+UseG1GC`.

### Startup Hardening & Diagnostics (`a4f5ba5` and `fd5d7eb`)
- Compared built `QuizGram-13.4.6-7421-arm64-v8a.apk` directly against official `Nekogram-13.4.6-7421-arm64-v8a.apk` (manifest, `assets/*`, all 7 `.so` libs, `readelf`, exported `Java_*` JNI symbols, `zipalign`, `apksigner`, `dexdump`):
  - All 7 `arm64-v8a` `.so` libs are `0x4000` (16KB) aligned, identical `NEEDED` libs, identical `clang 18.0.4` / `LLD 18.0.4` toolchain, and identical exported `Java_*` symbols (`libtmessages.49.so` is +4272 bytes larger only).
  - `assets/*` are identical except `sentry-debug-meta.properties` and `sentry-external-modules.txt`.
  - Official Nekogram includes `google_app_id` / `firebase_*` / `gcm_defaultSenderId` string resources (from `google-services.json`); QuizGram did not.
  - `mtproto-core/src/rpc/wrap.rs` and `mtproto-ffi/src/lib.rs` (at submodule commit `0ba93d87ea300178ad8d2c0f6acdf636163d0000`) forward `api_id: i32` directly into `initConnection` with no assert/panic on `0`.
- Added `TMessagesProj_App/src/noGms/AndroidManifest.xml` (wired conditionally when `google-services.json` is absent) to remove unconfigured `FirebaseInitProvider`, `AppMeasurementReceiver`, `AppMeasurementService`, and `AppMeasurementJobService` from the merged manifest.
- Removed redundant `QuizGramConfig.applyApiCredentials(...)` call from `BuildVars.<clinit>()` and guarded `BuildVars` `systemConfig` `SharedPreferences` read in `try/catch (Throwable)`.
- Wrapped `applyApiCredentials`, `AnalyticsHelper.start`, `CronetHelper.init`, `LauncherIconController.tryFixLauncherIconIfNeeded`, `ProxyRotationController.init`, `WidgetSandboxSession.prewarmEngine` / `DictationLid.ensureOnStartup`, `FingerprintController.checkKeyReady`, `BackgroundActivityDialog`, and `MonetHelper.registerReceiver` in `try/catch (Throwable)` with diagnostic logging.
- Fixed remaining `tw.nekomimi.nekogram` contact MIME types in `LaunchActivity.java` and `ContactsController.java`, and updated `NekogramRunning` / `Page1Message2` strings in `strings_neko.xml`.
- Added `QuizGramCrashGuard` (20s cold-start main-thread watchdog dumping main + up to 12 active threads on 5s+ stall, timestamped boot stage breadcrumbs, `UncaughtExceptionHandler`, `MediaStore.Downloads` export to `Downloads/QuizGram_Log.txt`, mirror to `Android/data/app.quizgram.neko/files/quizgram_diagnostics.txt`).
- Added zero-dependency `QuizGramDiagActivity` running in isolated `:diag` process (`android:process=":diag"`, `Copy Log`, `Save Downloads`, `Try Open QuizGram`, `Clear Log`) with explicit ProGuard `-keep` rules.
- Added `Publish APK to GitHub Release` step (`permissions: contents: write`) to `.github/workflows/build.yml` for 1-tap public `.apk` downloads without login or unzipping.

### Completed Cloud Builds & Artifacts
| Build / Version | Commit | GitHub Actions Run | Duration | Status & Delivery |
| :--- | :--- | :--- | :--- | :--- |
| `13.4.6` (`7421`) | `954b3d1` | `52547961814` | `57m59s` | Success. Drive ID: `1A_TBlpM_zLpRZ1gWUT5eY46FGl4Adgjp` (old/freezes) |
| `13.4.6` (`7422`) | `a4f5ba5` | `52595995459` | `19m29s` (warm cache) | Success. Artifact `QuizGram-Neko-Keshav-arm64` (id `18177324447`, `46,690,241` bytes zip). Not mirrored to Drive due to VM DNS failure on `productionresultssa*.blob.core.windows.net`. |
| `13.4.6` (`7423`) | `fd5d7eb` | `52604697976` | `23m36s` (`18m35s` build step) | **Success (Latest).** Verified locally (`aapt`, `apksigner` v1+v2, `zipalign`, `FirebaseInitProvider`/`AppMeasurement*` confirmed removed, `QuizGramDiagActivity` `:diag` confirmed registered, `QuizGramCrashGuard` confirmed in `classes2.dex`, all 7 `.so` libs intact). |

- **Latest Direct APK URL (`7423`):** `https://github.com/BhumiharBrahmin/QuizGram-Neko/releases/download/quizgram-v13.4.6-b7423/QuizGram-13.4.6-7423-arm64-v8a.apk` (`48,600,030` bytes, `sha256: b794f4e2da4fe10c8d529131652cb1d8b16319f3b7095c30b76acde7239ce9f9`)
- **Latest GitHub Release:** `https://github.com/BhumiharBrahmin/QuizGram-Neko/releases/tag/quizgram-v13.4.6-b7423`
- **Latest Google Drive Backup (`7423`):** `ID: 1paoqOLqtlAY02yUQIY7rrjsU9JmeD8S1` (`https://drive.google.com/file/d/1paoqOLqtlAY02yUQIY7rrjsU9JmeD8S1/view?usp=drivesdk`, folder `1jYRbIlxjyOpyPbOvIkJJ5i38VdxMa-fP`)
- **Verification of `7423` `classes*.dex`:** Confirmed `wt.attachBaseContext` (`ApplicationLoader.attachBaseContext`) calls `QuizGramCrashGuard.install(Context)` -> `mark("attachBaseContext")` -> `startBootWatchdog()`, and `ApplicationLoaderImpl` inherits cleanly from `wt`.

---

## 2. Current File Structure and Important Files Modified

Total diff vs upstream `Nekogram/Nekogram` `059479b`: **33 files changed** (`2569` insertions, `196` deletions), plus this `HANDOFF.md`.

### New Files Added
- `TMessagesProj/src/main/java/tw/nekomimi/nekogram/quizgram/QuizGramConfig.java` — Local `SharedPreferences` config + native `AlertDialog` UIs for Telegram `api_id`/`api_hash` and Gemini/OpenAI/Meta keys/models/endpoints.
- `TMessagesProj/src/main/java/tw/nekomimi/nekogram/quizgram/QuizGramAiClient.java` — Parallel 3-provider HTTP AI client (Gemini, OpenAI, Meta).
- `TMessagesProj/src/main/java/tw/nekomimi/nekogram/quizgram/QuizGramAiActivity.java` — Native `BaseFragment` AI chat UI (`All 3 | Gemini | OpenAI | Meta` pills, latency, copy buttons, pre-filled prompts).
- `TMessagesProj/src/main/java/tw/nekomimi/nekogram/quizgram/QuizGramCrashGuard.java` — Cold-start crash/ANR watchdog, boot breadcrumbs, `Downloads/QuizGram_Log.txt` export, and `:diag` redirect logic.
- `TMessagesProj/src/main/java/tw/nekomimi/nekogram/quizgram/QuizGramDiagActivity.java` — Zero-dependency diagnostic viewer activity in isolated `:diag` process.
- `TMessagesProj/src/main/res/values/strings_quizgram.xml` — QuizGram UI strings (`QuizGramAiTab`, `QuizGramAiTitle`, `QuizGramAiSubtitle`, `QuizGramMadeBy`, `QuizGramApiSetup`, `QuizGramAskAi`).
- `TMessagesProj_App/src/noGms/AndroidManifest.xml` — Manifest overlay removing `FirebaseInitProvider` and `AppMeasurement*` when `google-services.json` is absent.
- `HANDOFF.md` — This handoff summary.

### Modified Files (vs `059479b`)
- **Build / CI / Packaging:**
  - `.github/workflows/build.yml` — Free `ubuntu-latest` CI, optional secrets/signing, `permissions: contents: write`, artifact upload + GitHub Release APK publishing.
  - `gradle.properties` — `APP_PACKAGE=app.quizgram.neko`, `APP_VERSION_CODE=7423` (`TG_APP_VERSION_CODE=7421` kept for protocol compatibility).
  - `TMessagesProj/build.gradle` — Safe non-`"null"` defaults for `API_ID`, `API_HASH`, `SENTRY_DSN`, `HELPER_BOT_ID` (`L`), `HELPER_BOT_USERNAME`.
  - `TMessagesProj_App/build.gradle` — Conditional `google-services` / `sentry` plugins, conditional `noGms/AndroidManifest.xml` overlay, safe `MAPS_API_KEY` default, `ndk.debugSymbolLevel 'NONE'`, `arm64-v8a`-only ABI split.
  - `build-logic/convention/src/main/kotlin/org/telegram/plugin/TelegramBuildAppPlugin.kt` — `QuizGram-` APK filename prefix.
  - `TMessagesProj/proguard-rules.pro` — Explicit `-keep` rules for `QuizGramCrashGuard` and `QuizGramDiagActivity`.
- **Manifest & Resources:**
  - `TMessagesProj/src/main/AndroidManifest.xml` — `app.quizgram.neko` MIME types + registered `QuizGramDiagActivity` (`android:process=":diag"`, `android:exported="false"`).
  - `TMessagesProj/src/main/res/xml/{auth,auth_menu,contacts,sync_contacts}.xml` — Updated `accountType`, `targetPackage`, and `mimeType` to `app.quizgram.neko`.
  - `TMessagesProj/src/main/res/values/strings.xml` — `AppName`/`AppNameBeta` → `QuizGram` / `QuizGram Beta`.
  - `TMessagesProj/src/main/res/values/strings_neko.xml` — `Nekogram` → `QuizGram`, `NekoSettings` → `QuizGram Settings`, `NekogramRunning`, `Page1Message2`.
  - `TMessagesProj/src/main/res/values-hi/strings_neko.xml` — `NekogramRunning` → `QuizGram चल रहा है`.
- **Java Core & UI:**
  - `TMessagesProj/src/main/java/org/telegram/messenger/ApplicationLoader.java` — Calls `QuizGramCrashGuard.install(base)` in `attachBaseContext`; skips client startup/config callbacks in `:diag` process; adds boot breadcrumbs and `try/catch (Throwable)` guards around `applyApiCredentials`, `AnalyticsHelper.start`, `CronetHelper.init`, `LauncherIconController`, `ProxyRotationController`, and `prewarmEngine`.
  - `TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java` — `CHECK_UPDATES = false`, updated `PLAYSTORE_APP_URL`, removed redundant `QuizGramConfig` call from `<clinit>()`, guarded `systemConfig` `SharedPreferences`.
  - `TMessagesProj/src/main/java/org/telegram/messenger/ContactsController.java` — Updated all 8 occurrences (including lines 2350/2359/2368) from `tw.nekomimi.nekogram` to `app.quizgram.neko`.
  - `TMessagesProj/src/main/java/tw/nekomimi/nekogram/Extra.java` — `getHelperBot()` returns `null` when username is empty/`"null"`.
  - `TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/AnalyticsHelper.java` — Disables analytics/Sentry cleanly when `Extra.SENTRY_DSN` is empty/`"null"` and guards Firebase/Sentry calls with `try/catch (Throwable)`.
  - `TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java` — Redirects to `QuizGramDiagActivity` if `QuizGramCrashGuard.shouldRedirectToDiag()` is true; adds boot breadcrumbs (`postInitApplication`, `setContentView`, `setupActionBarLayout`, `Theme.loadWallpaper`, `ConnectionsManager`, `checkLayout`, `handleIntent`, `onResume`, `firstFrameDrawn`); guards `FingerprintController`, `BackgroundActivityDialog`, and `MonetHelper.registerReceiver`; fixes call MIME type checks (`lines 2935/2937`).
  - `TMessagesProj/src/main/java/org/telegram/ui/IntroActivity.java` — Adds `IntroActivity.createView.done` and `egl.draw0.{start,done}` breadcrumbs.
  - `TMessagesProj/src/main/java/org/telegram/ui/LoginActivity.java` — Adds `API ID / Hash Setup` menu item, guards login/QR actions when API creds missing, handles `API_ID_INVALID` / `API_ID_PUBLISHED_FLOOD`.
  - `TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java` — Adds `INDEX_AI = 6` tab (`maxWidth` bumped `328` → `376`, tap opens `QuizGramAiActivity`, long-press opens AI Keys dialog).
  - `TMessagesProj/src/main/java/org/telegram/ui/Components/glass/GlassTabView.java` — Adds `TabAnimation.AI`.
  - `TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java` — Adds `OPTION_ASK_AI = 120` in message menu.
  - `TMessagesProj/src/main/java/tw/nekomimi/nekogram/settings/NekoSettingsActivity.java` — Adds `QuizGram AI`, `Telegram API ID / Hash Setup`, `"Telegram for Keshav · Made by Keshav"`, and fork source URL.

---

## 3. Pending Bugs, Incomplete Tasks, and Known Issues

### Critical Blocker (Unresolved)
1. **Freezes indefinitely on dark-mode splash screen on user's Android 14 tablet:**
   - User screenshot (`photo-20261230-012216-yobt3c.jpg`) shows the app stuck on `Theme.TMessages.Start` dark splash screen (`#1f2732` + centered cat icon `@drawable/ic_launcher_animated`) on a portrait tablet running Android 14 (status bar style & top-center `...` pill resemble Xiaomi/Redmi Pad HyperOS).
   - **Important verified fact:** User explicitly confirmed **official Nekogram works on the same device** (`"और हां nekogram चलता है मेरे पे"`). That rules out generic Android 14 / `compileSdk 37` / `WidgetEnginePreload` / `IntroActivity` incompatibilities and narrows the root cause strictly to differences between QuizGram-Neko and official Nekogram (`app.quizgram.neko` package ID, absent `google-services.json` / `sentry.properties` / `MAPS_API_KEY`, `APP_ID=0` / `APP_HASH=""`, debug signing, or QuizGram modifications).
   - After installing `7423`, user reported: *"न कुछ डायग्नोस्टिक रिपोर्ट आता है, न कुछ आता है"* (still stuck on splash, no diagnostic screen appeared).
   - **Bug spotted in `7423` diagnostic flow:** `ApplicationLoader.onCreate()` does **not** check `QuizGramCrashGuard.shouldRedirectToDiag()`. If the freeze occurs inside `ApplicationLoader.onCreate()` (before `LaunchActivity.onCreate()` is ever reached), reopening the app still hangs in `ApplicationLoader.onCreate()` before `LaunchActivity` can redirect to `:diag`. Additionally, `QuizGramDiagActivity` has no standalone launcher shortcut, and on HyperOS background `startActivity()` from the watchdog thread may be silently blocked while the main activity is frozen.
   - **Open question awaiting user reply:** Whether `Downloads/QuizGram_Log.txt` exists on the tablet, whether `QuizGram-13.4.6-7423-arm64-v8a.apk` was confirmed installed, and whether `Force Stop` → reopen was tried.

### Incomplete Tasks / Secondary Issues
- **End-to-end feature testing blocked on startup:** Login (`api_id`/`api_hash`), group join, message copy, stickers, voice chat, and `QuizGram AI` (Gemini / OpenAI / Meta) have not yet been tested on device.
- **Advanced Quiz Bot final result page:** User reported earlier that official Telegram X and Nekogram / custom TDLib app didn't display the final result page of an "Advanced Quiz Bot" (regular Telegram Quiz Bot works). Nekogram 13.4.6 (`LAYER=237`) includes `RichMessage`, `TL_messageMediaWidget`, `isEphemeral`, modern `TL_messageMediaPoll`, and `BotWebViewSheet`, but once the app opens this must be tested on device; if still missing, ask Keshav for the bot's `@username` or a screenshot.
- **Random CI debug signing keys:** Each GitHub Actions run generates a fresh debug keystore when keystore secrets are absent, requiring uninstalling the prior QuizGram APK before installing a newer build.
- **Minor branding strings remaining:** `TMessagesProj/src/main/res/values/strings_neko.xml` still has `"Nekogram"` in a few less-common strings (`TranslationAbout`, `Translation`, `UpdateNekogram`, `InviteTextNeko`, `ShareNekogram`, `NekogramVersion`, `AppLinkNotVerifiedMessage`, `PassQREncryption`).
- **VM environment limits:**
  - Cannot compile Nekogram locally (no JDK 25 / NDK 27.3 / Android SDK 37 / enough RAM) and no Android emulator; builds must run on GitHub Actions (`ubuntu-latest`, ~19–24 min warm).
  - Push events on this forked repo did not auto-trigger `build.yml`; trigger builds explicitly via `gh workflow run build.yml --repo BhumiharBrahmin/QuizGram-Neko --ref main`.
  - VM DNS (`192.168.0.1:53`) currently fails to resolve `productionresultssa*.blob.core.windows.net` (breaks `gh run download`), so use `gh release download` (`github.com`) for APK verification.
  - `gh release create` from inside the VM fails (`uploads.github.com` HTTP 401 on scoped proxy token), whereas publishing from inside GitHub Actions using `${{ github.token }}` succeeds cleanly.
- **Credit sensitivity:** User is frustrated about repeated rebuilds and chat credits. Avoid blind rebuilds and avoid unnecessary chat back-and-forth until a concrete log/root cause is confirmed.

---

## 4. Exact Next Steps Required to Finish the Project

1. **Get the exact freeze location first (zero wasted builds):**
   - Ask/check with Keshav whether `Downloads/QuizGram_Log.txt` exists on the tablet after installing `QuizGram-13.4.6-7423-arm64-v8a.apk` and waiting 6+ seconds (and confirm `Force Stop` → reopen was tried).
   - If the user has access to USB/ADB (`adb logcat -d | grep -iE "quizgram|telegram|neko|FATAL|ANR"`), that gives the exact crash/ANR trace in seconds.
   - If `Downloads/QuizGram_Log.txt` is available, read the `Last Stage`, `Main Thread Stack`, and `Other Active Threads` sections to fix the exact line in one rebuild.

2. **If `Downloads/QuizGram_Log.txt` is NOT available (and `7423` is confirmed installed):**
   - Remember `ApplicationLoader.onCreate()` did NOT check `QuizGramCrashGuard.shouldRedirectToDiag()`, AND HyperOS may suppress background `startActivity()` from the watchdog thread.
   - Make a single targeted diagnostic commit (`7424`):
     - In `ApplicationLoader.onCreate()`, return early if `QuizGramCrashGuard.shouldRedirectToDiag()` is true (so reopening always reaches `LaunchActivity.onCreate()` → `QuizGramDiagActivity` cleanly without re-hanging in `onCreate()`!).
     - Consider temporarily adding a minimal `LAUNCHER` alias or safe-mode shortcut/notification pointing directly to `QuizGramDiagActivity` (`:diag` process) — OR export the boot log immediately on `attachBaseContext()` to `Downloads/QuizGram_Boot.txt` (updated at every stage, or at least via a one-shot `postDelayed` / watchdog write) so we can see immediately whether `attachBaseContext()` even ran!
     - Also check and test removing `android:zygotePreloadName` / `useAppZygote`? Only if the log implicates it (official Nekogram works with it on the same tablet).
     - Double-check all remaining differences vs official Nekogram `13.4.6`: `BuildConfig.API_ID`/`API_HASH` (`0`/`""`), `app.quizgram.neko` package name, missing `google-services.json` resources (`FirebaseApp.initializeApp` in `PushListenerController.java:1817`), and `R8` shrinking of anything QuizGram-specific or `BuildVars`/`Extra`/`AnalyticsHelper`.
     - Bump `APP_VERSION_CODE=7424`, push, run `gh workflow run build.yml --repo BhumiharBrahmin/QuizGram-Neko --ref main`, verify via `gh release download` (`aapt`, `apksigner`, `zipalign`), and deliver the 1-tap GitHub Release `.apk` link.

3. **Fix the confirmed root cause & clean up:**
   - Apply the exact fix once identified from logs.
   - Once confirmed opening cleanly on Keshav's tablet, optionally keep `QuizGramCrashGuard` lightweight (only active during cold start, exits after first frame) or remove any temporary diagnostic launcher alias if one was added.
   - Optionally update the remaining minor `"Nekogram"` strings in `TMessagesProj/src/main/res/values/strings_neko.xml`.
   - Optionally add a persistent signing keystore via GitHub Actions Secrets (`KEYSTORE_JKS`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) so future updates install in-place without uninstalling (do **not** commit keystores to the repo).

4. **On-device verification with Keshav:**
   - Guide Keshav to enter his own `api_id` and `api_hash` via `Login` screen `⋮` → **API ID / Hash Setup** (stored locally on device).
   - Verify group join, message copy, stickers, voice chat, and FPS/smoothness.
   - Configure Gemini / OpenAI / Meta API keys locally in the **AI** tab (long-press tab or via `QuizGram Settings`) and verify `All 3` parallel mode and `Ask AI` on quiz messages.
   - Test the **Advanced Quiz Bot** final result page; if it still fails to render, get the bot's `@username` or screenshot and inspect `RichMessage` / `TL_messageMediaWidget` / `BotWebViewSheet` handling for that bot.
