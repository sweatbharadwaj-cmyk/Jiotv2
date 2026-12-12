import React, { useMemo, useState } from 'react';
import {
  ChevronLeft,
  Disc3,
  Film,
  Flame,
  Home,
  Music,
  Pause,
  Play,
  Radio,
  RefreshCw,
  Search,
  Sparkles,
  Star,
  Tv,
  X,
} from 'lucide-react';
import {
  CINEMA_CATALOG,
  GUARANTEED_HLS_STREAMS,
  HubAppItem,
  RADIO_STATIONS,
  RadioStation,
  YOUTUBE_VIDEOS,
  YouTubeVideoItem,
} from '../data/stvCatalog';
import { PlatformBrandMedallion } from './PlatformWheel3D';
import { LiveStreamPlayer } from './LiveStreamPlayer';
import { PlayerDisplayMode } from './CustomYouTubePlayer';

interface OttTitleItem {
  id: string;
  title: string;
  subtitle: string;
  year: string;
  rating: string;
  duration: string;
  genre: string;
  quality: string;
  poster: string;
  streamUrl: string;
  fallbackUrl: string;
}

/** Generate a rich, platform-tailored native 4K/HD catalog so every OTT feels genuinely distinct inside S.TV+ */
function buildNativeOttCatalog(app: HubAppItem, seed: number): OttTitleItem[] {
  const hash = app.id.split('').reduce((acc, ch) => acc + ch.charCodeAt(0), 0) + seed * 17;

  const themedTemplates: Record<string, { title: string; subtitle: string; genre: string }[]> = {
    'Anime & Asian': [
      { title: 'Celestial Blade · Episode 12 (4K Sub/Dub)', subtitle: `${app.name} Exclusive Simulcast`, genre: 'Anime' },
      { title: 'Neon Tokyo Drift · Cyberpunk Chronicles', subtitle: `${app.name} Original Series`, genre: 'Sci-Fi Anime' },
      { title: 'Dragon Spirit Realm · Director Cut', subtitle: '4K HDR Donghua Premiere', genre: 'Fantasy' },
      { title: 'Seoul Starlight · Romance Anthology', subtitle: 'HD Multi-Audio Drama', genre: 'K-Drama' },
      { title: 'Shadow Ronin · Samurai Legend', subtitle: '60fps Action Special', genre: 'Action' },
      { title: 'Spring of Spirits · Studio Masterpiece', subtitle: 'Award-Winning Animation', genre: 'Adventure' },
      { title: 'Sky Island Express · Season Finale', subtitle: '4K Dolby Vision', genre: 'Anime' },
      { title: 'Midnight Ramen Club · Episode 08', subtitle: 'Slice of Life Original', genre: 'Drama' },
    ],
    India: [
      { title: 'Bharat Premier League · Live Stadium 4K', subtitle: `${app.name} Live Sports & Specials`, genre: 'Live Sports' },
      { title: 'Mumbai Noir · Undercover Squad S2', subtitle: `${app.name} Hindi Original`, genre: 'Crime Thriller' },
      { title: 'Maharaja: The Royal Dynasty', subtitle: '4K Hindi · Dolby Atmos', genre: 'Epic Drama' },
      { title: 'Dil Se Express · Superhit Premiere', subtitle: 'Bollywood Blockbuster', genre: 'Romance' },
      { title: 'Himalayan Frontiers · Untold India', subtitle: '4K Ultra HD Documentary', genre: 'Documentary' },
      { title: 'Operation Trishul · Action Cut', subtitle: 'Hindi + Tamil + Telugu', genre: 'Action' },
      { title: 'Chai & Comedy Nights · Live Gala', subtitle: `${app.name} Prime Special`, genre: 'Comedy' },
      { title: 'Varanasi Echoes · Heritage Chronicles', subtitle: '4K HDR Showcase', genre: 'Culture' },
    ],
    Regional: [
      { title: 'Deccan Thunder · Mass Action Cut', subtitle: `${app.name} Blockbuster Premiere`, genre: 'Action' },
      { title: 'Golden Harvest · Family Entertainer', subtitle: `${app.featuredGenre} Superhit`, genre: 'Family' },
      { title: 'Coastal Mystery · Inspector Vikram', subtitle: `${app.name} Original Thriller`, genre: 'Thriller' },
      { title: 'Monsoon Melodies · Musical Drama', subtitle: '4K Remastered Edition', genre: 'Drama' },
      { title: 'Royal Folk Legends · Season 1', subtitle: 'Regional Original Series', genre: 'Series' },
      { title: 'Highway Heroes · Comedy Ride', subtitle: 'Non-Stop Laugh Riot', genre: 'Comedy' },
      { title: 'Sacred Rivers · Cultural Journey', subtitle: '4K Ultra HD Feature', genre: 'Culture' },
      { title: 'Champion Spirit · Sports Biopic', subtitle: `${app.name} Exclusive`, genre: 'Sports' },
    ],
    Global: [
      { title: 'Tears of Steel · 4K Cyberpunk Cut', subtitle: `${app.name} Global Original`, genre: 'Sci-Fi' },
      { title: 'Sintel: Dragon Quest · Extended 4K', subtitle: 'Dolby Vision HDR', genre: 'Fantasy' },
      { title: 'Planet Earth 8K · Alpine & Rainforest', subtitle: 'Ultra HD Nature Original', genre: 'Documentary' },
      { title: 'Midnight Chase · Velocity Protocol', subtitle: `${app.name} Action Premiere`, genre: 'Action' },
      { title: 'Agent 327 · Secret Dossier', subtitle: '60fps Animated Thriller', genre: 'Thriller' },
      { title: 'Starlight Horizon · Deep Space Live', subtitle: '4K IMAX Edition', genre: 'Sci-Fi' },
      { title: 'Grand Expedition · Untamed Roads', subtitle: 'Adventure Original Series', genre: 'Adventure' },
      { title: 'Big Buck Studio · Family Feature', subtitle: '4K 60fps Dolby Atmos', genre: 'Family' },
    ],
  };

  const regionKey = app.region in themedTemplates ? app.region : 'Global';
  const templates = themedTemplates[regionKey];

  return templates.map((tpl, idx) => {
    const cinemaRef = CINEMA_CATALOG[(idx + hash) % CINEMA_CATALOG.length];
    const fallbackRef = GUARANTEED_HLS_STREAMS[(idx + hash + 1) % GUARANTEED_HLS_STREAMS.length];
    return {
      id: `${app.id}_t_${idx}_${seed}`,
      title: tpl.title,
      subtitle: tpl.subtitle,
      year: idx % 3 === 0 ? '2026' : '2025',
      rating: (8.3 + ((idx * 7 + hash) % 14) * 0.1).toFixed(1),
      duration: idx === 0 ? '4K · Premiere' : cinemaRef.duration,
      genre: tpl.genre,
      quality: idx % 2 === 0 ? '4K HDR' : '1080p Dolby',
      poster: cinemaRef.poster,
      streamUrl: cinemaRef.streamUrl,
      fallbackUrl: fallbackRef,
    };
  });
}

