import test from 'node:test';
import assert from 'node:assert/strict';
import {
  computeWheelMetrics,
  computeWheelSlot,
  modWheel,
  projectOrbHorizontalBounds,
} from './wheelGeometry';

function computeExposedFraction(
  prevX: number,
  prevOuter: number,
  currX: number,
  currInner: number,
  currOuter: number
): number {
  const prevRightEdge = prevX + prevOuter;
  const currRightEdge = currX + currOuter;
  const currTotalW = currInner + currOuter;
  return (currRightEdge - prevRightEdge) / currTotalW;
}

test('computeWheelMetrics clears bottom pill and sizes cleanly across desktop, laptop, tablet, and mobile', () => {
  const viewports = [
    { name: 'Desktop 1440', w: 1440, h: 740, portrait: false, minOrb: 350, maxOrb: 424 },
    { name: 'Laptop 1280', w: 1280, h: 580, portrait: false, minOrb: 315, maxOrb: 390 },
    { name: 'Tablet Landscape 1024', w: 1024, h: 620, portrait: false, minOrb: 275, maxOrb: 344 },
    { name: 'Tablet Portrait 768', w: 768, h: 880, portrait: true, minOrb: 250, maxOrb: 324 },
    { name: 'Tablet Portrait 820', w: 820, h: 980, portrait: true, minOrb: 270, maxOrb: 324 },
    { name: 'Mobile Portrait 390', w: 390, h: 560, portrait: true, minOrb: 205, maxOrb: 252 },
  ];

  for (const vp of viewports) {
    const m = computeWheelMetrics(vp.w, vp.h, vp.portrait, 72);
    assert.ok(
      m.orbSize >= vp.minOrb && m.orbSize <= vp.maxOrb,
      `${vp.name}: expected orbSize in [${vp.minOrb}, ${vp.maxOrb}], got ${m.orbSize}`
    );
    const bottomEdge = vp.h / 2 + m.wheelOffsetY + m.orbSize / 2;
    assert.ok(
      bottomEdge <= vp.h - 66,
      `${vp.name}: orb bottom (${bottomEdge}) must clear bottom pill (${vp.h - 66})`
    );
  }
});

test('every wing pill (±1..±4) stays 83%..93% visible, shorter than center, tilted inward, with ZERO burying on desktop & tablet', () => {
  const cases = [
    { name: 'Desktop 1440', w: 1440, h: 740, portrait: false, maxSlotInView: 4 },
    { name: 'Laptop 1280', w: 1280, h: 640, portrait: false, maxSlotInView: 4 },
    { name: 'Tablet Landscape 1024', w: 1024, h: 620, portrait: false, maxSlotInView: 3 },
    { name: 'Tablet Portrait 768', w: 768, h: 880, portrait: true, maxSlotInView: 2 },
    { name: 'Tablet Portrait 820', w: 820, h: 980, portrait: true, maxSlotInView: 2 },
  ];

  for (const vp of cases) {
    const metrics = computeWheelMetrics(vp.w, vp.h, vp.portrait, 72);
    const slots = [0, 1, 2, 3, 4].map((offset) =>
      computeWheelSlot(4 + offset, 4, 0, 9, metrics, vp.w, vp.portrait)
    );
    const left1 = computeWheelSlot(3, 4, 0, 9, metrics, vp.w, vp.portrait);

    // Symmetry check
    assert.equal(Math.round(left1.x), -Math.round(slots[1].x));
    assert.equal(Math.round(left1.rotY), -Math.round(slots[1].rotY));

    // Dramatic inward 3D slant
    assert.ok(left1.rotY >= 38 && slots[1].rotY <= -38, `${vp.name}: slot ±1 must tilt inward >= 38°`);
    assert.ok(Math.abs(slots[4].rotY) >= 64 && Math.abs(slots[4].rotY) <= 70, `${vp.name}: slot ±4 tilt should be 64..70°`);

    // Even after perspective expansion of near edge, ±1 stays strictly shorter than center!
    const b1 = projectOrbHorizontalBounds(
      metrics.orbSize,
      slots[1].scale,
      Math.abs(slots[1].rotY),
      metrics.localPerspectivePx
    );
    assert.ok(
      b1.nearEdgeHeight < metrics.orbSize * 0.96,
      `${vp.name}: ±1 near-edge height (${b1.nearEdgeHeight.toFixed(1)}) must stay strictly shorter than center (${metrics.orbSize})`
    );

    // Check exact projected visibility for every adjacent pair (no hiding, no wide empty gap!)
    for (let k = 1; k <= 4; k++) {
      const prev = slots[k - 1];
      const curr = slots[k];
      const prevB = projectOrbHorizontalBounds(
        metrics.orbSize,
        prev.scale,
        Math.abs(prev.rotY),
        metrics.localPerspectivePx
      );
      const currB = projectOrbHorizontalBounds(
        metrics.orbSize,
        curr.scale,
        Math.abs(curr.rotY),
        metrics.localPerspectivePx
      );
      const exposed = computeExposedFraction(prev.x, prevB.outerHalf, curr.x, currB.innerHalf, currB.outerHalf);
      assert.ok(
        exposed >= 0.83 && exposed <= 0.93,
        `${vp.name} slot ${k}: expected 83%..93% exposed face (no burying & no wide gap), got ${(exposed * 100).toFixed(1)}%`
      );
    }

    // Outermost guaranteed in-view slot stays strictly inside viewport bounds
    const outerSlot = slots[vp.maxSlotInView];
    const outerBounds = projectOrbHorizontalBounds(
      metrics.orbSize,
      outerSlot.scale,
      Math.abs(outerSlot.rotY),
      metrics.localPerspectivePx
    );
    assert.ok(
      outerSlot.x + outerBounds.outerHalf <= vp.w * 0.5 + 2,
      `${vp.name}: slot ±${vp.maxSlotInView} outer edge (${(outerSlot.x + outerBounds.outerHalf).toFixed(1)}) must fit within half-width (${vp.w * 0.5})`
    );
  }
});

test('computeWheelSlot wraps cleanly across index 0 and totalItems - 1 boundary', () => {
  const metrics = computeWheelMetrics(1280, 700, false);
  const wrappedLeft = computeWheelSlot(8, 0, 0, 9, metrics, 1280, false);
  const directRight = computeWheelSlot(1, 0, 0, 9, metrics, 1280, false);
  assert.equal(modWheel(-1, 9), 8);
  assert.equal(Math.round(wrappedLeft.x), -Math.round(directRight.x));
  assert.equal(Math.round(wrappedLeft.rotY), -Math.round(directRight.rotY));
});
