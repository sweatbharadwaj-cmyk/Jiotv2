import React, { useEffect, useRef, useState } from 'react';
import { HubAppItem } from '../data/stvCatalog';
import iconYtMusicV4 from '../assets/images/ytmusic_emblem_v4_1797073835061.jpg';

interface PlatformWheel3DProps {
  items: HubAppItem[];
  variant: 'ott' | 'music' | 'radio';
  selectedIndex: number;
  onSelect: (index: number) => void;
  onLaunch: (item: HubAppItem) => void;
  portrait: boolean;
  disabled?: boolean;
}

function clamp(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

function mod(i: number, n: number): number {
  return ((i % n) + n) % n;
}

/**
 * Curated Official High-Res Brand Logo URLs + Google High-Res App Icon CDN
 * with instant automatic fallback to bespoke crystal vector medallion if offline/blocked.
 */
const OFFICIAL_LOGO_URLS: Record<string, string> = {
  // Famous & India OTTs
  netflix: 'https://cdn.simpleicons.org/netflix/E50914',
  primevideo: 'https://cdn.simpleicons.org/primevideo/00A8E1',
  hulu: 'https://cdn.simpleicons.org/hulu/1CE783',
  bilibili: 'https://cdn.simpleicons.org/bilibili/00A1D6',
  crunchyroll: 'https://cdn.simpleicons.org/crunchyroll/F47521',
  appletv: 'https://cdn.simpleicons.org/appletv/FFFFFF',
  paramount: 'https://cdn.simpleicons.org/paramountplus/0064FF',
  hbomax: 'https://cdn.simpleicons.org/hbo/FFFFFF',
  mubi: 'https://cdn.simpleicons.org/mubi/FFFFFF',
  // Online Music OTTs
  spotify: 'https://cdn.simpleicons.org/spotify/1DB954',
  applemusic: 'https://cdn.simpleicons.org/applemusic/FA243C',
  soundcloud: 'https://cdn.simpleicons.org/soundcloud/FF5500',
  audiomack: 'https://cdn.simpleicons.org/audiomack/FFA200',
  tidal: 'https://cdn.simpleicons.org/tidal/FFFFFF',
};

const SIMPLE_ICON_DARK_BACKING = new Set([
  'netflix',
  'primevideo',
  'hulu',
  'bilibili',
  'crunchyroll',
  'appletv',
  'paramount',
  'hbomax',
  'mubi',
  'spotify',
  'applemusic',
  'soundcloud',
  'audiomack',
  'tidal',
]);

/**
 * Official Real Brand Logo + 3D Circular Crystal Medallion Fallback
 * Loads genuine brand logos from the internet for Netflix, JioHotstar, Prime Video, Sony LIV,
 * ZEE5, JioSaavn, Spotify, Gaana, Wynk, Saregama, Hungama, Apple Music, Amazon Music, etc.,
 * framed inside a glossy 3D circular crystal badge.
 */
export const PlatformBrandMedallion: React.FC<{
  item: HubAppItem;
  size: number;
  variant: 'ott' | 'music' | 'radio';
}> = ({ item, size, variant }) => {
  const uid = `med_${item.id}_${size}`;
  const primarySimpleUrl = OFFICIAL_LOGO_URLS[item.id] || item.logoUrl;
  const faviconUrl = item.domain
    ? `https://www.google.com/s2/favicons?domain=${item.domain}&sz=256`
    : null;

  // Stage 0 = primarySimpleUrl / GitHub tvg-logo; Stage 1 = faviconUrl fallback; Stage 2 = crisp SVG vector
  const [logoStage, setLogoStage] = useState<number>(primarySimpleUrl ? 0 : faviconUrl ? 1 : 2);

  useEffect(() => {
    setLogoStage(primarySimpleUrl ? 0 : faviconUrl ? 1 : 2);
  }, [item.id, primarySimpleUrl, faviconUrl]);

  // Bespoke brand-new luxury rose-gold vinyl emblem for YT Music (completely replaces rejected icon)
  if (item.id === 'ytmusic') {
    return (
      <div
        style={{
          width: size,
          height: size,
          boxShadow: `0 12px 24px rgba(0,0,0,0.46), 0 0 18px ${item.color}88, inset 0 2px 4px rgba(255,255,255,0.75)`,
          border: '2.5px solid rgba(255,255,255,0.9)',
        }}
        className="relative rounded-full overflow-hidden flex items-center justify-center select-none pointer-events-none shrink-0 bg-[#1a0b1d]"
      >
        <img
          src={iconYtMusicV4}
          alt={item.name}
          draggable={false}
          className="w-full h-full object-cover scale-[1.12] select-none pointer-events-none"
        />
        <div
          aria-hidden="true"
          className="absolute inset-x-0 top-0 h-[42%] rounded-t-full pointer-events-none z-20"
          style={{
            background:
              'linear-gradient(180deg, rgba(255,255,255,0.34) 0%, rgba(255,255,255,0.05) 65%, rgba(255,255,255,0) 100%)',
          }}
        />
      </div>
    );
  }

  const activeImgSrc =
    logoStage === 0 && primarySimpleUrl
      ? primarySimpleUrl
      : logoStage <= 1 && faviconUrl
      ? faviconUrl
      : null;

  const isSimpleIcon =
    logoStage === 0 &&
    Boolean(primarySimpleUrl) &&
    (SIMPLE_ICON_DARK_BACKING.has(item.id) || Boolean(item.logoUrl));

  if (activeImgSrc) {
    return (
      <div
        style={{
          width: size,
          height: size,
          background: isSimpleIcon
            ? `radial-gradient(circle at 32% 24%, #1f2438 0%, #0d1020 72%, #070913 100%)`
            : `radial-gradient(circle at 32% 24%, #ffffff 0%, #f1f5f9 78%, #cbd5e1 100%)`,
          boxShadow: `0 12px 24px rgba(0,0,0,0.46), 0 0 14px ${item.color}66, inset 0 2px 4px rgba(255,255,255,0.65)`,
          border: '2.5px solid rgba(255,255,255,0.88)',
        }}
        className="relative rounded-full overflow-hidden flex items-center justify-center select-none pointer-events-none shrink-0"
      >
        <img
          src={activeImgSrc}
          alt={item.name}
          referrerPolicy="no-referrer"
          draggable={false}
          onLoad={(e) => {
            const img = e.currentTarget;
            // Reject tiny low-res placeholder favicons (16x16) so we always stay ultra-crisp
            if (!isSimpleIcon && img.naturalWidth > 0 && img.naturalWidth < 32) {
              setLogoStage(2);
            }
          }}
          onError={() => {
            if (logoStage === 0 && faviconUrl) setLogoStage(1);
            else setLogoStage(2);
          }}
          style={{
            width: isSimpleIcon ? '56%' : '76%',
            height: isSimpleIcon ? '56%' : '76%',
            objectFit: 'contain',
            filter: isSimpleIcon ? `drop-shadow(0 4px 10px ${item.color}88)` : undefined,
          }}
          className="relative z-10 select-none pointer-events-none"
        />

        {/* Delicate Top Glass Dome Specular Highlight */}
        <div
          aria-hidden="true"
          className="absolute inset-x-0 top-0 h-[44%] rounded-t-full pointer-events-none z-20"
          style={{
            background:
              'linear-gradient(180deg, rgba(255,255,255,0.34) 0%, rgba(255,255,255,0.06) 65%, rgba(255,255,255,0) 100%)',
          }}
        />
      </div>
    );
  }

  // Fallback Crisp Bespoke 3D Vector Medallion (also used for Radio FM frequency dials!)
  const renderBrandVector = () => {
    if (variant === 'radio' || item.isAudioChannel) {
      const subBadge =
        item.region === 'News'
          ? 'NEWS AUDIO'
          : item.isAudioChannel
          ? 'MUSIC AUDIO'
          : 'LIVE FM';
      return (
        <g>
          {/* Acoustic Broadcast Waves */}
          <path
            d="M46 72c-14 16-14 40 0 56M154 72c14 16 14 40 0 56"
            fill="none"
            stroke="rgba(255,255,255,0.85)"
            strokeWidth="6.5"
            strokeLinecap="round"
          />
          <path
            d="M60 82c-8 10-8 26 0 36M140 82c8 10 8 26 0 36"
            fill="none"
            stroke="#fde047"
            strokeWidth="5.5"
            strokeLinecap="round"
          />
          <text
            x="100"
            y="98"
            textAnchor="middle"
            fill="#ffffff"
            fontSize={item.monogram.length > 6 ? '19' : item.monogram.length > 4 ? '23' : '29'}
            fontWeight="900"
            letterSpacing="0.8"
          >
            {item.monogram}
          </text>
          <text
            x="100"
            y="126"
            textAnchor="middle"
            fill="#fef08a"
            fontSize="14.5"
            fontWeight="800"
            letterSpacing="1.8"
          >
            {subBadge}
          </text>
        </g>
      );
    }

    switch (item.id) {
      case 'jiohotstar':
        return (
          <g>
            <path
              d="M100 38l11 33 34 11-34 11-11 33-11-33-34-11 34-11z"
              fill="#fde047"
              opacity="0.96"
            />
            <text x="100" y="150" textAnchor="middle" fill="#ffffff" fontSize="24" fontWeight="900">
              JioHotstar
            </text>
          </g>
        );
      case 'sonyliv':
        return (
          <g>
            <rect x="46" y="64" width="108" height="72" rx="20" fill="rgba(255,255,255,0.16)" stroke="#ffffff" strokeWidth="3.5" />
            <text x="100" y="96" textAnchor="middle" fill="#fef3c7" fontSize="20" fontWeight="800" letterSpacing="3">
              SONY
            </text>
            <text x="100" y="126" textAnchor="middle" fill="#ffffff" fontSize="34" fontWeight="900" letterSpacing="2">
              LIV
            </text>
          </g>
        );
      case 'zee5':
        return (
          <g>
            <circle cx="100" cy="100" r="48" fill="none" stroke="rgba(255,255,255,0.88)" strokeWidth="5.5" strokeDasharray="210 40" />
            <text x="100" y="114" textAnchor="middle" fill="#ffffff" fontSize="42" fontWeight="900">
              ZEE5
            </text>
          </g>
        );
      case 'jiosaavn':
        return (
          <g>
            <path d="M62 106c0-24 18-42 42-42 18 0 34 11 34 28 0 18-16 28-34 28-14 0-24-8-24-20" fill="none" stroke="#ffffff" strokeWidth="10" strokeLinecap="round" />
            <circle cx="102" cy="100" r="10" fill="#fef08a" />
            <text x="100" y="152" textAnchor="middle" fill="#ffffff" fontSize="22" fontWeight="900">
              JioSaavn
            </text>
          </g>
        );
      case 'gaana':
        return (
          <g>
            <circle cx="100" cy="96" r="34" fill="none" stroke="#ffffff" strokeWidth="10" />
            <path d="M134 96v26c0 16-14 26-34 26-14 0-24-5-30-12" fill="none" stroke="#ffffff" strokeWidth="10" strokeLinecap="round" />
            <circle cx="100" cy="96" r="10" fill="#fde047" />
          </g>
        );
      case 'mxplayer':
        return (
          <g>
            <circle cx="100" cy="92" r="38" fill="rgba(255,255,255,0.18)" stroke="#ffffff" strokeWidth="5" />
            <polygon points="90,74 122,92 90,110" fill="#ffffff" />
            <text x="100" y="152" textAnchor="middle" fill="#ffffff" fontSize="22" fontWeight="900">
              MX PLAYER
            </text>
          </g>
        );
      case 'wynkmusic':
        return (
          <g>
            <path d="M56 76l16 48 20-34 20 34 16-48" fill="none" stroke="#ffffff" strokeWidth="10" strokeLinecap="round" strokeLinejoin="round" />
            <text x="100" y="152" textAnchor="middle" fill="#fecaca" fontSize="22" fontWeight="900">
              WYNK
            </text>
          </g>
        );
      default: {
        const len = item.monogram.length;
        const fz = len >= 4 ? 34 : len === 3 ? 42 : 52;
        return (
          <g>
            <circle
              cx="100"
              cy="100"
              r="56"
              fill="none"
              stroke="rgba(255,255,255,0.34)"
              strokeWidth="3.5"
              strokeDasharray="10 8"
            />
            <text
              x="100"
              y="115"
              textAnchor="middle"
              fill="#ffffff"
              fontSize={fz}
              fontWeight="900"
              letterSpacing="1"
            >
              {item.monogram}
            </text>
          </g>
        );
      }
    }
  };

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 200 200"
      className="select-none pointer-events-none"
      style={{
        filter: `drop-shadow(0 12px 20px rgba(0,0,0,0.44)) drop-shadow(0 0 10px ${item.color}66)`,
      }}
    >
      <defs>
        <radialGradient id={`${uid}_bg`} cx="32%" cy="24%" r="78%">
          <stop offset="0%" stopColor={item.accent2} />
          <stop offset="48%" stopColor={item.color} />
          <stop offset="100%" stopColor="#14183a" />
        </radialGradient>
        <linearGradient id={`${uid}_rim`} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#ffffff" stopOpacity="0.96" />
          <stop offset="45%" stopColor={item.accent2} stopOpacity="0.82" />
          <stop offset="100%" stopColor="#ffffff" stopOpacity="0.78" />
        </linearGradient>
        <radialGradient id={`${uid}_gloss`} cx="50%" cy="12%" r="58%">
          <stop offset="0%" stopColor="#ffffff" stopOpacity="0.58" />
          <stop offset="55%" stopColor="#ffffff" stopOpacity="0.08" />
          <stop offset="100%" stopColor="#ffffff" stopOpacity="0" />
        </radialGradient>
        <filter id={`${uid}_glow`} x="-25%" y="-25%" width="150%" height="150%">
          <feDropShadow dx="0" dy="4" stdDeviation="5" floodColor="#000000" floodOpacity="0.45" />
        </filter>
      </defs>

      <circle cx="100" cy="100" r="90" fill={`url(#${uid}_bg)`} stroke={`url(#${uid}_rim)`} strokeWidth="4" />
      <circle cx="100" cy="100" r="80" fill="none" stroke="rgba(255,255,255,0.28)" strokeWidth="1.6" />
      <g filter={`url(#${uid}_glow)`}>{renderBrandVector()}</g>
      <ellipse cx="100" cy="54" rx="64" ry="34" fill={`url(#${uid}_gloss)`} />
    </svg>
  );
};

