#!/usr/bin/env python3
"""
scripts/build_streamwise_cinema_dna.py
======================================
$0/mo Local Enrichment & Cross-Graph Indexer for StreamWise:
1. Hydrates watched + watchlist films in streamwise_seed.json via TMDB API v3
   (cached permanently in .agents/tmdb_film_cache.json).
2. Cross-links apps/streamwise/app/src/main/assets/podcast_catalog.json into a fast lookup.
3. Builds taste_circle.json using stable film identity matching (tmdbId -> imdbId ->
   title+year -> unambiguous title fallback), strict preference separation
   (watched vs rated vs explicitly liked), sample-size-aware confidence scoring,
   and dataset fingerprinting for cache invalidation.
"""

from __future__ import annotations

import argparse
import hashlib
import html as html_lib
import json
import math
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")

REPO_ROOT = Path(__file__).resolve().parent.parent
SEED_PATH = REPO_ROOT / "dannyschmidgall.com" / "assets" / "streamwise_seed.json"
APP_SEED_PATH = REPO_ROOT / "apps" / "streamwise" / "assets" / "streamwise_seed.json"
PODCAST_CATALOG_PATH = REPO_ROOT / "apps" / "streamwise" / "app" / "src" / "main" / "assets" / "podcast_catalog.json"
DNA_OUT_PATH = REPO_ROOT / "dannyschmidgall.com" / "assets" / "streamwise_cinema_dna.json"
TASTE_OUT_PATH = REPO_ROOT / "dannyschmidgall.com" / "assets" / "taste_circle.json"
CACHE_PATH = REPO_ROOT / ".agents" / "tmdb_film_cache.json"
RSS_CACHE_PATH = REPO_ROOT / ".agents" / "letterboxd_rss_cache.json"

def _load_tmdb_key() -> str:
    for var in ("TMDB_API_KEY", "tmDB_API_KEY", "TMDB_KEY"):
        val = (os.environ.get(var) or "").strip()
        if val:
            return val
    if sys.platform == "win32":
        try:
            import winreg
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Environment") as k:
                for var in ("TMDB_API_KEY", "tmDB_API_KEY", "TMDB_KEY"):
                    try:
                        val, _ = winreg.QueryValueEx(k, var)
                        if str(val).strip():
                            return str(val).strip()
                    except OSError:
                        pass
        except Exception:
            pass
    for env_path in (REPO_ROOT / ".env", REPO_ROOT / "apps" / "streamwise" / ".env"):
        if env_path.exists():
            for line in env_path.read_text(encoding="utf-8", errors="ignore").splitlines():
                if "=" in line and not line.lstrip().startswith("#"):
                    k, v = line.split("=", 1)
                    if k.strip().upper() in ("TMDB_API_KEY", "TMDB_KEY") and v.strip():
                        return v.strip().strip('"').strip("'")
    return ""


TMDB_KEY = _load_tmdb_key()

MIN_OVERLAP_FOR_MATCH = 3
MEDIUM_CONFIDENCE_OVERLAP = 5
HIGH_CONFIDENCE_OVERLAP = 10

TMDB_GENRE_NAMES = {
    28: "Action",
    12: "Adventure",
    16: "Animation",
    35: "Comedy",
    80: "Crime",
    99: "Documentary",
    18: "Drama",
    10751: "Family",
    14: "Fantasy",
    36: "History",
    27: "Horror",
    10402: "Music",
    9648: "Mystery",
    10749: "Romance",
    878: "Sci-Fi",
    10770: "TV Movie",
    53: "Thriller",
    10752: "War",
    37: "Western",
}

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

FOLLOWED_CIRCLE = [
    {"username": "seanfennessey", "displayName": "Sean Fennessey", "role": "Following · The Big Picture", "source": "following", "archetype": "Modern Auteur & Thrillers"},
    {"username": "paulscheer", "displayName": "Paul Scheer", "role": "Following · Unspooled / HDTGM", "source": "following", "archetype": "Canon & Cult Gems"},
    {"username": "flanaganfilm", "displayName": "Mike Flanagan", "role": "Following · Filmmaker", "source": "following", "archetype": "Elevated Horror & Sci-Fi"},
    {"username": "hbart211", "displayName": "hbart211", "role": "Following · Friend", "source": "following", "archetype": "Crowd-Pleasers & Action"},
    {"username": "davidlsims", "displayName": "David Sims", "role": "Podcast Host · Blank Check", "source": "suggested_host", "archetype": "Director Filmographies"},
]

COMMUNITY_CINEPHILE_CANDIDATES = [
    {"username": "demiadejuyigbe", "displayName": "Demi Adejuyigbe", "role": "Community · Sharp Comedy & Craft", "archetype": "Inventive Comedy & Indie"},
    {"username": "patrickhwillems", "displayName": "Patrick (H) Willems", "role": "Community · Action & Dad Thrillers", "archetype": "90s Thrillers & Blockbuster Craft"},
    {"username": "karsten", "displayName": "Karsten Runquist", "role": "Community · Festival & Indie", "archetype": "Coming-of-Age & A24"},
    {"username": "davidehrlich", "displayName": "David Ehrlich", "role": "Community · World Cinema & Scores", "archetype": "Global Cinema & Bold Swings"},
    {"username": "silentdawn", "displayName": "SilentDawn", "role": "Community · Sci-Fi & Neo-Noir", "archetype": "Moody Sci-Fi & Cult"},
    {"username": "brat", "displayName": "sally jane black", "role": "Community · Classic & Deep Cuts", "archetype": "70s Classics & Genre Deep Cuts"},
    {"username": "deathproof", "displayName": "deathproof", "role": "Community · Midnight & Grindhouse", "archetype": "Late-Night Horror & Pulp"},
    {"username": "joshlewis", "displayName": "Josh Lewis", "role": "Community · Sleazy Thrillers & Genre", "archetype": "Neo-Noir & Genre B-Movies"},
    {"username": "ayowish", "displayName": "Ayo Edebiri", "role": "Community · Eclectic Favorites", "archetype": "Rom-Coms, Classics & Chaos"},
    {"username": "griffinnewman", "displayName": "Griffin Newman", "role": "Community · Character Actor Nerd", "archetype": "Animation, Comedy & Deep Lore"},
    {"username": "franhoepfner", "displayName": "Fran Hoepfner", "role": "Community · Smart Mid-Budget", "archetype": "Sharp Mysteries & Adult Dramas"},
    {"username": "bilgeebiri", "displayName": "Bilge Ebiri", "role": "Community · Mann & Crime Epics", "archetype": "Crime Epics & Global Masters"},
    {"username": "kylebuchanan", "displayName": "Kyle Buchanan", "role": "Community · Prestige & Awards", "archetype": "Awards Contenders & Classics"},
    {"username": "mubi", "displayName": "MUBI Curators", "role": "Community · Restorations & World", "archetype": "Criterion & Restored Gems"},
    {"username": "oscars", "displayName": "Academy Curators", "role": "Community · Essential Canon", "archetype": "Film History & Award Winners"},
    {"username": "criterion", "displayName": "Criterion Closet", "role": "Community · Arthouse Essentials", "archetype": "Essential World Canon"},
    {"username": "edgarwright", "displayName": "Edgar Wright", "role": "Community · Encyclopedic Cinephile", "archetype": "Kinetic Genre & Deep Cuts"},
    {"username": "seanbaker", "displayName": "Sean Baker", "role": "Community · Indie & Underground", "archetype": "70s/80s Indie & International"},
]


