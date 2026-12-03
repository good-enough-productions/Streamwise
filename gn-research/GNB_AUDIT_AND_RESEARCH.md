# StreamWise (Web + Mobile) — Product Audit, Market Research & Roadmap
- **Generated:** 2026-12-02 23:29
- **Gemini Notebook URL:** https://notebooklm.google.com/notebook/b7129ad0-c0fe-407b-b079-add9a9db6c71
- **Sources Loaded:** 3 codebase/architecture digests + 16 live web research sources

---
## 1. Codebase, Architecture & UI/UX Audit (Gaps, Bugs & Friction)

### 1. Top 5 Architectural & Code Parity Gaps

* **Disconnected Persistence Stores:** Web runs on static JSON (`streamwise_seed.json`) and browser storage [1, 2], whereas Mobile uses a relational SQLite Room database (schema v10) with reactive Kotlin Flows (`MediaDao.kt`, `AppDatabase.kt`) [3, 4].  
  *Fix:* Establish a bidirectional sync bridge using the existing Google Apps Script webhook ledger across both platforms [5, 6].
* **Missing Provider Diff Schema:** Web features v1 diff alerts [7, 8], but Mobile’s `MediaItem.providerIds` is a flat CSV string without history or arrival timestamps, blocking diff-based detection of newly arrived titles in `AvailabilitySyncWorker.kt` [8-10].  
  *Fix:* Execute Room migration v10 \\(\rightarrow\\) v11 adding a `provider_snapshots` table or `previousProviderIds` column to compute set differences upon sync [8, 10, 11].
* **Multiplayer Consensus Isolation:** Web contains a real-time collaborative WebSocket room engine (`night-picker/src/App.tsx`) [12, 13], while Android is restricted to a solo 1-player triage sheet (`WatchlistTriageSheet.kt`) [14, 15].  
  *Fix:* Add an OkHttp WebSocket client to Android that connects directly to the shared `RoomState` schema [12, 13].
* **Homelab Backend Dependencies:** Web’s Movie Labs call local hub endpoints (`actor-age/search-content`) [16], and Mobile’s `AiMeshCoordinator.kt` probes LAN port 11435, failing with broken UI states when disconnected from home Wi-Fi [17, 18].  
  *Fix:* Gate homelab endpoints behind the existing `isDeveloperMode` preference and verify network SSID before probing [6, 17, 18].
* **Fragmented Title Normalization:** Python sync scripts (`re.sub`) and Android helpers (`TmdbMatchingHelper`) parse titles and release years differently, generating duplicate rows in Room [4, 11, 19, 20].  
  *Fix:* Standardize normalization across Kotlin and Python onto Unicode NFKD lowercasing indexed strictly by `tmdbId` [4, 19, 21].

---

### 2. Top 5 Day-1 UI/UX Rough Edges for Friends & Family

* **Cold-Start Account Barrier:** First-launch onboarding demands a Letterboxd username or personal TMDB API key, leaving casual users with an empty library [22-24].  
  *Fix:* Offer 1-tap offline Starter Packs (*The Rewatchables 50*, *Recent Heat 2024–2026*) and embed a shared read-only TMDB fallback key [21, 23, 24].
* **Service Selection Overload:** Presenting 19 streaming checkboxes with billing cycle pickers violates Hick’s Law during first-run setup [24-26].  
  *Fix:* Pre-select \$0/month ad-supported tiers (Tubi, Pluto TV) and collapse paid options to the "Big 5" with a *"+ More"* chip [26-28].
* **Cognitive Fatigue from Spend Math:** Displaying tenure dates, cost-per-hour equations, and billing day selectors on primary screens adds cognitive drag [4, 25, 29].  
  *Fix:* Lead **My Subs** with plain-English swap guidance (*"Keep Netflix · Safe to Pause Max"*) and tuck math into an expandable drawer [29-31].
* **Fragmented Tonight Flywheel:** Competing decision mechanics (random spinner, quick shortlist sheet, curated playlists) confuse users trying to pick a movie [14, 29, 30].  
  *Fix:* Consolidate the **Tonight** tab into a single 3-card triage deal (*⭐ Priority*, *Popular Streamer*, *<90m Gem*) [14, 30, 32].
* **Dead-End Streaming Intents:** Tapping *“Open in [Service]”* fails if the native Android app is uninstalled or a deep-link URI breaks [30, 33, 34].  
  *Fix:* Wrap `StreamingAppLauncher.kt` in a fallback chain that redirects cleanly to web streaming links via Chrome Custom Tabs [30, 33, 35].

---

💡 *I could draft the exact Room migration script (v10 \\(\rightarrow\\) v11) and Kotlin diffing logic for `AvailabilitySyncWorker.kt` to lock in the Slot #3 Diff-Based Streaming Alerts.*

## 2. Market Research, Competitor Comparison & High-Leverage Capabilities

### Executive Strategic Assessment: StreamWise Product Audit & Competitive Landscape

StreamWise occupies a distinct micro-niche in personal media tracking: **it is neither a generalized social network nor a simple streaming search engine, but an offline-first, zero-overhead decision engine and subscription optimizer [1-3].** 

Below is an audit conducted from the perspective of a senior product engineer and lead UX designer, evaluating the competitive landscape, architectural integrity, and first-launch usability against StreamWise’s codebase, changelog, and 90-Day Vision [1, 3-5].

---

### Part 1: Competitive Landscape & The Strategic Wedge

