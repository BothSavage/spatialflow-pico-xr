# SpatialFlow — AI-Native 3D Spatial Focus & Knowledge Canvas for PICO XR

> **Submission for "Build with AI" – PICO Space Program**
> **Target Tracks:** Track A (Android / Mobile Devs — Kotlin + PICO Spatial SDK) & **Best Use of Agentic Workflow**

**SpatialFlow** turns PICO mixed-reality passthrough into an ergonomic, voice-controlled 3D knowledge workspace. Instead of manually dragging overlapping floating windows, users speak or tap natural-language commands (e.g., `"arrange coding workspace"`, `"pin docs left"`, `"start 25m focus"`) and SpatialFlow's deterministic 3D spatial engine arranges floating panels (**Live AI Tutor**, **3D Concept Graph**, **Spatial Focus Timer**, **Voice Notes**, and **Spatial Docs**) inside an ergonomically clamped 116° horizontal Field-of-View comfort arc—with automatic collision avoidance and focus-mode bring-to-front transitions.

---

## Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                     SpatialFlow (PICO Spatial OS)                  │
├────────────────────────────────────────────────────────────────────┤
│  MainActivity.kt (Jetpack Compose Material 3 Spatial HUD)          │
│     │ Voice / Text Command / Gaze-Pinch Tap                        │
│     ▼                                                              │
│  SpatialAgentController.kt                                         │
│     │ Deterministic Intent Parser → ApplyPreset | PinPanel |       │
│     │ FocusPanel | StartTimer | AddVoiceNote | RecenterWorkspace   │
│     ▼                                                              │
│  SpatialLayoutEngine.kt (Pure Kotlin 3D OpenXR Math)               │
│     ├─ Cylindrical Arc Arrangement (radius, azimuth, facing yaw)   │
│     ├─ Ergonomics / FOV Comfort-Zone Clamping (±58° az, 1.15–2.8m) │
│     ├─ Iterative Angular Collision Avoidance                       │
│     ├─ Focus-Mode Bring-to-Front (1.25m) & Peripheral Recession    │
│     └─ Smoothstep Preset Interpolation                             │
└────────────────────────────────────────────────────────────────────┘
```

### Repository Structure

- `app/src/main/java/com/spatialflow/spatial/SpatialLayoutEngine.kt` — Pure Kotlin 3D spatial layout engine (OpenXR Right-Handed meters: `+X` right, `+Y` up, `-Z` forward).
- `app/src/main/java/com/spatialflow/agent/SpatialAgentController.kt` — Natural-language intent parser & deterministic spatial command executor.
- `app/src/main/java/com/spatialflow/MainActivity.kt` — Jetpack Compose Spatial UI entry point wired to `SpatialLayoutEngine` and `SpatialAgentController`.
- `app/src/main/AndroidManifest.xml` — PICO XR / Spatial metadata (`pvr.app.type`, 90Hz refresh rate, passthrough, hand tracking, `SPATIAL_APP` launcher category).
- `app/src/test/java/com/spatialflow/SpatialLayoutEngineTest.kt` — JUnit 4 tests for cylindrical arc geometry, FOV clamping, collision avoidance, focus mode, interpolation, and agent commands.
- `preview/index.html` — Zero-dependency interactive 3D-projection HTML/Canvas emulator preview mirroring `SpatialLayoutEngine.kt` 1:1.
- `preview/spatial_engine.mjs` & `preview/verify_math.mjs` — Node.js ESM mirror and automated invariant test suite.

---

## Instant Preview & Math Verification (No Android Studio Required)

You can verify the exact 3D spatial layout math and interact with the 3D emulator preview immediately:

```bash
# 1. Run the 3D spatial layout & agent command verification suite
node --test preview/verify_math.mjs

# 2. Open the interactive 3D Emulator Preview in your browser
open preview/index.html
```

In `preview/index.html`:
- **Drag** anywhere on the 3D viewport to simulate PICO head yaw/pitch rotation (double-click to recenter).
- **Click** any floating 3D panel (or telemetry card) to trigger **pinch-to-focus** (`1.25m` foreground bring-to-front + peripheral dimming).
- **Run commands** like `arrange coding workspace`, `pin docs left`, `study arc`, `brainstorm ring`, `start 25m focus`, or `note: verify 90Hz passthrough`.

---

## Building & Running on PICO Emulator / PICO Headset

### Prerequisites
1. **Android Studio** (Ladybug 2024.2+ with JDK 17 & Android SDK 35).
2. **PICO Developer Center / PICO CLI & PICO Emulator** installed via the PICO Developer Portal (`developer.picoxr.com`).

### Build APK & Run Kotlin Unit Tests

Open this folder in Android Studio (which automatically provisions the Gradle wrapper), or run from a machine with Gradle / Android SDK configured:

```bash
# Run pure Kotlin JUnit 4 tests (SpatialLayoutEngine + SpatialAgentController)
./gradlew testDebugUnitTest

