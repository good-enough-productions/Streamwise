# Project Rules — StreamWise

## Mission & Scope
- **Core Pair (Next 90 Days)**: **Web (`web/`) + Mobile (`mobile/`)** only. Web validates ideas quickly via live A/B toggles; proven winners mirror cleanly to Mobile.
- **Thin Companions (Frozen for Now)**: `extension/` (Chrome Extension) and Android TV stay lightweight/frozen until Web + Mobile are rock-solid.
- **Cost Constraint**: Strictly `$0/month` serverless / local-first architecture (TMDB free API, GitHub Pages / Firebase Hosting free tier, Room/localStorage).
- **Consumer-Clean UI**: Plain English only — no Agile jargon, no internal hub links, no exposed API key walls on first launch. Tuck developer settings behind hidden Developer Mode.
- **One Active A/B Toggle**: At most 1 live non-blocking A/B experiment at a time with 1-tap `Pick Winner`.
- **Verification**: Always verify Web layout/JS errors and Android `./gradlew assembleDebug` before handoff.
