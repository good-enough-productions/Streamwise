#!/usr/bin/env python3
"""
scripts/reconcile_streaming_history.py
======================================
Lossless, remake-aware streaming watch-history reconciler for StreamWise & Letterboxd.

Capabilities:
1. Ingests watch history exports from:
   - Netflix (`NetflixViewingHistory.csv` -> Title, Date)
   - Amazon Prime Video (CSV or JSON)
   - Apple TV+ (`Apple Media Services / Playback Activity.csv`)
   - Google Takeout (YouTube / Google TV `watch-history.json`)
   - Raw/pasted CSV or JSON from Max, Hulu, Disney+, Peacock, Paramount+, Criterion
2. Filters out TV show episodes (`Season X:`, `S01E02`, `Episode X`, trailers, clips).
3. Normalizes dates consistently (ISO timestamps, US/EU dates, named months, epoch ms/s)
   and rejects invalid calendar dates.
4. Matches films using `tmdbId` -> `imdbId` -> `(normalized_title, year)` -> unambiguous
   title-only fallback, flagging ambiguous remakes instead of conflating them.
5. Preserves full provenance and all provider sightings (never dropping later matches or
   letting an empty date overwrite a valid date).
6. Outputs a Letterboxd-compatible import CSV (`Title,Year,WatchedDate`) and supports
   a safe `--apply` preview + confirmation flow (with `--yes` / `--dry-run`).
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import shutil
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")

REPO_ROOT = Path(__file__).resolve().parent.parent
SEED_PATH = REPO_ROOT / "dannyschmidgall.com" / "assets" / "streamwise_seed.json"
APP_SEED_PATH = REPO_ROOT / "apps" / "streamwise" / "assets" / "streamwise_seed.json"
TMDB_CACHE_PATH = REPO_ROOT / ".agents" / "tmdb_film_cache.json"
DEFAULT_OUT_CSV = REPO_ROOT / "scratch" / "letterboxd_reconciled_import.csv"

TV_EPISODE_RE = re.compile(
    r"(?i)"
    r"(\bseason\s*\d+\b|\bpart\s*\d+\s*:|\blimited\s+series\b|\bminiseries\b"
    r"|\bepisode\s*\d+\b|\bep\.?\s*\d+\b|\bs\d{1,2}\s*e\d{1,2}\b|\bchapter\s+\d+\b"
    r"|\bvolume\s+\d+\s*:|\bseries\s+\d+\s*:|\bbook\s+\d+\s*:|\btrailer\b|\bteaser\b"
    r"|\bbonus\s+clip\b|\brecap\b)"
)

INLINE_YEAR_RE = re.compile(r"\s*\(((?:19|20)\d{2})\)\s*$")


def norm_title(t: str) -> str:
    s = str(t or "").lower()
    s = INLINE_YEAR_RE.sub("", s)
    return re.sub(r"[^a-z0-9]", "", s)


def extract_title_and_year(raw_title: str, explicit_year: Any = None) -> Tuple[str, Optional[int]]:
    clean = re.sub(r"^Watched\s+", "", str(raw_title or "").strip(), flags=re.I)
    yr: Optional[int] = None
    if explicit_year is not None and str(explicit_year).strip():
        m_yr = re.search(r"((?:19|20)\d{2})", str(explicit_year))
        if m_yr:
            yr = int(m_yr.group(1))
    m_inline = INLINE_YEAR_RE.search(clean)
    if m_inline:
        if yr is None:
            yr = int(m_inline.group(1))
        clean = INLINE_YEAR_RE.sub("", clean).strip()
    return clean, yr


def parse_flexible_date(raw: Any) -> str:
    if raw is None or isinstance(raw, bool):
        return ""
    if isinstance(raw, (int, float)):
        ts = float(raw)
        if ts <= 0:
            return ""
        if ts > 1e11:
            ts /= 1000.0
        try:
            return datetime.fromtimestamp(ts, tz=timezone.utc).strftime("%Y-%m-%d")
        except (ValueError, OSError, OverflowError):
            return ""

    s = str(raw).strip()
    if not s:
        return ""

    if re.fullmatch(r"\d{10,13}", s):
        return parse_flexible_date(int(s))

    # ISO date or ISO datetime (with optional T, fractional seconds, Z, or offset)
    m_iso = re.match(r"^(\d{4}-\d{2}-\d{2})(?:[T\s].*)?$", s)
    if m_iso:
        try:
            return datetime.strptime(m_iso.group(1), "%Y-%m-%d").strftime("%Y-%m-%d")
        except ValueError:
            return ""

    # Strip trailing time like "11/10/2026 8:30 PM" or "2026/11/10 14:22:00"
    date_part = re.split(r"\s+(?=\d{1,2}:\d{2})", s, maxsplit=1)[0].strip()

    # Check slash-separated numeric dates unambiguously where possible
    m_slash = re.fullmatch(r"(\d{1,2})/(\d{1,2})/(\d{2,4})", date_part)
    if m_slash:
        p1, p2, p3 = int(m_slash.group(1)), int(m_slash.group(2)), m_slash.group(3)
        fmts = ["%m/%d/%Y", "%d/%m/%Y"] if len(p3) == 4 else ["%m/%d/%y", "%d/%m/%y"]
        if p1 > 12:
            fmts = list(reversed(fmts))
        for fmt in fmts:
            try:
                return datetime.strptime(date_part, fmt).strftime("%Y-%m-%d")
            except ValueError:
                pass
        return ""

    for fmt in (
        "%Y/%m/%d",
        "%Y.%m.%d",
        "%b %d, %Y",
        "%B %d, %Y",
        "%b %d %Y",
        "%B %d %Y",
        "%d %b %Y",
        "%d %B %Y",
    ):
        try:
            return datetime.strptime(date_part, fmt).strftime("%Y-%m-%d")
        except ValueError:
            pass
    return ""


def is_likely_tv_episode(raw_title: str, record_type: str = "") -> bool:
    rt = str(record_type or "").lower()
    if rt and any(k in rt for k in ("episode", "tv", "series", "show")):
        return True
    t = str(raw_title or "").strip()
    if not t:
        return True
    if TV_EPISODE_RE.search(t):
        return True
    # Netflix format for TV shows almost always uses 2+ colons: "Show Name: Season 1: Pilot"
    if t.count(":") >= 2:
        return True
    return False


def _clean_int(val: Any) -> Optional[int]:
    if val is None or val == "":
        return None
    try:
        n = int(str(val).strip())
        return n if n > 0 else None
    except ValueError:
        return None


def _clean_imdb(val: Any) -> str:
    s = str(val or "").strip().lower()
    return s if re.fullmatch(r"tt\d+", s) else ""


def parse_history_file(path: Path) -> List[Dict[str, Any]]:
    text = path.read_text(encoding="utf-8", errors="replace").strip()
    entries: List[Dict[str, Any]] = []
    source_file = path.name

    if path.suffix.lower() == ".json" or text.startswith("[") or text.startswith("{"):
        try:
            data = json.loads(text)
            rows = data if isinstance(data, list) else (data.get("items") or data.get("history") or [])
            for r in rows:
                if not isinstance(r, dict):
                    continue
                raw_title = (
                    r.get("title")
                    or r.get("Title")
                    or r.get("itemTitle")
                    or r.get("contentTitle")
                    or r.get("name")
                    or ""
                )
                raw_title = str(raw_title).strip()
                rtype = str(r.get("type") or r.get("contentType") or "")
                if not raw_title or is_likely_tv_episode(raw_title, rtype):
                    continue
                clean_title, year = extract_title_and_year(
                    raw_title, r.get("year") or r.get("Year") or r.get("releaseYear")
                )
                dt = parse_flexible_date(
                    r.get("watchedDate")
                    or r.get("date")
                    or r.get("Date")
                    or r.get("time")
                    or r.get("playbackDate")
                    or r.get("watchedAt")
                    or ""
                )
                provider = str(r.get("provider") or r.get("service") or path.stem)
                provider_id = str(
                    r.get("providerId")
                    or r.get("asin")
                    or r.get("netflixId")
                    or r.get("contentId")
                    or r.get("id")
                    or ""
                ).strip()
                entries.append({
                    "rawTitle": raw_title,
                    "title": clean_title,
                    "year": year,
                    "watchedDate": dt,
                    "provider": provider,
                    "sourceFile": source_file,
                    "tmdbId": _clean_int(r.get("tmdbId") or r.get("tmdb_id")),
                    "imdbId": _clean_imdb(r.get("imdbId") or r.get("imdb_id")),
                    "letterboxdUri": str(r.get("letterboxdUri") or r.get("Letterboxd URI") or "").strip(),
                    "providerId": provider_id,
                })
            return entries
        except Exception:
            pass

    # CSV or line-by-line fallback
    reader = list(csv.reader(text.splitlines()))
    if not reader:
        return entries

    header = [h.strip().lower() for h in reader[0]]
    has_header = any(k in " ".join(header) for k in ("title", "name", "date", "content", "movie", "year"))

    if has_header:
        i_title = next((i for i, h in enumerate(header) if "title" in h or "name" in h or "content" in h), 0)
        i_date = next((i for i, h in enumerate(header) if "date" in h or "time" in h or "watched" in h), -1)
        i_year = next((i for i, h in enumerate(header) if h == "year" or "release" in h), -1)
        i_type = next((i for i, h in enumerate(header) if "type" in h or "category" in h), -1)
        i_provider = next((i for i, h in enumerate(header) if "provider" in h or "service" in h), -1)
        i_tmdb = next((i for i, h in enumerate(header) if "tmdb" in h), -1)
        i_imdb = next((i for i, h in enumerate(header) if "imdb" in h), -1)
        i_pid = next((i for i, h in enumerate(header) if "providerid" in h or "asin" in h or h == "id"), -1)
    else:
        i_title = 0
        i_date = 1 if len(reader[0]) > 1 else -1
        i_year = -1
        i_type = -1
        i_provider = -1
        i_tmdb = -1
        i_imdb = -1
        i_pid = -1

    start_idx = 1 if has_header else 0
    for row in reader[start_idx:]:
        if not row:
            continue
        raw_t = row[i_title].strip() if i_title < len(row) else row[0].strip()
        raw_d = row[i_date].strip() if (0 <= i_date < len(row)) else ""
        raw_y = row[i_year].strip() if (0 <= i_year < len(row)) else None
        raw_type = row[i_type].strip() if (0 <= i_type < len(row)) else ""
        raw_prov = row[i_provider].strip() if (0 <= i_provider < len(row) and row[i_provider].strip()) else path.stem
        if not raw_t or is_likely_tv_episode(raw_t, raw_type):
            continue
        clean_title, year = extract_title_and_year(raw_t, raw_y)
        entries.append({
            "rawTitle": raw_t,
            "title": clean_title,
            "year": year,
            "watchedDate": parse_flexible_date(raw_d),
            "provider": raw_prov,
            "sourceFile": source_file,
            "tmdbId": _clean_int(row[i_tmdb]) if (0 <= i_tmdb < len(row)) else None,
            "imdbId": _clean_imdb(row[i_imdb]) if (0 <= i_imdb < len(row)) else "",
            "letterboxdUri": "",
            "providerId": row[i_pid].strip() if (0 <= i_pid < len(row)) else "",
        })
    return entries


def _build_film_index(items: List[Dict[str, Any]]) -> Dict[str, Any]:
    by_tmdb: Dict[int, Dict[str, Any]] = {}
    by_imdb: Dict[str, Dict[str, Any]] = {}
    by_title_year: Dict[Tuple[str, int], Dict[str, Any]] = {}
    by_title: Dict[str, List[Dict[str, Any]]] = {}

    for item in items:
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


def _match_film(
    entry: Dict[str, Any], index: Dict[str, Any]
) -> Tuple[Optional[Dict[str, Any]], str, List[Dict[str, Any]]]:
    tid = _clean_int(entry.get("tmdbId"))
    if tid and tid in index["by_tmdb"]:
        return index["by_tmdb"][tid], "tmdb_id", []

    imdb = _clean_imdb(entry.get("imdbId"))
    if imdb and imdb in index["by_imdb"]:
        return index["by_imdb"][imdb], "imdb_id", []

    nt = norm_title(entry.get("title", ""))
    yr = _clean_int(entry.get("year"))
    if not nt:
        return None, "unmatched", []

    if yr is not None:
        hit = index["by_title_year"].get((nt, yr))
        if hit:
            return hit, "title_year", []
        # Year was explicitly supplied and did not match; do NOT merge with a different-year remake.
        return None, "unmatched", []

    candidates = index["by_title"].get(nt, [])
    if len(candidates) == 1:
        return candidates[0], "title_unique", []
    if len(candidates) > 1:
        distinct_years = {c.get("year") for c in candidates}
        if len(distinct_years) > 1:
            return None, "ambiguous_title", candidates
        return candidates[0], "title_unique", []
    return None, "unmatched", []


def _canonical_identity_key(
    title: str,
    year: Optional[int],
    tmdb_id: Optional[int],
    imdb_id: str,
) -> str:
    if tmdb_id:
        return f"tmdb:{tmdb_id}"
    if imdb_id:
        return f"imdb:{imdb_id}"
    nt = norm_title(title)
    if year:
        return f"ty:{nt}|{year}"
    return f"t:{nt}"


def _best_date(dates: List[str]) -> str:
    valid = sorted({d for d in dates if d})
    return valid[0] if valid else ""


def reconcile_entries(
    entries: List[Dict[str, Any]],
    seed_path: Path = SEED_PATH,
    tmdb_cache_path: Path = TMDB_CACHE_PATH,
) -> Dict[str, Any]:
    seed = json.loads(seed_path.read_text(encoding="utf-8"))
    watched = seed.get("watched", [])
    watchlist = seed.get("watchlist", [])

    watched_idx = _build_film_index(watched)
    watchlist_idx = _build_film_index(watchlist)

    # Load known movie titles from TMDB cache indexed by (norm_title, year) and unique norm_title
    tmdb_by_ty: Dict[Tuple[str, int], Dict[str, Any]] = {}
    tmdb_by_title: Dict[str, List[Dict[str, Any]]] = {}
    if tmdb_cache_path.exists():
        try:
            raw_cache = json.loads(tmdb_cache_path.read_text(encoding="utf-8"))
            for k, meta in raw_cache.items():
                if not isinstance(meta, dict):
                    continue
                parts = k.split("|", 1)
                nt = parts[0]
                yr = _clean_int(parts[1]) if len(parts) > 1 else _clean_int(meta.get("year"))
                enriched_meta = {**meta, "year": yr}
                if nt and yr:
                    tmdb_by_ty[(nt, yr)] = enriched_meta
                if nt:
                    tmdb_by_title.setdefault(nt, []).append(enriched_meta)
        except Exception:
            pass

    watchlist_hits_map: Dict[str, Dict[str, Any]] = {}
    recovered_dates_map: Dict[str, Dict[str, Any]] = {}
    already_dated_map: Dict[str, Dict[str, Any]] = {}
    unlogged_map: Dict[str, Dict[str, Any]] = {}
    ambiguous_map: Dict[str, Dict[str, Any]] = {}
    all_provider_records: List[Dict[str, Any]] = []

    for e in entries:
        clean_title, year = extract_title_and_year(e.get("title", ""), e.get("year"))
        nt = norm_title(clean_title)
        if not nt:
            continue
        dt = parse_flexible_date(e.get("watchedDate") or "")
        prov = str(e.get("provider") or "Streaming").strip() or "Streaming"
        src_file = str(e.get("sourceFile") or "").strip()
        tid = _clean_int(e.get("tmdbId"))
        imdb = _clean_imdb(e.get("imdbId"))
        pid = str(e.get("providerId") or "").strip()
        raw_title = str(e.get("rawTitle") or e.get("title") or clean_title)

        norm_entry = {
            "title": clean_title,
            "year": year,
            "tmdbId": tid,
            "imdbId": imdb,
        }
        prov_record = {
            "provider": prov,
            "sourceFile": src_file,
            "watchedDate": dt,
            "providerId": pid,
            "rawTitle": raw_title,
            "year": year,
            "tmdbId": tid,
            "imdbId": imdb,
        }

        wl_hit, wl_basis, wl_cands = _match_film(norm_entry, watchlist_idx)
        wd_hit, wd_basis, wd_cands = _match_film(norm_entry, watched_idx)

        # Cross-list ambiguity check: if no explicit ID/year was given and title hits distinct years across watchlist & watched
        if wl_hit is not None and wd_hit is not None and wl_basis == "title_unique" and wd_basis == "title_unique":
            if _clean_int(wl_hit.get("year")) != _clean_int(wd_hit.get("year")):
                wl_basis = "ambiguous_title"
                wl_cands = [wl_hit, wd_hit]

        if wl_basis == "ambiguous_title" or wd_basis == "ambiguous_title":
            cands = (wl_cands or []) + (wd_cands or [])
            if not wl_cands and wl_hit is not None:
                cands.append(wl_hit)
            if not wd_cands and wd_hit is not None:
                cands.append(wd_hit)
            amb_key = f"amb:{nt}"
            item = ambiguous_map.setdefault(
                amb_key,
                {
                    "title": clean_title,
                    "reason": "multiple_editions_or_remakes_without_year",
                    "candidates": [
                        {"title": c.get("title"), "year": c.get("year"), "tmdbId": c.get("tmdbId")}
                        for c in cands
                    ],
                    "watchedDate": dt,
                    "watchedDates": [],
                    "providers": [],
                    "provenance": [],
                    "status": "AMBIGUOUS_NEEDS_YEAR",
                },
            )
            item["provenance"].append(prov_record)
            if prov not in item["providers"]:
                item["providers"].append(prov)
            if dt and dt not in item["watchedDates"]:
                item["watchedDates"].append(dt)
                item["watchedDates"].sort()
                item["watchedDate"] = _best_date(item["watchedDates"])
            all_provider_records.append({**prov_record, "title": clean_title, "bucket": "AMBIGUOUS", "matchBasis": "ambiguous_title"})
            continue

        if wl_hit is not None:
            canon_key = _canonical_identity_key(
                wl_hit.get("title") or clean_title,
                _clean_int(wl_hit.get("year")) or year,
                _clean_int(wl_hit.get("tmdbId")) or tid,
                _clean_imdb(wl_hit.get("imdbId")) or imdb,
            )
            item = watchlist_hits_map.setdefault(
                canon_key,
                {
                    "identityKey": canon_key,
                    "title": wl_hit.get("title") or clean_title,
                    "year": wl_hit.get("year"),
                    "tmdbId": wl_hit.get("tmdbId") or tid,
                    "imdbId": wl_hit.get("imdbId") or imdb,
                    "watchedDate": "",
                    "watchedDates": [],
                    "provider": prov,
                    "providers": [],
                    "matchBasis": wl_basis,
                    "provenance": [],
                    "status": "ON_WATCHLIST_ALREADY_SEEN",
                },
            )
            item["provenance"].append(prov_record)
            if prov not in item["providers"]:
                item["providers"].append(prov)
            if dt and dt not in item["watchedDates"]:
                item["watchedDates"].append(dt)
                item["watchedDates"].sort()
                item["watchedDate"] = _best_date(item["watchedDates"])
            all_provider_records.append({**prov_record, "title": item["title"], "bucket": "WATCHLIST_ALREADY_SEEN", "matchBasis": wl_basis})
        elif wd_hit is not None:
            canon_key = _canonical_identity_key(
                wd_hit.get("title") or clean_title,
                _clean_int(wd_hit.get("year")) or year,
                _clean_int(wd_hit.get("tmdbId")) or tid,
                _clean_imdb(wd_hit.get("imdbId")) or imdb,
            )
            existing_wd = parse_flexible_date(wd_hit.get("watchedDate") or "")
            if not existing_wd and dt:
                is_new_rec = canon_key not in recovered_dates_map
                item = recovered_dates_map.setdefault(
                    canon_key,
                    {
                        "identityKey": canon_key,
                        "title": wd_hit.get("title") or clean_title,
                        "year": wd_hit.get("year"),
                        "tmdbId": wd_hit.get("tmdbId") or tid,
                        "imdbId": wd_hit.get("imdbId") or imdb,
                        "watchedDate": dt,
                        "watchedDates": [],
                        "previousBulkDate": wd_hit.get("bulkImportDate") or "",
                        "provider": prov,
                        "providers": [],
                        "matchBasis": wd_basis,
                        "provenance": [],
                        "status": "RECOVERED_PRE_DIARY_DATE",
                    },
                )
                if is_new_rec and canon_key in already_dated_map:
                    prior = already_dated_map.pop(canon_key)
                    for prev_prov in prior.get("provenance", []):
                        item["provenance"].append(prev_prov)
                    for prev_p in prior.get("providers", []):
                        if prev_p not in item["providers"]:
                            item["providers"].append(prev_p)
                    for prev_d in prior.get("watchedDates", []):
                        if prev_d and prev_d not in item["watchedDates"]:
                            item["watchedDates"].append(prev_d)
                item["provenance"].append(prov_record)
                if prov not in item["providers"]:
                    item["providers"].append(prov)
                item["provider"] = ", ".join(item["providers"])
                if dt not in item["watchedDates"]:
                    item["watchedDates"].append(dt)
                    item["watchedDates"].sort()
                    item["watchedDate"] = _best_date(item["watchedDates"])
                all_provider_records.append({**prov_record, "title": item["title"], "bucket": "RECOVERED_PRE_DIARY_DATE", "matchBasis": wd_basis})
            else:
                # Preserve sighting even if film already has a date (or current sighting has no date)
                if canon_key in recovered_dates_map:
                    rec_item = recovered_dates_map[canon_key]
                    rec_item["provenance"].append(prov_record)
                    if prov not in rec_item["providers"]:
                        rec_item["providers"].append(prov)
                else:
                    item = already_dated_map.setdefault(
                        canon_key,
                        {
                            "identityKey": canon_key,
                            "title": wd_hit.get("title") or clean_title,
                            "year": wd_hit.get("year"),
                            "tmdbId": wd_hit.get("tmdbId") or tid,
                            "watchedDate": existing_wd or dt,
                            "watchedDates": [existing_wd] if existing_wd else [],
                            "provider": prov,
                            "providers": [],
                            "matchBasis": wd_basis,
                            "provenance": [],
                            "status": "ALREADY_IN_WATCHED",
                        },
                    )
                    item["provenance"].append(prov_record)
                    if prov not in item["providers"]:
                        item["providers"].append(prov)
                    if dt and dt not in item["watchedDates"]:
                        item["watchedDates"].append(dt)
                        item["watchedDates"].sort()
                all_provider_records.append({**prov_record, "title": wd_hit.get("title") or clean_title, "bucket": "ALREADY_IN_WATCHED", "matchBasis": wd_basis})
        else:
            meta: Dict[str, Any] = {}
            if year and (nt, year) in tmdb_by_ty:
                meta = tmdb_by_ty[(nt, year)]
            elif not year and len(tmdb_by_title.get(nt, [])) == 1:
                meta = tmdb_by_title[nt][0]
            resolved_year = year or _clean_int(meta.get("year"))
            resolved_tid = tid or _clean_int(meta.get("tmdbId"))
            resolved_imdb = imdb or _clean_imdb(meta.get("imdbId"))
            canon_key = _canonical_identity_key(clean_title, resolved_year, resolved_tid, resolved_imdb)
            item = unlogged_map.setdefault(
                canon_key,
                {
                    "identityKey": canon_key,
                    "title": clean_title,
                    "year": resolved_year,
                    "tmdbId": resolved_tid,
                    "imdbId": resolved_imdb,
                    "watchedDate": "",
                    "watchedDates": [],
                    "provider": prov,
                    "providers": [],
                    "matchBasis": "unmatched",
                    "provenance": [],
                    "status": "NEW_UNLOGGED_WATCH",
                },
            )
            item["provenance"].append(prov_record)
            if prov not in item["providers"]:
                item["providers"].append(prov)
            if dt and dt not in item["watchedDates"]:
                item["watchedDates"].append(dt)
                item["watchedDates"].sort()
                item["watchedDate"] = _best_date(item["watchedDates"])
            all_provider_records.append({**prov_record, "title": clean_title, "bucket": "NEW_UNLOGGED_WATCH", "matchBasis": "unmatched"})

    watchlist_hits = list(watchlist_hits_map.values())
    recovered_dates = list(recovered_dates_map.values())
    already_dated = list(already_dated_map.values())
    unlogged_movies = list(unlogged_map.values())
    ambiguous_matches = list(ambiguous_map.values())

    return {
        "totalParsedRecords": len(all_provider_records),
        "totalParsedMovies": len(watchlist_hits) + len(recovered_dates) + len(already_dated) + len(unlogged_movies),
        "watchlistAlreadySeen": watchlist_hits,
        "recoveredPreDiaryDates": recovered_dates,
        "alreadyInWatched": already_dated,
        "newUnloggedMovies": unlogged_movies,
        "ambiguousMatches": ambiguous_matches,
        "allProviderRecords": all_provider_records,
    }


def preview_apply(report: Dict[str, Any], seed: Dict[str, Any]) -> Dict[str, Any]:
    return {
        "watchlistToMove": [
            {
                "title": r.get("title"),
                "year": r.get("year"),
                "watchedDate": r.get("watchedDate") or "",
                "providers": r.get("providers") or [r.get("provider")],
            }
            for r in report.get("watchlistAlreadySeen", [])
        ],
        "preDiaryDatesToBackfill": [
            {
                "title": r.get("title"),
                "year": r.get("year"),
                "watchedDate": r.get("watchedDate"),
                "providers": r.get("providers") or [r.get("provider")],
            }
            for r in report.get("recoveredPreDiaryDates", [])
            if r.get("watchedDate")
        ],
        "ambiguousSkipped": len(report.get("ambiguousMatches", [])),
        "existingWatchedCount": len(seed.get("watched", [])),
        "existingWatchlistCount": len(seed.get("watchlist", [])),
    }


def _find_seed_match_index(items: List[Dict[str, Any]], rec: Dict[str, Any]) -> Optional[int]:
    tid = _clean_int(rec.get("tmdbId"))
    imdb = _clean_imdb(rec.get("imdbId"))
    nt = norm_title(rec.get("title", ""))
    yr = _clean_int(rec.get("year"))

    for i, item in enumerate(items):
        if tid and _clean_int(item.get("tmdbId")) == tid:
            return i
    for i, item in enumerate(items):
        if imdb and _clean_imdb(item.get("imdbId")) == imdb:
            return i
    if yr is not None:
        for i, item in enumerate(items):
            if norm_title(item.get("title", "")) == nt and _clean_int(item.get("year")) == yr:
                return i
        return None
    matches = [i for i, item in enumerate(items) if norm_title(item.get("title", "")) == nt]
    return matches[0] if len(matches) == 1 else None


def apply_reconciliation(
    report: Dict[str, Any],
    seed_path: Path = SEED_PATH,
    app_seed_path: Optional[Path] = None,
    create_backup: bool = True,
) -> Dict[str, Any]:
    seed = json.loads(seed_path.read_text(encoding="utf-8"))
    watched: List[Dict[str, Any]] = list(seed.get("watched", []))
    watchlist: List[Dict[str, Any]] = list(seed.get("watchlist", []))

    backup_path: Optional[Path] = None
    if create_backup:
        stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        backup_path = seed_path.with_name(f"{seed_path.stem}.bak.{stamp}{seed_path.suffix}")
        shutil.copy2(seed_path, backup_path)

    moved_from_watchlist = 0
    recovered_dates_applied = 0

    for rec in report.get("watchlistAlreadySeen", []):
        wl_idx = _find_seed_match_index(watchlist, rec)
        wl_obj = watchlist.pop(wl_idx) if wl_idx is not None else {}
        if wl_idx is not None:
            moved_from_watchlist += 1

        wd_idx = _find_seed_match_index(watched, rec)
        dt = rec.get("watchedDate") or ""
        if wd_idx is not None:
            if dt and not watched[wd_idx].get("watchedDate"):
                watched[wd_idx]["watchedDate"] = dt
                watched[wd_idx]["userExplicitDate"] = True
        else:
            watched.insert(
                0,
                {
                    "id": wl_obj.get("id") or f"wd_rec_{len(watched) + 1}",
                    "title": wl_obj.get("title") or rec.get("title"),
                    "year": wl_obj.get("year") if wl_obj.get("year") is not None else rec.get("year"),
                    "watchedDate": dt,
                    "letterboxdUri": wl_obj.get("letterboxdUri", ""),
                    "rating": None,
                    "rewatch": False,
                    "tmdbId": wl_obj.get("tmdbId") or rec.get("tmdbId"),
                    "imdbId": wl_obj.get("imdbId") or rec.get("imdbId") or "",
                    "posterUrl": wl_obj.get("posterUrl", ""),
                    "genres": wl_obj.get("genres", []),
                    "runtime": wl_obj.get("runtime"),
                    "tmdbRating": wl_obj.get("tmdbRating"),
                    "tmdbVotes": wl_obj.get("tmdbVotes"),
                    "directors": wl_obj.get("directors", []),
                    "cast": wl_obj.get("cast", []),
                    "podcasts": wl_obj.get("podcasts", []),
                    "reconciledProviders": rec.get("providers") or [],
                    "status": "WATCHED",
                    "userExplicitDate": bool(dt),
                },
            )

    for rec in report.get("recoveredPreDiaryDates", []):
        dt = rec.get("watchedDate") or ""
        if not dt:
            continue
        wd_idx = _find_seed_match_index(watched, rec)
        if wd_idx is not None and not watched[wd_idx].get("watchedDate"):
            watched[wd_idx]["watchedDate"] = dt
            watched[wd_idx]["userExplicitDate"] = True
            watched[wd_idx]["reconciledProviders"] = rec.get("providers") or []
            recovered_dates_applied += 1

    seed["watched"] = watched
    seed["watchlist"] = watchlist
    dated_count = sum(1 for w in watched if str(w.get("watchedDate") or "").strip())
    seed["stats"] = {
        **(seed.get("stats") or {}),
        "watchlistCount": len(watchlist),
        "watchedCount": len(watched),
        "datedDiaryCount": dated_count,
        "preDiaryArchiveCount": len(watched) - dated_count,
    }

    serialized = json.dumps(seed, ensure_ascii=False, separators=(",", ":"))
    seed_path.write_text(serialized, encoding="utf-8")
    if app_seed_path is not None and app_seed_path.parent.exists():
        app_seed_path.write_text(serialized, encoding="utf-8")

    return {
        "movedFromWatchlist": moved_from_watchlist,
        "recoveredDatesApplied": recovered_dates_applied,
        "backupPath": str(backup_path) if backup_path else None,
        "watchedCount": len(watched),
        "watchlistCount": len(watchlist),
    }


def export_letterboxd_csv(report: Dict[str, Any], out_path: Path) -> Path:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    rows_to_write = (
        report["watchlistAlreadySeen"]
        + report["recoveredPreDiaryDates"]
        + report["newUnloggedMovies"]
    )
    with out_path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["Title", "Year", "WatchedDate"])
        for r in rows_to_write:
            writer.writerow([r.get("title") or "", r.get("year") or "", r.get("watchedDate") or ""])
    return out_path


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Cross-reference streaming watch history against Letterboxd Watchlist & Pre-Diary Archive."
    )
    parser.add_argument("files", nargs="*", help="Paths to NetflixViewingHistory.csv, Prime Video JSON/CSV, Apple TV CSV, etc.")
    parser.add_argument("--out", default=str(DEFAULT_OUT_CSV), help="Output path for Letterboxd-compatible import CSV")
    parser.add_argument("--seed", default=str(SEED_PATH), help="Path to streamwise_seed.json")
    parser.add_argument("--app-seed", default=str(APP_SEED_PATH), help="Optional secondary app seed path to keep in sync")
    parser.add_argument("--report-json", default="", help="Optional path to save full JSON reconciliation report with provenance")
    parser.add_argument("--apply", action="store_true", help="Apply Watchlist moves & recovered dates to streamwise_seed.json (with preview + confirmation)")
    parser.add_argument("--yes", action="store_true", help="Confirm --apply without interactive prompt")
    parser.add_argument("--dry-run", action="store_true", help="Preview exact --apply changes without modifying seed files")
    args = parser.parse_args()

    all_entries: List[Dict[str, Any]] = []
    for f_str in args.files:
        p = Path(f_str)
        if p.exists():
            parsed = parse_history_file(p)
            print(f"[Reconciler] Parsed {len(parsed)} candidate movie records from {p.name}")
            all_entries.extend(parsed)
        else:
            print(f"[Reconciler] Warning: input file not found: {p}", file=sys.stderr)

    seed_path = Path(args.seed)
    report = reconcile_entries(all_entries, seed_path=seed_path)
    out_csv = export_letterboxd_csv(report, Path(args.out))
    if args.report_json:
        rp = Path(args.report_json)
        rp.parent.mkdir(parents=True, exist_ok=True)
        rp.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")

    print("[Reconciler] Summary:")
    print(f"  * Total Provider Movie Records: {report['totalParsedRecords']} ({report['totalParsedMovies']} unique matched/unlogged films)")
    print(f"  * Watchlist Movies Already Seen: {len(report['watchlistAlreadySeen'])}")
    print(f"  * Pre-Diary Archive Dates Recovered: {len(report['recoveredPreDiaryDates'])}")
    print(f"  * Unlogged Streaming Movies Found: {len(report['newUnloggedMovies'])}")
    print(f"  * Ambiguous Remake Matches (Skipped): {len(report['ambiguousMatches'])}")
    print(f"  * Letterboxd Import CSV Ready: {out_csv}")

    if args.apply or args.dry_run:
        seed = json.loads(seed_path.read_text(encoding="utf-8"))
        plan = preview_apply(report, seed)
        print("\n[Reconciler] Apply Preview:")
        print(f"  - Move Watchlist -> Watched: {len(plan['watchlistToMove'])}")
        for item in plan["watchlistToMove"]:
            print(f"      * {item['title']} ({item.get('year') or '?'}) [{item.get('watchedDate') or 'no date'}] via {', '.join(item['providers'])}")
        print(f"  - Backfill Pre-Diary Dates: {len(plan['preDiaryDatesToBackfill'])}")
        for item in plan["preDiaryDatesToBackfill"]:
            print(f"      * {item['title']} ({item.get('year') or '?'}) -> {item['watchedDate']} via {', '.join(item['providers'])}")
        print(f"  - Ambiguous Matches Skipped: {plan['ambiguousSkipped']}")

        if args.dry_run:
            print("[Reconciler] Dry run complete — no files modified.")
            return

        if not plan["watchlistToMove"] and not plan["preDiaryDatesToBackfill"]:
            print("[Reconciler] Nothing to apply.")
            return

        confirmed = args.yes
        if not confirmed:
            try:
                ans = input("Apply these changes? [y/N]: ").strip().lower()
                confirmed = ans in ("y", "yes")
            except EOFError:
                confirmed = False

        if not confirmed:
            print("[Reconciler] Apply cancelled — seed files untouched.")
            return

        app_seed = Path(args.app_seed) if args.app_seed else None
        applied = apply_reconciliation(report, seed_path=seed_path, app_seed_path=app_seed)
        print(
            f"[Reconciler] Applied: moved {applied['movedFromWatchlist']} from Watchlist, "
            f"recovered {applied['recoveredDatesApplied']} dates. Backup: {applied['backupPath']}"
        )


if __name__ == "__main__":
    main()
