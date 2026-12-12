# Privacy Policy

**Effective Date:** December 9, 2026  
**Last Updated:** December 12, 2026

## Introduction

Payables ("we", "our", or "the app") is a privacy-first subscription and bill tracking application developed by **Jhay EL**. We are committed to protecting your privacy and being completely transparent about how every feature works and how your data is processed.

**In short: Payables has no developer-operated backend servers, collects no analytics or telemetry, and never sends your personal or financial data to us. Everything stays on your device, and all connected or AI features are strictly opt-in and operate directly from your device using your own accounts, keys, or on-device models.**

---

## 1. Local Storage, Encryption & Core Architecture

### What Is Stored Locally
- **Payables & Price History:** Titles, descriptions, amounts, currencies, billing dates, billing cycles, end dates, paid-through dates, pause/finish timestamps, notes, websites, and historical `PriceHistoryEntry` records.
- **Categories & Payment Methods:** Default and custom categories, custom icons, brand colors, and custom payment methods (display name and last four digits only).
- **Cached Exchange Rates & Alerts:** Cached currency conversion rates, cached AI Advisor reports, pending AI-agent drafts awaiting your review, and Price Increase Tracker alerts.
- **App Preferences & Credentials:** Theme, palette, frosted glass, currency, language, widget settings, notification schedules, and optional user-supplied credentials/API keys (Gemini API key, Brandfetch key, FreeCurrencyAPI key, Gmail/Outlook OAuth tokens, or IMAP credentials).

### Where & How It Is Stored
- **Sandboxed SQLite Database (Room):** All payables, categories, payment methods, and exchange rates are stored locally in the app's private internal database (`payables_database`).
- **AES-256-GCM Encryption:** Sensitive settings, API keys, email credentials, cached AI reports, and price-hike alerts are encrypted locally via Android's `EncryptedSharedPreferences` backed by the Android Keystore (`AES256_SIV` keys, `AES256_GCM` values).
- **OS Auto-Backup Disabled:** `android:allowBackup="false"` is configured in `AndroidManifest.xml` so Android does not silently upload your app database to unencrypted cloud backups.

### What We Never Collect
- ❌ Personal identification information on any developer server
- ❌ Financial, billing, or subscription records
- ❌ Location data, contacts, call logs, or SMS
- ❌ Usage analytics, crash reporting SDKs, or behavioral telemetry
- ❌ Advertising identifiers or third-party ad SDKs

---

## 2. How Core Logic & Analytics Work On-Device

All financial calculations in Payables run **100% locally in pure Kotlin** (`SpendingInsightsCalculator` and `Payable`) — no AI model or external server is used for math:

- **Cycle Normalization & Forecasting:** Active recurring payables are normalized to daily, weekly, monthly, and yearly run-rates using exact cycle math and scheduled forward over 3-month, 6-month, 1-year, and 12-month cash-flow timelines.
- **Historical & Year-to-Date (YTD) Comparisons:** Paid occurrences are reconstructed locally from start dates, billing cycles, paid-through markers, pause/finish timestamps, and `PriceHistoryEntry` effective dates to compare this year's YTD spend against the same period last year and against your original price baseline.
- **What-If Cancellation Simulator:** Toggling subscriptions calculates monthly/yearly savings and percentage reduction deterministically in real time on-device.
- **Multi-Currency Conversion:** Foreign-currency items are converted locally using cached exchange rates (supporting direct and cross-rate calculation) stored in the local Room database.
- **Offline Due-Date & Widget Updates:** Daily status checks (`PayableStatusWorker`), home-screen widget updates (`WidgetRefreshWorker`), and exact due-date/advance reminders (`AlarmScheduler` + `NotificationBroadcastReceiver`) execute locally without network access.

---

## 3. How AI Is Processed on the Device & Per Feature

Payables supports three inference modes configured in **Settings → AI Engine**, plus a zero-AI local fallback for price-hike news:

### Inference Modes
1. **On-Device Gemini Nano (Android AICore / ML Kit GenAI)**
   - Runs **100% locally** on your phone's NPU/GPU via Android AICore (`com.google.mlkit:genai-prompt`).
   - Requires **no API key**, works **offline**, and **never transmits prompts, emails, or subscription data off your device**.
