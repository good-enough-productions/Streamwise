/**
 * StreamWise Companion — Manifest V3 Background Service Worker
 * Manages local Personal Film Graph cache, remote sync (dannyschmidgall.com + Apps Script Ledger),
 * TMDB live enrichment (watch providers, ratings, actor age at release, filmography),
 * local TV Watch Monitor bridge (127.0.0.1:8787), context menus, and Side Panel handoff.
 */
importScripts('../shared/film_engine.js');

const Engine = globalThis.StreamwiseEngine;

const STORAGE_KEYS = {
  SEED: 'sw_seed_v1',
  PODCASTS: 'sw_podcasts_v1',
  LOCAL_STATE: 'sw_local_state_v1',
  SERVICES: 'sw_services_v1',
  CONFIG: 'sw_config_v1',
  TMDB_CACHE: 'sw_tmdb_cache_v1',
  LAST_SYNC: 'sw_last_sync_v1',
  LAST_SCAN: 'sw_last_scan_v1',
};

const TMDB_CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000; // 7 days

let memIndex = null;
let memSeed = null;
let memPodcasts = null;
let memLocalState = null;
let memServices = null;
let memConfig = null;
let memTmdbCache = null;
let initPromise = null;

function defaultLocalState() {
  return {
    watchlistAdded: [],
    watchedAdded: [],
    removedWatchlist: [],
    customPlaylists: [],
    tvQueue: [],
    browserSessions: [],
  };
}

async function ensureInitialized() {
  if (memIndex) return;
  if (initPromise) return initPromise;

  initPromise = (async () => {
    const stored = await chrome.storage.local.get(Object.values(STORAGE_KEYS));

    memConfig = { ...Engine.DEFAULT_CONFIG, ...(stored[STORAGE_KEYS.CONFIG] || {}) };
    memServices =
      Array.isArray(stored[STORAGE_KEYS.SERVICES]) && stored[STORAGE_KEYS.SERVICES].length
        ? stored[STORAGE_KEYS.SERVICES]
        : Engine.DEFAULT_SERVICES.map((s) => ({ ...s }));
    memLocalState = { ...defaultLocalState(), ...(stored[STORAGE_KEYS.LOCAL_STATE] || {}) };
    memTmdbCache = stored[STORAGE_KEYS.TMDB_CACHE] || {};

    memSeed = stored[STORAGE_KEYS.SEED];
    if (!memSeed || !Array.isArray(memSeed.watched)) {
      try {
        const res = await fetch(chrome.runtime.getURL('data/streamwise_seed.json'));
        memSeed = await res.json();
        await chrome.storage.local.set({ [STORAGE_KEYS.SEED]: memSeed });
      } catch (e) {
        console.warn('[StreamWise] Bundled seed load failed:', e);
        memSeed = { watched: [], watchlist: [], playlists: [] };
      }
    }

    memPodcasts = stored[STORAGE_KEYS.PODCASTS];
    if (!memPodcasts || typeof memPodcasts !== 'object') {
      try {
        const res = await fetch(chrome.runtime.getURL('data/podcast_titles.json'));
        memPodcasts = await res.json();
        await chrome.storage.local.set({ [STORAGE_KEYS.PODCASTS]: memPodcasts });
      } catch (e) {
        console.warn('[StreamWise] Bundled podcast catalog load failed:', e);
        memPodcasts = {};
      }
    }

    rebuildIndex();
  })();

  try {
    await initPromise;
  } finally {
    initPromise = null;
  }
}

function rebuildIndex() {
  memIndex = Engine.buildFilmIndex(memSeed, memPodcasts, memLocalState);
}

// ── Install, Context Menus & Periodic Sync ──────────────────────────────────
chrome.runtime.onInstalled.addListener(async () => {
  await ensureInitialized();

  try {
    await chrome.sidePanel.setPanelBehavior({ openPanelOnActionClick: true });
  } catch (e) {
    console.warn('[StreamWise] sidePanel behavior error:', e);
  }

  chrome.contextMenus.removeAll(() => {
    chrome.contextMenus.create({
      id: 'sw_check_selection',
      title: '🎬 Check "%s" in StreamWise',
      contexts: ['selection'],
    });
    chrome.contextMenus.create({
      id: 'sw_up_next_selection',
      title: '⭐ Add "%s" to Up Next (with quote)',
      contexts: ['selection'],
    });
    chrome.contextMenus.create({
      id: 'sw_scan_page',
      title: '🔍 Scan this page for movies (StreamWise)',
      contexts: ['page', 'selection'],
    });
  });

  chrome.alarms.create('sw_periodic_sync', { periodInMinutes: 360 });
  syncRemoteData().catch(() => {});
});

chrome.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === 'sw_periodic_sync') {
    syncRemoteData().catch(() => {});
  }
});

chrome.contextMenus.onClicked.addListener(async (info, tab) => {
  await ensureInitialized();
  const tabId = tab && tab.id;

  if (info.menuItemId === 'sw_check_selection' && info.selectionText) {
    const query = info.selectionText.trim();
    if (tabId) {
      chrome.tabs.sendMessage(tabId, { type: 'SW_SHOW_PEEK_FOR_TEXT', text: query }).catch(() => {});
    }
  } else if (info.menuItemId === 'sw_up_next_selection' && info.selectionText) {
    const parsed = Engine.parseTitleAndYear(info.selectionText.trim());
    const result = await saveToWatchlist({
      title: parsed.title || info.selectionText.trim(),
      year: parsed.year,
      priority: true,
      savedFromUrl: (tab && tab.url) || info.pageUrl || '',
      savedFromTitle: (tab && tab.title) || '',
      savedQuote: info.selectionText.trim(),
    });
    if (tabId) {
      chrome.tabs.sendMessage(tabId, {
        type: 'SW_TOAST',
        text: `⭐ Added "${result.item.title}" to Up Next`,
      }).catch(() => {});
    }
  } else if (info.menuItemId === 'sw_scan_page' && tabId) {
    try {
      await chrome.sidePanel.open({ tabId });
    } catch {}
    setTimeout(() => {
      chrome.runtime.sendMessage({ type: 'SW_TRIGGER_SIDEPANEL_SCAN', tabId }).catch(() => {});
    }, 350);
  }
});