| Competitor | Primary Job-to-be-Done | Core Strengths | Critical Weaknesses & Drawbacks |
| :--- | :--- | :--- | :--- |
| **JustWatch** [6] | Streaming availability search engine & watchlist guide [6, 7]. | Massive global catalog (4,500+ legal providers across 140 countries) [7, 8]; real-time price-drop tracking [7]. | High ad clutter, upsells to Pro (\$3.99/mo to \$49.99 lifetime) [9]; zero subscription-budgeting/rotation logic [7]; account sync and list wipes reported by users [10, 11]. |
| **Letterboxd** [12] | Social network and cinephile diary [13, 14]. | Vibrant social graph, film-critic reviews, list virality, annual Year in Review stats [14-16]. | Strictly movies only (no TV tracking) [17, 18]; no streaming availability unless paid Pro (\$18.99/yr) [14, 15]; zero decision velocity tools for tonight's watch. |
| **Trakt** [19] | Media infrastructure and automated scrobbling engine [13, 19]. | Passive scrobbling across media servers (Plex, Jellyfin, Kodi) [13, 19, 20]; deep episode-level TV tracking [19, 21]. | Utilitarian UI [20]; price increased to \$60/yr VIP with tight free-tier limits [22]; thin social community [21]; lacks household consensus tools. |
| **Reelgood** [23] | US streaming aggregator and launcher [23, 24]. | Aggregates subscription and free catalogs; basic "Roulette" randomizer; hardware TV remote controls [23-25]. | Geographically restricted mainly to US/UK [24, 26]; impersonal algorithm recommendations [24]; ignores subscription spend efficiency. |
| **Plex Discover** [27] | Universal OS-level streaming discovery and home hub [27, 28]. | Deep living-room TV integration; crosses silos between personal home-server media and commercial streamers [27, 29]. | Beta kinks and missing service deep links [30, 31]; heavy platform footprint [27]; no cinephile podcast metadata or subscription billing advice. |
| **Queue / Taste / Bingers** [32, 33] | Social taste-matching and casual friend recommendations [32, 33]. | Clean mobile design, emoji reactions, friend activity feeds [33, 34]. | Cold start problem: useless without an active friend network [33, 35]; relies on continuous server-side social graph maintenance. |

#### 1. Where StreamWise Has a Genuine Wedge
* **The Zero-Math Subscription Rotation Optimizer:** The average household subscribes to 4.7 streaming services simultaneously while using only 1.7, wasting \$40–\$70/month on idle platforms [36, 37]. Competitors like JustWatch treat all services as permanently active directories [6, 7]. StreamWise implements a dedicated `ServiceValueCalculator` engine across **Tonight** and **My Subs**, computing active queue depth versus paused catalogs (*Keep Netflix · Safe to Pause · Best Swap Next Month*) [5, 38]. It reframes streaming tracking from "where can I watch this" into "what is my cost per hour and which service should I pause this month?" [38, 39].
* **Passive Cinephile Podcast Badges & 1:1 Feeds:** Movie lovers rarely discover films in a vacuum; they listen to *The Rewatchables*, *The Big Picture*, *Blank Check*, *What Went Wrong*, *Unspooled*, and *How Did This Get Made?* [5, 40, 41]. StreamWise parses 2,500+ normalized podcast episodes directly into `podcast_titles.json` [40, 41]. Cards and detail sheets passively badge whether a movie was covered on air without making network calls [5, 41].
* **Decision Velocity & The Tonight Flywheel:** Platforms like Letterboxd exacerbate the 1,000-movie backlog paralysis [42, 43]. StreamWise eliminates backlog overwhelm through the 1-tap **Pick Tonight's Movie** spinner (restricted to active subscriptions) [5, 38], the 5-card **60-Second Quick Shortlist** (Cut, Later, ⭐ Up Next) [5], and the collaborative, synchronized **Household Night Picker** with sound triggers and tie-breakers [1, 44, 45].

#### 2. Where Competitors Beat StreamWise Badly
* **Real-time Global Catalog & Price-Drop Scrapes:** JustWatch monitors thousands of legal providers across 140 countries with instant notifications for rental price drops [7, 8]. StreamWise is bound to the US TMDB Watch Providers API and local heuristics [46-48].
* **Passive Playback Scrobbling:** Trakt and Simkl automatically log playback when you hit play in Plex, Jellyfin, or Kodi [19, 20, 49]. StreamWise requires manual logging or checking in after launching streaming apps [5, 50].
* **Network Effects & Cultural Capital:** Letterboxd is a bona fide cultural destination where directors, critics, and friends publish reviews and read lists [13, 14]. StreamWise is currently a single-player tool [5]. Under Andrew Chen’s *Cold Start Problem* framework, if StreamWise tried to compete on social networking, it would fail below the Allee threshold without an atomic network [35, 51]. Its defensive moat must instead reside in single-player utility [51, 52].

---

### Part 2: Top 5 Architectural & Code-Level Parity Gaps / Risks

```
┌────────────────────────────────────────────────────────────────────────┐
│                        StreamWise Data Silos                           │
├──────────────────────────────────┬─────────────────────────────────────┤
│        Web & Night Picker        │         Android Mobile / TV         │
│  - localStorage / sessionStorage │  - SQLite Room Database (v10)       │
│  - Static streamwise_seed.json   │  - Reactive Flow<List<MediaItem>>   │
│  - Browser Memory Deck State     │  - AvailabilitySyncWorker           │
└──────────────────────────────────┴─────────────────────────────────────┘
                 ▲                                   ▲
                 └──────────────[ NO SYNC ]──────────┘
```

