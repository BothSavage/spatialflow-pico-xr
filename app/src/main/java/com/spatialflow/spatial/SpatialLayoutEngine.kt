package com.spatialflow.spatial

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D vector in Right-Handed OpenXR / PICO Spatial coordinates (meters):
 * +X = Right, +Y = Up, -Z = Forward.
 */
data class Vec3(
    val x: Double,
    val y: Double,
    val z: Double
) {
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Double): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)

    fun length(): Double = sqrt(x * x + y * y + z * z)

    fun distanceTo(other: Vec3): Double = (this - other).length()

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)

        fun lerp(a: Vec3, b: Vec3, t: Double): Vec3 = Vec3(
            x = a.x + (b.x - a.x) * t,
            y = a.y + (b.y - a.y) * t,
            z = a.z + (b.z - a.z) * t
        )
    }
}

/**
 * Euler rotation in degrees (applied Y-X-Z in PICO Spatial Panel transform).
 */
data class EulerAngles(
    val pitchDeg: Double,
    val yawDeg: Double,
    val rollDeg: Double = 0.0
) {
    companion object {
        fun lerp(a: EulerAngles, b: EulerAngles, t: Double): EulerAngles = EulerAngles(
            pitchDeg = a.pitchDeg + (b.pitchDeg - a.pitchDeg) * t,
            yawDeg = a.yawDeg + (b.yawDeg - a.yawDeg) * t,
            rollDeg = a.rollDeg + (b.rollDeg - a.rollDeg) * t
        )
    }
}

enum class SpatialPanelType(
    val defaultTitle: String,
    val defaultWidthMeters: Double,
    val defaultHeightMeters: Double
) {
    AI_TUTOR("Live AI Tutor", 0.72, 0.56),
    CONCEPT_GRAPH("3D Concept Graph", 0.86, 0.62),
    SPATIAL_TIMER("Spatial Focus Timer", 0.44, 0.30),
    VOICE_NOTES("Voice Notes", 0.58, 0.46),
    DOCS_VIEWER("Spatial Docs", 0.74, 0.58)
}

enum class SpatialPreset(val displayName: String) {
    CODING_WORKSPACE("Coding Workspace"),
    DEEP_FOCUS("Deep Focus"),
    STUDY_ARC("Study Arc"),
    BRAINSTORM_RING("Brainstorm Ring")
}

enum class SpatialSlot(val azimuthDeg: Double, val elevationDeg: Double) {
    LEFT(-38.0, 0.0),
    CENTER(0.0, 0.0),
    RIGHT(38.0, 0.0),
    TOP_CENTER(0.0, 14.0),
    BOTTOM_RIGHT(32.0, -12.0)
}

/**
 * Ergonomics & Field-of-View comfort bounds derived from XR human-factors guidelines
 * to prevent vergence-accommodation fatigue and excessive neck rotation.
 */
data class ComfortZoneConfig(
    val eyeHeightMeters: Double = 1.55,
    val minDistanceMeters: Double = 1.15,
    val maxDistanceMeters: Double = 2.80,
    val defaultRadiusMeters: Double = 1.75,
    val focusDistanceMeters: Double = 1.25,
    val maxAzimuthDeg: Double = 58.0,
    val minElevationDeg: Double = -18.0,
    val maxElevationDeg: Double = 16.0,
    val minAngularGapDeg: Double = 5.0
)

/**
 * Immutable transform and UI state for a single floating spatial panel.
 */
data class SpatialPanelState(
    val id: String,
    val type: SpatialPanelType,
    val title: String = type.defaultTitle,
    val position: Vec3,
    val rotation: EulerAngles,
    val widthMeters: Double = type.defaultWidthMeters,
    val heightMeters: Double = type.defaultHeightMeters,
    val azimuthDeg: Double = 0.0,
    val elevationDeg: Double = 0.0,
    val distanceMeters: Double = 1.75,
    val isFocused: Boolean = false,
    val isPinned: Boolean = false,
    val opacity: Double = 1.0,
    val scale: Double = 1.0
)

/**
 * Pure Kotlin 3D spatial panel layout engine for PICO Spatial SDK.
 *
 * Handles:
 * 1. Cylindrical arc arrangement around the user's head pose
 * 2. Ergonomics / FOV comfort-zone clamping
 * 3. Iterative angular collision avoidance
 * 4. Focus-mode bring-to-front & peripheral recession
 * 5. Smooth preset transition interpolation
 */
