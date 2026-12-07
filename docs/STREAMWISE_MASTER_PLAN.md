# StreamWise Master Plan & "Proud to Share / Sell" Spec (v2.6.0)

> **Pillar 2 of 2 · Flagship Public Product & Customer Zero**  
> **Mission:** Maximize watch hours. Minimize streaming costs. Help anyone pick tonight's movie in under 60 seconds and cut idle streaming subscriptions in half — on a permanent `$0.00/month` architecture.

---

## 1. M&A Component Budget Declaration (Good Enough Productions Standard)

- **Organ Bank Primitives Reused:**
  1. `ServiceValueCalculator` (`calculateRotationPlan`) — unified queue-depth & monthly savings math across Web & Android.
  2. `ActorAgeCalculator` — exact filming age-at-release calculation (`CastMemberWithAge`).
  3. `PodcastEpisodeCatalog` — offline lookup across 2,500+ episodes (*The Rewatchables*, *The Big Picture*, *Blank Check*, *Unspooled*, *What Went Wrong*, *HDTGM*).
  4. Room v11 Diff Alerts (`AvailabilitySyncWorker`) — `previousProviderIds` / `newlyArrivedAt` arrival detection.
  5. `templates/feedback-fab.js` + `scripts/public_privacy_gate.py` — Shadow-DOM Build Steward feedback & strict Visitor Mode privacy firewall.
- **New Component #1 (To Learn):** **3-Tier Zero-Dead-End Search & Filmography Completion Engine** — Queries TMDB when keyed, homelab `/movie-api/` on Back Office (`apps.dannyschmidgall.com`), and offline catalog + CORS-safe Apple iTunes / Wikipedia REST APIs in public Visitor Mode, while caching `Watched X of Y (Z%)` director/actor body-of-work completion.
- **New Component #2 (To Learn):** **Dual-Variant Decision & Indie Storefront Switcher (+ Client-Side `.ics` Calendar Generator)** — Lets Danny live-compare both Tonight picking UX versions and both Share/Sell monetization models side-by-side and lock a winner in 1 tap.

---

## 2. Positioning & Landscape Radar (Why StreamWise Wins)