#### 1. Data Store Divergence: `localStorage` & Static Seed vs. Room SQLite DB
* **The Gap:** The Web app (`web/streamwise.html`) operates on browser `localStorage` and a pre-compiled JSON asset (`assets/streamwise_seed.json`) [1, 53, 54]. Conversely, Android (`mobile/`) utilizes a fully relational Room SQLite database (`AppDatabase.kt`) running schema version 10 with DAOs, foreign keys, and reactive Flows (`MediaDao.kt`) [47, 55, 56].
* **The Risk:** Changes made on Web (e.g., starring a film, marking a movie as watched, or altering active subscription tiers) do not propagate to the mobile app without manual JSON/CSV exports [57, 58]. This violates the 90-Day Vision’s core pair promise: "Web validates fast... proven winners mirror cleanly to Mobile" [3, 46].
* **Concrete Fix:** Implement an encrypted, serverless sync bridge using a shared JSON data contract. Rather than building a paid backend, utilize an on-device/browser Google Apps Script webhook bridge (which StreamWise already uses for logging to Google Sheets [57, 58]) or WebRTC/ephemeral QR code pairing to sync Room DB diffs directly into the web client's `localStorage`.

#### 2. Night Picker Household Consensus Architecture Siloed in Web
* **The Gap:** The synchronized household voting tool (`night-picker/src/App.tsx`) is architected as a standalone Vite/TypeScript/React web app utilizing a WebSocket server (`server.ts`), Web Audio synthesis (`audio.ts`), and Gemini Argon consensus logic [1, 44, 45]. Mobile has no native Compose screen for this; it only has a single-player couch companion (`TvCouchCompanionScreen.kt`) and a Wi-Fi bridge polling an external Python script (`tv_watch_monitor.py`) [59, 60].
* **The Risk:** Users expecting to pass their phone around or invite roommates to a room code (`AMBR`) from their Android app are blocked [45]. The Android TV Leanback app (`TvCompanionActivity.kt`) cannot natively participate in the room voting sessions [59, 60].
* **Concrete Fix:** Extract the room state machine from `night-picker/src/types.ts` into a multiplatform Kotlin/JS specification [1, 45]. On Android, embed the Night Picker room controller directly into Compose via a lightweight WebSocket client (OkHttp WebSocket) or launch an internal WebView overlay that shares the phone's Room database watchlist as the voting deck [44, 61].

#### 3. Streaming Availability Diffing & Background Sync Parity
* **The Gap:** The Web application implements v1 Streaming Availability Alerts via diff-based auto-checking, alerting users to newly arrived movies with a `🔔 Now Streaming` banner [46, 62]. On Android, availability sync is delegated to a background WorkManager worker (`AvailabilitySyncWorker.kt`) running periodically every 4 hours [47, 63]. The Android code lacks the granular provider diff table needed to identify *which* specific platform added the title since the last check, often causing TMDB availability overwrites [48, 64].
* **The Risk:** In Android, if TMDB returns "none" due to transient connectivity loss or regional variations, `MediaItem` records can lose their accurate provider tags unless saved by the `isUserProtected` guard [48, 64].
* **Concrete Fix:** Add a `previousProviderIds` and `lastAvailabilityCheck` column to `MediaItem` in Room (MIGRATION_10_11) [42, 55]. Update `AvailabilitySyncWorker.kt` to compute the explicit set difference:
  \\[\Delta_{\text{providers}} = \text{providers}_{\text{new}} \setminus \text{providers}_{\text{previous}}\\]
  If \\(\Delta_{\text{providers}} \neq \emptyset\\), trigger an Android notification via `NotificationHelper.kt` ("*Now Streaming: [Title] just arrived on [Service]*") [60].

#### 4. Letterboxd Ingestion Bottleneck: RSS 50-Item Cap vs. Heavy ZIP/CSV Parsing
* **The Gap:** `LetterboxdSyncManager.kt` scrapes `https://letterboxd.com/$username/rss/` directly [39, 65]. While this requires zero API keys, RSS feeds are strictly hard-capped by Letterboxd to the **50 most recent diary entries** [39, 65]. For historical backlogs (often 1,000+ films), users must export a ZIP archive from their Letterboxd account settings and pass it to `LetterboxdCsvParser.kt` [66, 67].
* **The Risk:** A new user entering their username in onboarding expects their entire lifetime watchlist and diary to appear [66, 68]. When only 50 recent items populate, they assume the app is broken or incomplete [39, 65].
* **Concrete Fix:** During onboarding, update the UI copy to clarify: *"Live RSS sync imports your last 50 diary entries instantly [39, 65]. To bring your full lifetime archive (ratings, watchlist, and diary), drop your Letterboxd export.zip file here [66, 67]."* Provide an in-app file-picker intent on Android and drag-and-drop zone on Web that directly consumes the ZIP stream without unzipping to disk [66, 67].

#### 5. Deep Link Intent Failures in `StreamingAppLauncher.kt`
* **The Gap:** `StreamingAppLauncher.kt` relies on a hardcoded package name table (e.g., `com.netflix.ninja` for TV, `com.netflix.mediaclient` for Mobile, `com.amazon.amazonvideo.livingroom`, `com.wbd.stream`) [59, 60]. When explicit URI deep links fail or are unsupported by an installed streaming client, the launcher falls back to browser search queries [5, 60].
* **The Risk:** Streaming services frequently break third-party deep-link URI schemas. A user tapping **▶ Open in Netflix** who gets dumped to a broken browser search or an empty Play Store listing suffers an immediate loss of trust [5, 38].
* **Concrete Fix:** Implement a two-tiered intent resolver in `StreamingAppLauncher.kt`:
  1. Primary: Attempt the explicit service content URI (e.g., `netflix://title/{id}` or `https://play.max.com/movie/{id}`).
  2. Safe Fallback: Fall back to Android's universal `android.intent.action.VIEW` using TMDB's verified JustWatch redirection web links (`item.sharedUrl`), which automatically handle platform app-handoff cleanly without dead ends [7, 55].