def norm_title(t: str) -> str:
    return re.sub(r"[^a-z0-9]", "", str(t or "").lower())


def make_key(title: str, year: Any) -> str:
    yr = str(year)[:4] if year else ""
    return f"{norm_title(title)}|{yr}"


def _clean_int(val: Any) -> Optional[int]:
    if val is None or val == "":
        return None
    try:
        n = int(val)
        return n if n > 0 else None
    except (TypeError, ValueError):
        return None


def _clean_imdb(val: Any) -> str:
    s = str(val or "").strip().lower()
    return s if re.fullmatch(r"tt\d+", s) else ""


def film_identity_key(film: Dict[str, Any]) -> str:
    tid = _clean_int(film.get("tmdbId"))
    if tid:
        return f"tmdb:{tid}"
    imdb = _clean_imdb(film.get("imdbId"))
    if imdb:
        return f"imdb:{imdb}"
    nt = norm_title(film.get("title", ""))
    yr = _clean_int(film.get("year"))
    if yr:
        return f"{nt}|{yr}"
    return f"title:{nt}"


def build_film_index(items: List[Dict[str, Any]]) -> Dict[str, Any]:
    by_tmdb: Dict[int, Dict[str, Any]] = {}
    by_imdb: Dict[str, Dict[str, Any]] = {}
    by_title_year: Dict[Tuple[str, int], Dict[str, Any]] = {}
    by_title: Dict[str, List[Dict[str, Any]]] = {}
    for item in items:
        if not isinstance(item, dict):
            continue
        tid = _clean_int(item.get("tmdbId"))
        if tid:
            by_tmdb[tid] = item
        imdb = _clean_imdb(item.get("imdbId"))
        if imdb:
            by_imdb[imdb] = item
        nt = norm_title(item.get("title", ""))
        yr = _clean_int(item.get("year"))
        if nt and yr:
            by_title_year[(nt, yr)] = item
        if nt:
            by_title.setdefault(nt, []).append(item)
    return {
        "by_tmdb": by_tmdb,
        "by_imdb": by_imdb,
        "by_title_year": by_title_year,
        "by_title": by_title,
    }


def resolve_film(film: Dict[str, Any], index: Dict[str, Any]) -> Tuple[Optional[Dict[str, Any]], str]:
    tid = _clean_int(film.get("tmdbId"))
    if tid and tid in index["by_tmdb"]:
        return index["by_tmdb"][tid], "tmdb_id"
    imdb = _clean_imdb(film.get("imdbId"))
    if imdb and imdb in index["by_imdb"]:
        return index["by_imdb"][imdb], "imdb_id"

    nt = norm_title(film.get("title", ""))
    yr = _clean_int(film.get("year"))
    if not nt:
        return None, "unmatched"

    if yr is not None:
        hit = index["by_title_year"].get((nt, yr))
        if hit:
            return hit, "title_year"
        # Check whether target has an undated single item with the exact same title
        cands = [c for c in index["by_title"].get(nt, []) if not _clean_int(c.get("year"))]
        if len(cands) == 1 and len(index["by_title"].get(nt, [])) == 1:
            return cands[0], "title_fallback"
        return None, "unmatched"

    cands = index["by_title"].get(nt, [])
    if len(cands) == 1:
        return cands[0], "title_fallback"
    return None, "unmatched"


def classify_film_preference(film: Dict[str, Any]) -> str:
    rating_raw = film.get("rating")
    rating: Optional[float] = None
    if rating_raw is not None and rating_raw != "":
        try:
            rating = float(rating_raw)
        except (TypeError, ValueError):
            rating = None
    liked = bool(film.get("liked"))
    if rating is not None:
        if rating >= 3.5:
            return "rated_positive"
        if rating >= 2.5:
            return "rated_neutral"
        return "rated_negative"
    if liked:
        return "liked"
    return "watched_unrated"


def compute_dataset_fingerprint(payload: Dict[str, Any]) -> str:
    cleaned = {k: v for k, v in payload.items() if k not in ("generatedAt", "datasetFingerprint")}
    encoded = json.dumps(cleaned, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()[:16]


def http_json(url: str, retries: int = 3) -> Optional[Dict[str, Any]]:
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "StreamWise-CinemaDNA/2.5"})
            with urllib.request.urlopen(req, timeout=10) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            if e.code == 429:
                time.sleep(0.4 * (attempt + 1))
                continue
            return None
        except Exception:
            if attempt < retries - 1:
                time.sleep(0.25)
            else:
                return None
    return None


