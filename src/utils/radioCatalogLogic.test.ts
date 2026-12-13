import test from 'node:test';
import assert from 'node:assert/strict';
import { RADIO_STATIONS, SPORTS_AND_NEWS, type RadioCategory } from '../data/stvCatalog';
import {
  clampVolumePercent,
  filterRadioStations,
  getSubFiltersForCategory,
  isHlsStreamUrl,
  pickNextHealthyStation,
  resolvePlayableAudioUrl,
  toUnifiedRadioHubStation,
} from './radioCatalogLogic';

test('RADIO_STATIONS catalog has unique IDs, valid stream URLs, and all 7 unified categories including Bhakti', () => {
  assert.ok(RADIO_STATIONS.length >= 100, `Expected >= 100 verified stations, got ${RADIO_STATIONS.length}`);
  const ids = new Set<string>();
  const expectedCategories: RadioCategory[] = ['AIR', 'Bhakti', 'IndiaFM', 'MusicTV', 'News', 'Sports', 'World'];

  for (const st of RADIO_STATIONS) {
    assert.ok(st.id.trim().length > 0, 'Station id must be non-empty');
    assert.ok(!ids.has(st.id), `Duplicate station id: ${st.id}`);
    ids.add(st.id);
    assert.match(st.stream, /^https?:\/\//i, `Invalid stream URL for ${st.id}: ${st.stream}`);
    assert.ok(expectedCategories.includes(st.language), `Unexpected category ${st.language} for ${st.id}`);
  }

  for (const cat of expectedCategories) {
    const count = RADIO_STATIONS.filter((s) => s.language === cat).length;
    const minCount = cat === 'Bhakti' ? 7 : 10;
    assert.ok(count >= minCount, `Expected >= ${minCount} stations in category ${cat}, got ${count}`);
  }
});

test('Radio catalog includes Bhakti, GitHub Music TV, TV News sub-regions, and Indian Cricket Sports channels', () => {
  const names = RADIO_STATIONS.map((s) => s.name.toLowerCase());
  assert.ok(names.some((n) => n.includes('9xm')), 'Missing 9XM Music TV');
  assert.ok(names.some((n) => n.includes('9x jalwa')), 'Missing 9X Jalwa Music TV');
  assert.ok(names.some((n) => n.includes('bhojpuri')), 'Missing Bhojpuri Music TV');
  assert.ok(names.some((n) => n.includes('star sports khel')), 'Missing Star Sports Khel');
  assert.ok(names.some((n) => n.includes('dd sports')), 'Missing DD Sports');
  assert.ok(names.some((n) => n.includes('willow') || n.includes('cricket gold')), 'Missing Indian Cricket audio feed');
  assert.ok(names.some((n) => n.includes('bhakti') || n.includes('aastha')), 'Missing Bhakti devotional stations');

  const bhaktiSubs = getSubFiltersForCategory(RADIO_STATIONS, 'Bhakti');
  assert.ok(bhaktiSubs.includes('Bhajan & Aarti'), `Missing Bhajan & Aarti sub-filter: ${bhaktiSubs.join(', ')}`);
  assert.ok(bhaktiSubs.includes('Devotional TV Audio'), `Missing Devotional TV Audio sub-filter: ${bhaktiSubs.join(', ')}`);

  const newsSubs = getSubFiltersForCategory(RADIO_STATIONS, 'News');
  assert.ok(newsSubs.includes('Hindi News'), `Missing Hindi News sub-filter: ${newsSubs.join(', ')}`);
  assert.ok(newsSubs.includes('English News'), `Missing English News sub-filter: ${newsSubs.join(', ')}`);
  assert.ok(newsSubs.includes('Regional News'), `Missing Regional News sub-filter: ${newsSubs.join(', ')}`);
});

test('TopWidgetsBar SPORTS_AND_NEWS ticker contains strictly Sports cards (no DD News or Aaj Tak)', () => {
  assert.ok(SPORTS_AND_NEWS.length >= 2);
  for (const card of SPORTS_AND_NEWS) {
    assert.ok(
      card.kind === 'cricket' || card.kind === 'football',
      `Unexpected non-sports ticker kind: ${card.kind}`
    );
    const hay = `${card.league} ${card.teamA} ${card.teamB} ${card.note}`.toLowerCase();
    assert.ok(!hay.includes('dd news'), 'DD News must not appear in Sports ticker');
    assert.ok(!hay.includes('aaj tak'), 'Aaj Tak must not appear in Sports ticker');
  }
});

test('resolvePlayableAudioUrl routes HTTP and needsProxy streams through matching HLS or audio proxy', () => {
  assert.equal(isHlsStreamUrl('https://cdn.example.com/live/index.m3u8'), true);
  assert.equal(isHlsStreamUrl('https://stream.example.com/radio.mp3'), false);

  // Direct HTTPS HLS stays direct when needsProxy=false
  assert.equal(
    resolvePlayableAudioUrl('https://d35j504z0x2vu2.cloudfront.net/v1/master/9xm.m3u8', false),
    'https://d35j504z0x2vu2.cloudfront.net/v1/master/9xm.m3u8'
  );

  // HTTP HLS (e.g. Star Sports Khel) routes to /api/radio/hls
  assert.equal(
    resolvePlayableAudioUrl('http://103.175.73.12:8080/live/151/151_0.m3u8', false),
    '/api/radio/hls?url=http%3A%2F%2F103.175.73.12%3A8080%2Flive%2F151%2F151_0.m3u8'
  );

  // Non-CORS HTTPS HLS with needsProxy=true (e.g. Willow Sports Cricket) routes to /api/radio/hls
  assert.equal(
    resolvePlayableAudioUrl('https://d36r8jifhgsk5j.cloudfront.net/Willow_TV.m3u8', true),
    '/api/radio/hls?url=https%3A%2F%2Fd36r8jifhgsk5j.cloudfront.net%2FWillow_TV.m3u8'
  );

  // Direct HTTPS audio stays direct, HTTP or needsProxy audio routes to /api/radio/stream
  assert.equal(
    resolvePlayableAudioUrl('https://stream.zeno.fm/abc', false),
    'https://stream.zeno.fm/abc'
  );
  assert.equal(
    resolvePlayableAudioUrl('http://icecast.example.com:8000/live', false),
    '/api/radio/stream?url=http%3A%2F%2Ficecast.example.com%3A8000%2Flive'
  );
  assert.equal(
    resolvePlayableAudioUrl('https://no-cors.example.com/live.aac', true),
    '/api/radio/stream?url=https%3A%2F%2Fno-cors.example.com%2Flive.aac'
  );
});

test('filterRadioStations, pickNextHealthyStation, clampVolumePercent, and toUnifiedRadioHubStation behave deterministically', () => {
  const sports = filterRadioStations(RADIO_STATIONS, { category: 'Sports' });
  assert.ok(sports.length >= 10);

  const firstId = sports[0].id;
  const dead = new Set<string>([firstId]);
  const filteredWithoutDead = filterRadioStations(RADIO_STATIONS, {
    category: 'Sports',
    deadIds: dead,
  });
  assert.equal(filteredWithoutDead.length, sports.length - 1);
  assert.ok(!filteredWithoutDead.some((s) => s.id === firstId));

  const searched = filterRadioStations(RADIO_STATIONS, {
    category: 'All',
    search: 'star sports khel',
  });
  assert.ok(searched.length >= 1);

  const nextHealthy = pickNextHealthyStation(RADIO_STATIONS, firstId, 1, dead, 'Sports');
  assert.ok(nextHealthy && nextHealthy.id !== firstId && nextHealthy.language === 'Sports');

  assert.equal(clampVolumePercent(-10), 0);
  assert.equal(clampVolumePercent(145), 100);
  assert.equal(clampVolumePercent(Number.NaN), 85);
  assert.equal(clampVolumePercent(87.6), 88);

  const unified = toUnifiedRadioHubStation(sports[0]);
  assert.equal(unified.id, sports[0].id);
  assert.equal(unified.streamUrl, sports[0].stream);
  assert.equal(unified.category, 'Sports');
  assert.equal(unified.needsProxy, sports[0].needsProxy);
});
