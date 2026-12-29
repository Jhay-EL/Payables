<div align="center">

<img src="./app/src/main/res/Payable%20Logo.png" alt="Payables App Logo" width="128" />

# Payables

**Privacy-first subscription & recurring bill tracker for Android — featuring on-device AI, app lock, calendar sync, multi-currency FX fallback, and zero developer servers.**

<p>
  <a href="https://play.google.com/store/apps/details?id=com.app.payables&pcampaignid=web_share">
    <img src="https://img.shields.io/badge/Google%20Play-Get%20Payables-414141?style=for-the-badge&logo=google-play&logoColor=3DDC84" alt="Get Payables on Google Play" />
  </a>
  &nbsp;
  <a href="https://github.com/Jhay-EL/Payables/releases">
    <img src="https://img.shields.io/badge/Release-v2.0.0-2ea44f?style=for-the-badge&logo=github&logoColor=white" alt="Release v2.0.0" />
  </a>
  &nbsp;
  <a href="PRIVACY_POLICY.md">
    <img src="https://img.shields.io/badge/Privacy-Zero%20Backend%20%7C%20Encrypted-6f42c1?style=for-the-badge&logo=shield&logoColor=white" alt="Privacy Policy" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
  <img src="https://img.shields.io/badge/Android-API%2026--36-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android API 26-36" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20M3%20Expressive-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3 Expressive" />
  <img src="https://img.shields.io/badge/AI-Gemini%20Nano%20%7C%20LiteRT--LM%20%7C%20BYOK-0B57D0?style=flat-square" alt="On-Device and BYOK AI" />
  <img src="https://img.shields.io/badge/License-Personal%20Use%20Only-1f6feb?style=flat-square" alt="License: Personal Use Only" />
  <a href="https://buymeacoffee.com/jhayel">
    <img src="https://img.shields.io/badge/Buy%20Me%20a%20Coffee-Support-FFDD00?style=flat-square&logo=buymeacoffee&logoColor=black" alt="Buy Me a Coffee" />
  </a>
</p>

<p>
  <a href="#app-screenshots">Store Gallery</a> ·
  <a href="#core-features">Core Features</a> ·
  <a href="#privacy--app-security-transparency">Privacy &amp; Security</a> ·
  <a href="#connected-api-services--zero-backend-transparency">API Transparency</a> ·
  <a href="#architecture--tech-stack">Architecture</a> ·
  <a href="#credits--acknowledgments">Credits</a> ·
  <a href="#getting-started">Getting Started</a>
</p>

<br />

<a href="https://play.google.com/store/apps/details?id=com.app.payables&pcampaignid=web_share">
  <img src="store_assets/Front.jpg" alt="Payables — Manage subscriptions and recurring bills privately" width="100%" />
</a>

</div>

---

## Why Payables?

Most bill and subscription trackers require creating an account, linking bank logins to third-party aggregators, or uploading your financial history to cloud servers. **Payables takes the opposite approach:**

- **100% Local-First & Encrypted:** All subscriptions, bills, price history, categories, and credentials live strictly inside your device's sandboxed Room database and AES-256-GCM encrypted storage.
- **Zero Developer Servers & Zero Telemetry:** No developer backend, no analytics, no crash trackers, and no ads. Every network request goes directly from your device over HTTPS to the specific provider you opt into — verifiable in this repository.
- **Privacy-First AI:** Run **On-Device Gemini Nano** (Android AICore) or your own imported **Local `.litertlm` Model** (LiteRT-LM) completely offline, or opt in to **Cloud Gemini (Bring Your Own Key)**. The **AI Email Scanner** runs **100% on-device only** — Cloud AI is strictly blocked for emails.

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.app.payables&pcampaignid=web_share">
    <img src="https://img.shields.io/badge/Download%20on-Google%20Play-414141?style=for-the-badge&logo=google-play&logoColor=3DDC84" alt="Download on Google Play" />
  </a>
  &nbsp;
  <a href="https://github.com/Jhay-EL/Payables/releases">
    <img src="https://img.shields.io/badge/Browse-GitHub%20Releases-24292F?style=for-the-badge&logo=github&logoColor=white" alt="GitHub Releases" />
  </a>
</p>

---

## App Screenshots

### Phone Showcase