// ── Remote Sync (dannyschmidgall.com + Apps Script Ledger) ──────────────────
function mergeRemoteServices(remoteServices) {
  if (!Array.isArray(remoteServices) || !remoteServices.length) return;
  const byId = new Map(memServices.map((s) => [String(s.id || '').toLowerCase(), s]));
  for (const r of remoteServices) {
    const id = String(r.id || '').toLowerCase();
    if (!id) continue;
    const local = byId.get(id);
    if (local) {
      const rTs = Number(r.updatedAt || 0);
      const lTs = Number(local.updatedAt || 0);
      if (rTs > lTs || (!lTs && rTs > 0)) {
        local.active = Boolean(r.active);
        if (typeof r.monthlyPrice === 'number') local.monthlyPrice = r.monthlyPrice;
        if (r.name) local.name = r.name;
        if (r.color) local.color = r.color;
        local.free = Boolean(r.free || local.monthlyPrice === 0);
        local.updatedAt = rTs;
      }
    } else {
      const defaults = Engine.DEFAULT_SERVICES.find((d) => String(d.id).toLowerCase() === id);
      memServices.push({
        ...(defaults || {}),
        id,
        name: r.name || (defaults && defaults.name) || id,
        monthlyPrice: typeof r.monthlyPrice === 'number' ? r.monthlyPrice : ((defaults && defaults.monthlyPrice) || 0),
        active: Boolean(r.active),
        free: Boolean(r.free || r.monthlyPrice === 0),
        color: r.color || (defaults && defaults.color) || '#38bdf8',
        updatedAt: Number(r.updatedAt || 0),
      });
    }
  }
}

async function pushServicesToLedger(servicesList) {
  if (!memConfig.ledgerUrl || !Array.isArray(servicesList) || !servicesList.length) return null;
  try {
    const res = await fetch(memConfig.ledgerUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'text/plain;charset=utf-8' },
      body: JSON.stringify({ action: 'syncServices', services: servicesList }),
    });
    if (!res.ok) return null;
    const data = await res.json();
    if (data && data.success && Array.isArray(data.services)) {
      mergeRemoteServices(data.services);
      await chrome.storage.local.set({ [STORAGE_KEYS.SERVICES]: memServices });
    }
    return data;
  } catch (e) {
    console.warn('[StreamWise] Service ledger push failed:', e);
    return null;
  }
}

async function syncRemoteData() {
  await ensureInitialized();
  const report = { seedUpdated: false, podcastsUpdated: false, ledgerMerged: 0, errors: [] };

  try {
    const res = await fetch(memConfig.seedUrl, { cache: 'no-store' });
    if (res.ok) {
      const freshSeed = await res.json();
      if (freshSeed && Array.isArray(freshSeed.watched) && freshSeed.watched.length > 0) {
        memSeed = freshSeed;
        await chrome.storage.local.set({ [STORAGE_KEYS.SEED]: memSeed });
        report.seedUpdated = true;
      }
    }
  } catch (e) {
    report.errors.push(`Seed sync: ${e.message}`);
  }

  try {
    const res = await fetch(memConfig.podcastUrl, { cache: 'no-store' });
    if (res.ok) {
      const freshPods = await res.json();
      if (freshPods && typeof freshPods === 'object') {
        memPodcasts = freshPods;
        await chrome.storage.local.set({ [STORAGE_KEYS.PODCASTS]: memPodcasts });
        report.podcastsUpdated = true;
      }
    }
  } catch (e) {
    report.errors.push(`Podcast sync: ${e.message}`);
  }

  // Pull live user additions from Apps Script ledger (respecting watchlist purity: skip bulk Podcast: rows)
  if (memConfig.ledgerUrl) {
    try {
      const [wlRes, wRes, svcRes] = await Promise.all([
        fetch(`${memConfig.ledgerUrl}?action=getWatchlist`).then((r) => (r.ok ? r.json() : null)).catch(() => null),
        fetch(`${memConfig.ledgerUrl}?action=getWatched`).then((r) => (r.ok ? r.json() : null)).catch(() => null),
        fetch(`${memConfig.ledgerUrl}?action=getServices`).then((r) => (r.ok ? r.json() : null)).catch(() => null),
      ]);

      if (svcRes && svcRes.success && Array.isArray(svcRes.services)) {
        if (svcRes.services.length > 0) {
          mergeRemoteServices(svcRes.services);
          await chrome.storage.local.set({ [STORAGE_KEYS.SERVICES]: memServices });
        } else {
          await pushServicesToLedger(memServices);
        }
      }

      if (wlRes && wlRes.success && Array.isArray(wlRes.items)) {
        const existingNorms = new Set(memLocalState.watchlistAdded.map((x) => Engine.normalizeTitle(x.title)));
        for (const item of wlRes.items) {
          const src = String(item.source || '');
          const st = String(item.status || '').toUpperCase();
          if (st === 'WATCHED' || src.toLowerCase().includes('gemini spark podcast')) continue;
          const norm = Engine.normalizeTitle(item.title);
          if (!norm || existingNorms.has(norm)) continue;
          existingNorms.add(norm);
          memLocalState.watchlistAdded.push({
            title: item.title,
            year: item.year ? Number(item.year) : null,
            tmdbId: item.tmdbId ? Number(item.tmdbId) : null,
            addedDate: item.addedDate || new Date().toISOString().slice(0, 10),
            priority: st === 'UP_NEXT' || src.toLowerCase().includes('up next'),
            status: st === 'UP_NEXT' ? 'UP_NEXT' : 'WATCHLIST',
            notes: item.notes || '',
            savedFromUrl: src.startsWith('http') ? src : '',
          });
          report.ledgerMerged += 1;
        }
      }

      if (wRes && wRes.success && Array.isArray(wRes.items)) {
        const existingW = new Set(memLocalState.watchedAdded.map((x) => Engine.normalizeTitle(x.title || x.name)));
        for (const item of wRes.items) {
          const title = item.name || item.title;
          const norm = Engine.normalizeTitle(title);
          if (!norm || existingW.has(norm)) continue;
          existingW.add(norm);
          memLocalState.watchedAdded.push({
            title,
            year: item.year ? Number(item.year) : null,
            watchedDate: item.date || new Date().toISOString().slice(0, 10),
            rating: item.rating || null,
            rewatch: Boolean(item.rewatch),
            provider: item.provider || '',
            notes: item.notes || '',
            letterboxdUri: item.letterboxdUri || '',
          });
          report.ledgerMerged += 1;
        }
      }
      await chrome.storage.local.set({ [STORAGE_KEYS.LOCAL_STATE]: memLocalState });
    } catch (e) {
      report.errors.push(`Ledger sync: ${e.message}`);
    }
  }

  rebuildIndex();
  const syncedAt = new Date().toISOString();
  await chrome.storage.local.set({ [STORAGE_KEYS.LAST_SYNC]: syncedAt });
  return { ...report, syncedAt, counts: memIndex.counts };
}

