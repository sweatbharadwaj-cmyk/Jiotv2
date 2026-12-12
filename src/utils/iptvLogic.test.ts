import test from 'node:test';
import assert from 'node:assert/strict';
import {
  IMPLAYER_RATIOS,
  computeHorizontalWheelSlot,
  computeVerticalWheelSlot,
  cyclePreset,
  filterIptvChannels,
  parseIptvM3uText,
  pushRecentChannel,
  resolveMxSwipeGesture,
  shortestWheelDelta,
  stepWheelIndex,
  validateXtreamCredentials,
  wrapIndex,
} from './iptvLogic';
import type { TvChannel } from '../data/stvCatalog';

const SAMPLE_CHANNELS: TvChannel[] = [
  {
    id: 'ch_1',
    number: 1,
    name: 'STAR PLUS . 4K',
    language: 'Hindi',
    category: 'Entertainment',
    source: 'IPTV',
    hd: true,
    nowPlaying: 'Anupamaa',
    nextUp: 'YRKKH',
    progress: 50,
    accent: '#e11d48',
    streamUrl: 'https://example.com/1.m3u8',
    fallbackUrl: 'https://example.com/fallback1.m3u8',
  },
  {
    id: 'ch_2',
    number: 2,
    name: '9XM Music HD',
    language: 'Hindi',
    category: 'Music',
    source: 'IPTV',
    hd: true,
    nowPlaying: 'Bollywood Hits',
    nextUp: 'Top 10',
    progress: 70,
    accent: '#f59e0b',
    streamUrl: 'https://example.com/2.m3u8',
    fallbackUrl: 'https://example.com/fallback2.m3u8',
  },
  {
    id: 'ch_3',
    number: 3,
    name: 'Sony MAX Movies',
    language: 'Hindi',
    category: 'Movies',
    source: 'IPTV',
    hd: true,
    nowPlaying: 'KGF Chapter 2',
    nextUp: 'RRR',
    progress: 35,
    accent: '#3b82f6',
    streamUrl: 'https://example.com/3.m3u8',
    fallbackUrl: 'https://example.com/fallback3.m3u8',
  },
];

test('wrapIndex and shortestWheelDelta wrap cleanly across boundaries', () => {
  assert.equal(wrapIndex(-1, 9), 8);
  assert.equal(wrapIndex(10, 9), 1);
  assert.equal(shortestWheelDelta(0, 8, 9), -1);
  assert.equal(shortestWheelDelta(8, 0, 9), 1);
  assert.equal(stepWheelIndex(0, -1, 5), 4);
  assert.equal(stepWheelIndex(4, 1, 5), 0);
});

test('computeHorizontalWheelSlot centers active orb and fans wings symmetrically', () => {
  const center = computeHorizontalWheelSlot(2, 2, {
    orbSize: 120,
    stageWidth: 1000,
    portrait: false,
    itemCount: 8,
  });
  const left = computeHorizontalWheelSlot(1, 2, {
    orbSize: 120,
    stageWidth: 1000,
    portrait: false,
    itemCount: 8,
  });
  const right = computeHorizontalWheelSlot(3, 2, {
    orbSize: 120,
    stageWidth: 1000,
    portrait: false,
    itemCount: 8,
  });

  assert.equal(center.isCenter, true);
  assert.equal(center.scale, 1);
  assert.equal(center.x, 0);
  assert.equal(center.rotateY, 0);

  assert.equal(left.isCenter, false);
  assert.equal(right.isCenter, false);
  assert.ok(left.x < 0 && right.x > 0);
  assert.equal(Math.round(left.x), -Math.round(right.x));
  assert.equal(Math.round(left.rotateY), -Math.round(right.rotateY));
  assert.ok(center.zIndex > left.zIndex);
});

test('computeVerticalWheelSlot attenuates scale and tilts gently away from center', () => {
  const mid = computeVerticalWheelSlot(0);
  const below = computeVerticalWheelSlot(2);
  assert.equal(mid.scale, 1);
  assert.equal(mid.rotateX, 0);
  assert.ok(below.scale < 1);
  assert.ok(below.rotateX < 0);
});

