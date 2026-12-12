/**
 * SpatialFlow 3D Spatial Layout Engine & Agent Controller (JS/ESM mirror of Kotlin)
 * Mirrors:
 *   - app/src/main/java/com/spatialflow/spatial/SpatialLayoutEngine.kt
 *   - app/src/main/java/com/spatialflow/agent/SpatialAgentController.kt
 *
 * Right-Handed OpenXR / PICO Spatial coordinates (meters):
 *   +X = Right, +Y = Up, -Z = Forward.
 */

export const DEFAULT_COMFORT_ZONE = Object.freeze({
  eyeHeightMeters: 1.55,
  minDistanceMeters: 1.15,
  maxDistanceMeters: 2.8,
  defaultRadiusMeters: 1.75,
  focusDistanceMeters: 1.25,
  maxAzimuthDeg: 58.0,
  minElevationDeg: -18.0,
  maxElevationDeg: 16.0,
  minAngularGapDeg: 5.0,
});

export const PANEL_TYPES = Object.freeze({
  DOCS_VIEWER: { type: "DOCS_VIEWER", defaultTitle: "Spatial Docs", widthMeters: 0.74, heightMeters: 0.58 },
  CONCEPT_GRAPH: { type: "CONCEPT_GRAPH", defaultTitle: "3D Concept Graph", widthMeters: 0.86, heightMeters: 0.62 },
  AI_TUTOR: { type: "AI_TUTOR", defaultTitle: "Live AI Tutor", widthMeters: 0.72, heightMeters: 0.56 },
  SPATIAL_TIMER: { type: "SPATIAL_TIMER", defaultTitle: "Spatial Focus Timer", widthMeters: 0.44, heightMeters: 0.30 },
  VOICE_NOTES: { type: "VOICE_NOTES", defaultTitle: "Voice Notes", widthMeters: 0.58, heightMeters: 0.46 },
});

export const PRESETS = Object.freeze({
  CODING_WORKSPACE: "CODING_WORKSPACE",
  DEEP_FOCUS: "DEEP_FOCUS",
  STUDY_ARC: "STUDY_ARC",
  BRAINSTORM_RING: "BRAINSTORM_RING",
});

export const SLOTS = Object.freeze({
  LEFT: { name: "LEFT", azimuthDeg: -38.0, elevationDeg: 0.0 },
  CENTER: { name: "CENTER", azimuthDeg: 0.0, elevationDeg: 0.0 },
  RIGHT: { name: "RIGHT", azimuthDeg: 38.0, elevationDeg: 0.0 },
  TOP_CENTER: { name: "TOP_CENTER", azimuthDeg: 0.0, elevationDeg: 14.0 },
  BOTTOM_RIGHT: { name: "BOTTOM_RIGHT", azimuthDeg: 32.0, elevationDeg: -12.0 },
});

function clamp(v, minVal, maxVal) {
  return Math.max(minVal, Math.min(maxVal, v));
}

function degToRad(deg) {
  return (deg * Math.PI) / 180.0;
}

function radToDeg(rad) {
  return (rad * 180.0) / Math.PI;
}

export class SpatialLayoutEngine {
  constructor(comfortZone = DEFAULT_COMFORT_ZONE) {
    this.comfortZone = { ...DEFAULT_COMFORT_ZONE, ...comfortZone };
  }

  defaultHeadOrigin() {
    return { x: 0.0, y: this.comfortZone.eyeHeightMeters, z: 0.0 };
  }

  panelAngularWidthDeg(widthMeters, distanceMeters) {
    const safeDist = Math.max(0.25, distanceMeters);
    return 2.0 * radToDeg(Math.atan2(widthMeters / 2.0, safeDist));
  }

