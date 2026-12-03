# StreamWise Companion — Chrome Extension (Manifest V3)

Your personal movie radar on any webpage: instant lookup against your **watched history**, **watchlist / Up Next**, **14 curated lists**, **2,500+ podcast episodes**, and **Active vs. Paused streaming subscriptions** — plus **Actor Age at Release** (absorbed & upgraded from `apps/actor-age`), **Reddit/Article Page Scanner**, **Podcast "Safe to Listen?" badges**, **Streaming Anti-Scroll pill**, and **📺 Send to TV** via your local Home Assistant bridge (`127.0.0.1:8787`).

## Install in 15 Seconds (Chrome / Edge / Brave)
1. Open `chrome://extensions` in your browser.
2. Enable **Developer mode** (top-right toggle).
3. Click **Load unpacked** and select:
   `c:\Users\dschm\.gemini\antigravity\scratch\master-hub\apps\streamwise-extension`
4. Pin **StreamWise Companion** to your toolbar and click it to open the Side Panel!

## Repackage & Test
Run `python scripts/pack_streamwise_ext.py` (or double-click `ext-streamwise.bat`) to sync fresh seed/podcast data, run all Node unit tests, and rebuild `dannyschmidgall.com/assets/streamwise-companion-ext.zip`.