# Build debug APK for PICO Emulator or PICO 4 Ultra / PICO 4
./gradlew assembleDebug
```

### Deploy to PICO Emulator or PICO Headset

```bash
# Verify PICO Emulator or USB-connected PICO headset is visible
adb devices

# Install the debug APK
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Launch SpatialFlow on device/emulator
adb shell am start -n com.spatialflow.pico/com.spatialflow.MainActivity
```

> **PICO Spatial SDK Note:** `app/build.gradle.kts` includes the PICO Maven repository (`https://maven.picoxr.com/repository/releases`). When targeting native multi-panel PICO Spatial SDK surfaces on PICO OS 5.x+, uncomment the `com.picoxr.spatial:spatial-sdk` dependency and bind each `SpatialPanelState` (`position`, `rotation`, `widthMeters`, `heightMeters`) to your PICO Spatial Panel entity transform.

---

## Agentic Workflow Documentation (PICO Space Program Requirement)

SpatialFlow was designed, implemented, and verified using an end-to-end **Agentic Development Workflow**:

1. **Spatial Ergonomics Specification & Math Modeling**
   - Used an AI coding agent to formalize XR human-factors constraints (OpenXR right-handed coordinate frame, ±58° comfortable horizontal FOV arc, 1.15m–2.80m vergence-accommodation comfort depth, and `-azimuth` tangential panel facing yaw) into `ComfortZoneConfig`.
2. **Deterministic Architecture Separation**
   - Decoupled pure 3D spatial math (`SpatialLayoutEngine.kt`) and natural-language intent execution (`SpatialAgentController.kt`) from Android/Compose UI (`MainActivity.kt`) so that every voice/agent command produces reproducible, testable 3D poses without LLM hallucination in coordinate transforms.
3. **Cross-Runtime Parity Verification (Kotlin ↔ JS/Canvas)**
   - Generated a 1:1 JavaScript mirror (`preview/spatial_engine.mjs`) and automated Node.js invariant tests (`preview/verify_math.mjs`) alongside JUnit tests (`SpatialLayoutEngineTest.kt`) to mathematically verify cylindrical arc geometry, FOV clamping, collision separation, focus-mode recession, and smoothstep interpolation in headless CI before deploying to PICO Emulator.
4. **Interactive Visual QA Loop**
   - Built a zero-dependency 3D perspective preview (`preview/index.html`) with a top-down FOV comfort radar to visually inspect panel separation and gaze-focus transitions across all four presets.

---

## Demo Video Script (`< 3 Minutes`)

- **0:00 – 0:25 | Hook & Problem:** Show a cluttered 2D multi-window XR desktop where windows overlap and cause neck strain. Introduce **SpatialFlow**—an AI-native 3D Spatial Focus & Knowledge Canvas built in Kotlin for PICO.
- **0:25 – 1:05 | Voice / Agent Spatial Presets:** Trigger `"arrange coding workspace"`, `"study arc"`, and `"brainstorm ring"`. Highlight the smooth cylindrical arc transitions and the top-down ±58° FOV comfort radar showing zero overlapping panels.
- **1:05 – 1:45 | Ergonomic Pinning & Focus Mode:** Run `"pin docs left"` (showing automatic collision avoidance pushing neighbors cleanly aside), then `"start 25m focus"` and tap/pinch **Live AI Tutor** to show foreground bring-to-front (`1.25m`) while peripheral panels recede and dim.
- **1:45 – 2:20 | Hands-Free Voice Notes & Pure Kotlin Engine:** Dictate `"note: check PICO 4 Ultra hand tracking"` and show the Kotlin architecture (`SpatialLayoutEngine.kt` + `SpatialAgentController.kt`) and passing unit tests (`node --test preview/verify_math.mjs` & `SpatialLayoutEngineTest.kt`).
- **2:20 – 2:45 | Agentic Workflow & Closing:** Summarize how the agentic workflow unified Kotlin spatial math, automated invariant testing, and instant 3D emulator preview for rapid PICO XR iteration.

---

## License

MIT License — see [LICENSE](./LICENSE).