def hydrate_single_movie(title: str, year: Optional[int], existing_tmdb_id: Optional[int]) -> Optional[Dict[str, Any]]:
    tmdb_id = existing_tmdb_id
    search_hit = None

    if not tmdb_id:
        q = urllib.parse.quote(title)
        if year:
            d = http_json(f"https://api.themoviedb.org/3/search/movie?api_key={TMDB_KEY}&query={q}&year={year}&include_adult=false")
            if d and d.get("results"):
                search_hit = d["results"][0]
        if not search_hit:
            d = http_json(f"https://api.themoviedb.org/3/search/movie?api_key={TMDB_KEY}&query={q}&include_adult=false")
            if d and d.get("results"):
                results = d["results"]
                if year:
                    near = [
                        r for r in results
                        if r.get("release_date", "")[:4].isdigit()
                        and abs(int(r["release_date"][:4]) - int(year)) <= 2
                    ]
                    search_hit = near[0] if near else results[0]
                else:
                    search_hit = results[0]
        if search_hit:
            tmdb_id = search_hit.get("id")

    if not tmdb_id:
        return None

    detail = http_json(f"https://api.themoviedb.org/3/movie/{tmdb_id}?api_key={TMDB_KEY}&append_to_response=credits")
    if not detail or not detail.get("id"):
        if not search_hit:
            return None
        genres = [TMDB_GENRE_NAMES[g] for g in (search_hit.get("genre_ids") or []) if g in TMDB_GENRE_NAMES]
        return {
            "tmdbId": tmdb_id,
            "imdbId": "",
            "posterPath": search_hit.get("poster_path") or "",
            "genres": genres[:4],
            "runtime": None,
            "tmdbRating": round(float(search_hit.get("vote_average") or 0), 1) or None,
            "tmdbVotes": int(search_hit.get("vote_count") or 0),
            "popularity": round(float(search_hit.get("popularity") or 0), 1),
            "directors": [],
            "cast": [],
        }

    genres = [g["name"].replace("Science Fiction", "Sci-Fi") for g in (detail.get("genres") or []) if g.get("name")]
    crew = (detail.get("credits") or {}).get("crew") or []
    cast_raw = (detail.get("credits") or {}).get("cast") or []
    directors = [
        {"id": c["id"], "name": c["name"]}
        for c in crew
        if c.get("job") == "Director" and c.get("name")
    ][:2]
    cast = [
        {"id": c["id"], "name": c["name"]}
        for c in cast_raw
        if c.get("name")
    ][:4]

    return {
        "tmdbId": int(detail["id"]),
        "imdbId": detail.get("imdb_id") or "",
        "posterPath": detail.get("poster_path") or "",
        "genres": genres[:4],
        "runtime": int(detail["runtime"]) if detail.get("runtime") else None,
        "tmdbRating": round(float(detail.get("vote_average") or 0), 1) or None,
        "tmdbVotes": int(detail.get("vote_count") or 0),
        "popularity": round(float(detail.get("popularity") or 0), 1),
        "directors": directors,
        "cast": cast,
    }


def clean_podcast_film(raw: str) -> str:
    t = str(raw or "").strip().strip("‘’'\"“”")
    t = re.sub(r"\s*\((?:live|part\s*\d+|with\s+[^)]+|re-?\w+)\)\s*$", "", t, flags=re.I)
    t = re.sub(r"\s*[-–:]\s*(?:part\s*\d+|live!?\s*$|re-?\w+\s*$)", "", t, flags=re.I)
    return re.sub(r"\s+", " ", t).strip()


def build_podcast_lookup() -> Dict[str, List[Dict[str, str]]]:
    if not PODCAST_CATALOG_PATH.exists():
        return {}
    catalog = json.loads(PODCAST_CATALOG_PATH.read_text(encoding="utf-8"))
    catalog.sort(key=lambda e: str(e.get("air_date", "")), reverse=True)
    lookup: Dict[str, List[Dict[str, str]]] = {}

    blocked = {"therewatchables", "rewatchables", "thebigpicture", "unspooled", "whatwentwrong", "howdidthisgetmade", "hdtgm", "blankcheck"}

    for ep in catalog:
        fmt = str(ep.get("format", "")).strip().lower()
        if fmt and fmt not in ("feature film", "movie", "film"):
            continue
        ep_title = str(ep.get("episode_title", "")).strip()
        raw_film = str(ep.get("film_discussed", "")).strip()
        if not raw_film or len(raw_film) < 2 or len(raw_film) > 85:
            continue
        if NON_MOVIE_EPISODE_RE.search(ep_title) or NON_MOVIE_EPISODE_RE.search(raw_film):
            continue
        if " / " in raw_film:
            continue

        film = clean_podcast_film(raw_film)
        k = norm_title(film)
        if not k or k in blocked or len(k) < 2:
            continue

        show = str(ep.get("podcast_name") or "").strip()
        audio_url = str(ep.get("audio_url") or "").strip()
        air_date = str(ep.get("air_date") or "").strip()
        hosts = str(ep.get("discussed_by") or "").strip()
        snippet = str(ep.get("reason_context") or "").strip()[:180]

        arr = lookup.setdefault(k, [])
        if any(x["show"] == show for x in arr):
            continue
        arr.append({
            "show": show,
            "epTitle": ep_title[:110],
            "airDate": air_date,
            "hosts": hosts[:90],
            "audioUrl": audio_url,
            "snippet": snippet,
        })
    return lookup