  poseFromCylindrical(azimuthDeg, elevationDeg, distanceMeters, headOrigin = this.defaultHeadOrigin()) {
    const clampedAz = clamp(azimuthDeg, -this.comfortZone.maxAzimuthDeg, this.comfortZone.maxAzimuthDeg);
    const clampedEl = clamp(elevationDeg, this.comfortZone.minElevationDeg, this.comfortZone.maxElevationDeg);
    const clampedDist = clamp(
      distanceMeters,
      this.comfortZone.minDistanceMeters,
      this.comfortZone.maxDistanceMeters
    );

    const azRad = degToRad(clampedAz);
    const elRad = degToRad(clampedEl);

    const horizDist = clampedDist * Math.cos(elRad);
    const position = {
      x: headOrigin.x + horizDist * Math.sin(azRad),
      y: headOrigin.y + clampedDist * Math.sin(elRad),
      z: headOrigin.z - horizDist * Math.cos(azRad),
    };
    const rotation = {
      pitchDeg: -clampedEl * 0.5,
      yawDeg: -clampedAz,
      rollDeg: 0.0,
    };

    return {
      position,
      rotation,
      azimuthDeg: clampedAz,
      elevationDeg: clampedEl,
      distanceMeters: clampedDist,
    };
  }

  clampToComfortZone(panel, headOrigin = this.defaultHeadOrigin()) {
    const dx = panel.position.x - headOrigin.x;
    const dy = panel.position.y - headOrigin.y;
    const dz = panel.position.z - headOrigin.z;

    const rawDist = Math.max(0.001, Math.hypot(dx, dy, dz));
    const horizDist = Math.max(0.001, Math.hypot(dx, dz));
    const rawAzDeg = radToDeg(Math.atan2(dx, -dz));
    const rawElDeg = radToDeg(Math.atan2(dy, horizDist));

    const pose = this.poseFromCylindrical(rawAzDeg, rawElDeg, rawDist, headOrigin);
    return { ...panel, ...pose };
  }

  arrangeCylindricalArc(
    panels,
    radiusMeters = this.comfortZone.defaultRadiusMeters,
    centerAzimuthDeg = 0.0,
    elevationDeg = 0.0,
    headOrigin = this.defaultHeadOrigin()
  ) {
    if (!panels.length) return [];

    const clampedRadius = clamp(
      radiusMeters,
      this.comfortZone.minDistanceMeters,
      this.comfortZone.maxDistanceMeters
    );

    const angularWidths = panels.map((p) =>
      this.panelAngularWidthDeg(p.widthMeters * (p.scale ?? 1.0), clampedRadius)
    );
    const totalSpan =
      angularWidths.reduce((a, b) => a + b, 0) + this.comfortZone.minAngularGapDeg * (panels.length - 1);
    const maxSpan = this.comfortZone.maxAzimuthDeg * 2.0;
    const scaleFactor = totalSpan > maxSpan ? maxSpan / totalSpan : 1.0;

    let cursor = centerAzimuthDeg - (totalSpan * scaleFactor) / 2.0;
    const arranged = panels.map((panel, index) => {
      const widthDeg = angularWidths[index] * scaleFactor;
      const panelAz = cursor + widthDeg / 2.0;
      cursor += widthDeg + this.comfortZone.minAngularGapDeg * scaleFactor;

      const pose = this.poseFromCylindrical(panelAz, elevationDeg, clampedRadius, headOrigin);
      return {
        ...panel,
        ...pose,
        isFocused: false,
        opacity: 1.0,
        scale: 1.0,
      };
    });

    return this.resolveCollisions(arranged, headOrigin);
  }

