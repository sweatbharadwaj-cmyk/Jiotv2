import React, { useEffect, useRef, useState } from 'react';
import { Heart, Play, Tv } from 'lucide-react';
import type { TvChannel } from '../data/stvCatalog';
import {
  clamp,
  computeHorizontalWheelSlot,
  shortestWheelDelta,
  wrapIndex,
} from '../utils/iptvLogic';

interface IptvChannelWheel3DProps {
  channels: TvChannel[];
  activeChannelId: string | null;
  orientation: 'vertical' | 'horizontal';
  portrait: boolean;
  favorites: string[];
  onToggleFavorite: (id: string) => void;
  onSelectAndPlay: (ch: TvChannel) => void;
  compactOverlay?: boolean;
}

/** High-gloss 3D Circular Channel Emblem inside pure crystal sphere (exact Home Wheel polish) */
export const ChannelOrbArt: React.FC<{ ch: TvChannel; size: number }> = ({ ch, size }) => {
  const [imgFailed, setImgFailed] = useState(false);
  const n = ch.name.toUpperCase();

  if (ch.logoUrl && !imgFailed) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex items-center justify-center bg-gradient-to-b from-slate-900/75 via-slate-950/65 to-slate-900/85 p-2.5 border border-white/35 shadow-inner"
      >
        <img
          src={ch.logoUrl}
          alt={ch.name}
          referrerPolicy="no-referrer"
          onError={() => setImgFailed(true)}
          className="w-full h-full object-contain drop-shadow-[0_3px_8px_rgba(0,0,0,0.75)]"
        />
      </div>
    );
  }

  if (n.includes('STAR PLUS')) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex flex-col items-center justify-center p-2 bg-gradient-to-br from-rose-600 via-fuchsia-800 to-purple-950 border border-rose-200/60 shadow-inner"
      >
        <svg viewBox="0 0 80 62" className="w-[60%] h-auto drop-shadow-[0_4px_10px_rgba(255,255,255,0.45)]">
          <path d="M10 52 Q36 36 64 16" stroke="#FDE047" strokeWidth="5.5" strokeLinecap="round" opacity="0.85" />
          <polygon
            points="42,4 50,23 71,24 54,37 60,57 42,45 24,57 30,37 13,24 34,23"
            fill="#FF4D6D"
            stroke="#FFF1F2"
            strokeWidth="1.6"
          />
        </svg>
        <span className="mt-0.5 text-[10px] sm:text-[11px] font-black tracking-tight text-white drop-shadow">
          StarPlus
        </span>
      </div>
    );
  }

  if (n.includes('SONY SAB') || n.includes('SAB')) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex flex-col items-center justify-center bg-gradient-to-b from-slate-900 via-orange-600 to-amber-500 border border-amber-200/70 shadow-inner"
      >
        <span className="text-[9px] sm:text-[10px] font-black tracking-[0.2em] text-white/95">SONY</span>
        <span className="text-sm sm:text-base font-black tracking-wide text-white drop-shadow leading-none">
          SAB
        </span>
      </div>
    );
  }

  if (n.includes('COLORS')) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex flex-col items-center justify-center bg-gradient-to-br from-amber-500 via-pink-600 to-violet-800 border border-pink-200/70 shadow-inner"
      >
        <span className="text-[12px] sm:text-[13px] font-black text-white drop-shadow leading-none">
          colors
        </span>
        {n.includes('RISHTEY') && (
          <span className="mt-0.5 text-[8px] font-extrabold uppercase tracking-wider text-amber-100">
            RISHTEY
          </span>
        )}
      </div>
    );
  }

  if (n.includes('ZEE')) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex flex-col items-center justify-center bg-gradient-to-br from-amber-400 via-orange-600 to-rose-700 border border-amber-100/75 shadow-inner"
      >
        <span className="text-lg sm:text-xl font-black italic text-white drop-shadow leading-none">Z</span>
        <span className="text-[8.5px] font-extrabold tracking-widest text-amber-100">
          {n.includes('NEWS') ? 'NEWS' : n.includes('CINEMA') ? 'CINEMA' : 'TV HD'}
        </span>
      </div>
    );
  }

  if (n.includes('STAR BHARAT') || n.includes('STAR GOLD') || n.includes('STAR SPORTS')) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex flex-col items-center justify-center bg-gradient-to-br from-sky-500 via-blue-700 to-indigo-950 border border-cyan-200/75 shadow-inner px-1 text-center"
      >
        <span className="text-[9px] font-black tracking-widest text-amber-300 leading-none">★ STAR</span>
        <span className="mt-0.5 text-[10px] sm:text-[11px] font-black text-white leading-tight truncate max-w-full">
          {n.includes('SPORTS') ? 'SPORTS' : n.includes('GOLD') ? 'GOLD' : 'BHARAT'}
        </span>
      </div>
    );
  }

  if (n.includes('AAJ TAK') || n.includes('ABP') || n.includes('NDTV') || n.includes('NEWS')) {
    return (
      <div
        style={{ width: size, height: size }}
        className="rounded-full overflow-hidden flex flex-col items-center justify-center bg-gradient-to-br from-red-600 via-rose-700 to-slate-950 border border-rose-200/75 shadow-inner px-1.5 text-center"
      >
        <span className="text-[11px] sm:text-[12px] font-black text-white tracking-tight leading-tight">
          {ch.name.split(' ').slice(0, 2).join(' ')}
        </span>
        <span className="mt-0.5 text-[7.5px] font-extrabold uppercase tracking-[0.16em] text-amber-300">
          LIVE NEWS
        </span>
      </div>
    );
  }

  const monogram = ch.name
    .replace(/[^A-Za-z0-9 ]/g, '')
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w.slice(0, 3))
    .join(' ')
    .toUpperCase();

  return (
    <div
      style={{
        width: size,
        height: size,
        background: `radial-gradient(circle at 30% 22%, ${ch.accent}ee 0%, ${ch.accent}88 52%, #0f172a 100%)`,
      }}
      className="rounded-full overflow-hidden flex flex-col items-center justify-center p-1.5 border border-white/65 shadow-inner text-center"
    >
      <span className="text-[11px] sm:text-[13px] font-black text-white tracking-wide drop-shadow leading-tight">
        {monogram || 'TV'}
      </span>
      <span className="mt-0.5 text-[7.5px] font-bold uppercase tracking-wider text-white/85 truncate max-w-[85%]">
        {ch.category.slice(0, 10)}
      </span>
    </div>
  );
};