2. **Local Model (Imported `.litertlm` via LiteRT-LM)**
   - Runs **100% locally** inside Payables' private app storage using `com.google.ai.edge.litertlm:litertlm-android`.
   - Model files (such as Gemma, Qwen, or Phi) are imported manually by you via Android's document picker (`OPEN_DOCUMENT`), require **no API key**, work **offline**, and **never send prompts, receipts, or subscription data off your device**.
   - Payables checks package visibility solely for `com.google.ai.edge.gallery` (Google AI Edge Gallery) to offer a shortcut to open it if installed.
3. **Cloud Gemini (Bring Your Own Key — BYOK)**
   - Opt-in using your own Google AI Studio API key stored locally with AES-256 encryption, gated by an explicit in-app **Prominent Disclosure & Consent** dialog before data leaves your device.
   - HTTPS requests go **directly from your device** to Google's Gemini REST API (`generativelanguage.googleapis.com`) using your own key with content `safetySettings` enabled — Payables operates **no proxy or intermediary server**.

### Feature-by-Feature Data Processing & Minimization

#### A. AI Subscription Advisor & Q&A (`AiSubscriptionAdvisorService`)
- **Local Math First:** Totals, category breakdowns, and recent price changes are computed locally before any prompt is built.
- **Privacy-Safe Snapshot:** Only a compact summary is passed to the AI engine: subscription titles, plan labels, billing cycles, normalized amounts in your main currency, category names, and recent price changes (capped at 45 items on Cloud or 20 on On-Device models).
- **Excluded Fields:** Personal notes, website URLs, payment method card details, and sensitive identifiers are **never included** in advisor prompts.
- **Safety & Reporting:** Advisor Q&A enforces topic-scope prompt guardrails, Cloud Gemini requests enforce `BLOCK_MEDIUM_AND_ABOVE` safety thresholds, and users can report/flag and hide any AI-generated report or Q&A answer directly in-app.
- **Local Caching:** Generated advisor reports are cached locally in encrypted storage alongside a fingerprint hash so the AI engine isn't called redundantly when your subscriptions haven't changed.

#### B. AI Email Scanner (`EmailPreFilter` + Gmail / Outlook / IMAP)
- **On-Device AI Only (Cloud AI Blocked):** To guarantee maximum inbox privacy, the AI Email Scanner **exclusively** uses **On-Device Gemini Nano** (Android AICore) or your imported **Local `.litertlm` Model** (LiteRT-LM). Cloud Gemini is strictly disabled for email scanning — your emails and snippets **never leave your device** to any AI service or developer server.
- **Direct Device-to-Inbox Connection & Limited Use:** User-initiated scans connect straight from your device to Gmail (OAuth `gmail.readonly`, preceded by an in-app Prominent Disclosure), Outlook (OAuth 2.0 PKCE), or your own IMAP server (`jakarta.mail`). Payables complies with the **Google API Services User Data Policy (Limited Use)**: email content is never sold, used for advertising, transferred to external AI servers, or sent to any developer server.
- **Local Pre-Filtering (`EmailPreFilter`):** Before local AI touches anything, emails are filtered locally on-device:
  - HTML scripts, styles, tracking URLs, and tags are stripped.
  - Non-billing noise (verification codes, OTPs, password resets, login alerts, shipping/delivery notices) is discarded.
  - Only messages matching billing keywords or monetary amounts within your chosen scan window (3, 6, or 12 months) proceed.
- **Local PII Redaction & Truncation:** Full card numbers (preserving only the last 4 digits), IBANs, and OTP/verification codes are redacted locally, and email snippets are capped at 900 characters.
- **Local Deduplication:** Detected subscriptions are matched locally (`SubscriptionDeduplicator`) against existing payables and presented on a review screen before saving anything to your database.