<div align="center">
  <img src="store_assets/2.jpg" alt="Payables Phone Screenshot 1" width="200" />
  <img src="store_assets/3.jpg" alt="Payables Phone Screenshot 2" width="200" />
  <img src="store_assets/4.jpg" alt="Payables Phone Screenshot 3" width="200" />
  <img src="store_assets/5.jpg" alt="Payables Phone Screenshot 4" width="200" />
</div>
<div align="center">
  <img src="store_assets/6.jpg" alt="Payables Phone Screenshot 5" width="200" />
  <img src="store_assets/7.jpg" alt="Payables Phone Screenshot 6" width="200" />
  <img src="store_assets/8.jpg" alt="Payables Phone Screenshot 7" width="200" />
</div>

<br />

### Tablet & Foldable Adaptive Layouts

Built with Material 3 Expressive adaptive panes (`androidx.window`) for tablets, foldables, and tabletop postures.

<div align="center">
  <img src="store_assets/9.jpg" alt="Payables Tablet Screenshot 1" width="410" />
  <img src="store_assets/10.jpg" alt="Payables Tablet Screenshot 2" width="410" />
</div>
<div align="center">
  <img src="store_assets/11.jpg" alt="Payables Tablet Screenshot 3" width="410" />
  <img src="store_assets/12.jpg" alt="Payables Tablet Screenshot 4" width="410" />
</div>
<div align="center">
  <img src="store_assets/13.jpg" alt="Payables Tablet Screenshot 5" width="410" />
  <img src="store_assets/14.jpg" alt="Payables Tablet Screenshot 6" width="410" />
</div>
<div align="center">
  <img src="store_assets/15.jpg" alt="Payables Tablet Screenshot 7" width="410" />
</div>

<br />

<div align="center">
  <img src="store_assets/16.jpg" alt="Payables Foldable Portrait Layout" width="260" />
  &nbsp;
  <img src="store_assets/17.jpg" alt="Payables Foldable Unfolded Layout" width="415" />
</div>

---

## Core Features