---

### Part 3: Top 5 UI/UX Rough Edges Stopping Day 1 Adoption

```
Day 1 Onboarding & Discovery Journey:
[ Cold Install ] ──▶ [ API Key & Service Setup ] ──▶ [ Empty Shelf ] ──▶ [ Decision Paralysis ]
       │                         │                           │                    │
  Friction:                 Friction:                   Friction:            Friction:
No Letterboxd/CSV         19 Provider Toggles        0 Ready Movies        Solo Backlog Tool,
causes blank screens      feels like tax audit       without DB seeding     no living room buy-in
```

#### 1. The "Cold-Start Zero Shelf" for Friends Without Letterboxd
* **The Friction:** StreamWise was initially built by a cinephile for cinephiles with massive Letterboxd diaries [2, 57, 66]. If a friend or family member who doesn't use Letterboxd downloads the app, they face an empty library [66, 69]. Even with the v1.6.5 empty-state cards, a blank watchlist cannot feed the **Tonight Picker** or calculate **My Subs** rotation savings [38, 52, 66].
* **Concrete Fix:** Introduce **Instant 1-Tap Starter Starter Packs** on cold start [5]. If the user skips Letterboxd username entry, offer 4 instant checkboxes: 
  * 🍿 *The Rewatchables Hall of Fame (50 crowd-pleasers)* [43, 54]
  * 🏛️ *IMDb Top 50 Classics (Essential cinema)* [43, 54]
  * 🔥 *2025–2026 Festival & Streaming Heat (Anora, Challengers, Dune 2)* [70]
  * ⏱️ *Under 2-Hour Friday Night Fun* [45]
  Tapping one populates the Room DB/localStorage in under 200ms from offline assets (`CuratedListCatalog.kt`) [40, 43, 70].

#### 2. Onboarding Service Selection Cognitive Overload (Hick’s Law Violation)
* **The Friction:** During Step 3 of onboarding, users are confronted with a grid of 19 streaming services [39, 66]. Asking a new user to review 19 checkboxes, monthly prices, and billing renewal dates before they have seen a single film recommendation introduces severe cognitive friction [39, 66, 71].
* **Concrete Fix:** Apply **Progressive Disclosure** [72, 73]. Collapse the initial onboarding step to the "Big 5" (Netflix, Prime Video, Max, Hulu, Disney+) plus a "+ Show More (Criterion, Tubi, Peacock, etc.)" pill [39, 59]. Default Tubi, Pluto TV, and Freevee to active since they are free ad-supported services (\$0/mo) [55, 74]. Allow renewal day and custom cost tuning to remain tucked in the **My Subs** detail drawer [5, 38].

#### 3. Solo Backlog Triage vs. The Real Problem: Household "Couple’s Dilemma"
* **The Friction:** The 60-Second Quick Shortlist (`WatchlistTriageSheet.kt`) is strictly a solo experience on mobile [5, 50]. In real households, movie-picking friction happens when two people sit on the couch and cannot agree on what to watch [75, 76]. Triage doesn't solve "what do *we* agree on right now?" [45, 50].
* **Concrete Fix:** Surface the **Household Night Picker** (`night-picker`) as the headline action on the **Tonight** tab [5, 45]. Instead of only a solitary 🎲 spin button, present two clear options:
  1. *Pick for Me (Solo Quick Spin)* [5, 59]
  2. *Pick for Us (Household Room Code)* [45, 59]
  Tapping "Pick for Us" displays a 4-letter room code (`AMBR`) and QR code that a partner can scan with their phone browser to vote instantly without downloading an app or creating an account [45].

#### 4. Exposure of Cinephile / Developer Jargon in Consumer Flows
* **The Friction:** Despite the v2.0.0 cleanup, remnants of insider language remain visible [5]. On Web, links to "Cinema DNA", "Degrees of Separation", "Smart Recasting", and "Pre-Diary Archive" appear in navigation [77, 78]. Friends and casual family members do not know what "Auteurs", "Pre-Diary Archive", or "TMDB Provider Ingestion" mean [5, 78].
* **Concrete Fix:** Unify the Web sidebar and Android navigation around 4 plain-English labels: **Tonight**, **Find Movies**, **My Services**, and **Saved Library** [5]. Relabel technical feature tools:
  * "Cinema DNA / Labs" \\(\rightarrow\\) **Movie Fun & Cast Connections** [53, 77]
  * "Pre-Diary Archive" \\(\rightarrow\\) **Movies Watched Long Ago** [78]
  * "Diff-based Provider Alerts" \\(\rightarrow\\) **Now Streaming Alerts** [46, 62]

#### 5. Post-Viewing Check-in Friction & Stale "Tonight" Recommendations
* **The Friction:** Because StreamWise does not run invasive background screen-scrapers, it cannot automatically know if a user finished a 2-hour movie on Netflix [5, 79]. If the user doesn't remember to reopen StreamWise and tap "Mark Watched", that title remains in the **Tonight** spinner and Up Next rail indefinitely [5, 38].
* **Concrete Fix:** Implement a non-intrusive **Next-Day Welcome Snack** [5]. When StreamWise launches and detects that a movie was opened via a service link more than 3 hours ago, show a 1-tap top banner:
  *"Did you finish **The Holdovers** last night? [ ★ Rate & Log ] [ Not Yet ]"* [5, 45].
  Tapping "Rate & Log" moves it to the Watched Vault in Room DB/localStorage and logs a `WatchSession` for ROI math with zero extra taps [5, 56, 57].

