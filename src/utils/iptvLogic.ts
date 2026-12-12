import type { TvChannel } from '../data/stvCatalog';

export type IptvBrowseSection = 'MOVIES' | 'LIVE' | 'SERIES' | 'RADIO' | 'FAV' | 'RECENT';
export type IptvBrowseOrientation = 'vertical' | 'horizontal';

export interface WheelSlotTransform {
  wrappedOffset: number;
  absOffset: number;
  x: number;
  y: number;
  scale: number;
  rotateY: number;
  rotateX: number;
  opacity: number;
  zIndex: number;
  isCenter: boolean;
}

export interface HorizontalWheelMathOptions {
  orbSize: number;
  stageWidth: number;
  portrait: boolean;
  velocity?: number;
  itemCount: number;
}

export const IMPLAYER_RATIOS = [
  'Stretch',
  'Fill',
  'Fit',
  'Zoom 125%',
  'Zoom 150%',
  '16:9',
  '4:3',
] as const;

export type ImPlayerRatio = (typeof IMPLAYER_RATIOS)[number];

export const IMPLAYER_DECODERS = [
  { id: 'HW+', label: 'HW+ (Auto FFmpeg)', short: 'HW+' },
  { id: 'HW', label: 'HW Only (Zero-Copy)', short: 'HW' },
  { id: 'SW', label: 'SW Safe (FFmpeg)', short: 'SW' },
] as const;

export type ImPlayerDecoderId = (typeof IMPLAYER_DECODERS)[number]['id'];

export const IMPLAYER_BUFFERS = [
  'Low Latency',
  'Small (1.5s)',
  'Zero-Buffer Default',
  'Big (8s)',
  'Extra Big (15s)',
] as const;

export const IMPLAYER_STREAM_FORMATS = ['HLS (.m3u8)', 'MPEG-TS (.ts)'] as const;

export const IMPLAYER_USER_AGENTS = [
  'iMPlayer/3.6 (Android TV)',
  'IPTVSmartersPro/4.0',
  'TiviMate/5.1',
  'VLC/3.0.20 LibVLC',
] as const;

export const IMPLAYER_AUDIO_DELAYS = ['-100ms', '-50ms', '0ms', '+50ms', '+100ms', '+200ms'] as const;

export const IMPLAYER_AUDIO_TRACKS = [
  'Hindi · AAC Stereo',
  'English · Dolby 5.1',
  'Original · PCM',
] as const;

export const IMPLAYER_SUBTITLES = ['Off', 'English CC', 'Hindi (हिन्दी)'] as const;

export interface XtreamAccount {
  id: string;
  name: string;
  server: string;
  username: string;
  password: string;
  streamFormat: 'm3u8' | 'ts';
  addedAt: number;
}

export interface ParsedXtreamValidation {
  ok: boolean;
  error?: string;
  normalizedServer?: string;
  m3uPlaylistUrl?: string;
  playerApiUrl?: string;
}

