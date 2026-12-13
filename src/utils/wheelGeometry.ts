export interface WheelStageMetrics {
  orbSize: number;
  labelZoneH: number;
  itemW: number;
  itemH: number;
  iconSize: number;
  perCardPx: number;
  localPerspectivePx: number;
  wheelOffsetY: number;
}

export interface WheelSlotTransform {
  x: number;
  y: number;
  z: number;
  scale: number;
  rotY: number;
  rotX: number;
  rotZ: number;
  opacity: number;
  zIndex: number;
  isCenter: boolean;
  absOffset: number;
}

export function clampWheel(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

export function modWheel(i: number, n: number): number {
  return ((i % n) + n) % n;
}

/**
 * Computes enlarged commanding hero orb dimensions & responsive stage metrics
 * shared across Home, S.OTT+, S.Music+, and Radio 360° wheels.
 */
export function computeWheelMetrics(
  stageW: number,
  stageH: number,
  portrait: boolean,
  reserveBottomPx = 38
): WheelStageMetrics {
  const rawOrbSize = portrait
    ? Math.round(clampWheel(Math.min(stageH * 0.70, stageW * 0.84), 232, 404))
    : Math.round(clampWheel(Math.min(stageH * 0.80, stageW * 0.42), 252, 480));

  const labelZoneH = Math.round(clampWheel(rawOrbSize * 0.16, 42, 70));
  const orbSize = Math.max(206, Math.min(rawOrbSize, Math.floor(stageH - labelZoneH - reserveBottomPx)));
  const itemW = orbSize;
  const itemH = orbSize + labelZoneH;
  const iconSize = Math.round(orbSize * 0.82);
  const perCardPx = Math.max(78, orbSize * 0.34);
  // Cinematic architectural perspective so flanking orbs slant cleanly without harsh lens distortion
  const localPerspectivePx = Math.round(orbSize * 1.75);
  const wheelOffsetY = stageH < 360 ? -2 : stageH < 560 ? 2 : 6;

  return {
    orbSize,
    labelZoneH,
    itemW,
    itemH,
    iconSize,
    perCardPx,
    localPerspectivePx,
    wheelOffsetY,
  };
}

/**
 * Computes sleek, tightly layered 3D CoverFlow slot transforms:
 * - Center orb (u === 0) faces completely straight at full scale (1.0).
 * - Flanking left/right orbs cascade smoothly in scale (1.0 -> 0.84 -> 0.71 -> 0.60 -> 0.50 on desktop)
 *   with a classy, readable 3D slant (24° -> 34° -> 42° -> 48°) so every orb's logo & title remain
 *   clearly visible from the front—never squashed edge-on and never separated by awkward empty gaps.
 */
export function computeWheelSlot(
  index: number,
  renderPos: number,
  renderVel: number,
  totalItems: number,
  metrics: WheelStageMetrics,
  stageW: number,
  portrait: boolean
): WheelSlotTransform {
  const { orbSize } = metrics;
  let u = index - renderPos;
  if (totalItems > 1) {
    u -= totalItems * Math.round(u / totalItems);
  }
  const a = Math.abs(u);
  const sign = u < 0 ? -1 : 1;

  // Lush, gentle progressive step-down from center so side orbs stay bold & recognizable
  const s0 = 1.0;
  const s1 = portrait ? 0.78 : 0.84;
  const s2 = portrait ? 0.62 : 0.71;
  const s3 = portrait ? 0.50 : 0.60;
  const s4 = portrait ? 0.40 : 0.50;

  const baseScale =
    a <= 1
      ? s0 + (s1 - s0) * a
      : a <= 2
      ? s1 + (s2 - s1) * (a - 1)
      : a <= 3
      ? s2 + (s3 - s2) * (a - 2)
      : Math.max(0.32, s3 + (s4 - s3) * clampWheel(a - 3, 0, 1.4));

  const velSquash = 1 - Math.min(Math.abs(renderVel) * 0.006, 0.03);
  const scale = baseScale * velSquash;

  // Tight, cohesive cascading steps — zero empty gaps between adjacent orbs!
  const rawD1 = orbSize * (portrait ? 0.46 : 0.60);
  const rawD2 = orbSize * (portrait ? 0.32 : 0.42);
  const rawD3 = orbSize * (portrait ? 0.24 : 0.33);
  const rawD4 = orbSize * (portrait ? 0.18 : 0.26);

  const naturalMaxX = rawD1 + rawD2 + rawD3 + rawD4;
  const edgePad = Math.max(10, Math.round(stageW * 0.012));
  const outerProjHalf4 = 0.5 * orbSize * s4 * 0.68;
  const screenHalfBudget = Math.max(orbSize * 0.72, stageW * 0.5 - edgePad - outerProjHalf4);
  const fitRatio = Math.min(1, screenHalfBudget / Math.max(1, naturalMaxX));

  const d1 = rawD1 * fitRatio;
  const d2 = rawD2 * fitRatio;
  const d3 = rawD3 * fitRatio;
  const d4 = rawD4 * fitRatio;

  const xL =
    a <= 1
      ? d1 * a
      : a <= 2
      ? d1 + d2 * (a - 1)
      : a <= 3
      ? d1 + d2 + d3 * (a - 2)
      : d1 + d2 + d3 + d4 * clampWheel(a - 3, 0, 1.4);

  const lean = clampWheel(-renderVel * 2.0, -6, 6);
  // Sleek, readable 3D slant (0° -> 24° -> 34° -> 42° -> 48°): angled clearly in 3D yet 100% readable
  const turnDeg =
    a <= 1
      ? 24 * Math.pow(a, 0.85)
      : a <= 2
      ? 24 + 10 * (a - 1)
      : a <= 3
      ? 34 + 8 * (a - 2)
      : Math.min(48, 42 + 6 * (a - 3));

  const rotY = a < 0.001 ? 0 : -sign * turnDeg + lean * Math.min(1, a);
  const rotX = a < 0.001 ? 0 : 1.2 + Math.min(2.0, a * 0.5);
  const rotZ = 0;
  const arcLiftY = 0;
  const depthZ = a < 0.001 ? 0 : -Math.round(Math.min(120, a * 26));

  const baseAlpha = a < 1 ? 1 - 0.03 * a : Math.max(0.76, 0.97 - 0.06 * (a - 1));
  const portraitFade = portrait && a > 2.2 ? clampWheel((3.0 - a) / 0.8, 0, 1) : 1;
  const wrapFade = totalItems > 1 ? clampWheel((totalItems / 2 - a + 0.35) / 0.55, 0, 1) : 1;
  const outerFade = a > 3.85 ? clampWheel((4.6 - a) / 0.75, 0, 1) : 1;
  const opacity = clampWheel(baseAlpha * wrapFade * portraitFade * outerFade, 0, 1);

  const zIndex = Math.round(200 - a * 30);
  const activeRoundedIdx = totalItems > 0 ? modWheel(Math.round(renderPos), totalItems) : 0;
  const isCenter = index === activeRoundedIdx && a < 0.35;

  return {
    x: sign * xL,
    y: arcLiftY,
    z: depthZ,
    scale,
    rotY,
    rotX,
    rotZ,
    opacity,
    zIndex,
    isCenter,
    absOffset: a,
  };
}