def parse_letterboxd_rss(username: str) -> List[Dict[str, Any]]:
    req = urllib.request.Request(
        f"https://letterboxd.com/{username}/rss/",
        headers={"User-Agent": "StreamWise/2.5 RSS Reader"},
    )
    with urllib.request.urlopen(req, timeout=10) as resp:
        rss = resp.read().decode("utf-8", "ignore")
    items = re.findall(r"<item>(.*?)</item>", rss, re.S)
    films = []
    seen = set()
    for it in items:
        t_m = re.search(r"<letterboxd:filmTitle>([^<]+)</letterboxd:filmTitle>", it)
        if not t_m:
            continue
        title = html_lib.unescape(t_m.group(1).strip())
        y_m = re.search(r"<letterboxd:filmYear>(\d{4})</letterboxd:filmYear>", it)
        r_m = re.search(r"<letterboxd:memberRating>([^<]+)</letterboxd:memberRating>", it)
        l_m = re.search(r"<letterboxd:memberLike>Yes</letterboxd:memberLike>", it)
        d_m = re.search(r"<letterboxd:watchedDate>([^<]+)</letterboxd:watchedDate>", it)
        tmdb_m = re.search(r"<tmdb:movieId>(\d+)</tmdb:movieId>", it)
        poster_m = re.search(r'<img src="([^"]+)"', it)
        link_m = re.search(r"<link>([^<]+)</link>", it)
        film_obj = {
            "title": title,
            "year": int(y_m.group(1)) if y_m else None,
            "rating": float(r_m.group(1)) if r_m else None,
            "liked": bool(l_m),
            "watchedDate": d_m.group(1).strip() if d_m else "",
            "tmdbId": int(tmdb_m.group(1)) if tmdb_m else None,
            "posterUrl": poster_m.group(1).strip() if poster_m else "",
            "link": link_m.group(1).strip() if link_m else f"https://letterboxd.com/{username}/",
        }
        id_key = film_identity_key(film_obj)
        if not norm_title(title) or id_key in seen:
            continue
        seen.add(id_key)
        films.append(film_obj)
    return films


def build_meta_index(cache: Dict[str, Any], seed_items: List[Dict[str, Any]]) -> Dict[str, Any]:
    records: List[Dict[str, Any]] = []
    for item in seed_items:
        if item.get("genres") or item.get("tmdbId"):
            records.append({
                "title": item.get("title", ""),
                "year": item.get("year"),
                "tmdbId": item.get("tmdbId"),
                "imdbId": item.get("imdbId", ""),
                "genres": item.get("genres") or [],
                "posterPath": item.get("posterPath", ""),
                "posterUrl": item.get("posterUrl", ""),
                "runtime": item.get("runtime"),
                "tmdbRating": item.get("tmdbRating"),
                "tmdbVotes": item.get("tmdbVotes"),
            })
    for k, meta in cache.items():
        if not isinstance(meta, dict):
            continue
        nt_part, _, yr_part = k.partition("|")
        records.append({
            "title": meta.get("title") or nt_part,
            "year": _clean_int(yr_part) or _clean_int(meta.get("year")),
            "tmdbId": meta.get("tmdbId"),
            "imdbId": meta.get("imdbId", ""),
            "genres": meta.get("genres") or [],
            "posterPath": meta.get("posterPath", ""),
            "posterUrl": meta.get("posterUrl", ""),
            "runtime": meta.get("runtime"),
            "tmdbRating": meta.get("tmdbRating"),
            "tmdbVotes": meta.get("tmdbVotes"),
        })
    return build_film_index(records)