export function clamp(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

export function wrapIndex(index: number, length: number): number {
  if (length <= 0) return 0;
  return ((index % length) + length) % length;
}

export function shortestWheelDelta(fromIdx: number, toIdx: number, length: number): number {
  if (length <= 1) return 0;
  const cur = wrapIndex(fromIdx, length);
  const dst = wrapIndex(toIdx, length);
  let d = wrapIndex(dst - cur, length);
  if (d > length / 2) d -= length;
  return d;
}

export function stepWheelIndex(currentIdx: number, delta: number, length: number): number {
  if (length <= 0) return 0;
  return wrapIndex(currentIdx + delta, length);
}

/**
 * Exact S.TV+ 360° Open-Wing Horizontal 3D CoverFlow math matching HomeWheel3D.tsx.
 * Center orb (a = 0) faces dead straight; flanking wings fan outward with symmetric 3D slant.
 */
export function computeHorizontalWheelSlot(
  index: number,
  renderPos: number,
  opts: HorizontalWheelMathOptions
): WheelSlotTransform {
  const n = Math.max(1, opts.itemCount);
  let u = index - renderPos;
  if (n > 2) {
    u -= n * Math.round(u / n);
  }
  const a = Math.abs(u);
  const sign = u < 0 ? -1 : 1;

  const edgePad = Math.max(8, Math.round(opts.stageWidth * 0.015));
  const s0 = 1.0;
  const s1 = opts.portrait ? 0.78 : 0.80;
  const scaleStep = opts.portrait ? 0.11 : 0.095;
  const s4Est = Math.max(0.46, s1 - scaleStep * 3);
  const outerProjHalf = 0.5 * opts.orbSize * s4Est * 0.48;

  const screenHalfBudget = Math.max(opts.orbSize * 0.72, opts.stageWidth * 0.5 - edgePad - outerProjHalf);
  const halfBudget = Math.min(screenHalfBudget, opts.orbSize * (opts.portrait ? 1.35 : 2.35));

  const f1 = halfBudget * (opts.portrait ? 0.46 : 0.34);
  const restBudget = Math.max(opts.orbSize * 0.38, halfBudget - f1);
  const w2 = restBudget * 0.42;
  const w3 = restBudget * 0.33;
  const w4 = restBudget * 0.25;

  const xL =
    a <= 1
      ? f1 * a
      : a <= 2
      ? f1 + w2 * (a - 1)
      : a <= 3
      ? f1 + w2 + w3 * (a - 2)
      : f1 + w2 + w3 + w4 * clamp(a - 3, 0, 2.2);

  const baseScale = a < 1 ? s0 + (s1 - s0) * a : Math.max(0.46, s1 - scaleStep * (a - 1));
  const vel = opts.velocity ?? 0;
  const velSquash = 1 - Math.min(Math.abs(vel) * 0.008, 0.04);
  const scale = baseScale * velSquash;

  const turnDeg = a < 1 ? 36 * Math.pow(a, 0.72) : Math.min(60, 36 + 7.5 * (a - 1));
  const lean = clamp(-vel * 2.4, -8, 8);
  const rotateY = -sign * turnDeg + lean * Math.min(1, a);
  const rotateX = 2.0 + Math.min(2.4, a * 0.7);
  const y = -Math.min(10, a * a * 1.1);

  const maxVisible = opts.portrait ? 3.2 : 4.6;
  const baseAlpha = a < 1 ? 1 - 0.03 * a : Math.max(0.62, 0.97 - 0.08 * (a - 1));
  const edgeFade = a > maxVisible - 0.8 ? clamp((maxVisible - a) / 0.8, 0, 1) : 1;
  const wrapFade = n > 2 ? clamp((n / 2 - a + 0.35) / 0.55, 0, 1) : 1;
  const opacity = clamp(baseAlpha * edgeFade * wrapFade, 0, 1);

  return {
    wrappedOffset: u === 0 ? 0 : u,
    absOffset: a,
    x: xL === 0 ? 0 : sign * xL,
    y: y === 0 ? 0 : y,
    scale,
    rotateY: rotateY === 0 ? 0 : rotateY,
    rotateX,
    opacity,
    zIndex: Math.round(200 - a * 26),
    isCenter: a < 0.35,
  };
}

/**
 * Vertical 3D perspective slot calculation for vertical crystal channel scrolling.
 */
export function computeVerticalWheelSlot(
  rowDeltaFromCenter: number,
  maxRowsVisible = 3.5
): { scale: number; rotateX: number; opacity: number } {
  const a = Math.abs(rowDeltaFromCenter);
  const sign = rowDeltaFromCenter < 0 ? -1 : 1;
  const scale = clamp(1 - a * 0.075, 0.78, 1);
  const rawRotX = clamp(-sign * a * 9.5, -26, 26);
  const rotateX = rawRotX === 0 ? 0 : rawRotX;
  const opacity = clamp(1 - Math.max(0, a - 1.2) / Math.max(1, maxRowsVisible), 0.45, 1);
  return { scale, rotateX, opacity };
}

export type MxGestureKind = 'none' | 'brightness' | 'volume' | 'zap' | 'seek';

export interface MxGestureResult {
  kind: MxGestureKind;
  nextValue?: number;
  direction?: -1 | 1;
}

/**
 * MX Player touch/pointer gesture resolver:
 * - Left half vertical drag -> Brightness (30%..140%)
 * - Right half vertical drag -> Volume (0..100%)
 * - Horizontal swipe -> Channel Zap (Live) or Seek +/-10s (VOD)
 */
export function resolveMxSwipeGesture(params: {
  dx: number;
  dy: number;
  startX: number;
  containerWidth: number;
  containerHeight: number;
  isLive: boolean;
  startBrightness: number;
  startVolume: number;
}): MxGestureResult {
  const { dx, dy, startX, containerWidth, containerHeight, isLive, startBrightness, startVolume } = params;
  const absX = Math.abs(dx);
  const absY = Math.abs(dy);
  if (absX < 14 && absY < 14) {
    return { kind: 'none' };
  }

  if (absY >= absX) {
    const h = Math.max(120, containerHeight);
    const deltaPct = (-dy / (h * 0.55)) * 100;
    const isLeftSide = startX < containerWidth * 0.5;
    if (isLeftSide) {
      return {
        kind: 'brightness',
        nextValue: Math.round(clamp(startBrightness + deltaPct, 30, 140)),
      };
    }
    return {
      kind: 'volume',
      nextValue: Math.round(clamp(startVolume + deltaPct, 0, 100)),
    };
  }

  const direction: -1 | 1 = dx > 0 ? 1 : -1;
  return {
    kind: isLive ? 'zap' : 'seek',
    direction,
  };
}

export function cyclePreset<T>(list: readonly T[], current: T): T {
  const idx = list.indexOf(current);
  return list[(idx + 1) % list.length];
}

export function validateXtreamCredentials(
  serverRaw: string,
  usernameRaw: string,
  passwordRaw: string,
  streamFormat: 'm3u8' | 'ts' = 'm3u8'
): ParsedXtreamValidation {
  const server = serverRaw.trim().replace(/\/+$/, '');
  const username = usernameRaw.trim();
  const password = passwordRaw.trim();

  if (!server) {
    return { ok: false, error: 'Enter your Xtream Server URL (e.g. http://server.com:8080)' };
  }
  if (!/^https?:\/\/.+/i.test(server)) {
    return { ok: false, error: 'Server URL must start with http:// or https://' };
  }
  if (!username) {
    return { ok: false, error: 'Enter your Xtream Username / TV ID' };
  }
  if (!password) {
    return { ok: false, error: 'Enter your Xtream Password' };
  }

  const encUser = encodeURIComponent(username);
  const encPass = encodeURIComponent(password);
  const out = streamFormat === 'ts' ? 'ts' : 'm3u8';

  return {
    ok: true,
    normalizedServer: server,
    playerApiUrl: `${server}/player_api.php?username=${encUser}&password=${encPass}`,
    m3uPlaylistUrl: `${server}/get.php?username=${encUser}&password=${encPass}&type=m3u_plus&output=${out}`,
  };
}

/**
 * Parses standard #EXTM3U / #EXTINF playlists (or single stream URL) into TvChannel entries.
 */
export function parseIptvM3uText(text: string, fallbackStreamUrl: string): TvChannel[] {
  const lines = text
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter(Boolean);

  const channels: TvChannel[] = [];
  let pendingName = '';
  let pendingGroup = 'IPTV';
  let pendingLogo: string | undefined;

  const accents = ['#f59e0b', '#06b6d4', '#ec4899', '#22c55e', '#a855f7', '#3b82f6'];

  for (const line of lines) {
    if (line.startsWith('#EXTINF')) {
      const groupMatch = line.match(/group-title="([^"]+)"/i);
      const logoMatch = line.match(/tvg-logo="([^"]+)"/i);
      const commaIdx = line.lastIndexOf(',');
      pendingGroup = groupMatch?.[1]?.trim() || 'Live TV';
      pendingLogo = logoMatch?.[1]?.trim() || undefined;
      pendingName = commaIdx >= 0 ? line.slice(commaIdx + 1).trim() : '';
      continue;
    }

    if (!line.startsWith('#') && /^https?:\/\//i.test(line)) {
      const idx = channels.length;
      const name = pendingName || `IPTV Channel ${idx + 1}`;
      channels.push({
        id: `m3u_${idx}_${name.toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 12)}`,
        number: 500 + idx,
        name,
        language: pendingGroup,
        category: pendingGroup,
        source: 'IPTV',
        hd: /4k|fhd|hd|1080/i.test(name),
        nowPlaying: `${pendingGroup} · Live Stream`,
        nextUp: 'Next Program',
        progress: 45,
        accent: accents[idx % accents.length],
        streamUrl: line,
        fallbackUrl: fallbackStreamUrl,
        logoUrl: pendingLogo,
      });
      pendingName = '';
      pendingGroup = 'IPTV';
      pendingLogo = undefined;
    }
  }

  return channels;
}