// ── TMDB Live Enrichment + 7-Day Local Cache ────────────────────────────────
async function tmdbFetch(path, params = {}) {
  await ensureInitialized();
  const apiKey = memConfig.tmdbKey || Engine.DEFAULT_CONFIG.tmdbKey;
  if (!apiKey) throw new Error('Missing TMDB API key');

  const qs = new URLSearchParams({ api_key: apiKey, ...params });
  const cacheKey = `${path}?${qs.toString().replace(apiKey, 'KEY')}`;
  const cached = memTmdbCache[cacheKey];
  if (cached && Date.now() - cached.ts < TMDB_CACHE_TTL_MS) {
    return cached.data;
  }

  const res = await fetch(`https://api.themoviedb.org/3${path}?${qs.toString()}`);
  if (!res.ok) throw new Error(`TMDB HTTP ${res.status}`);
  const data = await res.json();

  // Keep cache bounded (~600 entries max)
  const keys = Object.keys(memTmdbCache);
  if (keys.length > 600) {
    keys.sort((a, b) => (memTmdbCache[a].ts || 0) - (memTmdbCache[b].ts || 0));
    for (const k of keys.slice(0, 120)) delete memTmdbCache[k];
  }
  memTmdbCache[cacheKey] = { ts: Date.now(), data };
  chrome.storage.local.set({ [STORAGE_KEYS.TMDB_CACHE]: memTmdbCache }).catch(() => {});
  return data;
}

async function enrichMovie({ title, year, tmdbId, imdbId, strictMatch = false }) {
  await ensureInitialized();
  const personal = Engine.lookupFilm(memIndex, { title, year, tmdbId });
  let resolvedId = tmdbId || (personal && personal.tmdbId) || null;

  try {
    if (!resolvedId && imdbId) {
      const found = await tmdbFetch(`/find/${encodeURIComponent(imdbId)}`, { external_source: 'imdb_id' });
      const mv = found && Array.isArray(found.movie_results) && found.movie_results[0];
      if (mv) resolvedId = mv.id;
    }
    if (!resolvedId && title) {
      const parsed = Engine.parseTitleAndYear(title);
      const queryTitle = parsed.title || title;
      const targetYear = year || parsed.year || null;
      const searchParams = { query: queryTitle, include_adult: 'false' };
      if (targetYear) searchParams.year = String(targetYear);
      const search = await tmdbFetch('/search/movie', searchParams);
      let results = (search && search.results) || [];
      if (!results.length && searchParams.year) {
        delete searchParams.year;
        const retry = await tmdbFetch('/search/movie', searchParams);
        results = (retry && retry.results) || [];
      }
      if (results.length) {
        const targetNorm = Engine.normalizeTitle(queryTitle);
        const targetNoArt = Engine.stripLeadingArticle(targetNorm);
        const exact = results.find((r) => {
          const rNorm = Engine.normalizeTitle(r.title);
          const origNorm = Engine.normalizeTitle(r.original_title);
          return (
            rNorm === targetNorm ||
            origNorm === targetNorm ||
            (targetNoArt.length >= 4 &&
              (Engine.stripLeadingArticle(rNorm) === targetNoArt ||
                Engine.stripLeadingArticle(origNorm) === targetNoArt))
          );
        });
        if (strictMatch) {
          if (exact && (targetYear || exact.release_date || exact.vote_count >= 1 || exact.popularity >= 0.5)) {
            resolvedId = exact.id;
          }
        } else {
          resolvedId = (exact || results[0]).id;
        }
      }
    }
  } catch (e) {
    console.warn('[StreamWise] TMDB resolve warning:', e.message);
  }

  let tmdb = null;
  let providers = Engine.classifyProviders(null, memServices);

  if (resolvedId) {
    try {
      const detail = await tmdbFetch(`/movie/${resolvedId}`, {
        append_to_response: 'watch/providers,credits,external_ids',
      });
      const region = memConfig.region || 'US';
      const usWatch = detail && detail['watch/providers'] && detail['watch/providers'].results && detail['watch/providers'].results[region];
      providers = Engine.classifyProviders(usWatch, memServices);

      const directors = ((detail.credits && detail.credits.crew) || [])
        .filter((c) => c.job === 'Director')
        .map((c) => c.name);
      const cast = ((detail.credits && detail.credits.cast) || []).slice(0, 12).map((c) => ({
        id: c.id,
        name: c.name,
        character: c.character || '',
        profilePath: c.profile_path ? `https://image.tmdb.org/t/p/w185${c.profile_path}` : null,
      }));

      tmdb = {
        tmdbId: detail.id,
        imdbId: (detail.external_ids && detail.external_ids.imdb_id) || detail.imdb_id || imdbId || null,
        title: detail.title,
        year: detail.release_date ? parseInt(detail.release_date.slice(0, 4), 10) : year || null,
        releaseDate: detail.release_date || null,
        runtime: detail.runtime || null,
        voteAverage: detail.vote_average ? Number(detail.vote_average.toFixed(1)) : null,
        voteCount: detail.vote_count || 0,
        overview: detail.overview || '',
        genres: (detail.genres || []).map((g) => g.name),
        posterUrl: detail.poster_path ? `https://image.tmdb.org/t/p/w342${detail.poster_path}` : (personal && personal.posterUrl),
        directors,
        cast,
      };
    } catch (e) {
      console.warn('[StreamWise] TMDB detail warning:', e.message);
    }
  }

  // Re-run personal lookup with resolved TMDB ID + canonical title if we got better info
  const finalPersonal = Engine.lookupFilm(memIndex, {
    title: (tmdb && tmdb.title) || title,
    year: (tmdb && tmdb.year) || year,
    tmdbId: resolvedId,
  });

  return {
    personal: finalPersonal,
    tmdb,
    providers,
  };
}

