package com.spatialflow.agent

import com.spatialflow.spatial.SpatialLayoutEngine
import com.spatialflow.spatial.SpatialPanelState
import com.spatialflow.spatial.SpatialPanelType
import com.spatialflow.spatial.SpatialPreset
import com.spatialflow.spatial.SpatialSlot

/**
 * Structured intents parsed from natural-language voice or text commands.
 */
sealed class AgentIntent {
    data class ApplyPreset(val preset: SpatialPreset) : AgentIntent()
    data class PinPanel(val panelType: SpatialPanelType, val slot: SpatialSlot) : AgentIntent()
    data class FocusPanel(val panelType: SpatialPanelType) : AgentIntent()
    data class StartTimer(val durationSeconds: Int) : AgentIntent()
    data class AddVoiceNote(val noteText: String) : AgentIntent()
    data object RecenterWorkspace : AgentIntent()
    data class Unknown(val rawUtterance: String) : AgentIntent()
}

/**
 * Deterministic result returned after executing a spatial agent command.
 */
data class AgentCommandResult(
    val intent: AgentIntent,
    val spokenFeedback: String,
    val panels: List<SpatialPanelState>,
    val activePreset: SpatialPreset,
    val timerRemainingSeconds: Int,
    val timerRunning: Boolean,
    val notes: List<String>
)

/**
 * AI Agent intent parser & deterministic spatial command executor for SpatialFlow.
 *
 * Maps natural-language / voice utterances (e.g., "arrange coding workspace",
 * "pin docs left", "start 25m focus", "focus tutor", "note: check PICO hand tracking")
 * directly to verified 3D panel transforms via [SpatialLayoutEngine].
 */
