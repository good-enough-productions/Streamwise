# 90-Day Vision & Focus Operating Plan (Personal OS × StreamWise)

> **Plain-English Rule:** Only **2 Active Pillars** exist for the next 90 days. Nothing gets built unless it holds one of the **3 active "Next Up" slots**. Every other great thought goes straight into the **Safe Parking Lot** so it is never lost—and never causes accidental scope creep.

---

## Pillar 1 — Personal Daily-Driver OS (`Olivia + NightMind` · Many Thin Doors, One Room)

* **90-Day Outcome:** I capture a thought, question, or concern from whichever door is closest to my thumb (**Olivia** phone app, Quick Capture share sheet, `apps.dannyschmidgall.com`, Telegram, or **NightMind**)—every single door funnels into **one unified room (`Olivia + NightMind`)**, where LLMs and scripts visibly work on it in the background and **Olivia** follows up proactively and reactively inside the same note thread.
* **Architecture Rule ("Many Thin Doors, One Room"):**
  * Keep existing capture doors as **dumb, zero-maintenance chutes** wired into **one canonical NightMind/Olivia thread store**—never build competing inboxes or redesign secondary capture UIs.
* **Works Today (Verified):**
  * Stripped-down 2-pillar front door + collapsible **Frozen Archive** on `apps.dannyschmidgall.com`
  * Code-enforced **2-Pillar Loophole Lock** (`scripts/focus_charter_guard.py` + `nightmind_server.py`)
  * Working NightMind cards, **Work Folders** (Jupyter cells + checklists), and clean Olivia chat without password-autofill popups
* **Explicitly NOT Doing for 90 Days:**
  * No new capture apps, agent org-chart dashboards, or extra "team/staff" UI surfaces (keep scripts/LLMs invisible plumbing behind one unified Olivia voice)
  * No *"create something to impress me"* or *"exhaust remaining free API/Copilot quota"* sprints
  * No automation targeting the ~138 frozen repos/apps

---

## Pillar 2 — StreamWise (`Web + Mobile Core · Customer Zero`)

* **90-Day Outcome:** A rock-solid, zero-excuse **StreamWise Web + Mobile** experience that I can hand to friends or family without apologizing for anything broken—and that serves as **Customer Zero** proving the Personal OS note-to-action loop ships real software.
* **Surface Sequence:**
  * **Core Pair (Next 90 Days):** **Web + Mobile** — Web leads and validates ideas quickly via live A/B toggles; proven winners mirror cleanly to Mobile so we don't code guesses twice.
  * **Thin Companions (After Core Pair Is Established):** **Chrome Extension** (1 job: 1-click capture while browsing) and **Android TV** (1 job: simple couch picker). Both stay intentionally lightweight.
* **Works Today (Verified):**
  * StreamWise Web: Tonight Picker, Watchlist, Cinema DNA, My Subs swap guide, playable podcast pills
  * **v1 Streaming Availability Alerts** (`🔔 Now Streaming` banner, per-movie Bell toggles, `All Watchlist` vs `Starred Only` scope, safe apostrophe/XSS handling, and `$0/mo` TMDB Watch Providers checker with cache-safe fallback)
* **Explicitly NOT Doing for 90 Days:**
  * No premature complexity on Chrome Extension or Android TV until Web + Mobile are rock-solid
  * No paid backend APIs (`$0/mo` serverless/homelab constraint stays locked)

---

## Proactive Steering & Continuous A/B Testing Loop

Instead of waiting passively for Danny to hit a bug and submit feedback, we run a **proactive, zero-nag feedback & A/B loop**:
* **Live In-App A/B Toggles (Hard Cap: 1 Active Experiment per Pillar):** On login, surface a tiny non-blocking **`Try Variant B ↔ Keep Variant A`** toggle with a 1-tap **`Pick Winner`** button that permanently locks the winner and retires the toggle.
* **Appropriate-Moment Proactive Prompts:** Use **Olivia Chat** and **quiet-hours-safe Telegram** (`scripts/telegram_gate.py`—never during Maezie family windows!) for 1-question follow-ups after real usage sessions. *(Skip intrusive browser-close/exit popups—browsers block them and they feel spammy.)*
* **Driven by Reality:** Experiments come from research, past conversations, usage telemetry, and trial-and-error—never random busywork.

---

## The 3 Active "Next Up" Slots (Hard WIP Limit = 3)

Nothing enters active coding unless it holds one of these 3 slots. When one ships and is verified, move it to **Works Today** and promote exactly one card from the Parking Lot.

1. **`[Personal OS]` Visible Background Status + Live Olivia Follow-Ups + First A/B Toggle:** Clear `Queued → Working → Waiting on you` state indicators, real Olivia thread replies inside NightMind, and our lightweight **1-tap A/B Winner toggle** harness.
2. **`[Personal OS]` "Many Doors → One Room" Rewiring:** Route all existing capture doors (Olivia app, Quick Capture, portal bar, Telegram) cleanly into **one unified NightMind/Olivia thread store** so nothing scatters.
3. **`[StreamWise]` Diff-Based Auto-Check Movie Alerts + Web-to-Mobile Parity Plan:** Upgrade v1 alerts to diff previously seen providers, quietly auto-check on open, and badge **only newly arrived** movies—then mirror proven Web wins to StreamWise Mobile.

---

## Safe Parking Lot — Open Product Questions & Horizon (Zero Scope Creep)

Voicing a concern or spark here keeps it alive beyond a single chat—without derailing the 3 active slots above:

* **Cold-Start / Non-Letterboxd Users (StreamWise):** *How do we make StreamWise feel magical on Day 1 for friends who don't use Letterboxd—or whose Watched history is sparse?*
* **Movie Podcast Problem Sparks (StreamWise):** *Recurring annoyances and film-discovery ideas raised on movie podcasts that StreamWise could naturally solve once Web + Mobile are rock-solid.*
* **Thin Companion Surfaces (Post-Core):** Lightweight Chrome Extension (1-click capture) and Living Room Android TV (simple couch picker).
* **90-Day Deep Freeze (~138 repos / ~20 archived portal tools):** Preserved safely in the Archive drawer—untouched unless an active pillar is explicitly paused ("One In, One Out").

---

## Weekly 5-Minute Friday Reality Check (Usage > Commits)

Ignore commit counts. Every Friday, ask only two questions:
1. **Personal OS:** *How many real notes/concerns landed in One Room this week and got a genuinely useful Olivia follow-up (or A/B winner locked)?*
2. **StreamWise:** *Did StreamWise actually help pick a movie this week—and what single rough edge would stop me from texting it to a friend?*

*(Visual companion lives live in NightMind on board **`90-Day Roadmap: Personal OS × StreamWise`**.)*