/**
 * Compute Actor Ages at Release for a movie's cast (or specific actor names on IMDb/Wikipedia/Letterboxd).
 */
async function getActorAgesForMovie({ title, year, tmdbId, imdbId, actorNames }) {
  const enriched = await enrichMovie({ title, year, tmdbId, imdbId });
  const releaseDate = (enriched.tmdb && enriched.tmdb.releaseDate) || (year ? `${year}-06-15` : null);
  if (!releaseDate) return { releaseDate: null, ages: {} };

  const castList = (enriched.tmdb && enriched.tmdb.cast) || [];
  const castByNorm = new Map(castList.map((c) => [Engine.normalizeTitle(c.name), c]));
  const targets = Array.isArray(actorNames) && actorNames.length
    ? actorNames.slice(0, 14)
    : castList.slice(0, 10).map((c) => c.name);

  const ages = {};
  await Promise.all(
    targets.map(async (name) => {
      try {
        const norm = Engine.normalizeTitle(name);
        let personId = castByNorm.get(norm) && castByNorm.get(norm).id;
        if (!personId) {
          const sr = await tmdbFetch('/search/person', { query: name });
          if (sr && sr.results && sr.results[0]) personId = sr.results[0].id;
        }
        if (!personId) return;
        const person = await tmdbFetch(`/person/${personId}`);
        const calc = Engine.calculateActorAgeAtRelease(person.birthday, releaseDate);
        if (calc) {
          ages[name] = {
            ...calc,
            birthday: person.birthday,
            personId,
          };
        }
      } catch {}
    })
  );

  return { releaseDate, tmdbId: enriched.tmdb && enriched.tmdb.tmdbId, ages };
}

/**
 * Actor Filmography & Personal Blind Spots ("You've seen 9 of their films · Top blind spot: Heat")
 */
async function enrichActor({ name, imdbId }) {
  await ensureInitialized();
  let personId = null;
  let person = null;

  try {
    if (imdbId) {
      const found = await tmdbFetch(`/find/${encodeURIComponent(imdbId)}`, { external_source: 'imdb_id' });
      const p = found && Array.isArray(found.person_results) && found.person_results[0];
      if (p) personId = p.id;
    }
    if (!personId && name) {
      const sr = await tmdbFetch('/search/person', { query: name });
      if (sr && sr.results && sr.results[0]) personId = sr.results[0].id;
    }
    if (personId) {
      person = await tmdbFetch(`/person/${personId}`, { append_to_response: 'movie_credits' });
    }
  } catch (e) {
    console.warn('[StreamWise] Actor enrich error:', e.message);
  }

  if (!person) return { found: false, name };

  const castCredits = (person.movie_credits && person.movie_credits.cast) || [];
  const crewCredits = ((person.movie_credits && person.movie_credits.crew) || []).filter((c) => c.job === 'Director');
  const combined = person.known_for_department === 'Directing' && crewCredits.length >= 3 ? crewCredits : castCredits;
  const summary = Engine.summarizeActorFilmography(memIndex, combined);

  // Enrich top 3 blind spots with live streaming availability
  const topBlindSpots = await Promise.all(
    summary.blindSpots.slice(0, 3).map(async (b) => {
      try {
        if (!b.tmdbId) return b;
        const detail = await tmdbFetch(`/movie/${b.tmdbId}/watch/providers`);
        const us = detail && detail.results && detail.results[memConfig.region || 'US'];
        return { ...b, providers: Engine.classifyProviders(us, memServices) };
      } catch {
        return b;
      }
    })
  );

  return {
    found: true,
    personId: person.id,
    name: person.name,
    birthday: person.birthday || null,
    knownFor: person.known_for_department || 'Acting',
    profileUrl: person.profile_path ? `https://image.tmdb.org/t/p/w185${person.profile_path}` : null,
    seenCount: summary.seenCount,
    totalCredits: summary.totalCredits,
    seenTop: summary.seenTop,
    blindSpots: [...topBlindSpots, ...summary.blindSpots.slice(3)],
  };
}