test('resolveMxSwipeGesture distinguishes left brightness, right volume, and horizontal zap/seek', () => {
  const brightUp = resolveMxSwipeGesture({
    dx: 4,
    dy: -80,
    startX: 120,
    containerWidth: 800,
    containerHeight: 450,
    isLive: true,
    startBrightness: 100,
    startVolume: 50,
  });
  assert.equal(brightUp.kind, 'brightness');
  assert.ok((brightUp.nextValue ?? 0) > 100);

  const volDown = resolveMxSwipeGesture({
    dx: -3,
    dy: 90,
    startX: 650,
    containerWidth: 800,
    containerHeight: 450,
    isLive: true,
    startBrightness: 100,
    startVolume: 80,
  });
  assert.equal(volDown.kind, 'volume');
  assert.ok((volDown.nextValue ?? 100) < 80);

  const zapRight = resolveMxSwipeGesture({
    dx: 70,
    dy: 5,
    startX: 300,
    containerWidth: 800,
    containerHeight: 450,
    isLive: true,
    startBrightness: 100,
    startVolume: 80,
  });
  assert.equal(zapRight.kind, 'zap');
  assert.equal(zapRight.direction, 1);

  const seekLeft = resolveMxSwipeGesture({
    dx: -60,
    dy: 4,
    startX: 300,
    containerWidth: 800,
    containerHeight: 450,
    isLive: false,
    startBrightness: 100,
    startVolume: 80,
  });
  assert.equal(seekLeft.kind, 'seek');
  assert.equal(seekLeft.direction, -1);
});

test('validateXtreamCredentials rejects missing or invalid URLs and builds Xtream endpoints', () => {
  assert.equal(validateXtreamCredentials('', 'user', 'pass').ok, false);
  assert.equal(validateXtreamCredentials('not-a-url', 'user', 'pass').ok, false);
  assert.equal(validateXtreamCredentials('http://tv.example.com:8080', '', 'pass').ok, false);
  assert.equal(validateXtreamCredentials('http://tv.example.com:8080', 'user', '').ok, false);

  const valid = validateXtreamCredentials('http://tv.example.com:8080/', 'demo01', 'secret99', 'm3u8');
  assert.equal(valid.ok, true);
  assert.equal(valid.normalizedServer, 'http://tv.example.com:8080');
  assert.match(valid.m3uPlaylistUrl ?? '', /username=demo01&password=secret99&type=m3u_plus&output=m3u8$/);
});

test('parseIptvM3uText parses EXTINF metadata and stream URLs accurately', () => {
  const m3u = `#EXTM3U
#EXTINF:-1 tvg-logo="https://img.example/star.png" group-title="India 4K",Star Gold 4K
https://stream.example.com/stargold/index.m3u8
#EXTINF:-1 group-title="Sports",Willow Cricket HD
https://stream.example.com/willow/index.m3u8`;

  const parsed = parseIptvM3uText(m3u, 'https://fallback.example/live.m3u8');
  assert.equal(parsed.length, 2);
  assert.equal(parsed[0].name, 'Star Gold 4K');
  assert.equal(parsed[0].category, 'India 4K');
  assert.equal(parsed[0].logoUrl, 'https://img.example/star.png');
  assert.equal(parsed[0].hd, true);
  assert.equal(parsed[1].name, 'Willow Cricket HD');
});

test('filterIptvChannels, pushRecentChannel, and cyclePreset work deterministically', () => {
  assert.equal(cyclePreset(IMPLAYER_RATIOS, 'Stretch'), 'Fill');
  assert.equal(cyclePreset(IMPLAYER_RATIOS, '4:3'), 'Stretch');

  const recents = pushRecentChannel(['ch_2', 'ch_1'], 'ch_1', 3);
  assert.deepEqual(recents, ['ch_1', 'ch_2']);

  const favFiltered = filterIptvChannels({
    allChannels: SAMPLE_CHANNELS,
    section: 'FAV',
    query: '',
    favorites: ['ch_3'],
    recents,
  });
  assert.deepEqual(favFiltered.map((c) => c.id), ['ch_3']);

  const searchFiltered = filterIptvChannels({
    allChannels: SAMPLE_CHANNELS,
    section: 'LIVE',
    query: '9xm',
    favorites: [],
    recents,
  });
  assert.deepEqual(searchFiltered.map((c) => c.id), ['ch_2']);
});
