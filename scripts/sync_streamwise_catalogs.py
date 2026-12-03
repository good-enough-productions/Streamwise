#!/usr/bin/env python3
"""
scripts/sync_streamwise_catalogs.py

1. Ensures IMDb Top 50 Classics and Sight & Sound Top 50 have exactly 50 real classics.
2. Generates true 1:1 Movie-Per-Episode podcast lists from
   apps/streamwise/app/src/main/assets/podcast_catalog.json for:
     - The Rewatchables
     - Unspooled
     - What Went Wrong
     - How Did This Get Made?
   strictly filtering out format-breaking episodes (Last Looks, Minisodes,
   Mailbags, Drafts, Interviews, Holiday Specials, Top 10s, etc.).
3. Labels curated/mentioned podcast playlists clearly as Spin-Off / Curated lists.
4. Syncs dannyschmidgall.com/assets/streamwise_seed.json and apps/streamwise/assets/streamwise_seed.json.
"""

import json
import re
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
SEED_PATH = REPO / "dannyschmidgall.com" / "assets" / "streamwise_seed.json"
APP_SEED_PATH = REPO / "apps" / "streamwise" / "assets" / "streamwise_seed.json"
PODCAST_CATALOG_PATH = REPO / "apps" / "streamwise" / "app" / "src" / "main" / "assets" / "podcast_catalog.json"

IMDB_EXTRA_10 = [
    {"title": "The Lord of the Rings: The Two Towers", "year": 2002, "rank": 41, "note": "Peter Jackson"},
    {"title": "The Usual Suspects", "year": 1995, "rank": 42, "note": "Bryan Singer"},
    {"title": "American History X", "year": 1998, "rank": 43, "note": "Tony Kaye"},
    {"title": "Casablanca", "year": 1942, "rank": 44, "note": "Michael Curtiz"},
    {"title": "Rear Window", "year": 1954, "rank": 45, "note": "Alfred Hitchcock"},
    {"title": "Cinema Paradiso", "year": 1988, "rank": 46, "note": "Giuseppe Tornatore"},
    {"title": "Modern Times", "year": 1936, "rank": 47, "note": "Charlie Chaplin"},
    {"title": "Apocalypse Now", "year": 1979, "rank": 48, "note": "Francis Ford Coppola"},
    {"title": "Raiders of the Lost Ark", "year": 1981, "rank": 49, "note": "Steven Spielberg"},
    {"title": "Django Unchained", "year": 2012, "rank": 50, "note": "Quentin Tarantino"},
]

SIGHT_SOUND_EXTRA_5 = [
    {"title": "The 400 Blows", "year": 1959, "rank": 46, "note": "François Truffaut"},
    {"title": "Raging Bull", "year": 1980, "rank": 47, "note": "Martin Scorsese"},
    {"title": "PlayTime", "year": 1967, "rank": 48, "note": "Jacques Tati"},
    {"title": "La Jetée", "year": 1962, "rank": 49, "note": "Chris Marker"},
    {"title": "Mirror", "year": 1975, "rank": 50, "note": "Andrei Tarkovsky"},
    {"title": "Andrei Rublev", "year": 1966, "rank": 50, "note": "Andrei Tarkovsky"},
    {"title": "L'Atalante", "year": 1934, "rank": 50, "note": "Jean Vigo"},
    {"title": "Shoah", "year": 1985, "rank": 50, "note": "Claude Lanzmann"},
]

# Episodes that break the 1:1 movie-per-episode format
NON_MOVIE_EPISODE_RE = re.compile(
    r"(?i)"
    r"(\blast looks\b|\bminisode\b|\bmini[- ]?episode\b|\bmailbag\b|\bholiday party\b"
    r"|\bmovie draft\b|\bthe draft\b|\bbest of\b|\btop \d+\b|\bworst of\b|\bbonus\b"
    r"|\btrailer\b|\bannouncement\b|\blive q&a\b|\bq&a\b|\byear in review\b"
    r"|\bcheck[- ]?in\b|\bupdate\b|\bpreview\b|\bawards\b|\bhall of fame\b"
    r"|\brankings?\b|\bsight\s*&\s*sound\b|\bafi\s*100\b|\bseason \d+\b"
    r"|\bcouples therapy\b|\bdysfunctional duos\b|\bintroducing\b|\bpatreon\b"
    r"|\bepisode \d+ special\b|\bspecial episode\b|\bfeed drop\b|\bunlock(ed)?\b"
    r"|\bmatinee\b|\bfan mail\b|\bstate of\b|\bsummer movie\b|\boscar(s)?\b"
    r"|\broundup\b|\bwrapped\b|\brecap\b|\bcoming soon\b|\bteaser\b|\bwhat we watched\b)"
)

BLOCKED_FILM_TITLES = {
    "therewatchables",
    "rewatchables",
    "thebigpicture",
    "unspooled",
    "whatwentwrong",
    "howdidthisgetmade",
    "hdtgm",
    "blankcheck",
}