// ── Two-Way Actions (Watchlist, Up Next, Watched, Custom Playlists, TV Bridge) ──
async function saveToWatchlist(payload) {
  await ensureInitialized();
  const title = (payload.title || '').trim();
  if (!title) throw new Error('Missing title');
  const norm = Engine.normalizeTitle(title);

  const item = {
    title,
    year: payload.year ? Number(payload.year) : null,
    tmdbId: payload.tmdbId ? Number(payload.tmdbId) : null,
    posterUrl: payload.posterUrl || null,
    letterboxdUri: payload.letterboxdUri || null,
    addedDate: new Date().toISOString().slice(0, 10),
    priority: Boolean(payload.priority),
    status: payload.priority ? 'UP_NEXT' : 'WATCHLIST',
    savedQuote: (payload.savedQuote || '').trim(),
    savedFromUrl: (payload.savedFromUrl || '').trim(),
    savedFromTitle: (payload.savedFromTitle || '').trim(),
    notes: buildProvenanceNotes(payload),
    services: Array.isArray(payload.services) ? payload.services : [],
  };

  memLocalState.removedWatchlist = (memLocalState.removedWatchlist || []).filter((x) => Engine.normalizeTitle(x) !== norm);
  memLocalState.watchlistAdded = (memLocalState.watchlistAdded || []).filter((x) => Engine.normalizeTitle(x.title) !== norm);
  memLocalState.watchlistAdded.unshift(item);

  await chrome.storage.local.set({ [STORAGE_KEYS.LOCAL_STATE]: memLocalState });
  rebuildIndex();

  let ledgerSynced = false;
  if (memConfig.ledgerUrl) {
    try {
      const res = await fetch(memConfig.ledgerUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'text/plain;charset=utf-8' },
        body: JSON.stringify({
          action: 'addWatchlistItem',
          item: {
            title: item.title,
            year: item.year || '',
            tmdbId: item.tmdbId || '',
            source: item.savedFromUrl || 'StreamWise Extension',
            notes: item.notes,
            addedDate: item.addedDate,
            status: item.status,
            providerIds: item.services.join(','),
          },
        }),
      });
      ledgerSynced = res.ok;
    } catch (e) {
      console.warn('[StreamWise] Ledger write warning:', e.message);
    }
  }

  return { success: true, item, ledgerSynced, counts: memIndex.counts };
}

function buildProvenanceNotes(payload) {
  const parts = [];
  if (payload.notes) parts.push(String(payload.notes).trim());
  if (payload.savedQuote) parts.push(`"${String(payload.savedQuote).trim().slice(0, 180)}"`);
  if (payload.savedFromTitle) parts.push(`via ${String(payload.savedFromTitle).trim().slice(0, 80)}`);
  else if (payload.savedFromUrl) {
    try {
      parts.push(`via ${new URL(payload.savedFromUrl).hostname}`);
    } catch {}
  }
  return parts.join(' — ');
}

async function logWatched(payload) {
  await ensureInitialized();
  const title = (payload.title || payload.name || '').trim();
  if (!title) throw new Error('Missing title');
  const norm = Engine.normalizeTitle(title);

  const item = {
    title,
    year: payload.year ? Number(payload.year) : null,
    tmdbId: payload.tmdbId ? Number(payload.tmdbId) : null,
    posterUrl: payload.posterUrl || null,
    watchedDate: payload.date || new Date().toISOString().slice(0, 10),
    rating: payload.rating != null && payload.rating !== '' ? Number(payload.rating) : null,
    rewatch: Boolean(payload.rewatch),
    provider: payload.provider || '',
    durationMinutes: Number(payload.durationMinutes || 115),
    notes: payload.notes || '',
    letterboxdUri: payload.letterboxdUri || '',
  };

  memLocalState.watchedAdded = (memLocalState.watchedAdded || []).filter((x) => Engine.normalizeTitle(x.title) !== norm);
  memLocalState.watchedAdded.unshift(item);
  memLocalState.watchlistAdded = (memLocalState.watchlistAdded || []).filter((x) => Engine.normalizeTitle(x.title) !== norm);
  if (!memLocalState.removedWatchlist.includes(norm)) {
    memLocalState.removedWatchlist.push(norm);
  }

  await chrome.storage.local.set({ [STORAGE_KEYS.LOCAL_STATE]: memLocalState });
  rebuildIndex();

  let ledgerSynced = false;
  if (memConfig.ledgerUrl) {
    try {
      const res = await fetch(memConfig.ledgerUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'text/plain;charset=utf-8' },
        body: JSON.stringify({
          action: 'logWatched',
          item: {
            name: item.title,
            year: item.year || '',
            date: item.watchedDate,
            letterboxdUri: item.letterboxdUri,
            rating: item.rating,
            rewatch: item.rewatch,
            provider: item.provider,
            durationMinutes: item.durationMinutes,
            notes: item.notes,
          },
        }),
      });
      ledgerSynced = res.ok;
    } catch (e) {
      console.warn('[StreamWise] Ledger logWatched warning:', e.message);
    }
  }

  return { success: true, item, ledgerSynced, counts: memIndex.counts };
}

async function saveCustomPlaylist({ title, sourceUrl, items }) {
  await ensureInitialized();
  const cleanTitle = (title || 'Saved Page Playlist').trim().slice(0, 80);
  const id = 'ext_' + Date.now().toString(36);
  const playlist = {
    id,
    title: cleanTitle,
    subtitle: `${(items || []).length} Films · Saved from Web`,
    category: 'CUSTOM',
    iconEmoji: '🔖',
    sourceUrl: sourceUrl || '',
    isCustom: true,
    createdAt: new Date().toISOString(),
    items: (items || []).map((m, idx) => ({
      title: m.title,
      year: m.year || null,
      tmdbId: m.tmdbId || null,
      posterUrl: m.posterUrl || null,
      rank: idx + 1,
      note: m.snippet || '',
    })),
  };

  memLocalState.customPlaylists = [playlist, ...(memLocalState.customPlaylists || [])].slice(0, 40);
  await chrome.storage.local.set({ [STORAGE_KEYS.LOCAL_STATE]: memLocalState });
  rebuildIndex();
  return { success: true, playlist, counts: memIndex.counts };
}

