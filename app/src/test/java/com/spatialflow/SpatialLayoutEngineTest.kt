package com.spatialflow

import com.spatialflow.agent.AgentIntent
import com.spatialflow.agent.SpatialAgentController
import com.spatialflow.spatial.ComfortZoneConfig
import com.spatialflow.spatial.EulerAngles
import com.spatialflow.spatial.SpatialLayoutEngine
import com.spatialflow.spatial.SpatialPanelState
import com.spatialflow.spatial.SpatialPanelType
import com.spatialflow.spatial.SpatialPreset
import com.spatialflow.spatial.SpatialSlot
import com.spatialflow.spatial.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SpatialLayoutEngineTest {

    private val engine = SpatialLayoutEngine(ComfortZoneConfig())

    @Test
    fun cylindricalArc_positionsPanelsInFrontOfUserAndFacingHead() {
        val panels = SpatialLayoutEngine.defaultPanels().take(3)
        val arranged = engine.arrangeCylindricalArc(panels, radiusMeters = 1.80)

        assertEquals(3, arranged.size)
        arranged.forEach { panel ->
            // Must be in front of user (-Z forward)
            assertTrue("Panel ${panel.id} should be in front of user (z < 0)", panel.position.z < 0.0)
            // Distance should match requested radius within comfort bounds
            assertEquals(1.80, panel.distanceMeters, 0.15)
            // Panel yaw must face back toward user head (yaw = -azimuth)
            assertEquals(-panel.azimuthDeg, panel.rotation.yawDeg, 1e-4)
        }
    }

    @Test
    fun comfortZoneClamping_enforcesFovAndDistanceBounds() {
        val extremePanel = SpatialPanelState(
            id = "extreme",
            type = SpatialPanelType.AI_TUTOR,
            // Behind user, too close, way too high
            position = Vec3(4.0, 5.0, 2.0),
            rotation = EulerAngles(0.0, 0.0)
        )

        val clamped = engine.clampToComfortZone(extremePanel)
        assertTrue(abs(clamped.azimuthDeg) <= engine.comfortZone.maxAzimuthDeg + 1e-6)
        assertTrue(clamped.elevationDeg in engine.comfortZone.minElevationDeg..engine.comfortZone.maxElevationDeg)
        assertTrue(clamped.distanceMeters in engine.comfortZone.minDistanceMeters..engine.comfortZone.maxDistanceMeters)
        assertTrue("Clamped panel must remain in front of user", clamped.position.z < 0.0)
    }

    @Test
    fun collisionAvoidance_separatesOverlappingPanels() {
        val head = Vec3(0.0, engine.comfortZone.eyeHeightMeters, 0.0)
        val (pos, rot, cl) = engine.poseFromCylindrical(0.0, 0.0, 1.75, head)

        val overlapping = listOf(
            SpatialPanelState(
                id = "a",
                type = SpatialPanelType.DOCS_VIEWER,
                position = pos,
                rotation = rot,
                azimuthDeg = cl.first,
                elevationDeg = cl.second,
                distanceMeters = cl.third
            ),
            SpatialPanelState(
                id = "b",
                type = SpatialPanelType.AI_TUTOR,
                position = pos,
                rotation = rot,
                azimuthDeg = cl.first,
                elevationDeg = cl.second,
                distanceMeters = cl.third
            )
        )

        val resolved = engine.resolveCollisions(overlapping, head)
        val a = resolved.first { it.id == "a" }
        val b = resolved.first { it.id == "b" }

        val halfA = engine.panelAngularWidthDeg(a.widthMeters, a.distanceMeters) / 2.0
        val halfB = engine.panelAngularWidthDeg(b.widthMeters, b.distanceMeters) / 2.0
        val separationDeg = abs(b.azimuthDeg - a.azimuthDeg)

        assertTrue(
            "Expected separation >= ${halfA + halfB}, got $separationDeg",
            separationDeg >= halfA + halfB
        )
    }

    @Test
    fun focusMode_bringsTargetForwardAndRecedesOthers() {
        val base = engine.applyPreset(SpatialLayoutEngine.defaultPanels(), SpatialPreset.CODING_WORKSPACE)
        val focused = engine.applyFocusMode(base, "panel-tutor")

        val tutor = focused.first { it.id == "panel-tutor" }
        val docs = focused.first { it.id == "panel-docs" }

        assertTrue(tutor.isFocused)
        assertEquals(engine.comfortZone.focusDistanceMeters, tutor.distanceMeters, 1e-4)
        assertEquals(1.0, tutor.opacity, 1e-4)

        assertFalse(docs.isFocused)
        assertTrue("Peripheral panel should recede farther than focused panel", docs.distanceMeters > tutor.distanceMeters)
        assertTrue("Peripheral panel should dim", docs.opacity < 0.8)
    }

    @Test
    fun presetInterpolation_producesSmoothEndpointsAndMidpoint() {
        val from = engine.applyPreset(SpatialLayoutEngine.defaultPanels(), SpatialPreset.CODING_WORKSPACE)
        val to = engine.applyPreset(SpatialLayoutEngine.defaultPanels(), SpatialPreset.BRAINSTORM_RING)

        val atStart = engine.interpolateLayouts(from, to, 0.0)
        val atMid = engine.interpolateLayouts(from, to, 0.5)
        val atEnd = engine.interpolateLayouts(from, to, 1.0)

        assertEquals(from.first().position.x, atStart.first().position.x, 1e-6)
        assertEquals(to.first().position.x, atEnd.first().position.x, 1e-6)
        assertEquals(
            (from.first().position.x + to.first().position.x) / 2.0,
            atMid.first().position.x,
            1e-6
        )
    }

    @Test
    fun agentController_executesNaturalLanguageSpatialCommands() {
        val controller = SpatialAgentController(engine)

        val codingRes = controller.execute("arrange coding workspace")
        assertEquals(AgentIntent.ApplyPreset(SpatialPreset.CODING_WORKSPACE), codingRes.intent)

        val pinRes = controller.execute("pin docs left")
        assertEquals(AgentIntent.PinPanel(SpatialPanelType.DOCS_VIEWER, SpatialSlot.LEFT), pinRes.intent)
        val docsPanel = pinRes.panels.first { it.type == SpatialPanelType.DOCS_VIEWER }
        assertTrue(docsPanel.isPinned)
        assertTrue("Pinned left panel should have negative azimuth", docsPanel.azimuthDeg < -15.0)

        val timerRes = controller.execute("start 25m focus")
        assertEquals(AgentIntent.StartTimer(25 * 60), timerRes.intent)
        assertTrue(timerRes.timerRunning)
        assertEquals(1500, timerRes.timerRemainingSeconds)

        val noteRes = controller.execute("note: test hand pinch gesture on PICO 4 Ultra")
        assertTrue(noteRes.intent is AgentIntent.AddVoiceNote)
        assertEquals("test hand pinch gesture on PICO 4 Ultra", noteRes.notes.first())
    }
}
