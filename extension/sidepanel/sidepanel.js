/**
 * Streamwise Companion — Side Panel Controller
 */
(function () {
  'use strict';

  const Engine = globalThis.StreamwiseEngine;
  let state = {
    bootstrap: null,
    lastPageData: null,
    lastScan: null,
    tourStep: 0,
    versionTaps: 0,
  };

  const TOUR_STEPS = [
    {
      title: 'Step 1 of 3 · Your Film Radar',
      body: 'Visit IMDb, Letterboxd, Wikipedia, or any Reddit movie thread — Streamwise instantly checks your <strong>1,148 watched films</strong>, subscribed lists, and 2,500+ podcast episodes in <1ms.',
    },
    {
      title: 'Step 2 of 3 · Save "Why" You Added It',
      body: 'Click <strong>⭐ Up Next</strong> from any Peek Card or Page Scan to automatically capture the surrounding quote &amp; URL straight to your Streamwise Ledger.',
    },
    {
      title: 'Step 3 of 3 · Anti-Scroll &amp; Safe-to-Listen',
      body: 'Open Netflix/Max/Criterion for a floating pill of <em>only your picks</em>, or open Spotify/Apple Podcasts to see which movie episodes are <strong>✅ Safe to Listen</strong>.',
    },
  ];

  function sendMsg(msg) {
    return new Promise((resolve) => {
      chrome.runtime.sendMessage(msg, (res) => {
        if (chrome.runtime.lastError) resolve({ error: chrome.runtime.lastError.message });
        else resolve(res || {});
      });
    });
  }

  function escHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  let toastTimer = null;
  function showToast(msg) {
    const el = document.getElementById('toast');
    el.textContent = msg;
    el.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add('hidden'), 2800);
  }

  function switchTab(tabName) {
    document.querySelectorAll('.tab-btn').forEach((b) => b.classList.toggle('active', b.dataset.tab === tabName));
    document.querySelectorAll('.tab-panel').forEach((p) => p.classList.toggle('active', p.id === `tab-${tabName}`));
    if (tabName === 'lists') renderListsTab();
    if (tabName === 'subs') {
      renderSubsTab();
      refreshBridgeStatus();
    }
  }

  // ── First-Launch Tour ───────────────────────────────────────────────────────
  async function initTour() {
    const res = await chrome.storage.local.get(['sw_tour_seen_v1']);
    if (!res.sw_tour_seen_v1) {
      state.tourStep = 0;
      renderTour();
    }
  }

  function renderTour() {
    const card = document.getElementById('tour-card');
    const step = TOUR_STEPS[state.tourStep];
    if (!step) {
      card.classList.add('hidden');
      chrome.storage.local.set({ sw_tour_seen_v1: true });
      return;
    }
    card.classList.remove('hidden');
    document.getElementById('tour-step-label').textContent = step.title;
    document.getElementById('tour-body').innerHTML = step.body;
    document.getElementById('tour-next').textContent = state.tourStep === TOUR_STEPS.length - 1 ? 'Got It ✓' : 'Next →';
  }

  // ── Bootstrap & Header ──────────────────────────────────────────────────────
  async function loadBootstrap() {
    const boot = await sendMsg({ type: 'SW_GET_BOOTSTRAP' });
    if (boot.error) return;
    state.bootstrap = boot;
    const c = boot.counts || {};
    document.getElementById('vault-stats').innerHTML = `
      <span>✅ <strong>${c.watched || 0}</strong> watched</span>
      <span>📋 <strong>${c.watchlist || 0}</strong> watchlist</span>
      <span>🎙️ <strong>${c.podcastFilms || 0}</strong> podcast films</span>
    `;
    renderSubsTab();
    renderListsTab();
  }

  // ── Tab 1: Active Page Detection & Scanner ──────────────────────────────────
  async function getActiveTab() {
    const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
    return tabs && tabs[0] ? tabs[0] : null;
  }

  async function inspectCurrentTab(autoScanIfGeneral) {
    const tab = await getActiveTab();
    const resultsEl = document.getElementById('page-results');
    const heroTitle = document.getElementById('page-hero-title');
    const heroSub = document.getElementById('page-hero-sub');
    const scanBtn = document.getElementById('btn-scan-page');

    if (!tab || !tab.id || !/^https?:/.test(tab.url || '')) {
      heroTitle.textContent = 'Open Any Movie Page or Article';
      heroSub.textContent = 'Works on Reddit, IMDb, Letterboxd, Wikipedia, Vulture, Netflix, Max, Spotify Podcasts & more.';
      return;
    }

    let pageData = null;
    try {
      pageData = await chrome.tabs.sendMessage(tab.id, { type: 'SW_EXTRACT_PAGE_DATA' });
    } catch {
      pageData = null;
    }

    if (!pageData) {
      heroTitle.textContent = tab.title ? tab.title.slice(0, 48) : 'Ready to Scan';
      heroSub.textContent = 'Refresh this tab once to connect the Streamwise extension, then click Scan.';
      return;
    }

    state.lastPageData = pageData;
    const ctx = pageData.context || {};

    if (ctx.kind === 'movie' && ctx.title) {
      heroTitle.textContent = `${ctx.title}${ctx.year ? ' (' + ctx.year + ')' : ''}`;
      heroSub.textContent = `Detected movie on ${ctx.site} — showing your personal match, streaming subs & cast ages.`;
      scanBtn.textContent = '🔍 Scan Full Page for Other Movies';
      resultsEl.innerHTML = `<div class="empty-state">Checking TMDB, streaming subs &amp; cast…</div>`;
      const enriched = await sendMsg({
        type: 'SW_ENRICH_MOVIE',
        query: { title: ctx.title, year: ctx.year, tmdbId: ctx.tmdbId, imdbId: ctx.imdbId },
      });
      renderSingleMovieDetail(resultsEl, enriched, pageData.url, pageData.pageTitle);
      return;
    }

    if (ctx.kind === 'actor' && ctx.actorName) {
      heroTitle.textContent = ctx.actorName;
      heroSub.textContent = `Actor Radar — comparing ${ctx.actorName}'s filmography to your 1,148 watched films.`;
      scanBtn.textContent = '🔍 Scan Page for All Movies';
      resultsEl.innerHTML = `<div class="empty-state">Analyzing ${escHtml(ctx.actorName)}'s filmography…</div>`;
      const actorData = await sendMsg({ type: 'SW_ENRICH_ACTOR', query: { name: ctx.actorName, imdbId: ctx.imdbId } });
      renderActorDetail(resultsEl, actorData);
      return;
    }

    if (ctx.kind === 'streaming' && ctx.serviceId) {
      heroTitle.textContent = `Anti-Scroll Mode · ${ctx.serviceName}`;
      heroSub.textContent = `Skip the algorithm — here are your personal Watchlist & Up Next picks on ${ctx.serviceName}.`;
      scanBtn.textContent = '🔍 Scan Visible Titles on This Page';
      await renderStreamingOverlay(resultsEl, ctx.serviceId);
      return;
    }

    heroTitle.textContent = (pageData.pageTitle || 'This Page').slice(0, 52);
    heroSub.textContent = 'Extract every movie mentioned here, hide what you’ve already seen, and highlight what’s on your active subs.';
    scanBtn.textContent = '🔍 Scan This Page for Movies';

    if (autoScanIfGeneral) {
      await runPageScan();
    }
  }

  async function runPageScan() {
    const resultsEl = document.getElementById('page-results');
    const tab = await getActiveTab();
    if (!tab || !tab.id) return;

    resultsEl.innerHTML = `<div class="empty-state">Scanning page &amp; checking streaming availability…</div>`;
    let pageData = null;
    try {
      pageData = await chrome.tabs.sendMessage(tab.id, { type: 'SW_EXTRACT_PAGE_DATA' });
    } catch {}

    if (!pageData) {
      resultsEl.innerHTML = `<div class="empty-state">Could not read this tab. Reload the webpage once and click <strong>Scan This Page</strong> again.</div>`;
      return;
    }

    state.lastPageData = pageData;
    const res = await sendMsg({ type: 'SW_SCAN_PAGE_TEXT', payload: pageData });
    if (res.error || !res.scan) {
      resultsEl.innerHTML = `<div class="empty-state">Scan failed: ${escHtml(res.error || 'Unknown error')}</div>`;
      return;
    }

    state.lastScan = res.scan;
    renderScanResults(resultsEl, res.scan, pageData);
  }

  function getChromeLanguageModelApi() {
    if (typeof globalThis.LanguageModel !== 'undefined' && globalThis.LanguageModel) {
      return { api: globalThis.LanguageModel, mode: 'standard' };
    }
    if (globalThis.ai && globalThis.ai.languageModel) {
      return { api: globalThis.ai.languageModel, mode: 'legacy' };
    }
    return null;
  }

  function parseAiJsonArray(rawText) {
    if (!rawText) return [];
    const cleaned = String(rawText)
      .replace(/^```(?:json)?\s*/i, '')
      .replace(/\s*```$/i, '')
      .trim();
    const match = cleaned.match(/\[[\s\S]*\]/);
    const jsonStr = match ? match[0] : cleaned;
    try {
      const parsed = JSON.parse(jsonStr);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }

  function chunkTextForNano(text, chunkSize = 6500, maxChunks = 2) {
    const lines = String(text || '').split(/\r?\n/);
    const chunks = [];
    let current = '';
    for (const line of lines) {
      if ((current + '\n' + line).length > chunkSize && current.length > 0) {
        chunks.push(current);
        if (chunks.length >= maxChunks) break;
        current = line;
      } else {
        current = current ? current + '\n' + line : line;
      }
    }
    if (current && chunks.length < maxChunks) chunks.push(current);
    return chunks;
  }

  async function runAiDeepScan() {
    const btn = document.getElementById('btn-ai-scan-page');
    const statusEl = document.getElementById('ai-scan-status');
    const resultsEl = document.getElementById('page-results');

    const setStatus = (msg) => {
      if (!statusEl) return;
      statusEl.style.display = msg ? 'block' : 'none';
      statusEl.textContent = msg || '';
    };

    const lm = getChromeLanguageModelApi();
    if (!lm) {
      setStatus('Chrome Built-in AI (LanguageModel) is not enabled in this browser.');
      showToast('Chrome Built-in AI unavailable');
      return;
    }

    btn.disabled = true;
    const origLabel = btn.textContent;
    btn.textContent = '✨ Checking AI…';

    try {
      const avail = lm.mode === 'standard'
        ? await lm.api.availability()
        : (await lm.api.capabilities())?.available;

      if (!avail || avail === 'unavailable' || avail === 'no') {
        setStatus('Gemini Nano is unavailable on this device/profile (needs desktop Chrome + Prompt API flag).');
        return;
      }

      if (!state.lastPageData || !state.lastScan) {
        await runPageScan();
      }
      if (!state.lastPageData || !state.lastPageData.text) {
        setStatus('Could not read page text to scan.');
        return;
      }

      if (avail === 'downloadable' || avail === 'downloading' || avail === 'after-download') {
        setStatus('Downloading Chrome Gemini Nano model locally (one-time)…');
      } else {
        setStatus('Running local Gemini Nano on page comments…');
      }

      btn.textContent = '✨ Scanning…';
      const systemPrompt =
        'Extract movie titles mentioned in the text. Return ONLY a JSON array of objects: ' +
        '[{"title": "Movie Title", "year": 2013}]. Use null for year if unknown. ' +
        'Do not include TV series, actors, usernames, or generic words.';

      const createOpts = {
        systemPrompt,
        initialPrompts: lm.mode === 'standard' ? [{ role: 'system', content: systemPrompt }] : undefined,
        monitor(m) {
          m.addEventListener('downloadprogress', (e) => {
            if (e.total > 0) {
              const pct = Math.round((e.loaded / e.total) * 100);
              setStatus(`Downloading Gemini Nano locally: ${pct}%`);
            }
          });
        },
      };
      if (lm.mode === 'standard') delete createOpts.systemPrompt;
      else delete createOpts.initialPrompts;

      const session = await lm.api.create(createOpts);
      const allItems = [];
      try {
        const chunks = chunkTextForNano(state.lastPageData.text, 6500, 2);
        const schema = {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              title: { type: 'string' },
              year: { type: ['integer', 'null'] },
            },
            required: ['title'],
          },
        };

        for (let i = 0; i < chunks.length; i++) {
          setStatus(`Analyzing section ${i + 1}/${chunks.length} with Gemini Nano…`);
          const prompt = `Extract all movie titles from this page text:\n\n${chunks[i]}`;
          let rawOut = '';
          try {
            rawOut = lm.mode === 'standard'
              ? await session.prompt(prompt, { responseConstraint: schema })
              : await session.prompt(prompt);
          } catch {
            rawOut = await session.prompt(prompt);
          }
          allItems.push(...parseAiJsonArray(rawOut));
        }
      } finally {
        session.destroy?.();
      }

      const mergeRes = await sendMsg({
        type: 'SW_MERGE_AI_EXTRACTIONS',
        items: allItems,
        baseScan: state.lastScan,
        pageText: state.lastPageData.text,
      });

      if (mergeRes && mergeRes.scan) {
        state.lastScan = mergeRes.scan;
        renderScanResults(resultsEl, mergeRes.scan, state.lastPageData);
        const added = mergeRes.scan.aiAddedCount || 0;
        setStatus(added > 0 ? `✨ Gemini Nano found ${added} additional title(s).` : '✨ Gemini Nano finished — no extra titles found.');
        showToast(added > 0 ? `✨ AI Deep Scan added ${added} title(s)` : 'AI Deep Scan complete');
      }
    } catch (err) {
      setStatus(`AI Deep Scan error: ${err && err.message ? err.message : String(err)}`);
    } finally {
      btn.disabled = false;
      btn.textContent = origLabel;
    }
  }

  function renderScanResults(container, scan, pageData) {
    const unseenAll = [...(scan.upNextOrWatchlist || []), ...(scan.onListsOrPodcasts || [])];
    const verifiedNew = (scan.verifiedCandidates || []).filter((m) => m.tmdb && m.tmdb.id);
    const readyOnSubs = unseenAll.filter((m) => m.providers && m.providers.verdictTier === 'active');
    const otherUnseen = unseenAll.filter((m) => !(m.providers && m.providers.verdictTier === 'active'));
    const watched = scan.watched || [];
    const totalMovies = unseenAll.length + verifiedNew.length + watched.length;

    if (!totalMovies) {
      container.innerHTML = `<div class="empty-state">No TMDB-verified movies matched on this page. Try <strong>✨ AI Deep Scan</strong> or search in the <strong>Lookup</strong> tab!</div>`;
      return;
    }

    const playlistItems = [...unseenAll, ...verifiedNew];
    let html = `
      <div class="card" style="display:flex; align-items:center; justify-content:space-between; gap:8px;">
        <div>
          <div style="font-weight:700;">Found ${totalMovies} verified movies</div>
          <div style="font-size:11.5px; color:var(--muted);">${readyOnSubs.length} on your subs · ${unseenAll.length + verifiedNew.length} unseen · ${watched.length} seen</div>
        </div>
        ${playlistItems.length ? `<button id="btn-save-page-playlist" class="btn btn-sm btn-primary">🔖 Save as Playlist</button>` : ''}
      </div>
    `;

    if (readyOnSubs.length) {
      html += `<div class="section-head"><span>🔥 Ready on My Active Subs (${readyOnSubs.length})</span></div>`;
      html += readyOnSubs.map((m) => renderMovieCardHtml(m, pageData.url, pageData.pageTitle)).join('');
    }

    if (otherUnseen.length) {
      html += `<div class="section-head"><span>📋 Unseen · On Your Lists &amp; Podcasts (${otherUnseen.length})</span></div>`;
      html += otherUnseen.map((m) => renderMovieCardHtml(m, pageData.url, pageData.pageTitle)).join('');
    }

    if (verifiedNew.length) {
      html += `
        <div class="section-head">
          <span>🆕 New Titles · Verified via TMDB (${verifiedNew.length})</span>
        </div>
        <div id="candidates-container">
          ${verifiedNew.map((m) => renderMovieCardHtml(m, pageData.url, pageData.pageTitle)).join('')}
        </div>
      `;
    }

    if (watched.length) {
      html += `
        <details>
          <summary>✅ Already Watched (${watched.length} hidden) <span>▾</span></summary>
          ${watched.map((m) => renderMovieCardHtml(m, pageData.url, pageData.pageTitle)).join('')}
        </details>
      `;
    }

    container.innerHTML = html;
    wireCardActions(container, pageData.url, pageData.pageTitle);

    container.querySelector('#btn-save-page-playlist')?.addEventListener('click', async (e) => {
      const btn = e.target;
      btn.textContent = 'Saving…';
      const title = (pageData.pageTitle || 'Web Movie List').replace(/\s*[-|•].*$/, '').trim();
      await sendMsg({
        type: 'SW_SAVE_CUSTOM_PLAYLIST',
        payload: { title, sourceUrl: pageData.url, items: playlistItems },
      });
      btn.textContent = '🔖 Saved ✓';
      showToast(`Saved "${title}" (${playlistItems.length} films) to Lists`);
      loadBootstrap();
    });
  }

  function renderMovieCardHtml(m, sourceUrl, sourceTitle) {
    const prov = m.providers || {};
    const statusPill =
      m.status === 'WATCHED'
        ? `<span class="pill pill-green">✅ Watched${m.watchedEntry && m.watchedEntry.watchedDate ? ' ' + escHtml(m.watchedEntry.watchedDate) : ''}</span>`
        : m.status === 'UP_NEXT'
        ? `<span class="pill pill-amber">⭐ Up Next</span>`
        : m.status === 'WATCHLIST'
        ? `<span class="pill pill-sky">📋 Watchlist</span>`
        : `<span class="pill">🆕 Unseen</span>`;

    const subPills = [
      ...(prov.onActiveSubs || []).map((s) => `<a class="pill pill-green" href="${escHtml((s.searchUrl || '#') + encodeURIComponent(m.title))}" target="_blank" rel="noopener">▶ ${escHtml(s.name)}</a>`),
      ...(prov.onPausedSubs || []).slice(0, 2).map((s) => `<span class="pill pill-amber">🔒 ${escHtml(s.name)}</span>`),
    ].join('');

    const podPills = (m.podcasts || [])
      .slice(0, 3)
      .map((p) => `<span class="pill pill-purple">${escHtml(p.icon || '🎙️')} ${escHtml(p.shortName || p.name)}</span>`)
      .join('');

    const listPills = (m.playlists || [])
      .slice(0, 2)
      .map((pl) => `<span class="pill">${escHtml(pl.iconEmoji || '📋')} ${escHtml(pl.title)}</span>`)
      .join('');

    const quote = m.snippet || (m.watchlistEntry && (m.watchlistEntry.savedQuote || m.watchlistEntry.notes)) || '';
    const firstActive = (prov.onActiveSubs && prov.onActiveSubs[0]) || null;

    return `
      <div class="card">
        <div class="movie-row">
          ${m.posterUrl ? `<img class="poster" src="${escHtml(m.posterUrl)}" alt="">` : `<div class="poster-placeholder">🎬</div>`}
          <div class="movie-body">
            <div class="movie-title">${escHtml(m.title)} ${m.year ? `<span style="color:var(--muted); font-weight:500;">(${m.year})</span>` : ''}</div>
            <div class="movie-meta">${escHtml([m.tmdb && m.tmdb.voteAverage ? 'TMDB ' + m.tmdb.voteAverage : '', m.tmdb && m.tmdb.runtime ? m.tmdb.runtime + 'm' : '', prov.verdict && !subPills ? prov.verdict : ''].filter(Boolean).join(' · '))}</div>
            <div class="pills">${statusPill}${subPills}${podPills}${listPills}</div>
            ${quote ? `<div class="quote-box">${escHtml(quote.slice(0, 140))}</div>` : ''}
            <div class="actions-row">
              ${m.status !== 'WATCHED' ? `<button class="btn btn-sm btn-primary" data-quick-upnext="${escHtml(m.title)}" data-year="${m.year || ''}" data-tmdb="${m.tmdbId || ''}" data-poster="${escHtml(m.posterUrl || '')}" data-quote="${escHtml(quote)}">⭐ Up Next</button>` : ''}
              ${m.status === 'UNSEEN' ? `<button class="btn btn-sm" data-quick-wl="${escHtml(m.title)}" data-year="${m.year || ''}" data-tmdb="${m.tmdbId || ''}" data-poster="${escHtml(m.posterUrl || '')}" data-quote="${escHtml(quote)}">📋 Watchlist</button>` : ''}
              ${m.status !== 'WATCHED' ? `<button class="btn btn-sm" data-quick-watched="${escHtml(m.title)}" data-year="${m.year || ''}" data-tmdb="${m.tmdbId || ''}" data-poster="${escHtml(m.posterUrl || '')}">✅ Seen</button>` : ''}
              <button class="btn btn-sm" data-quick-tv="${escHtml(m.title)}" data-year="${m.year || ''}" data-provider="${escHtml(firstActive ? firstActive.name : 'Streaming')}">📺 TV</button>
            </div>
          </div>
        </div>
      </div>
    `;
  }

  function renderSingleMovieDetail(container, enriched, sourceUrl, sourceTitle) {
    const p = enriched.personal || {};
    const t = enriched.tmdb || {};
    const merged = {
      ...p,
      title: t.title || p.title,
      year: t.year || p.year,
      tmdbId: t.tmdbId || p.tmdbId,
      posterUrl: t.posterUrl || p.posterUrl,
      tmdb: t,
      providers: enriched.providers,
    };

    let castHtml = '';
    if (t.cast && t.cast.length) {
      castHtml = `
        <div class="section-head">
          <span>🎭 Cast &amp; Age at Release</span>
          <button id="btn-load-cast-ages" class="btn btn-sm">🎂 Load Ages</button>
        </div>
        <div id="cast-ages-box" class="card">
          ${t.cast.slice(0, 8).map((c) => `
            <div style="display:flex; justify-content:space-between; padding:4px 0; border-bottom:1px solid var(--border); font-size:12px;">
              <span style="cursor:pointer; color:var(--sky);" data-lookup-actor="${escHtml(c.name)}">${escHtml(c.name)}</span>
              <span class="cast-age-slot" data-actor-name="${escHtml(c.name)}" style="color:var(--muted);">${escHtml(c.character || '')}</span>
            </div>
          `).join('')}
        </div>
      `;
    }

    container.innerHTML = renderMovieCardHtml(merged, sourceUrl, sourceTitle) + castHtml;
    wireCardActions(container, sourceUrl, sourceTitle);

    container.querySelector('#btn-load-cast-ages')?.addEventListener('click', async (e) => {
      e.target.textContent = 'Loading…';
      const agesRes = await sendMsg({
        type: 'SW_ACTOR_AGES',
        query: { title: merged.title, year: merged.year, tmdbId: merged.tmdbId, actorNames: (t.cast || []).slice(0, 8).map((c) => c.name) },
      });
      container.querySelectorAll('.cast-age-slot').forEach((slot) => {
        const name = slot.getAttribute('data-actor-name');
        const info = agesRes && agesRes.ages && agesRes.ages[name];
        if (info) slot.innerHTML = `<span class="pill pill-amber">🎂 Age ${info.age}</span>`;
      });
      e.target.textContent = '🎂 Loaded ✓';
    });

    container.querySelectorAll('[data-lookup-actor]').forEach((el) => {
      el.addEventListener('click', async () => {
        const name = el.getAttribute('data-lookup-actor');
        switchTab('lookup');
        document.getElementById('lookup-input').value = name;
        const box = document.getElementById('lookup-results');
        box.innerHTML = `<div class="empty-state">Checking ${escHtml(name)}'s filmography…</div>`;
        const actorData = await sendMsg({ type: 'SW_ENRICH_ACTOR', query: { name } });
        renderActorDetail(box, actorData);
      });
    });
  }

  function renderActorDetail(container, actor) {
    if (!actor || !actor.found) {
      container.innerHTML = `<div class="empty-state">Actor not found on TMDB.</div>`;
      return;
    }

    container.innerHTML = `
      <div class="card">
        <div class="movie-row">
          ${actor.profileUrl ? `<img class="poster" src="${escHtml(actor.profileUrl)}" alt="">` : `<div class="poster-placeholder">🎭</div>`}
          <div class="movie-body">
            <div class="movie-title">${escHtml(actor.name)}</div>
            <div class="movie-meta">${escHtml(actor.knownFor)}${actor.birthday ? ' · Born ' + escHtml(actor.birthday) : ''}</div>
            <div class="pills">
              <span class="pill pill-green">✅ Seen ${actor.seenCount} films</span>
              <span class="pill pill-amber">🎯 ${actor.blindSpots.length} top blind spots</span>
            </div>
          </div>
        </div>
      </div>
      <div class="section-head"><span>🎯 Top Unseen Blind Spots</span></div>
      ${actor.blindSpots.map((b) => renderMovieCardHtml({ ...b, snippet: b.character ? `as ${b.character}` : '' }, '', actor.name)).join('') || '<div class="empty-state">No major blind spots left!</div>'}
      <details>
        <summary>✅ Films You've Seen (${actor.seenCount}) <span>▾</span></summary>
        ${actor.seenTop.map((s) => `<div style="padding:4px 0; font-size:12px;">✅ <strong>${escHtml(s.title)}</strong> (${s.year || ''})</div>`).join('')}
      </details>
    `;
    wireCardActions(container, '', `${actor.name} Blind Spot`);
  }

  async function renderStreamingOverlay(container, serviceId) {
    container.innerHTML = `<div class="empty-state">Checking your Watchlist &amp; Up Next availability…</div>`;
    const res = await sendMsg({ type: 'SW_GET_SERVICE_OVERLAY', serviceId });
    if (!res || !res.service) {
      container.innerHTML = `<div class="empty-state">Service not configured yet.</div>`;
      return;
    }

    let html = res.swapNudge ? `<div class="nudge-banner">💡 ${escHtml(res.swapNudge)}</div>` : '';
    if (res.items && res.items.length) {
      html += `<div class="section-head"><span>🎬 Your Picks on ${escHtml(res.service.name)} (${res.items.length})</span></div>`;
      html += res.items
        .map((m) =>
          renderMovieCardHtml(
            {
              ...m,
              status: m.priority ? 'UP_NEXT' : 'WATCHLIST',
              providers: { onActiveSubs: [res.service], onPausedSubs: [] },
            },
            '',
            res.service.name
          )
        )
        .join('');
    } else {
      html += `<div class="empty-state">None of your current Watchlist items matched ${escHtml(res.service.name)} right now — check <strong>My Subs</strong> to see if it's ready to pause!</div>`;
    }

    container.innerHTML = html;
    wireCardActions(container, '', res.service.name);
  }

  function wireCardActions(root, sourceUrl, sourceTitle) {
    root.querySelectorAll('[data-quick-upnext]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const title = btn.getAttribute('data-quick-upnext');
        await sendMsg({
          type: 'SW_SAVE_WATCHLIST',
          payload: {
            title,
            year: btn.getAttribute('data-year') || null,
            tmdbId: btn.getAttribute('data-tmdb') || null,
            posterUrl: btn.getAttribute('data-poster') || null,
            priority: true,
            savedQuote: btn.getAttribute('data-quote') || '',
            savedFromUrl: sourceUrl || '',
            savedFromTitle: sourceTitle || '',
          },
        });
        btn.textContent = '⭐ Saved ✓';
        showToast(`⭐ Added "${title}" to Up Next`);
        loadBootstrap();
      });
    });

    root.querySelectorAll('[data-quick-wl]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const title = btn.getAttribute('data-quick-wl');
        await sendMsg({
          type: 'SW_SAVE_WATCHLIST',
          payload: {
            title,
            year: btn.getAttribute('data-year') || null,
            tmdbId: btn.getAttribute('data-tmdb') || null,
            posterUrl: btn.getAttribute('data-poster') || null,
            priority: false,
            savedQuote: btn.getAttribute('data-quote') || '',
            savedFromUrl: sourceUrl || '',
            savedFromTitle: sourceTitle || '',
          },
        });
        btn.textContent = '📋 Saved ✓';
        showToast(`📋 Added "${title}" to Watchlist`);
        loadBootstrap();
      });
    });

    root.querySelectorAll('[data-quick-watched]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const title = btn.getAttribute('data-quick-watched');
        await sendMsg({
          type: 'SW_LOG_WATCHED',
          payload: {
            title,
            year: btn.getAttribute('data-year') || null,
            tmdbId: btn.getAttribute('data-tmdb') || null,
            posterUrl: btn.getAttribute('data-poster') || null,
          },
        });
        btn.textContent = '✅ Logged ✓';
        showToast(`✅ Logged "${title}" as Watched`);
        loadBootstrap();
      });
    });

    root.querySelectorAll('[data-quick-tv]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const title = btn.getAttribute('data-quick-tv');
        const res = await sendMsg({
          type: 'SW_THROW_TO_TV',
          payload: {
            title,
            year: btn.getAttribute('data-year') || null,
            provider: btn.getAttribute('data-provider') || 'Streaming',
            url: sourceUrl || '',
          },
        });
        btn.textContent = res.bridgeReachable || res.cloudSynced ? '📺 Sent ✓' : '📺 Queued ✓';
        showToast(
          res.bridgeReachable
            ? `📺 Sent "${title}" to Living Room TV!`
            : res.cloudSynced
              ? `📺 Sent "${title}" to your TV's Sent-to-TV shelf!`
              : `📺 Saved "${title}" to your TV queue`
        );
      });
    });
  }

  // ── Tab 2: Lookup (Movies & Actors) ─────────────────────────────────────────
  async function runLookup(query) {
    const box = document.getElementById('lookup-results');
    if (!query.trim()) return;
    box.innerHTML = `<div class="empty-state">Searching movies, actors &amp; your vault…</div>`;

    const res = await sendMsg({ type: 'SW_SEARCH_ALL', query: query.trim() });
    if (res.error) {
      box.innerHTML = `<div class="empty-state">Search error: ${escHtml(res.error)}</div>`;
      return;
    }

    let html = '';
    if (res.actors && res.actors.length) {
      html += `<div class="section-head"><span>🎭 Actors &amp; Directors (Click for Blind Spots)</span></div>`;
      html += `<div style="display:flex; flex-wrap:wrap; gap:6px; margin-bottom:10px;">
        ${res.actors.map((a) => `<button class="btn btn-sm" data-open-actor="${escHtml(a.name)}">🎭 ${escHtml(a.name)}</button>`).join('')}
      </div>`;
    }

    if (res.movies && res.movies.length) {
      html += `<div class="section-head"><span>🎬 Movies</span></div>`;
      html += res.movies
        .map((m) => {
          const p = m.personal || {};
          return `
            <div class="card" style="cursor:pointer;" data-open-movie-id="${m.tmdbId}" data-open-movie-title="${escHtml(m.title)}" data-open-movie-year="${m.year || ''}">
              <div class="movie-row">
                ${m.posterUrl ? `<img class="poster" src="${escHtml(m.posterUrl)}" alt="">` : `<div class="poster-placeholder">🎬</div>`}
                <div class="movie-body">
                  <div class="movie-title">${escHtml(m.title)} ${m.year ? `<span style="color:var(--muted);">(${m.year})</span>` : ''}</div>
                  <div class="movie-meta">${m.voteAverage ? 'TMDB ' + m.voteAverage : ''} · Tap for streaming subs &amp; cast ages</div>
                  <div class="pills">
                    ${p.status === 'WATCHED' ? '<span class="pill pill-green">✅ Watched</span>' : p.status === 'UP_NEXT' ? '<span class="pill pill-amber">⭐ Up Next</span>' : p.status === 'WATCHLIST' ? '<span class="pill pill-sky">📋 Watchlist</span>' : '<span class="pill">🆕 Unseen</span>'}
                    ${(p.podcasts || []).slice(0, 2).map((pod) => `<span class="pill pill-purple">${escHtml(pod.icon)} ${escHtml(pod.shortName)}</span>`).join('')}
                    ${(p.playlists || []).slice(0, 2).map((pl) => `<span class="pill">${escHtml(pl.iconEmoji)} ${escHtml(pl.title)}</span>`).join('')}
                  </div>
                </div>
              </div>
            </div>
          `;
        })
        .join('');
    }

    if (!html) html = `<div class="empty-state">No matches found for "${escHtml(query)}".</div>`;
    box.innerHTML = html;

    box.querySelectorAll('[data-open-actor]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const name = btn.getAttribute('data-open-actor');
        box.innerHTML = `<div class="empty-state">Analyzing ${escHtml(name)}'s filmography against your vault…</div>`;
        const actorData = await sendMsg({ type: 'SW_ENRICH_ACTOR', query: { name } });
        renderActorDetail(box, actorData);
      });
    });

    box.querySelectorAll('[data-open-movie-id]').forEach((card) => {
      card.addEventListener('click', async () => {
        const tmdbId = Number(card.getAttribute('data-open-movie-id'));
        const title = card.getAttribute('data-open-movie-title');
        const year = card.getAttribute('data-open-movie-year');
        box.innerHTML = `<div class="empty-state">Loading streaming subs &amp; cast for ${escHtml(title)}…</div>`;
        const enriched = await sendMsg({ type: 'SW_ENRICH_MOVIE', query: { title, year, tmdbId } });
        renderSingleMovieDetail(box, enriched, '', 'Streamwise Lookup');
      });
    });
  }

  // ── Tab 3: Lists & Up Next ──────────────────────────────────────────────────
  function renderListsTab() {
    if (!state.bootstrap) return;
    const wl = state.bootstrap.watchlist || [];
    const playlists = state.bootstrap.playlists || [];
    const customLists = playlists.filter((p) => p.isCustom);
    const curatedLists = playlists.filter((p) => !p.isCustom);

    document.getElementById('watchlist-count-badge').textContent = `${wl.length} films`;
    const wlSorted = [...wl].sort((a, b) => (b.priority ? 1 : 0) - (a.priority ? 1 : 0));

    document.getElementById('lists-watchlist').innerHTML = wlSorted.length
      ? wlSorted.slice(0, 15).map((m) => `
          <div class="card">
            <div style="display:flex; justify-content:space-between; gap:8px; align-items:flex-start;">
              <div>
                <div class="movie-title">${m.priority ? '⭐ ' : ''}${escHtml(m.title)} ${m.year ? `<span style="color:var(--muted); font-weight:500;">(${m.year})</span>` : ''}</div>
                ${(m.savedQuote || m.notes) ? `<div class="quote-box">${escHtml((m.savedQuote || m.notes).slice(0, 140))}</div>` : ''}
                ${m.savedFromUrl ? `<a href="${escHtml(m.savedFromUrl)}" target="_blank" rel="noopener" style="font-size:11px; color:var(--sky); text-decoration:none;">🔗 Source link ↗</a>` : ''}
              </div>
              <button class="btn btn-sm" data-quick-watched="${escHtml(m.title)}" data-year="${m.year || ''}" data-tmdb="${m.tmdbId || ''}">✅</button>
            </div>
          </div>
        `).join('')
      : `<div class="empty-state">Your watchlist is clear! Scan any movie article to add picks.</div>`;

    wireCardActions(document.getElementById('lists-watchlist'), '', 'Streamwise Watchlist');

    document.getElementById('lists-custom').innerHTML = customLists.length
      ? customLists.map((pl) => `
          <div class="card">
            <div style="display:flex; justify-content:space-between; align-items:center;">
              <div class="movie-title">${escHtml(pl.iconEmoji)} ${escHtml(pl.title)}</div>
              <span class="pill pill-amber">${pl.itemCount} films</span>
            </div>
            ${pl.sourceUrl ? `<a href="${escHtml(pl.sourceUrl)}" target="_blank" rel="noopener" style="font-size:11px; color:var(--sky); text-decoration:none;">${escHtml(pl.sourceUrl.slice(0, 52))} ↗</a>` : ''}
          </div>
        `).join('')
      : `<div class="empty-state" style="padding:14px;">No web playlists saved yet. Click <strong>Scan This Page → Save as Playlist</strong> on any article or Reddit thread!</div>`;

    document.getElementById('lists-curated').innerHTML = curatedLists
      .map((pl) => {
        const pct = pl.itemCount ? Math.round((pl.watchedCount / pl.itemCount) * 100) : 0;
        return `
          <div class="card">
            <div style="display:flex; justify-content:space-between; gap:8px;">
              <div class="movie-title" style="font-size:12.5px;">${escHtml(pl.iconEmoji)} ${escHtml(pl.title)}</div>
              <span style="font-size:11px; color:var(--muted); white-space:nowrap;">${pl.watchedCount}/${pl.itemCount} seen</span>
            </div>
            <div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>
          </div>
        `;
      })
      .join('');
  }

  // ── Tab 4: My Subs (Seeded Dynamic Builder) & Settings ──────────────────────
  function renderSubsTab() {
    if (!state.bootstrap) return;
    const services = state.bootstrap.services || [];
    const cfg = state.bootstrap.config || {};

    const activePaid = services.filter((s) => s.active && !s.free);
    const monthly = activePaid.reduce((acc, s) => acc + Number(s.monthlyPrice || 0), 0);
    const pausedCount = services.filter((s) => !s.active).length;

    document.getElementById('subs-summary-nudge').innerHTML =
      `💳 <strong>${activePaid.length} active paid subs (\$${monthly.toFixed(2)}/mo)</strong> · ${pausedCount} paused. Movie badges across the web automatically highlight what you pay for vs. what's paused.`;

    const listEl = document.getElementById('subs-list');
    const sortedServices = [...services].sort((a, b) => {
      if (Boolean(b.active) !== Boolean(a.active)) return b.active ? 1 : -1;
      if (Boolean(b.free) !== Boolean(a.free)) return a.free ? 1 : -1;
      return String(a.name || '').localeCompare(String(b.name || ''));
    });

    listEl.innerHTML = sortedServices
      .map(
        (s) => `
      <div class="sub-row">
        <div style="display:flex; align-items:center; gap:8px; min-width:0;">
          <span class="sub-dot" style="background:${escHtml(s.color || '#38bdf8')}"></span>
          <div>
            <div style="font-weight:600;">${escHtml(s.name)}</div>
            <div style="font-size:11px; color:var(--muted);">${s.free ? 'Free' : '$' + Number(s.monthlyPrice || 0).toFixed(2) + '/mo'} · ${s.active ? 'Active' : 'Paused'}</div>
          </div>
        </div>
        <div style="display:flex; align-items:center; gap:6px;">
          <label class="switch">
            <input type="checkbox" data-sub-toggle-id="${escHtml(s.id)}" ${s.active ? 'checked' : ''}>
            <span class="slider"></span>
          </label>
          ${!Engine.DEFAULT_SERVICES.some((d) => d.id === s.id) ? `<button class="btn btn-sm btn-ghost" data-sub-del-id="${escHtml(s.id)}" title="Remove">✕</button>` : ''}
        </div>
      </div>
    `
      )
      .join('');

    listEl.querySelectorAll('[data-sub-toggle-id]').forEach((chk) => {
      chk.addEventListener('change', async () => {
        const svcId = chk.getAttribute('data-sub-toggle-id');
        const target = services.find((x) => x.id === svcId);
        if (!target) return;
        target.active = chk.checked;
        target.updatedAt = Date.now();
        await sendMsg({ type: 'SW_SAVE_SERVICES', services });
        renderSubsTab();
        showToast(`${target.name} → ${chk.checked ? 'Active' : 'Paused'}`);
      });
    });

    listEl.querySelectorAll('[data-sub-del-id]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const svcId = btn.getAttribute('data-sub-del-id');
        const idx = services.findIndex((x) => x.id === svcId);
        if (idx >= 0) {
          services.splice(idx, 1);
          await sendMsg({ type: 'SW_SAVE_SERVICES', services });
          renderSubsTab();
        }
      });
    });

    document.getElementById('cfg-peek').checked = cfg.autoHighlightPeek !== false;
    document.getElementById('cfg-ages').checked = cfg.autoActorAges !== false;
    document.getElementById('cfg-pods').checked = cfg.autoPodcastBadges !== false;
    document.getElementById('cfg-stream').checked = cfg.autoStreamingPill !== false;

    document.getElementById('dev-tmdb-key').value = cfg.tmdbKey || '';
    document.getElementById('dev-ledger-url').value = cfg.ledgerUrl || '';
    document.getElementById('dev-tv-url').value = cfg.tvBridgeUrl || '';
  }

  async function refreshBridgeStatus() {
    const el = document.getElementById('tv-bridge-status');
    el.textContent = 'Checking Cloud & Smart Home TV sync…';
    const res = await sendMsg({ type: 'SW_TV_BRIDGE_HEALTH' });
    if (res && res.online) {
      el.innerHTML = `<span style="color:var(--green);">● Cloud + Smart Home TV Online</span>`;
    } else {
      el.innerHTML = `<span style="color:var(--green);">● Cloud TV Shelf Ready</span> · Smart Home optional`;
    }
  }

  // ── Event Listeners & Init ──────────────────────────────────────────────────
  document.querySelectorAll('.tab-btn').forEach((btn) => {
    btn.addEventListener('click', () => switchTab(btn.dataset.tab));
  });

  document.getElementById('btn-scan-page').addEventListener('click', runPageScan);
  document.getElementById('btn-ai-scan-page').addEventListener('click', runAiDeepScan);

  document.getElementById('btn-sync').addEventListener('click', async (e) => {
    e.target.textContent = '↻ Syncing…';
    const res = await sendMsg({ type: 'SW_SYNC_NOW' });
    e.target.textContent = '↻ Sync';
    await loadBootstrap();
    showToast(`Synced! ${res.counts ? res.counts.watched + ' watched · ' + res.counts.watchlist + ' watchlist' : 'Up to date'}`);
  });

  document.getElementById('lookup-form').addEventListener('submit', (e) => {
    e.preventDefault();
    runLookup(document.getElementById('lookup-input').value);
  });

  document.getElementById('add-sub-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const name = document.getElementById('new-sub-name').value.trim();
    const price = parseFloat(document.getElementById('new-sub-price').value) || 0;
    const domain = document.getElementById('new-sub-domain').value.trim().replace(/^https?:\/\//, '').replace(/\/.*$/, '');
    if (!name) return;
    const services = [...(state.bootstrap.services || [])];
    services.push({
      id: Engine.normalizeTitle(name).replace(/\s+/g, '_'),
      name,
      monthlyPrice: price,
      active: true,
      free: price === 0,
      color: '#ec4899',
      tmdbIds: [],
      domains: domain ? [domain] : [],
      updatedAt: Date.now(),
    });
    await sendMsg({ type: 'SW_SAVE_SERVICES', services });
    state.bootstrap.services = services;
    document.getElementById('new-sub-name').value = '';
    document.getElementById('new-sub-domain').value = '';
    renderSubsTab();
    showToast(`Added ${name}`);
  });

  document.getElementById('btn-reset-subs').addEventListener('click', async () => {
    const res = await sendMsg({ type: 'SW_RESET_SERVICES' });
    if (res.services) state.bootstrap.services = res.services;
    renderSubsTab();
    showToast('Subscriptions reset to defaults');
  });

  ['cfg-peek', 'cfg-ages', 'cfg-pods', 'cfg-stream'].forEach((id) => {
    document.getElementById(id).addEventListener('change', async () => {
      const config = {
        autoHighlightPeek: document.getElementById('cfg-peek').checked,
        autoActorAges: document.getElementById('cfg-ages').checked,
        autoPodcastBadges: document.getElementById('cfg-pods').checked,
        autoStreamingPill: document.getElementById('cfg-stream').checked,
      };
      await sendMsg({ type: 'SW_SAVE_CONFIG', config });
      showToast('Saved lens preferences');
    });
  });

  document.getElementById('btn-check-bridge').addEventListener('click', refreshBridgeStatus);

  document.getElementById('btn-replay-tour').addEventListener('click', () => {
    state.tourStep = 0;
    switchTab('page');
    renderTour();
  });

  document.getElementById('tour-next').addEventListener('click', () => {
    state.tourStep += 1;
    renderTour();
  });
  document.getElementById('tour-skip').addEventListener('click', () => {
    state.tourStep = TOUR_STEPS.length;
    renderTour();
  });

  // Developer Mode (5× tap version)
  document.getElementById('version-tap').addEventListener('click', () => {
    state.versionTaps += 1;
    if (state.versionTaps >= 5) {
      document.getElementById('dev-mode-drawer').classList.remove('hidden');
      switchTab('subs');
      document.getElementById('dev-mode-drawer').open = true;
      showToast('🛠️ Developer Mode unlocked');
    }
  });

  document.getElementById('btn-save-dev').addEventListener('click', async () => {
    await sendMsg({
      type: 'SW_SAVE_CONFIG',
      config: {
        tmdbKey: document.getElementById('dev-tmdb-key').value.trim(),
        ledgerUrl: document.getElementById('dev-ledger-url').value.trim(),
        tvBridgeUrl: document.getElementById('dev-tv-url').value.trim(),
      },
    });
    showToast('Saved Developer Mode endpoints');
  });

  // Listen for direct triggers from content script / context menus
  chrome.runtime.onMessage.addListener((msg) => {
    if (msg.type === 'SW_TRIGGER_SIDEPANEL_SCAN') {
      switchTab('page');
      runPageScan();
    } else if (msg.type === 'SW_SIDEPANEL_CONTEXT' && msg.context) {
      switchTab('page');
      if (msg.context.mode === 'streaming' && msg.context.serviceId) {
        renderStreamingOverlay(document.getElementById('page-results'), msg.context.serviceId);
      } else if (msg.context.mode === 'movie' && msg.context.title) {
        inspectCurrentTab(false);
      }
    }
  });

  // Boot
  (async function init() {
    await loadBootstrap();
    await initTour();
    await inspectCurrentTab(false);
  })();
})();
