import React, { useEffect, useMemo, useState } from 'react';
import {
  Clapperboard,
  Clock,
  Grid2x2,
  Heart,
  Home,
  KeyRound,
  Layers,
  Link2,
  Radio,
  Search,
  Settings,
  SlidersHorizontal,
  Trash2,
  Tv,
  X,
} from 'lucide-react';
import {
  AppMode,
  CINEMA_CATALOG,
  GUARANTEED_HLS_STREAMS,
  JIOTV_CHANNELS,
  STV_CHANNELS,
  TvChannel,
} from '../data/stvCatalog';
import { LiveStreamPlayer } from './LiveStreamPlayer';
import { IptvChannelWheel3D } from './IptvChannelWheel3D';
import {
  IMPLAYER_RATIOS,
  ImPlayerDecoderId,
  IptvBrowseOrientation,
  IptvBrowseSection,
  XtreamAccount,
  cyclePreset,
  filterIptvChannels,
  parseIptvM3uText,
  pushRecentChannel,
  stepWheelIndex,
  validateXtreamCredentials,
} from '../utils/iptvLogic';

interface LiveTvModeViewProps {
  mode: AppMode;
  portrait: boolean;
  accent: string;
  decoder: string;
  aspectRatio: string;
  onCycleAspect: () => void;
  onBackHome: () => void;
  onOpenRadio: () => void;
  onOpenSettings: () => void;
  onToast: (msg: string) => void;
}

const XTREAM_STORAGE_KEY = 'stv_iptv_xtream_accounts_v1';
const CUSTOM_CH_STORAGE_KEY = 'stv_iptv_custom_channels_v1';
const FAV_STORAGE_KEY = 'stv_iptv_favorites_v1';
const RECENT_STORAGE_KEY = 'stv_iptv_recents_v1';

/** Signature Indian 4K/HD IPTV lineup (instant zero-buffer playback ready out of the box) */
const IPTV_SIGNATURE_CHANNELS: TvChannel[] = [
  { id: 'sp4k', number: 1, name: 'STAR PLUS . 4K', language: 'Hindi', category: 'Entertainment', source: 'IPTV', hd: true, nowPlaying: 'Anupamaa · 4K Live', nextUp: 'Yeh Rishta Kya Kehlata Hai', progress: 62, accent: '#e11d48', streamUrl: GUARANTEED_HLS_STREAMS[0], fallbackUrl: GUARANTEED_HLS_STREAMS[4] },
  { id: 'sab4k', number: 2, name: 'SONY SAB . 4K', language: 'Hindi', category: 'Entertainment', source: 'IPTV', hd: true, nowPlaying: 'Taarak Mehta Ka Ooltah Chashmah', nextUp: 'Wagle Ki Duniya', progress: 54, accent: '#ea580c', streamUrl: GUARANTEED_HLS_STREAMS[1], fallbackUrl: GUARANTEED_HLS_STREAMS[5] },
  { id: 'col4k', number: 3, name: 'COLORS . 4K', language: 'Hindi', category: 'Entertainment', source: 'IPTV', hd: true, nowPlaying: 'Laughter Chefs Unlimited', nextUp: 'Shiv Shakti', progress: 48, accent: '#9333ea', streamUrl: GUARANTEED_HLS_STREAMS[2], fallbackUrl: GUARANTEED_HLS_STREAMS[3] },
  { id: 'colr', number: 4, name: 'Colors Rishtey TV', language: 'Hindi', category: 'Entertainment', source: 'IPTV', hd: true, nowPlaying: 'Classic Family Drama', nextUp: 'Evening Special', progress: 40, accent: '#db2777', streamUrl: GUARANTEED_HLS_STREAMS[3], fallbackUrl: GUARANTEED_HLS_STREAMS[0] },
  { id: 'zeetv', number: 5, name: 'ZEE TV . 4K', language: 'Hindi', category: 'Entertainment', source: 'IPTV', hd: true, nowPlaying: 'Kumkum Bhagya HD', nextUp: 'Bhagya Lakshmi', progress: 70, accent: '#f59e0b', streamUrl: GUARANTEED_HLS_STREAMS[4], fallbackUrl: GUARANTEED_HLS_STREAMS[1] },
  { id: 'starbh', number: 6, name: 'STAR BHARAT . 4K', language: 'Hindi', category: 'Entertainment', source: 'IPTV', hd: true, nowPlaying: 'Shaitani Rasmein', nextUp: 'Savdhaan India', progress: 51, accent: '#06b6d4', streamUrl: GUARANTEED_HLS_STREAMS[5], fallbackUrl: GUARANTEED_HLS_STREAMS[0] },
  { id: 'stgold', number: 7, name: 'STAR GOLD . 4K', language: 'Hindi', category: 'Movies', source: 'IPTV', hd: true, nowPlaying: 'Blockbuster Premiere 4K', nextUp: 'Bollywood Action Night', progress: 58, accent: '#facc15', streamUrl: GUARANTEED_HLS_STREAMS[0], fallbackUrl: GUARANTEED_HLS_STREAMS[2] },
  { id: 'stsprt', number: 8, name: 'STAR SPORTS 1 HD', language: 'Hindi', category: 'Sports', source: 'IPTV', hd: true, nowPlaying: 'Cricket Live · IND vs AUS', nextUp: 'Match Analysis Show', progress: 76, accent: '#2563eb', streamUrl: GUARANTEED_HLS_STREAMS[1], fallbackUrl: GUARANTEED_HLS_STREAMS[4] },
];

function safeLoadJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

export const LiveTvModeView: React.FC<LiveTvModeViewProps> = ({
  mode,
  portrait,
  accent,
  onBackHome,
  onOpenRadio,
  onOpenSettings,
  onToast,
}) => {
  // Dual orientation: starts in Vertical 3D browse -> clicking any channel switches to Horizontal Player + Horizontal 3D Wheel!
  const [browseOrientation, setBrowseOrientation] = useState<IptvBrowseOrientation>('vertical');
  const [showWheelOverlay, setShowWheelOverlay] = useState(true);
  const [section, setSection] = useState<IptvBrowseSection>('LIVE');
  const [searchOpen, setSearchOpen] = useState(false);
  const [query, setQuery] = useState('');

  // iMPlayer / MX local player presets (IPTV defaults to Stretch + HW+)
  const [imRatio, setImRatio] = useState<string>(IMPLAYER_RATIOS[0]);
  const [imDecoder, setImDecoder] = useState<ImPlayerDecoderId>('HW+');

  // Saved Favorites, Recents, Xtream Accounts & Custom M3U Channels
  const [favorites, setFavorites] = useState<string[]>(() =>
    safeLoadJson<string[]>(FAV_STORAGE_KEY, ['sp4k', 'sab4k', 'zeetv'])
  );
  const [recents, setRecents] = useState<string[]>(() =>
    safeLoadJson<string[]>(RECENT_STORAGE_KEY, ['sp4k', 'sab4k'])
  );
  const [xtreamAccounts, setXtreamAccounts] = useState<XtreamAccount[]>(() =>
    safeLoadJson<XtreamAccount[]>(XTREAM_STORAGE_KEY, [])
  );
  const [customChannels, setCustomChannels] = useState<TvChannel[]>(() =>
    safeLoadJson<TvChannel[]>(CUSTOM_CH_STORAGE_KEY, [])
  );

  // Xtream Codes + M3U Login Modal state
  const [loginModalOpen, setLoginModalOpen] = useState(false);
  const [loginTab, setLoginTab] = useState<'xtream' | 'm3u'>('xtream');
  const [xtName, setXtName] = useState('');
  const [xtServer, setXtServer] = useState('');
  const [xtUser, setXtUser] = useState('');
  const [xtPass, setXtPass] = useState('');
  const [xtFormat, setXtFormat] = useState<'m3u8' | 'ts'>('m3u8');
  const [m3uInput, setM3uInput] = useState('');
  const [loginError, setLoginError] = useState<string | null>(null);
  const [isConnecting, setIsConnecting] = useState(false);

  useEffect(() => {
    try {
      localStorage.setItem(FAV_STORAGE_KEY, JSON.stringify(favorites));
    } catch {
      // ignore
    }
  }, [favorites]);

  useEffect(() => {
    try {
      localStorage.setItem(RECENT_STORAGE_KEY, JSON.stringify(recents));
    } catch {
      // ignore
    }
  }, [recents]);

  useEffect(() => {
    try {
      localStorage.setItem(XTREAM_STORAGE_KEY, JSON.stringify(xtreamAccounts));
    } catch {
      // ignore
    }
  }, [xtreamAccounts]);

  useEffect(() => {
    try {
      localStorage.setItem(CUSTOM_CH_STORAGE_KEY, JSON.stringify(customChannels));
    } catch {
      // ignore
    }
  }, [customChannels]);

  // Build full channel catalog for IPTV / Jio TV / S.TV
  const baseChannels = useMemo<TvChannel[]>(() => {
    const movieChannels: TvChannel[] = CINEMA_CATALOG.slice(0, 6).map((m, idx) => ({
      id: `vod_${m.id}`,
      number: 90 + idx,
      name: m.title,
      language: 'Hindi',
      category: 'Movies',
      source: 'IPTV',
      hd: true,
      nowPlaying: `${m.year} · ${m.genre}`,
      nextUp: '4K Cinema VOD',
      progress: 34,
      accent: ['#f59e0b', '#ec4899', '#06b6d4', '#a855f7'][idx % 4],
      streamUrl: m.streamUrl,
      fallbackUrl: GUARANTEED_HLS_STREAMS[idx % GUARANTEED_HLS_STREAMS.length],
    }));

    if (mode === 'JIOTV') {
      return [...customChannels, ...JIOTV_CHANNELS, ...IPTV_SIGNATURE_CHANNELS.slice(0, 4)];
    }
    if (mode === 'STV') {
      return [...customChannels, ...STV_CHANNELS, ...IPTV_SIGNATURE_CHANNELS.slice(0, 4)];
    }
    return [...customChannels, ...IPTV_SIGNATURE_CHANNELS, ...STV_CHANNELS, ...movieChannels];
  }, [mode, customChannels]);

  const filteredChannels = useMemo(
    () =>
      filterIptvChannels({
        allChannels: baseChannels,
        section,
        query,
        favorites,
        recents,
      }),
    [baseChannels, section, query, favorites, recents]
  );

  const [activeChannelId, setActiveChannelId] = useState<string>(
    () => IPTV_SIGNATURE_CHANNELS[0].id
  );

  const activeChannel = useMemo(
    () =>
      filteredChannels.find((c) => c.id === activeChannelId) ||
      baseChannels.find((c) => c.id === activeChannelId) ||
      filteredChannels[0] ||
      baseChannels[0],
    [filteredChannels, baseChannels, activeChannelId]
  );

  const handleToggleFavorite = (id: string) => {
    setFavorites((prev) => {
      const exists = prev.includes(id);
      const next = exists ? prev.filter((x) => x !== id) : [id, ...prev];
      onToast(exists ? 'Removed from Favorites' : 'Added to Favorites');
      return next;
    });
  };

  /** Clicking ANY channel in Vertical Mode switches to Horizontal Mode + Plays immediately! */
  const handleSelectAndPlay = (ch: TvChannel) => {
    setActiveChannelId(ch.id);
    setRecents((prev) => pushRecentChannel(prev, ch.id));
    setBrowseOrientation('horizontal');
    setShowWheelOverlay(true);
    onToast(`Tuning ${ch.name} · iMPlayer Zero-Buffer`);
  };

  const handleStepChannel = (delta: number) => {
    const list = filteredChannels.length > 0 ? filteredChannels : baseChannels;
    if (list.length === 0) return;
    const curIdx = Math.max(
      0,
      list.findIndex((c) => c.id === activeChannel?.id)
    );
    const nextIdx = stepWheelIndex(curIdx, delta, list.length);
    const nextCh = list[nextIdx];
    if (nextCh) {
      setActiveChannelId(nextCh.id);
      setRecents((prev) => pushRecentChannel(prev, nextCh.id));
    }
  };

  const handleCycleImRatio = () => {
    const next = cyclePreset(IMPLAYER_RATIOS, imRatio as (typeof IMPLAYER_RATIOS)[number]);
    setImRatio(next);
    onToast(`Aspect Ratio · ${next}`);
  };

  // ==================== XTREAM CODES & M3U LOGIN SUBMIT ====================
  const handleSaveXtreamAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoginError(null);
    const check = validateXtreamCredentials(xtServer, xtUser, xtPass, xtFormat);
    if (!check.ok || !check.normalizedServer || !check.playerApiUrl) {
      setLoginError(check.error || 'Please enter valid Xtream credentials');
      return;
    }

    setIsConnecting(true);
    const accountName = xtName.trim() || `${xtUser.trim()} IPTV`;
    let importedCount = 0;

    try {
      const res = await fetch(`${check.playerApiUrl}&action=get_live_streams`);
      if (res.ok) {
        const data = await res.json();
        if (Array.isArray(data) && data.length > 0) {
          const mapped: TvChannel[] = data.slice(0, 120).map((item, idx) => {
            const streamId = item?.stream_id ?? idx + 1;
            const ext = xtFormat === 'ts' ? 'ts' : 'm3u8';
            return {
              id: `xt_${streamId}_${Date.now()}`,
              number: idx + 1,
              name: String(item?.name || `Channel ${idx + 1}`),
              language: 'IPTV',
              category: String(item?.category_name || 'Xtream Live'),
              source: 'IPTV',
              hd: /4k|fhd|hd|1080/i.test(String(item?.name || '')),
              nowPlaying: `${accountName} · Live`,
              nextUp: 'iMPlayer Live EPG',
              progress: 50,
              accent: ['#facc15', '#06b6d4', '#ec4899', '#22c55e', '#a855f7'][idx % 5],
              streamUrl: `${check.normalizedServer}/live/${encodeURIComponent(xtUser.trim())}/${encodeURIComponent(xtPass.trim())}/${streamId}.${ext}`,
              fallbackUrl: GUARANTEED_HLS_STREAMS[idx % GUARANTEED_HLS_STREAMS.length],
              logoUrl: typeof item?.stream_icon === 'string' && item.stream_icon ? item.stream_icon : undefined,
            };
          });
          setCustomChannels((prev) => [...mapped, ...prev]);
          importedCount = mapped.length;
        }
      }
    } catch {
      // Browser CORS on external Xtream server — still persist account cleanly
    } finally {
      setIsConnecting(false);
    }

    const newAcc: XtreamAccount = {
      id: `xt_acc_${Date.now()}`,
      name: accountName,
      server: check.normalizedServer,
      username: xtUser.trim(),
      password: xtPass.trim(),
      streamFormat: xtFormat,
      addedAt: Date.now(),
    };
    setXtreamAccounts((prev) => [newAcc, ...prev.filter((a) => a.username !== newAcc.username || a.server !== newAcc.server)]);
    setLoginModalOpen(false);
    setXtName('');
    setXtServer('');
    setXtUser('');
    setXtPass('');
    onToast(
      importedCount > 0
        ? `Xtream Connected · ${importedCount} Channels Loaded`
        : `Xtream ID "${accountName}" Saved · Ready for Live Streams`
    );
  };

  const handleImportM3u = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoginError(null);
    const raw = m3uInput.trim();
    if (!raw) {
      setLoginError('Paste an M3U playlist URL or #EXTINF playlist text');
      return;
    }

    setIsConnecting(true);
    let text = raw;
    if (/^https?:\/\//i.test(raw) && !raw.includes('\n')) {
      try {
        const res = await fetch(raw);
        if (res.ok) text = await res.text();
      } catch {
        // Fall through: parseIptvM3uText handles direct stream URLs
      }
    }
    setIsConnecting(false);

    const parsed = parseIptvM3uText(text, GUARANTEED_HLS_STREAMS[0]);
    if (parsed.length === 0) {
      setLoginError('No valid http(s) streams found in M3U input');
      return;
    }

    setCustomChannels((prev) => [...parsed, ...prev]);
    setM3uInput('');
    setLoginModalOpen(false);
    setSection('LIVE');
    onToast(`Imported ${parsed.length} IPTV Channels from M3U`);
  };

  const sectionTabs: {
    id: IptvBrowseSection;
    label: string;
    icon: React.ReactNode;
    c1: string;
    c2: string;
  }[] = [
    { id: 'LIVE', label: 'Live', icon: <Tv className="w-3.5 h-3.5" />, c1: '#facc15', c2: '#ea580c' },
    { id: 'MOVIES', label: 'Movies', icon: <Clapperboard className="w-3.5 h-3.5" />, c1: '#f97316', c2: '#e11d48' },
    { id: 'SERIES', label: 'Series', icon: <Layers className="w-3.5 h-3.5" />, c1: '#a855f7', c2: '#6366f1' },
    { id: 'RADIO', label: 'Radio', icon: <Radio className="w-3.5 h-3.5" />, c1: '#ec4899', c2: '#f43f5e' },
    { id: 'FAV', label: 'Fav', icon: <Heart className="w-3.5 h-3.5" />, c1: '#fb7185', c2: '#be123c' },
    { id: 'RECENT', label: 'Recent', icon: <Clock className="w-3.5 h-3.5" />, c1: '#38bdf8', c2: '#0284c7' },
  ];

  const modeTitle = mode === 'JIOTV' ? 'Jio TV+' : mode === 'STV' ? 'S.TV Live' : 'iMPlayer IPTV';
  const bgGradient =
    mode === 'JIOTV'
      ? 'radial-gradient(ellipse 75% 65% at 50% 30%, #1d4ed8 0%, #1e3a8a 52%, #0c1738 100%)'
      : mode === 'STV'
      ? 'radial-gradient(ellipse 75% 65% at 50% 30%, #0e7490 0%, #0f4c5c 52%, #07222b 100%)'
      : 'radial-gradient(ellipse 75% 65% at 50% 25%, #854d0e 0%, #451a03 48%, #1c1008 100%)';

  return (
    <div
      data-testid="iptv-mode-root"
      data-orientation={browseOrientation}
      className="relative w-full h-full flex flex-col overflow-hidden text-white"
      style={{ background: bgGradient }}
    >
      {/* ==================== TOP 3D HD CRYSTAL NAVIGATION BAR ==================== */}
      <header className="relative z-30 shrink-0 px-2.5 sm:px-4 pt-2 pb-1.5 flex flex-wrap sm:flex-nowrap items-center justify-between gap-x-2 gap-y-1.5">
        {/* Left: Home 3D Orb + Mode Title */}
        <div className="order-1 flex items-center gap-2 shrink-0">
          <button
            type="button"
            onClick={onBackHome}
            aria-label="Back to Home"
            className="crystal-3d-btn w-9 h-9 sm:w-10 sm:h-10 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
          >
            <Home className="w-4 h-4 text-amber-200" />
          </button>

          <div className="flex flex-col leading-tight">
            <span
              className="text-xs sm:text-sm font-black tracking-wider uppercase text-amber-100 whitespace-nowrap"
              style={{ fontFamily: 'var(--font-display)' }}
            >
              {modeTitle}
            </span>
            <span className="text-[9.5px] sm:text-[10px] font-bold text-white/75 whitespace-nowrap tabular-nums">
              {filteredChannels.length} Channels · {browseOrientation === 'vertical' ? 'Vertical 3D' : 'Horizontal 3D'}
            </span>
          </div>
        </div>

        {/* Center (Row 2 on mobile, middle on desktop): 6 3D HD Crystal Section Orbs */}
        <nav
          aria-label="IPTV sections"
          className="order-3 sm:order-2 w-full sm:w-auto sm:flex-1 sm:justify-center flex items-center gap-1.5 sm:gap-2 overflow-x-auto no-scrollbar py-0.5"
        >
          {sectionTabs.map((t) => {
            const active = section === t.id;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => {
                  if (t.id === 'RADIO') {
                    onOpenRadio();
                    return;
                  }
                  setSection(t.id);
                }}
                aria-label={`${t.label} channels`}
                aria-pressed={active}
                style={
                  active
                    ? {
                        background: `linear-gradient(145deg, ${t.c1}dd, ${t.c2}dd)`,
                        boxShadow: `0 8px 20px -4px rgba(0,0,0,0.5), 0 0 18px -2px ${t.c1}cc, inset 0 2px 2px rgba(255,255,255,0.95)`,
                      }
                    : undefined
                }
                className={`crystal-3d-btn h-8 sm:h-9 px-2.5 sm:px-3 rounded-full flex items-center gap-1.5 text-[10.5px] sm:text-[11px] font-black uppercase tracking-wide whitespace-nowrap shrink-0 cursor-pointer ${
                  active ? 'crystal-3d-btn-active text-white' : 'text-white/90'
                }`}
              >
                {t.icon}
                <span>{t.label}</span>
              </button>
            );
          })}
        </nav>

        {/* Right: Search + Vertical/Horizontal Toggle + IPTV ID (Xtream/M3U) + Settings (All 3D HD Crystal Orbs) */}
        <div className="order-2 sm:order-3 flex items-center gap-1.5 shrink-0">
          <button
            type="button"
            onClick={() => setSearchOpen((s) => !s)}
            aria-label="Toggle channel search"
            className={`crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center cursor-pointer shrink-0 ${
              searchOpen ? 'crystal-3d-btn-active' : ''
            }`}
          >
            <Search className="w-4 h-4 text-cyan-200" />
          </button>

          <button
            type="button"
            onClick={() => {
              const next: IptvBrowseOrientation =
                browseOrientation === 'vertical' ? 'horizontal' : 'vertical';
              setBrowseOrientation(next);
              if (next === 'horizontal') setShowWheelOverlay(true);
            }}
            aria-label={
              browseOrientation === 'vertical'
                ? 'Switch to Horizontal 3D Player'
                : 'Switch to Vertical 3D Channels'
            }
            className={`crystal-3d-btn h-9 px-3 rounded-full flex items-center gap-1.5 text-[11px] font-black whitespace-nowrap shrink-0 cursor-pointer ${
              browseOrientation === 'horizontal' ? 'crystal-3d-btn-active text-amber-200' : 'text-white'
            }`}
          >
            {browseOrientation === 'vertical' ? (
              <>
                <Layers className="w-3.5 h-3.5 text-amber-300" />
                <span className="hidden md:inline">Horizontal</span>
              </>
            ) : (
              <>
                <Grid2x2 className="w-3.5 h-3.5 text-cyan-300" />
                <span className="hidden md:inline">Vertical</span>
              </>
            )}
          </button>

          <button
            type="button"
            onClick={() => {
              setLoginError(null);
              setLoginModalOpen(true);
            }}
            aria-label="IPTV ID Xtream and M3U Login"
            className="crystal-3d-btn h-9 px-3 rounded-full flex items-center gap-1.5 text-[11px] font-black text-amber-100 whitespace-nowrap shrink-0 cursor-pointer"
            style={{
              background:
                'linear-gradient(145deg, rgba(245,158,11,0.52), rgba(180,83,9,0.58))',
            }}
          >
            <KeyRound className="w-3.5 h-3.5 text-amber-200" />
            <span>IPTV ID</span>
          </button>

          <button
            type="button"
            onClick={onOpenSettings}
            aria-label="Open App Settings"
            className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center cursor-pointer shrink-0"
          >
            <Settings className="w-4 h-4 text-white" />
          </button>
        </div>
      </header>

      {/* Expandable 3D Crystal Search Strip */}
      {searchOpen && (
        <div className="relative z-20 shrink-0 px-3 sm:px-5 pb-2">
          <div className="crystal-glass rounded-full px-3.5 py-1.5 flex items-center gap-2 max-w-md mx-auto">
            <Search className="w-4 h-4 text-amber-200 shrink-0" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search Star Plus, Sony SAB, Sports, Movies…"
              aria-label="Search IPTV channels"
              className="w-full bg-transparent text-xs sm:text-sm font-bold text-white placeholder:text-white/60 focus:outline-none"
            />
            {query && (
              <button
                type="button"
                onClick={() => setQuery('')}
                aria-label="Clear search"
                className="text-white/80 hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            )}
          </div>
        </div>
      )}

      {/* ==================== MAIN DUAL-MODE STAGE ==================== */}
      <main className="relative z-10 flex-1 min-h-0 px-2.5 sm:px-4 pb-2.5 flex flex-col">
        {browseOrientation === 'vertical' ? (
          /* VERTICAL MODE: Scrollable 3D HD Crystal Sphere Channel Gallery — Click Any Channel -> Horizontal Player + 3D Wheel! */
          <div className="flex-1 min-h-0 flex flex-col">
            <div className="shrink-0 flex items-center justify-between px-2 pb-1.5">
              <div className="text-[11px] font-extrabold text-amber-100/90 tracking-wide">
                Tap any 3D channel orb to play in Horizontal iMPlayer + MX Player
              </div>
              {xtreamAccounts.length > 0 && (
                <div className="text-[10.5px] font-black text-emerald-300 whitespace-nowrap">
                  Xtream Active: {xtreamAccounts[0].name}
                </div>
              )}
            </div>

            <div className="flex-1 min-h-0">
              <IptvChannelWheel3D
                channels={filteredChannels}
                activeChannelId={activeChannel?.id ?? null}
                orientation="vertical"
                portrait={portrait}
                favorites={favorites}
                onToggleFavorite={handleToggleFavorite}
                onSelectAndPlay={handleSelectAndPlay}
              />
            </div>
          </div>
        ) : (
          /* HORIZONTAL MODE: Full Zero-Buffer iMPlayer + MX Player with Docked Horizontal 3D CoverFlow Channel Wheel */
          <div className="flex-1 min-h-0 w-full">
            {activeChannel && (
              <LiveStreamPlayer
                title={activeChannel.name}
                subtitle={`${activeChannel.language} · ${activeChannel.category}`}
                streamUrl={activeChannel.streamUrl}
                fallbackUrl={activeChannel.fallbackUrl}
                isLive={activeChannel.category !== 'Movies'}
                aspectRatio={imRatio}
                onCycleAspect={handleCycleImRatio}
                accent={activeChannel.accent || accent}
                badgeText={activeChannel.hd ? '4K LIVE' : 'HD LIVE'}
                channelNumber={activeChannel.number}
                nowPlaying={activeChannel.nowPlaying}
                nextUp={activeChannel.nextUp}
                epgProgress={activeChannel.progress}
                isFavorite={favorites.includes(activeChannel.id)}
                onToggleFavorite={() => handleToggleFavorite(activeChannel.id)}
                onPrevChannel={() => handleStepChannel(-1)}
                onNextChannel={() => handleStepChannel(1)}
                showChannelWheel={showWheelOverlay}
                onToggleChannelWheel={() => setShowWheelOverlay((s) => !s)}
                onSwitchToVertical={() => setBrowseOrientation('vertical')}
                decoderMode={imDecoder}
                onChangeDecoderMode={setImDecoder}
                onToast={onToast}
                bottomOverlay={
                  <IptvChannelWheel3D
                    channels={filteredChannels.length > 0 ? filteredChannels : baseChannels}
                    activeChannelId={activeChannel.id}
                    orientation="horizontal"
                    portrait={portrait}
                    favorites={favorites}
                    onToggleFavorite={handleToggleFavorite}
                    onSelectAndPlay={handleSelectAndPlay}
                    compactOverlay
                  />
                }
              />
            )}
          </div>
        )}
      </main>

      {/* ==================== XTREAM CODES + M3U LOGIN MODAL ==================== */}
      {loginModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="IPTV Xtream Codes and M3U Login"
          className="fixed inset-0 z-[90] flex items-center justify-center p-4 bg-slate-950/65 backdrop-blur-md"
          onClick={() => setLoginModalOpen(false)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="menu-glass-shell w-full max-w-md rounded-3xl p-5 text-white max-h-[88vh] overflow-y-auto crystal-scroll"
          >
            <div className="flex items-center justify-between pb-3 border-b border-white/20">
              <div>
                <h2
                  className="text-base font-black uppercase tracking-wider text-amber-200"
                  style={{ fontFamily: 'var(--font-display)' }}
                >
                  iMPlayer IPTV Login
                </h2>
                <p className="text-[11px] font-semibold text-white/80">
                  Connect Xtream Codes TV ID or M3U Playlist
                </p>
              </div>
              <button
                type="button"
                onClick={() => setLoginModalOpen(false)}
                aria-label="Close IPTV Login modal"
                className="crystal-3d-btn w-8 h-8 rounded-full flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {/* Mode Switcher Tabs */}
            <div className="mt-3 grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => {
                  setLoginTab('xtream');
                  setLoginError(null);
                }}
                className={`crystal-3d-btn h-9 rounded-full flex items-center justify-center gap-1.5 text-xs font-black cursor-pointer ${
                  loginTab === 'xtream' ? 'crystal-3d-btn-active text-amber-200' : 'text-white/85'
                }`}
              >
                <KeyRound className="w-3.5 h-3.5" />
                <span>Xtream Codes ID</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  setLoginTab('m3u');
                  setLoginError(null);
                }}
                className={`crystal-3d-btn h-9 rounded-full flex items-center justify-center gap-1.5 text-xs font-black cursor-pointer ${
                  loginTab === 'm3u' ? 'crystal-3d-btn-active text-amber-200' : 'text-white/85'
                }`}
              >
                <Link2 className="w-3.5 h-3.5" />
                <span>M3U URL / Paste</span>
              </button>
            </div>

            {loginError && (
              <div
                role="alert"
                className="mt-3 rounded-2xl bg-rose-500/25 border border-rose-300/60 px-3 py-2 text-xs font-bold text-rose-100"
              >
                {loginError}
              </div>
            )}

            {loginTab === 'xtream' ? (
              <form onSubmit={handleSaveXtreamAccount} className="mt-3.5 space-y-3">
                <div>
                  <label htmlFor="xt-name" className="block text-[11px] font-bold text-amber-100 mb-1">
                    Playlist Name (Optional)
                  </label>
                  <input
                    id="xt-name"
                    type="text"
                    value={xtName}
                    onChange={(e) => setXtName(e.target.value)}
                    placeholder="My Home 4K IPTV"
                    className="w-full rounded-2xl bg-slate-950/55 border border-white/35 px-3.5 py-2 text-xs font-semibold text-white placeholder:text-white/45 focus:outline-none focus:border-amber-300"
                  />
                </div>
                <div>
                  <label htmlFor="xt-server" className="block text-[11px] font-bold text-amber-100 mb-1">
                    Server URL *
                  </label>
                  <input
                    id="xt-server"
                    type="text"
                    value={xtServer}
                    onChange={(e) => setXtServer(e.target.value)}
                    placeholder="http://server.example.com:8080"
                    className="w-full rounded-2xl bg-slate-950/55 border border-white/35 px-3.5 py-2 text-xs font-semibold text-white placeholder:text-white/45 focus:outline-none focus:border-amber-300"
                  />
                </div>
                <div className="grid grid-cols-2 gap-2">
                  <div>
                    <label htmlFor="xt-user" className="block text-[11px] font-bold text-amber-100 mb-1">
                      Username / ID *
                    </label>
                    <input
                      id="xt-user"
                      type="text"
                      value={xtUser}
                      onChange={(e) => setXtUser(e.target.value)}
                      placeholder="username"
                      className="w-full rounded-2xl bg-slate-950/55 border border-white/35 px-3.5 py-2 text-xs font-semibold text-white placeholder:text-white/45 focus:outline-none focus:border-amber-300"
                    />
                  </div>
                  <div>
                    <label htmlFor="xt-pass" className="block text-[11px] font-bold text-amber-100 mb-1">
                      Password *
                    </label>
                    <input
                      id="xt-pass"
                      type="password"
                      value={xtPass}
                      onChange={(e) => setXtPass(e.target.value)}
                      placeholder="password"
                      className="w-full rounded-2xl bg-slate-950/55 border border-white/35 px-3.5 py-2 text-xs font-semibold text-white placeholder:text-white/45 focus:outline-none focus:border-amber-300"
                    />
                  </div>
                </div>

                <div className="flex items-center justify-between pt-1">
                  <span className="text-[11px] font-bold text-white/85 flex items-center gap-1.5">
                    <SlidersHorizontal className="w-3.5 h-3.5 text-cyan-300" />
                    Stream Output
                  </span>
                  <div className="flex items-center gap-1.5">
                    {(['m3u8', 'ts'] as const).map((fmt) => (
                      <button
                        key={fmt}
                        type="button"
                        onClick={() => setXtFormat(fmt)}
                        className={`crystal-3d-btn h-7 px-3 rounded-full text-[10.5px] font-black uppercase cursor-pointer ${
                          xtFormat === fmt ? 'crystal-3d-btn-active text-amber-200' : 'text-white/80'
                        }`}
                      >
                        {fmt === 'm3u8' ? 'HLS .m3u8' : 'MPEG-TS'}
                      </button>
                    ))}
                  </div>
                </div>

                <button
                  type="submit"
                  disabled={isConnecting}
                  className="crystal-3d-btn crystal-3d-btn-active w-full h-10 rounded-full text-xs font-black uppercase tracking-wider text-white cursor-pointer"
                  style={{
                    background: 'linear-gradient(135deg, #f59e0b, #ea580c)',
                  }}
                >
                  {isConnecting ? 'Connecting Xtream Portal…' : 'Connect & Load IPTV Channels'}
                </button>
              </form>
            ) : (
              <form onSubmit={handleImportM3u} className="mt-3.5 space-y-3">
                <div>
                  <label htmlFor="m3u-text" className="block text-[11px] font-bold text-amber-100 mb-1">
                    M3U URL or #EXTM3U Playlist Text *
                  </label>
                  <textarea
                    id="m3u-text"
                    rows={4}
                    value={m3uInput}
                    onChange={(e) => setM3uInput(e.target.value)}
                    placeholder="https://example.com/playlist.m3u8 or paste #EXTINF lines…"
                    className="w-full rounded-2xl bg-slate-950/55 border border-white/35 px-3.5 py-2 text-xs font-semibold text-white placeholder:text-white/45 focus:outline-none focus:border-amber-300 resize-none"
                  />
                </div>
                <button
                  type="submit"
                  disabled={isConnecting}
                  className="crystal-3d-btn crystal-3d-btn-active w-full h-10 rounded-full text-xs font-black uppercase tracking-wider text-white cursor-pointer"
                  style={{
                    background: 'linear-gradient(135deg, #06b6d4, #2563eb)',
                  }}
                >
                  {isConnecting ? 'Importing M3U…' : 'Import M3U Playlist'}
                </button>
              </form>
            )}

            {/* Saved Xtream Accounts List */}
            {xtreamAccounts.length > 0 && (
              <div className="mt-4 pt-3 border-t border-white/20 space-y-1.5">
                <div className="text-[10.5px] font-black uppercase tracking-wider text-cyan-200">
                  Saved IPTV IDs ({xtreamAccounts.length})
                </div>
                {xtreamAccounts.map((acc) => (
                  <div
                    key={acc.id}
                    className="crystal-glass rounded-2xl px-3 py-2 flex items-center justify-between gap-2"
                  >
                    <div className="min-w-0">
                      <div className="text-xs font-black text-white truncate">{acc.name}</div>
                      <div className="text-[10px] font-semibold text-white/70 truncate">
                        {acc.username} · {acc.server}
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => {
                        setXtreamAccounts((prev) => prev.filter((a) => a.id !== acc.id));
                        onToast(`Removed ${acc.name}`);
                      }}
                      aria-label={`Remove ${acc.name}`}
                      className="crystal-3d-btn w-7 h-7 rounded-full flex items-center justify-center text-rose-200 cursor-pointer shrink-0"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
