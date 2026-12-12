package com.spatialflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spatialflow.agent.SpatialAgentController
import com.spatialflow.spatial.SpatialLayoutEngine
import com.spatialflow.spatial.SpatialPanelState
import com.spatialflow.spatial.SpatialPanelType
import com.spatialflow.spatial.SpatialPreset
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * SpatialFlow entry point for PICO Spatial OS / PICO Emulator.
 *
 * Renders the spatial control HUD and panel telemetry wired directly to
 * [SpatialLayoutEngine] and [SpatialAgentController]. When bound to PICO Spatial SDK
 * multi-panel APIs, each [SpatialPanelState] drives a native 3D floating panel pose
 * (position in meters + Y-X-Z Euler rotation facing the user).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layoutEngine = SpatialLayoutEngine()
        val agentController = SpatialAgentController(layoutEngine)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF38BDF8),
                    secondary = Color(0xFF818CF8),
                    background = Color(0xFF070B14),
                    surface = Color(0xFF0F172A)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SpatialFlowScreen(agentController = agentController)
                }
            }
        }
    }
}

@Composable
fun SpatialFlowScreen(agentController: SpatialAgentController) {
    var state by remember { mutableStateOf(agentController.snapshot()) }
    var commandInput by remember { mutableStateOf("") }

    // 1 Hz countdown tick for the Spatial Focus Timer
    LaunchedEffect(state.timerRunning) {
        while (state.timerRunning && state.timerRemainingSeconds > 0) {
            delay(1000L)
            state = agentController.tickTimer()
        }
    }

    val quickCommands = listOf(
        "arrange coding workspace",
        "deep focus",
        "study arc",
        "brainstorm ring",
        "pin docs left",
        "start 25m focus",
        "focus tutor",
        "note: verify 90Hz passthrough"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
            .padding(20.dp)
    ) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "SPATIALFLOW // PICO XR",
                    color = Color(0xFF38BDF8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
                Text(
                    text = "AI Spatial Focus & Knowledge Canvas",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            TimerPill(
                seconds = state.timerRemainingSeconds,
                running = state.timerRunning
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Agent Feedback Banner
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111C33)),
            border = BorderStroke(1.dp, Color(0xFF1E3A5F)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "AGENT STATUS • PRESET: ${state.activePreset.displayName.uppercase(Locale.US)}",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = state.spokenFeedback,
                    color = Color(0xFFE2E8F0),
                    fontSize = 14.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Natural Language / Voice Command Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Try: \"arrange coding workspace\", \"pin docs left\", \"start 25m focus\"",
                        color = Color(0xFF64748B),
                        fontSize = 13.sp
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                )
            )
            Button(
                onClick = {
                    if (commandInput.isNotBlank()) {
                        state = agentController.execute(commandInput)
                        commandInput = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
            ) {
                Text("Run", color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick Agent Command Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickCommands.forEach { cmd ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1E293B),
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier.clickable {
                        state = agentController.execute(cmd)
                    }
                ) {
                    Text(
                        text = cmd,
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Active 3D Spatial Panels List (tap any panel to pinch-focus it in 3D space)
        Text(
            text = "3D SPATIAL PANELS (TAP TO FOCUS • COMFORT FOV ±58°)",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.panels, key = { it.id }) { panel ->
                SpatialPanelRow(
                    panel = panel,
                    latestNote = state.notes.firstOrNull(),
                    onFocusClick = {
                        val focusCmd = when (panel.type) {
                            SpatialPanelType.AI_TUTOR -> "focus tutor"
                            SpatialPanelType.CONCEPT_GRAPH -> "focus concept graph"
                            SpatialPanelType.SPATIAL_TIMER -> "focus timer"
                            SpatialPanelType.VOICE_NOTES -> "focus notes"
                            SpatialPanelType.DOCS_VIEWER -> "focus docs"
                        }
                        state = agentController.execute(focusCmd)
                    }
                )
            }
        }
    }
}

@Composable
private fun TimerPill(seconds: Int, running: Boolean) {
    val mins = seconds / 60
    val secs = seconds % 60
    val formatted = String.format(Locale.US, "%02d:%02d", mins, secs)
    val bg = if (running) Color(0xFF064E3B) else Color(0xFF1E293B)
    val border = if (running) Color(0xFF10B981) else Color(0xFF334155)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border)
    ) {
        Text(
            text = if (running) "FOCUS $formatted" else "TIMER $formatted",
            color = Color.White,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SpatialPanelRow(
    panel: SpatialPanelState,
    latestNote: String?,
    onFocusClick: () -> Unit
) {
    val borderColor = when {
        panel.isFocused -> Color(0xFF38BDF8)
        panel.isPinned -> Color(0xFF818CF8)
        else -> Color(0xFF1E293B)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onFocusClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (panel.isFocused) Color(0xFF0F253D) else Color(0xFF0F172A)
        ),
        border = BorderStroke(if (panel.isFocused) 1.5.dp else 1.dp, borderColor),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = panel.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                val badge = when {
                    panel.isFocused -> "FOCUSED"
                    panel.isPinned -> "PINNED"
                    else -> "ARC"
                }
                Text(
                    text = badge,
                    color = borderColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            val poseText = String.format(
                Locale.US,
                "pos=(%.2fm, %.2fm, %.2fm)  yaw=%.1f°  az=%.1f°  el=%.1f°  dist=%.2fm",
                panel.position.x,
                panel.position.y,
                panel.position.z,
                panel.rotation.yawDeg,
                panel.azimuthDeg,
                panel.elevationDeg,
                panel.distanceMeters
            )
            Text(
                text = poseText,
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )

            if (panel.type == SpatialPanelType.VOICE_NOTES && !latestNote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Latest note: $latestNote",
                    color = Color(0xFFBAE6FD),
                    fontSize = 12.sp
                )
            }
        }
    }
}