async function throwToTv({ title, year, provider, url, targetTv }) {
  await ensureInitialized();
  const entry = {
    title,
    year: year || null,
    provider: provider || 'Streaming',
    url: url || '',
    target_tv: targetTv || 'living_room',
    source: 'chrome-extension',
    queuedAt: new Date().toISOString(),
  };

  memLocalState.tvQueue = [entry, ...(memLocalState.tvQueue || [])].slice(0, 20);
  await chrome.storage.local.set({ [STORAGE_KEYS.LOCAL_STATE]: memLocalState });

  // 1. Primary: $0/mo Cloud TV Queue (syncs straight to TV "Sent to TV" shelf with zero PC script)
  let cloudSynced = false;
  if (memConfig.ledgerUrl) {
    try {
      const res = await fetch(memConfig.ledgerUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'text/plain;charset=utf-8' },
        body: JSON.stringify({ action: 'enqueueTv', item: entry }),
      });
      cloudSynced = res.ok;
    } catch (e) {
      console.warn('[StreamWise] Cloud TV queue fallback:', e.message);
    }
  }

  // 2. Optional Smart Home power-up: local LAN TV Bridge (Home Assistant input switch)
  let bridgeResult = null;
  let bridgeReachable = false;
  try {
    const res = await fetch(`${memConfig.tvBridgeUrl}/throw-to-tv`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(entry),
    });
    if (res.ok) {
      bridgeResult = await res.json();
      bridgeReachable = true;
    }
  } catch (e) {
    console.warn('[StreamWise] Optional Smart Home TV bridge not running:', e.message);
  }

  return { success: true, entry, cloudSynced, bridgeReachable, bridgeResult };
}

async function reportBrowserSession({ provider, title, durationMins, completed }) {
  await ensureInitialized();
  const entry = {
    tv_app: `${provider} (Browser)`,
    provider,
    title: title || '',
    duration_mins: Math.max(1, Number(durationMins || 1)),
    tv_off: Boolean(completed),
    timestamp: new Date().toISOString(),
  };

  memLocalState.browserSessions = [entry, ...(memLocalState.browserSessions || [])].slice(0, 50);
  await chrome.storage.local.set({ [STORAGE_KEYS.LOCAL_STATE]: memLocalState });

  let bridgeSynced = false;
  try {
    const res = await fetch(`${memConfig.tvBridgeUrl}/browser-session`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(entry),
    });
    bridgeSynced = res.ok;
  } catch {}

  return { success: true, entry, bridgeSynced };
}

async function checkTvBridgeHealth() {
  await ensureInitialized();
  try {
    const res = await fetch(`${memConfig.tvBridgeUrl}/health`, { cache: 'no-store' });
    if (!res.ok) return { online: false };
    const data = await res.json();
    return { online: true, data };
  } catch {
    return { online: false };
  }
}

/**
 * Filter personal Watchlist / Up Next / Playlists for a specific streaming service (Anti-Scroll Overlay).
 * Checks cached TMDB providers + enriches top watchlist items lazily.
 */
async function getMoviesForStreamingService(serviceId) {
  await ensureInitialized();
  const svc = memServices.find((s) => s.id === serviceId);
  if (!svc) return { service: null, items: [], swapNudge: '' };

  const watchlistItems = Array.from(memIndex.watchlistByNorm.values());
  const matches = [];
  const toCheck = [];

  for (const wl of watchlistItems) {
    if (Array.isArray(wl.services) && wl.services.some((s) => String(s).toLowerCase().includes(serviceId))) {
      matches.push({ ...wl, matchSource: 'watchlist' });
    } else {
      toCheck.push(wl);
    }
  }

  // Enrich up to 18 watchlist items using cached/live TMDB providers so the overlay is genuinely useful
  const batch = toCheck.slice(0, 18);
  await Promise.all(
    batch.map(async (wl) => {
      try {
        const res = await enrichMovie({ title: wl.title, year: wl.year, tmdbId: wl.tmdbId });
        const allProvs = [...(res.providers.onActiveSubs || []), ...(res.providers.onPausedSubs || [])];
        if (allProvs.some((p) => p.id === serviceId)) {
          matches.push({
            ...wl,
            posterUrl: (res.tmdb && res.tmdb.posterUrl) || wl.posterUrl,
            tmdbId: (res.tmdb && res.tmdb.tmdbId) || wl.tmdbId,
            voteAverage: res.tmdb && res.tmdb.voteAverage,
            runtime: res.tmdb && res.tmdb.runtime,
            playlists: (res.personal && res.personal.playlists) || [],
            podcasts: (res.personal && res.personal.podcasts) || [],
            matchSource: 'tmdb',
          });
        }
      } catch {}
    })
  );

  // Also grab top unseen podcast/curated highlights that match cached providers
  const seenNorms = new Set(matches.map((m) => Engine.normalizeTitle(m.title)));
  let swapNudge = '';
  if (!svc.active) {
    swapNudge = `${svc.name} is marked Paused ($${svc.monthlyPrice}/mo) · ${matches.length} from your watchlist are waiting here.`;
  } else if (matches.length <= 2 && !svc.free) {
    swapNudge = `Only ${matches.length} watchlist picks left on ${svc.name} — strong candidate to pause next billing cycle!`;
  } else if (matches.length > 0) {
    swapNudge = `${matches.length} of your personal picks are ready on ${svc.name} — skip the homepage scroll.`;
  }

  return {
    service: svc,
    items: matches.sort((a, b) => (b.priority ? 1 : 0) - (a.priority ? 1 : 0)),
    totalWatchlistChecked: watchlistItems.length,
    swapNudge,
  };
}

