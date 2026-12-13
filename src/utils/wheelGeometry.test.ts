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

test('computeWheelMetrics maximizes center pill to kiss top watch and bottom name pill across desktop, laptop, tablet, and mobile', () => {
  const viewports = [
    { name: 'Desktop 1440', w: 1440, h: 755, portrait: false, reserve: 48, minOrb: 650, maxOrb: 710, maxBottomGap: 22 },
    { name: 'Laptop 1280', w: 1280, h: 590, portrait: false, reserve: 48, minOrb: 510, maxOrb: 545, maxBottomGap: 22 },
    { name: 'Tablet Landscape 1024', w: 1024, h: 620, portrait: false, reserve: 48, minOrb: 490, maxOrb: 540, maxBottomGap: 48 },
    { name: 'Tablet Portrait 768', w: 768, h: 820, portrait: true, reserve: 44, minOrb: 420, maxOrb: 470, maxBottomGap: 200 },
    { name: 'Mobile Portrait 390', w: 390, h: 560, portrait: true, reserve: 44, minOrb: 240, maxOrb: 270, maxBottomGap: 170 },
  ];

  for (const vp of viewports) {
    const m = computeWheelMetrics(vp.w, vp.h, vp.portrait, vp.reserve);
    assert.ok(
      m.orbSize >= vp.minOrb && m.orbSize <= vp.maxOrb,
      `${vp.name}: expected orbSize in [${vp.minOrb}, ${vp.maxOrb}], got ${m.orbSize}`
    );
    const topEdge = vp.h / 2 + m.wheelOffsetY - m.orbSize / 2;
    const bottomEdge = vp.h / 2 + m.wheelOffsetY + m.orbSize / 2;
    const pillTop = vp.h - (vp.portrait ? 38 : 42);
    assert.ok(topEdge >= 4, `${vp.name}: orb top (${topEdge}) must not clip above stage`);
    assert.ok(
      bottomEdge <= pillTop + 2,
      `${vp.name}: orb bottom (${bottomEdge}) must clear bottom pill top (${pillTop})`
    );
    const gapAbovePill = pillTop - bottomEdge;
    assert.ok(
      gapAbovePill <= vp.maxBottomGap,
      `${vp.name}: gapAbovePill (${gapAbovePill.toFixed(1)}px) should stay tight (<= ${vp.maxBottomGap}px)`
    );
  }
});

test('wing pills (±1..±4) have dramatic inward 3D trapezoid tilt, descending height staircase, and non-burying shoulder queue', () => {
  const cases = [
    { name: 'Desktop 1440', w: 1440, h: 755, portrait: false, maxSlotInView: 4 },
    { name: 'Laptop 1280', w: 1280, h: 590, portrait: false, maxSlotInView: 4 },
    { name: 'Tablet Landscape 1024', w: 1024, h: 620, portrait: false, maxSlotInView: 3 },
    { name: 'Tablet Portrait 768', w: 768, h: 820, portrait: true, maxSlotInView: 2 },
  ];

  for (const vp of cases) {
    const metrics = computeWheelMetrics(vp.w, vp.h, vp.portrait, vp.portrait ? 44 : 48);
    const slots = [0, 1, 2, 3, 4].map((offset) =>
      computeWheelSlot(4 + offset, 4, 0, 9, metrics, vp.w, vp.portrait)
    );
    const left1 = computeWheelSlot(3, 4, 0, 9, metrics, vp.w, vp.portrait);

    // Exact left-right symmetry
    assert.equal(Math.round(left1.x), -Math.round(slots[1].x));
    assert.equal(Math.round(left1.rotY), -Math.round(slots[1].rotY));

    // Dramatic inward 3D tilt (left +rotY facing right toward center, right -rotY facing left toward center)
    assert.ok(left1.rotY >= 45 && slots[1].rotY <= -45, `${vp.name}: slot ±1 must tilt sharply inward >= 45°`);
    assert.ok(Math.abs(slots[4].rotY) >= 66 && Math.abs(slots[4].rotY) <= 72, `${vp.name}: slot ±4 tilt should be 66..72°`);
    assert.ok(
      metrics.localPerspectivePx <= metrics.orbSize * 1.75,
      `${vp.name}: perspective must stay architectural (<= 1.75x orbSize) so 3D slant is unmistakable`
    );

    // Strictly descending outer-edge heights & unmistakable trapezoid taper (outer taller than inner)
    let prevH = metrics.orbSize;
    for (let k = 1; k <= 4; k++) {
      const b = projectOrbHorizontalBounds(
        metrics.orbSize,
        slots[k].scale,
        Math.abs(slots[k].rotY),
        metrics.localPerspectivePx
      );
      assert.ok(
        b.nearEdgeHeight < prevH * 0.92,
        `${vp.name} slot ±${k}: projected height (${b.nearEdgeHeight.toFixed(1)}) must step down cleanly below ${prevH.toFixed(1)}`
      );
      assert.ok(
        b.nearEdgeHeight / b.farEdgeHeight >= 1.22,
        `${vp.name} slot ±${k}: 3D trapezoid taper ratio must be >= 1.22 so inward tilt is unmistakably visible`
      );
      prevH = b.nearEdgeHeight;
    }

    // Non-burying shoulder queue: every wing exposes 45%..78% of its tilted face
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
        exposed >= 0.44 && exposed <= 0.78,
        `${vp.name} slot ±${k}: expected 44%..78% exposed shoulder-queue face, got ${(exposed * 100).toFixed(1)}%`
      );
    }

    // Outermost guaranteed in-view slot fits cleanly inside viewport
    const outerSlot = slots[vp.maxSlotInView];
    const outerBounds = projectOrbHorizontalBounds(
      metrics.orbSize,
      outerSlot.scale,
      Math.abs(outerSlot.rotY),
      metrics.localPerspectivePx
    );
    assert.ok(
      outerSlot.x + outerBounds.outerHalf <= vp.w * 0.5 + 8,
      `${vp.name}: slot ±${vp.maxSlotInView} outer edge (${(outerSlot.x + outerBounds.outerHalf).toFixed(1)}) should fit viewport half-width (${vp.w * 0.5})`
    );
  }
});

test('computeWheelSlot wraps cleanly across index 0 and totalItems - 1 boundary', () => {
  const metrics = computeWheelMetrics(1280, 590, false, 48);
  const wrappedLeft = computeWheelSlot(8, 0, 0, 9, metrics, 1280, false);
  const directRight = computeWheelSlot(1, 0, 0, 9, metrics, 1280, false);
  assert.equal(modWheel(-1, 9), 8);
  assert.equal(Math.round(wrappedLeft.x), -Math.round(directRight.x));
  assert.equal(Math.round(wrappedLeft.rotY), -Math.round(directRight.rotY));
});
