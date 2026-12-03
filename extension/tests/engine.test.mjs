import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const Engine = require('../shared/film_engine.js');

const extDir = path.resolve(path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1')), '..');
const seed = JSON.parse(fs.readFileSync(path.join(extDir, 'data', 'streamwise_seed.json'), 'utf8'));
const podcasts = JSON.parse(fs.readFileSync(path.join(extDir, 'data', 'podcast_titles.json'), 'utf8'));
const index = Engine.buildFilmIndex(seed, podcasts, {
  watchlistAdded: [
    {
      title: 'Thief',
      year: 1981,
      priority: true,
      savedQuote: 'Peak neon Michael Mann noir',
      savedFromUrl: 'https://reddit.com/r/movies/comments/example',
    },
  ],
  customPlaylists: [
    {
      id: 'ext_test_1',
      title: 'Late Night Neo-Noir',
      iconEmoji: '🌃',
      isCustom: true,
      items: [{ title: 'Thief', year: 1981 }],
    },
  ],
});

test('builds real Personal Film Graph from seed + podcast catalog', () => {
  assert.ok(index.counts.watched >= 1100, `Expected >=1100 watched, got ${index.counts.watched}`);
  assert.ok(index.counts.watchlist >= 30, `Expected >=30 watchlist, got ${index.counts.watchlist}`);
  assert.ok(index.counts.playlists >= 15, `Expected >=15 playlists (14 curated + 1 custom), got ${index.counts.playlists}`);
  assert.ok(index.counts.podcastFilms >= 1000, `Expected >=1000 podcast films, got ${index.counts.podcastFilms}`);
});

test('lookupFilm matches real watched film, watchlist film, Up Next provenance, and podcasts', () => {
  const watchedHit = Engine.lookupFilm(index, { title: "The Dead Don't Die", year: 2019 });
  assert.equal(watchedHit.matched, true);
  assert.equal(watchedHit.status, 'WATCHED');
  assert.equal(watchedHit.watchedEntry.watchedDate, '2026-11-18');

  const wlHit = Engine.lookupFilm(index, { title: 'Babygirl', year: 2024 });
  assert.equal(wlHit.matched, true);
  assert.equal(wlHit.status, 'WATCHLIST');

  const upNextHit = Engine.lookupFilm(index, { title: 'Thief', year: 1981 });
  assert.equal(upNextHit.status, 'UP_NEXT');
  assert.equal(upNextHit.watchlistEntry.savedQuote, 'Peak neon Michael Mann noir');
  assert.ok(upNextHit.playlists.some((p) => p.title === 'Late Night Neo-Noir'));
  assert.ok(upNextHit.podcasts.some((p) => p.id === 'the_rewatchables'));
});

test('classifyProviders distinguishes Active subs, Free subs, Paused subs, and Rent-only', () => {
  const activeRes = Engine.classifyProviders(
    {
      flatrate: [
        { provider_id: 1899, provider_name: 'Max' },
        { provider_id: 258, provider_name: 'Criterion Channel' },
      ],
    },
    Engine.DEFAULT_SERVICES
  );
  assert.equal(activeRes.verdictTier, 'active');
  assert.equal(activeRes.onActiveSubs[0].id, 'max');
  assert.equal(activeRes.onPausedSubs[0].id, 'criterion');

  const pausedOnly = Engine.classifyProviders(
    { flatrate: [{ provider_id: 258, provider_name: 'Criterion Channel' }] },
    Engine.DEFAULT_SERVICES
  );
  assert.equal(pausedOnly.verdictTier, 'paused');
  assert.match(pausedOnly.verdict, /Paused Sub: Criterion Channel/);

  const rentOnly = Engine.classifyProviders(
    { rent: [{ provider_id: 2, provider_name: 'Apple TV' }] },
    Engine.DEFAULT_SERVICES
  );
  assert.equal(rentOnly.verdictTier, 'rent');
});

test('calculateActorAgeAtRelease handles exact dates before/after birthday and year-only fallback', () => {
  // Robert De Niro born 1943-08-17, Heat released 1995-12-15 -> 52
  const afterBday = Engine.calculateActorAgeAtRelease('1943-08-17', '1995-12-15');
  assert.equal(afterBday.age, 52);
  assert.equal(afterBday.exact, true);

  // Release before birthday in same year -> 51
  const beforeBday = Engine.calculateActorAgeAtRelease('1943-08-17', '1995-03-10');
  assert.equal(beforeBday.age, 51);

  // Year-only fallback
  const yearOnly = Engine.calculateActorAgeAtRelease('1974-11-11', '1999');
  assert.equal(yearOnly.age, 25);
  assert.equal(yearOnly.exact, false);
});

test('matchPodcastEpisode identifies Safe to Listen vs Up Next vs Unseen episodes', () => {
  const safe = Engine.matchPodcastEpisode(index, "The Rewatchables: 'Whiplash' With Bill Simmons and Chris Ryan");
  assert.equal(safe.verdict, 'SAFE_SEEN');
  assert.match(safe.shortLabel, /✅ Safe/);

  const upNext = Engine.matchPodcastEpisode(index, "#88 - Thief (1981) - The Rewatchables");
  assert.equal(upNext.verdict, 'UP_NEXT');
  assert.match(upNext.shortLabel, /⭐ Up Next/);
});

test('scanPageText extracts movies from Reddit prose while rejecting common English word false positives', () => {
  const redditSample = `
    I stayed up all night thinking about her new job and it was time to drive home after the big game.
    Anyway, if you love tense crime thrillers, watch Thief (1981) and No Country for Old Men!
    Also heard The Rewatchables did The Dead Don't Die and Babygirl. Don't sleep on Sorcerer (1977) or Midnight Run (1988).
    And a brand new indie gem called Imaginary Fake Movie (2025) was awesome.
  `;

  const scan = Engine.scanPageText(index, {
    text: redditSample,
    titleHints: ['Thief (1981)', 'up', 'her', 'it', 'drive', 'Imaginary Fake Movie (2025)'],
    url: 'https://www.reddit.com/r/movies/comments/abc123',
    pageTitle: 'Best tense crime thrillers? : r/movies',
  });

  const allNorms = [
    ...scan.upNextOrWatchlist,
    ...scan.onListsOrPodcasts,
    ...scan.watched,
  ].map((m) => m.norm);

  assert.ok(allNorms.includes('thief'), 'Should find Thief');
  assert.ok(allNorms.includes('the dead dont die'), 'Should find watched The Dead Don\'t Die');
  assert.ok(!allNorms.includes('dead dont die'), 'Must merge article-less podcast title into canonical "The Dead Don\'t Die"');
  assert.ok(!allNorms.includes('the rewatchables'), 'Must NOT match podcast show name as a movie');
  assert.ok(allNorms.includes('babygirl'), 'Should find watchlist Babygirl');
  assert.ok(!allNorms.includes('up'), 'Must NOT false-positive on "up"');
  assert.ok(!allNorms.includes('her'), 'Must NOT false-positive on "her"');
  assert.ok(!allNorms.includes('it'), 'Must NOT false-positive on "it"');
  assert.ok(!allNorms.includes('drive'), 'Must NOT false-positive on lowercase "drive"');
  assert.ok(
    scan.unindexedCandidates.some((c) => c.title === 'Imaginary Fake Movie' && c.year === 2025),
    'Should capture explicit Title (YYYY) unindexed candidate'
  );
});

test('detectStreamingSite matches video domains and ignores regular Amazon shopping pages', () => {
  assert.equal(Engine.detectStreamingSite('https://www.netflix.com/browse')?.id, 'netflix');
  assert.equal(Engine.detectStreamingSite('https://play.max.com/video/watch/123')?.id, 'max');
  assert.equal(Engine.detectStreamingSite('https://www.criterionchannel.com/browse')?.id, 'criterion');
  assert.equal(Engine.detectStreamingSite('https://www.amazon.com/gp/video/detail/B001')?.id, 'prime');
  assert.equal(Engine.detectStreamingSite('https://www.amazon.com/dp/B09G9FPHY6'), null);
});

test('scanPageText catches bracketed titles, bare years, leading years, and standalone comment lines', () => {
  const horrorThread = `
    REC.
    THE TEXAS CHAIN SAW MASSACRE (1974)
    DEMONS (1985)
    RINGU (1998)
    [REC.] (2007)
    [REC.] 2 (2009)
    I'm only seeing the 2006 Pulse American remake on there. Is that the one you watched?
    Evil dead 2013
    Smile.
    Evil dead burn
    The thing
    Anyway I really liked that one too!
  `;

  const lineHints = [
    'REC',
    'THE TEXAS CHAIN SAW MASSACRE (1974)',
    'DEMONS (1985)',
    'RINGU (1998)',
    '[REC.] (2007)',
    '[REC.] 2 (2009)',
    'Evil dead 2013',
    'Smile',
    'Evil dead burn',
    'The thing',
    'Anyway I really liked that one too',
  ];

  const scan = Engine.scanPageText(index, {
    text: horrorThread,
    titleHints: [],
    lineHints,
    url: 'https://www.reddit.com/r/horror/comments/1y43ehi/',
    pageTitle: 'r/horror recommendations',
  });

  const allTitles = [
    ...scan.upNextOrWatchlist,
    ...scan.onListsOrPodcasts,
    ...scan.watched,
    ...scan.unindexedCandidates,
  ].map((m) => m.norm);

  assert.ok(allTitles.includes('the texas chain saw massacre'), 'Should find Texas Chain Saw Massacre');
  assert.ok(allTitles.includes('demons'), 'Should find Demons');
  assert.ok(allTitles.includes('ringu'), 'Should find Ringu');
  assert.ok(allTitles.includes('rec'), 'Should find [REC.] (2007)');
  assert.ok(allTitles.includes('rec 2'), 'Should find [REC.] 2 (2009)');
  assert.ok(allTitles.includes('pulse'), 'Should find 2006 Pulse American remake');
  assert.ok(allTitles.includes('the evil dead') || allTitles.includes('evil dead'), 'Should find Evil dead 2013');
  assert.ok(allTitles.includes('smile'), 'Should find standalone Smile.');
  assert.ok(allTitles.includes('evil dead burn'), 'Should find standalone Evil dead burn');
  assert.ok(allTitles.includes('the thing'), 'Should find standalone The thing');
  assert.ok(!allTitles.includes('anyway i really liked that one too'), 'Must reject conversational chatter');

  const evilDeadCand = scan.unindexedCandidates.find((c) => c.norm === 'evil dead');
  if (evilDeadCand) assert.equal(evilDeadCand.year, 2013, 'Should parse bare year 2013');
});