  resolveCollisions(panels, headOrigin = this.defaultHeadOrigin(), maxIterations = 12) {
    if (panels.length <= 1) {
      return panels.map((p) => this.clampToComfortZone(p, headOrigin));
    }

    const mutable = panels.map((p) => this.clampToComfortZone(p, headOrigin));

    for (let iter = 0; iter < maxIterations; iter++) {
      let moved = false;
      const order = mutable.map((_, idx) => idx).sort((i, j) => mutable[i].azimuthDeg - mutable[j].azimuthDeg);

      for (let i = 0; i < order.length - 1; i++) {
        const aIdx = order[i];
        const bIdx = order[i + 1];
        const a = mutable[aIdx];
        const b = mutable[bIdx];

        if (Math.abs(a.elevationDeg - b.elevationDeg) >= 11.0) continue;

        const halfA = this.panelAngularWidthDeg(a.widthMeters * a.scale, a.distanceMeters) / 2.0;
        const halfB = this.panelAngularWidthDeg(b.widthMeters * b.scale, b.distanceMeters) / 2.0;
        const minCenterDistDeg = halfA + halfB + this.comfortZone.minAngularGapDeg;
        const currentDistDeg = b.azimuthDeg - a.azimuthDeg;

        if (currentDistDeg < minCenterDistDeg) {
          const push = (minCenterDistDeg - currentDistDeg) / 2.0 + 0.25;
          const newAzA = clamp(a.azimuthDeg - push, -this.comfortZone.maxAzimuthDeg, this.comfortZone.maxAzimuthDeg);
          const newAzB = clamp(b.azimuthDeg + push, -this.comfortZone.maxAzimuthDeg, this.comfortZone.maxAzimuthDeg);

          const hitBoundary =
            Math.abs(newAzA) >= this.comfortZone.maxAzimuthDeg - 0.1 ||
            Math.abs(newAzB) >= this.comfortZone.maxAzimuthDeg - 0.1;
          const distBoost = hitBoundary ? 0.08 : 0.0;

          const poseA = this.poseFromCylindrical(newAzA, a.elevationDeg, a.distanceMeters + distBoost, headOrigin);
          const poseB = this.poseFromCylindrical(newAzB, b.elevationDeg, b.distanceMeters + distBoost, headOrigin);

          mutable[aIdx] = { ...a, ...poseA };
          mutable[bIdx] = { ...b, ...poseB };
          moved = true;
        }
      }
      if (!moved) break;
    }

    return mutable;
  }

  applyFocusMode(panels, focusedPanelId, headOrigin = this.defaultHeadOrigin()) {
    if (!panels.some((p) => p.id === focusedPanelId)) return panels;

    return panels.map((panel) => {
      if (panel.id === focusedPanelId) {
        const targetAz = panel.azimuthDeg * 0.25;
        const pose = this.poseFromCylindrical(targetAz, 0.0, this.comfortZone.focusDistanceMeters, headOrigin);
        return {
          ...panel,
          ...pose,
          isFocused: true,
          opacity: 1.0,
          scale: 1.1,
        };
      }
      const sidePush = panel.azimuthDeg >= 0.0 ? 8.0 : -8.0;
      const targetAz = clamp(panel.azimuthDeg + sidePush, -this.comfortZone.maxAzimuthDeg, this.comfortZone.maxAzimuthDeg);
      const targetDist = Math.min(this.comfortZone.maxDistanceMeters, panel.distanceMeters + 0.35);
      const pose = this.poseFromCylindrical(targetAz, panel.elevationDeg, targetDist, headOrigin);
      return {
        ...panel,
        ...pose,
        isFocused: false,
        opacity: 0.65,
        scale: 0.92,
      };
    });
  }

  pinPanelToSlot(panels, panelType, slot, headOrigin = this.defaultHeadOrigin()) {
    const updated = panels.map((panel) => {
      if (panel.type === panelType) {
        const targetDist = slot.name === "TOP_CENTER" ? 1.65 : 1.6;
        const pose = this.poseFromCylindrical(slot.azimuthDeg, slot.elevationDeg, targetDist, headOrigin);
        return {
          ...panel,
          ...pose,
          isPinned: true,
          opacity: 1.0,
          scale: 1.0,
        };
      }
      return panel;
    });
    return this.resolveCollisions(updated, headOrigin);
  }

