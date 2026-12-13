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
  /** Projected half-width from orb center toward the screen center (receded inner edge for inward tilt) */
  innerHalf: number;
  /** Projected half-width from orb center toward the outer screen edge (closer outer edge for inward tilt) */
  outerHalf: number;
  /** Total visible horizontal width on screen after 3D Y-rotation + perspective */
  totalWidth: number;
  /** Projected vertical height of the taller outer edge after 3D perspective */
  nearEdgeHeight: number;
  /** Projected vertical height of the shorter receded inner edge after 3D perspective */
  farEdgeHeight: number;
}

export function clampWheel(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

export function modWheel(i: number, n: number): number {
  return ((i % n) + n) % n;
}

// Commanding hero center orb with bold, strictly descending 3D height staircase across ±1 -> ±4
const WING_SCALES = [1.0, 0.72, 0.58, 0.47, 0.38] as const;

// Unmistakable dramatic inward 3D CoverFlow tilt angles (deg):
// Left wing tilts +rotY (facing right toward center's left shoulder),
// Right wing tilts -rotY (facing left toward center's right shoulder).
const WING_TILT_DEGS = [0, 48, 58, 65, 70] as const;

// Tight architectural 3D perspective (1.65x orbSize) so every tilted pill shows crisp
// 3D trapezoid foreshortening (shorter inner edge tucked toward shoulder, taller outer edge)
// rather than looking flat/straight.
const PERSPECTIVE_RATIO = 1.65;

/**
 * Exact 3D perspective projection of an orb tilted INWARD by `turnDeg` around Y
 * (`rotY = -sign * turnDeg`):
 * - The INNER edge (facing center's shoulder) recedes into -Z (`farFactor`), appearing narrower & shorter.
 * - The OUTER edge (toward the viewport border) leans forward into +Z (`nearFactor`), appearing taller.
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
  const innerHalf = dx * farFactor;
  const outerHalf = dx * nearFactor;
  return {
    innerHalf,
    outerHalf,
    totalWidth: innerHalf + outerHalf,
    nearEdgeHeight: orbSize * scale * nearFactor,
    farEdgeHeight: orbSize * scale * farFactor,
  };
}

/**
 * Computes the adaptive shoulder-queue center positions for slots 0..4 so:
 * 1. The Center Pill NEVER has to shrink just to squeeze outer pills on screen.
 * 2. Every wing pill (±1..±4) stands snugly behind the shoulder of the pill ahead of it,
 *    always exposing 45%..76% of its tilted 3D face (never buried, never separated by hollow gaps).
 * 3. All visible pills fill the viewport edge-to-edge cleanly across Desktop, Laptop, Tablet & Mobile.
 */
function computeWingQueueSteps(
  orbSize: number,
  localPerspectivePx: number,
  stageW: number,
  portrait: boolean
): { steps: number[]; exposedFrac: number } {
  const bounds = WING_SCALES.map((s, idx) =>
    projectOrbHorizontalBounds(orbSize, s, WING_TILT_DEGS[idx], localPerspectivePx)
  );

  const fitSlots = portrait ? (stageW >= 580 ? 2 : 1) : stageW >= 1160 ? 4 : 3;
  const edgePad = Math.max(6, Math.round(stageW * 0.006));
  const halfStage = Math.max(120, stageW * 0.5 - edgePad);
  const availableWingW = Math.max(orbSize * 0.22, halfStage - orbSize * 0.5);

  let fitWidthSum = 0;
  for (let k = 1; k <= fitSlots; k++) {
    fitWidthSum += bounds[k].totalWidth;
  }

  const idealExposed = fitWidthSum > 0 ? availableWingW / fitWidthSum : 0.6;
  const exposedFrac = clampWheel(idealExposed, 0.45, 0.76);

  const xPos: number[] = [0];
  const steps: number[] = [0];
  let prevOuterEdge = orbSize * 0.5;

  for (let k = 1; k < WING_SCALES.length; k++) {
    const currOuterEdge = prevOuterEdge + exposedFrac * bounds[k].totalWidth;
    const xk = currOuterEdge - bounds[k].outerHalf;
    steps.push(Math.max(orbSize * 0.08, xk - xPos[k - 1]));
    xPos.push(xPos[k - 1] + steps[k]);
    prevOuterEdge = xPos[k] + bounds[k].outerHalf;
  }

  return { steps, exposedFrac };
}

/**
 * Computes responsive hero orb dimensions & stage metrics shared across
 * Home, S.OTT+, S.Music+, and Radio 360° wheels.
 *
 * Vertical-first hero sizing:
 * - Expands the Center Pill to ~97% of the available height between the top Watch bar
 *   and the bottom name pill (e.g. `YT TV`) so it visually kisses both with zero wasted air!
 * - Only caps horizontally on narrower tablet/phone aspect ratios so flanking tilted pills
 *   always remain cleanly visible on both sides.
 */
export function computeWheelMetrics(
  stageW: number,
  stageH: number,
  portrait: boolean,
  reserveBottomPx = 48
): WheelStageMetrics {
  const bottomSafePx = Math.max(44, reserveBottomPx);
  const topSafePx = portrait ? 6 : 4;
  const maxOrbH = Math.max(184, Math.floor(stageH - bottomSafePx - topSafePx));

  const widthCap = portrait
    ? stageW >= 580
      ? Math.round(stageW * 0.58)
      : Math.round(stageW * 0.66)
    : Math.round(stageW * 0.50);

  const rawOrbSize = Math.min(Math.round(maxOrbH * 0.975), widthCap);
  const labelZoneH = 0;
  const orbSize = Math.max(180, Math.min(rawOrbSize, maxOrbH));
  const itemW = orbSize;
  const itemH = orbSize;
  const iconSize = Math.round(orbSize * 0.8);
  const perCardPx = Math.max(88, orbSize * 0.36);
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
 * Exact 3D CoverFlow Shoulder-Queue slot transform:
 * - Center pill faces dead straight and fills the full vertical stage between top Watch & bottom pill.
 * - Left & right wing pills (±1..±4) tilt sharply INWARD toward the shoulder of the pill ahead of them.
 * - Every tilted pill stays 45%..76% exposed with strictly descending 3D visual height.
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
  const { orbSize, localPerspectivePx } = metrics;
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
      : Math.max(0.32, s3 + (s4 - s3) * clampWheel(a - 3, 0, 1.4));

  const velSquash = 1 - Math.min(Math.abs(renderVel) * 0.006, 0.03);
  const scale = baseScale * velSquash;

  const { steps } = computeWingQueueSteps(orbSize, localPerspectivePx, stageW, portrait);
  const d1 = steps[1];
  const d2 = steps[2];
  const d3 = steps[3];
  const d4 = steps[4];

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
      ? t0 + (t1 - t0) * Math.pow(a, 0.82)
      : a <= 2
      ? t1 + (t2 - t1) * (a - 1)
      : a <= 3
      ? t2 + (t3 - t2) * (a - 2)
      : Math.min(72, t3 + (t4 - t3) * (a - 3));

  // Inward CoverFlow rotation: left wing (sign=-1) -> +rotY (turns right toward center);
  // right wing (sign=+1) -> -rotY (turns left toward center).
  const rotY = a < 0.001 ? 0 : -sign * turnDeg + lean * Math.min(1, a);
  const rotX = a < 0.001 ? 0 : 1.2 + Math.min(2.0, a * 0.5);
  const rotZ = 0;
  const arcLiftY = 0;
  const depthZ = a < 0.001 ? 0 : -Math.round(Math.min(150, a * 34));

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
