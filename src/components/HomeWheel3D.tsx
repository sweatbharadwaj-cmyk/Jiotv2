import React, { useEffect, useRef, useState } from 'react';
import { HomeTile } from '../data/stvCatalog';
import { BrandMark } from './BrandMarks';

interface HomeWheel3DProps {
  tiles: HomeTile[];
  selectedIndex: number;
  onSelect: (index: number) => void;
  onLaunch: (tile: HomeTile) => void;
  compact: boolean;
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
 * S.TV+ 360° Open-Wing 3D Neon-Crystal Wheel:
 * - Critically-damped spring physics (k = 720, damping = 0.95)
 * - Center orb (a = 0) dead straight; flanking wings tilt outward symmetrically (`+sign * turnDeg`)
 * - Clean progressive horizontal spacing so ALL 9 orbs up to the outermost pill are clearly visible & never pile on each other
 * - Strict vertical safe-zone sizing so wheel NEVER touches top widgets or bottom corner controls
 */
export const HomeWheel3D: React.FC<HomeWheel3DProps> = ({
  tiles,
  selectedIndex,
  onSelect,
  onLaunch,
  compact,
  portrait,
  disabled = false,
}) => {
  const n = tiles.length;
  const stageRef = useRef<HTMLDivElement | null>(null);
  const [stage, setStage] = useState(() => ({
    w: typeof window !== 'undefined' ? window.innerWidth : 1280,
    h: typeof window !== 'undefined' ? Math.round(window.innerHeight * 0.66) : 520,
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

  const reportSelection = (rawTarget: number) => {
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

      const settled = Math.abs(t - p) < 0.0008 && Math.abs(v) < 0.012;
      if (settled) {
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
    if (disabled) return;
    targetRef.current = Math.round(targetRef.current) + dir;
    if (targetRef.current - posRef.current > 2.6) posRef.current = targetRef.current - 2.6;
    if (posRef.current - targetRef.current > 2.6) posRef.current = targetRef.current + 2.6;
    reportSelection(targetRef.current);
    kickSpring();
  };

  const moveToIndex = (tileIdx: number) => {
    if (disabled) return;
    const cur = mod(Math.round(targetRef.current), n);
    let d = mod(tileIdx - cur, n);
    if (d > n / 2) d -= n;
    if (d === 0) return;
    targetRef.current = Math.round(targetRef.current) + d;
    reportSelection(targetRef.current);
    kickSpring();
  };

  // Keyboard navigation disabled cleanly when Settings/Menu modal is open!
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
      } else if (e.key === 'Enter') {
        e.preventDefault();
        const curIdx = mod(Math.round(targetRef.current), n);
        onLaunch(tiles[curIdx]);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [n, tiles, onLaunch, disabled]);

  // ============================================================================
  // UNIFIED MOBILE + TABLET + DESKTOP 3D SIZING & GENTLE PANORAMIC ARC CURVE
  // Maximizes visual presence on BOTH phones & tablets while guaranteeing a clean
  // safe gap from top widgets and bottom corner controls!
  // ============================================================================
  const rawOrbSize = portrait
    ? Math.round(clamp(Math.min(stage.h * 0.65, stage.w * 0.84), 220, 392))
    : Math.round(clamp(Math.min(stage.h * 0.74, stage.w * 0.40), 228, 488));

  const labelZoneH = Math.round(clamp(rawOrbSize * 0.17, 46, 76));
  // Strict vertical safe-zone clamp: larger commanding wheel while staying cleanly below top widgets & above bottom pill!
  const orbSize = Math.max(196, Math.min(rawOrbSize, Math.floor(stage.h - labelZoneH - 44)));
  const itemW = orbSize;
  const itemH = orbSize + labelZoneH;
  const iconSize = Math.round(orbSize * 0.82);
  const wheelOffsetY = stage.h < 380 ? 2 : stage.h < 620 ? 6 : 12;
  const perCardPx = Math.max(80, orbSize * 0.34);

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
      const fly = Math.abs(fv) > 1.2 ? fv * 0.26 : 0;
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
    if (Math.abs(wheelAccumRef.current) >= 34) {
      const dir = wheelAccumRef.current > 0 ? 1 : -1;
      wheelAccumRef.current = 0;
      wheelLockUntilRef.current = now + 130;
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
  const activeTile = tiles[activeRoundedIdx] || tiles[0];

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
      {/* Dynamic Jewel Spotlight Halo Behind Active Center Crystal Orb */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full transition-all duration-500"
        style={{
          top: `calc(50% + ${wheelOffsetY}px)`,
          width: Math.round(orbSize * 1.44),
          height: Math.round(orbSize * 1.44),
          background: `radial-gradient(circle, ${activeTile.c1}44 0%, ${activeTile.c2}22 42%, transparent 72%)`,
          filter: 'blur(20px)',
        }}
      />

      {/* Grounded Luxury Stage Shadow Under Hero Crystal Sphere */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 -translate-x-1/2"
        style={{
          top: `calc(50% + ${Math.round(orbSize * 0.37) + wheelOffsetY}px)`,
          width: Math.round(orbSize * 0.88),
          height: Math.round(orbSize * 0.088),
          background:
            'radial-gradient(ellipse 50% 50% at 50% 50%, rgba(0,0,0,0.42) 0%, rgba(0,0,0,0.10) 55%, rgba(0,0,0,0) 80%)',
        }}
      />

      <div className="relative w-full h-full">
        {tiles.map((tile, i) => {
          let u = i - renderPos;
          u -= n * Math.round(u / n);
          const a = Math.abs(u);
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
              : Math.max(0.46, s1 - scaleStep * (a - 1));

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
          const wrapFade = clamp((n / 2 - a + 0.35) / 0.55, 0, 1);
          const opacity = clamp(baseAlpha * wrapFade * portraitFade, 0, 1);

          const zIndex = Math.round(200 - a * 30);
          const isCenter = i === activeRoundedIdx && a < 0.35;
          const showLabel = portrait ? isCenter : true;
          const labelOpacity = isCenter
            ? 1
            : clamp(1 - Math.max(0, a - 1) * 0.14, 0.74, 0.96);

          const [r0, r1, r2, r3] = tile.rimColors;
          const [t0, t1, t2] = tile.titleGrad;

          return (
            <button
              key={tile.id}
              type="button"
              onClick={() => {
                if (disabled || performance.now() < suppressClickUntilRef.current) return;
                if (i === activeRoundedIdx && a < 0.35) {
                  onLaunch(tile);
                } else {
                  moveToIndex(i);
                }
              }}
              aria-label={isCenter ? `Open ${tile.name}` : `Select ${tile.name}`}
              style={{
                position: 'absolute',
                left: '50%',
                top: '50%',
                width: itemW,
                height: itemH,
                marginLeft: -itemW / 2,
                marginTop: -itemH / 2 + wheelOffsetY,
                zIndex,
                opacity,
                transform:
                  a < 0.001
                    ? `perspective(${localPerspectivePx}px) rotateX(2.4deg) scale(1)`
                    : `translate3d(${(sign * xL).toFixed(2)}px, ${arcLiftY.toFixed(1)}px, 0px) perspective(${localPerspectivePx}px) rotateX(${rotX.toFixed(2)}deg) rotateY(${rotY.toFixed(2)}deg) scale(${sc.toFixed(4)})`,
                transformOrigin: 'center center',
              }}
              className={`flex flex-col items-center justify-start text-white cursor-pointer focus-visible:outline-none will-change-transform ${
                isCenter ? 'coverflow-glass-card-active-slot' : 'coverflow-glass-card-slot'
              }`}
            >
              {/* 100% ULTRA-TRANSPARENT 360° CRYSTAL SPHERE WITH BESPOKE JEWEL RIM & DIAMOND SHINE PINS */}
              <div
                style={{
                  width: orbSize,
                  height: orbSize,
                  boxShadow: isCenter
                    ? `0 24px 50px -14px rgba(0,0,0,0.52), 0 0 18px -1px ${tile.c1}dd, 0 0 36px -4px ${tile.c2}aa, inset 0 0 12px -2px ${tile.c1}77, inset 0 2.5px 4px rgba(255,255,255,0.95)`
                    : `0 14px 28px -12px rgba(0,0,0,0.38), 0 0 10px -2px ${tile.c1}aa, inset 0 0 8px -2px ${tile.c1}44, inset 0 1.5px 2px rgba(255,255,255,0.78)`,
                }}
                className={`relative rounded-full flex items-center justify-center shrink-0 ${
                  isCenter ? 'crystal-sphere-orb-active' : 'crystal-sphere-orb'
                }`}
              >
                {/* Signature Outer Orbital Jewel Halo Ring (Per-Tile Custom Color!) */}
                {isCenter && (
                  <span
                    aria-hidden="true"
                    className="pointer-events-none absolute -inset-2.5 rounded-full neon-ring-breathe"
                    style={{
                      border: `1.3px dashed ${r3}cc`,
                      boxShadow: `0 0 24px -4px ${tile.c1}cc, 0 0 14px -4px ${tile.c2}99`,
                    }}
                  />
                )}

                {/* Unique Per-Orb Metallic Jewel Band (Zero Monotonous Gold on Every Card!) */}
                <span
                  aria-hidden="true"
                  className={
                    isCenter
                      ? 'neon-crystal-ring neon-ring-breathe'
                      : 'neon-crystal-ring-side'
                  }
                  style={{
                    background: isCenter
                      ? `conic-gradient(from 205deg, ${r0} 0deg, ${r1} 62deg, ${r0} 126deg, ${r2} 205deg, ${r3} 288deg, ${r0} 360deg)`
                      : `conic-gradient(from 165deg, ${r0}ee 0deg, ${r1}dd 95deg, rgba(255,255,255,0.45) 190deg, ${r2}cc 280deg, ${r0}ee 360deg)`,
                    filter: isCenter
                      ? `drop-shadow(0 0 7px ${tile.c1}ee) drop-shadow(0 0 14px ${tile.c2}99)`
                      : `drop-shadow(0 0 4px ${tile.c1}aa)`,
                  }}
                />

                {/* High-Shine 4-Point Diamond Glint Pins on Center Crystal Rim */}
                {isCenter && (
                  <>
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 28 28"
                      className="diamond-glint-pin pointer-events-none absolute z-20"
                      style={{
                        width: Math.round(clamp(orbSize * 0.085, 20, 34)),
                        height: Math.round(clamp(orbSize * 0.085, 20, 34)),
                        top: '7%',
                        left: '11%',
                        filter: `drop-shadow(0 0 8px #ffffff) drop-shadow(0 0 12px ${tile.c1})`,
                      }}
                    >
                      <path
                        d="M14 0 Q15.6 12.4 28 14 Q15.6 15.6 14 28 Q12.4 15.6 0 14 Q12.4 12.4 14 0 Z"
                        fill="#FFFFFF"
                      />
                    </svg>
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      className="diamond-glint-pin pointer-events-none absolute z-20"
                      style={{
                        width: Math.round(clamp(orbSize * 0.062, 14, 24)),
                        height: Math.round(clamp(orbSize * 0.062, 14, 24)),
                        bottom: '10%',
                        right: '10%',
                        animationDelay: '1.2s',
                        filter: `drop-shadow(0 0 6px #ffffff) drop-shadow(0 0 10px ${tile.c2})`,
                      }}
                    >
                      <path
                        d="M12 0 Q13.4 10.6 24 12 Q13.4 13.4 12 24 Q10.6 13.4 0 12 Q10.6 10.6 12 0 Z"
                        fill={r3}
                      />
                    </svg>
                  </>
                )}

                {/* Ultra-Fine Specular Glass Rim Glints (Zero Interior Haze!) */}
                <div
                  aria-hidden="true"
                  className="pointer-events-none absolute inset-0 rounded-full overflow-hidden"
                >
                  <div
                    className="absolute rounded-full"
                    style={{
                      top: '1.2%',
                      left: '24%',
                      width: '52%',
                      height: '8.2%',
                      background:
                        'radial-gradient(ellipse 50% 50% at 50% 10%, rgba(255,255,255,0.92) 0%, rgba(255,255,255,0) 100%)',
                    }}
                  />
                  {isCenter && (
                    <div
                      className="luxury-center-sheen absolute -inset-y-6 w-[28%]"
                      style={{
                        background:
                          'linear-gradient(90deg, rgba(255,255,255,0) 0%, rgba(255,255,255,0.20) 50%, rgba(255,255,255,0) 100%)',
                      }}
                    />
                  )}
                </div>

                {/* Enlarged Luxury 3D Circular Emblem Floating Inside Pure Crystal */}
                <div
                  className={`relative z-10 flex items-center justify-center ${
                    isCenter ? 'transition-transform duration-300 ease-out hover:scale-[1.03]' : ''
                  }`}
                >
                  <BrandMark brand={tile.brand} size={iconSize} round />
                </div>
              </div>

              {/* Refined Zero-Pill Per-Tile Luminous Editorial Typography Below Each 3D Crystal Orb */}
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
                        ? Math.max(compact ? 16 : 19, Math.min(29, Math.round(orbSize * 0.068)))
                        : Math.max(12.5, Math.min(20, Math.round(orbSize * 0.050))),
                      letterSpacing: isCenter ? '0.11em' : '0.05em',
                      textTransform: 'uppercase',
                      ...(isCenter
                        ? {
                            backgroundImage: `linear-gradient(180deg, ${t0} 0%, ${t1} 58%, ${t2} 100%)`,
                            WebkitBackgroundClip: 'text',
                            backgroundClip: 'text',
                            color: 'transparent',
                            filter: `drop-shadow(0 3px 10px rgba(0,0,0,0.82)) drop-shadow(0 0 14px ${tile.c1}55)`,
                          }
                        : {
                            textShadow: '0 2px 10px rgba(0,0,0,0.88)',
                          }),
                    }}
                  >
                    {tile.name}
                  </div>
                </div>
              )}
            </button>
          );
        })}
      </div>

      {/* Stationary Fixed 8D Crystal Subtitle Ribbon (Anchored flush to bottom edge; zero overlap with corner controls) */}
      <div
        data-testid="home-wheel-fixed-pill"
        className={`pointer-events-none absolute z-30 flex items-center justify-center ${
          portrait ? 'left-[132px] right-[50px]' : 'left-1/2 -translate-x-1/2'
        }`}
        style={{
          bottom: '1px',
          maxWidth: portrait ? undefined : 'calc(100vw - 260px)',
          filter: `drop-shadow(0 6px 14px rgba(0,0,0,0.58)) drop-shadow(0 0 12px ${activeTile.c1}66)`,
        }}
      >
        <div
          className="p-[1.2px] transition-all duration-300 max-w-full"
          style={{
            clipPath:
              'polygon(11px 0%, calc(100% - 11px) 0%, 100% 50%, calc(100% - 11px) 100%, 11px 100%, 0% 50%)',
            background: `linear-gradient(125deg, rgba(255,255,255,0.92) 0%, ${activeTile.c1}cc 32%, rgba(255,255,255,0.45) 55%, ${activeTile.c2}dd 82%, rgba(255,255,255,0.92) 100%)`,
          }}
        >
          <div
            className="relative px-3.5 sm:px-5 py-[4px] flex items-center gap-1.5 sm:gap-2 overflow-hidden transition-all duration-300 max-w-full"
            style={{
              clipPath:
                'polygon(10px 0%, calc(100% - 10px) 0%, 100% 50%, calc(100% - 10px) 100%, 10px 100%, 0% 50%)',
              background: `linear-gradient(180deg, rgba(255,255,255,0.22) 0%, rgba(15,23,42,0.38) 48%, ${activeTile.c1}2b 100%)`,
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
                background: `linear-gradient(135deg, #ffffff, ${activeTile.c1})`,
                boxShadow: `0 0 8px ${activeTile.c1}`,
              }}
            />
            <span
              className="relative z-10 font-bold truncate leading-tight"
              style={{
                fontFamily: 'var(--font-sans)',
                fontSize: portrait ? 10 : Math.max(10.5, Math.min(13.5, Math.round(orbSize * 0.032))),
                letterSpacing: '0.04em',
                backgroundImage: `linear-gradient(90deg, #ffffff 0%, ${activeTile.titleGrad[1]} 52%, ${activeTile.titleGrad[2]} 100%)`,
                WebkitBackgroundClip: 'text',
                backgroundClip: 'text',
                color: 'transparent',
                filter: 'drop-shadow(0 1.5px 5px rgba(0,0,0,0.9))',
              }}
            >
              {activeTile.subtitle}
            </span>
            <span
              aria-hidden="true"
              className="relative z-10 w-[5px] h-[5px] rotate-45 shrink-0"
              style={{
                background: `linear-gradient(135deg, #ffffff, ${activeTile.c2})`,
                boxShadow: `0 0 8px ${activeTile.c2}`,
              }}
            />
          </div>
        </div>
      </div>
    </div>
  );
};