  applyPreset(panels, preset, headOrigin = this.defaultHeadOrigin()) {
    if (preset === PRESETS.CODING_WORKSPACE) {
      const configured = panels.map((panel) => {
        let az = 0.0;
        let el = 0.0;
        let dist = 1.75;
        if (panel.type === "DOCS_VIEWER") [az, el, dist] = [-38.0, 0.0, 1.75];
        else if (panel.type === "CONCEPT_GRAPH") [az, el, dist] = [0.0, 0.0, 1.7];
        else if (panel.type === "AI_TUTOR") [az, el, dist] = [38.0, 0.0, 1.75];
        else if (panel.type === "SPATIAL_TIMER") [az, el, dist] = [0.0, 15.0, 1.65];
        else if (panel.type === "VOICE_NOTES") [az, el, dist] = [34.0, -14.0, 1.65];

        const pose = this.poseFromCylindrical(az, el, dist, headOrigin);
        return {
          ...panel,
          ...pose,
          isFocused: panel.type === "CONCEPT_GRAPH",
          opacity: 1.0,
          scale: 1.0,
        };
      });
      return this.resolveCollisions(configured, headOrigin);
    }

    if (preset === PRESETS.DEEP_FOCUS) {
      const base = this.applyPreset(panels, PRESETS.CODING_WORKSPACE, headOrigin);
      const target = base.find((p) => p.type === "AI_TUTOR") || base[0];
      return target ? this.applyFocusMode(base, target.id, headOrigin) : base;
    }

    if (preset === PRESETS.STUDY_ARC) {
      const mainRow = panels.filter((p) => p.type !== "SPATIAL_TIMER");
      const timer = panels.filter((p) => p.type === "SPATIAL_TIMER");
      const arrangedMain = this.arrangeCylindricalArc(mainRow, 1.85, 0.0, -1.0, headOrigin);
      const arrangedTimer = timer.map((t) => ({
        ...t,
        ...this.poseFromCylindrical(0.0, 15.0, 1.6, headOrigin),
        isFocused: false,
        opacity: 1.0,
        scale: 1.0,
      }));
      return [...arrangedMain, ...arrangedTimer];
    }

    return this.arrangeCylindricalArc(panels, 2.05, 0.0, 2.0, headOrigin);
  }

  interpolateLayouts(from, to, rawT) {
    const t = clamp(rawT, 0.0, 1.0);
    const eased = t * t * (3.0 - 2.0 * t);
    const fromMap = new Map(from.map((p) => [p.id, p]));

    return to.map((target) => {
      const start = fromMap.get(target.id);
      if (!start) return target;
      return {
        ...target,
        position: {
          x: start.position.x + (target.position.x - start.position.x) * eased,
          y: start.position.y + (target.position.y - start.position.y) * eased,
          z: start.position.z + (target.position.z - start.position.z) * eased,
        },
        rotation: {
          pitchDeg: start.rotation.pitchDeg + (target.rotation.pitchDeg - start.rotation.pitchDeg) * eased,
          yawDeg: start.rotation.yawDeg + (target.rotation.yawDeg - start.rotation.yawDeg) * eased,
          rollDeg: start.rotation.rollDeg + (target.rotation.rollDeg - start.rotation.rollDeg) * eased,
        },
        azimuthDeg: start.azimuthDeg + (target.azimuthDeg - start.azimuthDeg) * eased,
        elevationDeg: start.elevationDeg + (target.elevationDeg - start.elevationDeg) * eased,
        distanceMeters: start.distanceMeters + (target.distanceMeters - start.distanceMeters) * eased,
        opacity: start.opacity + (target.opacity - start.opacity) * eased,
        scale: start.scale + (target.scale - start.scale) * eased,
      };
    });
  }