ONE_TO_ONE_PODCASTS = [
    {
        "id": "the_rewatchables_episodes",
        "podcast_name": "The Rewatchables",
        "title": "The Rewatchables — Every Episode (1:1)",
        "subtitle": "1:1 Movie-per-episode archive · Main feature episodes only",
        "iconEmoji": "🍿",
        "sourceCredit": "The Rewatchables · 1:1 Episode Feed",
        "description": "Every single-movie feature episode of The Rewatchables in 1:1 episode order (format-breaking specials, mailbags, and drafts excluded).",
    },
    {
        "id": "unspooled_episodes",
        "podcast_name": "Unspooled",
        "title": "Unspooled — Every Episode (1:1)",
        "subtitle": "1:1 Movie-per-episode archive · Main feature episodes only",
        "iconEmoji": "📽️",
        "sourceCredit": "Unspooled · 1:1 Episode Feed",
        "description": "Every movie-per-episode breakdown from Paul Scheer & Amy Nicholson (excluding interviews, minisodes, and non-movie specials).",
    },
    {
        "id": "what_went_wrong_episodes",
        "podcast_name": "What Went Wrong",
        "title": "What Went Wrong — Every Episode (1:1)",
        "subtitle": "1:1 Movie-per-episode archive · Main feature episodes only",
        "iconEmoji": "💥",
        "sourceCredit": "What Went Wrong · 1:1 Episode Feed",
        "description": "Every chaotic production deep-dive from Lizzie & Chris, mapped 1:1 to each featured film (non-movie specials excluded).",
    },
    {
        "id": "hdtgm_episodes",
        "podcast_name": "How Did This Get Made?",
        "title": "How Did This Get Made? — Every Episode (1:1)",
        "subtitle": "1:1 Movie-per-episode archive · Main feature episodes only",
        "iconEmoji": "🎙️",
        "sourceCredit": "How Did This Get Made? · 1:1 Episode Feed",
        "description": "Every main movie episode of HDTGM in 1:1 order (excluding Last Looks, Minisodes, and non-movie bonus episodes).",
    },
]


def clean_film_title(raw: str) -> str:
    t = str(raw or "").strip()
    t = t.strip("‘’'\"“”")
    # Strip trailing episode markers like "Part 1", "LIVE!", "(Re-Heat)", "(with ...)"
    t = re.sub(r"\s*\((?:live|part\s*\d+|with\s+[^)]+|re-?\w+)\)\s*$", "", t, flags=re.I)
    t = re.sub(r"\s*[-–:]\s*(?:part\s*\d+|live!?\s*$|re-?\w+\s*$)", "", t, flags=re.I)
    t = re.sub(r"\s+", " ", t).strip()
    return t


def norm_key(title: str) -> str:
    return re.sub(r"[^a-z0-9]", "", title.lower())


def extract_year_from_title(ep_title: str, film: str):
    m = re.search(r"\b(19\d{2}|20[0-2]\d)\b", f"{film} {ep_title}")
    if m:
        yr = int(m.group(1))
        if 1915 <= yr <= 2026:
            return yr
    return None


def build_1to1_items(catalog: list, podcast_name: str, known_years: dict) -> list:
    eps = [e for e in catalog if str(e.get("podcast_name", "")).strip().lower() == podcast_name.lower()]
    # Sort newest episode first by air_date so recent episodes sit at top
    eps.sort(key=lambda e: str(e.get("air_date", "")), reverse=True)

    seen = set()
    items = []
    for ep in eps:
        fmt = str(ep.get("format", "")).strip().lower()
        if fmt and fmt not in ("feature film", "movie", "film"):
            continue
        ep_title = str(ep.get("episode_title", "")).strip()
        raw_film = str(ep.get("film_discussed", "")).strip()
        if not raw_film or len(raw_film) < 2 or len(raw_film) > 85:
            continue
        if NON_MOVIE_EPISODE_RE.search(ep_title) or NON_MOVIE_EPISODE_RE.search(raw_film):
            continue
        # Skip multi-movie mashups like "Movie A & Movie B" unless it's a real title containing &
        if " / " in raw_film or " vs. " in raw_film.lower() and "kramer" not in raw_film.lower() and "scott" not in raw_film.lower() and "ford" not in raw_film.lower() and "alien" not in raw_film.lower() and "freddy" not in raw_film.lower() and "batman" not in raw_film.lower() and "godzilla" not in raw_film.lower() and "tucker" not in raw_film.lower():
            continue
        if " & " in raw_film and len(raw_film) > 34 and not any(
            ok in raw_film.lower() for ok in ("fast & furious", "pride & prejudice", "sense & sensibility", "hobbs & shaw", "romeo & juliet", "beauty & the beast", "thelma & louise", "butch cassidy", "dungeons & dragons", "willy", "dumb & dumber", "harold & kumar", "bill & ted", "turner & hooch", "tango & cash", "stuber", "starsky & hutch", "mr. & mrs.")
        ):
            continue

        title = clean_film_title(raw_film)
        k = norm_key(title)
        if not k or k in seen or k in BLOCKED_FILM_TITLES or any(b in k for b in ("rewatchables", "unspooled", "howdidthisgetmade", "whatwentwrong", "bigpicture")):
            continue
        seen.add(k)

        air_date = str(ep.get("air_date", "")).strip()
        yr = known_years.get(k) or extract_year_from_title(ep_title, raw_film)
        note_parts = []
        if air_date:
            note_parts.append(f"Ep: {air_date}")
        if ep_title and ep_title.lower() != title.lower():
            short_ep = ep_title if len(ep_title) <= 78 else ep_title[:75] + "…"
            note_parts.append(short_ep)

        items.append({
            "title": title,
            "year": yr,
            "rank": len(items) + 1,
            "note": " · ".join(note_parts) if note_parts else f"{podcast_name} Episode",
        })
    return items