/**
 * S.OTT, S.MUSIC & RADIO Dedicated 360° 3D Open-Wing Neon-Crystal Wheel
 * - Exact mirrored open-wing tilt (`rotY = +sign * turnDeg`) and non-overlapping spacing
 *   so EVERY pill up to the outermost wing is clearly readable!
 * - Ultra-clean floating title + 1-line subtitle (ZERO clutter chips/counters!)
 * - Freezes completely when `disabled={true}` (while corner Settings modal is open)
 */
export const PlatformWheel3D: React.FC<PlatformWheel3DProps> = ({
  items,
  variant,
  selectedIndex,
  onSelect,
  onLaunch,
  portrait,
  disabled = false,
}) => {
  const n = items.length;
  const stageRef = useRef<HTMLDivElement | null>(null);
  const [stage, setStage] = useState(() => ({
    w: typeof window !== 'undefined' ? window.innerWidth : 1280,
    h: typeof window !== 'undefined' ? Math.round(window.innerHeight * 0.72) : 540,
  }));

  const posRef = useRef<number>(selectedIndex);
  const targetRef = useRef<number>(selectedIndex);
  const velRef = useRef<number>(0);
  const rafRef = useRef<number | null>(null);
  const lastTimeRef = useRef<number>(0);
  const lastReportedSelRef = useRef<number>(selectedIndex);

  const [renderPos, setRenderPos] = useState<number>(selectedIndex);
  const [renderVel, setRenderVel] = useState<number>(0);

  const draggingRef = useRef(false);
  const pointerIdRef = useRef<number | null>(null);
  const downXRef = useRef(0);
  const dragStartPosRef = useRef(0);
  const dragMovedRef = useRef(false);
  const suppressClickUntilRef = useRef(0);
  const velocitySamplesRef = useRef<{ x: number; t: number }[]>([]);
  const wheelAccumRef = useRef(0);
  const wheelLockUntilRef = useRef(0);

  useEffect(() => {
    const el = stageRef.current;
    if (!el) return;
    const measure = () => {
      const rect = el.getBoundingClientRect();
      if (rect.width > 0 && rect.height > 0) {
        setStage({ w: rect.width, h: rect.height });
      }
    };
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  // Reset wheel cleanly when filter list changes
  useEffect(() => {
    if (n === 0) return;
    const safeIdx = clamp(selectedIndex, 0, n - 1);
    posRef.current = safeIdx;
    targetRef.current = safeIdx;
    velRef.current = 0;
    lastReportedSelRef.current = safeIdx;
    setRenderPos(safeIdx);
    setRenderVel(0);
  }, [n]);

  const reportSelection = (rawTarget: number) => {
    if (n <= 0) return;
    const idx = mod(Math.round(rawTarget), n);
    if (idx !== lastReportedSelRef.current) {
      lastReportedSelRef.current = idx;
      onSelect(idx);
    }
  };

  const kickSpring = () => {
    if (rafRef.current !== null) return;
    lastTimeRef.current = 0;

    const tick = (now: number) => {
      if (draggingRef.current) {
        lastTimeRef.current = now;
        rafRef.current = requestAnimationFrame(tick);
        return;
      }

      const dt =
        lastTimeRef.current === 0
          ? 0.016
          : Math.min(0.05, Math.max(0.001, (now - lastTimeRef.current) / 1000));
      lastTimeRef.current = now;

      const k = 720;
      const c = 2 * Math.sqrt(k) * 0.95;
      const steps = Math.max(1, Math.ceil(dt / 0.008));
      const h = dt / steps;

      let p = posRef.current;
      let v = velRef.current;
      const t = targetRef.current;

      for (let i = 0; i < steps; i++) {
        const acc = k * (t - p) - c * v;
        v += acc * h;
        p += v * h;
      }

      posRef.current = p;
      velRef.current = v;

      if (Math.abs(t - p) < 0.0008 && Math.abs(v) < 0.012) {
        posRef.current = t;
        velRef.current = 0;
        rafRef.current = null;
        setRenderPos(t);
        setRenderVel(0);
      } else {
        setRenderPos(p);
        setRenderVel(v);
        rafRef.current = requestAnimationFrame(tick);
      }
    };

    rafRef.current = requestAnimationFrame(tick);
  };

  useEffect(() => {
    return () => {
      if (rafRef.current !== null) {
        cancelAnimationFrame(rafRef.current);
        rafRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    if (n <= 0) return;
    const cur = mod(Math.round(targetRef.current), n);
    if (selectedIndex !== cur) {
      let d = mod(selectedIndex - cur, n);
      if (d > n / 2) d -= n;
      targetRef.current += d;
      lastReportedSelRef.current = selectedIndex;
      kickSpring();
    }
  }, [selectedIndex, n]);

  const stepWheel = (dir: number) => {
    if (disabled || n <= 1) return;
    targetRef.current = Math.round(targetRef.current) + dir;
    if (targetRef.current - posRef.current > 2.6) posRef.current = targetRef.current - 2.6;
    if (posRef.current - targetRef.current > 2.6) posRef.current = targetRef.current + 2.6;
    reportSelection(targetRef.current);
    kickSpring();
  };

  const moveToIndex = (tileIdx: number) => {
    if (disabled || n <= 1) return;
    const cur = mod(Math.round(targetRef.current), n);
    let d = mod(tileIdx - cur, n);
    if (d > n / 2) d -= n;
    if (d === 0) return;
    targetRef.current = Math.round(targetRef.current) + d;
    reportSelection(targetRef.current);
    kickSpring();
  };

  useEffect(() => {
    if (disabled) return;
    const onKey = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA') return;
      if (e.key === 'ArrowRight') {
        e.preventDefault();
        stepWheel(1);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        stepWheel(-1);
      } else if (e.key === 'Enter' && n > 0) {
        e.preventDefault();
        const curIdx = mod(Math.round(targetRef.current), n);
        onLaunch(items[curIdx]);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [n, items, onLaunch, disabled]);

  if (n === 0) {
    return (
      <div className="flex-1 flex items-center justify-center text-white/80 text-sm font-bold">
        No matching items found
      </div>
    );
  }

  const rawOrbSize = portrait
    ? Math.round(clamp(Math.min(stage.h * 0.68, stage.w * 0.80), 232, 396))
    : Math.round(clamp(Math.min(stage.h * 0.79, stage.w * 0.40), 228, 456));

  const labelZoneH = Math.round(clamp(rawOrbSize * 0.185, 48, 82));
  const orbSize = Math.max(204, Math.min(rawOrbSize, Math.floor(stage.h - labelZoneH - 18)));
  const itemW = orbSize;
  const itemH = orbSize + labelZoneH;
  const iconSize = Math.round(orbSize * 0.80);
  const perCardPx = Math.max(76, orbSize * 0.34);

  const handlePointerDown = (e: React.PointerEvent) => {
    if (disabled) return;
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    draggingRef.current = true;
    pointerIdRef.current = e.pointerId;
    dragMovedRef.current = false;
    downXRef.current = e.clientX;
    dragStartPosRef.current = posRef.current;
    velocitySamplesRef.current = [{ x: e.clientX, t: performance.now() }];
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (disabled || !draggingRef.current || pointerIdRef.current !== e.pointerId) return;
    const dx = e.clientX - downXRef.current;
    if (!dragMovedRef.current && Math.abs(dx) < 10) return;

    if (!dragMovedRef.current) {
      dragMovedRef.current = true;
      downXRef.current = e.clientX;
      dragStartPosRef.current = posRef.current;
      velRef.current = 0;
      velocitySamplesRef.current = [{ x: e.clientX, t: performance.now() }];
      try {
        (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
      } catch {
        // ignore
      }
      return;
    }

    const now = performance.now();
    const samples = velocitySamplesRef.current;
    samples.push({ x: e.clientX, t: now });
    while (samples.length > 6 && now - samples[0].t > 120) {
      samples.shift();
    }

    const nextPos = dragStartPosRef.current - (e.clientX - downXRef.current) / perCardPx;
    posRef.current = nextPos;
    targetRef.current = Math.round(nextPos);
    velRef.current = 0;
    reportSelection(targetRef.current);
    setRenderPos(nextPos);
    setRenderVel(0);
  };

  const finishDrag = (e?: React.PointerEvent) => {
    if (!draggingRef.current) return;
    draggingRef.current = false;

    if (e && pointerIdRef.current === e.pointerId) {
      try {
        (e.currentTarget as HTMLElement).releasePointerCapture(e.pointerId);
      } catch {
        // ignore
      }
    }
    pointerIdRef.current = null;

    if (dragMovedRef.current) {
      suppressClickUntilRef.current = performance.now() + 200;
      const samples = velocitySamplesRef.current;
      let fv = 0;
      if (samples.length >= 2) {
        const first = samples[0];
        const last = samples[samples.length - 1];
        const dtSec = (last.t - first.t) / 1000;
        if (dtSec > 0.008) {
          const pxPerSec = (last.x - first.x) / dtSec;
          fv = clamp(-pxPerSec / perCardPx, -18, 18);
        }
      }
      const fly = Math.abs(fv) > 1.2 ? fv * 0.28 : 0;
      targetRef.current = Math.round(posRef.current + fly);
      velRef.current = fv;
      reportSelection(targetRef.current);
      kickSpring();
    }
  };

  const handleWheel = (e: React.WheelEvent) => {
    if (disabled) return;
    const now = performance.now();
    if (now < wheelLockUntilRef.current) return;
    const delta = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
    wheelAccumRef.current += delta;
    if (Math.abs(wheelAccumRef.current) >= 30) {
      const dir = wheelAccumRef.current > 0 ? 1 : -1;
      wheelAccumRef.current = 0;
      wheelLockUntilRef.current = now + 115;
      stepWheel(dir);
    }
  };

  const edgePad = Math.max(8, Math.round(stage.w * 0.01));
  const s0 = 1.0;
  const s1 = portrait ? 0.80 : 0.82;
  const scaleStep = portrait ? 0.10 : 0.095;
  const s4Est = Math.max(0.48, s1 - scaleStep * 3);
  const outerProjHalf4 = 0.5 * orbSize * s4Est * 0.47;

  // Match horizontal spacing directly to each orb's projected 3D width -> ZERO gaping space, ZERO deep burying
  const screenHalfBudget = Math.max(orbSize * 0.78, stage.w * 0.5 - edgePad - outerProjHalf4);
  const halfBudget = Math.min(screenHalfBudget, orbSize * (portrait ? 1.16 : 1.62));

  const f1 = halfBudget * (portrait ? 0.44 : 0.415);
  const restBudget = Math.max(orbSize * 0.40, halfBudget - f1);
  const w2 = restBudget * 0.44;
  const w3 = restBudget * 0.33;
  const w4 = restBudget * 0.23;

  const localPerspectivePx = Math.round(orbSize * 1.42);
  const lean = clamp(-renderVel * 2.6, -9, 9);
  const activeRoundedIdx = mod(Math.round(renderPos), n);

  return (
    <div
      ref={stageRef}
      className="relative flex-1 min-h-0 w-full flex items-center justify-center overflow-hidden touch-pan-y select-none cursor-grab active:cursor-grabbing"
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={finishDrag}
      onPointerCancel={finishDrag}
      onWheel={handleWheel}
    >
      {/* Subtle Grounded Stage Shadow */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 -translate-x-1/2"
        style={{
          top: `calc(50% + ${Math.round(orbSize * 0.36)}px)`,
          width: Math.round(orbSize * 0.82),
          height: Math.round(orbSize * 0.085),
          background:
            'radial-gradient(ellipse 50% 50% at 50% 50%, rgba(0,0,0,0.38) 0%, rgba(0,0,0,0.08) 55%, rgba(0,0,0,0) 80%)',
        }}
      />

      <div className="relative w-full h-full">
        {items.map((item, i) => {
          let u = i - renderPos;
          if (n > 1) {
            u -= n * Math.round(u / n);
          }
          const a = Math.abs(u);

          // Render the 9 visible slots (-4..0..+4)
          if (a > 4.6) return null;

          const sign = u < 0 ? -1 : 1;

          const xL =
            a <= 1
              ? f1 * a
              : a <= 2
              ? f1 + w2 * (a - 1)
              : a <= 3
              ? f1 + w2 + w3 * (a - 2)
              : f1 + w2 + w3 + w4 * clamp(a - 3, 0, 1.5);

          const baseScale =
            a < 1
              ? s0 + (s1 - s0) * a
              : Math.max(0.45, s1 - scaleStep * (a - 1));
          const velSquash = 1 - Math.min(Math.abs(renderVel) * 0.008, 0.04);
          const sc = baseScale * velSquash;

          // Clean, unmistakable lighter 3D slant (38° -> 62°): never flat/straight, never crushed edge-on
          const turnDeg =
            a < 1 ? 38 * Math.pow(a, 0.72) : Math.min(62, 38 + 8.0 * (a - 1));
          const rotY = -sign * turnDeg + lean * Math.min(1, a);
          const rotX = 2.4 + Math.min(2.6, a * 0.75);
          const arcLiftY = -Math.min(12, a * a * 1.15);

          const baseAlpha = a < 1 ? 1 - 0.02 * a : Math.max(0.80, 0.98 - 0.05 * (a - 1));
          const portraitFade = portrait && a > 2.2 ? clamp((3.0 - a) / 0.8, 0, 1) : 1;
          const outerFade = a > 3.8 ? clamp((4.6 - a) / 0.8, 0, 1) : 1;
          const opacity = clamp(baseAlpha * outerFade * portraitFade, 0, 1);

          const zIndex = Math.round(200 - a * 30);
          const isCenter = i === activeRoundedIdx && a < 0.35;
          const showLabel = portrait ? isCenter : true;
          const labelOpacity = isCenter
            ? 1
            : clamp(1 - Math.max(0, a - 1) * 0.14, 0.74, 0.96);

          return (
            <button
              key={item.id}
              type="button"
              onClick={() => {
                if (disabled || performance.now() < suppressClickUntilRef.current) return;
                if (i === activeRoundedIdx && a < 0.35) {
                  onLaunch(item);
                } else {
                  moveToIndex(i);
                }
              }}
              aria-label={isCenter ? `Enter ${item.name}` : `Focus ${item.name}`}
              style={{
                position: 'absolute',
                left: '50%',
                top: '50%',
                width: itemW,
                height: itemH,
                marginLeft: -itemW / 2,
                marginTop: -itemH / 2 + Math.round(labelZoneH * 0.05),
                zIndex,
                opacity,
                transform:
                  a < 0.001
                    ? `perspective(${localPerspectivePx}px) rotateX(2.4deg) scale(1)`
                    : `translate3d(${(sign * xL).toFixed(2)}px, ${arcLiftY.toFixed(1)}px, 0px) perspective(${localPerspectivePx}px) rotateX(${rotX.toFixed(2)}deg) rotateY(${rotY.toFixed(2)}deg) scale(${sc.toFixed(4)})`,
                transformOrigin: 'center center',
              }}
              className="flex flex-col items-center justify-start text-white cursor-pointer focus-visible:outline-none will-change-transform"
            >
              {/* 100% ULTRA-TRANSPARENT 360° NEON-CRYSTAL ORB */}
              <div
                style={{
                  width: orbSize,
                  height: orbSize,
                  boxShadow: isCenter
                    ? `0 22px 46px -14px rgba(0,0,0,0.48), 0 0 16px -1px ${item.color}dd, 0 0 32px -5px ${item.accent2}aa, inset 0 0 12px -2px ${item.color}66, inset 0 2px 3.5px rgba(255,255,255,0.92)`
                    : `0 14px 28px -12px rgba(0,0,0,0.36), 0 0 9px -2px ${item.color}aa, inset 0 0 8px -2px ${item.color}44, inset 0 1.5px 2px rgba(255,255,255,0.75)`,
                }}
                className={`relative rounded-full flex items-center justify-center shrink-0 ${
                  isCenter ? 'crystal-sphere-orb-active' : 'crystal-sphere-orb'
                }`}
              >
                {/* Subtle Sub-Hub Accent Halo */}
                {isCenter && (variant === 'music' || variant === 'radio') && (
                  <span
                    aria-hidden="true"
                    className="pointer-events-none absolute -inset-2.5 rounded-full neon-ring-breathe"
                    style={{
                      border: `1.2px dashed ${item.accent2}cc`,
                      boxShadow: `0 0 18px -4px ${item.color}aa`,
                    }}
                  />
                )}

                {isCenter && variant === 'ott' && (
                  <span
                    aria-hidden="true"
                    className="pointer-events-none absolute -inset-2 rounded-full"
                    style={{
                      border: `1px solid ${item.accent2}88`,
                      boxShadow: `0 0 20px -6px ${item.color}99`,
                    }}
                  />
                )}

                {/* Per-Platform Jewel Rim Band (No forced gold tint!) */}
                <span
                  aria-hidden="true"
                  className={
                    isCenter
                      ? 'neon-crystal-ring neon-ring-breathe'
                      : 'neon-crystal-ring-side'
                  }
                  style={{
                    background: isCenter
                      ? `conic-gradient(from 195deg, #ffffff 0deg, ${item.color} 64deg, #ffffff 132deg, ${item.accent2} 220deg, ${item.color}cc 296deg, #ffffff 360deg)`
                      : `conic-gradient(from 165deg, rgba(255,255,255,0.90) 0deg, ${item.color}dd 95deg, rgba(255,255,255,0.50) 190deg, ${item.accent2}cc 280deg, rgba(255,255,255,0.90) 360deg)`,
                    filter: isCenter
                      ? `drop-shadow(0 0 7px ${item.color}dd) drop-shadow(0 0 14px ${item.accent2}88)`
                      : `drop-shadow(0 0 4px ${item.color}aa)`,
                  }}
                />

                {/* Diamond Rim Glint Pin */}
                {isCenter && (
                  <svg
                    aria-hidden="true"
                    viewBox="0 0 28 28"
                    className="diamond-glint-pin pointer-events-none absolute z-20"
                    style={{
                      width: Math.round(clamp(orbSize * 0.08, 18, 30)),
                      height: Math.round(clamp(orbSize * 0.08, 18, 30)),
                      top: '7%',
                      left: '11%',
                      filter: `drop-shadow(0 0 8px #ffffff) drop-shadow(0 0 12px ${item.color})`,
                    }}
                  >
                    <path
                      d="M14 0 Q15.6 12.4 28 14 Q15.6 15.6 14 28 Q12.4 15.6 0 14 Q12.4 12.4 14 0 Z"
                      fill="#FFFFFF"
                    />
                  </svg>
                )}

                {/* Crisp Rim Catchlights */}
                <div
                  aria-hidden="true"
                  className="pointer-events-none absolute inset-0 rounded-full overflow-hidden"
                >
                  <div
                    className="absolute rounded-full"
                    style={{
                      top: '1.2%',
                      left: '26%',
                      width: '48%',
                      height: '7.5%',
                      background:
                        'radial-gradient(ellipse 50% 50% at 50% 10%, rgba(255,255,255,0.90) 0%, rgba(255,255,255,0) 100%)',
                    }}
                  />
                  {isCenter && (
                    <div
                      className="luxury-center-sheen absolute -inset-y-6 w-[28%]"
                      style={{
                        background:
                          'linear-gradient(90deg, rgba(255,255,255,0) 0%, rgba(255,255,255,0.18) 50%, rgba(255,255,255,0) 100%)',
                      }}
                    />
                  )}
                </div>

                {/* Official Real Brand Logo inside 3D Circular Crystal Medallion */}
                <div
                  className={`relative z-10 flex items-center justify-center ${
                    isCenter ? 'transition-transform duration-300 ease-out hover:scale-[1.03]' : ''
                  }`}
                >
                  <PlatformBrandMedallion item={item} size={iconSize} variant={variant} />
                </div>
              </div>

              {/* Refined Zero-Pill Per-Platform Editorial Title */}
              {showLabel && (
                <div
                  style={{ opacity: labelOpacity }}
                  className="relative z-10 w-full flex flex-col items-center text-center pt-1.5 sm:pt-2.5 px-1"
                >
                  <div
                    className={`w-full truncate leading-tight ${
                      isCenter ? 'font-extrabold' : 'font-bold text-white/95'
                    }`}
                    style={{
                      fontFamily: 'var(--font-display)',
                      fontSize: isCenter
                        ? Math.max(16, Math.min(28, Math.round(orbSize * 0.068)))
                        : Math.max(12.5, Math.min(20, Math.round(orbSize * 0.050))),
                      letterSpacing: isCenter ? '0.10em' : '0.05em',
                      textTransform: 'uppercase',
                      ...(isCenter
                        ? {
                            background: `linear-gradient(180deg, #ffffff 0%, #f8fafc 52%, ${item.accent2} 100%)`,
                            WebkitBackgroundClip: 'text',
                            backgroundClip: 'text',
                            color: 'transparent',
                            filter: `drop-shadow(0 3px 10px rgba(0,0,0,0.82)) drop-shadow(0 0 12px ${item.color}55)`,
                          }
                        : {
                            textShadow: '0 2px 10px rgba(0,0,0,0.88)',
                          }),
                    }}
                  >
                    {item.name}
                  </div>

                  {isCenter && (
                    <div
                      className="relative mt-1.5 inline-flex items-center justify-center max-w-[340px]"
                      style={{
                        filter: `drop-shadow(0 6px 14px rgba(0,0,0,0.58)) drop-shadow(0 0 12px ${item.color}66)`,
                      }}
                    >
                      <div
                        className="p-[1.2px] max-w-full"
                        style={{
                          clipPath:
                            'polygon(11px 0%, calc(100% - 11px) 0%, 100% 50%, calc(100% - 11px) 100%, 11px 100%, 0% 50%)',
                          background: `linear-gradient(125deg, rgba(255,255,255,0.92) 0%, ${item.color}cc 32%, rgba(255,255,255,0.45) 55%, ${item.accent2}dd 82%, rgba(255,255,255,0.92) 100%)`,
                        }}
                      >
                        <div
                          className="relative px-4 py-[4px] flex items-center gap-2 overflow-hidden max-w-full"
                          style={{
                            clipPath:
                              'polygon(10px 0%, calc(100% - 10px) 0%, 100% 50%, calc(100% - 10px) 100%, 10px 100%, 0% 50%)',
                            background: `linear-gradient(180deg, rgba(255,255,255,0.22) 0%, rgba(15,23,42,0.34) 48%, ${item.color}2b 100%)`,
                            backdropFilter: 'blur(12px) saturate(155%)',
                            WebkitBackdropFilter: 'blur(12px) saturate(155%)',
                          }}
                        >
                          <span
                            aria-hidden="true"
                            className="pointer-events-none absolute inset-x-3 top-0 h-[44%]"
                            style={{
                              background:
                                'linear-gradient(180deg, rgba(255,255,255,0.34) 0%, rgba(255,255,255,0) 100%)',
                            }}
                          />
                          <span
                            aria-hidden="true"
                            className="relative z-10 w-[5px] h-[5px] rotate-45 shrink-0"
                            style={{
                              background: `linear-gradient(135deg, #ffffff, ${item.color})`,
                              boxShadow: `0 0 8px ${item.color}`,
                            }}
                          />
                          <span
                            className="relative z-10 font-bold whitespace-nowrap truncate leading-tight text-white"
                            style={{
                              fontSize: Math.max(10.5, Math.min(13.5, Math.round(orbSize * 0.032))),
                              letterSpacing: '0.04em',
                              textShadow: '0 1.5px 6px rgba(0,0,0,0.9)',
                            }}
                          >
                            {item.tag}
                          </span>
                          <span
                            aria-hidden="true"
                            className="relative z-10 w-[5px] h-[5px] rotate-45 shrink-0"
                            style={{
                              background: `linear-gradient(135deg, #ffffff, ${item.accent2})`,
                              boxShadow: `0 0 8px ${item.accent2}`,
                            }}
                          />
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              )}
            </button>
          );
        })}
      </div>
    </div>
  );
};