  static defaultPanels() {
    return [
      { id: "panel-docs", type: "DOCS_VIEWER", title: PANEL_TYPES.DOCS_VIEWER.defaultTitle, widthMeters: 0.74, heightMeters: 0.58, position: { x: 0, y: 1.55, z: -1.75 }, rotation: { pitchDeg: 0, yawDeg: 0, rollDeg: 0 }, azimuthDeg: 0, elevationDeg: 0, distanceMeters: 1.75, isFocused: false, isPinned: false, opacity: 1, scale: 1 },
      { id: "panel-graph", type: "CONCEPT_GRAPH", title: PANEL_TYPES.CONCEPT_GRAPH.defaultTitle, widthMeters: 0.86, heightMeters: 0.62, position: { x: 0, y: 1.55, z: -1.75 }, rotation: { pitchDeg: 0, yawDeg: 0, rollDeg: 0 }, azimuthDeg: 0, elevationDeg: 0, distanceMeters: 1.75, isFocused: false, isPinned: false, opacity: 1, scale: 1 },
      { id: "panel-tutor", type: "AI_TUTOR", title: PANEL_TYPES.AI_TUTOR.defaultTitle, widthMeters: 0.72, heightMeters: 0.56, position: { x: 0, y: 1.55, z: -1.75 }, rotation: { pitchDeg: 0, yawDeg: 0, rollDeg: 0 }, azimuthDeg: 0, elevationDeg: 0, distanceMeters: 1.75, isFocused: false, isPinned: false, opacity: 1, scale: 1 },
      { id: "panel-timer", type: "SPATIAL_TIMER", title: PANEL_TYPES.SPATIAL_TIMER.defaultTitle, widthMeters: 0.44, heightMeters: 0.30, position: { x: 0, y: 1.55, z: -1.75 }, rotation: { pitchDeg: 0, yawDeg: 0, rollDeg: 0 }, azimuthDeg: 0, elevationDeg: 0, distanceMeters: 1.75, isFocused: false, isPinned: false, opacity: 1, scale: 1 },
      { id: "panel-notes", type: "VOICE_NOTES", title: PANEL_TYPES.VOICE_NOTES.defaultTitle, widthMeters: 0.58, heightMeters: 0.46, position: { x: 0, y: 1.55, z: -1.75 }, rotation: { pitchDeg: 0, yawDeg: 0, rollDeg: 0 }, azimuthDeg: 0, elevationDeg: 0, distanceMeters: 1.75, isFocused: false, isPinned: false, opacity: 1, scale: 1 },
    ];
  }
}

export class SpatialAgentController {
  constructor(layoutEngine = new SpatialLayoutEngine()) {
    this.layoutEngine = layoutEngine;
    this.currentPreset = PRESETS.CODING_WORKSPACE;
    this.currentPanels = this.layoutEngine.applyPreset(SpatialLayoutEngine.defaultPanels(), this.currentPreset);
    this.timerSeconds = 25 * 60;
    this.timerRunning = false;
    this.notes = ["SpatialFlow initialized in PICO 90Hz passthrough mode."];
  }

  extractPanelType(lower) {
    if (lower.includes("tutor") || lower.includes("ai")) return "AI_TUTOR";
    if (lower.includes("graph") || lower.includes("concept")) return "CONCEPT_GRAPH";
    if (lower.includes("timer") || lower.includes("clock")) return "SPATIAL_TIMER";
    if (lower.includes("note")) return "VOICE_NOTES";
    if (lower.includes("doc") || lower.includes("reference")) return "DOCS_VIEWER";
    return null;
  }

  extractSlot(lower) {
    if (lower.includes("left")) return SLOTS.LEFT;
    if (lower.includes("right") && lower.includes("bottom")) return SLOTS.BOTTOM_RIGHT;
    if (lower.includes("right")) return SLOTS.RIGHT;
    if (lower.includes("top") || lower.includes("above")) return SLOTS.TOP_CENTER;
    if (lower.includes("center") || lower.includes("front")) return SLOTS.CENTER;
    return null;
  }

