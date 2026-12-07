# Changelog

All notable changes to Streamwise will be documented in this file.

## [2.6.0] - 2026-12-06

### Added & Fixed ("Proud to Share / Sell" Milestone — Web + Mobile Parity)
- **Zero-Dead-End 3-Tier Search & Cast Age Reliability (`Streamwise #30`, `#27`)**: Web search now resolves across Local Catalog → TMDB → Homelab `/movie-api/search/omni` → CORS-safe Apple iTunes fallback even without an API key; Mobile `MovieDetailsBottomSheet` properly reloads Cast & Age across transient `Explore` items (`id == 0L`), supports TV credits fallback, and provides a 1-tap `🔄 Retry` + `🎂 Cast & Ages` shortcut.
- **Deep-Clickable Directors & Full Body-of-Work Completion (`Streamwise #26`)**: Every Director and Actor in Web Cinema DNA and Mobile `Library → Stats` opens their complete filmography with `Watched X of Y (Z%)` completion tracking and `🎂 Age at Release`.
- **Zero XSS / Apostrophe Breakage (`master-hub #344`)**: Replaced all 38 inline JS string-escaping sites in `streamwise.html` with safe `jsArg()` serialization.
- **Dual-Variant Product Forks (Build Both, Lock Later)**:
  - **Tonight Picker Flow**: Live switcher between **A: 🎲 Classic Spin** and **B: 🃏 3-Card Concierge Deal + 👥 2-Player Pass-the-Phone Couch Vote** on both Web and Android.
  - **Share & Sell Storefront + Swap Calendar**: Client-side **48-Hour Swap Reminder (`.ics`)** download on Web + Android `CalendarContract` intent, plus live storefront comparison between **A: 🎁 Open Indie + Patron** and **B: 💎 StreamWise Plus ($12/yr · $29 Lifetime)**.
- **TV vs. Browser Couch Mode Clarity (`Streamwise #29`)**: Added plain-English comparison distinguishing the Phone App, Zero-Install Browser Couch Mode, and Native Android TV / Fire TV APK.

## [2.5.0] - 2026-12-03

### Added & Improved (Now Streaming Diff Alerts, Launcher Resilience & Letterboxd Clarity)
- **"Now Streaming" Diff Alerts & Grouped Notifications (Room DB v11)**: Added `previousProviderIds` and `newlyArrivedAt` tracking (`MIGRATION_10_11`) so background sync detects watchlist movies that newly arrive on your active streaming services, posts one clean grouped notification (respecting Android 13+ notification permissions), and surfaces a **🔔 Now Streaming on Your Services** banner on the **Tonight** tab with 1-tap Dismiss.
- **No More Dead-End Watch Buttons**: Hardened `StreamingAppLauncher` with explicit `ActivityNotFoundException` handling, missing service definitions (Shudder, Starz, BritBox, AMC+), and a safe browser fallback chain (provider web search → verified shared link → universal media search → Google search) whenever a native streaming app isn't installed.
- **Clearer Letterboxd 50-Item RSS Notice & Direct ZIP/CSV Import**: Added plain-English guidance in Onboarding, Settings, and the Letterboxd Sync dialog explaining that live RSS feeds only include the 50 most recent diary entries, along with a direct **Import Full Letterboxd ZIP / CSV** button right inside onboarding.

## [2.2.0] - 2026-11-21

### Redesigned (Apple TV+ / Plex / MUBI Cinema-Grade TV UI Overhaul)
- **Full-Bleed 16:9 Cinema Backdrop Canvas (`TvBackdropCatalog`)**: Replaced the boxed hero card with an edge-to-edge widescreen film backdrop (`w1280` TMDB stills across all 33 watchlist titles) that crossfades smoothly as your TV remote moves, layered with dual OLED horizontal/vertical vignettes.
- **Floating Glass Quick-Filter Pill Bar**: Replaced the heavy top bar with an Apple TV+-style translucent floating pill rail (`All Tonight`, `🎙️ Podcasts`, `Netflix`, `Max`, `Hulu`, `Prime`, `Free`) plus a compact **`🎲 Surprise Me`** spinner.
- **Gallery-Clean Poster Rails & Spring Focus Pop**: Removed visual badge clutter from poster art, added `.focusGroup()` spatial traversal and instant first-poster auto-focus on launch, and upgraded D-pad focus to a crisp `1.10x` spring pop + luminous white/amber halo + brand-colored service dots underneath.
- **Full-Bleed Theatrical Movie Showcase + Trailer Launch (Screen 2)**: Replaced the modal card with a full-screen atmospheric backdrop showcase featuring runtime (`2h 50m`), italic tagline, companion podcast callout, auto-focused primary **`▶ Open in [Service]`** CTA, and 1-click **`🎬 Trailer`** launch into YouTube / Fire TV YouTube.
- **Web TV Parity (`dannyschmidgall.com/streamwise-tv.html`)**: Mirrored the exact same full-bleed widescreen cinema overhaul online using `assets/streamwise_tv_backdrops.json`.

