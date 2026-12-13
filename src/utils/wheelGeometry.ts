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

export interface ProjectedOrbBounds {
  /** Projected half-width from orb center toward the screen center (closer edge in perspective) */
  innerHalf: number;
  /** Projected half-width from orb center toward the outer screen edge (receded edge in perspective) */
  outerHalf: number;
  /** Total visible horizontal width on screen after 3D Y-rotation + perspective */
  totalWidth: number;
  /** Projected vertical height of the closer inner edge after 3D perspective */
  nearEdgeHeight: number;
}

export function clampWheel(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

export function modWheel(i: number, n: number): number {
  return ((i % n) + n) % n;
}

// Smooth, bold vertical height staircase across slots 0 -> ±1 -> ±2 -> ±3 -> ±4
// Calibrated with PERSPECTIVE_RATIO = 2.6 so ±1's near edge projects strictly shorter (~91%) than Center!
const WING_SCALES = [1.0, 0.82, 0.73, 0.65, 0.58] as const;

// Dramatic inward 3D CoverFlow tilt angles (deg) so every pill stays tall vertically
// while foreshortening horizontally so ALL adjacent pills remain clearly visible side-by-side.
const WING_TILT_DEGS = [0, 42, 54, 62, 67] as const;

// Snug rim-kiss fractions per slot: zero empty gap beside center AND ~86–90% visible face on EVERY wing pill!
const WING_TUCK_FRACS = [0, 0.16, 0.11, 0.1, 0.09] as const;
const PERSPECTIVE_RATIO = 2.6;

/**
 * Exact 3D perspective projection of an orb rotated inward by `turnDeg` around Y.
 */
export function projectOrbHorizontalBounds(
  orbSize: number,
  scale: number,
  turnDeg: number,
  perspectivePx: number
): ProjectedOrbBounds {
  const radius = 0.5 * orbSize * scale;
  const rad = (turnDeg * Math.PI) / 180;
  const dx = radius * Math.cos(rad);
  const dz = radius * Math.sin(rad);
  const nearFactor = perspectivePx / Math.max(1, perspectivePx - dz);
  const farFactor = perspectivePx / Math.max(1, perspectivePx + dz);
  const innerHalf = dx * nearFactor;
  const outerHalf = dx * farFactor;
  return {
    innerHalf,
    outerHalf,
    totalWidth: innerHalf + outerHalf,
    nearEdgeHeight: orbSize * scale * nearFactor,
  };
}

/**
 * Precomputed normalized center-to-center step factors (in multiples of `orbSize`)
 * derived directly from exact 3D perspective bounds so NO pill ever hides behind its neighbor
 * and NO ugly empty gaps open between pills on any viewport.
 */
function buildNormalizedWingLayout() {
  const bounds = WING_SCALES.map((s, idx) =>
    projectOrbHorizontalBounds(1, s, WING_TILT_DEGS[idx], PERSPECTIVE_RATIO)
  );
  const steps: number[] = [0];
  const xPos: number[] = [0];
  for (let k = 1; k < WING_SCALES.length; k++) {
    const tuck = WING_TUCK_FRACS[k] ?? 0.1;
    const step =
      bounds[k - 1].outerHalf + bounds[k].innerHalf - tuck * bounds[k].totalWidth;
    steps.push(step);
    xPos.push(xPos[k - 1] + step);
  }
  const outerEdgeSpan = xPos.map((x, idx) => x + bounds[idx].outerHalf);
  return { bounds, steps, xPos, outerEdgeSpan };
}

const WING_LAYOUT = buildNormalizedWingLayout();

/**
 * Computes responsive hero orb dimensions & stage metrics shared across
 * Home, S.OTT+, S.Music+, and Radio 360° wheels.
 *
 * Sizes the center orb directly from the exact 3D projected span of the visible wing chain:
 * - Desktop / Laptop (>= 1160px): fits all 9 tilted pills (-4..0..+4) cleanly edge-to-edge
 * - Tablet Landscape (640..1159px, !portrait): fits 7 bold pills (-3..0..+3) edge-to-edge with ±4 framing
 * - Tablet Portrait (>= 580px, portrait): fits 5 bold pills (-2..0..+2) edge-to-edge with ±3 framing
 * - Mobile Portrait (< 580px, portrait): bold hero + crisp tilted ±1 flanks
 */
export function computeWheelMetrics(
  stageW: number,
  stageH: number,
  portrait: boolean,
  reserveBottomPx = 68
): WheelStageMetrics {
  const bottomSafePx = Math.max(66, reserveBottomPx);
  const topSafePx = 16;
  const maxOrbH = Math.max(176, Math.floor(stageH - bottomSafePx - topSafePx));
  const edgePad = Math.max(8, Math.round(stageW * 0.008));
  const halfStage = Math.max(120, stageW * 0.5 - edgePad);

  let widthFittedOrb: number;
  if (portrait) {
    if (stageW >= 580) {
      // Tablet portrait (e.g. 768x1024, 820x1180): fit -2..0..+2 completely without crowding!
      const span2 = WING_LAYOUT.outerEdgeSpan[2];
      widthFittedOrb = Math.round(clampWheel(halfStage / span2, 200, 324));
    } else {
      // Phone portrait (e.g. 390x844): bold commanding hero + clearly visible tilted ±1 flanks
      widthFittedOrb = Math.round(clampWheel(stageW * 0.57, 198, 252));
    }
  } else if (stageW >= 1160) {
    // Desktop & Laptop: fit all 9 tilted pills (-4..0..+4) edge-to-edge with ~88% visibility on each!
    const span4 = WING_LAYOUT.outerEdgeSpan[4];
    widthFittedOrb = Math.round(clampWheel(halfStage / span4, 270, 424));
  } else {
    // Tablet Landscape (e.g. 768..1159px): fit 7 bold tilted pills (-3..0..+3) cleanly without cramming!
    const span3 = WING_LAYOUT.outerEdgeSpan[3];
    widthFittedOrb = Math.round(clampWheel(halfStage / span3, 220, 344));
  }

  const rawOrbSize = Math.min(Math.round(maxOrbH * 0.92), widthFittedOrb);
  const labelZoneH = 0;
  const orbSize = Math.max(172, Math.min(rawOrbSize, maxOrbH));
  const itemW = orbSize;
  const itemH = orbSize;
  const iconSize = Math.round(orbSize * 0.8);
  const perCardPx = Math.max(82, orbSize * 0.42);
  const localPerspectivePx = Math.round(orbSize * PERSPECTIVE_RATIO);
  const wheelOffsetY = -Math.round((bottomSafePx - topSafePx) / 2);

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
 * Exact 3D CoverFlow wing slot transform:
 * - Zero buried pills: every tilted pill (±1..±4) exposes 84–91% of its projected face!
 * - Zero ugly gaps: snug rim kiss keeps every adjacent orb connected without hollow gaps!
 * - Strictly descending visual height: center > ±1 > ±2 > ±3 > ±4 even after 3D perspective!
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

  const [s0, s1, s2, s3, s4] = WING_SCALES;
  const baseScale =
    a <= 1
      ? s0 + (s1 - s0) * a
      : a <= 2
      ? s1 + (s2 - s1) * (a - 1)
      : a <= 3
      ? s2 + (s3 - s2) * (a - 2)
      : Math.max(0.5, s3 + (s4 - s3) * clampWheel(a - 3, 0, 1.4));

  const velSquash = 1 - Math.min(Math.abs(renderVel) * 0.006, 0.03);
  const scale = baseScale * velSquash;

  const d1 = orbSize * WING_LAYOUT.steps[1];
  const d2 = orbSize * WING_LAYOUT.steps[2];
  const d3 = orbSize * WING_LAYOUT.steps[3];
  const d4 = orbSize * WING_LAYOUT.steps[4];

  const xL =
    a <= 1
      ? d1 * a
      : a <= 2
      ? d1 + d2 * (a - 1)
      : a <= 3
      ? d1 + d2 + d3 * (a - 2)
      : d1 + d2 + d3 + d4 * clampWheel(a - 3, 0, 1.4);

  const lean = clampWheel(-renderVel * 2.0, -6, 6);
  const [t0, t1, t2, t3, t4] = WING_TILT_DEGS;
  const turnDeg =
    a <= 1
      ? t0 + (t1 - t0) * Math.pow(a, 0.85)
      : a <= 2
      ? t1 + (t2 - t1) * (a - 1)
      : a <= 3
      ? t2 + (t3 - t2) * (a - 2)
      : Math.min(69, t3 + (t4 - t3) * (a - 3));

  const rotY = a < 0.001 ? 0 : -sign * turnDeg + lean * Math.min(1, a);
  const rotX = a < 0.001 ? 0 : 1.0 + Math.min(1.8, a * 0.45);
  const rotZ = 0;
  const arcLiftY = 0;
  const depthZ = a < 0.001 ? 0 : -Math.round(Math.min(130, a * 28));

  const baseAlpha = a < 1 ? 1 - 0.02 * a : Math.max(0.84, 0.98 - 0.04 * (a - 1));
  const isPhonePortrait = portrait && stageW < 580;
  const isTabletPortrait = portrait && stageW >= 580;
  const edgeFade = isPhonePortrait
    ? a > 1.85
      ? clampWheel((2.6 - a) / 0.75, 0, 1)
      : 1
    : isTabletPortrait
    ? a > 2.65
      ? clampWheel((3.45 - a) / 0.8, 0, 1)
      : 1
    : a > 3.95
    ? clampWheel((4.6 - a) / 0.65, 0, 1)
    : 1;
  const wrapFade = totalItems > 1 ? clampWheel((totalItems / 2 - a + 0.35) / 0.55, 0, 1) : 1;
  const opacity = clampWheel(baseAlpha * wrapFade * edgeFade, 0, 1);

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