---

### Part 4: 5 High-Delight Capabilities Under the \$0/Month Serverless Constraint

```
┌────────────────────────────────────────────────────────────────────────┐
│             5 High-Delight $0/Month Serverless Capabilities            │
├────────────────────────────────────────────────────────────────────────┤
│  1. P2P Local Household Room Picker (WebRTC / BroadcastChannel)        │
│  2. Instant Curated Cold-Start Starter Packs (Offline SQLite / JSON)   │
│  3. One-Click Smart Subscription Rotation Calendar (.ics Export)       │
│  4. Local Double-Feature & Podcast Pairing Generator (Client Gemini)   │
│  5. Client-Side Streaming History Drag-and-Drop Ingestion (WebAssembly)│
└────────────────────────────────────────────────────────────────────────┘
```

#### 1. Peer-to-Peer Local Household Night Picker (WebRTC / Local QR)
* **The Delight:** Enables roommates or couples to resolve movie indecision in under 60 seconds without creating accounts, logging in, or pinging an expensive cloud server [45, 76, 80].
* **Serverless Architecture (\$0/mo):** Instead of hosting a persistent Node.js/Bun WebSocket server on a paid VPS [1, 45], run the coordination client-side. The primary phone generates an ephemeral room state encoded in a QR code or uses browser-standard **WebRTC via free STUN servers** (or Android Local Wi-Fi Network NSD/HTTP server via `tv_watch_monitor.py`) [45, 59]. Guests scan the QR code to join an in-memory card deck session in their browser [45]. When both swipe right on the same title, both phones vibrate and play the popcorn chime simultaneously [45].

#### 2. The Cinephile "Double Feature" & Podcast Companion Matcher
* **The Delight:** Instead of recommending a single movie, generate thematic Double Features paired with a companion podcast episode to listen to the next morning (e.g., *Heat (1995)* followed by *The Rewatchables: Heat 3-Peat* episode, or a "Fast 90-Minute Double Feature") [40, 41, 81].
* **Serverless Architecture (\$0/mo):** Use the pre-indexed `podcast_catalog.json` (2,516 episodes) and `streamwise_cinema_dna.json` already bundled in assets [1, 40, 41]. Run local matching algorithms in JavaScript/Kotlin that cross-reference runtime (<105 min), shared actors/directors from TMDB cache, and podcast coverage without invoking external LLMs [40, 41, 78]. When Gemini is requested, use the user's free tier Google AI Studio Gemini API key configured in hidden Developer Mode [5, 82].

#### 3. One-Click Subscription Swap Calendar (.ics Export & Local Notifications)
* **The Delight:** Implements the core rule of the Subscription Rotation Playbook: *"Cancel immediately upon signing up so you never pay for idle months"* [37, 83, 84]. StreamWise generates an instant, personalized rotation schedule showing which service to pause next month [5, 37, 38].
* **Serverless Architecture (\$0/mo):** When the user marks a platform (e.g., Max) as "Active" with a renewal day, Android's `NotificationHelper` schedules an exact local on-device alarm 2 days before billing renewal [38, 60, 85]. Simultaneously, the Web app provides a **"Download Rotation Schedule (.ics)"** button [37]. The `.ics` iCalendar file is generated purely client-side via JavaScript `Blob`, creating calendar reminders across Google Calendar, Apple Calendar, or Outlook for free [37, 85].

#### 4. Lossless Browser-Side History Ingestion for Netflix, Prime & Apple TV
* **The Delight:** Lets users import their historical streaming watch histories from Netflix (`NetflixViewingHistory.csv`), Prime Video, and Apple TV+ in seconds without requiring technical Python scripts [78].
* **Serverless Architecture (\$0/mo):** Port `scripts/reconcile_streaming_history.py` directly into a client-side Web Worker or Kotlin Multiplatform utility [78]. Users drag-and-drop their Takeout/CSV files into the browser or Android storage picker [67, 78]. The client parses regex dates, disambiguates titles against local TMDB caches, weeds out TV episodes, and generates a clean Letterboxd-compatible CSV or merges directly into Room DB/localStorage with zero server bandwidth [67, 78].

#### 5. "Now Streaming" Diff-Based Notification Badges
* **The Delight:** Quietly surprises the user when a high-priority film from their backlog lands on one of their active streaming subscriptions [42, 46].
* **Serverless Architecture (\$0/mo):** Avoid running centralized cron servers checking millions of titles. Rely entirely on **On-Open Diffing & Android WorkManager** [3, 46, 47]. When the user opens StreamWise (or WorkManager runs its 4-hour background cycle), the app queries TMDB’s free endpoints for items where `isStarred == true` or `inWatchlist == true` [42, 47]. It diffs current provider IDs against the cached state [48, 62]. If a title moves from unstreamable to an active platform (e.g., Netflix), it drops an amber badge onto the app icon and surfaces an unobtrusive top banner: *"⭐ Conclave just arrived on your active Max plan"* [42, 46, 70].

---

### Implementation Roadmap: The 3 Active "Next Up" Slots

To respect the project's strict 90-Day Vision constraints (Hard WIP limit = 3 active slots, zero scope creep, \$0/month budget) [3, 62, 86]:

