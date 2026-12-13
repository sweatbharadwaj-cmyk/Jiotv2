import type { RadioCategory, RadioStation } from '../data/stvCatalog';

export interface RadioCategoryMeta {
  id: RadioCategory | 'All';
  label: string;
  shortLabel: string;
  description: string;
}

export const RADIO_CATEGORY_TABS: RadioCategoryMeta[] = [
  {
    id: 'All',
    label: 'All Stations',
    shortLabel: 'All',
    description: 'All India Radio · India FM · Music TV · News · Sports · World',
  },
  {
    id: 'AIR',
    label: 'All India Radio',
    shortLabel: 'All India Radio',
    description: 'Official Akashvani · Vividh Bharati · FM Gold · FM Rainbow · Regional',
  },
  {
    id: 'Bhakti',
    label: 'Bhakti & Devotional',
    shortLabel: 'Bhakti',
    description: 'Bhajans · Aarti · Aastha · SVBC TTD · Hanuman & Krishna Devotional',
  },
  {
    id: 'IndiaFM',
    label: 'India FM & Music',
    shortLabel: 'India FM',
    description: 'Mirchi · Bollywood · Retro 90s · Punjabi · Haryanvi · Ghazal',
  },
  {
    id: 'MusicTV',
    label: 'GitHub Music TV',
    shortLabel: 'Music TV',
    description: '9XM · 9X Jalwa · Mastiii · B4U Bhojpuri · Punjabi · English (Audio-Only)',
  },
  {
    id: 'News',
    label: 'TV News Audio',
    shortLabel: 'TV News',
    description: 'Hindi · English · Regional Live TV News in Audio-Only Radio Mode',
  },
  {
    id: 'Sports',
    label: 'Sports Audio',
    shortLabel: 'Sports',
    description: 'DD Sports · Cricket Gold · Football & Combat Live Audio',
  },
  {
    id: 'World',
    label: 'World Famous',
    shortLabel: 'World Famous',
    description: 'BBC · Capital UK · Classic FM · NPR · Radio Paradise · English Pop & Rock',
  },
];

export function isHlsStreamUrl(url: string): boolean {
  return (
    /\.m3u8(\?|$)/i.test(url) ||
    url.includes('/hls/') ||
    url.includes('playlist.m3u8') ||
    url.includes('master.m3u8') ||
    url.includes('index.m3u8') ||
    url.includes('masterlist.m3u8') ||
    url.includes('chunklist.m3u8') ||
    url.includes('/manifest/')
  );
}

/**
 * Resolves the fastest, browser-safe audio playback URL:
 * - Direct HTTPS HLS streams play straight via HLS.js (audio-only lowest rendition).
 * - HTTP streams or streams explicitly flagged `needsProxy` route through `/api/radio/stream`
 *   to avoid browser Mixed Content blocks & CORS errors.
 */
export function resolvePlayableAudioUrl(url: string, needsProxy = false): string {
  const clean = url.trim();
  if (!clean) return '';
  if (isHlsStreamUrl(clean)) {
    if (needsProxy || /^http:\/\//i.test(clean)) {
      return `/api/radio/hls?url=${encodeURIComponent(clean)}`;
    }
    return clean;
  }
  if (needsProxy || /^http:\/\//i.test(clean)) {
    return `/api/radio/stream?url=${encodeURIComponent(clean)}`;
  }
  return clean;
}

export function getSubFiltersForCategory(
  stations: RadioStation[],
  category: RadioCategory | 'All'
): string[] {
  if (category === 'All') return ['All'];
  const inCat = stations.filter((s) => s.language === category);
  const counts = new Map<string, number>();
  for (const st of inCat) {
    const key = (st.subRegion || '').trim();
    if (!key) continue;
    counts.set(key, (counts.get(key) || 0) + 1);
  }
  const ordered = Array.from(counts.entries())
    .sort((a, b) => b[1] - a[1])
    .map(([k]) => k);
  return ordered.length > 1 ? ['All', ...ordered] : ['All'];
}

export function filterRadioStations(
  stations: RadioStation[],
  opts: {
    category: RadioCategory | 'All';
    subFilter?: string;
    search?: string;
    deadIds?: ReadonlySet<string>;
  }
): RadioStation[] {
  const q = (opts.search || '').trim().toLowerCase();
  const sub = (opts.subFilter || 'All').trim();
  const dead = opts.deadIds;

  return stations.filter((st) => {
    if (dead && dead.has(st.id)) return false;
    if (opts.category !== 'All' && st.language !== opts.category) return false;
    if (sub && sub !== 'All' && (st.subRegion || '') !== sub) return false;
    if (q) {
      const hay = `${st.name} ${st.language} ${st.subRegion || ''} ${st.genre} ${st.freq} ${st.sourceTag || ''}`.toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  });
}

/**
 * Picks the next healthy station when stepping forward/backward or auto-recovering
 * from a runtime stream failure, staying inside the same category first.
 */
export function pickNextHealthyStation(
  stations: RadioStation[],
  currentId: string,
  dir: 1 | -1,
  deadIds: ReadonlySet<string>,
  preferredCategory?: RadioCategory | 'All'
): RadioStation | null {
  const pool = stations.filter(
    (s) =>
      !deadIds.has(s.id) &&
      (!preferredCategory || preferredCategory === 'All' || s.language === preferredCategory)
  );
  const fallbackPool = pool.length > 0 ? pool : stations.filter((s) => !deadIds.has(s.id));
  if (fallbackPool.length === 0) return null;

  const idx = fallbackPool.findIndex((s) => s.id === currentId);
  if (idx < 0) return fallbackPool[0];
  const nextIdx = (idx + dir + fallbackPool.length) % fallbackPool.length;
  return fallbackPool[nextIdx];
}

export function clampVolumePercent(val: number): number {
  if (!Number.isFinite(val)) return 85;
  return Math.max(0, Math.min(100, Math.round(val)));
}

export interface UnifiedRadioHubStation {
  id: string;
  name: string;
  frequency: string;
  category: RadioCategory;
  subRegion?: string;
  channelType?: 'air' | 'fm' | 'music-tv' | 'news-tv' | 'sports-tv';
  language: string;
  tagline: string;
  streamUrl: string;
  backupStreamUrl?: string;
  needsProxy?: boolean;
  favicon?: string;
  accentFrom: string;
  accentTo: string;
}

export function toUnifiedRadioHubStation(st: RadioStation): UnifiedRadioHubStation {
  return {
    id: st.id,
    name: st.name,
    frequency: st.freq,
    category: st.language,
    subRegion: st.subRegion,
    channelType: st.channelType,
    language: st.subRegion || st.language,
    tagline: st.genre,
    streamUrl: st.stream,
    backupStreamUrl: st.fallbackStream,
    needsProxy: st.needsProxy,
    favicon: st.logoUrl,
    accentFrom: st.accent,
    accentTo: st.accent2,
  };
}