| Competitor | Primary Job | Where They Win | StreamWise's Strategic Wedge |
| :--- | :--- | :--- | :--- |
| [JustWatch](https://www.justwatch.com) | Global streaming availability search | 4,500+ providers, 140 countries | Ad-free, zero Pro upsells, **subscription rotation savings math + `.ics` pause reminders** |
| [Letterboxd](https://letterboxd.com) | Cinephile social network & diary | Reviews, social graph, cultural capital | **Instant Tonight decision engine**, active sub filtering, free CSV/ZIP + RSS import without Pro paywall |
| [Trakt](https://trakt.tv) | Automated media scrobbling | Plex/Jellyfin/Kodi scrobbling | **$0/mo client-first privacy**, 2-player couch voting, podcast companion episodes |
| [Reelgood](https://www.reelgood.com) | US streaming aggregator & roulette | Broad US/UK catalog | **Cold-start Starter Packs (<30s TTFV)**, Cast Age-at-Release, and active sub ROI tracking |

---

## 3. Explicit Scope Ceiling ("Where We Stop")

1. **Core Surface Pair:** **Web (`web/streamwise.html` → `dannyschmidgall.com/streamwise.html`) + Android Mobile (`mobile/`, v2.6.0)**.
2. **Thin Companions Stay Thin:**
   - **Browser Couch Mode (`streamwise-tv.html`):** Zero-install 10-foot cinema wall for Smart TV / Fire Stick Silk browsers.
   - **Native Android TV / Fire TV Mode (same APK on TV):** Leanback D-pad picker that launches directly inside installed Netflix, Max, Prime, Hulu, Disney+, or Tubi apps.
   - **Chrome Companion Extension (`extension/`):** Frozen lightweight lens for 1-click Send-to-TV & IMDb/Letterboxd/Reddit/Spotify badges until Web + Mobile are rock-solid.
3. **Permanent `$0.00/Month` Hosting Ceiling:** 100% static/client-side persistence (`localStorage` / Room SQLite), static JSON catalogs, client-side `.ics` & share-card generation, optional homelab `/movie-api/` on Back Office, and zero-key public search fallbacks on `dannyschmidgall.com`.

---

## 4. Dual-Built Strategic Forks (Test Live, Lock Winners Later)

Rather than blocking on upfront product decisions, **v2.6.0 ships BOTH versions live** on Web and Android with a non-blocking 1-tap switcher and `✓ Lock Winner` control:

### Fork 1 — Tonight Picker Flow (`sw_ab_tonight_mode_v1`)
- **Variant A (`🎲 Classic Spin`):** 1-tap randomizer + mood/vibe filter chips (`🎙️ Podcasts`, `⏱️ Under 100m`, `🔥 High Rated`, `⭐ Up Next`) + **Pick Tonight's Movie** CTA.
- **Variant B (`🃏 3-Card Deal + 👥 Couch Vote`):**
  - Deals **3 distinct curated cards** side-by-side from active subscriptions (*⭐ Top Priority*, *🎙️ Podcast Essential*, *⚡ Tight Weeknight Watch*) with 1-tap `▶ Watch`, `🎂 Details`, and `🔄 Redeal 3`.
  - Includes a **👥 2-Player Pass-the-Phone Couch Vote** (5-card 👍/👎 round for Player 1 → Player 2 → instant Mutual Matches + tie-breaker).
- *Winner Criterion:* Which flow gets you from opening the app to hitting Play in under 60 seconds with the least friction?

### Fork 2 — Share & Sell Storefront Model (`sw_ab_monetization_v1`)
- **Model A (`🎁 Open Indie + Popcorn Tip Jar`):** 100% free core forever + voluntary Patron support tiers (*🍿 Small Popcorn $5*, *🎟️ Double Feature $15*, *📽️ Founding Patron $35*) + transparent physical-media/Criterion affiliate disclosure.
- **Model B (`💎 StreamWise Plus — $12/yr or $29 Lifetime`, Direct Web2App):** Core utility free forever (Watchlist, Picker, Starter Packs, Local Diary), while Plus highlights power automation (*Now Streaming Diff Alerts, 12-Month `.ics` Rotation Calendar, Unlimited Couple's Couch Votes, Cloud Sheet Sync*) + a live `🔓 Preview Plus Unlocked` toggle.
- *Winner Criterion:* Which positioning feels most natural and honest when texting `dannyschmidgall.com/streamwise.html` to friends or sharing publicly?

---

## 5. "Proud to Share / Sell" Readiness Checklist

- [x] **Zero XSS / Apostrophe Crashes:** All 38 inline JS string-escaping sites replaced with safe `jsArg()` / delegated handlers (`#344`).
- [x] **Zero-Dead-End Search:** 3-Tier Search (Local Index → TMDB → Homelab `/movie-api/` → CORS-safe iTunes/Wikipedia fallback) guarantees results even without an API key (`#30`).
- [x] **Deep-Clickable Stats & Filmographies:** Every director and actor in Stats/Cinema DNA opens their complete filmography with `Watched X of Y (Z%)` completion + `🎂 Age at Release` (`#26`).
- [x] **Reliable Cast & Age on Mobile Explore:** `LaunchedEffect` keyed on `(id, tmdbId, title)` + smart title/TV matching + retry CTA (`#27`).
- [x] **Clear TV vs. Couch Mode Explanation:** Inline plain-English breakdown separating Phone App, Browser Couch Mode, and Native TV APK (`#29`).
- [x] **1-Click `.ics` Rotation Pause Reminders + Shareable Savings Card:** Client-side iCalendar download (`Blob`) on Web & `CalendarContract` intent on Android.
- [x] **Two-Zone Privacy Gate + Visual Critic + Wireless ADB Verified:** Public Visitor Mode verified with 0 personal records; Pixel 7 Pro APK installed and crash-free.