1. **Slot 1 (Web + Mobile Parity):** Implement the `MediaItem` provider diff table in Room DB (MIGRATION_10_11) and mirror Web's `🔔 Now Streaming` arrival banner to the Android **Tonight** screen [42, 46, 62].
2. **Slot 2 (Cold-Start Delight):** Deploy 1-Tap Offline Starter Packs (The Rewatchables 50, IMDb 50, Under-2-Hour Gems) to eliminate the blank-state zero moment for non-Letterboxd friends and family [5, 43, 45].
3. **Slot 3 (Household Friction):** Port the Vite `night-picker` room generation logic into an ephemeral, account-free web controller shareable via a simple 4-letter room code (`AMBR`) and QR code [44, 45].

---

💡 *I could draft the exact Room database migration schema (MIGRATION_10_11) and SQLite queries needed to track provider diffs for the "Now Streaming" alerts.*

## 3. 90-Day Roadmap, Cold-Start Strategy & Monetization Options

### 90-Day Execution Roadmap: StreamWise (Web-Led \\(\rightarrow\\) Mobile-Mirrored)

To fulfill **Pillar 2 (*Customer Zero*)**, StreamWise must execute under strict operating rules: **Web leads validation via a single non-blocking A/B toggle (`abTestVariant`), and proven winners mirror cleanly to the Android Room/Compose codebase** [1-3]. Development is governed by a **hard WIP limit of 3 active slots**, a **\$0/month serverless/local-first architecture**, and the **Weekly 5-Minute Friday Reality Check (*Usage > Commits*)** [2, 4, 5].

```
+----------------------------------------------------------------------------------------------------+
|                                    STREAMWISE 90-DAY OPERATING CYCLE                               |
+----------------------------------------------------------------------------------------------------+
|  Phase 1 (Days 1–30)   | Slot #1: Cold-Start Starter Packs & Activation Overhaul (<60s TTFV)       |
|  Phase 2 (Days 31–60)  | Slot #2: Diff-Based Auto-Check Alerts (Room v11 Provider Snapshots)       |
|  Phase 3 (Days 61–90)  | Slot #3: Ethical Solo-Builder Monetization & Household Room Consensus     |
+----------------------------------------------------------------------------------------------------+
```

---

### Part (a): Solving the Cold-Start Problem for Non-Letterboxd Users in Under 60 Seconds

#### 1. The Core Cold-Start Dilemma
In *The Cold Start Problem*, Andrew Chen defines an **"anti-network effect"** and the dreaded **"Zero"**: the moment a new user opens an app, encounters an empty interface without content or connections, and immediately churns [215, 217, 239–241]. 
Currently, StreamWise requires either a Letterboxd username (which syncs a max 50-item RSS diary) or manual API key configuration [6-8]. When a friend without Letterboxd launches the app, they face a blank screen—creating a severe "Zero" [6, 9, 10]. 

#### 2. The <60-Second Frictionless Flow (UX Architecture)
Following modern mobile onboarding best practices—specifically **value-first mapping**, **reducing cognitive load via progressive disclosure**, and **accelerating Time-to-First-Value (TTFV)** [11-15]—the first-run onboarding wizard (`OnboardingDialog.kt`) is restructured into a 3-step sequence taking under 60 seconds [6]:

```
[ Step 1: Active Streaming Apps ] ──▶ [ Step 2: Instant Taste Pack ] ──▶ [ Step 3: Magic Moment ]
    Select "The Big 5" (10s)             Choose 1 of 4 Bundles (15s)          Tonight Spinner Ready!
   Netflix, Prime, Max, Hulu            "The Rewatchables 50"                1-Tap Direct Launch
```

* **Step 1: 1-Tap Subscription Quick-Select (10 Seconds):**
  * *UX:* Avoid presenting 19 overwhelming provider checkboxes [7, 13, 16]. Display only the 5 most common subscriptions (**Netflix, Prime Video, Max, Hulu, Disney+**) with a collapsible *"+ Add More"* chip [7, 8].
  * *Automation:* Automatically default free ad-supported streamers (**Tubi, Pluto TV, Freevee**) to active (\$0/mo) [17-19].
* **Step 2: Instant Cinephile Starter Packs (15 Seconds):**
  * *UX:* If the user does not tap *"Sync Letterboxd Account"*, immediately present 4 pre-curated, offline **Starter Packs** bundled in `CuratedListCatalog.kt` [9, 20, 21]:
    1. 🍿 **Crowd-Pleasing Rewatchables:** 35 accessible blockbusters from *The Rewatchables Hall of Fame* (*Heat, Die Hard, Point Break*) [20-22].
    2. 🔥 **Recent Heat & Oscar Buzz (2024–2026):** 15 high-signal contemporary titles (*Anora, Conclave, Challengers, Dune: Part Two*) [21, 23].
    3. 🏛️ **Essential Classics:** Top 30 undisputed masterpieces from the *IMDb Top 50 Classics* & *AFI 100* [20, 22].
    4. ⏱️ **Friday Night Under 2 Hours:** 25 fast, tight gems under 110 minutes [23].
  * *Engine:* Tapping a starter pack instantly executes an offline bulk `insertMediaItems()` into Room SQLite / `localStorage`, pre-populating runtime, poster art, and availability in **<200ms** [17, 24].
* **Step 3: The "Magic Moment" Instant Hand-Off (20 Seconds):**
  * *UX:* Eliminate trailing "Setup Complete" screens [25]. Transition directly to the **Tonight** tab, populated with active streaming matches [16].
  * *Result:* The user taps **"🎲 Pick Tonight's Movie"**, sees a high-confidence recommendation available on their active Netflix or Max subscription with runtime and trailer links, and experiences core value in **under 45 seconds total** [14, 16, 26, 27].

---

### Part (b): 3 High-Impact A/B Tests Worth Running First

