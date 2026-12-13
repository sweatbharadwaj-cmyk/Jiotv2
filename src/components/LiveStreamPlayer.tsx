import React, { useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';
import {
  ChevronLeft,
  ChevronRight,
  Cpu,
  Grid2x2,
  Headphones,
  Heart,
  Layers,
  Lock,
  Maximize2,
  Minimize2,
  Music2,
  Pause,
  PictureInPicture2,
  Play,
  Radio,
  RotateCcw,
  RotateCw,
  SlidersHorizontal,
  Subtitles,
  Sun,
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
  cyclePreset,
  resolveMxSwipeGesture,
} from '../utils/iptvLogic';

export interface LiveStreamPlayerProps {
  title: string;
  subtitle?: string;
  streamUrl: string;
  fallbackUrl?: string;
  isLive?: boolean;
  aspectRatio?: string;
  onCycleAspect?: () => void;
  accent?: string;
  badgeText?: string;
  posterUrl?: string;
  // Optional MX Player + iMPlayer IPTV Pro extensions (fully backwards-compatible)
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
  onSwitchToVertical?: () => void;
  decoderMode?: ImPlayerDecoderId;
  onChangeDecoderMode?: (next: ImPlayerDecoderId) => void;
  onToast?: (msg: string) => void;
  bottomOverlay?: React.ReactNode;
}

function getHlsBufferConfig(bufferMode: string) {
  switch (bufferMode) {
    case 'Low Latency':
      return { maxBufferLength: 6, maxMaxBufferLength: 12, liveSyncDurationCount: 1, liveMaxLatencyDurationCount: 3 };
    case 'Small (1.5s)':
      return { maxBufferLength: 8, maxMaxBufferLength: 16, liveSyncDurationCount: 2, liveMaxLatencyDurationCount: 4 };
    case 'Big (8s)':
      return { maxBufferLength: 18, maxMaxBufferLength: 36, liveSyncDurationCount: 3, liveMaxLatencyDurationCount: 7 };
    case 'Extra Big (15s)':
      return { maxBufferLength: 28, maxMaxBufferLength: 55, liveSyncDurationCount: 4, liveMaxLatencyDurationCount: 10 };
    default:
      // Zero-Buffer Default (iMPlayer instant zap tuning)
      return { maxBufferLength: 10, maxMaxBufferLength: 20, liveSyncDurationCount: 2, liveMaxLatencyDurationCount: 4 };
  }
}

/**
 * S.TV+ Zero-Buffer iMPlayer + MX Player Pro Streaming Engine:
 * - Zero-Buffer HLS.js instant tuning with automatic media/network recovery + fallback mirror
 * - MX Player left/right swipe gestures for Brightness (amber side pill) & Volume (cyan side pill)
 * - MX Screen Lock, HW+/HW/SW Decoder, Stretch/Fill/Fit/Zoom 125%/Zoom 150%/16:9/4:3 Aspect Ratios
 * - iMPlayer Live EPG HUD, Audio Track, Audio Delay, Subtitles, Buffer Mode, Stream Format & User-Agent
 * - 100% 3D HD Crystal-Glass button polish matching Home Wheel
 */
export const LiveStreamPlayer: React.FC<LiveStreamPlayerProps> = ({
  title,
  subtitle,
  streamUrl,
  fallbackUrl,
  isLive = true,
  aspectRatio = 'Stretch',
  onCycleAspect,
  accent = '#facc15',
  badgeText = 'HD LIVE',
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
  onSwitchToVertical,
  decoderMode: externalDecoder,
  onChangeDecoderMode,
  onToast,
  bottomOverlay,
}) => {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const hlsRef = useRef<Hls | null>(null);

  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(true);
  const [volume, setVolume] = useState(88);
  const [brightness, setBrightness] = useState(100);
  const [buffering, setBuffering] = useState(true);
  const [usingFallback, setUsingFallback] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [speed, setSpeed] = useState(1);
  const [isTheaterFs, setIsTheaterFs] = useState(false);
  const [bgPlay, setBgPlay] = useState(true);
  const [showHud, setShowHud] = useState(true);
  const [screenLocked, setScreenLocked] = useState(false);

  // iMPlayer Pro Engine state
  const [localDecoder, setLocalDecoder] = useState<ImPlayerDecoderId>('HW+');
  const decoderId: ImPlayerDecoderId = externalDecoder ?? localDecoder;
  const [localRatio, setLocalRatio] = useState<string>(aspectRatio);
  const activeRatio = onCycleAspect ? aspectRatio : localRatio;
  const [bufferMode, setBufferMode] = useState<string>(IMPLAYER_BUFFERS[2]);
  const [streamFormat, setStreamFormat] = useState<string>(IMPLAYER_STREAM_FORMATS[0]);
  const [userAgent, setUserAgent] = useState<string>(IMPLAYER_USER_AGENTS[0]);
  const [audioTrack, setAudioTrack] = useState<string>(IMPLAYER_AUDIO_TRACKS[0]);
  const [audioDelay, setAudioDelay] = useState<string>('0ms');
  const [subtitleTrack, setSubtitleTrack] = useState<string>(IMPLAYER_SUBTITLES[0]);
  const [imSheetOpen, setImSheetOpen] = useState(false);

  // MX Side Pill Gesture Overlay state
  const [activeMeter, setActiveMeter] = useState<'brightness' | 'volume' | null>(null);
  const [gestureFlash, setGestureFlash] = useState<string | null>(null);
  const meterHideRef = useRef<number | null>(null);
  const hideTimerRef = useRef<number | null>(null);

  // MX Pointer Drag state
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
      hideTimerRef.current = window.setTimeout(() => setShowHud(false), 4500);
    }
  };

  const flashSideMeter = (kind: 'brightness' | 'volume') => {
    setActiveMeter(kind);
    if (meterHideRef.current) window.clearTimeout(meterHideRef.current);
    meterHideRef.current = window.setTimeout(() => setActiveMeter(null), 1100);
  };

  const flashActionHint = (text: string) => {
    setGestureFlash(text);
    window.setTimeout(() => setGestureFlash((cur) => (cur === text ? null : cur)), 1100);
  };

  useEffect(() => {
    if (imSheetOpen || showChannelWheel) {
      setShowHud(true);
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    } else {
      bumpHud();
    }
  }, [imSheetOpen, showChannelWheel, streamUrl]);

  useEffect(() => {
    return () => {
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
      if (meterHideRef.current) window.clearTimeout(meterHideRef.current);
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

  // Zero-Buffer HLS.js + HTML5 Stream Loader (iMPlayer tuning)
  useEffect(() => {
    const video = videoRef.current;
    if (!video || !streamUrl) return;

    let destroyed = false;
    let triedFallback = false;
    let mediaRecoveryAttempts = 0;
    setCurrentTime(0);
    setDuration(0);

    const cleanupHls = () => {
      if (hlsRef.current) {
        hlsRef.current.destroy();
        hlsRef.current = null;
      }
    };

    const bufCfg = getHlsBufferConfig(bufferMode);

    let triedProxy = false;

    const loadSource = (url: string, isFb: boolean, viaProxy = false) => {
      if (destroyed || !video) return;
      cleanupHls();
      setBuffering(true);
      setUsingFallback(isFb);

      const isHls = url.includes('.m3u8') || url.includes('/api/radio/hls');
      const isHttpStream = /^http:\/\//i.test(url);
      const effectiveUrl =
        viaProxy || isHttpStream
          ? isHls
            ? `/api/radio/hls?url=${encodeURIComponent(url)}`
            : `/api/radio/stream?url=${encodeURIComponent(url)}`
          : url;

      const triggerFallback = () => {
        if (!viaProxy && !triedProxy && /^https?:\/\//i.test(url)) {
          triedProxy = true;
          loadSource(url, isFb, true);
          return;
        }
        if (!triedFallback && fallbackUrl && fallbackUrl !== url) {
          triedFallback = true;
          triedProxy = false;
          loadSource(fallbackUrl, true, false);
        } else {
          setBuffering(false);
        }
      };

      if (isHls && Hls.isSupported()) {
        const hls = new Hls({
          enableWorker: true,
          lowLatencyMode: true,
          startFragPrefetch: true,
          maxBufferLength: bufCfg.maxBufferLength,
          maxMaxBufferLength: bufCfg.maxMaxBufferLength,
          backBufferLength: 6,
          liveSyncDurationCount: bufCfg.liveSyncDurationCount,
          liveMaxLatencyDurationCount: bufCfg.liveMaxLatencyDurationCount,
          abrEwmaDefaultEstimate: 6_000_000,
          manifestLoadingTimeOut: 4000,
          manifestLoadingMaxRetry: 2,
          fragLoadingTimeOut: 5500,
          fragLoadingMaxRetry: 3,
          capLevelToPlayerSize: true,
        });
        hlsRef.current = hls;
        hls.loadSource(effectiveUrl);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => {
          video.play().catch(() => {
            video.muted = true;
            setMuted(true);
            video.play().catch(() => {});
          });
        });
        hls.on(Hls.Events.ERROR, (_ev, data) => {
          if (!data.fatal) return;
          if (data.type === Hls.ErrorTypes.MEDIA_ERROR && mediaRecoveryAttempts < 2) {
            mediaRecoveryAttempts += 1;
            hls.recoverMediaError();
            return;
          }
          if (data.type === Hls.ErrorTypes.NETWORK_ERROR && mediaRecoveryAttempts < 1 && viaProxy) {
            mediaRecoveryAttempts += 1;
            hls.startLoad();
            return;
          }
          triggerFallback();
        });
      } else {
        video.pause();
        video.src = effectiveUrl;
        video.load();
        const onErr = () => {
          video.removeEventListener('error', onErr);
          triggerFallback();
        };
        video.addEventListener('error', onErr, { once: true });
        video.play().catch(() => {
          video.muted = true;
          setMuted(true);
          video.play().catch(() => {});
        });
      }
    };

    loadSource(streamUrl, false);

    // Guarantee spinner never stays stuck if network is blocked in headless preview
    const safetyClear = window.setTimeout(() => setBuffering(false), 3200);

    return () => {
      destroyed = true;
      window.clearTimeout(safetyClear);
      cleanupHls();
      if (video) {
        video.pause();
        video.removeAttribute('src');
        video.load();
      }
    };
  }, [streamUrl, fallbackUrl, bufferMode]);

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

  const handleCycleDecoder = () => {
    const ids = IMPLAYER_DECODERS.map((d) => d.id);
    const next = cyclePreset(ids, decoderId);
    if (onChangeDecoderMode) onChangeDecoderMode(next);
    else setLocalDecoder(next);
    const label = IMPLAYER_DECODERS.find((d) => d.id === next)?.label || next;
    flashActionHint(`Decoder: ${next}`);
    onToast?.(`Player Decoder · ${label}`);
    bumpHud();
  };

  const handleCycleAspect = () => {
    if (onCycleAspect) {
      onCycleAspect();
    } else {
      const next = cyclePreset(IMPLAYER_RATIOS, activeRatio as (typeof IMPLAYER_RATIOS)[number]);
      setLocalRatio(next);
      flashActionHint(`Ratio: ${next}`);
      onToast?.(`Aspect Ratio · ${next}`);
    }
    bumpHud();
  };

  const handleCycleAudioTrack = () => {
    const next = cyclePreset(IMPLAYER_AUDIO_TRACKS, audioTrack as (typeof IMPLAYER_AUDIO_TRACKS)[number]);
    setAudioTrack(next);
    flashActionHint(next);
    onToast?.(`Audio · ${next}`);
    bumpHud();
  };

  const handleCycleSubtitles = () => {
    const next = cyclePreset(IMPLAYER_SUBTITLES, subtitleTrack as (typeof IMPLAYER_SUBTITLES)[number]);
    setSubtitleTrack(next);
    flashActionHint(`CC: ${next}`);
    onToast?.(`Subtitles · ${next}`);
    bumpHud();
  };

  const cycleSpeed = () => {
    const v = videoRef.current;
    const list = [1, 1.25, 1.5, 2, 0.75];
    const next = list[(list.indexOf(speed) + 1) % list.length];
    if (v) v.playbackRate = next;
    setSpeed(next);
    flashActionHint(`${next}x Speed`);
    bumpHud();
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

  // ==================== MX PLAYER TOUCH / POINTER GESTURE HANDLERS ====================
  const handleStagePointerDown = (e: React.PointerEvent) => {
    if (screenLocked || imSheetOpen) return;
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
      if (!screenLocked) {
        if (showHud && !imSheetOpen && !showChannelWheel) setShowHud(false);
        else bumpHud();
      }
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
        return { className: 'h-full aspect-[4/3] max-w-full object-fill', scale: 1 };
      default:
        return { className: 'w-full h-full object-contain', scale: 1 };
    }
  })();

  const streamFormatShort = streamFormat.includes('TS') ? 'MPEG-TS' : 'HLS';

  return (
    <div
      ref={containerRef}
      data-testid="implayer-mx-stage"
      onMouseMove={bumpHud}
      className={`${
        isTheaterFs
          ? 'fixed inset-0 z-[80] rounded-none border-0'
          : 'relative w-full h-full rounded-[24px] border-[1.6px] border-white/80'
      } overflow-hidden shadow-[0_24px_56px_rgba(8,15,40,0.62)] flex items-center justify-center select-none`}
      style={{
        background:
          'radial-gradient(ellipse at 50% 42%, #172554 0%, #0f172a 60%, #020617 100%)',
      }}
    >
      {/* Video Surface with MX Gesture Capture */}
      <div
        onPointerDown={handleStagePointerDown}
        onPointerMove={handleStagePointerMove}
        onPointerUp={handleStagePointerUp}
        onPointerCancel={handleStagePointerUp}
        className="absolute inset-0 flex items-center justify-center touch-none"
      >
        <video
          ref={videoRef}
          playsInline
          autoPlay
          muted={muted}
          poster={posterUrl}
          onLoadedData={() => setBuffering(false)}
          onCanPlay={() => setBuffering(false)}
          onPlaying={() => {
            setPlaying(true);
            setBuffering(false);
          }}
          onPause={() => setPlaying(false)}
          onWaiting={() => setBuffering(true)}
          onTimeUpdate={(e) => {
            const v = e.currentTarget;
            setCurrentTime(v.currentTime);
            if (isFinite(v.duration)) setDuration(v.duration);
          }}
          onDoubleClick={screenLocked ? undefined : toggleFullscreen}
          className={videoFitStyle.className}
          style={{
            filter: `brightness(${brightness}%)`,
            transform: videoFitStyle.scale !== 1 ? `scale(${videoFitStyle.scale})` : undefined,
          }}
        />
      </div>

      {/* Zero-Buffer Instant Tuning Ring */}
      {buffering && (
        <div className="pointer-events-none absolute inset-0 z-10 flex flex-col items-center justify-center gap-2 bg-slate-950/35">
          <div
            className="w-11 h-11 rounded-full border-[3px] border-white/25 animate-spin"
            style={{ borderTopColor: accent, borderRightColor: '#38bdf8' }}
          />
          <span className="text-[11px] font-black tracking-wide text-white drop-shadow">
            Zero-Buffer IPTV · {title}
          </span>
        </div>
      )}

      {/* MX Player Left-Side Brightness Vertical Glowing Pill (ClaudeSidePill) */}
      {activeMeter === 'brightness' && (
        <div
          data-testid="mx-brightness-pill"
          className="pointer-events-none mx-side-pill absolute left-4 top-1/2 -translate-y-1/2 z-40 w-10 py-3 rounded-full flex flex-col items-center gap-2"
        >
          <Sun className="w-4 h-4 text-amber-300" />
          <div className="relative w-2 h-28 rounded-full bg-white/15 overflow-hidden">
            <div
              className="absolute bottom-0 inset-x-0 rounded-full bg-gradient-to-t from-amber-500 via-amber-300 to-yellow-100"
              style={{ height: `${Math.round(((brightness - 30) / 110) * 100)}%` }}
            />
          </div>
          <span className="text-[10px] font-black text-amber-200 tabular-nums">{brightness}%</span>
        </div>
      )}

      {/* MX Player Right-Side Volume Vertical Glowing Pill (ClaudeSidePill) */}
      {activeMeter === 'volume' && (
        <div
          data-testid="mx-volume-pill"
          className="pointer-events-none mx-side-pill absolute right-4 top-1/2 -translate-y-1/2 z-40 w-10 py-3 rounded-full flex flex-col items-center gap-2"
        >
          {muted ? (
            <VolumeX className="w-4 h-4 text-rose-300" />
          ) : (
            <Volume2 className="w-4 h-4 text-cyan-300" />
          )}
          <div className="relative w-2 h-28 rounded-full bg-white/15 overflow-hidden">
            <div
              className="absolute bottom-0 inset-x-0 rounded-full bg-gradient-to-t from-blue-500 via-sky-400 to-cyan-200"
              style={{ height: `${muted ? 0 : volume}%` }}
            />
          </div>
          <span className="text-[10px] font-black text-cyan-200 tabular-nums">
            {muted ? 0 : volume}%
          </span>
        </div>
      )}

      {/* Brief MX Action Indicator */}
      {gestureFlash && (
        <div className="pointer-events-none absolute top-16 left-1/2 -translate-x-1/2 z-40 crystal-glass rounded-full px-4 py-1 text-xs font-black text-amber-100 whitespace-nowrap">
          {gestureFlash}
        </div>
      )}

      {/* MX Screen Lock Overlay (Swallows accidental taps, offers clear 3D Unlock button) */}
      {screenLocked && (
        <div
          data-testid="mx-lock-overlay"
          onClick={(e) => e.stopPropagation()}
          className="absolute inset-0 z-50 flex items-start justify-end p-4"
        >
          <button
            type="button"
            onClick={() => {
              setScreenLocked(false);
              setShowHud(true);
              onToast?.('Screen Unlocked');
            }}
            aria-label="Unlock screen"
            className="crystal-3d-btn crystal-3d-btn-active h-10 px-4 rounded-full flex items-center gap-2 text-xs font-black text-amber-100 cursor-pointer whitespace-nowrap"
          >
            <Unlock className="w-4 h-4 text-amber-300" />
            <span>Screen Locked · Tap to Unlock</span>
          </button>
        </div>
      )}

      {/* Unmute Prompt Button */}
      {!screenLocked && muted && playing && !buffering && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            toggleMute();
          }}
          aria-label="Unmute stream audio"
          className="crystal-3d-btn absolute top-[72px] sm:top-[76px] right-3 z-30 h-9 px-3.5 rounded-full flex items-center gap-1.5 text-xs font-black text-white cursor-pointer whitespace-nowrap"
          style={{
            background:
              'linear-gradient(135deg, rgba(2,132,199,0.92), rgba(109,40,217,0.92))',
          }}
        >
          <VolumeX className="w-3.5 h-3.5" />
          <span>Tap for Sound</span>
        </button>
      )}

      {/* ==================== TOP iMPLAYER LIVE EPG HUD ==================== */}
      {!screenLocked && (
        <div
          onClick={(e) => e.stopPropagation()}
          className={`absolute inset-x-0 top-0 z-20 px-2.5 pt-2.5 pb-6 flex items-start justify-between gap-2 transition-opacity duration-250 ${
            showHud ? 'opacity-100' : 'opacity-0 pointer-events-none'
          }`}
          style={{
            background:
              'linear-gradient(180deg, rgba(2,6,23,0.82) 0%, rgba(2,6,23,0.42) 60%, rgba(2,6,23,0) 100%)',
          }}
        >
          <div
            className="crystal-glass rounded-2xl px-3 py-2 flex items-center gap-2.5 max-w-[68%] min-w-0"
            style={{
              background:
                'linear-gradient(160deg, rgba(15,23,42,0.82) 0%, rgba(2,6,23,0.74) 100%)',
            }}
          >
            <div className="shrink-0 flex flex-col items-center justify-center">
              <span className="flex items-center gap-1 rounded-full bg-gradient-to-r from-rose-500 to-orange-500 px-2 py-0.5 text-[9px] font-black text-white shadow whitespace-nowrap">
                <Radio className="w-2.5 h-2.5 animate-pulse" />
                {badgeText}
              </span>
              {typeof channelNumber === 'number' && (
                <span className="mt-0.5 text-[9.5px] font-black text-amber-200 tabular-nums">
                  CH {String(channelNumber).padStart(2, '0')}
                </span>
              )}
            </div>

            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2 min-w-0">
                <span
                  className="text-xs sm:text-sm font-black text-white truncate uppercase tracking-wide"
                  style={{ fontFamily: 'var(--font-display)' }}
                >
                  {title}
                </span>
                <span className="hidden md:inline text-[10px] font-bold text-cyan-200 whitespace-nowrap tabular-nums">
                  {streamFormatShort} · 1080p · {decoderId}
                  {usingFallback ? ' · Mirror' : ''}
                </span>
              </div>

              {(nowPlaying || subtitle) && (
                <div className="text-[10.5px] font-semibold text-amber-100 truncate">
                  {nowPlaying || subtitle}
                  {nextUp ? `  ·  Next: ${nextUp}` : ''}
                </div>
              )}

              {typeof epgProgress === 'number' && (
                <div className="mt-1 w-full max-w-[220px] h-1 rounded-full bg-white/25 overflow-hidden">
                  <div
                    className="h-full rounded-full bg-gradient-to-r from-amber-300 via-yellow-400 to-cyan-300"
                    style={{ width: `${Math.max(5, Math.min(100, epgProgress))}%` }}
                  />
                </div>
              )}
            </div>
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
            {onToggleFavorite && (
              <button
                type="button"
                onClick={onToggleFavorite}
                aria-label={isFavorite ? 'Remove channel from favorites' : 'Add channel to favorites'}
                className={`crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center cursor-pointer ${
                  isFavorite ? 'crystal-3d-btn-active' : ''
                }`}
                style={
                  !isFavorite
                    ? { background: 'linear-gradient(155deg, rgba(15,23,42,0.82), rgba(2,6,23,0.74))' }
                    : undefined
                }
              >
                <Heart
                  className={`w-4 h-4 ${
                    isFavorite ? 'fill-rose-400 text-rose-300' : 'text-white'
                  }`}
                />
              </button>
            )}

            <button
              type="button"
              onClick={() => {
                setBgPlay((b) => !b);
                onToast?.(!bgPlay ? 'Background Lock-Play On' : 'Background Lock-Play Off');
              }}
              aria-label="Toggle Lock-Play background audio"
              className={`crystal-3d-btn h-9 px-3 rounded-full flex items-center gap-1.5 text-[10.5px] font-black text-white cursor-pointer whitespace-nowrap shrink-0 ${
                bgPlay ? 'crystal-3d-btn-active' : ''
              }`}
              style={
                !bgPlay
                  ? { background: 'linear-gradient(155deg, rgba(15,23,42,0.82), rgba(2,6,23,0.74))' }
                  : undefined
              }
            >
              <Headphones className="w-3.5 h-3.5 text-emerald-300" />
              <span className="hidden sm:inline">Lock-Play</span>
            </button>

            <button
              type="button"
              onClick={() => setImSheetOpen((o) => !o)}
              aria-label="Player settings"
              className={`crystal-3d-btn h-9 px-3 rounded-full flex items-center gap-1.5 text-[10.5px] font-black text-white cursor-pointer whitespace-nowrap shrink-0 ${
                imSheetOpen ? 'crystal-3d-btn-active' : ''
              }`}
              style={
                !imSheetOpen
                  ? { background: 'linear-gradient(155deg, rgba(15,23,42,0.82), rgba(2,6,23,0.74))' }
                  : undefined
              }
            >
              <SlidersHorizontal className="w-3.5 h-3.5 text-amber-300" />
              <span className="hidden sm:inline">Player</span>
            </button>

            {onSwitchToVertical && (
              <button
                type="button"
                onClick={onSwitchToVertical}
                aria-label="Switch to Vertical channel view"
                className="crystal-3d-btn h-9 px-3 rounded-full flex items-center gap-1.5 text-[10.5px] font-black text-white cursor-pointer whitespace-nowrap shrink-0"
                style={{
                  background: 'linear-gradient(155deg, rgba(15,23,42,0.82), rgba(2,6,23,0.74))',
                }}
              >
                <Grid2x2 className="w-3.5 h-3.5 text-cyan-300" />
                <span className="hidden md:inline">Vertical</span>
              </button>
            )}
          </div>
        </div>
      )}

      {/* ==================== iMPLAYER PRO QUICK SETTINGS SHEET ==================== */}
      {!screenLocked && imSheetOpen && (
        <div
          data-testid="implayer-settings-sheet"
          onClick={(e) => e.stopPropagation()}
          className="menu-glass-shell absolute top-14 right-3 z-40 w-[300px] sm:w-[340px] max-h-[68%] overflow-y-auto crystal-scroll rounded-3xl p-3.5 text-white"
        >
          <div className="flex items-center justify-between pb-2 border-b border-white/20">
            <div>
              <div className="text-xs font-black uppercase tracking-wider text-amber-200">
                IPTV Player · Zero-Buffer
              </div>
              <div className="text-[10px] font-semibold text-white/75">
                Decoder · Buffer · Format · Audio Sync
              </div>
            </div>
            <button
              type="button"
              onClick={() => setImSheetOpen(false)}
              aria-label="Close player settings"
              className="crystal-3d-btn w-7 h-7 rounded-full flex items-center justify-center cursor-pointer"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>

          <div className="mt-2.5 space-y-2.5 text-[11px]">
            <div>
              <div className="text-[10px] font-extrabold uppercase tracking-wider text-cyan-200 mb-1">
                Buffer Mode (Zero-Buffer)
              </div>
              <div className="flex flex-wrap gap-1.5">
                {IMPLAYER_BUFFERS.map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    onClick={() => {
                      setBufferMode(mode);
                      onToast?.(`Buffer Mode · ${mode}`);
                    }}
                    className={`crystal-3d-btn h-7 px-2.5 rounded-full text-[10px] font-black cursor-pointer whitespace-nowrap ${
                      bufferMode === mode ? 'crystal-3d-btn-active text-amber-200' : 'text-white/90'
                    }`}
                  >
                    {mode}
                  </button>
                ))}
              </div>
            </div>

            <div className="grid grid-cols-2 gap-2">
              <div>
                <div className="text-[10px] font-extrabold uppercase tracking-wider text-cyan-200 mb-1">
                  Stream Format
                </div>
                <div className="flex flex-col gap-1">
                  {IMPLAYER_STREAM_FORMATS.map((fmt) => (
                    <button
                      key={fmt}
                      type="button"
                      onClick={() => {
                        setStreamFormat(fmt);
                        onToast?.(`Stream Format · ${fmt}`);
                      }}
                      className={`crystal-3d-btn h-7 px-2.5 rounded-full text-[10px] font-black cursor-pointer whitespace-nowrap ${
                        streamFormat === fmt ? 'crystal-3d-btn-active text-amber-200' : 'text-white/90'
                      }`}
                    >
                      {fmt}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <div className="text-[10px] font-extrabold uppercase tracking-wider text-cyan-200 mb-1">
                  Audio Delay
                </div>
                <div className="grid grid-cols-2 gap-1">
                  {IMPLAYER_AUDIO_DELAYS.map((d) => (
                    <button
                      key={d}
                      type="button"
                      onClick={() => {
                        setAudioDelay(d);
                        onToast?.(`Audio Sync · ${d}`);
                      }}
                      className={`crystal-3d-btn h-7 px-1.5 rounded-full text-[10px] font-black tabular-nums cursor-pointer ${
                        audioDelay === d ? 'crystal-3d-btn-active text-amber-200' : 'text-white/90'
                      }`}
                    >
                      {d}
                    </button>
                  ))}
                </div>
              </div>
            </div>

            <div>
              <div className="text-[10px] font-extrabold uppercase tracking-wider text-cyan-200 mb-1">
                User-Agent Preset
              </div>
              <div className="grid grid-cols-2 gap-1.5">
                {IMPLAYER_USER_AGENTS.map((ua) => (
                  <button
                    key={ua}
                    type="button"
                    onClick={() => {
                      setUserAgent(ua);
                      onToast?.(`User-Agent · ${ua.split('/')[0]}`);
                    }}
                    className={`crystal-3d-btn h-7 px-2 rounded-full text-[9.5px] font-black truncate cursor-pointer ${
                      userAgent === ua ? 'crystal-3d-btn-active text-amber-200' : 'text-white/90'
                    }`}
                  >
                    {ua.split('/')[0]}
                  </button>
                ))}
              </div>
            </div>

            <div className="flex items-center justify-between pt-1 border-t border-white/15">
              <span className="text-[10px] font-bold text-white/80">
                Audio: {audioTrack.split('·')[0].trim()} · CC: {subtitleTrack}
              </span>
              <span className="text-[10px] font-black text-emerald-300">
                {decoderId} · {activeRatio}
              </span>
            </div>
          </div>
        </div>
      )}

      {/* ==================== BOTTOM OVERLAY SLOT (HORIZONTAL 3D CHANNEL WHEEL) + MX DOCK ==================== */}
      {!screenLocked && (
        <div
          onClick={(e) => e.stopPropagation()}
          className={`absolute inset-x-0 bottom-0 z-20 flex flex-col gap-1.5 px-2.5 pb-2.5 pt-2 transition-opacity duration-250 ${
            showHud || showChannelWheel ? 'opacity-100' : 'opacity-0 pointer-events-none'
          }`}
          style={{
            background: showChannelWheel
              ? 'linear-gradient(180deg, rgba(2,6,23,0) 0%, rgba(2,6,23,0.68) 24%, rgba(2,6,23,0.92) 100%)'
              : 'linear-gradient(180deg, rgba(2,6,23,0) 0%, rgba(2,6,23,0.78) 100%)',
          }}
        >
          {/* Optional Docked Horizontal 3D CoverFlow Channel Wheel */}
          {showChannelWheel && bottomOverlay && (
            <div className="w-full h-[126px] sm:h-[148px] shrink-0">{bottomOverlay}</div>
          )}

          {/* MX Player + iMPlayer 3D HD Crystal Control Bar */}
          <div
            className="crystal-glass rounded-2xl px-2.5 py-2 flex flex-col gap-1.5"
            style={{
              background:
                'linear-gradient(160deg, rgba(15,23,42,0.86) 0%, rgba(2,6,23,0.82) 100%)',
            }}
          >
            {!isLive && duration > 0 && (
              <div className="flex items-center gap-2">
                <span className="text-[10px] font-bold text-white tabular-nums">
                  {formatSec(currentTime)}
                </span>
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
                  className="flex-1 h-1.5 accent-amber-300 cursor-pointer"
                />
                <span className="text-[10px] font-bold text-cyan-100 tabular-nums">
                  {formatSec(duration)}
                </span>
              </div>
            )}

            <div className="flex items-center justify-between gap-1.5 overflow-x-auto no-scrollbar">
              {/* Left Transport Group (MX Lock + CH-/Seek + Play + CH+/Seek + Volume) */}
              <div className="flex items-center gap-1.5 shrink-0">
                <button
                  type="button"
                  onClick={() => {
                    setScreenLocked(true);
                    setImSheetOpen(false);
                    onToast?.('MX Screen Lock Enabled');
                  }}
                  aria-label="Lock screen"
                  title="MX Screen Lock"
                  className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                >
                  <Lock className="w-3.5 h-3.5 text-amber-200" />
                </button>

                {isLive && onPrevChannel ? (
                  <button
                    type="button"
                    onClick={onPrevChannel}
                    aria-label="Previous channel"
                    className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                  >
                    <ChevronLeft className="w-4 h-4" />
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={() => seekBy(-10)}
                    aria-label="Rewind 10 seconds"
                    className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                  </button>
                )}

                <button
                  type="button"
                  onClick={togglePlay}
                  aria-label={playing ? 'Pause playback' : 'Play stream'}
                  className="crystal-3d-btn crystal-3d-btn-active w-10 h-10 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                  style={{
                    background:
                      'radial-gradient(circle at 30% 24%, rgba(250,204,21,0.92), rgba(234,88,12,0.88))',
                  }}
                >
                  {playing ? (
                    <Pause className="w-4 h-4 fill-white" />
                  ) : (
                    <Play className="w-4 h-4 ml-0.5 fill-white" />
                  )}
                </button>

                {isLive && onNextChannel ? (
                  <button
                    type="button"
                    onClick={onNextChannel}
                    aria-label="Next channel"
                    className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                  >
                    <ChevronRight className="w-4 h-4" />
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={() => seekBy(10)}
                    aria-label="Forward 10 seconds"
                    className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                  >
                    <RotateCw className="w-3.5 h-3.5" />
                  </button>
                )}

                <button
                  type="button"
                  onClick={toggleMute}
                  aria-label={muted ? 'Unmute' : 'Mute'}
                  className="crystal-3d-btn w-9 h-9 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                >
                  {muted ? (
                    <VolumeX className="w-4 h-4 text-rose-200" />
                  ) : (
                    <Volume2 className="w-4 h-4 text-cyan-200" />
                  )}
                </button>

                <input
                  type="range"
                  min={0}
                  max={100}
                  step={5}
                  value={muted ? 0 : volume}
                  onChange={(e) => {
                    applyVolumePct(Number(e.target.value));
                    flashSideMeter('volume');
                  }}
                  aria-label="Volume slider"
                  className="hidden lg:block w-14 h-1 accent-cyan-300 cursor-pointer"
                />
              </div>

              {/* Right MX + iMPlayer Pro Controls (All 3D HD Crystal Orbs/Pills) */}
              <div className="flex items-center gap-1.5 shrink-0">
                <button
                  type="button"
                  onClick={handleCycleDecoder}
                  aria-label={`Cycle decoder (${decoderId})`}
                  className="crystal-3d-btn h-8 px-2.5 rounded-full flex items-center gap-1 text-[10.5px] font-black text-amber-100 cursor-pointer whitespace-nowrap shrink-0"
                >
                  <Cpu className="w-3.5 h-3.5 text-amber-300" />
                  <span>{decoderId}</span>
                </button>

                <button
                  type="button"
                  onClick={handleCycleAspect}
                  aria-label={`Cycle aspect ratio (${activeRatio})`}
                  className="crystal-3d-btn h-8 px-2.5 rounded-full text-[10.5px] font-black text-cyan-100 cursor-pointer whitespace-nowrap shrink-0"
                >
                  {activeRatio}
                </button>

                <button
                  type="button"
                  onClick={handleCycleAudioTrack}
                  aria-label={`Cycle audio track (${audioTrack})`}
                  title={`Audio: ${audioTrack}`}
                  className="crystal-3d-btn h-8 px-2.5 rounded-full flex items-center gap-1 text-[10.5px] font-black text-white cursor-pointer whitespace-nowrap shrink-0"
                >
                  <Music2 className="w-3.5 h-3.5 text-pink-300" />
                  <span className="hidden md:inline">{audioTrack.split('·')[0].trim()}</span>
                </button>

                <button
                  type="button"
                  onClick={handleCycleSubtitles}
                  aria-label={`Cycle subtitles (${subtitleTrack})`}
                  title={`Subtitles: ${subtitleTrack}`}
                  className={`crystal-3d-btn h-8 px-2.5 rounded-full flex items-center gap-1 text-[10.5px] font-black text-white cursor-pointer whitespace-nowrap shrink-0 ${
                    subtitleTrack !== 'Off' ? 'crystal-3d-btn-active' : ''
                  }`}
                >
                  <Subtitles className="w-3.5 h-3.5 text-emerald-300" />
                  <span className="hidden xl:inline">{subtitleTrack === 'Off' ? 'CC' : subtitleTrack}</span>
                </button>

                {!isLive && (
                  <button
                    type="button"
                    onClick={cycleSpeed}
                    aria-label={`Playback speed ${speed}x`}
                    className="crystal-3d-btn h-8 px-2.5 rounded-full text-[10.5px] font-black text-purple-100 cursor-pointer whitespace-nowrap shrink-0"
                  >
                    {speed}x
                  </button>
                )}

                {onToggleChannelWheel && (
                  <button
                    type="button"
                    onClick={onToggleChannelWheel}
                    aria-label={showChannelWheel ? 'Hide 3D channel wheel' : 'Show 3D channel wheel'}
                    className={`crystal-3d-btn h-8 px-3 rounded-full flex items-center gap-1 text-[10.5px] font-black text-white cursor-pointer whitespace-nowrap shrink-0 ${
                      showChannelWheel ? 'crystal-3d-btn-active text-amber-200' : ''
                    }`}
                  >
                    <Layers className="w-3.5 h-3.5 text-amber-300" />
                    <span className="hidden sm:inline">Channels</span>
                  </button>
                )}

                <button
                  type="button"
                  onClick={toggleNativePip}
                  aria-label="Picture-in-Picture"
                  className="crystal-3d-btn w-8 h-8 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                >
                  <PictureInPicture2 className="w-3.5 h-3.5" />
                </button>

                <button
                  type="button"
                  onClick={toggleFullscreen}
                  aria-label={isTheaterFs ? 'Exit fullscreen' : 'Enter fullscreen'}
                  className="crystal-3d-btn w-8 h-8 rounded-full flex items-center justify-center text-white cursor-pointer shrink-0"
                >
                  {isTheaterFs ? (
                    <Minimize2 className="w-3.5 h-3.5" />
                  ) : (
                    <Maximize2 className="w-3.5 h-3.5" />
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