interface NativeOttAppViewProps {
  app: HubAppItem;
  onBackToWheel: () => void;
  onBackHome: () => void;
  onToast: (msg: string) => void;
}

/**
 * Full-Screen Native In-App OTT Streaming Experience inside S.TV+
 * ZERO "Open App", ZERO "Install App", ZERO external browser popups!
 */
export const NativeOttAppView: React.FC<NativeOttAppViewProps> = ({
  app,
  onBackToWheel,
  onBackHome,
  onToast,
}) => {
  const [search, setSearch] = useState('');
  const [genre, setGenre] = useState('All');
  const [seed, setSeed] = useState(0);
  const [playingItem, setPlayingItem] = useState<OttTitleItem | null>(null);
  const [aspect, setAspect] = useState('Fit');

  const catalog = useMemo(() => buildNativeOttCatalog(app, seed), [app, seed]);
  const genres = useMemo(
    () => ['All', ...Array.from(new Set(catalog.map((c) => c.genre)))],
    [catalog]
  );

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return catalog.filter((item) => {
      const okGenre = genre === 'All' || item.genre === genre;
      const okQ = !q || `${item.title} ${item.subtitle} ${item.genre}`.toLowerCase().includes(q);
      return okGenre && okQ;
    });
  }, [catalog, genre, search]);

  const hero = filtered[0] || catalog[0];

  return (
    <div
      className="w-full h-full flex flex-col overflow-hidden text-white"
      style={{
        background: `radial-gradient(ellipse 85% 75% at 50% 18%, ${app.color}cc 0%, #1c2150 58%, #121536 100%)`,
      }}
    >
      {/* Native App Header (Zero External Redirects, Zero "Open App" Prompts) */}
      <div className="flex items-center justify-between gap-2 px-3 pt-[calc(env(safe-area-inset-top,0px)+8px)] pb-2.5 shrink-0 border-b border-white/15">
        <div className="flex items-center gap-2 min-w-0">
          <button
            type="button"
            onClick={onBackToWheel}
            className="crystal-home-pill h-10 px-3.5 rounded-full flex items-center gap-1 text-xs font-black text-white cursor-pointer shrink-0 active:scale-95"
          >
            <ChevronLeft className="w-4 h-4 -ml-0.5" />
            <span>S.OTT</span>
          </button>

          <div className="flex items-center gap-2.5 min-w-0">
            <PlatformBrandMedallion item={app} size={38} variant="ott" />
            <div className="min-w-0">
              <div className="text-sm sm:text-base font-black tracking-tight truncate flex items-center gap-2">
                <span>{app.name}</span>
                <span
                  className="px-2 py-0.5 rounded-full text-[9.5px] font-black uppercase tracking-wider border border-white/35"
                  style={{ background: `${app.color}aa` }}
                >
                  {app.region}
                </span>
              </div>
              <div className="text-[10.5px] text-white/80 font-semibold truncate">
                {app.tag} · Native 4K In-App Stream
              </div>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-1.5 shrink-0">
          <button
            type="button"
            onClick={() => {
              setSeed((s) => s + 1);
              onToast(`Refreshed ${app.name} catalog`);
            }}
            className="crystal-orb h-9 px-3 rounded-full flex items-center gap-1.5 text-[11px] font-black text-white cursor-pointer"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Refresh</span>
          </button>
          <button
            type="button"
            onClick={onBackHome}
            aria-label="Home"
            className="flex crystal-home-pill h-9 sm:h-10 px-3 rounded-full items-center justify-center gap-1.5 text-xs font-black text-white cursor-pointer active:scale-95"
          >
            <Home className="w-3.5 h-3.5" />
            <span>Home</span>
          </button>
        </div>
      </div>

      {/* Inline Full-Theater Video Player Drawer when a Show/Movie is Playing */}
      {playingItem && (
        <div className="px-3 pt-2.5 shrink-0">
          <div className="rounded-[24px] overflow-hidden border border-white/40 bg-[#10132e] shadow-2xl">
            <div className="flex items-center justify-between px-3.5 py-2 bg-white/10 border-b border-white/15">
              <div className="min-w-0">
                <div className="text-xs sm:text-sm font-black truncate">{playingItem.title}</div>
                <div className="text-[10px] font-semibold text-white/80 truncate">
                  {app.name} · {playingItem.quality} · {playingItem.genre}
                </div>
              </div>
              <div className="flex items-center gap-1.5 shrink-0">
                <button
                  type="button"
                  onClick={() => setAspect((a) => (a === 'Fit' ? 'Fill' : 'Fit'))}
                  className="px-2.5 py-1 rounded-full bg-white/15 text-[10px] font-black cursor-pointer hover:bg-white/25"
                >
                  {aspect}
                </button>
                <button
                  type="button"
                  onClick={() => setPlayingItem(null)}
                  className="w-7 h-7 rounded-full bg-rose-500/80 flex items-center justify-center cursor-pointer hover:bg-rose-500"
                  aria-label="Close player"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
            </div>
            <div className="w-full h-[210px] sm:h-[300px] lg:h-[340px]">
              <LiveStreamPlayer
                streamUrl={playingItem.streamUrl}
                fallbackUrl={playingItem.fallbackUrl}
                title={playingItem.title}
                subtitle={`${app.name} · ${playingItem.quality}`}
                accent={app.color}
                aspectRatio={aspect}
                onCycleAspect={() => setAspect((a) => (a === 'Fit' ? 'Fill' : 'Fit'))}
                badgeText={playingItem.quality}
                posterUrl={playingItem.poster}
              />
            </div>
          </div>
        </div>
      )}

      {/* Search + Genre Filter Bar */}
      <div className="px-3 py-2 flex flex-wrap items-center gap-2 shrink-0">
        <div className="relative flex-1 min-w-[180px] max-w-xs">
          <Search className="w-3.5 h-3.5 text-white/80 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder={`Search ${app.name} shows & movies…`}
            className="w-full h-8 pl-8 pr-3 rounded-full bg-white/15 border border-white/35 text-xs font-bold text-white placeholder:text-white/70 focus:outline-none focus:border-white/80"
          />
        </div>
        <div className="flex items-center gap-1.5 overflow-x-auto no-scrollbar">
          {genres.map((g) => (
            <button
              key={g}
              type="button"
              onClick={() => setGenre(g)}
              className={`h-8 px-3.5 rounded-full text-[11px] font-black cursor-pointer shrink-0 transition ${
                genre === g
                  ? 'text-white border border-white/80 shadow-md'
                  : 'bg-white/12 text-white/85 border border-white/25 hover:bg-white/20'
              }`}
              style={
                genre === g
                  ? { background: `linear-gradient(90deg, ${app.color}, ${app.accent2})` }
                  : undefined
              }
            >
              {g}
            </button>
          ))}
        </div>
      </div>

      {/* Main Scrollable Native OTT Stage */}
      <div className="flex-1 min-h-0 overflow-y-auto px-3 pb-4 space-y-4 no-scrollbar">
        {/* Hero Spotlight Banner */}
        {!playingItem && hero && (
          <div
            className="relative rounded-[26px] overflow-hidden border border-white/35 min-h-[190px] sm:min-h-[230px] flex items-end p-4 sm:p-5 shadow-2xl"
            style={{
              background: `linear-gradient(125deg, ${app.color}dd 0%, rgba(20,24,58,0.85) 60%, rgba(16,19,46,0.94) 100%)`,
            }}
          >
            <img
              src={hero.poster}
              alt={hero.title}
              className="absolute inset-0 w-full h-full object-cover opacity-55 mix-blend-luminosity"
            />
            <div
              className="absolute inset-0"
              style={{
                background: `linear-gradient(90deg, rgba(16,19,46,0.92) 0%, rgba(16,19,46,0.58) 55%, ${app.color}44 100%)`,
              }}
            />
            <div className="relative z-10 max-w-xl">
              <div className="flex items-center gap-2 mb-1.5">
                <span
                  className="px-2.5 py-0.5 rounded-full text-[10px] font-black uppercase tracking-wider text-white"
                  style={{ background: app.color }}
                >
                  {app.name} Featured
                </span>
                <span className="px-2 py-0.5 rounded-full text-[10px] font-black bg-white/20 text-amber-200 flex items-center gap-1">
                  <Star className="w-3 h-3 fill-amber-300 text-amber-300" />
                  {hero.rating}
                </span>
                <span className="text-[11px] font-bold text-white/85">{hero.quality}</span>
              </div>
              <h2 className="text-lg sm:text-2xl font-black leading-tight">{hero.title}</h2>
              <p className="text-xs sm:text-sm text-white/85 font-semibold mt-1">
                {hero.subtitle} · {hero.year} · {hero.genre}
              </p>
              <div className="mt-3 flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setPlayingItem(hero);
                    onToast(`Playing ${hero.title}`);
                  }}
                  className="crystal-poly-btn h-10 px-5 rounded-full flex items-center gap-2 text-xs sm:text-sm font-black text-white cursor-pointer"
                  style={{
                    background: `linear-gradient(90deg, ${app.color}, ${app.accent2})`,
                  }}
                >
                  <Play className="w-4 h-4 fill-white" />
                  <span>Watch Now in 4K</span>
                </button>
              </div>
            </div>
          </div>
        )}

        {/* Trending Catalog Grid */}
        <div>
          <div className="flex items-center justify-between mb-2.5 px-1">
            <div className="flex items-center gap-2 text-xs sm:text-sm font-black uppercase tracking-wider">
              <Flame className="w-4 h-4 text-amber-300" />
              <span>{app.name} · Trending &amp; Originals</span>
            </div>
            <span className="text-[11px] font-bold text-white/75">{filtered.length} titles</span>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            {filtered.map((item) => {
              const active = playingItem?.id === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    setPlayingItem(item);
                    onToast(`Streaming ${item.title}`);
                  }}
                  className={`group rounded-[22px] overflow-hidden text-left border transition cursor-pointer flex flex-col ${
                    active
                      ? 'border-amber-300 ring-2 ring-amber-300/60 bg-white/18'
                      : 'border-white/25 bg-white/10 hover:bg-white/16 hover:border-white/50'
                  }`}
                >
                  <div className="relative aspect-video w-full overflow-hidden bg-slate-900">
                    <img
                      src={item.poster}
                      alt={item.title}
                      loading="lazy"
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                    />
                    <div className="absolute inset-0 bg-gradient-to-t from-black/75 via-transparent to-transparent" />
                    <span
                      className="absolute top-2 left-2 px-2 py-0.5 rounded-full text-[9.5px] font-black text-white"
                      style={{ background: `${app.color}dd` }}
                    >
                      {item.quality}
                    </span>
                    <span className="absolute top-2 right-2 px-2 py-0.5 rounded-full text-[9.5px] font-black bg-black/55 text-amber-200 flex items-center gap-0.5">
                      <Star className="w-2.5 h-2.5 fill-amber-300 text-amber-300" />
                      {item.rating}
                    </span>
                    <div className="absolute bottom-2 right-2 w-9 h-9 rounded-full bg-white/25 backdrop-blur-md border border-white/60 flex items-center justify-center group-hover:scale-110 transition-transform">
                      <Play className="w-4 h-4 fill-white text-white ml-0.5" />
                    </div>
                  </div>
                  <div className="p-3">
                    <div className="text-xs sm:text-sm font-black line-clamp-1">{item.title}</div>
                    <div className="text-[11px] font-semibold text-white/75 line-clamp-1 mt-0.5">
                      {item.subtitle}
                    </div>
                    <div className="mt-1.5 flex items-center justify-between text-[10px] font-bold text-white/70">
                      <span>{item.genre}</span>
                      <span>{item.year}</span>
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
};