### Subscription & Bill Management
- **Complete Lifecycle Tracking:** Track recurring bills and subscriptions across custom billing cycles (daily, weekly, monthly, quarterly, yearly, custom), start/end dates, paid-through dates, and `Active`, `Paused`, and `Finished` states.
- **Smart Due-Date Engine:** Automatic next-due calculations, quick **Mark as Paid**, duplicate actions, and filtered views for **This Week**, **This Month**, and **Upcoming**.
- **Custom Categories & Payment Methods:** Organize payables with customizable categories (colors + expanded Material icons) and custom payment methods with live card previews, accent color tinting, and last-4-digit labels.
- **Brand Logos & Custom Icons:** Matches **8,150+ preinstalled offline brand SVG logos** from [`theSVG`](https://github.com/GLINCKER/thesvg) first with zero network calls and automatic high-contrast card tinting, optionally falls back to **Brandfetch** when an API key is configured, or lets you import custom icons from your gallery — plus choose from **8 adaptive launcher icon styles**.

### Spending Insights, Forecasting & Price History
- **100% Deterministic On-Device Math:** All totals, cycle normalization, forecasts, and currency conversions run locally in pure Kotlin (`SpendingInsightsCalculator`) — no AI model or remote server is ever used for financial calculations.
- **Cash-Flow Forecasts & YTD Comparisons:** Project spending 3, 6, and 12 months ahead, track `PriceHistoryEntry` changes over time, and compare year-to-date (YTD) spend against last year and your original baseline.
- **What-If Cancellation Simulator:** Toggle subscriptions off interactively to see immediate monthly and yearly savings percentages in real time.

### Privacy-First AI Suite (On-Device & BYOK)
- **Three Flexible AI Engine Modes** (**Settings → AI Engine**):
  1. **On-Device Gemini Nano** (Android AICore / ML Kit GenAI) — 100% offline, no API key required.
  2. **Local `.litertlm` Model** (LiteRT-LM with CPU/GPU selection) — import Gemma, Qwen, or Phi models locally via Android's document picker.
  3. **Cloud Gemini (BYOK)** — optional direct connection to Google AI Studio using your own AES-256 encrypted API key, gated by an explicit disclosure dialog and `BLOCK_MEDIUM_AND_ABOVE` safety filters.
- **AI Subscription Advisor & Floating Ask AI Popup:** Detect overlapping or high-cost services, ask natural-language spending questions in-app or via the **Ask AI** launcher shortcut floating voice/chat popup (with speech input and optional read-aloud TTS), and flag/hide any AI response in-app.
- **100% On-Device AI Email Scanner:** Connect **Gmail** (OAuth `gmail.readonly`, Google Limited Use compliant), **Outlook** (OAuth 2.0 PKCE), or self-hosted **IMAP** directly from your device. Email extraction runs **exclusively on-device** (Gemini Nano or Local `.litertlm` Model — Cloud AI is blocked) after local HTML stripping, billing keyword pre-filtering, PII/OTP redaction, and deduplication.
- **Price Increase Tracker:** Scans public Google News RSS using only cleaned subscription names (skipping generic personal bills) filtered by your region and currency, with 60-day local pre-filtering, AI or deterministic regex verification, and opt-in Wi-Fi/battery-safe background alerts.

### Calendar Sync, Notifications, Widgets & OS Integrations
- **Local Calendar Sync & Samsung Now Brief:** Opt-in `CalendarContract` sync writes upcoming due dates to a local `"Payables"` calendar so bills surface automatically in Samsung Calendar, Google Calendar, and Samsung Galaxy Now Brief.
- **Customizable Alerts & AI Summaries:** Choose **Standard**, **Urgent**, or **Silent** due-date and advance reminders powered by `AlarmManager`, with **Mark as Paid** and **1-hour Snooze** notification actions plus opt-in weekly/monthly AI summaries.
- **Home Screen Widgets & Dynamic Shortcuts:** Three resizable widget styles (`4×2`, `2×2`, `2×1`) with unified live preview, custom background cropping, and Android 15+ `RemoteCollectionItems`, plus dynamic launcher shortcuts (**Add Payable**, **Spending Insights**, **Ask AI**).
- **Android 16+ AI Agents & Local App API:** Opt-in on-device integration for Jetpack `AppFunctions` and a `ContentProvider` API (`content://com.app.payables.api/v1/...`) guarded by the custom `com.app.payables.permission.READ_PAYABLES` permission. External agents can only stage drafts that require your explicit in-app approval.

### Multi-Currency, Exports, Backups & Localization
- **150+ Currencies with Keyless FX Fallback:** Converts foreign subscriptions using **FreeCurrencyAPI** first, then automatically falls back to keyless public FX feeds (`fawazahmed0/currency-api` CC0 1.0 & Frankfurter / ECB) if unconfigured or rate-limited — with live active-source visibility in **Settings → App API**.
- **Rich Local Exports & Google Drive Backup:** Export all payables or individual items offline as **JSON**, styled **Excel (`.xlsx`)**, or formatted **PDF**, or enable optional **Google Drive `appDataFolder`** automatic backups.
- **9 Languages:** English, German (`de`), Spanish (`es`), Filipino (`fil`), French (`fr`), Italian (`it`), Japanese (`ja`), Portuguese (`pt`), and Simplified Chinese (`zh-rCN`).

---

## Privacy & App Security Transparency

Payables is engineered so you can audit every security boundary and network call directly in this repository. Read the full [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) for complete legal and technical details.

### App Security & Access Controls
| Layer | Implementation |
| :--- | :--- |
| **App Lock** | Opt-in **Biometric** (`androidx.biometric`), **PIN**, **Password**, or **Pattern** lock (`AppLockGateOverlay` + `AppLockSessionManager`) with configurable lock timeouts and salted credential hashing. |
| **Recents Privacy** | Optional `FLAG_SECURE` screen-capture and app-switcher thumbnail masking to keep financial amounts hidden in Android Recents. |
| **Encrypted Preferences** | API keys, email OAuth/IMAP credentials, cached AI reports, and security metadata are encrypted locally with `EncryptedSharedPreferences` backed by Android Keystore (`AES256_SIV` keys + `AES256_GCM` values). |
| **Sandboxed Database** | All payables, price history, categories, payment methods, and cached exchange rates are stored in a private Room SQLite database (`payables_database`) with `android:allowBackup="false"` to prevent silent unencrypted OS cloud backups. |
| **External Agent Guardrails** | `AppFunctions` and `PayablesApiContentProvider` are **disabled by default**, operate strictly over local Android IPC, enforce custom runtime permissions, and require explicit user confirmation (`AgentPayableReviewScreen`) before any drafted payable is saved. |
| **AI Data Minimization** | Advisor prompts exclude personal notes, website URLs, and payment card details; Email Scanner blocks Cloud AI completely and redacts card numbers, IBANs, and OTPs locally; Price Tracker sends cleaned service names only. |

### Connected API Services & Zero-Backend Transparency

Payables runs **no developer-owned backend or proxy servers**. Every external call goes directly from your device over HTTPS, and local request counts, token usage, and live provider quotas are visible inside **Settings → App API** (`ApiUsageTracker`):

| Feature | Endpoint / Provider | Data Sent | Control & Fallback |
| :--- | :--- | :--- | :--- |
| **Cloud AI (BYOK)** | Google Gemini REST API (`generativelanguage.googleapis.com`) | Privacy-safe snapshots, advisor Q&A, news verification, or summary stats (**never emails**) | Strictly opt-in with your own key + consent dialog; replaceable with 100% offline Nano or Local `.litertlm` Model |
| **Brand Logos & Colors** | Preinstalled [`theSVG`](https://github.com/GLINCKER/thesvg) offline catalog + optional `thesvg.org` updates & Brandfetch API (`api.brandfetch.io`) | Zero network calls for offline matches; optional registry check or brand domain/name lookup on Brandfetch fallback | Configurable in **Settings → Brand Logos**; Brandfetch supports your own API key + quota tracking |
| **Primary Currency Rates** | FreeCurrencyAPI (`api.freecurrencyapi.com`) | 3-letter base currency code only (e.g., `EUR`) | Skipped when all payables use your main currency; syncs at most every 48h; supports your own key |
| **Keyless Currency Fallback** | `fawazahmed0/currency-api` (`cdn.jsdelivr.net`, `latest.currency-api.pages.dev`) & Frankfurter/ECB (`api.frankfurter.dev`) | 3-letter base currency code only over HTTPS (no key, no user data) | Automatic fallback only when FreeCurrencyAPI is unconfigured, rate-limited (`429`), or unavailable |
| **Price Increase News** | Google News RSS (`news.google.com/rss/search`) | Cleaned subscription names only (never amounts or personal bills) | On-demand or opt-in Wi-Fi/battery-safe background check (`PriceIncreaseScanWorker`, off by default) |
| **Email Scanner Sync** | Gmail API, Microsoft Graph, or your IMAP server | Read-only inbox auth & search queries directly from your device | User-initiated; extraction runs 100% on-device (Nano / Local Model only); credentials AES-256 encrypted |
| **Cloud Backup** | Google Drive `appDataFolder` (`drive.googleapis.com`) | Backup archive of your payables, categories, payment methods, and custom icons | Strictly opt-in; stored in your personal hidden Drive app folder |

### Permissions Transparency

| Permission | Purpose | Default / Opt-In |
| :--- | :--- | :--- |
| `INTERNET` | Exchange rates, brand logo lookup, optional Google Drive backup, RSS price checks, and opt-in BYOK AI / Email Scanner | Core network features (all data stays local offline) |
| `POST_NOTIFICATIONS` | Due-date and advance payment reminders, plus opt-in AI summaries & price-hike alerts | Runtime permission (opt-in) |
| `SCHEDULE_EXACT_ALARM` | Exact timing for due-date reminders, advance reminders, and 1-hour snooze alerts | User-granted alarm setting |
| `RECEIVE_BOOT_COMPLETED` | Restores scheduled local reminders and widgets after device reboot | Automatic local rescheduling |
| `READ_CALENDAR` & `WRITE_CALENDAR` | Writes upcoming payable due dates to a local `"Payables"` calendar for Samsung/Google Calendar & Now Brief | **Off by default** (opt-in in Notification Settings) |
| `USE_BIOMETRIC` | Unlocks Payables via fingerprint/face when App Lock is enabled | **Off by default** (opt-in in Security Settings) |
| `RECORD_AUDIO` | Inline voice input inside the floating **Ask AI** homescreen popup | Runtime permission (requested only on mic tap) |
| `com.app.payables.permission.READ_PAYABLES` | Custom permission guarding opt-in local read access for authorized 3rd-party Android apps | **Off by default** (opt-in in AI Agents & External API) |

### GDPR & User Data Controls
- **Zero Collection:** No personal or financial data is ever sent to any developer server.
- **Full Portability:** Export your entire dataset offline as JSON, `.xlsx`, or PDF anytime.
- **Complete Erasure:** Wipe all local payables, credentials, API keys, usage stats, cached AI reports, synced calendar events, and imported local models in one tap via **Settings → About Payables → Erase data**.

---

## Architecture & Tech Stack

### Layered Architecture

```text
UI Layer (Jetpack Compose + Material 3 Expressive + Adaptive Panes)
    ↓
Domain / Services Layer (SpendingInsightsCalculator, AI Engines, CalendarSync, Shortcuts, AppLock)
    ↓
Repository & API Layer (PayableRepository, CurrencyExchangeRepository, AppFunctions, ContentProvider)
    ↓
Local Storage Layer (Room SQLite + Android Keystore AES-256-GCM EncryptedSharedPreferences)
```

### Project Structure

```text
app/src/main/java/com/app/payables/
├── api/            # Jetpack AppFunctions service, ContentProvider API, pending agent drafts
├── data/           # Room entities/DAOs/repositories, AI engines (Nano, LiteRT-LM, Gemini), Email Scanner, FX & Usage Tracker
├── theme/          # Material 3 Expressive theme, adaptive layout info, color palettes, transitions
├── ui/
│   ├── *.kt        # Dashboard, Payables, Insights, What-If Simulator, AI Advisor, Price Tracker, Ask AI Popup
│   ├── security/   # AppLockGateOverlay, PinPadInput, PatternLockGrid, SecuritySetupSheet
│   └── settings/   # Security, AI Engine, Email Scanner, App API, Notifications, Backup/Restore, Erase Data, Widgets
├── util/           # SettingsManager, AppLockSessionManager, BiometricAuthHelper, CalendarSyncManager, AppShortcutManager, Exports
├── widget/         # 4x2, 2x2, 2x1 AppWidget providers, RemoteViews service, and refresh triggers
└── work/           # WorkManager workers (PayableStatus, ExchangeRateSync, CloudBackup, PriceIncreaseScan, AiSummary)
```

### Tech Stack

| Category | Technologies |
| :--- | :--- |
| **Language & Build** | Kotlin `2.2.21`, Gradle Kotlin DSL (`AGP 9.5.3`), KSP, R8 minification & resource shrinking |
| **Android SDK** | Min SDK `26` (Android 8.0) · Target SDK `36` (Android 16) · Compile SDK `37` |
| **UI & Adaptive** | Jetpack Compose, Material 3 Expressive, `androidx.window` (dual-pane / foldable layouts), Coil (`coil-compose` + `coil-svg`), AndroidSVG, bundled `theSVG` brand catalog |
| **On-Device & Cloud AI** | ML Kit GenAI Prompt (`Gemini Nano`), LiteRT-LM (`litertlm-android` for `.litertlm`), Google Gemini REST API (BYOK) |
| **Persistence & Security** | Room SQLite, Jetpack Security (`EncryptedSharedPreferences`), `androidx.biometric`, `FLAG_SECURE` |
| **Networking & Auth** | Ktor Client (CIO), Kotlinx Serialization, Google Sign-In / Drive API, OAuth 2.0 PKCE, Jakarta Mail (IMAP) |
| **Background & OS** | WorkManager, AlarmManager, `CalendarContract`, Dynamic `ShortcutManagerCompat`, Jetpack `AppFunctions` |

---

## Credits & Acknowledgments

Payables is made possible by these third-party APIs, open datasets, and embedded open-source projects. Every credit below is also accessible inside the app under **Settings → About Payables → Credits & Open Source**.

### Third-Party APIs & Data Sources

| Service / API | Endpoint / Source | Purpose in Payables | Access / License |
| :--- | :--- | :--- | :--- |
| **[theSVG Registry API](https://thesvg.org)** | `thesvg.org` | Optional catalog registry and icon updates when you manually check for brand logo updates | MIT · Optional |
| **[Brandfetch Brand API](https://brandfetch.com)** | `api.brandfetch.io` | Optional cloud fallback for brand logos, colors, and domains not found in the offline catalog | BYOK · Fallback |
| **[FreeCurrencyAPI](https://freecurrencyapi.com)** | `api.freecurrencyapi.com` | Primary foreign-exchange rate provider for multi-currency conversion and API quota checks | API Key · Primary FX |
| **[fawazahmed0/currency-api](https://github.com/fawazahmed0/currency-api)** | `cdn.jsdelivr.net`, `latest.currency-api.pages.dev` | Keyless public exchange-rate fallback when FreeCurrencyAPI is unavailable or rate-limited | CC0 1.0 · Keyless FX |
| **[Frankfurter API (ECB)](https://frankfurter.dev)** | `api.frankfurter.dev` | Secondary keyless exchange-rate fallback providing official European Central Bank (ECB) reference rates | MIT · ECB Data |
| **[Google Gemini API](https://ai.google.dev)** | `generativelanguage.googleapis.com` | Optional Bring-Your-Own-Key Cloud AI backend for the AI Advisor, Ask AI, summaries, and news verification | BYOK · Optional |
| **[Google News RSS](https://news.google.com)** | `news.google.com/rss/search` | Public RSS search feed queried with cleaned subscription names to detect announced price increases | Public RSS |
| **[Google Drive API](https://developers.google.com/drive)** | `drive.googleapis.com` | Optional cloud backup and restore stored privately in your personal `appDataFolder` | Opt-In · OAuth |
| **[Gmail API](https://developers.google.com/gmail/api)** | `gmail.googleapis.com` | Optional read-only OAuth access (`gmail.readonly`) for scanning billing emails strictly on-device | Opt-In · Read-Only |
| **[Microsoft Graph API](https://learn.microsoft.com/graph)** | `graph.microsoft.com` | Optional read-only OAuth 2.0 PKCE access (`Mail.Read`) for scanning Outlook billing emails strictly on-device | Opt-In · Read-Only |

### Embedded Open-Source Projects & Libraries

| Project / Library | Artifact / Maintainer | Role in Payables | License |
| :--- | :--- | :--- | :--- |
| **[theSVG](https://github.com/GLINCKER/thesvg)** | `GLINCKER/thesvg` | Preinstalled offline catalog of 8,150+ brand SVG logos and variants bundled in `assets/thesvg` | MIT |
| **[AndroidSVG](https://github.com/BigBadaboom/androidsvg)** | `com.caverock:androidsvg-aar` | High-fidelity SVG parser and bitmap renderer for offline brand logos and home screen widgets | Apache-2.0 |
| **[Coil & Coil SVG](https://github.com/coil-kt/coil)** | `io.coil-kt:coil-compose`, `coil-svg` | Coroutine-native asynchronous image and SVG loading for Jetpack Compose | Apache-2.0 |
| **[Kotlin & Kotlinx Serialization](https://github.com/Kotlin/kotlinx.serialization)** | JetBrains | Core language runtime and multiplatform JSON serialization for API clients and models | Apache-2.0 |
| **[Jetpack Compose & Material 3](https://developer.android.com/jetpack/compose)** | `androidx.compose` | Declarative Android UI toolkit, Material 3 Expressive components, animations, and Material Icons | Apache-2.0 |
| **[AndroidX Jetpack Libraries](https://developer.android.com/jetpack)** | Google / AOSP | Core KTX, AppCompat, Activity, Fragment, ConstraintLayout, RecyclerView, Window, Biometric, ExifInterface, WorkManager, Security Crypto, and AppFunctions | Apache-2.0 |
| **[AndroidX Room](https://developer.android.com/training/data-storage/room)** | `androidx.room` | Local SQLite ORM database for payables, price history, categories, payment methods, and cached FX rates | Apache-2.0 |
| **[Material Components for Android](https://github.com/material-components/material-components-android)** | `com.google.android.material` | Material Design components, color palettes, and adaptive theme resources | Apache-2.0 |
| **[Ktor Client](https://github.com/ktorio/ktor)** | `io.ktor:ktor-client-cio` | Asynchronous Kotlin HTTP/HTTPS client for direct device-to-API communication | Apache-2.0 |
| **[Google Gson](https://github.com/google/gson)** | `com.google.code.gson` | JSON serialization and deserialization for local backup, restore, and structured exports | Apache-2.0 |
| **[LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)** | `com.google.ai.edge.litertlm` | On-device LLM runtime powering offline `.litertlm` model inference on CPU or GPU | Apache-2.0 |
| **[ML Kit GenAI Prompt API](https://developers.google.com/ml-kit/genai)** | `com.google.mlkit:genai-prompt` | On-device Gemini Nano inference via Android AICore for private AI Advisor and Email Scanner | Google APIs ToS |
| **[Eclipse Angus Mail / Jakarta Mail](https://github.com/eclipse-ee4j/angus-mail)** | `org.eclipse.angus:jakarta.mail` | Jakarta Mail and IMAPS client enabling direct on-device scanning of IMAP email accounts | EPL-2.0 / GPL-2.0 |
| **[Google API Client & Drive Services](https://github.com/googleapis/google-api-java-client)** | `com.google.api-client`, `play-services-auth` | Android client libraries for optional Google Sign-In and Google Drive `appDataFolder` backup | Apache-2.0 |
| **[JUnit 4](https://github.com/junit-team/junit4) & [AndroidX Test / Espresso](https://developer.android.com/training/testing)** | `junit`, `androidx.test.espresso` | Unit and instrumentation testing frameworks (dev/test builds only) | EPL-1.0 / Apache-2.0 |

> *All brand names, logos, and trademarks belong to their respective owners and are used solely for identification.*

---

## Getting Started

### Prerequisites
- **Android Studio** (latest stable with AGP 9.x support)
- **JDK 17+**
- Android device or emulator running **Android 8.0 (API 26)+**

### Local Setup

1. **Clone the repository:**
   ```bash
   git clone https://github.com/Jhay-EL/Payables.git
   cd Payables
   ```

2. **Open in Android Studio** and let Gradle sync complete.

3. **Optional API configuration:**
   - Copy `local.properties.example` to `local.properties` if you want to provide build-time defaults for `freecurrency.api.key`, `brandfetch.api.key`, or `outlook.client.id`.
   - You can also configure or override **Brandfetch**, **FreeCurrencyAPI**, and **Gemini API** keys directly inside **Settings → App API** and **Settings → AI Engine** — and currency conversion works out of the box even without an API key via the keyless public FX fallback.

4. **Build & Run:**
   ```bash
   ./gradlew installDebug
   ```
   Or press **Run** directly in Android Studio.

---

## Release History

- **v2.0.0 (Current):** Privacy-first 3-mode AI Engine (Gemini Nano, Local `.litertlm`, BYOK Gemini), AI Subscription Advisor & floating Ask AI voice/chat popup, 100% on-device AI Email Scanner (Gmail / Outlook / IMAP), region-aware Price Increase Tracker & YTD comparisons, Biometric/PIN/Pattern App Lock with Recents privacy, local Calendar Sync & Samsung Now Brief, Android 16+ `AppFunctions` & local `ContentProvider` API, keyless public FX fallback + API usage/quota dashboard, JSON/Excel/PDF exports, 9 languages, adaptive tablet/foldable layouts, and custom payment card previews/colors.
- **v1.7.0:** KSP migration, `androidx.window` adaptive layouts, ML Kit GenAI / AppFunctions foundation, and launcher icon aliases.
- **v1.5.0 – v1.6.0:** Unified Widget Settings live preview (4×2, 2×2, 2×1), Android 15+ `RemoteCollectionItems`, EXIF/aspect-ratio background cropping, and visual polish.
- **v1.4.5:** Official release on Google Play Store with R8 minification & resource shrinking.
- **v1.1 – v1.4.4:** Core subscription tracking, Google Drive backup, spending insights, custom colors/icons, and multi-currency support.

---

## Contributing

Bug reports, translations, security audits, and pull requests are welcome:

1. Fork the repository and create a feature branch (`git checkout -b feat/your-feature`).
2. Follow Kotlin coding conventions and keep changes focused with unit tests where applicable.
3. Open a Pull Request describing the change and how it preserves Payables' local-first privacy guarantees.

Found a bug or privacy concern? Open an issue with steps to reproduce, Android version, device model, and relevant screenshots/logs.

---

## Support & Contact

- **Google Play:** [Payables on Google Play Store](https://play.google.com/store/apps/details?id=com.app.payables&pcampaignid=web_share)
- **Email:** [jl.temporary@outlook.it](mailto:jl.temporary@outlook.it)
- **Buy Me a Coffee:** [buymeacoffee.com/jhayel](https://buymeacoffee.com/jhayel)

## License

Distributed for **Personal Use Only** (All Rights Reserved). See [`LICENSE`](LICENSE) for full terms. Source code is published for transparency and personal auditing; redistribution or commercial use requires express written permission.

<div align="center">
  <br />
  <sub>Developed by <a href="https://github.com/Jhay-EL">Jhay-EL</a> — If Payables helps you stay on top of your bills, consider leaving a star ⭐ or a review on Google Play!</sub>
</div>