/**
 * Dual-Mode S.TV+ 3D HD Crystal Channel Scroller:
 * - Vertical Mode: Vertically scrollable 3D crystal sphere channel gallery (click any orb -> switches to Horizontal + Plays!)
 * - Horizontal Mode: Exact HomeWheel3D 360° Open-Wing Spring CoverFlow Channel Wheel with identical physics (k = 720, damping = 0.95)
 */
export const IptvChannelWheel3D: React.FC<IptvChannelWheel3DProps> = ({
  channels,
  activeChannelId,
  orientation,
  portrait,
  favorites,
  onToggleFavorite,
  onSelectAndPlay,
  compactOverlay = false,
}) => {
  const n = channels.length;
  const activeIdx = Math.max(
    0,
    channels.findIndex((c) => c.id === activeChannelId)
  );

  // ==================== HORIZONTAL 3D SPRING WHEEL ENGINE (EXACT HOME WHEEL PHYSICS) ====================
  const stageRef = useRef<HTMLDivElement | null>(null);
  const [stage, setStage] = useState({ w: 960, h: compactOverlay ? 148 : 220 });

  const posRef = useRef<number>(activeIdx);
  const targetRef = useRef<number>(activeIdx);
  const velRef = useRef<number>(0);
  const rafRef = useRef<number | null>(null);
  const lastTimeRef = useRef<number>(0);

  const [renderPos, setRenderPos] = useState<number>(activeIdx);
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
    if (orientation !== 'horizontal') return;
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
  }, [orientation, compactOverlay]);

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

  // Sync spring target whenever active channel changes externally
  useEffect(() => {
    if (n === 0) return;
    const cur = wrapIndex(Math.round(targetRef.current), n);
    if (activeIdx !== cur) {
      const d = shortestWheelDelta(cur, activeIdx, n);
      targetRef.current = Math.round(targetRef.current) + d;
      kickSpring();
    }
  }, [activeIdx, n]);

  const commitIndexAndPlay = (rawTarget: number) => {
    if (n === 0) return;
    const idx = wrapIndex(Math.round(rawTarget), n);
    const ch = channels[idx];
    if (ch) onSelectAndPlay(ch);
  };

  const stepWheel = (dir: number) => {
    if (n === 0) return;
    targetRef.current = Math.round(targetRef.current) + dir;
    if (targetRef.current - posRef.current > 2.6) posRef.current = targetRef.current - 2.6;
    if (posRef.current - targetRef.current > 2.6) posRef.current = targetRef.current + 2.6;
    commitIndexAndPlay(targetRef.current);
    kickSpring();
  };

  const moveToIndex = (tileIdx: number) => {
    if (n === 0) return;
    const cur = wrapIndex(Math.round(targetRef.current), n);
    const d = shortestWheelDelta(cur, tileIdx, n);
    targetRef.current = Math.round(targetRef.current) + d;
    commitIndexAndPlay(targetRef.current);
    kickSpring();
  };

  useEffect(() => {
    if (orientation !== 'horizontal' || n === 0) return;
    const onKey = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA') return;
      if (e.key === 'ArrowRight') {
        e.preventDefault();
        stepWheel(1);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        stepWheel(-1);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [orientation, n, channels]);

  if (n === 0) {
    return (
      <div className="w-full py-10 flex flex-col items-center justify-center gap-2 text-center">
        <div className="crystal-sphere-orb w-16 h-16 flex items-center justify-center text-white/80">
          <Tv className="w-7 h-7" />
        </div>
        <div className="text-sm font-black text-white">No channels in this section yet</div>
        <div className="text-xs font-semibold text-white/75">
          Switch tabs or tap IPTV ID to add your Xtream Codes / M3U playlist
        </div>
      </div>
    );
  }

  // ==================== 1. VERTICAL 3D HD CRYSTAL CHANNEL BROWSER ====================
  if (orientation === 'vertical') {
    return (
      <div
        data-testid="iptv-vertical-wheel"
        className="w-full h-full overflow-y-auto crystal-scroll px-2 sm:px-4 pb-6 pt-2"
        style={{ perspective: '1200px' }}
      >
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6 gap-x-3 gap-y-5 sm:gap-x-4 sm:gap-y-6">
          {channels.map((ch) => {
            const isActive = ch.id === activeChannelId;
            const isFav = favorites.includes(ch.id);
            const orbPx = portrait ? 104 : 118;
            const innerPx = Math.round(orbPx * 0.80);

            return (
              <div
                key={ch.id}
                className="group relative flex flex-col items-center text-center transition-transform duration-200 hover:-translate-y-1"
              >
                {/* Favorite quick toggle orb */}
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onToggleFavorite(ch.id);
                  }}
                  aria-label={isFav ? `Remove ${ch.name} from favorites` : `Favorite ${ch.name}`}
                  className="crystal-3d-btn absolute -top-0.5 right-1 sm:right-2 z-20 w-7 h-7 rounded-full flex items-center justify-center cursor-pointer"
                  style={{
                    background: 'linear-gradient(155deg, rgba(15,23,42,0.72), rgba(2,6,23,0.62))',
                  }}
                >
                  <Heart
                    className={`w-3.5 h-3.5 ${
                      isFav ? 'fill-rose-400 text-rose-300' : 'text-white/85'
                    }`}
                  />
                </button>

                {/* Main 3D HD Refractive Crystal Sphere Channel Orb */}
                <button
                  type="button"
                  onClick={() => onSelectAndPlay(ch)}
                  aria-label={`Play ${ch.name}`}
                  className="flex flex-col items-center cursor-pointer focus-visible:outline-none w-full"
                >
                  <div
                    style={{
                      width: orbPx,
                      height: orbPx,
                      boxShadow: isActive
                        ? `0 20px 42px -12px rgba(0,0,0,0.58), 0 0 18px ${ch.accent}dd, inset 0 2px 3.5px rgba(255,255,255,0.96)`
                        : `0 14px 28px -10px rgba(0,0,0,0.46), 0 0 12px -2px ${ch.accent}99, inset 0 1.8px 2.5px rgba(255,255,255,0.88)`,
                    }}
                    className={`relative rounded-full flex items-center justify-center shrink-0 transition-transform duration-200 group-hover:scale-[1.06] group-active:scale-95 ${
                      isActive ? 'crystal-sphere-orb-active' : 'crystal-sphere-orb'
                    }`}
                  >
                    {/* Per-Channel Conic Metallic Jewel Ring */}
                    <span
                      aria-hidden="true"
                      className={isActive ? 'neon-crystal-ring neon-ring-breathe' : 'neon-crystal-ring-side'}
                      style={{
                        background: isActive
                          ? `conic-gradient(from 205deg, #ffffff 0deg, ${ch.accent} 70deg, #fef08a 155deg, ${ch.accent} 245deg, #ffffff 360deg)`
                          : `conic-gradient(from 165deg, rgba(255,255,255,0.92) 0deg, ${ch.accent}dd 115deg, rgba(255,255,255,0.45) 215deg, ${ch.accent}cc 300deg, rgba(255,255,255,0.92) 360deg)`,
                        filter: `drop-shadow(0 0 ${isActive ? 7 : 4}px ${ch.accent}cc)`,
                      }}
                    />

                    {/* 4-Point Diamond Glint Pin on active/hovered crystal orb */}
                    {isActive && (
                      <svg
                        aria-hidden="true"
                        viewBox="0 0 24 24"
                        className="diamond-glint-pin pointer-events-none absolute top-[6%] left-[10%] w-4 h-4 z-20"
                        style={{ filter: `drop-shadow(0 0 6px #fff) drop-shadow(0 0 8px ${ch.accent})` }}
                      >
                        <path
                          d="M12 0 Q13.4 10.6 24 12 Q13.4 13.4 12 24 Q10.6 13.4 0 12 Q10.6 10.6 12 0 Z"
                          fill="#FFFFFF"
                        />
                      </svg>
                    )}

                    {/* Top Glass Specular Arc */}
                    <div
                      aria-hidden="true"
                      className="pointer-events-none absolute inset-0 rounded-full overflow-hidden"
                    >
                      <div
                        className="absolute rounded-full"
                        style={{
                          top: '1.5%',
                          left: '22%',
                          width: '56%',
                          height: '9%',
                          background:
                            'radial-gradient(ellipse 50% 50% at 50% 10%, rgba(255,255,255,0.92) 0%, rgba(255,255,255,0) 100%)',
                        }}
                      />
                    </div>

                    <div className="relative z-10 flex items-center justify-center">
                      <ChannelOrbArt ch={ch} size={innerPx} />
                    </div>

                    {/* Hover Play Indicator */}
                    <span className="pointer-events-none absolute bottom-1 right-1 z-20 w-6 h-6 rounded-full bg-gradient-to-br from-amber-300 to-orange-600 border border-white/90 flex items-center justify-center shadow-lg opacity-0 group-hover:opacity-100 transition-opacity">
                      <Play className="w-3 h-3 fill-white text-white ml-0.5" />
                    </span>
                  </div>

                  {/* Crisp Editorial Channel Title + Number (Zero Pill Clutter) */}
                  <div className="mt-2 w-full px-1">
                    <div
                      className="text-[11.5px] sm:text-[12.5px] font-black text-white truncate tracking-wide uppercase"
                      style={{
                        fontFamily: 'var(--font-display)',
                        textShadow: '0 2px 8px rgba(0,0,0,0.88)',
                      }}
                    >
                      {ch.name}
                    </div>
                    <div className="mt-0.5 text-[9.5px] font-bold text-amber-100/85 truncate tabular-nums">
                      #{String(ch.number).padStart(2, '0')} · {ch.hd ? '4K/HD' : 'LIVE'} · {ch.category}
                    </div>
                  </div>
                </button>
              </div>
            );
          })}
        </div>
      </div>
    );
  }

  // ==================== 2. HORIZONTAL 3D HD COVERFLOW CHANNEL WHEEL (HOME PHYSICS) ====================
  const orbSize = compactOverlay
    ? Math.round(clamp(Math.min(stage.h * 0.64, stage.w * 0.24), 74, 108))
    : Math.round(clamp(Math.min(stage.h * 0.66, stage.w * 0.28), 88, 134));
  const labelH = compactOverlay ? 24 : 30;
  const itemW = orbSize + 18;
  const itemH = orbSize + labelH;
  const iconSize = Math.round(orbSize * 0.80);
  const perCardPx = Math.max(58, orbSize * 0.62);
  const localPerspectivePx = Math.round(orbSize * 1.65);

  const handlePointerDown = (e: React.PointerEvent) => {
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    draggingRef.current = true;
    pointerIdRef.current = e.pointerId;
    dragMovedRef.current = false;
    downXRef.current = e.clientX;
    dragStartPosRef.current = posRef.current;
    velocitySamplesRef.current = [{ x: e.clientX, t: performance.now() }];
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!draggingRef.current || pointerIdRef.current !== e.pointerId) return;
    const dx = e.clientX - downXRef.current;
    if (!dragMovedRef.current && Math.abs(dx) < 8) return;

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
    while (samples.length > 6 && now - samples[0].t > 120) samples.shift();

    const nextPos = dragStartPosRef.current - (e.clientX - downXRef.current) / perCardPx;
    posRef.current = nextPos;
    targetRef.current = Math.round(nextPos);
    velRef.current = 0;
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
          fv = clamp(-((last.x - first.x) / dtSec) / perCardPx, -18, 18);
        }
      }
      const fly = Math.abs(fv) > 1.2 ? fv * 0.24 : 0;
      targetRef.current = Math.round(posRef.current + fly);
      velRef.current = fv;
      commitIndexAndPlay(targetRef.current);
      kickSpring();
    }
  };

  const handleWheel = (e: React.WheelEvent) => {
    const now = performance.now();
    if (now < wheelLockUntilRef.current) return;
    const delta = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
    wheelAccumRef.current += delta;
    if (Math.abs(wheelAccumRef.current) >= 32) {
      const dir = wheelAccumRef.current > 0 ? 1 : -1;
      wheelAccumRef.current = 0;
      wheelLockUntilRef.current = now + 120;
      stepWheel(dir);
    }
  };

  const activeRoundedIdx = wrapIndex(Math.round(renderPos), n);
  const centerChannel = channels[activeRoundedIdx] || channels[0];

  return (
    <div
      ref={stageRef}
      data-testid="iptv-horizontal-wheel"
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={finishDrag}
      onPointerCancel={finishDrag}
      onWheel={handleWheel}
      className="relative w-full h-full flex items-center justify-center overflow-hidden touch-pan-y select-none cursor-grab active:cursor-grabbing"
    >
      {/* Dynamic Jewel Halo Behind Active Channel Orb */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full transition-all duration-400"
        style={{
          width: Math.round(orbSize * 1.65),
          height: Math.round(orbSize * 1.45),
          background: `radial-gradient(circle, ${centerChannel.accent}55 0%, transparent 72%)`,
          filter: 'blur(16px)',
        }}
      />

      <div className="relative w-full h-full">
        {channels.map((ch, i) => {
          const slot = computeHorizontalWheelSlot(i, renderPos, {
            orbSize,
            stageWidth: stage.w,
            portrait,
            velocity: renderVel,
            itemCount: n,
          });
          if (slot.opacity <= 0.02) return null;

          const isCenter = i === activeRoundedIdx && slot.isCenter;

          return (
            <button
              key={ch.id}
              type="button"
              onClick={() => {
                if (performance.now() < suppressClickUntilRef.current) return;
                if (isCenter) {
                  onSelectAndPlay(ch);
                } else {
                  moveToIndex(i);
                }
              }}
              aria-label={isCenter ? `Playing ${ch.name}` : `Tune ${ch.name}`}
              style={{
                position: 'absolute',
                left: '50%',
                top: '50%',
                width: itemW,
                height: itemH,
                marginLeft: -itemW / 2,
                marginTop: -itemH / 2 + 2,
                zIndex: slot.zIndex,
                opacity: slot.opacity,
                transform:
                  slot.absOffset < 0.001
                    ? `perspective(${localPerspectivePx}px) rotateX(2deg) scale(1)`
                    : `translate3d(${slot.x.toFixed(1)}px, ${slot.y.toFixed(1)}px, 0px) perspective(${localPerspectivePx}px) rotateX(${slot.rotateX.toFixed(1)}deg) rotateY(${slot.rotateY.toFixed(1)}deg) scale(${slot.scale.toFixed(4)})`,
                transformOrigin: 'center center',
              }}
              className="flex flex-col items-center justify-start cursor-pointer focus-visible:outline-none will-change-transform"
            >
              <div
                style={{
                  width: orbSize,
                  height: orbSize,
                  boxShadow: isCenter
                    ? `0 18px 36px -10px rgba(0,0,0,0.62), 0 0 18px ${ch.accent}ee, inset 0 2px 3px rgba(255,255,255,0.96)`
                    : `0 10px 22px -8px rgba(0,0,0,0.45), 0 0 10px -2px ${ch.accent}aa, inset 0 1.5px 2px rgba(255,255,255,0.82)`,
                }}
                className={`relative rounded-full flex items-center justify-center shrink-0 ${
                  isCenter ? 'crystal-sphere-orb-active' : 'crystal-sphere-orb'
                }`}
              >
                {isCenter && (
                  <span
                    aria-hidden="true"
                    className="pointer-events-none absolute -inset-1.5 rounded-full neon-ring-breathe"
                    style={{
                      border: `1.2px dashed #fef08acc`,
                      boxShadow: `0 0 16px -2px ${ch.accent}cc`,
                    }}
                  />
                )}
                <span
                  aria-hidden="true"
                  className={isCenter ? 'neon-crystal-ring neon-ring-breathe' : 'neon-crystal-ring-side'}
                  style={{
                    background: isCenter
                      ? `conic-gradient(from 205deg, #ffffff 0deg, ${ch.accent} 70deg, #fef08a 165deg, ${ch.accent} 255deg, #ffffff 360deg)`
                      : `conic-gradient(from 165deg, rgba(255,255,255,0.9) 0deg, ${ch.accent}dd 120deg, rgba(255,255,255,0.45) 225deg, ${ch.accent}cc 310deg, rgba(255,255,255,0.9) 360deg)`,
                    filter: `drop-shadow(0 0 ${isCenter ? 6 : 3}px ${ch.accent}dd)`,
                  }}
                />
                {isCenter && (
                  <svg
                    aria-hidden="true"
                    viewBox="0 0 24 24"
                    className="diamond-glint-pin pointer-events-none absolute top-[5%] left-[9%] w-3.5 h-3.5 z-20"
                    style={{ filter: `drop-shadow(0 0 6px #fff) drop-shadow(0 0 8px ${ch.accent})` }}
                  >
                    <path
                      d="M12 0 Q13.4 10.6 24 12 Q13.4 13.4 12 24 Q10.6 13.4 0 12 Q10.6 10.6 12 0 Z"
                      fill="#FFFFFF"
                    />
                  </svg>
                )}
                <div className="relative z-10 flex items-center justify-center">
                  <ChannelOrbArt ch={ch} size={iconSize} />
                </div>
              </div>

              <div
                className={`mt-1 w-full truncate text-center leading-tight uppercase ${
                  isCenter ? 'text-[11px] font-black text-amber-100' : 'text-[9.5px] font-bold text-white/90'
                }`}
                style={{
                  fontFamily: 'var(--font-display)',
                  textShadow: '0 2px 8px rgba(0,0,0,0.92)',
                }}
              >
                {ch.name}
              </div>
            </button>
          );
        })}
      </div>
    </div>
  );
};