def compute_evidence_based_taste_match(
    my_watched: List[Dict[str, Any]],
    my_genre_vec: Dict[str, float],
    film_meta_index: Dict[str, Any],
    member_films: List[Dict[str, Any]],
) -> Dict[str, Any]:
    my_watched_index = build_film_index(my_watched)
    owner_has_ratings = any(
        classify_film_preference(w) in ("rated_positive", "rated_neutral", "rated_negative", "liked")
        for w in my_watched
    )

    overlaps: List[Tuple[Dict[str, Any], Dict[str, Any], Dict[str, Any], str]] = []
    positive_shared: List[Tuple[float, str]] = []
    member_genres: Counter = Counter()
    genres_resolved_films = 0

    rated_overlap_count = 0
    liked_overlap_count = 0
    unrated_overlap_count = 0
    positive_overlap_count = 0
    negative_overlap_count = 0
    matched_by_tmdb = 0
    matched_by_imdb = 0
    matched_by_ty = 0
    matched_by_fallback = 0
    rating_agreements: List[float] = []
    evidence_points = 0.0

    for f in member_films:
        pref = classify_film_preference(f)
        meta_hit, _ = resolve_film(f, film_meta_index)
        meta = meta_hit or {}
        f_genres = f.get("genres") or meta.get("genres") or []
        if f_genres:
            genres_resolved_films += 1
            if pref == "rated_positive":
                g_weight = 1.6
            elif pref == "liked":
                g_weight = 1.25
            elif pref == "rated_neutral":
                g_weight = 0.65
            elif pref == "rated_negative":
                g_weight = 0.15
            else:
                # Watched without rating or like: modest neutral signal, never treated as positive endorsement
                g_weight = 0.5
            for g in f_genres:
                member_genres[g] += g_weight

        mine, basis = resolve_film(f, my_watched_index)
        if not mine:
            continue

        overlaps.append((f, mine, meta, basis))
        if basis == "tmdb_id":
            matched_by_tmdb += 1
        elif basis == "imdb_id":
            matched_by_imdb += 1
        elif basis == "title_year":
            matched_by_ty += 1
        else:
            matched_by_fallback += 1

        votes = int(meta.get("tmdbVotes") or mine.get("tmdbVotes") or 5000)
        rarity_mult = max(1.0, min(2.6, 5.0 - math.log10(max(votes, 50))))

        my_pref = classify_film_preference(mine)
        if pref in ("rated_positive", "rated_neutral", "rated_negative"):
            rated_overlap_count += 1
        elif pref == "liked":
            liked_overlap_count += 1
        else:
            unrated_overlap_count += 1

        if pref in ("rated_positive", "liked"):
            positive_overlap_count += 1
            if my_pref in ("rated_positive", "liked"):
                evidence_points += 1.35 * rarity_mult
                positive_shared.append((rarity_mult + 0.5, f["title"]))
            elif my_pref == "rated_negative":
                evidence_points -= 0.8 * rarity_mult
            else:
                evidence_points += 0.9 * rarity_mult
                positive_shared.append((rarity_mult, f["title"]))
        elif pref == "rated_negative":
            negative_overlap_count += 1
            if my_pref == "rated_negative":
                evidence_points += 0.9 * rarity_mult
            elif my_pref in ("rated_positive", "liked"):
                evidence_points -= 0.9 * rarity_mult
        elif pref == "rated_neutral":
            evidence_points += 0.55 * rarity_mult
        else:
            # Watched-unrated only contributes baseline shared viewing evidence, NOT positive rating affinity
            evidence_points += 0.35 * rarity_mult

        if f.get("rating") is not None and mine.get("rating") is not None:
            diff = abs(float(f["rating"]) - float(mine["rating"]))
            rating_agreements.append(max(0.0, 1.0 - (diff / 3.0)))

    overlap_count = len(overlaps)
    metadata_coverage = round(genres_resolved_films / max(1, len(member_films)), 2) if member_films else 0.0

    genre_cosine: Optional[float] = None
    if member_genres and my_genre_vec:
        dot = sum(va * member_genres.get(g, 0.0) for g, va in my_genre_vec.items())
        norm_a = math.sqrt(sum(v * v for v in my_genre_vec.values()))
        norm_b = math.sqrt(sum(v * v for v in member_genres.values()))
        if norm_a > 0 and norm_b > 0:
            genre_cosine = dot / (norm_a * norm_b)

    genre_cosine_pct = round(genre_cosine * 100) if genre_cosine is not None else None
    top_member_genres = [g for g, _ in member_genres.most_common(3)]

    positive_shared.sort(key=lambda x: x[0], reverse=True)
    shared_favorites = [t for _, t in positive_shared[:5]]

    if overlap_count < MIN_OVERLAP_FOR_MATCH:
        confidence = "insufficient"
        confidence_label = (
            f"Insufficient overlap ({overlap_count} shared; need {MIN_OVERLAP_FOR_MATCH}+)"
        )
        taste_match_pct: Optional[int] = None
    else:
        # Sample-size shrinkage: small overlaps shrink strongly toward conservative mid-range
        sample_factor = overlap_count / (overlap_count + 4.0)
        genre_component = (genre_cosine * 40.0) if genre_cosine is not None else 0.0
        max_possible_evidence = max(1.0, overlap_count * 1.6)
        overlap_quality = max(0.0, min(1.0, evidence_points / max_possible_evidence))
        if rating_agreements:
            agreement_component = (sum(rating_agreements) / len(rating_agreements)) * 30.0
            raw_score = genre_component + (overlap_quality * 30.0) + agreement_component
        else:
            # No bilateral ratings available: scale honestly without fabricating rating agreement
            base_avail = genre_component + (overlap_quality * 45.0)
            if genre_cosine is None:
                base_avail = overlap_quality * 75.0
            raw_score = base_avail

        # Shrink toward neutral 50 based on sample size & metadata availability
        reliability = sample_factor * (0.7 + 0.3 * (1.0 if genre_cosine is not None else 0.0))
        damped = (reliability * raw_score) + ((1.0 - reliability) * 50.0)
        taste_match_pct = max(5, min(98, round(damped)))

        if overlap_count >= HIGH_CONFIDENCE_OVERLAP and metadata_coverage >= 0.6 and (positive_overlap_count + rated_overlap_count) >= 3:
            confidence = "high"
            confidence_label = f"High evidence ({overlap_count} shared · {positive_overlap_count} positive)"
        elif overlap_count >= MEDIUM_CONFIDENCE_OVERLAP and (positive_overlap_count >= 1 or rated_overlap_count >= 2 or metadata_coverage >= 0.5):
            confidence = "medium"
            confidence_label = f"Moderate evidence ({overlap_count} shared)"
        else:
            confidence = "low"
            confidence_label = f"Low evidence ({overlap_count} shared · tentative)"

    evidence = {
        "overlapCount": overlap_count,
        "ratedOverlapCount": rated_overlap_count,
        "likedOverlapCount": liked_overlap_count,
        "unratedOverlapCount": unrated_overlap_count,
        "positiveOverlapCount": positive_overlap_count,
        "negativeOverlapCount": negative_overlap_count,
        "matchedByTmdbId": matched_by_tmdb,
        "matchedByImdbId": matched_by_imdb,
        "matchedByTitleYear": matched_by_ty,
        "matchedByTitleFallback": matched_by_fallback,
        "genreMetadataCoverage": metadata_coverage,
        "confidence": confidence,
        "confidenceLabel": confidence_label,
        "ownerHasRatings": owner_has_ratings,
    }

    return {
        "tasteMatchPct": taste_match_pct,
        "genreCosinePct": genre_cosine_pct,
        "overlapCount": overlap_count,
        "sharedFavorites": shared_favorites,
        "topGenres": top_member_genres,
        "confidence": confidence,
        "confidenceLabel": confidence_label,
        "evidence": evidence,
    }


def compute_idf_and_genre_match(
    my_watched_by_norm: Dict[str, Dict[str, Any]],
    my_genre_vec: Dict[str, float],
    film_meta_by_norm: Dict[str, Dict[str, Any]],
    member_films: List[Dict[str, Any]],
) -> Dict[str, Any]:
    """Compatibility wrapper converting dict inputs into stable film indices."""
    watched_list = list(my_watched_by_norm.values())
    meta_records = [
        {"title": k, **v} if "title" not in v else v
        for k, v in film_meta_by_norm.items()
        if isinstance(v, dict)
    ]
    return compute_evidence_based_taste_match(
        watched_list,
        my_genre_vec,
        build_film_index(meta_records),
        member_films,
    )