Following the **Proactive Steering & Continuous A/B Testing Loop**, only **1 active A/B toggle** is deployed at a time on the live Web companion (`streamwise.html`) [2, 3]. Once a winner is picked, it is permanently locked and mirrored to Android [2, 3, 28].

```
+----------------------------------------------------------------------------------------------------+
|                                    LIVE WEB A/B TESTING HARNESS                                    |
|   [ Try Variant B ↔ Keep Variant A ]                                      [ Pick Winner Permanently ] |
+----------------------------------------------------------------------------------------------------+
```

#### Test 1: Onboarding Choice Architecture (Starter Packs vs. Search-First)
* **Hypothesis:** Bypassing account creation and seeding the library via 1-tap "Starter Taste Packs" will increase Day-1 Activation Rate by over 40% compared to asking users to search or import accounts [14, 27, 29].
* **Variant A (Control - Search/Account Gate):** The existing 3-step setup wizard prompting for a Letterboxd username, free TMDB API key link, and full service checklist [6, 8].
* **Variant B (Starter Packs):** A 2-screen progressive disclosure flow: Screen 1 toggles 5 streaming services; Screen 2 provides 4 visual taste pack cards [13, 20, 21].
* **Primary Metric:** **Activation Rate** (percentage of new visitors who add at least one title to their Up Next queue or tap "Pick Tonight's Movie" within their first session) [14, 16, 29].
* **Mobile Mirror Plan:** Once locked, refactor `OnboardingDialog.kt` to replace the manual Letterboxd/API key inputs with the winning Compose starter-pack grid [6, 8, 9].

#### Test 2: Tonight Decision Architecture (Solo Spinner vs. 3-Card Visual Deal)
* **Hypothesis:** Hick’s Law shows that open-ended random spinners create cognitive hesitation [13]. Offering a structured 3-card triage deal (*⭐ Up Next Priority*, *Popular on Your Subscriptions*, and *Under-90-Minutes Fast Pick*) will reduce decision time to under 60 seconds [16, 30, 31].
* **Variant A (Control - Solitary Spinner):** The single **"Pick Tonight's Movie"** random wheel spinner with streaming provider filters [16, 26].
* **Variant B (3-Card Decision Deal):** Tapping "Pick Tonight's Movie" deals 3 distinct, high-probability option cards:
  1. *Priority Pick:* Highest rated starred backlog movie currently streaming [30, 32].
  2. *Binge/Popular Pick:* A trending movie on the user's primary active streamer [33, 34].
  3. *Quick Watch:* A verified gem with a runtime under 100 minutes [23].
* **Primary Metric:** **Selection Velocity** (median time from opening the app to clicking an **▶ Open in [Service]** intent) [16, 29, 35].
* **Mobile Mirror Plan:** Update `HomeScreen.kt` and `HomeStorefrontView.kt` to replace the single spinner card with the 3-card triage layout [16, 31].

#### Test 3: "My Subs" Action Trigger (Detailed Math vs. Plain-English Rotation Action)
* **Hypothesis:** Presenting users with complex cost-per-hour metrics and billing renewal forms increases drop-off [7]. Framing subscription health through plain-English rotation advice with a 1-click calendar reminder will drive higher user action [16, 36, 37].
* **Variant A (Control - Detailed Metrics):** Displays subscription tenure (e.g., "12 months (365 days)"), cost-per-hour equations, and billing renewal date inputs [7].
* **Variant B (Actionable Plain-English Swap):** A clean summary card leading with: *"Keep Netflix (32 unwatched titles) · Safe to Pause Max (0 priority titles left) · Estimated savings: \$16/month"* [16, 38, 39], accompanied by a direct **"Manage Billing ↗"** link and a **"📅 Add Pause Reminder to Calendar (.ics)"** button [16, 37].
* **Primary Metric:** **Action Conversion Rate** (clicks on "Manage Billing ↗" or downloads of `.ics` rotation reminders) [16, 37, 40].
* **Mobile Mirror Plan:** Tuck the detailed metrics drawer behind an expandable chevron in `ServiceDetailBottomSheet.kt` and promote the plain-English rotation banner to the top of `MonthlyRoiContent.kt` [7, 16, 41].

---

### Part (c): Ethical, Indie-Friendly Monetization for a Solo Builder (\$0/Month Constraint)

According to mobile app monetization research, pure advertising models yield low eCPMs and introduce invasive tracking, while aggressive paywalls cause immediate user churn [42-45]. For a solo builder dedicated to maintaining a **\$0/month serverless/local-first architecture** [2], monetization must be lightweight, transparent, and aligned with user savings [46].

```
+----------------------------------------------------------------------------------------------------+
|                               5 ETHICAL INDIE MONETIZATION PILLARS                                 |
+------------------------------------+---------------------------------------------------------------+
| Strategy                           | Technical Execution & Business Model                          |
+------------------------------------+---------------------------------------------------------------+
| 1. "Pro Rotation & Alerts" Tier    | $1.99/mo, $12/yr, or $29 Lifetime Non-Consumable IAP          |
| 2. Web2App Commission Bypass       | Direct Stripe checkout on web saving 15–30% platform fees     |
| 3. High-Value Rotation Calendar    | Client-side generated .ics calendar export files              |
| 4. Ethical Streaming & Gear Deals  | Plain-text affiliate links with full disclosure               |
| 5. Voluntary Micro-Patronage       | "Buy the Builder a Popcorn" Tip Jar in Settings               |
+------------------------------------+---------------------------------------------------------------+
```

