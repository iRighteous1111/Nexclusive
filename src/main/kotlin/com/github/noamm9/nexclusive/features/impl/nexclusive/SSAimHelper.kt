package com.github.noamm9.nexclusive.features.impl.nexclusive

import com.github.noamm9.config.types.ColorSetting
import com.github.noamm9.config.types.DropdownSetting
import com.github.noamm9.config.types.SliderSetting
import com.github.noamm9.config.types.ToggleSetting
import com.github.noamm9.event.impl.BlockChangeEvent
import com.github.noamm9.event.impl.MouseClickEvent
import com.github.noamm9.event.impl.PlayerInteractEvent
import com.github.noamm9.event.impl.RenderOverlayEvent
import com.github.noamm9.event.impl.RenderWorldEvent
import com.github.noamm9.event.impl.WorldChangeEvent
import com.github.noamm9.event.priority.EventPriority
import com.github.noamm9.features.Feature
import com.github.noamm9.features.impl.floor7.devices.SimonSays
import com.github.noamm9.nexclusive.features.impl.nexclusive.ss.*
import com.github.noamm9.nexclusive.utils.ProjectionUtils
import com.github.noamm9.nexclusive.utils.SimonSaysBridge
import com.github.noamm9.nexclusive.utils.render.CircleRenderer
import com.github.noamm9.nexclusive.utils.render.CircleRenderer.drawAimCircle
import com.github.noamm9.utils.equalsOneOf
import com.github.noamm9.utils.location.LocationUtils
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import java.awt.Color

