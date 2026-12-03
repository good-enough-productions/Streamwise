/**
 * Streamwise Companion — Smart Multi-Site Content Script
 * - Structured Film Pages (Letterboxd, IMDb, Wikipedia, Rotten Tomatoes, TMDB, YouTube trailers): Auto-Ribbon
 * - Letterboxd Grids: Watched / Up Next / Podcast corner badges
 * - IMDb & Wikipedia Cast Lists: Actor Age at Release (absorbed & upgraded from apps/actor-age)
 * - IMDb Actor Pages: Personal Filmography + Blind Spots Card
 * - Podcast Web Apps (Spotify, Apple Podcasts, YouTube): "Safe to Listen?" badges
 * - Streaming Sites (Netflix, Max, Hulu, Prime, Criterion, Peacock, Disney+, Apple TV+, Tubi): Anti-Scroll Pill + Desktop Check-In
 * - Everywhere Else (Reddit, Vulture, Substack, blogs): Highlight-to-Peek + Side Panel Page Scanner
 */
(function () {
  'use strict';

  const Engine = globalThis.StreamwiseEngine;
  if (!Engine) return;

  let activePeekEl = null;
  let lastUrl = location.href;
  let bootstrapCache = null;
  let watchSessionStart = null;
  let watchPromptShown = false;

  function sendMsg(msg) {
    return new Promise((resolve) => {
      try {
        chrome.runtime.sendMessage(msg, (res) => {
          if (chrome.runtime.lastError) {
            resolve({ error: chrome.runtime.lastError.message });
          } else {
            resolve(res || {});
          }
        });
      } catch (e) {
        resolve({ error: e.message });
      }
    });
  }

  function showToast(text) {
    const el = document.createElement('div');
    el.className = 'sw-ext-toast';
    el.textContent = text;
    document.body.appendChild(el);
    setTimeout(() => el.remove(), 3200);
  }

  function escHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function removePeek() {
    if (activePeekEl) {
      activePeekEl.remove();
      activePeekEl = null;
    }
  }

  // ── 1. Page Context Detector ────────────────────────────────────────────────
  function detectPageContext() {
    const host = location.hostname.toLowerCase();
    const path = location.pathname;

    // IMDb Movie / Title page
    if (host.includes('imdb.com') && /^\/title\/(tt\d+)/.test(path)) {
      const imdbId = path.match(/^\/title\/(tt\d+)/)[1];
      const h1 = document.querySelector('[data-testid="hero__pageTitle"], h1');
      const rawTitle = (h1 && h1.textContent.trim()) || document.title;
      const parsed = Engine.parseTitleAndYear(rawTitle);
      const yearEl = document.querySelector('a[href*="/releaseinfo"]');
      const ym = yearEl && yearEl.textContent.match(/(19|20)\d{2}/);
      return {
        kind: 'movie',
        site: 'imdb',
        title: parsed.title,
        year: ym ? parseInt(ym[0], 10) : parsed.year,
        imdbId,
        anchor: h1 && h1.closest('section, .title_wrapper, header') || h1,
      };
    }

    // IMDb Actor page
    if (host.includes('imdb.com') && /^\/name\/(nm\d+)/.test(path)) {
      const imdbId = path.match(/^\/name\/(nm\d+)/)[1];
      const h1 = document.querySelector('[data-testid="hero__pageTitle"], h1');
      const name = (h1 && h1.textContent.trim()) || document.title.replace(/\s*-\s*IMDb.*$/i, '').trim();
      return { kind: 'actor', site: 'imdb', name, imdbId, anchor: h1 && h1.parentElement };
    }

    // Letterboxd Film page
    if (host.includes('letterboxd.com') && /^\/film\/[^/]+\/?$/.test(path)) {
      const h1 = document.querySelector('h1.headline-1, .film-title-wrapper h1, h1');
      const title = h1 ? h1.textContent.trim() : Engine.parseTitleAndYear(document.title).title;
      const yearEl = document.querySelector('.releaseyear a, small.number a, a[href*="/films/year/"]');
      const ym = yearEl && yearEl.textContent.match(/(19|20)\d{2}/);
      const tmdbLink = document.querySelector('a[href*="themoviedb.org/movie/"]');
      const imdbLink = document.querySelector('a[href*="imdb.com/title/tt"]');
      const tmdbId = tmdbLink ? Number((tmdbLink.href.match(/movie\/(\d+)/) || [])[1]) : null;
      const imdbId = imdbLink ? (imdbLink.href.match(/(tt\d+)/) || [])[1] : null;
      return {
        kind: 'movie',
        site: 'letterboxd',
        title,
        year: ym ? parseInt(ym[0], 10) : null,
        tmdbId: tmdbId || null,
        imdbId: imdbId || null,
        anchor: document.querySelector('#featured-film-header, .film-header-group, section.col-17') || h1,
      };
    }

    // Letterboxd Multi-Film Grid
    if (host.includes('letterboxd.com') && (/\/(lists?|watchlist|films|actor|director)\b/.test(path) || document.querySelectorAll('.film-poster, [data-film-name]').length >= 4)) {
      return { kind: 'letterboxd_grid', site: 'letterboxd' };
    }

    // Wikipedia Film page
    if (host.includes('wikipedia.org') && path.startsWith('/wiki/')) {
      const infobox = document.querySelector('table.infobox');
      if (infobox && /Directed by|Starring|Running time|Box office/i.test(infobox.textContent || '')) {
        const h1 = document.querySelector('#firstHeading, h1');
        const parsed = Engine.parseTitleAndYear((h1 && h1.textContent) || document.title);
        const ym = (infobox.textContent || '').match(/\b((?:19|20)\d{2})\b/);
        return {
          kind: 'movie',
          site: 'wikipedia',
          title: parsed.title,
          year: parsed.year || (ym ? parseInt(ym[1], 10) : null),
          anchor: h1,
        };
      }
    }

    // Rotten Tomatoes
    if (host.includes('rottentomatoes.com') && path.startsWith('/m/')) {
      const h1 = document.querySelector('h1, [slot="title"]');
      const parsed = Engine.parseTitleAndYear((h1 && h1.textContent) || document.title);
      return { kind: 'movie', site: 'rottentomatoes', title: parsed.title, year: parsed.year, anchor: h1 };
    }

    // TMDB Movie page
    if (host.includes('themoviedb.org') && /^\/movie\/(\d+)/.test(path)) {
      const tmdbId = Number(path.match(/^\/movie\/(\d+)/)[1]);
      const h2 = document.querySelector('.title h2 a, h2');
      const parsed = Engine.parseTitleAndYear((h2 && h2.textContent) || document.title);
      return { kind: 'movie', site: 'tmdb', title: parsed.title, year: parsed.year, tmdbId, anchor: document.querySelector('.header_poster_wrapper, .title') || h2 };
    }

    // Podcast web apps
    if (host.includes('open.spotify.com') || host.includes('podcasts.apple.com')) {
      return { kind: 'podcast_app', site: host.includes('spotify') ? 'spotify' : 'apple_podcasts' };
    }

    // YouTube (could be podcast channel OR movie trailer)
    if (host.includes('youtube.com')) {
      const pageTxt = (document.title || '') + ' ' + ((document.querySelector('h1.ytd-watch-metadata, #channel-name') || {}).textContent || '');
      if (/rewatchables|big picture|blank check|unspooled|how did this get made|what went wrong/i.test(pageTxt)) {
        return { kind: 'podcast_app', site: 'youtube' };
      }
      if (path === '/watch') {
        const h1 = document.querySelector('h1.ytd-watch-metadata yt-formatted-string, h1.title');
        const vidTitle = (h1 && h1.textContent.trim()) || document.title.replace(/\s*-\s*YouTube$/i, '');
        if (/official\s+trailer|teaser\s+trailer|movie\s+review|ending\s+explained|scene|clip/i.test(vidTitle)) {
          const clean = vidTitle
            .replace(/\s*[-|•:(]\s*(official|teaser|final|red band|hd|4k|movie|film|trailer|review|ending explained|clip|scene).*$/i, '')
            .trim();
          const parsed = Engine.parseTitleAndYear(clean);
          if (parsed.title.length >= 2) {
            return {
              kind: 'movie',
              site: 'youtube',
              title: parsed.title,
              year: parsed.year,
              anchor: document.querySelector('#above-the-fold, #title.ytd-watch-metadata') || h1,
            };
          }
        }
      }
    }

    // Streaming sites
    const services = (bootstrapCache && bootstrapCache.services) || Engine.DEFAULT_SERVICES;
    const svc = Engine.detectStreamingSite(location.href, services);
    if (svc) {
      return { kind: 'streaming', site: svc.id, service: svc };
    }

    return { kind: 'general', site: host };
  }

  // ── 2. Personal Film Ribbon (Movie Pages) ───────────────────────────────────
  async function renderMovieRibbon(ctx) {
    if (!ctx.title || document.getElementById('sw-ext-main-ribbon')) return;

    const ribbon = document.createElement('div');
    ribbon.id = 'sw-ext-main-ribbon';
    ribbon.className = 'sw-ext-ribbon';
    ribbon.innerHTML = `<div class="sw-ext-row"><span class="sw-ext-brand">🎬 Streamwise</span><span class="sw-ext-badge sw-ext-badge-muted">Checking your vault, lists &amp; subs…</span></div>`;

    if (ctx.anchor && ctx.anchor.parentNode) {
      ctx.anchor.insertAdjacentElement('afterend', ribbon);
    } else {
      document.body.prepend(ribbon);
    }

    const res = await sendMsg({
      type: 'SW_ENRICH_MOVIE',
      query: { title: ctx.title, year: ctx.year, tmdbId: ctx.tmdbId, imdbId: ctx.imdbId },
    });

    if (res.error) {
      ribbon.remove();
      return;
    }

    renderRibbonContent(ribbon, res, ctx);

    // Trigger Actor Age at Release automatically on IMDb & Wikipedia!
    if ((ctx.site === 'imdb' || ctx.site === 'wikipedia') && (!bootstrapCache || bootstrapCache.config.autoActorAges !== false)) {
      injectActorAgesOnPage(ctx, res).catch(() => {});
    }
  }

  function renderRibbonContent(el, data, ctx) {
    const p = data.personal || {};
    const t = data.tmdb || {};
    const prov = data.providers || {};
    const title = t.title || p.title || ctx.title;
    const year = t.year || p.year || ctx.year;

    const statusBadge =
      p.status === 'WATCHED'
        ? `<span class="sw-ext-badge sw-ext-badge-watched">✅ Watched${p.watchedEntry && p.watchedEntry.watchedDate ? ' · ' + escHtml(p.watchedEntry.watchedDate) : ''}${p.watchedEntry && p.watchedEntry.rating ? ' · ★' + escHtml(p.watchedEntry.rating) : ''}</span>`
        : p.status === 'UP_NEXT'
        ? `<span class="sw-ext-badge sw-ext-badge-upnext">⭐ Up Next</span>`
        : p.status === 'WATCHLIST'
        ? `<span class="sw-ext-badge sw-ext-badge-watchlist">📋 On Watchlist</span>`
        : `<span class="sw-ext-badge sw-ext-badge-muted">🆕 Unseen</span>`;

    const metaBits = [];
    if (t.voteAverage) metaBits.push(`TMDB ${t.voteAverage}`);
    if (t.runtime) metaBits.push(`${t.runtime}m`);
    if (t.directors && t.directors.length) metaBits.push(`Dir. ${t.directors[0]}`);

    const listBadges = (p.playlists || [])
      .slice(0, 4)
      .map((pl) => `<span class="sw-ext-badge sw-ext-badge-list">${escHtml(pl.iconEmoji || '📋')} ${escHtml(pl.title)}</span>`)
      .join('');

    const podBadges = (p.podcasts || [])
      .slice(0, 4)
      .map((pod) => `<span class="sw-ext-badge sw-ext-badge-podcast">${escHtml(pod.icon || '🎙️')} ${escHtml(pod.shortName || pod.name)}</span>`)
      .join('');

    const subBadges = [];
    for (const s of prov.onActiveSubs || []) {
      const href = s.searchUrl ? s.searchUrl + encodeURIComponent(title) : '#';
      subBadges.push(`<a class="sw-ext-badge sw-ext-badge-active-sub" href="${escHtml(href)}" target="_blank" rel="noopener">▶ ${escHtml(s.name)}</a>`);
    }
    for (const s of (prov.onPausedSubs || []).slice(0, 2)) {
      subBadges.push(`<span class="sw-ext-badge sw-ext-badge-paused-sub">🔒 Paused: ${escHtml(s.name)}</span>`);
    }
    if (!subBadges.length && prov.verdict) {
      subBadges.push(`<span class="sw-ext-badge sw-ext-badge-muted">${escHtml(prov.verdict)}</span>`);
    }

    const savedNote = p.watchlistEntry && (p.watchlistEntry.savedQuote || p.watchlistEntry.notes);
    const firstActiveSub = (prov.onActiveSubs && prov.onActiveSubs[0]) || null;

    el.innerHTML = `
      <div class="sw-ext-row">
        <span class="sw-ext-brand">🎬 Streamwise</span>
        ${statusBadge}
        ${subBadges.join('')}
        ${metaBits.length ? `<span class="sw-ext-badge sw-ext-badge-muted">${escHtml(metaBits.join(' · '))}</span>` : ''}
        <button class="sw-ext-btn-close" title="Hide ribbon">✕</button>
      </div>
      ${(listBadges || podBadges) ? `<div class="sw-ext-row">${podBadges}${listBadges}</div>` : ''}
      ${savedNote ? `<div class="sw-ext-note">💬 Saved note: ${escHtml(savedNote)}</div>` : ''}
      <div class="sw-ext-row">
        <button class="sw-ext-btn sw-ext-btn-primary" data-sw-action="upnext">⭐ ${p.status === 'UP_NEXT' ? 'In Up Next' : 'Up Next'}</button>
        <button class="sw-ext-btn" data-sw-action="watchlist">📋 Watchlist</button>
        <button class="sw-ext-btn" data-sw-action="watched">✅ Log Watched</button>
        <button class="sw-ext-btn" data-sw-action="tv">📺 Send to TV</button>
        ${(ctx.site === 'imdb' || ctx.site === 'wikipedia') ? `<button class="sw-ext-btn" data-sw-action="ages">🎂 Cast Ages</button>` : ''}
        <button class="sw-ext-btn" data-sw-action="sidepanel">Side Panel ↗</button>
      </div>
    `;

    el.querySelector('.sw-ext-btn-close')?.addEventListener('click', () => el.remove());

    el.querySelector('[data-sw-action="upnext"]')?.addEventListener('click', async (e) => {
      e.target.textContent = 'Saving…';
      await sendMsg({
        type: 'SW_SAVE_WATCHLIST',
        payload: {
          title,
          year,
          tmdbId: t.tmdbId || p.tmdbId,
          posterUrl: t.posterUrl || p.posterUrl,
          priority: true,
          savedFromUrl: location.href,
          savedFromTitle: document.title,
          services: (prov.onActiveSubs || []).map((s) => s.id),
        },
      });
      e.target.textContent = '⭐ In Up Next ✓';
      showToast(`⭐ Added "${title}" to Up Next`);
    });

    el.querySelector('[data-sw-action="watchlist"]')?.addEventListener('click', async (e) => {
      e.target.textContent = 'Saving…';
      await sendMsg({
        type: 'SW_SAVE_WATCHLIST',
        payload: {
          title,
          year,
          tmdbId: t.tmdbId || p.tmdbId,
          posterUrl: t.posterUrl || p.posterUrl,
          priority: false,
          savedFromUrl: location.href,
          savedFromTitle: document.title,
          services: (prov.onActiveSubs || []).map((s) => s.id),
        },
      });
      e.target.textContent = '📋 Watchlist ✓';
      showToast(`📋 Added "${title}" to Watchlist`);
    });

    el.querySelector('[data-sw-action="watched"]')?.addEventListener('click', async (e) => {
      e.target.textContent = 'Logging…';
      await sendMsg({
        type: 'SW_LOG_WATCHED',
        payload: {
          title,
          year,
          tmdbId: t.tmdbId || p.tmdbId,
          posterUrl: t.posterUrl || p.posterUrl,
          provider: firstActiveSub ? firstActiveSub.name : '',
          durationMinutes: t.runtime || 115,
        },
      });
      e.target.textContent = '✅ Logged ✓';
      showToast(`✅ Logged "${title}" as Watched`);
    });

    el.querySelector('[data-sw-action="tv"]')?.addEventListener('click', async (e) => {
      e.target.textContent = 'Sending…';
      const tvRes = await sendMsg({
        type: 'SW_THROW_TO_TV',
        payload: {
          title,
          year,
          provider: firstActiveSub ? firstActiveSub.name : (prov.onPausedSubs && prov.onPausedSubs[0] ? prov.onPausedSubs[0].name : 'Streaming'),
          url: location.href,
          targetTv: 'living_room',
        },
      });
      e.target.textContent = tvRes.bridgeReachable ? '📺 Sent to TV ✓' : '📺 Queued ✓';
      showToast(
        tvRes.bridgeReachable
          ? `📺 Sent "${title}" to Living Room TV`
          : `📺 Queued "${title}" (local TV bridge offline)`
      );
    });

    el.querySelector('[data-sw-action="ages"]')?.addEventListener('click', () => {
      injectActorAgesOnPage(ctx, data);
    });

    el.querySelector('[data-sw-action="sidepanel"]')?.addEventListener('click', () => {
      sendMsg({ type: 'SW_OPEN_SIDEPANEL', context: { mode: 'movie', title, year, tmdbId: t.tmdbId || p.tmdbId } });
    });
  }

  // ── 3. Actor Age at Release (IMDb + Wikipedia — Absorbed from apps/actor-age) ──
  async function injectActorAgesOnPage(ctx, enrichedData) {
    const actorNodes = [];

    if (ctx.site === 'imdb') {
      // Modern IMDb cast cards
      document.querySelectorAll('[data-testid="title-cast-item__actor"]').forEach((a) => {
        if (!a.dataset.swAgeDone && a.textContent.trim()) {
          actorNodes.push({ el: a, name: a.textContent.trim() });
        }
      });
      // Legacy IMDb fullcredits table (apps/actor-age compatibility)
      document.querySelectorAll('.cast_list tr td:nth-child(2) a').forEach((a) => {
        if (!a.dataset.swAgeDone && a.textContent.trim()) {
          actorNodes.push({ el: a, name: a.textContent.trim() });
        }
      });
    } else if (ctx.site === 'wikipedia') {
      const infobox = document.querySelector('table.infobox');
      if (infobox) {
        infobox.querySelectorAll('tr').forEach((tr) => {
          const th = tr.querySelector('th');
          if (th && /starring/i.test(th.textContent || '')) {
            tr.querySelectorAll('td a').forEach((a) => {
              const name = a.textContent.trim();
              if (name && !a.dataset.swAgeDone && !name.startsWith('[')) {
                actorNodes.push({ el: a, name });
              }
            });
          }
        });
      }
    }

    if (!actorNodes.length) return;
    const uniqueNames = Array.from(new Set(actorNodes.map((n) => n.name))).slice(0, 12);
    const res = await sendMsg({
      type: 'SW_ACTOR_AGES',
      query: {
        title: ctx.title,
        year: ctx.year,
        tmdbId: enrichedData && enrichedData.tmdb && enrichedData.tmdb.tmdbId,
        imdbId: ctx.imdbId,
        actorNames: uniqueNames,
      },
    });

    if (!res || !res.ages) return;
    for (const node of actorNodes) {
      const info = res.ages[node.name];
      if (!info || node.el.dataset.swAgeDone) continue;
      node.el.dataset.swAgeDone = '1';
      const pill = document.createElement('span');
      pill.className = 'sw-ext-age-pill';
      pill.title = `Age at release (${res.releaseDate || ctx.year}) · Born ${info.birthday || '?'}`;
      pill.textContent = `🎂 ${info.age}`;
      node.el.insertAdjacentElement('afterend', pill);
    }
  }

  // ── 4. IMDb Actor Page Personal Filmography Card ────────────────────────────
  async function renderActorRibbon(ctx) {
    if (document.getElementById('sw-ext-actor-ribbon')) return;
    const ribbon = document.createElement('div');
    ribbon.id = 'sw-ext-actor-ribbon';
    ribbon.className = 'sw-ext-ribbon';
    ribbon.innerHTML = `<div class="sw-ext-row"><span class="sw-ext-brand">🎬 Streamwise</span><span class="sw-ext-badge sw-ext-badge-muted">Checking ${escHtml(ctx.name)}'s filmography against your vault…</span></div>`;
    if (ctx.anchor && ctx.anchor.parentNode) {
      ctx.anchor.insertAdjacentElement('afterend', ribbon);
    } else {
      document.body.prepend(ribbon);
    }

    const res = await sendMsg({ type: 'SW_ENRICH_ACTOR', query: { name: ctx.name, imdbId: ctx.imdbId } });
    if (!res || !res.found) {
      ribbon.remove();
      return;
    }

    const topSpot = res.blindSpots && res.blindSpots[0];
    const topSpotText = topSpot
      ? `${topSpot.title} (${topSpot.year || ''})${topSpot.providers && topSpot.providers.verdict ? ' · ' + topSpot.providers.verdict : ''}`
      : 'No major blind spots left!';

    ribbon.innerHTML = `
      <div class="sw-ext-row">
        <span class="sw-ext-brand">🎬 Streamwise Actor Radar</span>
        <span class="sw-ext-badge sw-ext-badge-watched">✅ Seen ${res.seenCount} films</span>
        <span class="sw-ext-badge sw-ext-badge-upnext">🎯 Top Blind Spot: ${escHtml(topSpotText)}</span>
        <button class="sw-ext-btn-close">✕</button>
      </div>
      <div class="sw-ext-row">
        ${(res.blindSpots || []).slice(0, 3).map((b) => `<button class="sw-ext-btn" data-add-blind="${escHtml(b.title)}" data-year="${b.year || ''}" data-tmdb="${b.tmdbId || ''}">⭐ + Up Next: ${escHtml(b.title)}</button>`).join('')}
      </div>
    `;

    ribbon.querySelector('.sw-ext-btn-close')?.addEventListener('click', () => ribbon.remove());
    ribbon.querySelectorAll('[data-add-blind]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const t = btn.getAttribute('data-add-blind');
        await sendMsg({
          type: 'SW_SAVE_WATCHLIST',
          payload: {
            title: t,
            year: btn.getAttribute('data-year') || null,
            tmdbId: btn.getAttribute('data-tmdb') || null,
            priority: true,
            savedFromUrl: location.href,
            savedQuote: `${res.name} blind spot`,
          },
        });
        btn.textContent = `⭐ Added ${t} ✓`;
        showToast(`⭐ Added "${t}" to Up Next`);
      });
    });
  }

  // ── 5. Letterboxd Multi-Film Grid Corner Badges ─────────────────────────────
  async function decorateLetterboxdGrid() {
    const posters = Array.from(document.querySelectorAll('.film-poster[data-film-name], [data-film-name]')).filter(
      (el) => !el.dataset.swGridDone
    );
    if (!posters.length) return;
    const batch = posters.slice(0, 120);
    const queries = batch.map((el) => {
      el.dataset.swGridDone = '1';
      return { title: el.getAttribute('data-film-name') || el.getAttribute('data-item-name') || '' };
    });

    const res = await sendMsg({ type: 'SW_LOOKUP_BATCH', queries });
    const hits = (res && res.results) || [];

    batch.forEach((el, idx) => {
      const hit = hits[idx];
      if (!hit || !hit.matched) return;
      const bits = [];
      if (hit.status === 'WATCHED') bits.push('✅');
      else if (hit.status === 'UP_NEXT') bits.push('⭐');
      else if (hit.status === 'WATCHLIST') bits.push('📋');
      if (hit.podcasts && hit.podcasts.length) bits.push('🎙️');
      if (hit.playlists && hit.playlists.length) bits.push(`+${hit.playlists.length}`);
      if (!bits.length) return;

      const hostEl = el.closest('.poster-container, li') || el;
      if (getComputedStyle(hostEl).position === 'static') {
        hostEl.style.position = 'relative';
      }
      const badge = document.createElement('div');
      badge.className = 'sw-ext-grid-badge';
      badge.textContent = bits.join(' ');
      badge.title = [
        hit.title,
        hit.status,
        ...(hit.podcasts || []).map((p) => p.name),
        ...(hit.playlists || []).map((l) => l.title),
      ].join(' · ');
      hostEl.appendChild(badge);
    });
  }

  // ── 6. Podcast Web App "Safe to Listen?" Badges ─────────────────────────────
  async function decoratePodcastEpisodes() {
    if (bootstrapCache && bootstrapCache.config && bootstrapCache.config.autoPodcastBadges === false) return;
    const selectors = [
      'a[href*="/episode/"]',
      '[data-testid="episode-title"]',
      'a#video-title',
      'h3 a[href*="podcast"]',
      '.episode-title',
      'a[href*="podcasts.apple.com"]',
    ];
    const nodes = [];
    document.querySelectorAll(selectors.join(',')).forEach((el) => {
      if (el.dataset.swPodDone) return;
      const txt = (el.textContent || '').trim();
      if (txt.length >= 4 && txt.length <= 140) {
        el.dataset.swPodDone = '1';
        nodes.push({ el, text: txt });
      }
    });
    if (!nodes.length) return;

    const batch = nodes.slice(0, 60);
    const res = await sendMsg({ type: 'SW_MATCH_PODCAST_EPISODES', titles: batch.map((n) => n.text) });
    const matches = (res && res.matches) || [];

    batch.forEach((n, idx) => {
      const m = matches[idx];
      if (!m || m.verdict === 'UNKNOWN' || !m.film) return;
      const badge = document.createElement('span');
      badge.className =
        'sw-ext-pod-badge ' +
        (m.verdict === 'SAFE_SEEN'
          ? 'sw-ext-pod-safe'
          : m.verdict === 'UP_NEXT' || m.verdict === 'WATCHLIST'
          ? 'sw-ext-pod-upnext'
          : 'sw-ext-pod-unseen');
      badge.textContent = m.shortLabel || m.label;
      badge.title = `${m.label} — click to check streaming availability`;
      badge.addEventListener('click', (e) => {
        e.preventDefault();
        e.stopPropagation();
        const rect = badge.getBoundingClientRect();
        showPeekCard(m.film.title, rect.left, rect.bottom + 8, n.text);
      });
      n.el.insertAdjacentElement('afterend', badge);
    });
  }

  // ── 7. Streaming Site "Anti-Scroll" Pill & Desktop Watch Check-In ──────────
  async function setupStreamingOverlay(ctx) {
    if (bootstrapCache && bootstrapCache.config && bootstrapCache.config.autoStreamingPill === false) return;
    const svc = ctx.service;
    if (!svc) return;

    let pill = document.getElementById('sw-ext-streaming-pill');
    if (!pill) {
      pill = document.createElement('button');
      pill.id = 'sw-ext-streaming-pill';
      pill.className = 'sw-ext-floating-pill';
      pill.innerHTML = `🎬 Streamwise · <span>${escHtml(svc.name)}</span>`;
      pill.addEventListener('click', () => {
        sendMsg({ type: 'SW_OPEN_SIDEPANEL', context: { mode: 'streaming', serviceId: svc.id, serviceName: svc.name } });
      });
      document.body.appendChild(pill);
    }

    // Fetch count of your personal picks on this streaming service
    const overlay = await sendMsg({ type: 'SW_GET_SERVICE_OVERLAY', serviceId: svc.id });
    if (overlay && Array.isArray(overlay.items)) {
      const count = overlay.items.length;
      pill.innerHTML = `🎬 Streamwise · <span>${count} from your list on ${escHtml(svc.name)}</span>`;
    }

    // Detect active playback page for automatic desktop watch logging
    const isWatchPage = /\/(watch|video|play|player)\b/i.test(location.pathname);
    if (isWatchPage && !watchSessionStart) {
      watchSessionStart = Date.now();
      watchPromptShown = false;
      setInterval(() => {
        if (!watchSessionStart || watchPromptShown) return;
        const elapsedMins = Math.floor((Date.now() - watchSessionStart) / 60000);
        if (elapsedMins >= 20) {
          watchPromptShown = true;
          showWatchCheckInCard(svc, elapsedMins);
        }
      }, 60000);
    }
  }

  function showWatchCheckInCard(svc, elapsedMins) {
    const cleanTitle = document.title
      .replace(/\s*[-|•]\s*(Netflix|Max|Hulu|Prime Video|Criterion Channel|Peacock|Disney\+|Tubi|Apple TV\+).*$/i, '')
      .replace(/^Watch\s+/i, '')
      .trim();

    const card = document.createElement('div');
    card.className = 'sw-ext-peek';
    card.style.right = '18px';
    card.style.bottom = '66px';
    card.innerHTML = `
      <div class="sw-ext-row">
        <span class="sw-ext-brand">🎬 Did You Watch It?</span>
        <button class="sw-ext-btn-close">✕</button>
      </div>
      <div style="margin:6px 0 8px; color:#e2e8f0;">
        You've been on <strong>${escHtml(svc.name)}</strong> for ${elapsedMins}m${cleanTitle ? ` (${escHtml(cleanTitle)})` : ''}.
      </div>
      <div class="sw-ext-row">
        <button class="sw-ext-btn sw-ext-btn-primary" data-ci="finished">✅ Finished — Log Watch</button>
        <button class="sw-ext-btn" data-ci="session">⏱️ Credit ${elapsedMins}m Only</button>
      </div>
    `;
    document.body.appendChild(card);

    card.querySelector('.sw-ext-btn-close')?.addEventListener('click', () => card.remove());
    card.querySelector('[data-ci="finished"]')?.addEventListener('click', async () => {
      await sendMsg({
        type: 'SW_LOG_WATCHED',
        payload: { title: cleanTitle || `${svc.name} Watch`, provider: svc.name, durationMinutes: elapsedMins },
      });
      await sendMsg({
        type: 'SW_BROWSER_SESSION',
        payload: { provider: svc.name, title: cleanTitle, durationMins: elapsedMins, completed: true },
      });
      card.remove();
      showToast(`✅ Logged "${cleanTitle || svc.name}" (${elapsedMins}m)`);
    });
    card.querySelector('[data-ci="session"]')?.addEventListener('click', async () => {
      await sendMsg({
        type: 'SW_BROWSER_SESSION',
        payload: { provider: svc.name, title: cleanTitle, durationMins: elapsedMins, completed: false },
      });
      card.remove();
      showToast(`⏱️ Credited ${elapsedMins}m to ${svc.name}`);
    });
  }

  // ── 8. Universal Highlight-to-Peek Anywhere (LetterMarkd + Personalized!) ──
  async function showPeekCard(queryText, x, y, contextQuote) {
    removePeek();
    const parsed = Engine.parseTitleAndYear(queryText);
    const titleQuery = parsed.title || queryText;

    const card = document.createElement('div');
    card.className = 'sw-ext-peek';
    const left = Math.min(Math.max(12, x), window.innerWidth - 356);
    const top = Math.min(Math.max(12, y), window.innerHeight - 240);
    card.style.left = `${left}px`;
    card.style.top = `${top}px`;
    card.innerHTML = `<div class="sw-ext-row"><span class="sw-ext-brand">🎬 Streamwise</span><span class="sw-ext-badge sw-ext-badge-muted">Looking up "${escHtml(titleQuery)}"…</span><button class="sw-ext-btn-close">✕</button></div>`;
    card.querySelector('.sw-ext-btn-close')?.addEventListener('click', removePeek);
    document.body.appendChild(card);
    activePeekEl = card;

    const res = await sendMsg({ type: 'SW_ENRICH_MOVIE', query: { title: titleQuery, year: parsed.year } });
    if (!activePeekEl || activePeekEl !== card) return;

    const p = res.personal || {};
    const t = res.tmdb || {};
    const prov = res.providers || {};
    const finalTitle = t.title || p.title || titleQuery;
    const finalYear = t.year || p.year || parsed.year;
    const quote = contextQuote || Engine.extractQuoteAround(document.body.innerText.slice(0, 60000), queryText);

    const statusBadge =
      p.status === 'WATCHED'
        ? `<span class="sw-ext-badge sw-ext-badge-watched">✅ Watched${p.watchedEntry && p.watchedEntry.watchedDate ? ' ' + escHtml(p.watchedEntry.watchedDate) : ''}</span>`
        : p.status === 'UP_NEXT'
        ? `<span class="sw-ext-badge sw-ext-badge-upnext">⭐ Up Next</span>`
        : p.status === 'WATCHLIST'
        ? `<span class="sw-ext-badge sw-ext-badge-watchlist">📋 Watchlist</span>`
        : `<span class="sw-ext-badge sw-ext-badge-muted">🆕 Unseen</span>`;

    const subHtml = [
      ...(prov.onActiveSubs || []).map((s) => `<a class="sw-ext-badge sw-ext-badge-active-sub" href="${escHtml((s.searchUrl || '#') + encodeURIComponent(finalTitle))}" target="_blank" rel="noopener">▶ ${escHtml(s.name)}</a>`),
      ...(prov.onPausedSubs || []).slice(0, 2).map((s) => `<span class="sw-ext-badge sw-ext-badge-paused-sub">🔒 ${escHtml(s.name)}</span>`),
    ].join('') || `<span class="sw-ext-badge sw-ext-badge-muted">${escHtml(prov.verdict || 'Check Streaming')}</span>`;

    const tagsHtml = [
      ...(p.podcasts || []).slice(0, 3).map((pod) => `<span class="sw-ext-badge sw-ext-badge-podcast">${escHtml(pod.icon)} ${escHtml(pod.shortName)}</span>`),
      ...(p.playlists || []).slice(0, 3).map((pl) => `<span class="sw-ext-badge sw-ext-badge-list">${escHtml(pl.iconEmoji)} ${escHtml(pl.title)}</span>`),
    ].join('');

    card.innerHTML = `
      <div class="sw-ext-peek-head">
        ${t.posterUrl || p.posterUrl ? `<img class="sw-ext-peek-poster" src="${escHtml(t.posterUrl || p.posterUrl)}" alt="">` : ''}
        <div style="flex:1; min-width:0;">
          <div style="display:flex; align-items:flex-start; gap:6px;">
            <p class="sw-ext-peek-title">${escHtml(finalTitle)} ${finalYear ? `<span style="color:#94a3b8;font-weight:500;">(${finalYear})</span>` : ''}</p>
            <button class="sw-ext-btn-close" title="Close">✕</button>
          </div>
          <p class="sw-ext-peek-meta">${escHtml([t.voteAverage ? 'TMDB ' + t.voteAverage : '', t.runtime ? t.runtime + 'm' : '', t.directors && t.directors[0] ? 'Dir. ' + t.directors[0] : ''].filter(Boolean).join(' · ') || 'Personal Vault Match')}</p>
          <div class="sw-ext-row" style="margin-top:6px;">${statusBadge} ${subHtml}</div>
        </div>
      </div>
      ${tagsHtml ? `<div class="sw-ext-row" style="margin-top:8px;">${tagsHtml}</div>` : ''}
      ${quote ? `<div class="sw-ext-note">${escHtml(quote.slice(0, 150))}</div>` : ''}
      <div class="sw-ext-row" style="margin-top:9px;">
        <button class="sw-ext-btn sw-ext-btn-primary" data-pk="upnext">⭐ Up Next</button>
        <button class="sw-ext-btn" data-pk="watchlist">📋 Watchlist</button>
        <button class="sw-ext-btn" data-pk="watched">✅ Watched</button>
        <button class="sw-ext-btn" data-pk="tv">📺 TV</button>
      </div>
    `;

    card.querySelector('.sw-ext-btn-close')?.addEventListener('click', removePeek);
    card.querySelector('[data-pk="upnext"]')?.addEventListener('click', async (e) => {
      await sendMsg({
        type: 'SW_SAVE_WATCHLIST',
        payload: {
          title: finalTitle,
          year: finalYear,
          tmdbId: t.tmdbId || p.tmdbId,
          posterUrl: t.posterUrl || p.posterUrl,
          priority: true,
          savedQuote: quote,
          savedFromUrl: location.href,
          savedFromTitle: document.title,
          services: (prov.onActiveSubs || []).map((s) => s.id),
        },
      });
      e.target.textContent = '⭐ Saved ✓';
      showToast(`⭐ Added "${finalTitle}" to Up Next (with quote)`);
    });

    card.querySelector('[data-pk="watchlist"]')?.addEventListener('click', async (e) => {
      await sendMsg({
        type: 'SW_SAVE_WATCHLIST',
        payload: {
          title: finalTitle,
          year: finalYear,
          tmdbId: t.tmdbId || p.tmdbId,
          posterUrl: t.posterUrl || p.posterUrl,
          priority: false,
          savedQuote: quote,
          savedFromUrl: location.href,
          savedFromTitle: document.title,
          services: (prov.onActiveSubs || []).map((s) => s.id),
        },
      });
      e.target.textContent = '📋 Saved ✓';
      showToast(`📋 Added "${finalTitle}" to Watchlist`);
    });

    card.querySelector('[data-pk="watched"]')?.addEventListener('click', async (e) => {
      await sendMsg({
        type: 'SW_LOG_WATCHED',
        payload: { title: finalTitle, year: finalYear, tmdbId: t.tmdbId || p.tmdbId, posterUrl: t.posterUrl || p.posterUrl },
      });
      e.target.textContent = '✅ Logged ✓';
      showToast(`✅ Logged "${finalTitle}" as Watched`);
    });

    card.querySelector('[data-pk="tv"]')?.addEventListener('click', async (e) => {
      const firstSub = (prov.onActiveSubs && prov.onActiveSubs[0]) || null;
      await sendMsg({
        type: 'SW_THROW_TO_TV',
        payload: { title: finalTitle, year: finalYear, provider: firstSub ? firstSub.name : 'Streaming', url: location.href },
      });
      e.target.textContent = '📺 Sent ✓';
      showToast(`📺 Queued "${finalTitle}" for TV`);
    });
  }

  // Auto-peek on selection ONLY when the highlighted text matches a film in your local graph!
  document.addEventListener('mouseup', async (e) => {
    if (activePeekEl && activePeekEl.contains(e.target)) return;
    if (activePeekEl && !activePeekEl.contains(e.target)) removePeek();
    if (bootstrapCache && bootstrapCache.config && bootstrapCache.config.autoHighlightPeek === false) return;

    const sel = window.getSelection();
    const text = (sel && sel.toString().trim()) || '';
    if (text.length < 3 || text.length > 65 || text.includes('\n')) return;

    const local = await sendMsg({ type: 'SW_LOOKUP_LOCAL', query: { title: text } });
    if (local && local.personal && local.personal.matched) {
      const range = sel.rangeCount ? sel.getRangeAt(0) : null;
      const rect = range ? range.getBoundingClientRect() : { left: e.clientX, bottom: e.clientY };
      showPeekCard(text, rect.left, rect.bottom + 10);
    }
  });

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') removePeek();
  });

  // ── 9. Side Panel Extraction Bridge ─────────────────────────────────────────
  const UI_CHROME_LINE_RE = /^(?:reply|share|save|report|follow|award|edit|delete|hide|more|load more|view more|read more|show more|continue this thread|open navigation|up next|watchlist|seen|sync|top \d+% commenter|op|mod|promoted|\d+\s*(?:m|h|d|w|mo|y)\s*ago|\d+\s*(?:points?|votes?|comments?|replies))$/i;

  function extractCleanContentText() {
    // Prefer Reddit comments/post or <article>/<main> so sidebars & ads don't pollute snippets or AI prompts
    const redditNodes = document.querySelectorAll('shreddit-post, shreddit-comment, [data-testid="comment"], .Comment');
    if (redditNodes.length >= 2) {
      const chunks = [];
      redditNodes.forEach((node) => {
        if (node.closest('.sw-ext-ribbon, .sw-ext-peek, aside, nav, footer')) return;
        const t = (node.innerText || '').trim();
        if (t) chunks.push(t);
      });
      const joined = chunks.join('\n');
      if (joined.length >= 120) return joined.slice(0, 140000);
    }

    const primary = document.querySelector('main, article, [role="main"]');
    if (primary) {
      const clone = primary.cloneNode(true);
      clone.querySelectorAll('nav, footer, aside, [role="complementary"], .sw-ext-ribbon, .sw-ext-peek, script, style').forEach((el) => el.remove());
      const t = (clone.innerText || '').trim();
      if (t.length >= 120) return t.slice(0, 140000);
    }

    return ((document.body && document.body.innerText) || '').slice(0, 140000);
  }

  function extractPageForScanner() {
    const ctx = detectPageContext();
    const hints = new Set();
    document.querySelectorAll('h1, h2, h3, strong, em, i, b, a, li').forEach((el) => {
      if (el.closest('.sw-ext-ribbon, .sw-ext-peek, nav, footer, aside, [role="complementary"]')) return;
      const txt = (el.textContent || '').trim().replace(/\s+/g, ' ');
      if (txt.length >= 2 && txt.length <= 85) {
        hints.add(txt);
      }
    });

    const rawText = extractCleanContentText();
    const rawLines = rawText.split(/\r?\n/);
    const lineHints = [];
    const seenLines = new Set();
    for (let i = 0; i < rawLines.length; i++) {
      const cleaned = rawLines[i].trim().replace(/\s+/g, ' ').replace(/[.!]+$/, '').trim();
      if (cleaned.length < 2 || cleaned.length > 65) continue;
      if (UI_CHROME_LINE_RE.test(cleaned)) continue;
      if (/^u\/|^r\/|^https?:\/\//i.test(cleaned)) continue;
      // Skip Reddit/forum usernames: underscores, single-word CamelCase+digits, or followed by "• 18m ago"
      if (/_/.test(cleaned)) continue;
      if (/^[A-Za-z0-9-]+$/.test(cleaned) && (/\d{2,}$/.test(cleaned) || /[a-z][A-Z]/.test(cleaned))) continue;
      const nextLine = (rawLines[i + 1] || '').trim();
      if (/^[•·]\s*\d+\s*[mhdwy]\s*ago/i.test(nextLine) || /^\d+\s*[mhdwy]\s*ago/i.test(nextLine)) continue;
      const key = cleaned.toLowerCase();
      if (!seenLines.has(key)) {
        seenLines.add(key);
        lineHints.push(cleaned);
        if (lineHints.length >= 300) break;
      }
    }

    return {
      url: location.href,
      pageTitle: document.title,
      context: {
        kind: ctx.kind,
        site: ctx.site,
        title: ctx.title || null,
        year: ctx.year || null,
        tmdbId: ctx.tmdbId || null,
        imdbId: ctx.imdbId || null,
        actorName: ctx.name || null,
        serviceId: ctx.service ? ctx.service.id : null,
        serviceName: ctx.service ? ctx.service.name : null,
      },
      text: rawText,
      titleHints: Array.from(hints).slice(0, 800),
      lineHints,
    };
  }

  chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (msg.type === 'SW_EXTRACT_PAGE_DATA') {
      sendResponse(extractPageForScanner());
      return true;
    }
    if (msg.type === 'SW_SHOW_PEEK_FOR_TEXT' && msg.text) {
      showPeekCard(msg.text, window.innerWidth / 2 - 170, 90);
      sendResponse({ ok: true });
      return true;
    }
    if (msg.type === 'SW_TOAST' && msg.text) {
      showToast(msg.text);
      sendResponse({ ok: true });
      return true;
    }
  });

  // ── 10. Boot & SPA Navigation Watcher ───────────────────────────────────────
  async function runForCurrentPage() {
    if (!bootstrapCache) {
      bootstrapCache = await sendMsg({ type: 'SW_GET_BOOTSTRAP' });
    }
    const ctx = detectPageContext();
    if (ctx.kind === 'movie') {
      renderMovieRibbon(ctx);
    } else if (ctx.kind === 'actor') {
      renderActorRibbon(ctx);
    } else if (ctx.kind === 'letterboxd_grid') {
      decorateLetterboxdGrid();
    } else if (ctx.kind === 'podcast_app') {
      decoratePodcastEpisodes();
    } else if (ctx.kind === 'streaming') {
      setupStreamingOverlay(ctx);
    }
  }

  runForCurrentPage();

  // Lightweight SPA watcher for Spotify, YouTube, Netflix, Max, IMDb client transitions
  let mutationTimer = null;
  const observer = new MutationObserver(() => {
    if (location.href !== lastUrl) {
      lastUrl = location.href;
      document.getElementById('sw-ext-main-ribbon')?.remove();
      document.getElementById('sw-ext-actor-ribbon')?.remove();
      setTimeout(runForCurrentPage, 700);
      return;
    }
    if (!mutationTimer) {
      mutationTimer = setTimeout(() => {
        mutationTimer = null;
        const ctx = detectPageContext();
        if (ctx.kind === 'podcast_app') decoratePodcastEpisodes();
        else if (ctx.kind === 'letterboxd_grid') decorateLetterboxdGrid();
      }, 1500);
    }
  });
  observer.observe(document.documentElement, { childList: true, subtree: true });
})();