#### C. Subscription Price Increase Tracker (`PriceIncreaseNewsClient` & `PriceIncreaseTrackerService`)
- **Service-Name-Only Queries:** Queries public **Google News RSS** feeds (`news.google.com/rss/search`) using only normalized subscription service names (e.g., `"Netflix"`). Generic personal bills (such as rent, mortgage, utilities, taxes, groceries, loans, insurance, or gym) are automatically skipped, and scans are capped at 20 unique active recurring services.
- **No Personal Data in Search Queries:** Amounts, currencies, notes, billing dates, and user identities are **never** sent in RSS search queries.
- **Local Headline Pre-Filtering:** Fetched RSS items are filtered locally to the last 60 days and checked for the service name plus price-hike keywords before AI runs.
- **AI Verification or Local Heuristic Fallback:** Only when matching headlines exist does the app invoke your active AI engine (On-Device Gemini Nano, Local `.litertlm` Model, or Cloud Gemini) to verify whether a price hike occurred and summarize it. If no AI engine is configured, Payables uses a deterministic on-device regex/heuristic analyzer with **zero AI calls**.
- **Battery-Safe Background Scans:** Periodic background scanning (`PriceIncreaseScanWorker`) is **off by default**. When opted into under **Settings → Notifications**, it runs at most once every 24 hours via `WorkManager` **only on unmetered Wi-Fi** and **only when battery is not low**, notifying you only when brand-new alerts are discovered.

#### D. AI Weekly & Monthly Summary Notifications (`AiSummaryNotificationWorker`)
- **Opt-In Only:** Computes paid counts, remaining counts, and upcoming totals locally in Kotlin, then asks your active AI engine (or a local fallback template) to format a brief notification on Sundays (weekly) or the last day of the month (monthly).

---

## 4. All Connected API Services & External Endpoints

Payables operates **no developer-owned backend or proxy servers**. All network requests go directly from your device over HTTPS to the specific provider below, with transparent local request/quota tracking in **Settings → App API**:

| Feature | Endpoint / Provider | What Is Sent | Local Control & Fallback |
|:--------|:--------------------|:-------------|:-------------------------|
| **Cloud AI (BYOK)** (`GeminiSubscriptionService`) | Google Gemini REST API (`generativelanguage.googleapis.com`) | Privacy-safe subscription snapshots, advisor Q&A, news headline verification, or summary stats (never emails) | Strictly opt-in using your own API key; gated by consent dialog; replaceable with 100% offline On-Device Nano or Local `.litertlm` Model |
| **Brand Logos & Colors** (`LogoKitService`) | Brandfetch Brand API (`api.brandfetch.io`) | Brand domain or name query only (e.g., `netflix.com`) | User-initiated when adding/editing icons; supports your own API key in **Settings → App API** |
| **Primary Currency Rates** (`CurrencyApiService`) | FreeCurrencyAPI (`api.freecurrencyapi.com`) | Base currency code only (e.g., `EUR`, `USD`) | Skipped automatically when all payables use your main currency; syncs at most every 48 hours (`ExchangeRateSyncWorker`); supports your own API key |
| **Keyless Currency Fallback** (`CurrencyApiService`) | `fawazahmed0/currency-api` (CC0 1.0 via `cdn.jsdelivr.net` & `latest.currency-api.pages.dev`) and Frankfurter / ECB (`api.frankfurter.dev`) | Base currency code only over HTTPS (no API key, no user data) | Used automatically only when FreeCurrencyAPI is unconfigured, rate-limited (`429`), or unavailable; active rate source is shown in **Settings → App API** |
| **Price Increase News** (`PriceIncreaseNewsClient`) | Google News RSS (`news.google.com/rss/search`) | Cleaned subscription service names only (never amounts or personal bills) | On-demand or opt-in Wi-Fi/battery-safe background check (`PriceIncreaseScanWorker`, off by default) |
| **Email Scanner Sync** (`GmailOAuthScannerClient`, `OutlookOAuthScannerClient`, `ImapEmailScannerClient`) | Gmail API (`gmail.googleapis.com`), Microsoft Graph (`graph.microsoft.com` / `login.microsoftonline.com`), or your IMAP server | Read-only inbox authentication & search queries directly from your device | User-initiated; extraction runs 100% on-device (Nano / Local `.litertlm` only); tokens/passwords stored with AES-256 encryption |
| **Google Drive Cloud Backup** (`GoogleDriveManager`) | Google Drive `appDataFolder` (`drive.googleapis.com`) | Encrypted/JSON backup archive of your payables, categories, payment methods, and custom icons | Opt-in only; stored in your personal Google Drive app-specific folder; runs via `CloudBackupSyncWorker` |
| **Local Exports** (`PayablesExportGenerator`) | Local device storage (Downloads) | JSON, formatted Excel (`.xlsx`), or PDF | 100% offline; never leaves your device |