async function verifyCandidatesAndMerge(scan, candidates) {
  const toCheck = (candidates || []).slice(0, 25);
  const seenTmdbIds = new Set();
  const seenNorms = new Set();

  for (const bucket of [scan.upNextOrWatchlist || [], scan.onListsOrPodcasts || [], scan.watched || []]) {
    for (const m of bucket) {
      if (m.tmdb && m.tmdb.id) seenTmdbIds.add(m.tmdb.id);
      if (m.tmdbId) seenTmdbIds.add(m.tmdbId);
      if (m.norm) seenNorms.add(m.norm);
    }
  }

  const verifiedCandidates = Array.isArray(scan.verifiedCandidates) ? [...scan.verifiedCandidates] : [];
  for (const vc of verifiedCandidates) {
    if (vc.tmdb && vc.tmdb.id) seenTmdbIds.add(vc.tmdb.id);
    if (vc.norm) seenNorms.add(vc.norm);
  }

  for (let i = 0; i < toCheck.length; i += 5) {
    const batch = toCheck.slice(i, i + 5);
    const results = await Promise.all(
      batch.map(async (c) => {
        try {
          const en = await enrichMovie({ title: c.title, year: c.year, strictMatch: true });
          return en && en.tmdb && en.tmdb.id ? { c, en } : null;
        } catch {
          return null;
        }
      })
    );
    for (const hit of results) {
      if (!hit) continue;
      const { c, en } = hit;
      const tmdbId = en.tmdb.id;
      const personal = Engine.lookupFilm(memIndex, { title: en.tmdb.title, year: en.tmdb.year, tmdbId });
      const norm = personal.norm || Engine.normalizeTitle(en.tmdb.title);
      if (seenTmdbIds.has(tmdbId) || seenNorms.has(norm)) continue;
      seenTmdbIds.add(tmdbId);
      seenNorms.add(norm);

      const card = {
        ...personal,
        title: personal.matched ? personal.title : en.tmdb.title,
        year: en.tmdb.year || personal.year || c.year,
        tmdbId,
        tmdb: en.tmdb,
        providers: en.providers,
        posterUrl: en.tmdb.posterUrl,
        snippet: c.snippet || '',
        aiDiscovered: Boolean(c.aiDiscovered),
      };

      if (personal.matched) {
        if (personal.status === 'WATCHED') scan.watched.push(card);
        else if (personal.status === 'UP_NEXT' || personal.status === 'WATCHLIST') scan.upNextOrWatchlist.push(card);
        else scan.onListsOrPodcasts.push(card);
      } else {
        verifiedCandidates.push(card);
      }
    }
  }

  scan.verifiedCandidates = verifiedCandidates;
  scan.unindexedCandidates = [];
  scan.totalMatched = (scan.upNextOrWatchlist || []).length + (scan.onListsOrPodcasts || []).length + (scan.watched || []).length;
  return scan;
}

// ── Message Router ──────────────────────────────────────────────────────────
chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  handleMessage(msg, sender)
    .then((res) => sendResponse(res))
    .catch((err) => sendResponse({ error: err.message || String(err) }));
  return true; // keep channel open for async response
});