def main():
    seed = json.loads(SEED_PATH.read_text(encoding="utf-8"))
    catalog = json.loads(PODCAST_CATALOG_PATH.read_text(encoding="utf-8"))

    # Build lookup of known release years from watched + watchlist + existing playlists
    known_years = {}
    for bucket in (seed.get("watched", []), seed.get("watchlist", [])):
        for it in bucket:
            if it.get("title") and it.get("year"):
                known_years[norm_key(it["title"])] = int(it["year"])
    for pl in seed.get("playlists", []):
        for it in pl.get("items", []):
            if it.get("title") and it.get("year"):
                known_years.setdefault(norm_key(it["title"]), int(it["year"]))

    playlists = seed.get("playlists", [])

    # 1. Fix IMDb Top 50 Classics (40 -> 50) and Sight & Sound (45 -> 50)
    for pl in playlists:
        if pl["id"] == "imdb_top_50":
            existing_keys = {norm_key(it["title"]) for it in pl["items"]}
            for extra in IMDB_EXTRA_10:
                if norm_key(extra["title"]) not in existing_keys and len(pl["items"]) < 50:
                    pl["items"].append(dict(extra))
                    existing_keys.add(norm_key(extra["title"]))
            for idx, it in enumerate(pl["items"], 1):
                it["rank"] = idx
            print(f"[+] IMDb Top 50 Classics -> {len(pl['items'])} items")
        elif pl["id"] == "sight_sound_50":
            existing_keys = {norm_key(it["title"]) for it in pl["items"]}
            for extra in SIGHT_SOUND_EXTRA_5:
                if norm_key(extra["title"]) not in existing_keys and len(pl["items"]) < 50:
                    pl["items"].append(dict(extra))
                    existing_keys.add(norm_key(extra["title"]))
            for idx, it in enumerate(pl["items"], 1):
                it["rank"] = idx
            print(f"[+] Sight & Sound Top 50 -> {len(pl['items'])} items")

    # 2. Relabel existing curated/mentioned podcast lists as Spin-Off / Curated
    spinoff_meta = {
        "the_rewatchables": ("The Rewatchables — Hall of Fame & Spin-Offs", "Curated favorites & movies mentioned on-air (Spin-Off List)"),
        "the_big_picture": ("The Big Picture — Essentials & Mentioned Picks", "Hall of Fame, drafts & movies mentioned during discussions (Spin-Off List)"),
        "blank_check": ("Blank Check — Director Highlights & Spin-Offs", "Essential miniseries peaks & discussed recommendations (Spin-Off List)"),
        "unspooled_hdtgm": ("Unspooled & HDTGM — Cult Spin-Off Picks", "Hand-picked cult highlights & side-mentions (Spin-Off List)"),
    }
    for pl in playlists:
        if pl["id"] in spinoff_meta:
            pl["title"], pl["subtitle"] = spinoff_meta[pl["id"]]
            pl["listType"] = "SPINOFF"

    # 3. Remove any old generated 1:1 lists before inserting fresh ones
    gen_ids = {cfg["id"] for cfg in ONE_TO_ONE_PODCASTS}
    playlists = [p for p in playlists if p["id"] not in gen_ids]

    generated = []
    for cfg in ONE_TO_ONE_PODCASTS:
        items = build_1to1_items(catalog, cfg["podcast_name"], known_years)
        generated.append({
            "id": cfg["id"],
            "title": cfg["title"],
            "subtitle": f"{len(items)} main episodes · {cfg['subtitle']}",
            "category": "PODCASTS",
            "listType": "EPISODES_1TO1",
            "iconEmoji": cfg["iconEmoji"],
            "sourceCredit": cfg["sourceCredit"],
            "description": cfg["description"],
            "isCustom": False,
            "items": items,
        })
        print(f"[+] Built 1:1 episode list: {cfg['title']} ({len(items)} episodes)")

    # Place 1:1 podcast episode lists prominently before spin-offs
    first_pod_idx = next((i for i, p in enumerate(playlists) if p.get("category") == "PODCASTS"), len(playlists))
    playlists[first_pod_idx:first_pod_idx] = generated
    seed["playlists"] = playlists

    out_text = json.dumps(seed, indent=2, ensure_ascii=False)
    SEED_PATH.write_text(out_text, encoding="utf-8")
    if APP_SEED_PATH.parent.exists():
        APP_SEED_PATH.write_text(out_text, encoding="utf-8")
    print(f"[SUCCESS] Wrote {len(playlists)} total playlists to {SEED_PATH.name}")


if __name__ == "__main__":
    main()