---

## 5. On-Device AI Agents & External App API

Payables provides optional local integration for Android OS AI agents (Jetpack `AppFunctions` via `PayablesAppFunctionService`) and authorized local 3rd-party apps / automation tools (`PayablesApiContentProvider` at `content://com.app.payables.api/v1/...`):

- **Disabled by Default (`OFF`):** Must be explicitly enabled in **Settings → AI Agents & External API**.
- **Strictly Local IPC:** Operates solely on-device via Android binders/ContentProvider — no network server or remote endpoint.
- **Custom Permission & Scopes:** Read access is guarded by the dangerous runtime permission `com.app.payables.permission.READ_PAYABLES`, plus separate toggles for sharing item details (`Share Payable Details`) and allowing agent write drafts (`Allow Agent Drafts`).
- **Mandatory User Confirmation:** External agents cannot silently modify or insert payables; drafted payables are staged locally (`AgentPendingPayableStore`) and require your explicit review and confirmation in `AgentPayableReviewScreen`.

---

## 6. Permissions Used

| Permission | Why It Is Needed |
|:-----------|:-----------------|
| **`INTERNET`** | Currency exchange rates, brand logo lookup, optional Google Drive backup, Google News RSS price-hike checks, and opt-in BYOK Cloud AI / Email Scanner |
| **`POST_NOTIFICATIONS`** | Due-date and advance payment reminders (Standard, Urgent, Silent) and opt-in AI summaries / price-hike alerts |
| **`SCHEDULE_EXACT_ALARM`** | Precise scheduling of due-date reminders, advance reminders, and 1-hour snooze alerts |
| **`RECEIVE_BOOT_COMPLETED`** | Reschedule local payment reminders and widgets after device restart |
| **`READ_CALENDAR` & `WRITE_CALENDAR`** | Opt-in local device calendar sync (off by default) to add upcoming payable due dates to a local "Payables" calendar so they appear in Samsung Calendar, Google Calendar, and Samsung Now Brief |
| **`WRITE_EXTERNAL_STORAGE` (Android 9 and below)** | Save exported JSON, Excel (`.xlsx`), or PDF files to Downloads on legacy Android versions |
| **`com.app.payables.permission.READ_PAYABLES` (Custom)** | Guards opt-in local read access for authorized 3rd-party Android apps |

---

## 7. Your Rights & Controls (GDPR Aligned)

You remain in complete control of your data at all times:

- **Right to Access:** Inspect all stored payables, price history, categories, alerts, and settings directly inside the app.
- **Right to Erasure:** Delete individual items, dismiss or clear price alerts, or wipe **all** local data, keys, credentials, and caches anytime via **Settings → About Payables → Erase data** (or Android System Settings).
- **Right to Portability:** Export your complete dataset locally as JSON, Excel (`.xlsx`), or PDF at any time without an internet connection.
- **Right to Restrict / Offline Mode:** Disable notifications, keep Price Increase Tracker background scans off, turn off External API access, remove API keys/email accounts, or use On-Device Gemini Nano / Local `.litertlm` Model / pure offline mode.

---

## 8. Children's Privacy

Payables is not designed for or directed at children under 13. We do not knowingly collect information from children.

---

## 9. Changes to This Policy

We may update this Privacy Policy as features evolve. Any changes will be posted here with an updated "Last Updated" date and reflected in the in-app **Privacy Policy · Encrypted & Private** summary and **AI Data & Privacy Disclosure** sheet.

---

## Contact & Source Transparency

- **Developer:** Jhay EL
- **Email:** [jl.temporary@outlook.it](mailto:jl.temporary@outlook.it)
- **GitHub:** [github.com/Jhay-EL/Payables](https://github.com/Jhay-EL/Payables)
- **License:** Distributed under a **Personal Use Only** license (see `LICENSE` in the repository). You can audit every data flow directly in the repository source code.

---

*This privacy policy reflects the exact behavior of the Payables codebase. Your financial data belongs exclusively to you.*