## [2.1.0] - 2026-11-21

### Added (Thin Couch Companion for TV — Android TV / Fire TV + Web TV Mode)
- **Universal Phone + TV APK (`TvCompanionActivity` + Leanback Launcher)**: Added optional `android.software.leanback` support, a 320×180 vector `tv_banner`, and a dedicated `TvCompanionActivity` so installing the exact same APK on Google TV, Android TV, or Amazon Fire TV launches straight into a 10-foot D-pad living-room companion while phones stay on the mobile UI.
- **2-Screen 10-Foot Couch Companion (`TvCouchCompanionScreen`)**:
  - **Screen 1 (Couch Browse)**: Slim top bar (`Active Subs · Ready Tonight`, `🎲 Pick For Us`, `🔄 Sync`), live Hero Spotlight reacting to D-pad focus, and horizontal poster rails strictly filtered to movies ready TONIGHT (`📲 Sent to TV`, `⭐ Up Next Tonight`, `🎙️ Podcast Picks Ready Now`, per-active-service rows, and `🍿 Free to Stream Tonight`).
  - **Screen 2 (Movie Detail & Direct Launch Overlay)**: Giant poster, podcast badge callout, synopsis, and one auto-focused primary CTA (`▶ Open in [Service]`) powered by TV-aware Leanback intent resolution (`StreamingAppLauncher` living-room package table for Netflix, Prime Video, Max, Hulu, Disney+, Peacock, Paramount+, Tubi, Apple TV+, Criterion, Plex, and YouTube).
- **Live TV Bridge Integration (`TvQueueBridgeClient`)**: Polls `scripts/tv_watch_monitor.py` (`/tv-queue`) over local Wi-Fi so films thrown from the Chrome Companion Extension or Phone appear automatically in the TV's `📲 Sent to TV` rail.
- **Zero-Install Web TV Couch Mode (`dannyschmidgall.com/streamwise-tv.html`)**: Full keyboard/D-pad remote-navigable 10-foot Web Couch Companion synced with `streamwise_seed.json`, `podcast_titles.json`, and `streamwise.html` active services (plus a `📺 Open TV Couch Mode` preview button inside Android Settings → About & Guides).

## [2.0.1] - 2026-11-21

### Fixed & Polished (Fresh-Eyes Consumer Pass)
- **Unified Rotation Savings Math (`Tonight` + `My Subs`)**: Consolidated both tabs (and the Web Companion) onto one shared `ServiceValueCalculator.calculateRotationPlan` engine so the monthly savings pill on **Tonight** always matches the **Next Month's Swap** banner in **My Subs** to the exact dollar.
- **Clean Split Between `Tonight` and `Explore`**: **Tonight** now exclusively owns the **Pick Tonight's Movie** spinner, while **Explore** opens directly into **Playlists & Podcasts**, **Search Movies & Actors**, and **Because You Watched…** with zero duplicate hero cards.
- **Consumer-Clean Web Companion (`dannyschmidgall.com/streamwise.html`)**: Stripped internal hub links (`Portal`, `Studio`, `Atlas`, `Digest`, `Point & Review`) from the public view (tucked behind Developer Mode / `?review=true`), unified branding to **Streamwise**, eliminated duplicate `Saved` card badges, and added streaming service pills (`▶ Netflix`, `▶ Max`, `▶ Hulu`) + `🎙️ Podcast` badges across desktop movie cards.
- **Decluttered Watchlist & Service Detail Sheets**: Removed redundant `Spotlight: Ready to Stream` and duplicate `My Subs` filter chip inside **Library → Watchlist**; collapsed `Subscription Tenure & Value Metrics` and `Live Deal Finder` into an optional expandable row (`More: Tenure, ROI & Deal Finder`) inside Service Details.
- **Full-Height Movie Details & Copy Polish**: **Movie Details** now opens fully expanded (`skipPartiallyExpanded = true`) so `🎂 Age at Release` badges are immediately visible; removed the misplaced `Check for Updates` box from `Send Feedback` (keeping it in Settings → About), renamed `Issue Title` → `Subject`, `+ to Home` → `Pin to Tonight`, `CINEMATIC VAULT & DIARY` → `WATCHED DIARY`, fixed `1 film` pluralization in Analytics, and grounded savings copy to `$20–$50/mo`.