class SpatialAgentController(
    private val layoutEngine: SpatialLayoutEngine = SpatialLayoutEngine()
) {
    private var currentPreset: SpatialPreset = SpatialPreset.CODING_WORKSPACE
    private var currentPanels: List<SpatialPanelState> =
        layoutEngine.applyPreset(SpatialLayoutEngine.defaultPanels(), currentPreset)
    private var timerSeconds: Int = 25 * 60
    private var isTimerRunning: Boolean = false
    private val voiceNotes: MutableList<String> = mutableListOf(
        "SpatialFlow initialized in PICO 90Hz passthrough mode."
    )

    fun snapshot(): AgentCommandResult = AgentCommandResult(
        intent = AgentIntent.ApplyPreset(currentPreset),
        spokenFeedback = "Ready in ${currentPreset.displayName} layout.",
        panels = currentPanels,
        activePreset = currentPreset,
        timerRemainingSeconds = timerSeconds,
        timerRunning = isTimerRunning,
        notes = voiceNotes.toList()
    )

    /**
     * Parses a natural-language utterance into a structured [AgentIntent].
     */
    fun parseIntent(utterance: String): AgentIntent {
        val trimmed = utterance.trim()
        val lower = trimmed.lowercase()

        if (trimmed.isEmpty()) return AgentIntent.Unknown(utterance)

        // 1. Voice notes ("note: ...", "add note ...")
        if (lower.startsWith("note:") || lower.startsWith("add note")) {
            val content = trimmed
                .replaceFirst(Regex("^(?i)(add\\s+note:?|note:)\\s*"), "")
                .trim()
            if (content.isNotEmpty()) return AgentIntent.AddVoiceNote(content)
        }

        // 2. Timer / Focus duration ("start 25m focus", "start 15 minute timer", "pomodoro")
        if (lower.contains("timer") || lower.contains("pomodoro") ||
            Regex("\\b\\d+\\s*(m|min|mins|minute|minutes|s|sec|secs|second|seconds)\\b").containsMatchIn(lower)
        ) {
            val minutesMatch = Regex("(\\d+)\\s*(m|min|mins|minute|minutes)\\b").find(lower)
            val secondsMatch = Regex("(\\d+)\\s*(s|sec|secs|second|seconds)\\b").find(lower)
            val durationSec = when {
                minutesMatch != null -> minutesMatch.groupValues[1].toInt() * 60
                secondsMatch != null -> secondsMatch.groupValues[1].toInt()
                else -> 25 * 60
            }.coerceIn(10, 180 * 60)
            return AgentIntent.StartTimer(durationSec)
        }

        // 3. Pin panel to slot ("pin docs left", "move tutor right", "place timer top")
        if (lower.contains("pin") || lower.contains("move") || lower.contains("place")) {
            val panelType = extractPanelType(lower)
            val slot = extractSlot(lower)
            if (panelType != null && slot != null) {
                return AgentIntent.PinPanel(panelType, slot)
            }
        }

        // 4. Layout presets ("arrange coding workspace", "deep focus", "study arc", "brainstorm ring")
        if (lower.contains("coding")) return AgentIntent.ApplyPreset(SpatialPreset.CODING_WORKSPACE)
        if (lower.contains("deep focus") || lower == "focus mode") {
            return AgentIntent.ApplyPreset(SpatialPreset.DEEP_FOCUS)
        }
        if (lower.contains("study")) return AgentIntent.ApplyPreset(SpatialPreset.STUDY_ARC)
        if (lower.contains("brainstorm") || lower.contains("ring")) {
            return AgentIntent.ApplyPreset(SpatialPreset.BRAINSTORM_RING)
        }

        // 5. Focus specific panel ("focus tutor", "bring concept graph forward")
        if (lower.contains("focus") || lower.contains("bring") || lower.contains("zoom")) {
            val panelType = extractPanelType(lower)
            if (panelType != null) return AgentIntent.FocusPanel(panelType)
        }

        // 6. Recenter workspace
        if (lower.contains("recenter") || lower.contains("reset")) {
            return AgentIntent.RecenterWorkspace
        }

        return AgentIntent.Unknown(utterance)
    }

    /**
     * Executes a natural-language command and returns the updated 3D spatial state.
     */
    fun execute(utterance: String): AgentCommandResult {
        val intent = parseIntent(utterance)
        val feedback = when (intent) {
            is AgentIntent.ApplyPreset -> {
                currentPreset = intent.preset
                currentPanels = layoutEngine.applyPreset(currentPanels, intent.preset)
                "Arranged ${intent.preset.displayName} layout within comfortable 116° FOV."
            }

            is AgentIntent.PinPanel -> {
                currentPanels = layoutEngine.pinPanelToSlot(currentPanels, intent.panelType, intent.slot)
                "Pinned ${intent.panelType.defaultTitle} to ${intent.slot.name.lowercase().replace('_', ' ')}."
            }

            is AgentIntent.FocusPanel -> {
                val target = currentPanels.firstOrNull { it.type == intent.panelType }
                if (target != null) {
                    currentPanels = layoutEngine.applyFocusMode(currentPanels, target.id)
                    "Brought ${intent.panelType.defaultTitle} to foreground focus (1.25m)."
                } else {
                    "Panel ${intent.panelType.defaultTitle} not found."
                }
            }

            is AgentIntent.StartTimer -> {
                timerSeconds = intent.durationSeconds
                isTimerRunning = true
                // Also transition into Deep Focus so distractions recede
                currentPreset = SpatialPreset.DEEP_FOCUS
                val timerPanel = currentPanels.firstOrNull { it.type == SpatialPanelType.SPATIAL_TIMER }
                currentPanels = layoutEngine.applyPreset(currentPanels, SpatialPreset.DEEP_FOCUS)
                val mins = intent.durationSeconds / 60
                val secs = intent.durationSeconds % 60
                val label = if (secs == 0) "${mins}m" else "${mins}m ${secs}s"
                if (timerPanel != null) {
                    "Started $label focus timer and activated Deep Focus layout."
                } else {
                    "Started $label focus timer."
                }
            }

            is AgentIntent.AddVoiceNote -> {
                voiceNotes.add(0, intent.noteText)
                val notesPanel = currentPanels.firstOrNull { it.type == SpatialPanelType.VOICE_NOTES }
                if (notesPanel != null) {
                    currentPanels = layoutEngine.applyFocusMode(currentPanels, notesPanel.id)
                }
                "Saved voice note: \"${intent.noteText}\"."
            }

            AgentIntent.RecenterWorkspace -> {
                currentPanels = layoutEngine.applyPreset(currentPanels, currentPreset)
                "Recentered all panels to user head pose."
            }

            is AgentIntent.Unknown -> {
                "Command not recognized. Try: \"arrange coding workspace\", \"pin docs left\", or \"start 25m focus\"."
            }
        }

        return AgentCommandResult(
            intent = intent,
            spokenFeedback = feedback,
            panels = currentPanels,
            activePreset = currentPreset,
            timerRemainingSeconds = timerSeconds,
            timerRunning = isTimerRunning,
            notes = voiceNotes.toList()
        )
    }

    /**
     * Advances the focus timer by 1 second when active.
     */
    fun tickTimer(): AgentCommandResult {
        if (isTimerRunning && timerSeconds > 0) {
            timerSeconds -= 1
            if (timerSeconds == 0) {
                isTimerRunning = false
            }
        }
        return snapshot()
    }

    private fun extractPanelType(lower: String): SpatialPanelType? = when {
        lower.contains("tutor") || lower.contains("ai") -> SpatialPanelType.AI_TUTOR
        lower.contains("graph") || lower.contains("concept") -> SpatialPanelType.CONCEPT_GRAPH
        lower.contains("timer") || lower.contains("clock") -> SpatialPanelType.SPATIAL_TIMER
        lower.contains("note") -> SpatialPanelType.VOICE_NOTES
        lower.contains("doc") || lower.contains("reference") -> SpatialPanelType.DOCS_VIEWER
        else -> null
    }

    private fun extractSlot(lower: String): SpatialSlot? = when {
        lower.contains("left") -> SpatialSlot.LEFT
        lower.contains("right") && lower.contains("bottom") -> SpatialSlot.BOTTOM_RIGHT
        lower.contains("right") -> SpatialSlot.RIGHT
        lower.contains("top") || lower.contains("above") -> SpatialSlot.TOP_CENTER
        lower.contains("center") || lower.contains("front") -> SpatialSlot.CENTER
        else -> null
    }
}