export function pushRecentChannel(recents: string[], channelId: string, max = 18): string[] {
  const filtered = recents.filter((id) => id !== channelId);
  return [channelId, ...filtered].slice(0, max);
}

export function filterIptvChannels(params: {
  allChannels: TvChannel[];
  section: IptvBrowseSection;
  query: string;
  favorites: string[];
  recents: string[];
}): TvChannel[] {
  const { allChannels, section, query, favorites, recents } = params;
  const q = query.trim().toLowerCase();

  let list = allChannels;
  if (section === 'FAV') {
    const favSet = new Set(favorites);
    list = allChannels.filter((c) => favSet.has(c.id));
  } else if (section === 'RECENT') {
    const byId = new Map(allChannels.map((c) => [c.id, c]));
    list = recents.map((id) => byId.get(id)).filter((c): c is TvChannel => Boolean(c));
  } else if (section === 'RADIO') {
    list = allChannels.filter(
      (c) => c.category.toLowerCase().includes('music') || c.category.toLowerCase().includes('radio')
    );
  } else if (section === 'SERIES') {
    list = allChannels.filter(
      (c) =>
        c.category.toLowerCase().includes('entertain') ||
        c.category.toLowerCase().includes('drama') ||
        c.category.toLowerCase().includes('series')
    );
  } else if (section === 'MOVIES') {
    list = allChannels.filter(
      (c) => c.category.toLowerCase().includes('movie') || c.category.toLowerCase().includes('cinema')
    );
    if (list.length === 0) list = allChannels;
  }

  if (!q) return list;
  return list.filter(
    (c) =>
      c.name.toLowerCase().includes(q) ||
      c.category.toLowerCase().includes(q) ||
      c.language.toLowerCase().includes(q) ||
      c.nowPlaying.toLowerCase().includes(q)
  );
}