## [2.0.0] - 2026-11-20

### Changed & Redesigned (Unified Movie-Night Flywheel)
- **Unified 4-Tab Architecture (Android + Web Parity)**:
  - Streamlined navigation into **Tonight**, **Explore**, **My Subs**, and **Library** (Watchlist · Watched · Stats).
  - **Tonight** opens directly on a single above-the-fold **"Pick Tonight's Movie"** CTA (defaulted to active subscriptions), paired with a 1-line **Next Month's Swap** savings pill, **Up Next** shortlist rail, and per-service rails.
- **Zero-Math "Next Month's Swap" Subscription Advisor**:
  - **My Subs** now leads with watchlist depth across active and paused services (*Keep Netflix · Safe to Pause · Best Swap Next Month*), with direct **Manage / Pause Billing ↗** links to each streaming service's account settings and an optional collapsible *Detailed Spend & Pace* drawer.
- **60-Second Quick Shortlist (Replaces Backlog Triage)**:
  - Rebuilt as a breezy 5-card visual couch picker with 3 clean decisions (**Cut**, **Later**, **⭐ Up Next**) plus a quiet *"Already seen it"* option and *"Deal 5 More"*.
- **Plain-English Polish & Hidden Developer Mode**:
  - Retired Agile/tech jargon across the consumer UI (*Backlog Triage → Quick Shortlist*, *Focus Queue → Up Next*, *Velocity → Monthly Pace*, *Top Auteurs → Top Directors*, *Canons → Playlists & Podcast Lists*).
  - Tucked all developer tools (TMDB/Gemini/Watchmode API keys, Google Sheet webhook, AI Mesh/Ollama, Backfill IDs, GitHub PAT, Architecture Atlas, and Feedback's GitHub/Jules options) behind a hidden **Developer Mode** (tap the app version 5× in Settings).
- **Passive Podcast Badges & Deduplicated Recommendations**:
  - Movie posters, cards, Quick Shortlist cards, and Movie Details now passively surface `🎙️ The Rewatchables`, `🎙️ The Big Picture`, `🎙️ Blank Check`, `🎙️ What Went Wrong`, `🎙️ Unspooled`, and `🎙️ HDTGM` badges offline.
  - Eliminated duplicate titles appearing across Spin, Because You Watched, and List Matches simultaneously.
- **Frictionless 30-Second Onboarding & 1-Tap Check-In**:
  - Onboarding now welcomes Letterboxd and movie-podcast fans with starter podcast/mood packs and zero API-key wall on first launch.
  - Simplified return check-in to a 2-second 1-tap *"Yes, Mark Watched"* / *"Not Yet"* prompt and updated Watch buttons to honest `Open in [Service]` / `Search on [Service]` labels.

## [1.6.6] - 2026-11-14

### Added
- **Interactive SeeCode Visual Architecture Atlas (`architecture_atlas.html`)**:
  - Bundled 5 high-DPI vector system diagrams directly into **Settings (`⚙️`) → Guides & Docs**:
    1. **End-to-End Data Flow**: Voice/Share intake → TMDB + Watchmode cache → Room v14 DB → 30-Day Rotation Advisor.
    2. **Room v14 Database ERD**: Visual entity-relationship schema of `media_items`, `streaming_providers`, and `watch_sessions`.
    3. **30-Day Rotation Loop**: Single-service binge and cancellation flywheel saving $50–$70/month.
    4. **Cloud & API Sync Sequence**: Step-by-step sequence from share/add intent to non-destructive provider unioning and Google Sheet webhook sync.
    5. **Service Volume Breakdown**: Comparative catalog distribution across streaming services.
- **Post-Update What's New Changelog Dialog (`WhatsNewDialog`)**:
  - Automatically displays once per version upgrade (`lastSeenVersionCode` in `UserPreferencesManager`) summarizing plain-English release highlights with a single "Got It" CTA and a "📐 View Visual Atlas" shortcut, plus a persistent trigger in Settings → Guides & Docs.

### Fixed
- **Beta Feedback Watched Vault Count & Version Telemetry**:
  - Fixed a bug in `HomeScreen.kt` where `watchedCount` passed to `FeedbackDialog` was filtering `watchlistItems` (which already excluded `WATCHED` items, always reporting `0`) instead of using `watchedItems.size`.
  - Replaced hardcoded `"v1.6.2 (Current)"` in `FeedbackDialog.kt` with dynamic `"v${BuildConfig.VERSION_NAME} (Current)"`.

## [1.6.5] - 2026-09-25

### Added
- **First-Launch 3-Step Onboarding Wizard (`OnboardingDialog`)**:
  - Automatically greets new users on cold launch with a clean, friendly 3-step setup walkthrough:
    - **Step 1 (Welcome & Profile)**: Explains the app's $0/month serverless cinema mission and sets the user's display name.
    - **Step 2 (Movie Accounts)**: Direct input for Letterboxd username (triggers initial diary RSS sync) and TMDB API key with a 1-tap browser link to create a free API key.
    - **Step 3 (Services)**: Fast selection of active streaming subscriptions from 19+ supported platforms.
  - Can be revisited anytime from Settings → Guides tab ("First-Run Setup Wizard") or Watchlist empty state.
- **Welcoming Empty States & Direct Action CTAs**:
  - **Watchlist Tab**: If the watchlist is empty, replaced the generic "No titles found" text with a warm cinephile welcome card featuring 1-tap actions: "📥 Import Letterboxd Watchlist", "➕ Add Movie Manually", "🔑 Add Free TMDB Key", and "✨ Open 1-Minute Setup Guide".
  - **Watched Tab**: When the vault has no logged history, displays an inviting card with direct buttons to import Letterboxd CSV/ZIP archives or trigger a live RSS diary sync.

### Changed
- **Reorganized Settings into Essential vs. Advanced**:
  - **System Tab**: Separated basic setup (TMDB key, Gemini AI key) from power-user developer tools. Placed Watchmode direct launcher, Google Sheet webhook, multi-machine AI mesh coordinator, and GitHub PAT token behind an expandable "Advanced & Developer Settings" card.
  - **Profile Tab**: Moved developer-facing Google Apps Script Webhook configuration out of the Profile tab to keep Profile dedicated to cinephile identity and Letterboxd integration.
  - **Direct Key Signup Links**: Added 1-tap "Get Key" buttons beneath TMDB, Gemini, and Watchmode fields that directly open developer consoles in the user's browser.
- **Dynamic App Versioning**:
  - Replaced hardcoded version strings in the Settings OTA updater with dynamic `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE`.

## [1.6.4] - 2026-09-21

### Fixed
- **Zero-Data Loss & User-Protected Watchlist Integrity**:
  - Eliminated the aggressive purge bug where unlinked or rate-limited custom titles (e.g. *Pressure*) were silently deleted from the database during startup sweeps (`scrubAndEnrichUnmatchedTitles`) and background metadata updates (`syncWatchlistMetadata`).
  - Added `MediaItem.isUserProtected`: user-curated items (with personal notes, custom streaming provider tags, or added manually via the Add dialog) are strictly immune from automated scrubbing or deletion.
  - Replaced unmatchable purge branches with non-destructive fallback state updates (`status = WATCHLIST`, standard movie poster placeholder), guaranteeing that every film the user logs stays permanently in the library.
- **Provider Preservation & Union Merging**:
  - Fixed an issue where TMDB sync returning no US availability (`providers = "none"`) overwrote the user's manual provider checkboxes (e.g. Criterion Channel).
  - TMDB sync now non-destructively merges detected streaming platforms with existing user provider tags, preserving manual service assignments across all background sync runs.
- **Smart Year Extraction in Title Matching**:
  - Upgraded `TmdbMatchingHelper.searchMovieSmart` and `searchTvSmart` to automatically detect and extract release years from title queries containing years in parentheses (e.g., `Pressure (2015)`).

## [1.6.3] - 2026-09-15

### Fixed
- **Awkward Text Wrapping Everywhere**:
  - Restructured the bottom action bar in `MovieDetailsBottomSheet` into a spacious 2-row layout: a prominent full-width **Watch Now** button on top, with **Watched / Watchlist**, **Letterboxd**, and **Delete** evenly spaced below.
  - Enforced `maxLines = 1`, `softWrap = false`, and `TextOverflow.Ellipsis` across all buttons, filter chips, navigation labels, and badges throughout the app so text never breaks awkwardly into single-letter vertical columns.
- **Immediate Watchlist-to-Watched Move**:
  - Fixed a race condition in `MovieDetailsBottomSheet` where `onDismiss()` was called before the mark-as-watched callback, setting the selected movie reference to `null` and preventing the move from executing.
  - Clicking "Watched" anywhere (bottom sheet, watchlist card, or removal confirmation) now immediately transitions the movie out of the Watchlist and into the Watched Vault in Room DB.

### Added
- **Interactive Mark Watched & Custom Date Dialog (`MarkWatchedDialog`)**:
  - Tapping "Watched" or "Change Date" now launches a dedicated dialog with flexible date options:
    - **No Date (Default)**: Leaves `watchedAt = null`, grouping under "Undated Logs" without artificially falling back to the import timestamp.
    - **April 2025**: 1-tap option matching the bulk of back-catalog diary history (~55% of watched titles).
    - **Today**: Instant current timestamp logging.
    - **Pick Date...**: Launches native Android `DatePickerDialog` to select any custom calendar date.
  - Optional star rating (1–5 stars) and viewing method/service selector (Netflix, Max, Theater, Blu-ray, etc.).
  - Added "Change Date" editor banner directly inside `MovieDetailsBottomSheet` for movies already in the Watched Vault.

## [1.6.0] - 2026-09-09

### Added
- **Share & Multi-Format Export Suite (Resolves Issue #18)**:
  - Top app bar Share icon now launches an interactive `ShareAndExportDialog` with 4 clear export options:
    - 📤 **Share Recommendations**: Opens the native Android share chooser with formatted titles and streaming platform availability for easy sharing via SMS, Discord, Slack, etc.
    - 📝 **Export Markdown (Obsidian)**: Generates linked Markdown notes directly into `Downloads/StreamwiseVault` for personal knowledge management and Obsidian vaults.
    - 📊 **Export Letterboxd CSV**: Generates standard diary import CSV files for seamless Letterboxd sync.
    - 📋 **Copy Picks to Clipboard**: Instantly copies a clean list of top recommendations to the system clipboard.
- **Card Removal, 1-Tap Watched & Vault Destination Controls (Resolves Issue #20)**:
  - Tapping the `X` button on any movie card now opens a `RemoveOrWatchedConfirmationDialog` clarifying the exact action:
    - For Watchlist items: choice between `Mark as Watched` (moves to Watched Vault) vs `Delete` (permanently removes item).
    - For Watched items: choice between `Move to Watchlist` (restores to active queue) vs `Delete`.
  - Added dedicated 1-tap `[✓]` Watched button on `MediaItemCard` right beside the "Watch" button.
  - Added `[✓ Mark as Watched]` / `[↶ Move to Watchlist]` actions inside `MovieDetailsBottomSheet`.
  - Upgraded `AddMediaDialog` with a destination toggle allowing users to directly catalog films straight into the **Watched Vault** (with automatic watch session logging) or the **Watchlist**.

### Fixed & Improved
- **UI Responsiveness & Sync Throttling (Resolves Issue #19)**:
  - Eliminated UI lag and recomposition stutter caused by unthrottled sync operations on app resume.
  - Implemented 30-minute persistent cooldown throttling on `triggerImmediateSync()` and Letterboxd live RSS background fetches.
  - Optimized `PosterGridItem` rendering from $O(N)$ allocations to $O(1)$ set lookups using precomputed `remember` provider sets.
  - Removed redundant network thrashes when switching to the Watched Vault tab.


## [1.5.3] - 2026-09-06

### Added
- **Cinema Podcast Catalog & RSS Scraper (`scrape_feeds.py`)**:
  - Standalone zero-dependency script parsing, normalizing, and extracting film titles across 5 premier film podcasts (2,516 total episodes):
    - *The Rewatchables* (479 episodes)
    - *The Big Picture* (968 episodes)
    - *Unspooled* (468 episodes)
    - *How Did This Get Made?* (393 episodes)
    - *What Went Wrong* (208 episodes)
  - Exports standard catalog to `podcast_catalog.csv` and `podcast_catalog.json` with air dates, clean film titles, formats, verdicts, and show context.
- **Gemini Spark Sheet Tracker Completion**:
  - Synchronized 2,233 newly discovered podcast episodes directly into the living Google Sheet (`1Eo-SVac12qRs8Z5DtYKUGqyC54xgDtm8584CFCyRr18`) with automatic deduplication.
- **Dynamic In-App Podcast Filtering**:
  - Bundled `podcast_titles.json` into assets for offline, zero-latency lookup of 2,300+ movie titles across podcasts.
  - Added *Unspooled* (`📽️`) to `AVAILABLE_PODCASTS` in `PodcastEpisodeCatalog`.
  - Upgraded `isCoveredOnPodcast` to check both dynamic asset catalogs and movie `importSource`/`userNotes` metadata tags.
  - Fixed filter modal showing `Show 0 Titles` for *The Rewatchables* (now matches 350+ queued titles).

## [1.5.2] - 2026-09-06

### Added
- **My Services Watchlist Volume & Queue Tracking (Issue #11)**:
  - Streaming service cards in the *My Services* tab now display live counts of how many titles on your active watchlist are available to stream on that provider (e.g. `🎬 10 Watchlist Titles`).
  - Inactive streaming services also display queued counts (e.g. `🎬 3 Queued`), providing instant signal on whether an inactive subscription is worth activating.
  - Overall monthly spend summary card displays total ready-to-stream watchlist titles across all currently active services.
  - In the `ServiceDetailBottomSheet`, a dedicated **Watchlist on [Service]** card lists all queued titles on that provider with 1-tap navigation to open movie details.

### Fixed & Improved
- **Multi-Tier Resilient Feedback Pipeline**:
  - Re-authenticated the Cloud Run `feedback-proxy` service (`https://feedback-proxy-rljydlcchq-uc.a.run.app`) with updated GitHub credentials, resolving HTTP 401 submission failures.
  - Added automated fallback to Google Apps Script Web App (`https://script.google.com/macros/s/AKfycbzsbZfiDbXXGJunAmJX2xb9OtpnigwVl69M6qbBQ5bNBuyAdj6TtkW-LflbSxSFJJoI0w/exec`) with HTTP 302 redirect following.
  - Feedback dialog now features a sticky error banner directly above the submit button (outside the scrollable area) with full Android Toast alerts on success and failure.

## [1.4.0] - 2026-09-06

### Added
- **Watchlist & Vault Live Title Count Clarity**:
  - Top App Bar dynamically displays live counts: `Watchlist • X Titles`, `Watched Vault • Y Movies`, `My Services • Z Active`.
  - Bottom Navigation items feature real-time badge counters (`Badge { 33 }` on Watchlist, `Badge { 1104 }` on Watched).
  - Sticky list header provides clear queue tracking: `Showing X of Y titles • Z hidden by filters`.
  - Removed redundant Top Bar refresh icon in favor of inline pull/sync and sticky bar status.
- **Cinema Podcasts & Media Mentions Filter**:
  - Dedicated "Podcasts & Media Mentions" section in `AdvancedFilterBottomSheet`.
  - Filter by premier film podcasts: *What Went Wrong*, *The Rewatchables*, *The Big Picture*, *Blank Check*, and *How Did This Get Made?*.
  - Sub-filter toggle: "Main Film / Featured Topic" vs "Any Mention (Inclusive)".
  - Backed by offline `PodcastEpisodeCatalog` matching normalized movie titles.
- **My Services Management & Live Deal Finder**:
  - Clickable provider cards in `MonthlyRoiContent` open `ServiceDetailBottomSheet`.
  - View and customize monthly subscription cost, plan tier (e.g. *Standard with Ads*), and billing renewal day of month (1-31).
  - Accurate tenure tracking: view total months and days subscribed (`Tenure: 12 months (365 days) • Since Sep 6, 2025`) with quick-set chips (*This Month*, *3 Mos*, *6 Mos*, *1 Year*, *2+ Years*).
  - Live return on investment metrics: total hours watched, minutes streamed, and effective cost-per-hour.
  - 1-tap live deal finder search queries targeting *The Streamable Deals*, *Slickdeals*, *Doctor of Credit*, and *Google Deals* to discover discounts, bundles, and student offers beyond standard provider pricing.
- **Letterboxd Live RSS Diary Sync**:
  - Direct RSS parser (`LetterboxdSyncManager.kt`) fetching `https://letterboxd.com/$username/rss/` directly without API keys.
  - Automatically scales 5-star ratings to 10-scale and parses watch dates into the offline Room database.
  - Interactive `LetterboxdSyncDialog` with live status indicator and summary results.
- **Unified 4-Tab Settings Hub**:
  - Modernized `SettingsDialog` into 4 dedicated tabs:
    1. *Profile & Accounts*: Display name, Letterboxd username, live RSS sync trigger, and Google Sheet ledger webhook URL.
    2. *Streaming Services (19)*: Toggle switches and monthly pricing for all 19 tracked providers.
    3. *Guides & Docs*: 1-tap in-app HTML asset viewers (`HtmlAssetViewerDialog`) for `user_guide.html` and `changelog.html`.
    4. *Updates & System*: GitHub OTA Auto-Updater and API key management (TMDB, Gemini Pro, Watchmode, Ollama host, GitHub token).
- **GitHub OTA Auto-Updater & Third-Party Aggregator Support**:
  - `GitHubUpdateManager.kt` checks GitHub Releases API for new releases (`v1.4.0`, etc.).
  - Shows update status, release notes, and download progress bar.
  - Uses `FileProvider` (`com.goodenoughproductions.streamwise.fileprovider`) and `REQUEST_INSTALL_PACKAGES` permission to hand off APKs directly to Android's `PackageInstaller`.
  - Releases are ready for public third-party sideloading tools like Obtainium.
- **Expanded 19 Streaming Providers Coverage**:
  - Full catalog and DB support across AMC+, Apple TV+, BritBox, Criterion Channel, Disney+, Fandango at Home, Freevee, Hoopla, Hulu, Kanopy, Max (HBO), MGM+, Netflix, Paramount+, Peacock, Pluto TV, Prime Video, Starz, and Tubi.
  - Seeded in `AppDatabase.kt` via `MIGRATION_6_7`.

## [1.3.1] - 2026-09-06

### Improved
- **Natural Scrolling Spotlight & Sticky Search Bar**:
  - Spotlight "Ready to Stream" now scrolls naturally with the feed instead of requiring manual collapse interaction.
  - When scrolling down, Spotlight scrolls cleanly offscreen while the Search & Filter bar sticks firmly to the top (`stickyHeader`).
  - Scrolling back to the top smoothly brings the Spotlight carousel back into view.
- **Multi-Select Filter Widening (OR Logic)**:
  - Advanced Filters modal now supports selecting multiple chips within any category (Streaming Platforms, Genres, Release Eras) to broaden/widen searches using OR logic.
  - Active filters display as individual 1-tap dismissible pills in the sticky filter ribbon.
  - Dynamic "Show N Titles" badge reflects the cumulative match count in real time.

## [1.3.0] - 2026-09-06

### Added
- **Collapsible & Non-Sticky Spotlight (Issue #7)**: Added persistent collapse/expand toggle on the "Spotlight: Ready to Stream" carousel with animated chevron, freeing up the top 1/3 of the screen for denser watchlist browsing.
- **Advanced Multi-Dimensional Filters Sheet (Issue #8)**: Replaced cramped horizontal filter chip rows with a clean top ribbon ("My Services", "Free w/ Ads", quick dismiss tags) and an expandable "Filters" modal sheet supporting streaming provider checkboxes, genre chips, minimum rating thresholds (6.0+ to 8.5+), release era filters, and sorting.
- **Reworked Watched Cinephile Vault & Diary (Issue #9)**:
  - Added Cinephile Vault statistics card displaying total logged movies, estimated watch hours, average rating, and top 4 favorite genres.
  - Grouped watch diary entries chronologically by Year-Month (`September 2026`, etc.).
  - Added dedicated `WatchedMediaCard` featuring formatted watch dates (`Watched Sep 4, 2026`), user notes/Letterboxd excerpts, and 1-tap re-watch intent triggers.
  - Added view mode toggle between chronological Diary Timeline and visual Poster Wall Grid (`WatchedGridPosterCard`).
- **1-Tap Letterboxd Google Sheet Sync (Issue #10)**:
  - Added "Sync to Google Sheet" button in Watched tab that exports watched history and watchlist items into structured JSON payloads sent directly to a Google Apps Script webhook ($0/month architecture).
  - Configurable Google Sheet Webhook URL in Settings -> APIs tab.
  - Fallback Letterboxd web search action directly inside Movie Details Bottom Sheet.
- **Global Backlog & Jules Opt-In Standard**: Feedback issues now land directly on the living GitHub backlog by default, reserving the `jules` / `jules-triage` autonomous AI labels for when the user explicitly checks "Assign to Jules (Autonomous AI)".

## [1.2.2] - 2026-09-06

### Fixed
- **Feedback Webhook 404 Resolution**: Updated the Jules feedback proxy URL in `FeedbackDialog.kt` to the live Cloud Run endpoint (`https://feedback-proxy-rljydlcchq-uc.a.run.app`), restoring $0/month tokenless feedback submissions with attached screenshots directly into GitHub Issues.
- **Duplicate Titles Elimination**:
  - Fixed concurrent database seeding between `onCreate` and `onOpen` in `AppDatabase.kt` using atomic synchronization and normalized title caching.
  - Implemented automatic database deduplication in `MediaDao.kt` (`deduplicateMediaItems`) that preserves the richest record (with TMDB poster, metadata, and provider links) and purges twin entries.
  - Added Flow-level deduplication in `MediaRepository.kt` and UI-level guardrails across Spotlight, Watchlist, and Watched Vault in `HomeScreen.kt`.

## [1.2.1] - 2026-09-06

### Restored
- **Global Beta Feedback FAB & Jules Triage Pipeline**: Restored the floating action button (`FloatingFeedbackButton`) across all screens and the in-app `FeedbackDialog` modal that was lost during the AI Studio alignment commit `6a57283`.
- **Automatic Screen Capture & Diagnostics**: Feedback dialog captures the current screen bitmap, system diagnostics (OS version, device model, watchlist & vault counts), and dispatches issues directly to GitHub labeled `jules` and `jules-triage` via the shared Cloud Function feedback proxy.
- **Settings Beta Toggle**: Added "Enable Beta Feedback FAB" toggle under Settings -> AI/Local tab backed by `UserPreferencesManager`.

## [1.2.0] - 2026-09-06

### Fixed & Modernized
- **Navigation Renamed to "My Services"**: Restored "My Services" tab naming (with `Icons.Default.Subscriptions`) and updated headers across spend cards and empty states, recovering edits from commit `710a6ed`.
- **Movie Details Markdown Transformation**: Replaced raw monospace YAML frontmatter and markdown in `MovieDetailsBottomSheet` with rich `SynthesizedMovieInsights` (theme pills, cast badges, and styled insight cards).
- **Direct Explore AI Bridge**: Added "Discuss with AI in Explore" action directly inside the movie details sheet.

### Added
- **Cinephile Taste Matrix**: Multi-segment visual taste distribution bar in the Explore tab calculated dynamically from the user's watched vault.
- **Gemini API Integration**: Connected live Gemini API key with runtime preference management in Settings.
- **1-Tap Recommendation Watchlist Addition**: Added instant `+ Watchlist` buttons on all Gemini recommendations in Explore.

## [1.1.0] - 2026-09-06

### Fixed
- **Watchlist Filter Default**: Restored default selection of the "My Services" filter chip (`filterOnlyMyServices = true`) on startup.
- **TMDB Metadata & Availability Sync**: Fixed API secrets resolution, endpoints, and data parsing so movie and TV posters, release years, ratings, and streaming provider mappings populate live in SQLite and the Compose UI.
- **WorkManager Name Collision**: Separated periodic background work name from immediate one-time work name and applied `ExistingWorkPolicy.REPLACE` to ensure manual sync requests execute without dropping.

### Added
- **Direct Coroutine Sync**: Added `syncWatchlistMetadata` in `StreamViewModel` to populate pending items immediately upon app launch and UI refresh button clicks.
- **Extended Provider Mappings**: Supported Criterion Channel, Peacock, Paramount+, Mubi, Shudder, Starz, BritBox, Tubi, Freevee, and Pluto TV.
- **In-App User Guide & Changelog**: Added `user_guide.html` and `changelog.html` assets for offline documentation access.

## [1.0.0] - 2026-09-04

### Added
- Initial Material 3 UI with dark mode support.
- Room database for offline-first title and watch history storage.
- Streaming ROI analytics and subscription cost tracker.