object SSAimHelper: Feature(
    name = "SS Aim Helper",
    description = "Assists with Simon Says device solving using customizable aim modes."
) {
    private val mode by DropdownSetting("Mode", 0, listOf("Classic Helper", "Threshold Lock", "Stop Movement", "Redirect Mode"))

    val classicRotationSpeed by SliderSetting("Rotation Speed", 12.0, 1.0, 50.0, 0.5).section("Classic Helper").showIf { mode.value == 0 }

    val lockThreshold by SliderSetting("Lock Threshold", 3.5, 0.5, 10.0, 0.5, "px").section("Threshold Lock").showIf { mode.value == 1 }
    val lockDelay by SliderSetting("Lock Delay", 30, 0, 200, 5, "ms").showIf { mode.value == 1 }
    val thresholdRotationSpeed by SliderSetting("Rotation Speed", 15.0, 1.0, 50.0, 0.5).showIf { mode.value == 1 }

    val stopDuration by SliderSetting("Stop Duration", 200, 20, 1000, 10, "ms").section("Stop Movement").showIf { mode.value == 2 }
    val stopDelay by SliderSetting("Stop Delay", 10, 0, 200, 5, "ms").showIf { mode.value == 2 }

    val speedMultiplier by SliderSetting("Speed Multiplier", 3.0, 0.5, 10.0, 0.5, "x").section("Redirect Mode").showIf { mode.value == 3 }
    val detailedSettings by ToggleSetting("Detailed Settings", false).showIf { mode.value == 3 }
    val holdDelay by SliderSetting("Hold Delay", 0, 0, 30, 1, "ms").showIf { mode.value == 3 && detailedSettings.value }
    val minimumSpeed by SliderSetting("Minimum Speed", 0.0, 0.0, 300.0, 5.0, "°/s").showIf { mode.value == 3 && detailedSettings.value }
    val maxSpeed by SliderSetting("Max Speed", 1200.0, 100.0, 3000.0, 50.0, "°/s").showIf { mode.value == 3 && detailedSettings.value }

    val helperRadius by SliderSetting("Helper Radius", 80, 10, 300, 5, "px").section("Aim Radius").showIf { mode.value != 2 }
    private val drawCircle by ToggleSetting("Draw Circle", true).showIf { mode.value != 2 }
    private val circleColor by ColorSetting("Circle Color", Color(0, 255, 255), true).showIf { mode.value != 2 && drawCircle.value }
    val dontAssistFirstClick by ToggleSetting("Dont assist first click", false)
    val aimingOffset by SliderSetting("Aiming Offset", 100, 20, 100, 5, "%")

    private val onlyCorrectButtons by ToggleSetting("Only Correct Buttons", false)
        .withDescription("Only renders the correct Simon Says buttons and hides all other buttons on the board.")
        .section("Buttons")
    private val hideWrongHitboxes by ToggleSetting("Hide Wrong Hitboxes", false)
        .withDescription("Also hides the hitboxes of wrong and unused Simon Says buttons.")
        .showIf { onlyCorrectButtons.value }

    @Volatile private var hideButtonsActive = false
    @Volatile private var hideHitboxesActive = false
    @Volatile private var visibleButtonMask = 0

    private val modes: Array<SSMode> = arrayOf(ClassicMode, ThresholdMode, StopMovementMode, RedirectMode)
    private val currentMode get() = modes.getOrNull(mode.value)

    private var hasAimed = false
    private var isTurnStateDirty = false
    private var lastFrameTime = 0L

    val isThresholdLocking get() = ThresholdMode.isLocking

    @JvmStatic
    fun getButtonRenderState(x: Int, y: Int, z: Int, original: BlockState): BlockState {
        if (! hideButtonsActive) return original
        if (original.block != Blocks.STONE_BUTTON) return original
        val bit = SimonSaysBridge.buttonBit(x, y, z)
        if (bit == 0) return original
        return if ((visibleButtonMask and bit) != 0) original else Blocks.AIR.defaultBlockState()
    }

    @JvmStatic
    fun shouldHideButtonHitbox(pos: BlockPos): Boolean {
        if (! hideHitboxesActive) return false
        val bit = SimonSaysBridge.buttonBit(pos.x, pos.y, pos.z)
        if (bit == 0) return false
        return (visibleButtonMask and bit) == 0
    }

    fun shouldSuppressMouseInput(dx: Double, dy: Double): Boolean {
        if (! enabled || mc.gui.screen() != null || ! SimonSays.enabled || ! SimonSaysBridge.isAtSSDevice() || ! SimonSaysBridge.isDeviceInClickingPhase()) {
            resetTurnState()
            return false
        }

        if (dontAssistFirstClick.value && SimonSaysBridge.isFirstButton) return false

        val targetButton = SimonSaysBridge.getValidButton() ?: return false
        if (SimonSaysBridge.isCurrentTargetClicked()) {
            resetTurnState()
            return false
        }

        isTurnStateDirty = true
        val inTarget = SimonSaysBridge.isInTargetArea(targetButton, aimingOffset.value)
        return currentMode?.shouldSuppressMouseInput(dx, dy, targetButton, inTarget, hasAimed) ?: false
    }

    override fun init() {
        onlyCorrectButtons.onChange { updateButtonVisibility() }
        hideWrongHitboxes.onChange { updateButtonVisibility() }

        register<WorldChangeEvent> {
            resetAimState()
            updateButtonVisibility()
        }

        register<BlockChangeEvent>(EventPriority.LOW) {
            if (LocationUtils.F7Phase != 3) return@register
            if (event.pos.x !in 110 .. 111 || event.pos.y !in SimonSaysBridge.GRID_Y || event.pos.z !in SimonSaysBridge.GRID_Z) return@register
            updateButtonVisibility()
        }

        register<PlayerInteractEvent.RIGHT_CLICK.BLOCK> {
            if (! SimonSays.enabled || ! SimonSaysBridge.isAtSSDevice()) return@register
            val current = SimonSaysBridge.getValidButton() ?: return@register
            if (event.pos == current) onTargetClicked()
        }

        register<PlayerInteractEvent.RIGHT_CLICK.BLOCK>(EventPriority.LOW) {
            if (LocationUtils.F7Phase == 3) updateButtonVisibility()
        }

        register<PlayerInteractEvent.LEFT_CLICK.BLOCK>(EventPriority.LOW) {
            if (LocationUtils.F7Phase == 3) updateButtonVisibility()
        }

        register<MouseClickEvent> {
            if (! SimonSays.enabled || ! SimonSaysBridge.isAtSSDevice() || event.action != InputConstants.PRESS) return@register
            if (event.button.equalsOneOf(InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.MOUSE_BUTTON_LEFT)) {
                val current = SimonSaysBridge.getValidButton() ?: return@register
                if (SimonSaysBridge.isLookingAtButton(current)) onTargetClicked()
            }
        }

        register<RenderOverlayEvent> {
            if (! SimonSays.enabled || mode.value == 2 || ! drawCircle.value) return@register
            if (mc.gui.screen() != null || ! SimonSaysBridge.isAtSSDevice()) return@register
            event.drawAimCircle(helperRadius.value, circleColor.value)
        }

        register<RenderWorldEvent> {
            updateButtonVisibility()
            if (mc.gui.screen() != null || ! SimonSays.enabled || ! SimonSaysBridge.isAtSSDevice()) return@register
            if (! SimonSaysBridge.isDeviceInClickingPhase()) return@register resetAimState()

            val targetButton = SimonSaysBridge.getValidButton() ?: return@register resetAimState()

            val now = System.currentTimeMillis()
            val dt = if (lastFrameTime == 0L) 0.016 else ((now - lastFrameTime) / 1000.0).coerceIn(0.001, 0.05)
            lastFrameTime = now

            if (SimonSaysBridge.updateTarget(targetButton)) {
                hasAimed = false
                resetTurnState()
            }

            val inTarget = SimonSaysBridge.isInTargetArea(targetButton, aimingOffset.value)

            if (inTarget && (mc.options.keyUse.isDown || mc.options.keyAttack.isDown)) {
                onTargetClicked()
                return@register
            }

            if (SimonSaysBridge.isCurrentTargetClicked()) {
                hasAimed = false
                resetTurnState()
                return@register
            }

            if (dontAssistFirstClick.value && SimonSaysBridge.isFirstButton) return@register

            if (hasAimed && mode.value != 1) return@register

            val targetVec = SimonSaysBridge.getTargetPoint(targetButton)

            if (mode.value != 2) {
                val screenPos = ProjectionUtils.worldToScreen(targetVec) ?: return@register resetTurnState()
                if (! CircleRenderer.isInsideCircle(screenPos, helperRadius.value)) return@register resetTurnState()
            }

            isTurnStateDirty = true
            currentMode?.onRender(dt, targetButton, targetVec, inTarget, hasAimed) {
                hasAimed = true
            }
        }
    }

    override fun onEnable() {
        super.onEnable()
        updateButtonVisibility()
    }

    override fun onDisable() {
        super.onDisable()
        resetAimState()
        updateButtonVisibility()
    }

    private fun updateButtonVisibility() {
        val nextHideButtons = enabled && onlyCorrectButtons.value && SimonSays.enabled && LocationUtils.F7Phase == 3
        val nextHideHitboxes = nextHideButtons && hideWrongHitboxes.value
        val nextMask = if (nextHideButtons) SimonSaysBridge.getSolutionButtonMask() else 0

        val renderChanged = nextHideButtons != hideButtonsActive || nextMask != visibleButtonMask
        hideButtonsActive = nextHideButtons
        hideHitboxesActive = nextHideHitboxes
        visibleButtonMask = nextMask

        if (renderChanged) invalidateSSButtons()
    }

    @Suppress("UNNECESSARY_SAFE_CALL")
    private fun invalidateSSButtons() {
        if (mc.level == null) return
        mc.levelExtractor?.setBlocksDirty(110, 120, 92, 110, 123, 95)
    }

    private fun onTargetClicked() {
        SimonSaysBridge.markTargetClicked()
        hasAimed = false
        resetTurnState()
    }

    private fun resetTurnState() {
        if (! isTurnStateDirty) return
        isTurnStateDirty = false
        for (m in modes) m.reset()
    }

    private fun resetAimState() {
        hasAimed = false
        lastFrameTime = 0L
        isTurnStateDirty = true
        resetTurnState()
        SimonSaysBridge.resetPhase()
    }
}