async function handleMessage(msg, sender) {
  await ensureInitialized();

  switch (msg.type) {
    case 'SW_GET_BOOTSTRAP': {
      const stored = await chrome.storage.local.get([STORAGE_KEYS.LAST_SYNC]);
      return {
        counts: memIndex.counts,
        services: memServices,
        config: memConfig,
        lastSync: stored[STORAGE_KEYS.LAST_SYNC] || null,
        username: memIndex.username,
        playlists: memIndex.playlists.map((p) => ({
          id: p.id,
          title: p.title,
          subtitle: p.subtitle,
          category: p.category,
          iconEmoji: p.iconEmoji,
          isCustom: p.isCustom,
          sourceUrl: p.sourceUrl,
          itemCount: p.itemCount,
          watchedCount: p.items.filter((i) => memIndex.watchedByNorm.has(Engine.normalizeTitle(i.title))).length,
        })),
        watchlist: Array.from(memIndex.watchlistByNorm.values()),
        tvQueue: memLocalState.tvQueue || [],
      };
    }

    case 'SW_LOOKUP_LOCAL': {
      const hit = Engine.lookupFilm(memIndex, msg.query || {});
      return { personal: hit, config: memConfig, services: memServices };
    }

    case 'SW_LOOKUP_BATCH': {
      const queries = Array.isArray(msg.queries) ? msg.queries : [];
      const results = queries.map((q) => Engine.lookupFilm(memIndex, q));
      return { results };
    }

    case 'SW_ENRICH_MOVIE':
      return await enrichMovie(msg.query || {});

    case 'SW_ACTOR_AGES':
      return await getActorAgesForMovie(msg.query || {});

    case 'SW_ENRICH_ACTOR':
      return await enrichActor(msg.query || {});

    case 'SW_MATCH_PODCAST_EPISODES': {
      const titles = Array.isArray(msg.titles) ? msg.titles : [];
      const matches = titles.map((t) => Engine.matchPodcastEpisode(memIndex, t));
      return { matches };
    }

    case 'SW_SCAN_PAGE_TEXT': {
      const scan = Engine.scanPageText(memIndex, msg.payload || {});
      // Enrich unseen personal matches with TMDB ID + live streaming providers
      const enrichTargets = [...scan.upNextOrWatchlist, ...scan.onListsOrPodcasts].slice(0, 15);
      await Promise.all(
        enrichTargets.map(async (item) => {
          try {
            const en = await enrichMovie({ title: item.title, year: item.year, tmdbId: item.tmdbId, strictMatch: true });
            item.providers = en.providers;
            item.tmdb = en.tmdb;
            if (en.tmdb && en.tmdb.id) item.tmdbId = en.tmdb.id;
            if (!item.posterUrl && en.tmdb && en.tmdb.posterUrl) item.posterUrl = en.tmdb.posterUrl;
            if (!item.year && en.tmdb && en.tmdb.year) item.year = en.tmdb.year;
          } catch {}
        })
      );
      await verifyCandidatesAndMerge(scan, scan.unindexedCandidates);
      await chrome.storage.local.set({
        [STORAGE_KEYS.LAST_SCAN]: {
          url: (msg.payload && msg.payload.url) || '',
          pageTitle: (msg.payload && msg.payload.pageTitle) || '',
          scannedAt: new Date().toISOString(),
          scan,
        },
      });
      return { scan };
    }

    case 'SW_VERIFY_CANDIDATES_TMDB': {
      const cands = (msg.candidates || []).slice(0, 25);
      const verified = [];
      for (const c of cands) {
        try {
          const en = await enrichMovie({ title: c.title, year: c.year, strictMatch: true });
          if (en.tmdb && en.tmdb.id) {
            verified.push({
              ...en.personal,
              tmdbId: en.tmdb.id,
              tmdb: en.tmdb,
              providers: en.providers,
              posterUrl: en.tmdb.posterUrl,
              year: en.tmdb.year,
              snippet: c.snippet || '',
            });
          }
        } catch {}
      }
      return { verified };
    }

    case 'SW_MERGE_AI_EXTRACTIONS': {
      const items = Array.isArray(msg.items) ? msg.items : [];
      const baseScan = msg.baseScan || {
        totalMatched: 0,
        upNextOrWatchlist: [],
        onListsOrPodcasts: [],
        watched: [],
        verifiedCandidates: [],
        unindexedCandidates: [],
      };
      const pageText = String(msg.pageText || '');

      const merged = {
        totalMatched: baseScan.totalMatched || 0,
        upNextOrWatchlist: [...(baseScan.upNextOrWatchlist || [])],
        onListsOrPodcasts: [...(baseScan.onListsOrPodcasts || [])],
        watched: [...(baseScan.watched || [])],
        verifiedCandidates: [...(baseScan.verifiedCandidates || [])],
        unindexedCandidates: [],
      };

      const beforeTotal =
        merged.upNextOrWatchlist.length +
        merged.onListsOrPodcasts.length +
        merged.watched.length +
        merged.verifiedCandidates.length;

      const formatted = items
        .map((rawItem) => ({
          title: String((rawItem && rawItem.title) || '').trim(),
          year: rawItem && rawItem.year ? parseInt(rawItem.year, 10) : null,
          snippet:
            Engine.extractQuoteAround(pageText, String((rawItem && rawItem.title) || '').trim()) ||
            (rawItem && rawItem.snippet) ||
            '',
          aiDiscovered: true,
        }))
        .filter((x) => x.title.length >= 2);

      await verifyCandidatesAndMerge(merged, formatted);

      const afterTotal =
        merged.upNextOrWatchlist.length +
        merged.onListsOrPodcasts.length +
        merged.watched.length +
        merged.verifiedCandidates.length;
      merged.aiAddedCount = Math.max(0, afterTotal - beforeTotal);
      return { scan: merged };
    }

    case 'SW_SEARCH_ALL': {
      const q = String(msg.query || '').trim();
      if (!q) return { movies: [], actors: [] };
      const [mRes, pRes] = await Promise.all([
        tmdbFetch('/search/movie', { query: q, include_adult: 'false' }).catch(() => ({ results: [] })),
        tmdbFetch('/search/person', { query: q, include_adult: 'false' }).catch(() => ({ results: [] })),
      ]);
      const movies = ((mRes && mRes.results) || []).slice(0, 8).map((m) => {
        const year = m.release_date ? parseInt(m.release_date.slice(0, 4), 10) : null;
        const personal = Engine.lookupFilm(memIndex, { title: m.title, year, tmdbId: m.id });
        return {
          tmdbId: m.id,
          title: m.title,
          year,
          voteAverage: m.vote_average ? Number(m.vote_average.toFixed(1)) : null,
          posterUrl: m.poster_path ? `https://image.tmdb.org/t/p/w185${m.poster_path}` : null,
          personal,
        };
      });
      const actors = ((pRes && pRes.results) || []).slice(0, 4).map((p) => ({
        personId: p.id,
        name: p.name,
        knownFor: p.known_for_department || 'Acting',
        profileUrl: p.profile_path ? `https://image.tmdb.org/t/p/w185${p.profile_path}` : null,
      }));
      return { movies, actors };
    }

    case 'SW_SAVE_WATCHLIST':
      return await saveToWatchlist(msg.payload || {});

    case 'SW_LOG_WATCHED':
      return await logWatched(msg.payload || {});

    case 'SW_SAVE_CUSTOM_PLAYLIST':
      return await saveCustomPlaylist(msg.payload || {});

    case 'SW_THROW_TO_TV':
      return await throwToTv(msg.payload || {});

    case 'SW_BROWSER_SESSION':
      return await reportBrowserSession(msg.payload || {});

    case 'SW_TV_BRIDGE_HEALTH':
      return await checkTvBridgeHealth();

    case 'SW_GET_SERVICE_OVERLAY':
      return await getMoviesForStreamingService(msg.serviceId);

    case 'SW_SYNC_NOW':
      return await syncRemoteData();

    case 'SW_SAVE_SERVICES': {
      if (Array.isArray(msg.services)) {
        memServices = msg.services;
        await chrome.storage.local.set({ [STORAGE_KEYS.SERVICES]: memServices });
        pushServicesToLedger(memServices).catch(() => {});
      }
      return { success: true, services: memServices };
    }

    case 'SW_RESET_SERVICES': {
      const now = Date.now();
      memServices = Engine.DEFAULT_SERVICES.map((s) => ({ ...s, updatedAt: now }));
      await chrome.storage.local.set({ [STORAGE_KEYS.SERVICES]: memServices });
      pushServicesToLedger(memServices).catch(() => {});
      return { success: true, services: memServices };
    }

    case 'SW_SAVE_CONFIG': {
      memConfig = { ...memConfig, ...(msg.config || {}) };
      await chrome.storage.local.set({ [STORAGE_KEYS.CONFIG]: memConfig });
      return { success: true, config: memConfig };
    }

    case 'SW_OPEN_SIDEPANEL': {
      const tabId = (sender && sender.tab && sender.tab.id) || msg.tabId;
      if (tabId) {
        try {
          await chrome.sidePanel.open({ tabId });
        } catch (e) {
          return { opened: false, error: e.message };
        }
      }
      if (msg.context) {
        setTimeout(() => {
          chrome.runtime.sendMessage({ type: 'SW_SIDEPANEL_CONTEXT', context: msg.context }).catch(() => {});
        }, 300);
      }
      return { opened: true };
    }

    default:
      return { error: `Unknown message type: ${msg.type}` };
  }
}
