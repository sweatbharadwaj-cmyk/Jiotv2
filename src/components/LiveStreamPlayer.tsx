import React, { useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';
import mpegts from 'mpegts.js';
import {
  Check,
  ChevronLeft,
  ChevronRight,
  Cpu,
  Grid2x2,
  Headphones,
  Heart,
  Layers,
  Loader2,
  Lock,
  Maximize,
  Minimize,
  Pause,
  PictureInPicture2,
  Play,
  RefreshCw,
  RotateCcw,
  RotateCw,
  Scaling,
  Settings,
  Subtitles,
  Sun,
  Tv,
  Unlock,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import {
  setBackgroundKeepAlive,
  setScreenWakeLock,
  syncLockScreenMediaSession,
} from '../utils/mediaSession';
import {
  IMPLAYER_AUDIO_DELAYS,
  IMPLAYER_AUDIO_TRACKS,
  IMPLAYER_BUFFERS,
  IMPLAYER_DECODERS,
  IMPLAYER_RATIOS,
  IMPLAYER_STREAM_FORMATS,
  IMPLAYER_SUBTITLES,
  IMPLAYER_USER_AGENTS,
  ImPlayerDecoderId,
  classifyStreamUrlKind,
  cyclePreset,
  getXtreamHlsFallbackUrl,
  getXtreamTsSiblingUrl,
  resolveMxSwipeGesture,
} from '../utils/iptvLogic';
import { CrystalTheme500, DEFAULT_CRYSTAL_THEME_500 } from '../utils/themeCatalog';

/** Remembers the fastest winning transport per host so subsequent channel zaps connect on attempt #1 (0ms wasted!) */
type TransportMode = 'direct-hls' | 'proxy-hls' | 'proxy-ts' | 'direct-vod' | 'proxy-vod';
const hostTransportCache = new Map<string, TransportMode>();

function extractHostKey(rawUrl: string): string {
  try {
    return new URL(rawUrl).host.toLowerCase();
  } catch {
    return '';
  }
}

export interface LiveStreamPlayerProps {
  title: string;
  subtitle?: string;
  streamUrl: string;
  fallbackUrl?: string;
  prefetchUrls?: string[];
  isLive?: boolean;
  aspectRatio?: string;
  onCycleAspect?: () => void;
  accent?: string;
  badgeText?: string;
  posterUrl?: string;
  channelNumber?: number;
  nowPlaying?: string;
  nextUp?: string;
  epgProgress?: number;
  isFavorite?: boolean;
  onToggleFavorite?: () => void;
  onPrevChannel?: () => void;
  onNextChannel?: () => void;
  showChannelWheel?: boolean;
  onToggleChannelWheel?: () => void;
  onHideChannelWheel?: () => void;
  onSwitchToVertical?: () => void;
  decoderMode?: ImPlayerDecoderId;
  onChangeDecoderMode?: (next: ImPlayerDecoderId) => void;
  defaultBufferMode?: string;
  defaultStreamFormat?: string;
  defaultUserAgent?: string;
  activeTheme?: CrystalTheme500;
  onToast?: (msg: string) => void;
  bottomOverlay?: React.ReactNode;
}

function getHlsBufferConfig(bufferMode: string) {
  switch (bufferMode) {
    case 'Low Latency':
      return { maxBufferLength: 5, maxMaxBufferLength: 10, liveSyncDurationCount: 1, liveMaxLatencyDurationCount: 3 };
    case 'Small (1.5s)':
      return { maxBufferLength: 7, maxMaxBufferLength: 14, liveSyncDurationCount: 2, liveMaxLatencyDurationCount: 4 };
    case 'Big (8s)':
      return { maxBufferLength: 18, maxMaxBufferLength: 36, liveSyncDurationCount: 3, liveMaxLatencyDurationCount: 7 };
    case 'Extra Big (15s)':
      return { maxBufferLength: 28, maxMaxBufferLength: 55, liveSyncDurationCount: 4, liveMaxLatencyDurationCount: 10 };
    default:
      // Instant-Zap Zero-Buffer Default
      return { maxBufferLength: 8, maxMaxBufferLength: 18, liveSyncDurationCount: 1.5, liveMaxLatencyDurationCount: 4 };
  }
}

function toUaQueryKey(ua: string): string {
  const lower = ua.toLowerCase();
  if (lower.includes('implayer')) return 'implayer';
  if (lower.includes('smarter')) return 'smarters';
  if (lower.includes('vlc')) return 'vlc';
  return 'tivimate';
}

type SettingsTab = 'epg' | 'engine' | 'audio';
type ActiveEngineId = 'HLS.js' | 'MPEG-TS' | 'Native';

/**
 * S.TV+ Multi-Engine Power IPTV Player (HLS.js + MPEG-TS MSE + Native VOD):
 * - Plays .m3u8, raw MPEG-TS (.ts), extensionless Xtream/M3U links, and MP4/MKV VOD
 * - Automatic CORS/HTTP proxy failover with Android IPTV User-Agent presets (TiviMate, iMPlayer, Smarters, VLC)
 * - Clean transparent crystal round-orb controls & bottom-corner 3D Channel Wheel on double-tap
 */
export const LiveStreamPlayer: React.FC<LiveStreamPlayerProps> = ({
  title,
  subtitle,
  streamUrl,
  fallbackUrl,
  isLive = true,
  aspectRatio = 'Stretch',
  onCycleAspect,
  badgeText = 'LIVE',
  posterUrl,
  channelNumber,
  nowPlaying,
  nextUp,
  epgProgress,
  isFavorite,
  onToggleFavorite,
  onPrevChannel,
  onNextChannel,
  showChannelWheel = false,
  onToggleChannelWheel,
  onHideChannelWheel,
  onSwitchToVertical,
  decoderMode: externalDecoder,
  onChangeDecoderMode,
  defaultBufferMode,
  defaultStreamFormat,
  defaultUserAgent,
  activeTheme = DEFAULT_CRYSTAL_THEME_500,
  onToast,
  bottomOverlay,
}) => {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const videoSlotRef = useRef<HTMLDivElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const hlsRef = useRef<Hls | null>(null);
  const mpegtsRef = useRef<mpegts.Player | null>(null);
  const sessionIdRef = useRef<string>(`s${Math.random().toString(36).slice(2, 10)}`);
  const zapSeqRef = useRef<number>(0);

  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(true);
  const [volume, setVolume] = useState(88);
  const [brightness, setBrightness] = useState(100);
  const [buffering, setBuffering] = useState(true);
  const [usingFallback, setUsingFallback] = useState(false);
  const [activeEngine, setActiveEngine] = useState<ActiveEngineId>('HLS.js');
  const [videoQuality, setVideoQuality] = useState<string>('');
  const [streamError, setStreamError] = useState<string | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [speed, setSpeed] = useState(1);
  const [isTheaterFs, setIsTheaterFs] = useState(false);
  const [bgPlay, setBgPlay] = useState(true);
  const [showHud, setShowHud] = useState(true);
  const [screenLocked, setScreenLocked] = useState(false);

  // IMPlayer Pro Settings Engine state (synced with Settings Hub defaults)
  const [localDecoder, setLocalDecoder] = useState<ImPlayerDecoderId>('HW+');
  const decoderId: ImPlayerDecoderId = externalDecoder ?? localDecoder;
  const [localRatio, setLocalRatio] = useState<string>(aspectRatio);
  const activeRatio = onCycleAspect ? aspectRatio : localRatio;
  const [bufferMode, setBufferMode] = useState<string>(defaultBufferMode || IMPLAYER_BUFFERS[0]);
  const [streamFormat, setStreamFormat] = useState<string>(defaultStreamFormat || IMPLAYER_STREAM_FORMATS[0]);
  const [userAgent, setUserAgent] = useState<string>(defaultUserAgent || IMPLAYER_USER_AGENTS[0]);
  const [audioTrack, setAudioTrack] = useState<string>(IMPLAYER_AUDIO_TRACKS[0]);
  const [audioDelay, setAudioDelay] = useState<string>('0ms');
  const [subtitleTrack, setSubtitleTrack] = useState<string>(IMPLAYER_SUBTITLES[0]);
  const [imSheetOpen, setImSheetOpen] = useState(false);
  const [settingsTab, setSettingsTab] = useState<SettingsTab>('engine');

  // Keep player synced if user updates global defaults in Settings Hub
  useEffect(() => {
    if (defaultBufferMode) setBufferMode(defaultBufferMode);
  }, [defaultBufferMode]);
  useEffect(() => {
    if (defaultStreamFormat) setStreamFormat(defaultStreamFormat);
  }, [defaultStreamFormat]);
  useEffect(() => {
    if (defaultUserAgent) setUserAgent(defaultUserAgent);
  }, [defaultUserAgent]);

  // Keep refs of mutable user audio/visual settings so fresh <video> instances inherit them seamlessly
  const mutedRef = useRef(muted);
  mutedRef.current = muted;
  const volumeRef = useRef(volume);
  volumeRef.current = volume;
  const speedRef = useRef(speed);
  speedRef.current = speed;

  // Gesture Overlay & Timers
  const [activeMeter, setActiveMeter] = useState<'brightness' | 'volume' | null>(null);
  const [gestureFlash, setGestureFlash] = useState<string | null>(null);
  const meterHideRef = useRef<number | null>(null);
  const hideTimerRef = useRef<number | null>(null);
  const wheelAutoHideRef = useRef<number | null>(null);
  const tapTimerRef = useRef<number | null>(null);
  const lastTapTimeRef = useRef<number>(0);

  const gestureRef = useRef<{
    active: boolean;
    pointerId: number | null;
    startX: number;
    startY: number;
    startBrightness: number;
    startVolume: number;
    kind: 'none' | 'brightness' | 'volume' | 'zap' | 'seek';
    moved: boolean;
  }>({
    active: false,
    pointerId: null,
    startX: 0,
    startY: 0,
    startBrightness: 100,
    startVolume: 88,
    kind: 'none',
    moved: false,
  });

  const bumpHud = () => {
    if (screenLocked) return;
    setShowHud(true);
    if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    if (!imSheetOpen && !showChannelWheel) {
      hideTimerRef.current = window.setTimeout(() => setShowHud(false), 3800);
    }
  };

  const resetWheelAutoHide = () => {
    if (wheelAutoHideRef.current) window.clearTimeout(wheelAutoHideRef.current);
    if (showChannelWheel && onHideChannelWheel) {
      wheelAutoHideRef.current = window.setTimeout(() => {
        onHideChannelWheel();
      }, 45000);
    }
  };

  const flashSideMeter = (kind: 'brightness' | 'volume') => {
    setActiveMeter(kind);
    if (meterHideRef.current) window.clearTimeout(meterHideRef.current);
    meterHideRef.current = window.setTimeout(() => setActiveMeter(null), 950);
  };

  const flashActionHint = (text: string) => {
    setGestureFlash(text);
    window.setTimeout(() => setGestureFlash((cur) => (cur === text ? null : cur)), 1000);
  };

  useEffect(() => {
    if (imSheetOpen) {
      setShowHud(true);
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    } else {
      bumpHud();
    }
  }, [imSheetOpen, streamUrl]);

  useEffect(() => {
    resetWheelAutoHide();
    return () => {
      if (wheelAutoHideRef.current) window.clearTimeout(wheelAutoHideRef.current);
    };
  }, [showChannelWheel, streamUrl]);

  useEffect(() => {
    return () => {
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
      if (meterHideRef.current) window.clearTimeout(meterHideRef.current);
      if (wheelAutoHideRef.current) window.clearTimeout(wheelAutoHideRef.current);
      if (tapTimerRef.current) window.clearTimeout(tapTimerRef.current);
    };
  }, []);

  useEffect(() => {
    setBackgroundKeepAlive(bgPlay && playing);
    setScreenWakeLock(playing);
    return () => {
      setScreenWakeLock(false);
    };
  }, [bgPlay, playing]);

  useEffect(() => {
    syncLockScreenMediaSession({
      title,
      artist: nowPlaying || subtitle || 'S.TV+ IPTV',
      artworkUrl: posterUrl,
      playing,
      onPlay: () => videoRef.current?.play().catch(() => {}),
      onPause: () => videoRef.current?.pause(),
      onPrev: onPrevChannel,
      onNext: onNextChannel,
      onSeekBackward: () => seekBy(-10),
      onSeekForward: () => seekBy(10),
    });
  }, [title, nowPlaying, subtitle, posterUrl, playing, onPrevChannel, onNextChannel]);

  // ==================== ZERO-DEADLOCK MULTI-ENGINE IMPLAYER CORE (HLS.js + MPEG-TS MSE + Native VOD) ====================
  // Creates a 100% fresh <video> element per channel/attempt so Chrome MSE NEVER deadlocks on channel switching,
  // and passes sid+zap tokens so the server closes the previous channel socket 0ms before opening the next!
  useEffect(() => {
    const slot = videoSlotRef.current;
    if (!slot || !streamUrl) return;

    let destroyed = false;
    let probeAbort: AbortController | null = null;
    let stallTimer: number | null = null;
    const uaKey = toUaQueryKey(userAgent);
    const sid = sessionIdRef.current;
    const zap = `z${++zapSeqRef.current}`;
    const bufCfg = getHlsBufferConfig(bufferMode);

    setCurrentTime(0);
    setDuration(0);
    setVideoQuality('');
    setStreamError(null);
    setBuffering(true);
    setUsingFallback(false);

    const clearStallTimer = () => {
      if (stallTimer !== null) {
        window.clearTimeout(stallTimer);
        stallTimer = null;
      }
    };

    const destroyCurrentVideo = () => {
      clearStallTimer();
      if (probeAbort) {
        probeAbort.abort();
        probeAbort = null;
      }
      if (hlsRef.current) {
        try {
          hlsRef.current.stopLoad();
          hlsRef.current.detachMedia();
          hlsRef.current.destroy();
        } catch {
          // ignore
        }
        hlsRef.current = null;
      }
      if (mpegtsRef.current) {
        try {
          mpegtsRef.current.pause();
          mpegtsRef.current.unload();
          mpegtsRef.current.detachMediaElement();
          mpegtsRef.current.destroy();
        } catch {
          // ignore
        }
        mpegtsRef.current = null;
      }
      if (videoRef.current) {
        const oldVid = videoRef.current;
        try {
          oldVid.pause();
          oldVid.removeAttribute('src');
          oldVid.srcObject = null;
        } catch {
          // ignore
        }
        oldVid.remove();
        videoRef.current = null;
      }
    };

    const updateQualityFromVideo = (v: HTMLVideoElement) => {
      const h = v.videoHeight;
      if (h >= 2000) setVideoQuality('4K UHD');
      else if (h >= 1000) setVideoQuality('1080p HD');
      else if (h >= 680) setVideoQuality('720p HD');
      else if (h >= 400) setVideoQuality('480p');
      else if (h > 0) setVideoQuality(`${h}p`);
    };

    const mountFreshVideo = (): HTMLVideoElement => {
      const v = document.createElement('video');
      v.playsInline = true;
      v.autoplay = true;
      v.muted = mutedRef.current;
      v.volume = Math.max(0, Math.min(1, volumeRef.current / 100));
      v.playbackRate = speedRef.current;
      v.setAttribute('playsinline', '');
      v.setAttribute('webkit-playsinline', '');
      if (posterUrl) v.poster = posterUrl;
      v.className = 'w-full h-full object-fill';
      v.style.width = '100%';
      v.style.height = '100%';

      v.addEventListener('loadedmetadata', () => {
        if (!destroyed) updateQualityFromVideo(v);
      });
      v.addEventListener('resize', () => {
        if (!destroyed) updateQualityFromVideo(v);
      });
      v.addEventListener('loadeddata', () => {
        if (destroyed) return;
        clearStallTimer();
        setBuffering(false);
        setStreamError(null);
        updateQualityFromVideo(v);
      });
      v.addEventListener('canplay', () => {
        if (destroyed) return;
        clearStallTimer();
        setBuffering(false);
      });
      v.addEventListener('playing', () => {
        if (destroyed) return;
        clearStallTimer();
        setPlaying(true);
        setBuffering(false);
        setStreamError(null);
        updateQualityFromVideo(v);
      });
      v.addEventListener('pause', () => {
        if (!destroyed) setPlaying(false);
      });
      v.addEventListener('waiting', () => {
        if (!destroyed) setBuffering(true);
      });
      v.addEventListener('timeupdate', () => {
        if (destroyed) return;
        setCurrentTime(v.currentTime);
        if (isFinite(v.duration)) setDuration(v.duration);
        if (v.currentTime > 0.05) {
          clearStallTimer();
          setBuffering(false);
          setStreamError(null);
        }
      });

      slot.innerHTML = '';
      slot.appendChild(v);
      videoRef.current = v;
      return v;
    };

    const attemptAutoPlay = (v: HTMLVideoElement) => {
      if (destroyed) return;
      v.play().catch(() => {
        if (destroyed) return;
        v.muted = true;
        mutedRef.current = true;
        setMuted(true);
        v.play().catch(() => {});
      });
    };

    interface AttemptSpec {
      engine: ActiveEngineId;
      transport: TransportMode;
      hostKey: string;
      url: string;
      isFallback: boolean;
      label: string;
    }

    const buildAttemptsForUrl = (
      rawUrl: string,
      detectedKind: 'hls' | 'mpegts' | 'vod' | 'unknown',
      isFb: boolean
    ): AttemptSpec[] => {
      const list: AttemptSpec[] = [];
      const isHttp = /^http:\/\//i.test(rawUrl);
      const isHttps = /^https:\/\//i.test(rawUrl);
      const hostKey = extractHostKey(rawUrl);
      const cachedTransport = hostKey ? hostTransportCache.get(hostKey) : undefined;
      const proxyHls = (u: string) =>
        `/api/radio/hls?url=${encodeURIComponent(u)}&ua=${uaKey}&sid=${sid}&zap=${zap}`;
      const proxyBin = (u: string) =>
        `/api/radio/stream?url=${encodeURIComponent(u)}&ua=${uaKey}&sid=${sid}&zap=${zap}`;

      const forceTs = streamFormat.includes('TS');
      const forceHls = streamFormat.includes('HLS');
      const hlsSibling = getXtreamHlsFallbackUrl(rawUrl);
      const tsSibling = getXtreamTsSiblingUrl(rawUrl);

      const pushUnique = (spec: AttemptSpec) => {
        if (!list.some((x) => x.engine === spec.engine && x.url === spec.url)) {
          list.push(spec);
        }
      };

      if (forceTs && mpegts.isSupported()) {
        const tsTarget = tsSibling || rawUrl;
        pushUnique({
          engine: 'MPEG-TS',
          transport: 'proxy-ts',
          hostKey,
          url: proxyBin(tsTarget),
          isFallback: isFb,
          label: 'MPEG-TS Proxy',
        });
        if (hlsSibling !== tsTarget && Hls.isSupported()) {
          pushUnique({
            engine: 'HLS.js',
            transport: 'proxy-hls',
            hostKey,
            url: proxyHls(hlsSibling),
            isFallback: isFb,
            label: 'HLS Proxy',
          });
        }
        return list;
      }

      if (detectedKind === 'vod' && !forceHls) {
        if (cachedTransport === 'proxy-vod' || isHttp) {
          pushUnique({
            engine: 'Native',
            transport: 'proxy-vod',
            hostKey,
            url: proxyBin(rawUrl),
            isFallback: isFb,
            label: 'Proxy VOD',
          });
          if (isHttps) {
            pushUnique({
              engine: 'Native',
              transport: 'direct-vod',
              hostKey,
              url: rawUrl,
              isFallback: isFb,
              label: 'Direct VOD',
            });
          }
        } else {
          if (isHttps) {
            pushUnique({
              engine: 'Native',
              transport: 'direct-vod',
              hostKey,
              url: rawUrl,
              isFallback: isFb,
              label: 'Direct VOD',
            });
          }
          pushUnique({
            engine: 'Native',
            transport: 'proxy-vod',
            hostKey,
            url: proxyBin(rawUrl),
            isFallback: isFb,
            label: 'Proxy VOD',
          });
        }
        return list;
      }

      if ((detectedKind === 'mpegts' || cachedTransport === 'proxy-ts') && !forceHls) {
        if (mpegts.isSupported()) {
          pushUnique({
            engine: 'MPEG-TS',
            transport: 'proxy-ts',
            hostKey,
            url: proxyBin(tsSibling || rawUrl),
            isFallback: isFb,
            label: 'MPEG-TS Engine',
          });
        }
        if (hlsSibling !== rawUrl && Hls.isSupported()) {
          pushUnique({
            engine: 'HLS.js',
            transport: 'proxy-hls',
            hostKey,
            url: proxyHls(hlsSibling),
            isFallback: isFb,
            label: 'Xtream HLS',
          });
        }
        return list;
      }

      // Smart HLS ordering: honor cached winning transport for instant 0ms channel switch on the same server!
      if (Hls.isSupported()) {
        const directSpec: AttemptSpec | null =
          isHttps && !rawUrl.includes('/api/radio/')
            ? {
                engine: 'HLS.js',
                transport: 'direct-hls',
                hostKey,
                url: rawUrl,
                isFallback: isFb,
                label: 'Direct HLS',
              }
            : null;
        const proxySpec: AttemptSpec = {
          engine: 'HLS.js',
          transport: 'proxy-hls',
          hostKey,
          url: rawUrl.includes('/api/radio/hls') ? rawUrl : proxyHls(hlsSibling),
          isFallback: isFb,
          label: 'HLS Proxy',
        };

        if (cachedTransport === 'proxy-hls' || isHttp) {
          pushUnique(proxySpec);
          if (directSpec) pushUnique(directSpec);
        } else {
          if (directSpec) pushUnique(directSpec);
          pushUnique(proxySpec);
        }
      } else {
        pushUnique({
          engine: 'Native',
          transport: isHttp ? 'proxy-hls' : 'direct-hls',
          hostKey,
          url: isHttp ? proxyHls(hlsSibling) : hlsSibling,
          isFallback: isFb,
          label: 'Native HLS',
        });
      }

      if (mpegts.isSupported() && (tsSibling || detectedKind === 'unknown' || isHttp)) {
        pushUnique({
          engine: 'MPEG-TS',
          transport: 'proxy-ts',
          hostKey,
          url: proxyBin(tsSibling || rawUrl),
          isFallback: isFb,
          label: 'MPEG-TS Fallback',
        });
      }

      return list;
    };

    const runPipeline = async () => {
      let primaryKind = classifyStreamUrlKind(streamUrl);
      const hostKey = extractHostKey(streamUrl);
      const cached = hostKey ? hostTransportCache.get(hostKey) : undefined;

      // Skip probe if we already know this host's transport! Otherwise probe extensionless Xtream URLs fast.
      if (
        !cached &&
        primaryKind === 'unknown' &&
        /^https?:\/\//i.test(streamUrl) &&
        streamFormat === 'Auto (Smart)'
      ) {
        probeAbort = new AbortController();
        const probeTimer = window.setTimeout(() => probeAbort?.abort(), 2800);
        try {
          const res = await fetch(
            `/api/iptv/probe?url=${encodeURIComponent(streamUrl)}&ua=${uaKey}&sid=${sid}&zap=${zap}`,
            { signal: probeAbort.signal }
          );
          if (res.ok) {
            const info = (await res.json()) as { kind?: 'hls' | 'mpegts' | 'vod' | 'unknown' };
            if (info.kind && info.kind !== 'unknown') {
              primaryKind = info.kind;
            }
          }
        } catch {
          // Proceed directly to multi-engine chain
        } finally {
          window.clearTimeout(probeTimer);
        }
      }

      if (destroyed) return;

      const queue: AttemptSpec[] = buildAttemptsForUrl(streamUrl, primaryKind, false);
      if (fallbackUrl && fallbackUrl.trim() && fallbackUrl.trim() !== streamUrl.trim()) {
        const fbKind = classifyStreamUrlKind(fallbackUrl);
        queue.push(
          ...buildAttemptsForUrl(fallbackUrl, fbKind === 'unknown' ? 'hls' : fbKind, true)
        );
      }

      let cursor = 0;

      const tryNext = () => {
        if (destroyed) return;
        destroyCurrentVideo();

        if (cursor >= queue.length) {
          setBuffering(false);
          setStreamError(
            'Stream unreachable right now. Tap Retry, switch HLS/MPEG-TS, or tap Next channel.'
          );
          return;
        }

        const spec = queue[cursor++];
        const video = mountFreshVideo();

        setBuffering(true);
        setStreamError(null);
        setUsingFallback(spec.isFallback);
        setActiveEngine(spec.engine);

        let advanced = false;
        const advanceOnce = () => {
          if (advanced || destroyed) return;
          advanced = true;
          clearStallTimer();
          tryNext();
        };

        const markHostHealthy = () => {
          if (spec.hostKey) {
            hostTransportCache.set(spec.hostKey, spec.transport);
          }
        };

        // Fast snappy watchdog: fail over quickly so channel zapping NEVER freezes
        const watchdogMs = spec.label === 'Direct HLS' ? 3500 : 7500;
        stallTimer = window.setTimeout(() => {
          if (!destroyed && video.readyState < 2 && video.currentTime === 0) {
            advanceOnce();
          }
        }, watchdogMs);

        if (spec.engine === 'HLS.js' && Hls.isSupported()) {
          let mediaRecoveries = 0;
          const isDirect = spec.label === 'Direct HLS';
          const hls = new Hls({
            enableWorker: true,
            lowLatencyMode: true,
            startLevel: 0,
            startFragPrefetch: true,
            maxBufferLength: bufCfg.maxBufferLength,
            maxMaxBufferLength: bufCfg.maxMaxBufferLength,
            backBufferLength: 4,
            maxBufferHole: 0.5,
            nudgeMaxRetry: 5,
            liveSyncDurationCount: bufCfg.liveSyncDurationCount,
            liveMaxLatencyDurationCount: bufCfg.liveMaxLatencyDurationCount,
            abrEwmaDefaultEstimate: 8_000_000,
            manifestLoadingTimeOut: isDirect ? 3200 : 6000,
            manifestLoadingMaxRetry: isDirect ? 0 : 1,
            fragLoadingTimeOut: 6500,
            fragLoadingMaxRetry: 2,
            capLevelToPlayerSize: true,
          });
          hlsRef.current = hls;
          hls.attachMedia(video);
          hls.on(Hls.Events.MEDIA_ATTACHED, () => {
            if (!destroyed) hls.loadSource(spec.url);
          });
          hls.on(Hls.Events.MANIFEST_PARSED, () => {
            attemptAutoPlay(video);
          });
          hls.on(Hls.Events.FRAG_BUFFERED, () => {
            markHostHealthy();
            clearStallTimer();
            setBuffering(false);
            setStreamError(null);
            attemptAutoPlay(video);
          });
          hls.on(Hls.Events.ERROR, (_ev, data) => {
            if (!data.fatal) return;
            if (data.type === Hls.ErrorTypes.MEDIA_ERROR && mediaRecoveries < 2) {
              mediaRecoveries += 1;
              hls.recoverMediaError();
              return;
            }
            advanceOnce();
          });
          return;
        }

        if (spec.engine === 'MPEG-TS' && mpegts.isSupported()) {
          try {
            const player = mpegts.createPlayer(
              {
                type: 'mpegts',
                isLive,
                url: spec.url,
                cors: true,
              },
              {
                enableWorker: true,
                enableStashBuffer: false,
                stashInitialSize: 128,
                liveBufferLatencyChasing: true,
                liveBufferLatencyMaxLatency: 2.5,
                liveBufferLatencyMinRemain: 0.5,
                autoCleanupSourceBuffer: true,
                autoCleanupMaxBackwardDuration: 12,
                autoCleanupMinBackwardDuration: 6,
              }
            );
            mpegtsRef.current = player;
            player.attachMediaElement(video);
            player.on(mpegts.Events.ERROR, () => {
              advanceOnce();
            });
            player.on(mpegts.Events.MEDIA_INFO, () => {
              markHostHealthy();
              clearStallTimer();
              setBuffering(false);
              setStreamError(null);
            });
            player.load();
            attemptAutoPlay(video);
          } catch {
            advanceOnce();
          }
          return;
        }

        // Native HTML5 VOD / Safari HLS
        video.src = spec.url;
        const onErr = () => {
          advanceOnce();
        };
        const onReady = () => {
          markHostHealthy();
          clearStallTimer();
          setBuffering(false);
          setStreamError(null);
        };
        video.addEventListener('error', onErr, { once: true });
        video.addEventListener('loadeddata', onReady, { once: true });
        attemptAutoPlay(video);
      };

      tryNext();
    };

    void runPipeline();

    return () => {
      destroyed = true;
      destroyCurrentVideo();
    };
  }, [streamUrl, fallbackUrl, bufferMode, streamFormat, userAgent, isLive, reloadNonce, posterUrl]);

  const togglePlay = () => {
    const v = videoRef.current;
    if (!v) return;
    if (v.paused) v.play().catch(() => {});
    else v.pause();
    bumpHud();
  };

  const toggleMute = () => {
    const v = videoRef.current;
    if (!v) return;
    const next = !muted;
    v.muted = next;
    if (!next && volume === 0) {
      v.volume = 0.88;
      setVolume(88);
    }
    setMuted(next);
    bumpHud();
  };

  const applyVolumePct = (pct: number) => {
    const clamped = Math.max(0, Math.min(100, Math.round(pct)));
    const v = videoRef.current;
    if (v) {
      v.volume = clamped / 100;
      v.muted = clamped === 0;
    }
    setVolume(clamped);
    setMuted(clamped === 0);
  };

  const seekBy = (delta: number) => {
    const v = videoRef.current;
    if (!v || !isFinite(v.duration)) return;
    v.currentTime = Math.max(0, Math.min(v.duration, v.currentTime + delta));
    flashActionHint(delta > 0 ? `+${delta}s` : `${delta}s`);
    bumpHud();
  };

  const applyDecoder = (next: ImPlayerDecoderId) => {
    if (onChangeDecoderMode) onChangeDecoderMode(next);
    else setLocalDecoder(next);
    const label = IMPLAYER_DECODERS.find((d) => d.id === next)?.label || next;
    flashActionHint(`Decoder · ${next}`);
    onToast?.(`Player Decoder · ${label}`);
  };

  const applyAspect = (next: string) => {
    if (onCycleAspect) {
      // Advance until matching if externally controlled, or simply invoke cycle
      setLocalRatio(next);
      onCycleAspect();
    } else {
      setLocalRatio(next);
    }
    flashActionHint(`Ratio · ${next}`);
    onToast?.(`Aspect Ratio · ${next}`);
  };

  const handleCycleAspect = () => {
    if (onCycleAspect) {
      onCycleAspect();
    } else {
      const next = cyclePreset(IMPLAYER_RATIOS, activeRatio as (typeof IMPLAYER_RATIOS)[number]);
      setLocalRatio(next);
      flashActionHint(`Ratio · ${next}`);
      onToast?.(`Aspect Ratio · ${next}`);
    }
    bumpHud();
  };

  const applySpeed = (next: number) => {
    const v = videoRef.current;
    if (v) v.playbackRate = next;
    setSpeed(next);
    flashActionHint(`${next}x`);
  };

  const toggleNativePip = async () => {
    const v = videoRef.current as (HTMLVideoElement & {
      requestPictureInPicture?: () => Promise<unknown>;
    }) | null;
    if (!v) return;
    try {
      if (document.pictureInPictureElement) {
        await document.exitPictureInPicture();
      } else if (v.requestPictureInPicture) {
        await v.requestPictureInPicture();
      }
    } catch {
      // Sandboxed iframe fallback
    }
    bumpHud();
  };

  const toggleFullscreen = () => {
    const el = containerRef.current;
    if (isTheaterFs) {
      if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
      setIsTheaterFs(false);
    } else {
      setIsTheaterFs(true);
      el?.requestFullscreen?.().catch(() => {});
    }
    bumpHud();
  };

  // ==================== TOUCH / POINTER GESTURES + DOUBLE-TAP CHANNEL WHEEL TOGGLE ====================
  const handleStagePointerDown = (e: React.PointerEvent) => {
    if (screenLocked) return;
    if (imSheetOpen) {
      setImSheetOpen(false);
      return;
    }
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    const rect = containerRef.current?.getBoundingClientRect();
    if (!rect) return;
    gestureRef.current = {
      active: true,
      pointerId: e.pointerId,
      startX: e.clientX - rect.left,
      startY: e.clientY - rect.top,
      startBrightness: brightness,
      startVolume: volume,
      kind: 'none',
      moved: false,
    };
  };

  const handleStagePointerMove = (e: React.PointerEvent) => {
    const g = gestureRef.current;
    if (!g.active || g.pointerId !== e.pointerId || screenLocked) return;
    const rect = containerRef.current?.getBoundingClientRect();
    if (!rect) return;
    const dx = e.clientX - rect.left - g.startX;
    const dy = e.clientY - rect.top - g.startY;
    const res = resolveMxSwipeGesture({
      dx,
      dy,
      startX: g.startX,
      containerWidth: rect.width,
      containerHeight: rect.height,
      isLive,
      startBrightness: g.startBrightness,
      startVolume: g.startVolume,
    });
    if (res.kind === 'none') return;
    g.moved = true;
    if (g.kind === 'none') g.kind = res.kind;

    if (g.kind === 'brightness' && typeof res.nextValue === 'number') {
      setBrightness(res.nextValue);
      flashSideMeter('brightness');
    } else if (g.kind === 'volume' && typeof res.nextValue === 'number') {
      applyVolumePct(res.nextValue);
      flashSideMeter('volume');
    }
  };

  const handleStagePointerUp = (e: React.PointerEvent) => {
    const g = gestureRef.current;
    if (!g.active || g.pointerId !== e.pointerId) return;
    const rect = containerRef.current?.getBoundingClientRect();
    g.active = false;
    g.pointerId = null;

    if (!g.moved) {
      if (screenLocked) return;

      const now = Date.now();
      const sinceLast = now - lastTapTimeRef.current;

      if (sinceLast < 300) {
        // DOUBLE-TAP: cleanly toggle the bottom-corner 3D Channel Scrolling Wheel (show if hidden, hide if open)
        lastTapTimeRef.current = 0;
        if (tapTimerRef.current) {
          window.clearTimeout(tapTimerRef.current);
          tapTimerRef.current = null;
        }
        if (onToggleChannelWheel) {
          onToggleChannelWheel();
          flashActionHint(showChannelWheel ? 'Channels Hidden' : 'Channel Wheel');
        } else {
          toggleFullscreen();
        }
        return;
      }

      lastTapTimeRef.current = now;
      if (tapTimerRef.current) window.clearTimeout(tapTimerRef.current);
      tapTimerRef.current = window.setTimeout(() => {
        tapTimerRef.current = null;
        if (showHud && !imSheetOpen && !showChannelWheel) {
          setShowHud(false);
        } else {
          bumpHud();
        }
      }, 260);
      return;
    }

    if (rect && (g.kind === 'zap' || g.kind === 'seek')) {
      const dx = e.clientX - rect.left - g.startX;
      if (Math.abs(dx) >= 48) {
        if (g.kind === 'zap') {
          if (dx < 0) onNextChannel?.();
          else onPrevChannel?.();
        } else {
          seekBy(dx > 0 ? 10 : -10);
        }
      }
    }
  };

  const formatSec = (s: number) => {
    if (!isFinite(s) || s < 0) return '0:00';
    const m = Math.floor(s / 60);
    const sec = Math.floor(s % 60);
    return `${m}:${String(sec).padStart(2, '0')}`;
  };

  const videoFitStyle = (() => {
    switch (activeRatio) {
      case 'Stretch':
        return { className: 'w-full h-full object-fill', scale: 1 };
      case 'Fill':
        return { className: 'w-full h-full object-cover', scale: 1 };
      case 'Zoom 125%':
        return { className: 'w-full h-full object-cover', scale: 1.25 };
      case 'Zoom 150%':
        return { className: 'w-full h-full object-cover', scale: 1.5 };
      case '16:9':
        return { className: 'w-full aspect-video max-h-full object-fill', scale: 1 };
      case '4:3':
        return { className: 'h-full aspect-[4/3] max-h-full max-w-full object-fill', scale: 1 };
      default:
        return { className: 'w-full h-full object-contain', scale: 1 };
    }
  })();

  // Keep dynamically mounted fresh <video> synced with aspect-ratio class
  useEffect(() => {
    const v = videoRef.current;
    if (v) {
      v.className = videoFitStyle.className;
    }
  }, [videoFitStyle.className, streamUrl, reloadNonce]);

  const streamFormatShort = streamFormat.includes('Auto')
    ? 'AUTO'
    : streamFormat.includes('TS')
    ? 'MPEG-TS'
    : 'HLS';
  const progressPercent = duration > 0 ? Math.min(100, (currentTime / duration) * 100) : 100;

  return (
    <div
      ref={containerRef}
      data-testid="implayer-mx-stage"
      data-wheel-open={showChannelWheel ? 'true' : 'false'}
      onMouseMove={bumpHud}
      style={{
        background: activeTheme.background,
        borderColor: isTheaterFs ? 'transparent' : activeTheme.panelBorder,
      }}
      className={`${
        isTheaterFs
          ? 'fixed inset-0 z-[80] rounded-none border-0'
          : 'relative w-full h-full rounded-[24px] border'
      } overflow-hidden shadow-[0_24px_56px_rgba(45,12,72,0.45)] flex items-center justify-center select-none`}
    >
      {/* Pure Full-Bleed Fresh-DOM Video Surface with MX Gestures & Double-Tap Wheel Toggle */}
      <div
        data-testid="implayer-gesture-surface"
        onPointerDown={handleStagePointerDown}
        onPointerMove={handleStagePointerMove}
        onPointerUp={handleStagePointerUp}
        onPointerCancel={handleStagePointerUp}
        className="absolute inset-0 flex items-center justify-center touch-none cursor-pointer"
      >
        <div
          ref={videoSlotRef}
          data-testid="implayer-video-slot"
          className="w-full h-full flex items-center justify-center"
          style={{
            filter: `brightness(${brightness}%)`,
            transform: videoFitStyle.scale !== 1 ? `scale(${videoFitStyle.scale})` : undefined,
          }}
        />
      </div>

      {/* Feather-Light Transparent Buffering Orb (ZERO dark screen lockup!) */}
      {buffering && (
        <div className="pointer-events-none absolute inset-0 z-10 flex items-center justify-center">
          <div
            style={{
              background: activeTheme.orbActive,
              border: `1.5px solid ${activeTheme.panelBorder}`,
              boxShadow: `0 12px 30px ${activeTheme.accentGlow}`,
            }}
            className="w-12 h-12 rounded-full flex items-center justify-center text-white backdrop-blur-xl"
          >
            <Loader2 className="w-5 h-5 animate-spin text-white" />
          </div>
        </div>
      )}

      {/* Compact Translucent Crystal Stream Recovery Overlay (Only if all auto-failover stages exhaust) */}
      {streamError && !buffering && !screenLocked && (
        <div
          data-testid="stream-recovery-overlay"
          onClick={(e) => e.stopPropagation()}
          className="absolute inset-0 z-25 flex items-center justify-center p-4 pointer-events-auto"
        >
          <div
            className="rounded-3xl px-5 py-4 max-w-sm w-full text-center space-y-3 border shadow-[0_20px_50px_rgba(45,12,72,0.52)]"
            style={{
              background: activeTheme.panelBg,
              borderColor: activeTheme.panelBorder,
              backdropFilter: 'blur(20px) saturate(180%)',
              WebkitBackdropFilter: 'blur(20px) saturate(180%)',
            }}
          >
            <div className="space-y-1">
              <div className="text-xs font-extrabold tracking-wide text-amber-200 truncate">
                {title}
              </div>
              <p className="text-[11px] font-medium text-white/80 leading-snug">
                {streamError}
              </p>
            </div>
            <div className="flex items-center justify-center gap-4 pt-1">
              <button
                type="button"
                onClick={() => {
                  setStreamError(null);
                  setBuffering(true);
                  setReloadNonce((n) => n + 1);
                  onToast?.('Reconnecting stream…');
                }}
                aria-label="Retry stream"
                className="group flex flex-col items-center gap-1 cursor-pointer"
              >
                <span className="w-10 h-10 rounded-full vision-3d-orb-active flex items-center justify-center text-amber-100 transition-transform group-hover:scale-105">
                  <RefreshCw className="w-4 h-4" />
                </span>
                <span className="text-[9.5px] font-bold text-amber-100">Retry</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  const nextFmt = cyclePreset(
                    IMPLAYER_STREAM_FORMATS,
                    streamFormat as (typeof IMPLAYER_STREAM_FORMATS)[number]
                  );
                  setStreamFormat(nextFmt);
                  setStreamError(null);
                  setBuffering(true);
                  onToast?.(`Format · ${nextFmt}`);
                }}
                aria-label="Switch stream format"
                className="group flex flex-col items-center gap-1 cursor-pointer"
              >
                <span className="w-10 h-10 rounded-full vision-3d-orb flex items-center justify-center text-cyan-200 transition-transform group-hover:scale-105">
                  <Cpu className="w-4 h-4" />
                </span>
                <span className="text-[9.5px] font-bold text-white/85">{streamFormatShort}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  const nextUa = cyclePreset(
                    IMPLAYER_USER_AGENTS,
                    userAgent as (typeof IMPLAYER_USER_AGENTS)[number]
                  );
                  setUserAgent(nextUa);
                  setStreamError(null);
                  setBuffering(true);
                  onToast?.(`Player ID · ${nextUa.split('/')[0]}`);
                }}
                aria-label="Switch IPTV Player User-Agent"
                className="group flex flex-col items-center gap-1 cursor-pointer"
              >
                <span className="w-10 h-10 rounded-full vision-3d-orb flex items-center justify-center text-emerald-200 transition-transform group-hover:scale-105">
                  <Tv className="w-4 h-4" />
                </span>
                <span className="text-[9.5px] font-bold text-white/85">
                  {userAgent.split('/')[0]}
                </span>
              </button>

              {onNextChannel && (
                <button
                  type="button"
                  onClick={() => {
                    setStreamError(null);
                    onNextChannel();
                  }}
                  aria-label="Next channel"
                  className="group flex flex-col items-center gap-1 cursor-pointer"
                >
                  <span className="w-10 h-10 rounded-full vision-3d-orb flex items-center justify-center text-white transition-transform group-hover:scale-105">
                    <ChevronRight className="w-4 h-4" />
                  </span>
                  <span className="text-[9.5px] font-bold text-white/85">Next</span>
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* MX Player Left-Side Transparent Vertical Brightness Bar */}
      {activeMeter === 'brightness' && !screenLocked && (
        <div
          data-testid="mx-brightness-pill"
          className="pointer-events-none mx-side-pill absolute left-4 top-1/2 -translate-y-1/2 z-40 w-9 py-3 rounded-full flex flex-col items-center gap-2"
        >
          <Sun className="w-4 h-4 text-amber-300 mx-icon-shadow" />
          <div className="relative w-1.5 h-24 rounded-full bg-white/20 overflow-hidden">
            <div
              className="absolute bottom-0 inset-x-0 rounded-full bg-gradient-to-t from-amber-500 via-amber-300 to-yellow-100"
              style={{ height: `${Math.round(((brightness - 30) / 110) * 100)}%` }}
            />
          </div>
          <span className="text-[10px] font-mono font-extrabold text-amber-200 tabular-nums mx-icon-shadow">
            {brightness}%
          </span>
        </div>
      )}

      {/* MX Player Right-Side Transparent Vertical Volume Bar */}
      {activeMeter === 'volume' && !screenLocked && (
        <div
          data-testid="mx-volume-pill"
          className="pointer-events-none mx-side-pill absolute right-4 top-1/2 -translate-y-1/2 z-40 w-9 py-3 rounded-full flex flex-col items-center gap-2"
        >
          {muted ? (
            <VolumeX className="w-4 h-4 text-rose-300 mx-icon-shadow" />
          ) : (
            <Volume2 className="w-4 h-4 text-cyan-300 mx-icon-shadow" />
          )}
          <div className="relative w-1.5 h-24 rounded-full bg-white/20 overflow-hidden">
            <div
              className="absolute bottom-0 inset-x-0 rounded-full neon-progress-fill"
              style={{ height: `${muted ? 0 : volume}%` }}
            />
          </div>
          <span className="text-[10px] font-mono font-extrabold text-cyan-200 tabular-nums mx-icon-shadow">
            {muted ? 0 : volume}%
          </span>
        </div>
      )}

      {/* Whisper-Light Text-Only Gesture Feedback (Positioned below unmute orb so they NEVER overlap!) */}
      {gestureFlash && !screenLocked && (
        <div
          className={`pointer-events-none absolute left-1/2 -translate-x-1/2 z-40 mx-icon-shadow transition-all ${
            muted && playing && !buffering ? 'top-16' : 'top-5'
          }`}
        >
          <span className="text-xs sm:text-sm font-extrabold tracking-wide text-white">
            {gestureFlash}
          </span>
        </div>
      )}

      {/* Screen Locked: Single Round 3D Unlock Orb at Bottom-Left (ZERO capsule pill!) */}
      {screenLocked && (
        <div
          data-testid="mx-lock-overlay"
          onClick={(e) => e.stopPropagation()}
          className="absolute inset-0 z-50 flex items-end justify-start p-3.5"
        >
          <button
            type="button"
            onClick={() => {
              setScreenLocked(false);
              setShowHud(true);
              onToast?.('Screen Unlocked');
            }}
            aria-label="Unlock screen"
            title="Unlock screen"
            className="w-10 h-10 rounded-full vision-3d-orb-active text-white flex items-center justify-center cursor-pointer"
          >
            <Unlock className="w-4 h-4 mx-icon-shadow" />
          </button>
        </div>
      )}

      {/* 1-Tap Round Transparent Unmute Orb (Matches YouTube Pro — ZERO capsule pill!) */}
      {!screenLocked && muted && playing && !buffering && (
        <div className="absolute top-3 left-1/2 -translate-x-1/2 z-30 flex flex-col items-center gap-1">
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              toggleMute();
            }}
            aria-label="Unmute stream audio"
            title="Tap for Sound"
            className="w-10 h-10 rounded-full vision-3d-orb-active text-white flex items-center justify-center cursor-pointer"
          >
            <Volume2 className="w-4 h-4 mx-icon-shadow" />
          </button>
        </div>
      )}

      {/* ==================== UNIFIED TRANSPARENT PLAYER SETTINGS SHEET (EPG · ENGINE · AUDIO) ==================== */}
      {!screenLocked && imSheetOpen && (
        <div
          data-testid="implayer-settings-sheet"
          onClick={(e) => e.stopPropagation()}
          className="absolute bottom-[68px] right-2.5 sm:right-3.5 z-40 w-[290px] sm:w-[332px] max-h-[76%] overflow-y-auto crystal-scroll rounded-3xl p-3.5 text-white border shadow-[0_24px_56px_rgba(45,12,72,0.52)]"
          style={{
            background: activeTheme.panelBg,
            borderColor: activeTheme.panelBorder,
            backdropFilter: 'blur(20px) saturate(185%)',
            WebkitBackdropFilter: 'blur(20px) saturate(185%)',
          }}
        >
          {/* Sheet Header + Round Close Orb */}
          <div className="flex items-center justify-between pb-2.5 border-b border-white/15">
            <div className="min-w-0">
              <div className="text-xs font-extrabold tracking-wide text-white truncate">
                {title}
              </div>
              <div className="text-[10px] font-semibold text-amber-200/90 tabular-nums">
                {typeof channelNumber === 'number' ? `CH ${String(channelNumber).padStart(2, '0')} · ` : ''}
                {activeEngine}
                {videoQuality ? ` · ${videoQuality}` : ''} · {decoderId} · {activeRatio}
                {usingFallback ? ' · Mirror' : ''}
              </div>
            </div>
            <button
              type="button"
              onClick={() => setImSheetOpen(false)}
              aria-label="Close player settings"
              className="w-8 h-8 rounded-full vision-3d-orb flex items-center justify-center text-white cursor-pointer shrink-0"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>

          {/* 3 Round Transparent Tab Orbs inside Settings (EPG · Engine · Audio) */}
          <div className="mt-2.5 flex items-center justify-around gap-2 pb-2.5 border-b border-white/15">
            {(
              [
                { id: 'epg', label: 'EPG Guide', icon: <Tv className="w-3.5 h-3.5" /> },
                { id: 'engine', label: 'Video', icon: <Cpu className="w-3.5 h-3.5" /> },
                { id: 'audio', label: 'Audio/CC', icon: <Headphones className="w-3.5 h-3.5" /> },
              ] as const
            ).map((tab) => {
              const active = settingsTab === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setSettingsTab(tab.id)}
                  aria-pressed={active}
                  className="flex flex-col items-center gap-1 cursor-pointer"
                >
                  <span
                    className={`w-9 h-9 rounded-full flex items-center justify-center transition-all ${
                      active ? 'vision-3d-orb-active text-white' : 'vision-3d-orb text-white/85'
                    }`}
                  >
                    {tab.icon}
                  </span>
                  <span
                    className={`text-[10px] font-bold ${
                      active ? 'text-amber-200' : 'text-white/75'
                    }`}
                  >
                    {tab.label}
                  </span>
                </button>
              );
            })}
          </div>

          {/* TAB 1: EPG PROGRAM GUIDE & CHANNEL INFO (Moved cleanly out of main video stage!) */}
          {settingsTab === 'epg' && (
            <div className="mt-3 space-y-2.5 text-xs">
              <div className="rounded-2xl bg-white/8 border border-white/15 p-3 space-y-1.5">
                <div className="flex items-center justify-between text-[10px] font-bold uppercase tracking-wider text-amber-200">
                  <span>Now Playing</span>
                  <span className="text-rose-300">{badgeText}</span>
                </div>
                <div className="text-xs font-extrabold text-white leading-snug">
                  {nowPlaying || title}
                </div>
                {subtitle && (
                  <div className="text-[10.5px] font-medium text-white/70">{subtitle}</div>
                )}
                {typeof epgProgress === 'number' && (
                  <div className="pt-1">
                    <div className="w-full h-1.5 rounded-full bg-white/15 overflow-hidden">
                      <div
                        className="h-full rounded-full neon-progress-fill"
                        style={{ width: `${Math.max(5, Math.min(100, epgProgress))}%` }}
                      />
                    </div>
                  </div>
                )}
                {nextUp && (
                  <div className="pt-1 text-[10.5px] font-semibold text-cyan-200/90">
                    Next Up: {nextUp}
                  </div>
                )}
              </div>

              <div className="space-y-1">
                <button
                  type="button"
                  onClick={() => {
                    setBgPlay((b) => !b);
                    onToast?.(!bgPlay ? 'Background Lock-Play ON' : 'Background Lock-Play OFF');
                  }}
                  className="w-full px-2.5 py-2 rounded-xl hover:bg-white/10 flex items-center justify-between cursor-pointer"
                >
                  <span className="inline-flex items-center gap-2 font-semibold">
                    <Headphones className="w-3.5 h-3.5 text-emerald-300" />
                    <span>Background Lock-Play</span>
                  </span>
                  <span className="font-mono text-[11px] font-bold text-amber-300">
                    {bgPlay ? 'ON' : 'OFF'}
                  </span>
                </button>

                {onSwitchToVertical && (
                  <button
                    type="button"
                    onClick={() => {
                      setImSheetOpen(false);
                      onSwitchToVertical();
                    }}
                    className="w-full px-2.5 py-2 rounded-xl hover:bg-white/10 flex items-center justify-between cursor-pointer"
                  >
                    <span className="inline-flex items-center gap-2 font-semibold">
                      <Grid2x2 className="w-3.5 h-3.5 text-cyan-300" />
                      <span>3D Channel Grid View</span>
                    </span>
                    <ChevronRight className="w-3.5 h-3.5 text-white/70" />
                  </button>
                )}
              </div>
            </div>
          )}

          {/* TAB 2: VIDEO DECODER, ASPECT RATIO, BUFFER, FORMAT & USER-AGENT */}
          {settingsTab === 'engine' && (
            <div className="mt-3 space-y-3 text-[11px]">
              {/* Hardware / Software Decoder */}
              <div>
                <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1.5">
                  Decoder Engine
                </div>
                <div className="grid grid-cols-3 gap-1.5">
                  {IMPLAYER_DECODERS.map((dec) => {
                    const active = decoderId === dec.id;
                    return (
                      <button
                        key={dec.id}
                        type="button"
                        onClick={() => applyDecoder(dec.id)}
                        className={`w-12 h-12 mx-auto rounded-full font-mono text-[11px] font-extrabold flex items-center justify-center cursor-pointer ${
                          active ? 'vision-3d-orb-active text-white' : 'vision-3d-orb text-white/85'
                        }`}
                      >
                        {dec.short}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Aspect Ratio */}
              <div>
                <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1.5">
                  Aspect Ratio ({activeRatio})
                </div>
                <div className="space-y-0.5">
                  {IMPLAYER_RATIOS.map((r) => {
                    const active = activeRatio === r;
                    return (
                      <button
                        key={r}
                        type="button"
                        onClick={() => applyAspect(r)}
                        className={`w-full px-2.5 py-1.5 rounded-xl flex items-center justify-between cursor-pointer transition-colors ${
                          active ? 'bg-white/20 text-amber-200 font-bold' : 'hover:bg-white/10 text-white/85'
                        }`}
                      >
                        <span>{r}</span>
                        {active && <Check className="w-3.5 h-3.5 text-amber-300" />}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Instant-Zap Buffer Mode */}
              <div>
                <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1.5">
                  Instant-Zap Buffer
                </div>
                <div className="space-y-0.5">
                  {IMPLAYER_BUFFERS.map((mode) => {
                    const active = bufferMode === mode;
                    return (
                      <button
                        key={mode}
                        type="button"
                        onClick={() => {
                          setBufferMode(mode);
                          onToast?.(`Buffer · ${mode}`);
                        }}
                        className={`w-full px-2.5 py-1.5 rounded-xl flex items-center justify-between cursor-pointer ${
                          active ? 'bg-white/20 text-amber-200 font-bold' : 'hover:bg-white/10 text-white/85'
                        }`}
                      >
                        <span>{mode}</span>
                        {active && <Check className="w-3.5 h-3.5 text-amber-300" />}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Stream Format & User-Agent */}
              <div className="grid grid-cols-2 gap-2 pt-1 border-t border-white/15">
                <div className="space-y-1">
                  <div className="text-[10px] font-bold uppercase text-cyan-200">Format</div>
                  {IMPLAYER_STREAM_FORMATS.map((fmt) => (
                    <button
                      key={fmt}
                      type="button"
                      onClick={() => {
                        setStreamFormat(fmt);
                        onToast?.(`Format · ${fmt}`);
                      }}
                      className={`w-full px-2 py-1 rounded-xl text-left text-[10.5px] cursor-pointer ${
                        streamFormat === fmt ? 'bg-white/20 text-amber-200 font-bold' : 'hover:bg-white/10 text-white/80'
                      }`}
                    >
                      {fmt}
                    </button>
                  ))}
                </div>
                <div className="space-y-1">
                  <div className="text-[10px] font-bold uppercase text-cyan-200">User-Agent</div>
                  {IMPLAYER_USER_AGENTS.map((ua) => (
                    <button
                      key={ua}
                      type="button"
                      onClick={() => {
                        setUserAgent(ua);
                        onToast?.(`UA · ${ua.split('/')[0]}`);
                      }}
                      className={`w-full px-2 py-1 rounded-xl text-left text-[10.5px] truncate cursor-pointer ${
                        userAgent === ua ? 'bg-white/20 text-amber-200 font-bold' : 'hover:bg-white/10 text-white/80'
                      }`}
                    >
                      {ua.split('/')[0]}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          )}

          {/* TAB 3: AUDIO TRACK, AUDIO DELAY, SUBTITLES & VOD SPEED */}
          {settingsTab === 'audio' && (
            <div className="mt-3 space-y-3 text-[11px]">
              <div>
                <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1">
                  Audio Track
                </div>
                <div className="space-y-0.5">
                  {IMPLAYER_AUDIO_TRACKS.map((tr) => {
                    const active = audioTrack === tr;
                    return (
                      <button
                        key={tr}
                        type="button"
                        onClick={() => {
                          setAudioTrack(tr);
                          onToast?.(`Audio · ${tr}`);
                        }}
                        className={`w-full px-2.5 py-1.5 rounded-xl flex items-center justify-between cursor-pointer ${
                          active ? 'bg-white/20 text-amber-200 font-bold' : 'hover:bg-white/10 text-white/85'
                        }`}
                      >
                        <span>{tr}</span>
                        {active && <Check className="w-3.5 h-3.5 text-amber-300" />}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div>
                <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1.5">
                  Audio Sync Delay
                </div>
                <div className="grid grid-cols-3 gap-1.5">
                  {IMPLAYER_AUDIO_DELAYS.map((d) => {
                    const active = audioDelay === d;
                    return (
                      <button
                        key={d}
                        type="button"
                        onClick={() => {
                          setAudioDelay(d);
                          onToast?.(`Audio Delay · ${d}`);
                        }}
                        className={`w-11 h-11 mx-auto rounded-full font-mono text-[9.5px] font-extrabold flex items-center justify-center cursor-pointer tabular-nums ${
                          active ? 'vision-3d-orb-active text-white' : 'vision-3d-orb text-white/85'
                        }`}
                      >
                        {d}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div>
                <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1">
                  Subtitles / CC
                </div>
                <div className="space-y-0.5">
                  {IMPLAYER_SUBTITLES.map((sub) => {
                    const active = subtitleTrack === sub;
                    return (
                      <button
                        key={sub}
                        type="button"
                        onClick={() => {
                          setSubtitleTrack(sub);
                          onToast?.(`Subtitles · ${sub}`);
                        }}
                        className={`w-full px-2.5 py-1.5 rounded-xl flex items-center justify-between cursor-pointer ${
                          active ? 'bg-white/20 text-amber-200 font-bold' : 'hover:bg-white/10 text-white/85'
                        }`}
                      >
                        <span className="inline-flex items-center gap-1.5">
                          <Subtitles className="w-3.5 h-3.5 text-emerald-300" />
                          <span>{sub}</span>
                        </span>
                        {active && <Check className="w-3.5 h-3.5 text-amber-300" />}
                      </button>
                    );
                  })}
                </div>
              </div>

              {!isLive && (
                <div>
                  <div className="text-[10px] font-bold uppercase tracking-wider text-cyan-200 mb-1.5">
                    Playback Speed
                  </div>
                  <div className="grid grid-cols-5 gap-1">
                    {[0.75, 1, 1.25, 1.5, 2].map((sp) => (
                      <button
                        key={sp}
                        type="button"
                        onClick={() => applySpeed(sp)}
                        className={`w-10 h-10 mx-auto rounded-full font-mono text-[10px] font-extrabold flex items-center justify-center cursor-pointer ${
                          speed === sp ? 'vision-3d-orb-active text-white' : 'vision-3d-orb text-white/85'
                        }`}
                      >
                        {sp}x
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* ==================== BOTTOM-CORNER FLOATING 3D CHANNEL SCROLLING WHEEL ==================== */}
      {/* Compact bottom-right corner dock — NEVER blocks center video; Double-Tap toggles show/hide */}
      {!screenLocked && showChannelWheel && bottomOverlay && (
        <div
          data-testid="bottom-corner-channel-wheel"
          onClick={(e) => {
            e.stopPropagation();
            resetWheelAutoHide();
          }}
          onPointerDown={() => resetWheelAutoHide()}
          className="absolute bottom-[78px] sm:bottom-[84px] right-2 sm:right-3 z-30 w-[260px] sm:w-[350px] h-[88px] sm:h-[98px] rounded-[24px] px-1.5 py-1 border shadow-[0_14px_34px_rgba(45,12,72,0.38)] overflow-hidden"
          style={{
            background: activeTheme.panelBg,
            borderColor: activeTheme.panelBorder,
            backdropFilter: 'blur(14px) saturate(175%)',
            WebkitBackdropFilter: 'blur(14px) saturate(175%)',
          }}
        >
          {bottomOverlay}
        </div>
      )}

      {/* ==================== PURE YOUTUBE-PRO TRANSPARENT ROUND-ORB BOTTOM HUD (ZERO TOP BOX · ZERO CAPSULES!) ==================== */}
      {!screenLocked && (
        <div
          onClick={(e) => e.stopPropagation()}
          className={`absolute inset-x-0 bottom-0 z-20 px-2.5 sm:px-4 pt-6 pb-2 sm:pb-3 flex flex-col gap-1.5 transition-opacity duration-200 ${
            showHud ? 'opacity-100' : 'opacity-0 pointer-events-none'
          }`}
          style={{
            background:
              'linear-gradient(180deg, transparent 0%, rgba(65,18,95,0.18) 45%, rgba(65,18,95,0.48) 100%)',
          }}
        >
          {/* Ultra-Slim Neon Progress / Live Strip (Direct over video — ZERO backing box!) */}
          <div className="flex items-center gap-2 mx-icon-shadow">
            <span className="text-[10.5px] font-bold text-white/95 truncate max-w-[44%]">
              {title}
            </span>

            <div className="relative flex-1 flex items-center h-3.5">
              <div className="w-full h-[3px] rounded-full bg-white/30 relative">
                <div
                  className="h-full rounded-full neon-progress-fill transition-[width] duration-100"
                  style={{ width: isLive ? '100%' : `${progressPercent}%` }}
                />
                <span
                  className="absolute top-1/2 -translate-y-1/2 -translate-x-1/2 w-2.5 h-2.5 rounded-full neon-progress-thumb pointer-events-none"
                  style={{ left: isLive ? '100%' : `${progressPercent}%` }}
                  aria-hidden="true"
                />
              </div>
              {!isLive && duration > 0 && (
                <input
                  type="range"
                  min={0}
                  max={duration}
                  step={0.5}
                  value={currentTime}
                  onChange={(e) => {
                    const v = videoRef.current;
                    if (v) v.currentTime = Number(e.target.value);
                  }}
                  aria-label="Seek timeline"
                  className="absolute inset-0 w-full h-full opacity-0 cursor-pointer"
                />
              )}
            </div>

            {isLive ? (
              <span className="inline-flex items-center gap-1 text-[10px] font-mono font-extrabold text-rose-400 shrink-0">
                <span className="w-1.5 h-1.5 rounded-full bg-rose-500 animate-pulse" />
                <span>LIVE</span>
              </span>
            ) : (
              <span className="text-[10px] font-mono font-semibold text-white/95 tabular-nums shrink-0">
                {formatSec(currentTime)} / {formatSec(duration)}
              </span>
            )}
          </div>

          {/* 3-ZONE 100% ROUND TRANSPARENT CRYSTAL ORBS (EXACTLY MATCHING YOUTUBE PRO PLAYER!) */}
          <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-1.5 sm:gap-2 text-white">
            {/* LEFT WING: Lock · Favorite · Mute · Grid */}
            <div className="flex items-center justify-start gap-1.5 min-w-0">
              <button
                type="button"
                onClick={() => {
                  setScreenLocked(true);
                  setImSheetOpen(false);
                  onToast?.('Screen Locked');
                }}
                aria-label="Lock screen"
                title="Lock screen"
                className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer shrink-0"
              >
                <Lock className="w-3.5 h-3.5 mx-icon-shadow" />
              </button>

              {onToggleFavorite && (
                <button
                  type="button"
                  onClick={onToggleFavorite}
                  aria-label={isFavorite ? 'Remove channel from favorites' : 'Add channel to favorites'}
                  title={isFavorite ? 'Favorited' : 'Favorite'}
                  className={`w-8 h-8 sm:w-9 sm:h-9 flex items-center justify-center cursor-pointer shrink-0 ${
                    isFavorite ? 'vision-3d-orb-active text-rose-300' : 'vision-3d-orb text-white'
                  }`}
                >
                  <Heart
                    className={`w-3.5 h-3.5 mx-icon-shadow ${
                      isFavorite ? 'fill-rose-400 text-rose-300' : ''
                    }`}
                  />
                </button>
              )}

              <button
                type="button"
                onClick={toggleMute}
                aria-label={muted ? 'Unmute' : 'Mute'}
                title={muted ? 'Unmute' : 'Mute'}
                className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer shrink-0"
              >
                {muted ? (
                  <VolumeX className="w-3.5 h-3.5 text-rose-200 mx-icon-shadow" />
                ) : (
                  <Volume2 className="w-3.5 h-3.5 text-cyan-200 mx-icon-shadow" />
                )}
              </button>

              {onSwitchToVertical && (
                <button
                  type="button"
                  onClick={onSwitchToVertical}
                  aria-label="Switch to Vertical channel view"
                  title="3D Channel Grid"
                  className="hidden sm:flex w-9 h-9 vision-3d-orb items-center justify-center text-white cursor-pointer shrink-0"
                >
                  <Grid2x2 className="w-3.5 h-3.5 text-cyan-200 mx-icon-shadow" />
                </button>
              )}
            </div>

            {/* DEAD-CENTER TRANSPORT: Prev · Play/Pause · Next */}
            <div className="flex items-center justify-center gap-1.5 sm:gap-2 shrink-0">
              {isLive && onPrevChannel ? (
                <button
                  type="button"
                  onClick={onPrevChannel}
                  aria-label="Previous channel"
                  title="Previous Channel"
                  className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer"
                >
                  <ChevronLeft className="w-4 h-4 mx-icon-shadow" />
                </button>
              ) : (
                <button
                  type="button"
                  onClick={() => seekBy(-10)}
                  aria-label="Rewind 10 seconds"
                  title="-10s"
                  className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer"
                >
                  <RotateCcw className="w-3.5 h-3.5 mx-icon-shadow" />
                </button>
              )}

              <button
                type="button"
                onClick={togglePlay}
                aria-label={playing ? 'Pause playback' : 'Play stream'}
                className="w-10 h-10 sm:w-11 sm:h-11 vision-3d-orb-active flex items-center justify-center text-white cursor-pointer"
              >
                {playing ? (
                  <Pause className="w-[18px] h-[18px] fill-current mx-icon-shadow" />
                ) : (
                  <Play className="w-[18px] h-[18px] fill-current ml-0.5 mx-icon-shadow" />
                )}
              </button>

              {isLive && onNextChannel ? (
                <button
                  type="button"
                  onClick={onNextChannel}
                  aria-label="Next channel"
                  title="Next Channel"
                  className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer"
                >
                  <ChevronRight className="w-4 h-4 mx-icon-shadow" />
                </button>
              ) : (
                <button
                  type="button"
                  onClick={() => seekBy(10)}
                  aria-label="Forward 10 seconds"
                  title="+10s"
                  className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer"
                >
                  <RotateCw className="w-3.5 h-3.5 mx-icon-shadow" />
                </button>
              )}
            </div>

            {/* RIGHT WING: Corner Channel Wheel · Settings (EPG/Decoder/Audio) · Ratio · PiP · Fullscreen */}
            <div className="flex items-center justify-end gap-1.5 min-w-0">
              {onToggleChannelWheel && (
                <button
                  type="button"
                  onClick={onToggleChannelWheel}
                  aria-label={showChannelWheel ? 'Hide 3D channel wheel' : 'Show 3D channel wheel'}
                  title="Channel Wheel (or Double-Tap video)"
                  className={`w-8 h-8 sm:w-9 sm:h-9 flex items-center justify-center cursor-pointer shrink-0 ${
                    showChannelWheel ? 'vision-3d-orb-active text-amber-200' : 'vision-3d-orb text-white'
                  }`}
                >
                  <Layers className="w-3.5 h-3.5 mx-icon-shadow" />
                </button>
              )}

              <button
                type="button"
                onClick={() => setImSheetOpen((o) => !o)}
                aria-label="Player settings"
                title="Settings (EPG, Decoder, Aspect, Audio, Subtitles)"
                className={`w-8 h-8 sm:w-9 sm:h-9 flex items-center justify-center cursor-pointer shrink-0 ${
                  imSheetOpen ? 'vision-3d-orb-active text-amber-200' : 'vision-3d-orb text-white'
                }`}
              >
                <Settings className="w-3.5 h-3.5 mx-icon-shadow" />
              </button>

              <button
                type="button"
                onClick={handleCycleAspect}
                aria-label={`Cycle aspect ratio (${activeRatio})`}
                title={`Aspect: ${activeRatio}`}
                className="hidden sm:flex w-9 h-9 vision-3d-orb items-center justify-center text-white cursor-pointer shrink-0"
              >
                <Scaling className="w-3.5 h-3.5 mx-icon-shadow" />
              </button>

              <button
                type="button"
                onClick={toggleNativePip}
                aria-label="Picture-in-Picture"
                title="Picture-in-Picture"
                className="hidden md:flex w-9 h-9 vision-3d-orb items-center justify-center text-white cursor-pointer shrink-0"
              >
                <PictureInPicture2 className="w-3.5 h-3.5 mx-icon-shadow" />
              </button>

              <button
                type="button"
                onClick={toggleFullscreen}
                aria-label={isTheaterFs ? 'Exit fullscreen' : 'Enter fullscreen'}
                title={isTheaterFs ? 'Exit Fullscreen' : 'Fullscreen'}
                className="w-8 h-8 sm:w-9 sm:h-9 vision-3d-orb flex items-center justify-center text-white cursor-pointer shrink-0"
              >
                {isTheaterFs ? (
                  <Minimize className="w-3.5 h-3.5 mx-icon-shadow" />
                ) : (
                  <Maximize className="w-3.5 h-3.5 mx-icon-shadow" />
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