class SpatialLayoutEngine(
    val comfortZone: ComfortZoneConfig = ComfortZoneConfig()
) {
    private fun degToRad(deg: Double): Double = deg * PI / 180.0
    private fun radToDeg(rad: Double): Double = rad * 180.0 / PI

    /**
     * Converts cylindrical spherical-arc coordinates (azimuth, elevation, distance)
     * into a clamped 3D world pose facing the user's head.
     */
    fun poseFromCylindrical(
        azimuthDeg: Double,
        elevationDeg: Double,
        distanceMeters: Double,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0)
    ): Triple<Vec3, EulerAngles, Triple<Double, Double, Double>> {
        val clampedAz = azimuthDeg.coerceIn(-comfortZone.maxAzimuthDeg, comfortZone.maxAzimuthDeg)
        val clampedEl = elevationDeg.coerceIn(comfortZone.minElevationDeg, comfortZone.maxElevationDeg)
        val clampedDist = distanceMeters.coerceIn(
            comfortZone.minDistanceMeters,
            comfortZone.maxDistanceMeters
        )

        val azRad = degToRad(clampedAz)
        val elRad = degToRad(clampedEl)

        val horizDist = clampedDist * cos(elRad)
        val x = headOrigin.x + horizDist * sin(azRad)
        val y = headOrigin.y + clampedDist * sin(elRad)
        val z = headOrigin.z - horizDist * cos(azRad)

        // Face back toward the user's head with gentle ergonomic vertical tilt
        val rotation = EulerAngles(
            pitchDeg = -clampedEl * 0.5,
            yawDeg = -clampedAz,
            rollDeg = 0.0
        )

        return Triple(Vec3(x, y, z), rotation, Triple(clampedAz, clampedEl, clampedDist))
    }

    /**
     * Clamps any arbitrary panel state back into the ergonomic FOV comfort zone
     * and recomputes its facing rotation.
     */
    fun clampToComfortZone(
        panel: SpatialPanelState,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0)
    ): SpatialPanelState {
        val dx = panel.position.x - headOrigin.x
        val dy = panel.position.y - headOrigin.y
        val dz = panel.position.z - headOrigin.z

        // Forward is -Z
        val rawDist = max(0.001, sqrt(dx * dx + dy * dy + dz * dz))
        val horizDist = max(0.001, hypot(dx, dz))
        val rawAzDeg = radToDeg(atan2(dx, -dz))
        val rawElDeg = radToDeg(atan2(dy, horizDist))

        val (pos, rot, clamped) = poseFromCylindrical(rawAzDeg, rawElDeg, rawDist, headOrigin)
        return panel.copy(
            position = pos,
            rotation = rot,
            azimuthDeg = clamped.first,
            elevationDeg = clamped.second,
            distanceMeters = clamped.third
        )
    }

    /**
     * Arranges a list of panels along a comfortable cylindrical arc centered at [centerAzimuthDeg].
     */
    fun arrangeCylindricalArc(
        panels: List<SpatialPanelState>,
        radiusMeters: Double = comfortZone.defaultRadiusMeters,
        centerAzimuthDeg: Double = 0.0,
        elevationDeg: Double = 0.0,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0)
    ): List<SpatialPanelState> {
        if (panels.isEmpty()) return emptyList()

        val clampedRadius = radiusMeters.coerceIn(
            comfortZone.minDistanceMeters,
            comfortZone.maxDistanceMeters
        )

        val angularWidths = panels.map { panelAngularWidthDeg(it.widthMeters * it.scale, clampedRadius) }
        val totalSpan = angularWidths.sum() + comfortZone.minAngularGapDeg * (panels.size - 1)
        val maxSpan = comfortZone.maxAzimuthDeg * 2.0
        val scaleFactor = if (totalSpan > maxSpan) maxSpan / totalSpan else 1.0

        var cursor = centerAzimuthDeg - (totalSpan * scaleFactor) / 2.0
        val arranged = panels.mapIndexed { index, panel ->
            val widthDeg = angularWidths[index] * scaleFactor
            val panelAz = cursor + widthDeg / 2.0
            cursor += widthDeg + comfortZone.minAngularGapDeg * scaleFactor

            val (pos, rot, clamped) = poseFromCylindrical(panelAz, elevationDeg, clampedRadius, headOrigin)
            panel.copy(
                position = pos,
                rotation = rot,
                azimuthDeg = clamped.first,
                elevationDeg = clamped.second,
                distanceMeters = clamped.third,
                isFocused = false,
                opacity = 1.0,
                scale = 1.0
            )
        }

        return resolveCollisions(arranged, headOrigin)
    }

    /**
     * Iterative angular collision avoidance so floating panels on the same vertical band
     * never intersect or clip each other in 3D space.
     */
    fun resolveCollisions(
        panels: List<SpatialPanelState>,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0),
        maxIterations: Int = 12
    ): List<SpatialPanelState> {
        if (panels.size <= 1) return panels.map { clampToComfortZone(it, headOrigin) }

        val mutable = panels.map { clampToComfortZone(it, headOrigin) }.toMutableList()

        repeat(maxIterations) {
            var moved = false
            // Sort indices by azimuth for deterministic left-to-right separation
            val order = mutable.indices.sortedBy { mutable[it].azimuthDeg }

            for (i in 0 until order.size - 1) {
                val aIdx = order[i]
                val bIdx = order[i + 1]
                val a = mutable[aIdx]
                val b = mutable[bIdx]

                // Only resolve panels that share overlapping vertical bands
                val verticalOverlap = abs(a.elevationDeg - b.elevationDeg) < 11.0
                if (!verticalOverlap) continue

                val halfA = panelAngularWidthDeg(a.widthMeters * a.scale, a.distanceMeters) / 2.0
                val halfB = panelAngularWidthDeg(b.widthMeters * b.scale, b.distanceMeters) / 2.0
                val minCenterDistDeg = halfA + halfB + comfortZone.minAngularGapDeg
                val currentDistDeg = b.azimuthDeg - a.azimuthDeg

                if (currentDistDeg < minCenterDistDeg) {
                    val push = (minCenterDistDeg - currentDistDeg) / 2.0 + 0.25
                    val newAzA = (a.azimuthDeg - push).coerceIn(
                        -comfortZone.maxAzimuthDeg,
                        comfortZone.maxAzimuthDeg
                    )
                    val newAzB = (b.azimuthDeg + push).coerceIn(
                        -comfortZone.maxAzimuthDeg,
                        comfortZone.maxAzimuthDeg
                    )

                    // If pushed against FOV boundary, step distance slightly outward to gain arc room
                    val hitBoundary = (abs(newAzA) >= comfortZone.maxAzimuthDeg - 0.1 ||
                        abs(newAzB) >= comfortZone.maxAzimuthDeg - 0.1)
                    val distBoost = if (hitBoundary) 0.08 else 0.0

                    val (posA, rotA, clA) = poseFromCylindrical(
                        newAzA,
                        a.elevationDeg,
                        a.distanceMeters + distBoost,
                        headOrigin
                    )
                    val (posB, rotB, clB) = poseFromCylindrical(
                        newAzB,
                        b.elevationDeg,
                        b.distanceMeters + distBoost,
                        headOrigin
                    )

                    mutable[aIdx] = a.copy(
                        position = posA,
                        rotation = rotA,
                        azimuthDeg = clA.first,
                        elevationDeg = clA.second,
                        distanceMeters = clA.third
                    )
                    mutable[bIdx] = b.copy(
                        position = posB,
                        rotation = rotB,
                        azimuthDeg = clB.first,
                        elevationDeg = clB.second,
                        distanceMeters = clB.third
                    )
                    moved = true
                }
            }
            if (!moved) return mutable
        }

        return mutable
    }

    /**
     * Brings [focusedPanelId] into foreground focus distance and central gaze,
     * while gently receding and dimming peripheral panels.
     */
    fun applyFocusMode(
        panels: List<SpatialPanelState>,
        focusedPanelId: String,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0)
    ): List<SpatialPanelState> {
        if (panels.none { it.id == focusedPanelId }) return panels

        return panels.map { panel ->
            if (panel.id == focusedPanelId) {
                val targetAz = panel.azimuthDeg * 0.25 // pull gently toward center gaze
                val (pos, rot, cl) = poseFromCylindrical(
                    azimuthDeg = targetAz,
                    elevationDeg = 0.0,
                    distanceMeters = comfortZone.focusDistanceMeters,
                    headOrigin = headOrigin
                )
                panel.copy(
                    position = pos,
                    rotation = rot,
                    azimuthDeg = cl.first,
                    elevationDeg = cl.second,
                    distanceMeters = cl.third,
                    isFocused = true,
                    opacity = 1.0,
                    scale = 1.10
                )
            } else {
                val sidePush = if (panel.azimuthDeg >= 0.0) 8.0 else -8.0
                val targetAz = (panel.azimuthDeg + sidePush).coerceIn(
                    -comfortZone.maxAzimuthDeg,
                    comfortZone.maxAzimuthDeg
                )
                val targetDist = min(comfortZone.maxDistanceMeters, panel.distanceMeters + 0.35)
                val (pos, rot, cl) = poseFromCylindrical(
                    azimuthDeg = targetAz,
                    elevationDeg = panel.elevationDeg,
                    distanceMeters = targetDist,
                    headOrigin = headOrigin
                )
                panel.copy(
                    position = pos,
                    rotation = rot,
                    azimuthDeg = cl.first,
                    elevationDeg = cl.second,
                    distanceMeters = cl.third,
                    isFocused = false,
                    opacity = 0.65,
                    scale = 0.92
                )
            }
        }
    }

    /**
     * Pins a specific panel type to an ergonomic named slot (LEFT, CENTER, RIGHT, TOP_CENTER, etc.)
     * and resolves any resulting collisions with neighboring panels.
     */
    fun pinPanelToSlot(
        panels: List<SpatialPanelState>,
        panelType: SpatialPanelType,
        slot: SpatialSlot,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0)
    ): List<SpatialPanelState> {
        val updated = panels.map { panel ->
            if (panel.type == panelType) {
                val targetDist = if (slot == SpatialSlot.TOP_CENTER) 1.65 else 1.60
                val (pos, rot, cl) = poseFromCylindrical(
                    azimuthDeg = slot.azimuthDeg,
                    elevationDeg = slot.elevationDeg,
                    distanceMeters = targetDist,
                    headOrigin = headOrigin
                )
                panel.copy(
                    position = pos,
                    rotation = rot,
                    azimuthDeg = cl.first,
                    elevationDeg = cl.second,
                    distanceMeters = cl.third,
                    isPinned = true,
                    opacity = 1.0,
                    scale = 1.0
                )
            } else {
                panel
            }
        }
        return resolveCollisions(updated, headOrigin)
    }

    /**
     * Generates a complete spatial workspace layout for a named [SpatialPreset].
     */
    fun applyPreset(
        panels: List<SpatialPanelState>,
        preset: SpatialPreset,
        headOrigin: Vec3 = Vec3(0.0, comfortZone.eyeHeightMeters, 0.0)
    ): List<SpatialPanelState> {
        return when (preset) {
            SpatialPreset.CODING_WORKSPACE -> {
                val configured = panels.map { panel ->
                    val (az, el, dist) = when (panel.type) {
                        SpatialPanelType.DOCS_VIEWER -> Triple(-38.0, 0.0, 1.75)
                        SpatialPanelType.CONCEPT_GRAPH -> Triple(0.0, 0.0, 1.70)
                        SpatialPanelType.AI_TUTOR -> Triple(38.0, 0.0, 1.75)
                        SpatialPanelType.SPATIAL_TIMER -> Triple(0.0, 15.0, 1.65)
                        SpatialPanelType.VOICE_NOTES -> Triple(34.0, -14.0, 1.65)
                    }
                    val (pos, rot, cl) = poseFromCylindrical(az, el, dist, headOrigin)
                    panel.copy(
                        position = pos,
                        rotation = rot,
                        azimuthDeg = cl.first,
                        elevationDeg = cl.second,
                        distanceMeters = cl.third,
                        isFocused = panel.type == SpatialPanelType.CONCEPT_GRAPH,
                        opacity = 1.0,
                        scale = 1.0
                    )
                }
                resolveCollisions(configured, headOrigin)
            }

            SpatialPreset.DEEP_FOCUS -> {
                val base = applyPreset(panels, SpatialPreset.CODING_WORKSPACE, headOrigin)
                val focusTarget = base.firstOrNull { it.type == SpatialPanelType.AI_TUTOR }
                    ?: base.firstOrNull()
                if (focusTarget != null) {
                    applyFocusMode(base, focusTarget.id, headOrigin)
                } else {
                    base
                }
            }

            SpatialPreset.STUDY_ARC -> {
                val mainRow = panels.filter { it.type != SpatialPanelType.SPATIAL_TIMER }
                val timer = panels.filter { it.type == SpatialPanelType.SPATIAL_TIMER }
                val arrangedMain = arrangeCylindricalArc(
                    panels = mainRow,
                    radiusMeters = 1.85,
                    centerAzimuthDeg = 0.0,
                    elevationDeg = -1.0,
                    headOrigin = headOrigin
                )
                val arrangedTimer = timer.map { t ->
                    val (pos, rot, cl) = poseFromCylindrical(0.0, 15.0, 1.60, headOrigin)
                    t.copy(
                        position = pos,
                        rotation = rot,
                        azimuthDeg = cl.first,
                        elevationDeg = cl.second,
                        distanceMeters = cl.third,
                        isFocused = false,
                        opacity = 1.0,
                        scale = 1.0
                    )
                }
                arrangedMain + arrangedTimer
            }

            SpatialPreset.BRAINSTORM_RING -> {
                arrangeCylindricalArc(
                    panels = panels,
                    radiusMeters = 2.05,
                    centerAzimuthDeg = 0.0,
                    elevationDeg = 2.0,
                    headOrigin = headOrigin
                )
            }
        }
    }

    /**
     * Smoothly interpolates between two layout snapshots using cubic smoothstep easing.
     */
    fun interpolateLayouts(
        from: List<SpatialPanelState>,
        to: List<SpatialPanelState>,
        rawT: Double
    ): List<SpatialPanelState> {
        val clampedT = rawT.coerceIn(0.0, 1.0)
        val easedT = clampedT * clampedT * (3.0 - 2.0 * clampedT)
        val fromById = from.associateBy { it.id }

        return to.map { target ->
            val start = fromById[target.id] ?: return@map target
            target.copy(
                position = Vec3.lerp(start.position, target.position, easedT),
                rotation = EulerAngles.lerp(start.rotation, target.rotation, easedT),
                azimuthDeg = start.azimuthDeg + (target.azimuthDeg - start.azimuthDeg) * easedT,
                elevationDeg = start.elevationDeg + (target.elevationDeg - start.elevationDeg) * easedT,
                distanceMeters = start.distanceMeters + (target.distanceMeters - start.distanceMeters) * easedT,
                opacity = start.opacity + (target.opacity - start.opacity) * easedT,
                scale = start.scale + (target.scale - start.scale) * easedT
            )
        }
    }

    /**
     * Returns the horizontal angular width in degrees subtended by a panel at [distanceMeters].
     */
    fun panelAngularWidthDeg(widthMeters: Double, distanceMeters: Double): Double {
        val safeDist = max(0.25, distanceMeters)
        return 2.0 * radToDeg(atan2(widthMeters / 2.0, safeDist))
    }

    companion object {
        /**
         * Creates the default set of 5 SpatialFlow floating panels.
         */
        fun defaultPanels(): List<SpatialPanelState> = listOf(
            SpatialPanelState(
                id = "panel-docs",
                type = SpatialPanelType.DOCS_VIEWER,
                position = Vec3.ZERO,
                rotation = EulerAngles(0.0, 0.0)
            ),
            SpatialPanelState(
                id = "panel-graph",
                type = SpatialPanelType.CONCEPT_GRAPH,
                position = Vec3.ZERO,
                rotation = EulerAngles(0.0, 0.0)
            ),
            SpatialPanelState(
                id = "panel-tutor",
                type = SpatialPanelType.AI_TUTOR,
                position = Vec3.ZERO,
                rotation = EulerAngles(0.0, 0.0)
            ),
            SpatialPanelState(
                id = "panel-timer",
                type = SpatialPanelType.SPATIAL_TIMER,
                position = Vec3.ZERO,
                rotation = EulerAngles(0.0, 0.0)
            ),
            SpatialPanelState(
                id = "panel-notes",
                type = SpatialPanelType.VOICE_NOTES,
                position = Vec3.ZERO,
                rotation = EulerAngles(0.0, 0.0)
            )
        )
    }
}