#### 1. Freemium "Pro Rotation & Live Alerts" Utility
* **The Philosophy:** The core utility (searching, watchlists, manual logging, local playback links, offline diary) remains **100% free forever** [47-50]. 
* **The Pro Tier (\$1.99/mo, \$12/year, or \$29 Lifetime Non-Consumable):** 
  * In-app purchases account for over 48% of app earnings, with subscriptions yielding 4.6× higher ARPU than ad models [51, 52]. 
  * Gated "Pro" features focus on power automation:
    1. **Diff-Based Background Availability Alerts:** WorkManager scans Room DB daily and pings the user the exact morning a starred movie arrives on their subscriptions [2, 4, 24, 30].
    2. **Multiplayer Household Sync:** Hosting unlimited synchronized room sessions in the Night Picker [23, 53].
    3. **Automated Google Sheets Ledger Cloud Backup:** Automated bi-directional syncing to private Google Drive spreadsheets [54, 55].

#### 2. Alternative Web Billing (Web2App Commission Bypass)
* **The Regulatory Advantage:** Landmark legal rulings (Epic vs. Apple and Google Play 2025/2026 mandates) allow developers to embed direct web checkout links, bypassing traditional 15–30% app store commission cuts [406–408].
* **The Execution:** Using Stripe alongside an in-app SDK (e.g., Adapty or RevenueCat) allows StreamWise to offer an external web-checkout portal [56, 57]:
  * In-app subscription: \$14.99/year.
  * Direct web checkout: **\$9.99/year** (*"Support the indie developer directly and save 33%"*) [57, 58].

#### 3. High-Delight Subscription Rotation Calendar (.ics Export)
* **The Philosophy:** The Subscription Rotation Playbook's golden rule is: *"Cancel immediately upon signing up so you never pay for idle months"* [59].
* **The Value:** In the **My Subs** tab, users who toggle a service to "Active" can tap **"Add Rotation Reminder"** [7, 16]. StreamWise generates a standard `.ics` iCalendar file entirely client-side via JavaScript/Kotlin [1, 37]. The calendar entry sets an alarm 48 hours before billing renewal with the direct cancellation link pre-filled [37, 60]. This saves the household \$500–\$1,000/year [46, 61], creating intense goodwill and high willingness to pay for Pro [46, 62].

#### 4. Transparent Affiliate Links (Curated Physical Media & Streaming Deals)
* **The Philosophy:** Never serve flashing programmatic banner ads, video interstitials, or creepy third-party tracking scripts that harvest personal watch data [44, 63, 64].
* **The Execution:**
  * In movie detail sheets for boutique titles (e.g., *Criterion Channel*, *A24*, or *Arrow Video* releases), provide a clean, un-intrusive link: *"Buy 4K Collector's Edition on Amazon ↗"* using standard Amazon Associates affiliate tags [65].
  * In the **Live Deal Finder** inside Service Details, provide affiliate referral links to legitimate promotions (e.g., Black Friday streaming bundles or discounted annual passes) [7, 66].
  * *Ethical Guardrail:* Display a clear label: *"StreamWise earns a small commission on purchases through these links, supporting serverless development at zero extra cost to you"* [66, 67].

#### 5. "Buy the Builder a Popcorn" Tip Jar
* **The Philosophy:** Independent cinephiles love supporting solo craft tools [68, 69].
* **The Execution:** Under `Settings → About & Mission`, introduce a voluntary Tip Jar:
  * 🍿 *Small Popcorn (\$3)* · 🎟️ *Movie Ticket (\$10)* · 📽️ *35mm Film Reel (\$25)* [69, 70].
  * Handled via a one-time non-consumable Google Play IAP or a direct Stripe/Ko-fi link [57, 70]. Tipping permanently unlocks an aesthetic gold app icon or a "Founding Patron" badge on their profile [71, 72].

---

### Phase-by-Phase 90-Day Execution Calendar

```
+----------------------------------------------------------------------------------------------------+
|  Phase / Sprint      | Core Focus & Deliverables                 | 1 Active A/B Toggle             |
+----------------------+-------------------------------------------+---------------------------------+
| Month 1 (Days 1–30)  | Cold-Start Starter Packs & Activation     | Onboarding: Starter Packs vs.   |
|                      | - Embed 4 offline CuratedList packs       | Manual Search Input             |
|                      | - Default Tubi/Pluto $0/mo streamers      |                                 |
|                      | - Sub-60-second time-to-first-value       |                                 |
+----------------------+-------------------------------------------+---------------------------------+
| Month 2 (Days 31–60) | Diff-Based Alerts & Parity (Slot #3)      | Tonight CTA: Solo Spinner vs.   |
|                      | - Migrate Room to v11 (provider diffs)    | 3-Card Decision Deal            |
|                      | - WorkManager background check            |                                 |
|                      | - Banner & bell arrival notifications     |                                 |
+----------------------+-------------------------------------------+---------------------------------+
| Month 3 (Days 61–90) | Monetization & Living Room Consensus      | My Subs: Detailed Math vs.      |
|                      | - Stripe Web2App + Pro IAP integration    | Plain-English Swap + .ics       |
|                      | - P2P Night Picker room code controller   |                                 |
|                      | - Client-side .ics calendar rotation file |                                 |
+----------------------+-------------------------------------------+---------------------------------+
```

Every Friday afternoon, run the **5-Minute Reality Check** [5]: *Did StreamWise pick a movie for someone this week without confusion, and could you hand it to a friend without apologizing for anything broken?* [5, 28]

---

💡 *I could draft the exact JavaScript implementation for the client-side `.ics` rotation calendar generator so you can test it directly on the Web companion.*
