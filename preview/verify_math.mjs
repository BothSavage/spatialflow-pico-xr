import test from "node:test";
import assert from "node:assert/strict";
import {
  SpatialLayoutEngine,
  SpatialAgentController,
  PRESETS,
  SLOTS,
} from "./spatial_engine.mjs";

const engine = new SpatialLayoutEngine();

test("cylindrical arc positions panels in front of user and facing head", () => {
  const panels = SpatialLayoutEngine.defaultPanels().slice(0, 3);
  const arranged = engine.arrangeCylindricalArc(panels, 1.8);

  assert.equal(arranged.length, 3);
  for (const panel of arranged) {
    assert.ok(panel.position.z < 0, `Expected ${panel.id} in front of user (z < 0), got ${panel.position.z}`);
    assert.ok(Math.abs(panel.distanceMeters - 1.8) < 0.2, `Expected radius ~1.8m, got ${panel.distanceMeters}`);
    assert.ok(
      Math.abs(panel.rotation.yawDeg - -panel.azimuthDeg) < 1e-4,
      `Expected yaw=${-panel.azimuthDeg}, got ${panel.rotation.yawDeg}`
    );
  }
});

test("comfort zone clamping enforces FOV azimuth, elevation, and distance bounds", () => {
  const extremePanel = {
    id: "extreme",
    type: "AI_TUTOR",
    title: "Live AI Tutor",
    widthMeters: 0.72,
    heightMeters: 0.56,
    position: { x: 4.0, y: 5.0, z: 2.0 },
    rotation: { pitchDeg: 0, yawDeg: 0, rollDeg: 0 },
    scale: 1.0,
  };

  const clamped = engine.clampToComfortZone(extremePanel);
  assert.ok(Math.abs(clamped.azimuthDeg) <= engine.comfortZone.maxAzimuthDeg + 1e-6);
  assert.ok(clamped.elevationDeg >= engine.comfortZone.minElevationDeg);
  assert.ok(clamped.elevationDeg <= engine.comfortZone.maxElevationDeg);
  assert.ok(clamped.distanceMeters >= engine.comfortZone.minDistanceMeters);
  assert.ok(clamped.distanceMeters <= engine.comfortZone.maxDistanceMeters);
  assert.ok(clamped.position.z < 0, "Clamped panel must remain in front of user");
});

test("collision avoidance separates overlapping panels on the same elevation band", () => {
  const pose = engine.poseFromCylindrical(0.0, 0.0, 1.75);
  const overlapping = [
    { id: "a", type: "DOCS_VIEWER", widthMeters: 0.74, heightMeters: 0.58, scale: 1.0, ...pose },
    { id: "b", type: "AI_TUTOR", widthMeters: 0.72, heightMeters: 0.56, scale: 1.0, ...pose },
  ];

  const resolved = engine.resolveCollisions(overlapping);
  const a = resolved.find((p) => p.id === "a");
  const b = resolved.find((p) => p.id === "b");
  const halfA = engine.panelAngularWidthDeg(a.widthMeters, a.distanceMeters) / 2.0;
  const halfB = engine.panelAngularWidthDeg(b.widthMeters, b.distanceMeters) / 2.0;
  const separation = Math.abs(b.azimuthDeg - a.azimuthDeg);

  assert.ok(separation >= halfA + halfB, `Expected separation >= ${halfA + halfB}, got ${separation}`);
});

test("focus mode brings target forward and recedes/dims peripheral panels", () => {
  const base = engine.applyPreset(SpatialLayoutEngine.defaultPanels(), PRESETS.CODING_WORKSPACE);
  const focused = engine.applyFocusMode(base, "panel-tutor");

  const tutor = focused.find((p) => p.id === "panel-tutor");
  const docs = focused.find((p) => p.id === "panel-docs");

  assert.equal(tutor.isFocused, true);
  assert.ok(Math.abs(tutor.distanceMeters - engine.comfortZone.focusDistanceMeters) < 1e-4);
  assert.equal(tutor.opacity, 1.0);

  assert.equal(docs.isFocused, false);
  assert.ok(docs.distanceMeters > tutor.distanceMeters);
  assert.ok(docs.opacity < 0.8);
});

test("preset interpolation produces smooth endpoints and midpoint", () => {
  const from = engine.applyPreset(SpatialLayoutEngine.defaultPanels(), PRESETS.CODING_WORKSPACE);
  const to = engine.applyPreset(SpatialLayoutEngine.defaultPanels(), PRESETS.BRAINSTORM_RING);

  const start = engine.interpolateLayouts(from, to, 0.0);
  const mid = engine.interpolateLayouts(from, to, 0.5);
  const end = engine.interpolateLayouts(from, to, 1.0);

  assert.ok(Math.abs(start[0].position.x - from[0].position.x) < 1e-6);
  assert.ok(Math.abs(end[0].position.x - to[0].position.x) < 1e-6);
  assert.ok(Math.abs(mid[0].position.x - (from[0].position.x + to[0].position.x) / 2.0) < 1e-6);
});

test("agent controller executes natural language spatial commands deterministically", () => {
  const controller = new SpatialAgentController(engine);

  const coding = controller.execute("arrange coding workspace");
  assert.equal(coding.intent.kind, "ApplyPreset");
  assert.equal(coding.intent.preset, PRESETS.CODING_WORKSPACE);

  const pinned = controller.execute("pin docs left");
  assert.equal(pinned.intent.kind, "PinPanel");
  assert.equal(pinned.intent.panelType, "DOCS_VIEWER");
  assert.equal(pinned.intent.slot, SLOTS.LEFT);
  const docs = pinned.panels.find((p) => p.type === "DOCS_VIEWER");
  assert.equal(docs.isPinned, true);
  assert.ok(docs.azimuthDeg < -15.0);

  const timer = controller.execute("start 25m focus");
  assert.equal(timer.intent.kind, "StartTimer");
  assert.equal(timer.timerRunning, true);
  assert.equal(timer.timerRemainingSeconds, 1500);

  const note = controller.execute("note: verify PICO 4 Ultra passthrough alignment");
  assert.equal(note.intent.kind, "AddVoiceNote");
  assert.equal(note.notes[0], "verify PICO 4 Ultra passthrough alignment");
});