def validate_cinema_dna_outputs(
    seed: Dict[str, Any], dna_payload: Dict[str, Any], taste_payload: Dict[str, Any]
) -> None:
    watched = seed.get("watched", [])
    if dna_payload.get("totalWatched") != len(watched):
        raise AssertionError(f"totalWatched mismatch: {dna_payload.get('totalWatched')} != {len(watched)}")
    if dna_payload.get("datedDiaryCount", 0) + dna_payload.get("preDiaryArchiveCount", 0) != len(watched):
        raise AssertionError("datedDiaryCount + preDiaryArchiveCount != totalWatched")
    for name, obj in (("seed", seed), ("dna", dna_payload), ("taste", taste_payload)):
        if int(obj.get("schemaVersion") or 0) < 2:
            raise AssertionError(f"{name} missing schemaVersion >= 2")
        if not obj.get("datasetFingerprint"):
            raise AssertionError(f"{name} missing datasetFingerprint")

    for m in taste_payload.get("members", []):
        ev = m.get("evidence") or {}
        if "confidence" not in ev or "overlapCount" not in ev:
            raise AssertionError(f"Member {m.get('username')} missing evidence metadata")
        if ev["confidence"] == "insufficient" and m.get("tasteMatchPct") is not None:
            raise AssertionError(f"Member {m.get('username')} has insufficient overlap but non-null tasteMatchPct")
        for lf in m.get("recentLoved", []):
            if lf.get("preferenceState") not in ("rated_positive", "liked"):
                raise AssertionError(f"Unrated/non-positive film leaked into recentLoved for {m.get('username')}: {lf.get('title')}")

    for rec in taste_payload.get("recommendations", []):
        supporters = rec.get("supporters") or []
        if rec.get("supporterCount") != len(supporters):
            raise AssertionError(f"supporterCount mismatch for {rec.get('title')}")
        if not rec.get("key"):
            raise AssertionError(f"Missing identity key for {rec.get('title')}")


