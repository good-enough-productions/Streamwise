# StreamWise — Dedicated Project Workspace

> **Flagship Public Product (Pillar 2 of 2 · Customer Zero)**
> Subscription rotation optimizer, movie-night picker, and streaming availability alert companion.

## Why This Folder Exists
This workspace consolidates the **newest** StreamWise code (previously split across `master-hub/apps/streamwise` at v2.4.0, `dannyschmidgall.com/streamwise.html` updated Dec 2, 2026, and the older standalone GitHub repo `good-enough-productions/Streamwise` which was behind at v1.7.0).

## Folder Structure
- `web/` — Live Web App (`streamwise.html`), Web TV mode, Night Picker HTML, and assets (**leads fast validation & A/B testing**).
- `mobile/` — Android Kotlin / Jetpack Compose app (`v2.4.0`, mirrors proven Web winners).
- `extension/` — Chrome Companion Extension (*thin/frozen until Web + Mobile are rock-solid*).
- `night-picker/` — Standalone Vite/TypeScript Night Picker prototype (Nov 30).
- `scripts/` — Data & catalog sync scripts (TMDB providers, Cinema DNA, Letterboxd reconciliation).
- `docs/` — 90-Day Vision, Changelog, Developer Guide.
- `gn-research/` — Gemini Notebook (NotebookLM) audit, market research, and roadmap reports.

## Current Core Focus (Next 90 Days)
1. **Web + Mobile Core Pair**: Validate fast on Web with 1 active A/B toggle, mirror proven winners to Mobile.
2. **Diff-Based Auto-Check Streaming Alerts**: Quietly detect newly arrived titles on open.
3. **Friend-Ready Polish & Cold-Start**: Make StreamWise magical on Day 1 even for users without Letterboxd.