interface NativeMusicAppViewProps {
  app: HubAppItem;
  activeStation: RadioStation;
  isRadioPlaying: boolean;
  activeYtVideo: YouTubeVideoItem | null;
  onSelectStation: (st: RadioStation) => void;
  onToggleRadioPlay: () => void;
  onPlayYtVideo: (video: YouTubeVideoItem, queue: YouTubeVideoItem[], display?: PlayerDisplayMode) => void;
  onBackToWheel: () => void;
  onBackHome: () => void;
  onToast: (msg: string) => void;
}

/**
 * Full-Screen Native In-App Music & FM Streaming Experience inside S.TV+
 * ZERO "Open App", ZERO "Install App", ZERO external browser popups!
 */
export const NativeMusicAppView: React.FC<NativeMusicAppViewProps> = ({
  app,
  activeStation,
  isRadioPlaying,
  activeYtVideo,
  onSelectStation,
  onToggleRadioPlay,
  onPlayYtVideo,
  onBackToWheel,
  onBackHome,
  onToast,
}) => {
  const [search, setSearch] = useState('');
  const [seed, setSeed] = useState(0);
  const isFmService = app.region === 'FM & Audio' || app.id === 'saregama';

  const platformTracks = useMemo(() => {
    const hash = app.id.split('').reduce((acc, ch) => acc + ch.charCodeAt(0), 0) + seed * 13;
    const musicPool = YOUTUBE_VIDEOS.filter((v) => v.isMusic || v.category === 'Music' || v.category === 'Devotional');
    const rotated = musicPool.map((_, i) => musicPool[(i + hash) % musicPool.length]);
    const q = search.trim().toLowerCase();
    if (!q) return rotated;
    return rotated.filter((t) => `${t.title} ${t.channel} ${t.category}`.toLowerCase().includes(q));
  }, [app.id, seed, search]);

  const platformStations = useMemo(() => {
    const hash = app.id.split('').reduce((acc, ch) => acc + ch.charCodeAt(0), 0) + seed * 5;
    const rotated = RADIO_STATIONS.map((_, i) => RADIO_STATIONS[(i + hash) % RADIO_STATIONS.length]);
    const q = search.trim().toLowerCase();
    if (!q) return rotated;
    return rotated.filter((s) => `${s.name} ${s.language} ${s.genre}`.toLowerCase().includes(q));
  }, [app.id, seed, search]);

  return (
    <div
      className="w-full h-full flex flex-col overflow-hidden text-white"
      style={{
        background: `radial-gradient(ellipse 85% 75% at 50% 18%, ${app.color}cc 0%, #103248 56%, #0b2236 100%)`,
      }}
    >
      {/* Native Music Header */}
      <div className="flex items-center justify-between gap-2 px-3 pt-[calc(env(safe-area-inset-top,0px)+8px)] pb-2.5 shrink-0 border-b border-white/15">
        <div className="flex items-center gap-2 min-w-0">
          <button
            type="button"
            onClick={onBackToWheel}
            className="crystal-home-pill h-10 px-3.5 rounded-full flex items-center gap-1 text-xs font-black text-white cursor-pointer shrink-0 active:scale-95"
          >
            <ChevronLeft className="w-4 h-4 -ml-0.5" />
            <span>S.MUSIC</span>
          </button>

          <div className="flex items-center gap-2.5 min-w-0">
            <PlatformBrandMedallion item={app} size={38} variant="music" />
            <div className="min-w-0">
              <div className="text-sm sm:text-base font-black tracking-tight truncate flex items-center gap-2">
                <span>{app.name}</span>
                <span
                  className="px-2 py-0.5 rounded-full text-[9.5px] font-black uppercase tracking-wider border border-white/35"
                  style={{ background: `${app.color}aa` }}
                >
                  Hi-Res Native
                </span>
              </div>
              <div className="text-[10.5px] text-white/80 font-semibold truncate">
                {app.tag} · Background &amp; Lock-Screen Ready
              </div>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-1.5 shrink-0">
          <button
            type="button"
            onClick={() => {
              setSeed((s) => s + 1);
              onToast(`Loaded fresh ${app.name} mixes`);
            }}
            className="crystal-orb h-9 px-3 rounded-full flex items-center gap-1.5 text-[11px] font-black text-white cursor-pointer"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Shuffle Mix</span>
          </button>
          <button
            type="button"
            onClick={onBackHome}
            aria-label="Home"
            className="flex crystal-home-pill h-9 sm:h-10 px-3 rounded-full items-center justify-center gap-1.5 text-xs font-black text-white cursor-pointer active:scale-95"
          >
            <Home className="w-3.5 h-3.5" />
            <span>Home</span>
          </button>
        </div>
      </div>

      {/* Search Bar */}
      <div className="px-3 py-2 flex items-center justify-between gap-2 shrink-0">
        <div className="relative flex-1 max-w-md">
          <Search className="w-3.5 h-3.5 text-white/80 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder={`Search songs, playlists, FM on ${app.name}…`}
            className="w-full h-8.5 pl-8 pr-3 rounded-full bg-white/15 border border-white/35 text-xs font-bold text-white placeholder:text-white/70 focus:outline-none focus:border-white/80"
          />
        </div>
        <button
          type="button"
          onClick={() => {
            if (isFmService && platformStations[0]) {
              onSelectStation(platformStations[0]);
              onToast(`Tuning ${platformStations[0].name}`);
            } else if (platformTracks[0]) {
              onPlayYtVideo(platformTracks[0], platformTracks, 'full');
            }
          }}
          className="crystal-poly-btn h-8.5 px-4 rounded-full flex items-center gap-1.5 text-xs font-black text-white cursor-pointer shrink-0"
          style={{ background: `linear-gradient(90deg, ${app.color}, ${app.accent2})` }}
        >
          <Play className="w-3.5 h-3.5 fill-white" />
          <span>Play All</span>
        </button>
      </div>

      {/* Scrollable Native Music Stage */}
      <div className="flex-1 min-h-0 overflow-y-auto px-3 pb-5 space-y-4 no-scrollbar">
        {/* Live Radio / FM Channels Row (Featured first for FM/Audio/Retro platforms) */}
        <div className={isFmService ? 'order-1' : 'order-2'}>
          <div className="flex items-center justify-between mb-2 px-1">
            <div className="flex items-center gap-2 text-xs sm:text-sm font-black uppercase tracking-wider">
              <Radio className="w-4 h-4 text-cyan-200" />
              <span>{app.name} · Live Indian FM &amp; Audio Stations</span>
            </div>
            <span className="text-[10.5px] font-bold text-white/75">{platformStations.length} live</span>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
            {platformStations.slice(0, isFmService ? 12 : 6).map((st) => {
              const isCurrent = activeStation.id === st.id && isRadioPlaying;
              return (
                <button
                  key={st.id}
                  type="button"
                  onClick={() => {
                    if (isCurrent) onToggleRadioPlay();
                    else {
                      onSelectStation(st);
                      onToast(`Streaming ${st.name} on ${app.name}`);
                    }
                  }}
                  className={`rounded-[20px] p-3 flex items-center justify-between gap-3 border transition cursor-pointer text-left ${
                    isCurrent
                      ? 'border-amber-300 bg-white/22 shadow-lg'
                      : 'border-white/25 bg-white/10 hover:bg-white/16'
                  }`}
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <div
                      className={`w-11 h-11 rounded-full flex items-center justify-center border border-white/50 shrink-0 ${
                        isCurrent ? 'animate-spin-slow' : ''
                      }`}
                      style={{
                        background: `linear-gradient(135deg, ${st.accent}, ${app.color})`,
                      }}
                    >
                      <Disc3 className="w-5 h-5 text-white" />
                    </div>
                    <div className="min-w-0">
                      <div className="text-xs sm:text-sm font-black truncate">{st.name}</div>
                      <div className="text-[10.5px] font-semibold text-white/80 truncate">
                        {st.language} · {st.genre}
                      </div>
                    </div>
                  </div>
                  <div
                    className="w-9 h-9 rounded-full flex items-center justify-center shrink-0 border border-white/40"
                    style={{ background: isCurrent ? app.color : 'rgba(255,255,255,0.16)' }}
                  >
                    {isCurrent ? (
                      <Pause className="w-4 h-4 fill-white" />
                    ) : (
                      <Play className="w-4 h-4 fill-white ml-0.5" />
                    )}
                  </div>
                </button>
              );
            })}
          </div>
        </div>

        {/* Curated Hi-Res Tracks & Music Videos Grid */}
        <div className={isFmService ? 'order-2' : 'order-1'}>
          <div className="flex items-center justify-between mb-2 px-1">
            <div className="flex items-center gap-2 text-xs sm:text-sm font-black uppercase tracking-wider">
              <Sparkles className="w-4 h-4 text-emerald-200" />
              <span>{app.name} · {app.featuredGenre} &amp; Mixes</span>
            </div>
            <span className="text-[10.5px] font-bold text-white/75">{platformTracks.length} mixes</span>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-3">
            {platformTracks.map((track) => {
              const isPlayingTrack = activeYtVideo?.videoId === track.videoId;
              return (
                <button
                  key={`${app.id}_${track.id}`}
                  type="button"
                  onClick={() => {
                    onPlayYtVideo(track, platformTracks, 'full');
                    onToast(`Playing ${track.title}`);
                  }}
                  className={`group rounded-[22px] overflow-hidden text-left border transition cursor-pointer ${
                    isPlayingTrack
                      ? 'border-emerald-300 ring-2 ring-emerald-300/60 bg-white/20'
                      : 'border-white/25 bg-white/10 hover:bg-white/16 hover:border-white/50'
                  }`}
                >
                  <div className="relative aspect-video w-full overflow-hidden bg-slate-900">
                    <img
                      src={`https://i.ytimg.com/vi/${track.videoId}/hqdefault.jpg`}
                      alt={track.title}
                      loading="lazy"
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                    />
                    <div className="absolute inset-0 bg-gradient-to-t from-black/75 via-transparent to-transparent" />
                    <span
                      className="absolute top-2 left-2 px-2 py-0.5 rounded-full text-[9.5px] font-black text-white"
                      style={{ background: `${app.color}dd` }}
                    >
                      {track.quality}
                    </span>
                    <span className="absolute bottom-2 left-2 px-2 py-0.5 rounded-full text-[9.5px] font-black bg-black/60 text-white">
                      {track.duration}
                    </span>
                    <div className="absolute bottom-2 right-2 w-9 h-9 rounded-full bg-white/25 backdrop-blur-md border border-white/60 flex items-center justify-center group-hover:scale-110 transition-transform">
                      <Play className="w-4 h-4 fill-white text-white ml-0.5" />
                    </div>
                  </div>
                  <div className="p-3">
                    <div className="text-xs sm:text-sm font-black line-clamp-1">{track.title}</div>
                    <div className="text-[11px] font-semibold text-white/75 truncate mt-0.5">
                      {track.channel} · {app.name}
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
};

// Re-export icons used for quick reference
export { Film, Music, Tv };