  parseIntent(utterance) {
    const trimmed = String(utterance || "").trim();
    const lower = trimmed.toLowerCase();
    if (!trimmed) return { kind: "Unknown", rawUtterance: utterance };

    if (lower.startsWith("note:") || lower.startsWith("add note")) {
      const content = trimmed.replace(/^(add\s+note:?|note:)\s*/i, "").trim();
      if (content) return { kind: "AddVoiceNote", noteText: content };
    }

    if (
      lower.includes("timer") ||
      lower.includes("pomodoro") ||
      /\b\d+\s*(m|min|mins|minute|minutes|s|sec|secs|second|seconds)\b/.test(lower)
    ) {
      const mMatch = lower.match(/(\d+)\s*(m|min|mins|minute|minutes)\b/);
      const sMatch = lower.match(/(\d+)\s*(s|sec|secs|second|seconds)\b/);
      let durationSeconds = 25 * 60;
      if (mMatch) durationSeconds = parseInt(mMatch[1], 10) * 60;
      else if (sMatch) durationSeconds = parseInt(sMatch[1], 10);
      durationSeconds = clamp(durationSeconds, 10, 180 * 60);
      return { kind: "StartTimer", durationSeconds };
    }

    if (lower.includes("pin") || lower.includes("move") || lower.includes("place")) {
      const panelType = this.extractPanelType(lower);
      const slot = this.extractSlot(lower);
      if (panelType && slot) return { kind: "PinPanel", panelType, slot };
    }

    if (lower.includes("coding")) return { kind: "ApplyPreset", preset: PRESETS.CODING_WORKSPACE };
    if (lower.includes("deep focus") || lower === "focus mode") {
      return { kind: "ApplyPreset", preset: PRESETS.DEEP_FOCUS };
    }
    if (lower.includes("study")) return { kind: "ApplyPreset", preset: PRESETS.STUDY_ARC };
    if (lower.includes("brainstorm") || lower.includes("ring")) {
      return { kind: "ApplyPreset", preset: PRESETS.BRAINSTORM_RING };
    }

    if (lower.includes("focus") || lower.includes("bring") || lower.includes("zoom")) {
      const panelType = this.extractPanelType(lower);
      if (panelType) return { kind: "FocusPanel", panelType };
    }

    if (lower.includes("recenter") || lower.includes("reset")) {
      return { kind: "RecenterWorkspace" };
    }

    return { kind: "Unknown", rawUtterance: utterance };
  }

  execute(utterance) {
    const intent = this.parseIntent(utterance);
    let spokenFeedback = "";

    switch (intent.kind) {
      case "ApplyPreset":
        this.currentPreset = intent.preset;
        this.currentPanels = this.layoutEngine.applyPreset(this.currentPanels, intent.preset);
        spokenFeedback = `Arranged ${intent.preset} layout within comfortable 116° FOV.`;
        break;
      case "PinPanel":
        this.currentPanels = this.layoutEngine.pinPanelToSlot(this.currentPanels, intent.panelType, intent.slot);
        spokenFeedback = `Pinned ${intent.panelType} to ${intent.slot.name}.`;
        break;
      case "FocusPanel": {
        const target = this.currentPanels.find((p) => p.type === intent.panelType);
        if (target) {
          this.currentPanels = this.layoutEngine.applyFocusMode(this.currentPanels, target.id);
          spokenFeedback = `Brought ${target.title} to foreground focus (1.25m).`;
        }
        break;
      }
      case "StartTimer":
        this.timerSeconds = intent.durationSeconds;
        this.timerRunning = true;
        this.currentPreset = PRESETS.DEEP_FOCUS;
        this.currentPanels = this.layoutEngine.applyPreset(this.currentPanels, PRESETS.DEEP_FOCUS);
        spokenFeedback = `Started ${Math.floor(intent.durationSeconds / 60)}m focus timer and activated Deep Focus layout.`;
        break;
      case "AddVoiceNote": {
        this.notes.unshift(intent.noteText);
        const notesPanel = this.currentPanels.find((p) => p.type === "VOICE_NOTES");
        if (notesPanel) {
          this.currentPanels = this.layoutEngine.applyFocusMode(this.currentPanels, notesPanel.id);
        }
        spokenFeedback = `Saved voice note: "${intent.noteText}".`;
        break;
      }
      case "RecenterWorkspace":
        this.currentPanels = this.layoutEngine.applyPreset(this.currentPanels, this.currentPreset);
        spokenFeedback = "Recentered all panels to user head pose.";
        break;
      default:
        spokenFeedback = 'Command not recognized. Try "arrange coding workspace", "pin docs left", or "start 25m focus".';
    }

    return {
      intent,
      spokenFeedback,
      panels: this.currentPanels,
      activePreset: this.currentPreset,
      timerRemainingSeconds: this.timerSeconds,
      timerRunning: this.timerRunning,
      notes: [...this.notes],
    };
  }
}