def main() -> None:
    parser = argparse.ArgumentParser(description="Build StreamWise Cinema DNA & Evidence-Based Taste Circle.")
    parser.add_argument("--offline", action="store_true", help="Use cached TMDB metadata and cached Letterboxd RSS feeds instead of live network")
    args = parser.parse_args()

    t0 = time.time()
    seed = json.loads(SEED_PATH.read_text(encoding="utf-8"))
    watched = seed.get("watched", [])
    watchlist = seed.get("watchlist", [])

    cache: Dict[str, Any] = {}
    if CACHE_PATH.exists():
        try:
            cache = json.loads(CACHE_PATH.read_text(encoding="utf-8"))
        except Exception:
            cache = {}

    if not args.offline:
        to_fetch: List[Tuple[str, Optional[int], Optional[int], str]] = []
        for bucket in (watched, watchlist):
            for item in bucket:
                k = make_key(item.get("title", ""), item.get("year"))
                cached = cache.get(k)
                if not cached or "genres" not in cached or "directors" not in cached:
                    to_fetch.append((item["title"], item.get("year"), item.get("tmdbId"), k))

        unique_jobs = {k: (title, yr, tid) for title, yr, tid, k in to_fetch}
        print(f"[CinemaDNA] Hydrating {len(unique_jobs)} uncached films across {len(watched)} watched + {len(watchlist)} watchlist...")
        done_cnt = 0
        if unique_jobs:
            with ThreadPoolExecutor(max_workers=24) as pool:
                futs = {
                    pool.submit(hydrate_single_movie, title, yr, tid): k
                    for k, (title, yr, tid) in unique_jobs.items()
                }
                for fut in as_completed(futs):
                    k = futs[fut]
                    done_cnt += 1
                    try:
                        res = fut.result()
                        if res:
                            cache[k] = res
                    except Exception:
                        pass
                    if done_cnt % 200 == 0 or done_cnt == len(unique_jobs):
                        print(f"  -> {done_cnt}/{len(unique_jobs)} hydrated ({time.time() - t0:.1f}s)")
            CACHE_PATH.parent.mkdir(parents=True, exist_ok=True)
            CACHE_PATH.write_text(json.dumps(cache, ensure_ascii=False), encoding="utf-8")

    podcast_lookup = build_podcast_lookup()
    print(f"[CinemaDNA] Indexed {len(podcast_lookup)} unique films across 5 movie podcasts.")

    enriched_count = 0
    pod_matched_watched = 0
    for bucket in (watched, watchlist):
        for item in bucket:
            k = make_key(item.get("title", ""), item.get("year"))
            nt = norm_title(item.get("title", ""))
            meta = cache.get(k)
            if meta:
                enriched_count += 1
                if meta.get("tmdbId"):
                    item["tmdbId"] = meta["tmdbId"]
                if meta.get("imdbId"):
                    item["imdbId"] = meta["imdbId"]
                if meta.get("posterPath") and not item.get("posterUrl"):
                    item["posterUrl"] = f"https://image.tmdb.org/t/p/w342{meta['posterPath']}"
                item["genres"] = meta.get("genres") or []
                item["runtime"] = meta.get("runtime")
                item["tmdbRating"] = meta.get("tmdbRating")
                item["tmdbVotes"] = meta.get("tmdbVotes")
                item["directors"] = meta.get("directors") or []
                item["cast"] = meta.get("cast") or []
            pods = podcast_lookup.get(nt)
            if pods:
                item["podcasts"] = pods
                if bucket is watched:
                    pod_matched_watched += 1

    raw_date_counts: Counter = Counter(
        str(w.get("watchedDate") or "").strip()
        for w in watched
        if len(str(w.get("watchedDate") or "").strip()) >= 10
    )
    bulk_import_dates = {d for d, cnt in raw_date_counts.items() if cnt > 3}
    bulk_archived_count = 0

    genre_counts: Counter = Counter()
    director_counts: Counter = Counter()
    director_ids: Dict[str, int] = {}
    actor_counts: Counter = Counter()
    actor_ids: Dict[str, int] = {}
    year_diary_counts: Counter = Counter()
    release_decade_counts: Counter = Counter()
    total_minutes = 0

    for w in watched:
        for g in w.get("genres") or []:
            genre_counts[g] += 1
        for d in w.get("directors") or []:
            director_counts[d["name"]] += 1
            director_ids[d["name"]] = d["id"]
        for c in w.get("cast") or []:
            actor_counts[c["name"]] += 1
            actor_ids[c["name"]] = c["id"]
        if w.get("runtime"):
            total_minutes += int(w["runtime"])
        wd = str(w.get("watchedDate") or "").strip()
        if wd in bulk_import_dates:
            w["bulkImportDate"] = wd
            w["watchedDate"] = ""
            wd = ""
        if not wd:
            bulk_archived_count += 1
        elif len(wd) >= 4 and wd[:4].isdigit():
            year_diary_counts[wd[:4]] += 1
        ry = w.get("year")
        if ry:
            dec = f"{(int(ry) // 10) * 10}s"
            release_decade_counts[dec] += 1

    watched.sort(
        key=lambda x: (
            0 if x.get("watchedDate") else 1,
            -(int(str(x.get("watchedDate") or "0000-00-00").replace("-", "")[:8] or 0)),
            -(int(x.get("year") or 0)),
            str(x.get("title") or ""),
        )
    )

    seed["schemaVersion"] = 2
    seed["stats"] = {
        **(seed.get("stats") or {}),
        "watchlistCount": len(watchlist),
        "watchedCount": len(watched),
        "datedDiaryCount": len(watched) - bulk_archived_count,
        "preDiaryArchiveCount": bulk_archived_count,
        "bulkImportDatesDetected": sorted(bulk_import_dates),
        "tmdbEnrichedCount": enriched_count,
        "podcastMatchedWatchedCount": pod_matched_watched,
        "totalHoursWatched": round(total_minutes / 60.0, 1),
    }
    seed["datasetFingerprint"] = compute_dataset_fingerprint(seed)

    SEED_PATH.write_text(json.dumps(seed, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    if APP_SEED_PATH.parent.exists():
        APP_SEED_PATH.write_text(json.dumps(seed, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    my_watched_index = build_film_index(watched)
    my_genre_vec = {g: float(cnt) for g, cnt in genre_counts.items()}

    all_candidates = FOLLOWED_CIRCLE + [
        {**c, "source": "community_pool"} for c in COMMUNITY_CINEPHILE_CANDIDATES
    ]

    rss_results: Dict[str, List[Dict[str, Any]]] = {}
    if RSS_CACHE_PATH.exists():
        try:
            rss_results = json.loads(RSS_CACHE_PATH.read_text(encoding="utf-8"))
        except Exception:
            rss_results = {}

    if not args.offline:
        print(f"[CinemaDNA] Fetching live Letterboxd RSS feeds for {len(all_candidates)} followed & community archetype cinephiles...")
        with ThreadPoolExecutor(max_workers=12) as pool:
            futs = {pool.submit(parse_letterboxd_rss, m["username"]): m["username"] for m in all_candidates}
            for fut in as_completed(futs):
                u = futs[fut]
                try:
                    films = fut.result()
                    if len(films) >= 10:
                        rss_results[u] = films
                except Exception as exc:
                    print(f"  [skip] @{u}: {exc}")
        RSS_CACHE_PATH.parent.mkdir(parents=True, exist_ok=True)
        RSS_CACHE_PATH.write_text(json.dumps(rss_results, ensure_ascii=False), encoding="utf-8")

    film_meta_index = build_meta_index(cache, watched + watchlist)

    if not args.offline:
        rss_missing = {}
        for u, films in rss_results.items():
            for f in films:
                hit, _ = resolve_film(f, film_meta_index)
                if hit is None:
                    k = make_key(f["title"], f.get("year"))
                    if k not in cache and len(rss_missing) < 160:
                        rss_missing[k] = (f["title"], f.get("year"), f.get("tmdbId"))
        if rss_missing:
            with ThreadPoolExecutor(max_workers=20) as pool:
                futs = {
                    pool.submit(hydrate_single_movie, t, y, tid): (k, t, y)
                    for k, (t, y, tid) in rss_missing.items()
                }
                for fut in as_completed(futs):
                    k, t, y = futs[fut]
                    try:
                        res = fut.result()
                        if res:
                            res["title"] = t
                            res["year"] = y
                            cache[k] = res
                    except Exception:
                        pass
            CACHE_PATH.write_text(json.dumps(cache, ensure_ascii=False), encoding="utf-8")
            film_meta_index = build_meta_index(cache, watched + watchlist)

    members = []
    rec_bucket: Dict[str, Dict[str, Any]] = {}

    for mdef in all_candidates:
        u = mdef["username"]
        films = rss_results.get(u)
        if not films:
            continue

        tm = compute_evidence_based_taste_match(watched, my_genre_vec, film_meta_index, films)
        is_default_active = mdef["source"] != "community_pool"

        loved_films = []
        recent_watched_only_count = 0
        for f in films:
            pref = classify_film_preference(f)
            if pref not in ("rated_positive", "liked"):
                if pref == "watched_unrated":
                    recent_watched_only_count += 1
                continue
            meta_hit, _ = resolve_film(f, film_meta_index)
            meta = meta_hit or {}
            poster = f.get("posterUrl") or (f"https://image.tmdb.org/t/p/w342{meta['posterPath']}" if meta.get("posterPath") else "")
            loved_films.append({
                "title": f["title"],
                "year": f["year"],
                "rating": f["rating"],
                "liked": bool(f.get("liked")),
                "preferenceState": pref,
                "link": f["link"],
                "tmdbId": f.get("tmdbId") or meta.get("tmdbId"),
                "posterUrl": poster,
                "genres": meta.get("genres", []),
            })

        member_obj = {
            "username": u,
            "displayName": mdef["displayName"],
            "role": mdef["role"],
            "source": mdef["source"],
            "archetype": mdef.get("archetype", "Cinephile"),
            "active": is_default_active,
            "recentFilmCount": len(films),
            "recentUnratedCount": recent_watched_only_count,
            "tasteMatchPct": tm["tasteMatchPct"],
            "genreCosinePct": tm["genreCosinePct"],
            "overlapCount": tm["overlapCount"],
            "confidence": tm["confidence"],
            "confidenceLabel": tm["confidenceLabel"],
            "evidence": tm["evidence"],
            "sharedFavorites": tm["sharedFavorites"],
            "topGenres": tm["topGenres"],
            "profileUrl": f"https://letterboxd.com/{u}/",
            "recentLoved": loved_films[:18],
        }
        members.append(member_obj)

        for f in films:
            pref = classify_film_preference(f)
            if pref not in ("rated_positive", "liked"):
                continue
            meta_hit, _ = resolve_film(f, film_meta_index)
            meta = meta_hit or {}
            rec_key = film_identity_key({**f, "tmdbId": f.get("tmdbId") or meta.get("tmdbId"), "imdbId": meta.get("imdbId")})
            if rec_key not in rec_bucket:
                poster = f.get("posterUrl") or (f"https://image.tmdb.org/t/p/w342{meta['posterPath']}" if meta.get("posterPath") else "")
                watched_hit, _ = resolve_film(f, my_watched_index)
                rec_bucket[rec_key] = {
                    "key": rec_key,
                    "title": f["title"],
                    "year": f["year"],
                    "tmdbId": f.get("tmdbId") or meta.get("tmdbId"),
                    "imdbId": meta.get("imdbId") or "",
                    "posterUrl": poster,
                    "genres": meta.get("genres", []),
                    "runtime": meta.get("runtime"),
                    "tmdbRating": meta.get("tmdbRating"),
                    "watchedByMe": watched_hit is not None,
                    "supporters": [],
                    "latestDate": f.get("watchedDate") or "",
                }
            entry = rec_bucket[rec_key]
            if not entry["posterUrl"] and f.get("posterUrl"):
                entry["posterUrl"] = f["posterUrl"]
            if not entry["tmdbId"] and f.get("tmdbId"):
                entry["tmdbId"] = f["tmdbId"]
            entry["supporters"].append({
                "username": u,
                "displayName": mdef["displayName"],
                "source": mdef["source"],
                "rating": f["rating"],
                "liked": bool(f.get("liked")),
                "preferenceState": pref,
                "link": f["link"],
                "tasteMatchPct": tm["tasteMatchPct"],
                "confidence": tm["confidence"],
            })

    members.sort(
        key=lambda m: (
            0 if m["source"] != "community_pool" else 1,
            0 if m["tasteMatchPct"] is not None else 1,
            -(m["tasteMatchPct"] or 0),
            -m["overlapCount"],
        )
    )

    recommendations = []
    for rec in rec_bucket.values():
        ratings = [s["rating"] for s in rec["supporters"] if s.get("rating") is not None]
        avg_r = round(sum(ratings) / len(ratings), 1) if ratings else None
        w_score = 0.0
        for s in rec["supporters"]:
            match_w = (s["tasteMatchPct"] / 100.0) if s.get("tasteMatchPct") is not None else 0.4
            pref_w = (s["rating"] / 5.0) if s.get("rating") is not None else 0.78
            w_score += match_w * pref_w * 100.0
        rec["supporterCount"] = len(rec["supporters"])
        rec["ratedSupporterCount"] = len(ratings)
        rec["likedOnlySupporterCount"] = sum(1 for s in rec["supporters"] if s.get("preferenceState") == "liked")
        rec["avgRating"] = avg_r
        rec["weightedScore"] = round(w_score, 1)
        recommendations.append(rec)

    recommendations.sort(key=lambda r: (-r["supporterCount"], -r["weightedScore"]))

    taste_payload: Dict[str, Any] = {
        "schemaVersion": 2,
        "generatedAt": datetime.now().isoformat(),
        "ownerUsername": seed.get("username", "scriptedmind"),
        "matchingAlgorithm": "Evidence-Based Stable-ID & Sample-Damped Taste Matcher (distinct watched/rated/liked states)",
        "members": members,
        "recommendations": recommendations[:260],
    }
    taste_payload["datasetFingerprint"] = compute_dataset_fingerprint(taste_payload)

    dna_payload: Dict[str, Any] = {
        "schemaVersion": 2,
        "generatedAt": datetime.now().isoformat(),
        "totalWatched": len(watched),
        "datedDiaryCount": len(watched) - bulk_archived_count,
        "preDiaryArchiveCount": bulk_archived_count,
        "bulkImportDatesDetected": sorted(bulk_import_dates),
        "tmdbEnriched": enriched_count,
        "totalHoursWatched": round(total_minutes / 60.0, 1),
        "totalDaysEquivalent": round(total_minutes / (60.0 * 24.0), 1),
        "podcastMatchedWatched": pod_matched_watched,
        "topGenres": [{"name": g, "count": c} for g, c in genre_counts.most_common(14)],
        "topDirectors": [{"name": n, "count": c, "id": director_ids.get(n)} for n, c in director_counts.most_common(16)],
        "topActors": [{"name": n, "count": c, "id": actor_ids.get(n)} for n, c in actor_counts.most_common(16)],
        "diaryByYear": dict(sorted(year_diary_counts.items())),
        "releaseDecades": dict(sorted(release_decade_counts.items())),
        "podcastIndex": podcast_lookup,
    }
    dna_payload["datasetFingerprint"] = compute_dataset_fingerprint(dna_payload)

    validate_cinema_dna_outputs(seed, dna_payload, taste_payload)
    TASTE_OUT_PATH.write_text(json.dumps(taste_payload, ensure_ascii=False, indent=2), encoding="utf-8")
    DNA_OUT_PATH.write_text(json.dumps(dna_payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    print(f"\n=== CINEMA DNA SUMMARY FOR @{seed.get('username', 'scriptedmind')} ===")
    print(f"Total Watched: {len(watched)} | TMDB Hydrated: {enriched_count} | Total Hours: {round(total_minutes / 60.0, 1)}h")
    print(f"Live Cinephile Profiles Synced: {len(members)} | DNA Fingerprint: {dna_payload['datasetFingerprint']} | Taste Fingerprint: {taste_payload['datasetFingerprint']}")
    print(f"Completed in {time.time() - t0:.1f}s")


if __name__ == "__main__":
    main()
