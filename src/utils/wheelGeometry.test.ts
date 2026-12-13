import test from 'node:test';
import assert from 'node:assert/strict';
import { computeWheelMetrics, computeWheelSlot, modWheel } from './wheelGeometry';

test('computeWheelMetrics produces enlarged hero orb within stage bounds on desktop and mobile', () => {
  const desktop = computeWheelMetrics(1440, 740, false);
  assert.ok(desktop.orbSize >= 320 && desktop.orbSize <= 520, `Expected enlarged desktop orb, got ${desktop.orbSize}`);
  assert.ok(desktop.orbSize + desktop.labelZoneH <= 740, 'Hero orb + label must fit inside stage height');

  const mobile = computeWheelMetrics(390, 620, true);
  assert.ok(mobile.orbSize >= 230 && mobile.orbSize <= 380, `Expected enlarged mobile orb, got ${mobile.orbSize}`);
  assert.ok(mobile.orbSize + mobile.labelZoneH <= 620, 'Mobile orb + label must fit inside stage height');
});

test('computeWheelSlot keeps center orb straight and slants flanking orbs sharply with progressive shrinkage', () => {
  const stageW = 1440;
  const metrics = computeWheelMetrics(stageW, 740, false);

  const center = computeWheelSlot(4, 4, 0, 9, metrics, stageW, false);
  const left1 = computeWheelSlot(3, 4, 0, 9, metrics, stageW, false);
  const right1 = computeWheelSlot(5, 4, 0, 9, metrics, stageW, false);
  const right2 = computeWheelSlot(6, 4, 0, 9, metrics, stageW, false);
  const right3 = computeWheelSlot(7, 4, 0, 9, metrics, stageW, false);

  // Center faces completely straight at full scale
  assert.equal(center.isCenter, true);
  assert.equal(center.rotY, 0);
  assert.equal(center.rotX, 0);
  assert.equal(center.rotZ, 0);
  assert.equal(center.scale, 1);
  assert.equal(center.z, 0);

  // Flanking left/right slant cleanly in 3D (20°..52° readable range), stay lushly sized, and tuck tightly with zero empty gap
  assert.equal(left1.isCenter, false);
  assert.equal(right1.isCenter, false);
  assert.ok(Math.abs(left1.rotY) >= 20 && Math.abs(left1.rotY) <= 32, `Expected readable slot-1 3D slant 20..32 deg, got ${left1.rotY}`);
  assert.ok(Math.abs(right3.rotY) <= 52, `Expected outer 3D slant <= 52 deg so logo stays readable, got ${right3.rotY}`);
  assert.ok(right1.scale >= 0.80 && right1.scale < 1.0, `Expected lush slot-1 scale >= 0.80, got ${right1.scale}`);
  assert.ok(right1.x < metrics.orbSize * 0.72, `Expected tight gap-free overlap on slot 1, got x=${right1.x} vs orbSize=${metrics.orbSize}`);
  assert.equal(Math.round(left1.rotY), -Math.round(right1.rotY));
  assert.equal(Math.round(left1.x), -Math.round(right1.x));
  assert.ok(left1.z < 0 && right1.z < 0, 'Flanking orbs must recede in Z depth');

  // Progressive scale shrinkage & depth ordering
  assert.ok(center.scale > right1.scale && right1.scale > right2.scale && right2.scale > right3.scale);
  assert.ok(center.zIndex > right1.zIndex && right1.zIndex > right2.zIndex && right2.zIndex > right3.zIndex);
});

test('computeWheelSlot wraps cleanly across index 0 and totalItems - 1 boundary', () => {
  const metrics = computeWheelMetrics(1280, 700, false);
  const wrappedLeft = computeWheelSlot(8, 0, 0, 9, metrics, 1280, false);
  const directRight = computeWheelSlot(1, 0, 0, 9, metrics, 1280, false);
  assert.equal(modWheel(-1, 9), 8);
  assert.equal(Math.round(wrappedLeft.x), -Math.round(directRight.x));
  assert.equal(Math.round(wrappedLeft.rotY), -Math.round(directRight.rotY));
});
