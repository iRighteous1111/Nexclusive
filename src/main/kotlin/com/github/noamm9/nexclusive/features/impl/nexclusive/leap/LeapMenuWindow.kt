package com.github.noamm9.nexclusive.features.impl.nexclusive.leap

import com.github.noamm9.NoammAddons.mc
import com.github.noamm9.config.ConfigHolder
import com.github.noamm9.features.Feature
import com.github.noamm9.ui.clickgui.components.FeatureConfigWindow
import com.github.noamm9.ui.utils.Resolution
import com.github.noamm9.utils.dungeons.DungeonPlayer
import com.github.noamm9.utils.dungeons.enums.DungeonClass
import net.minecraft.client.gui.GuiGraphicsExtractor

class LeapMenuWindow(feature: Feature): FeatureConfigWindow(feature) {
    override val previewWidth = 240f
    override val defaultHeight = 300f
    override val minHeight = 200f
    override val useSidebar = true

    private var selectedTargetSetting: ConfigHolder<*>? = null
    private var lastBossSection = LeapMenuFeatures.selectedBossIndex
    private var wasLeftDown = false

    private val mockPlayers = mapOf(
        DungeonClass.Archer to DungeonPlayer("Archer", DungeonClass.Archer, 50),
        DungeonClass.Mage to DungeonPlayer("Mage", DungeonClass.Mage, 50),
        DungeonClass.Berserk to DungeonPlayer("Berserk", DungeonClass.Berserk, 50),
        DungeonClass.Healer to DungeonPlayer("Healer", DungeonClass.Healer, 50),
        DungeonClass.Tank to DungeonPlayer("Tank", DungeonClass.Tank, 50)
    )

    override fun drawPreview(context: GuiGraphicsExtractor, x: Float, y: Float, width: Float, height: Float) {
        updateSelectedSetting()

        val currentBoss = LeapMenuFeatures.selectedBossIndex
        if (currentBoss != lastBossSection) {
            lastBossSection = currentBoss
            selectedTargetSetting = LeapMenuFeatures.defaultTargetSettingForBoss(currentBoss)
        }

        val state = LeapMenuFeatures.resolvePreview(selectedTargetSetting)
        val previewPlayers = buildPreviewPlayers(state.targetClasses)
        val targetIndices = if (state.melodyOnly) setOf(0)
        else previewPlayers.mapIndexedNotNull { i, p -> if (p.clazz in state.targetClasses) i else null }.toSet()

        LeapMenuFeatures.renderPreview(
            ctx = context,
            x = x,
            y = y,
            width = width,
            height = height,
            label = state.label,
            players = previewPlayers,
            targetIndices = targetIndices,
            melodyIndex = if (state.melodyOnly) 0 else - 1
        )
    }

    private fun updateSelectedSetting() {
        val leftDown = mc.mouseHandler.isLeftPressed
        val clicked = leftDown && ! wasLeftDown
        wasLeftDown = leftDown
        if (! clicked) return

        val mx = Resolution.getMouseX()
        val my = Resolution.getMouseY()
        val clickedSetting = settings.firstOrNull { w ->
            w.config.visibility() &&
                mx >= w.x && mx <= w.x + w.width &&
                my >= w.y && my <= w.y + w.height
        }?.config ?: return

        if (LeapMenuFeatures.isTargetSetting(clickedSetting)) {
            selectedTargetSetting = clickedSetting
        } else if (selectedTargetSetting != null) {
            val state = LeapMenuFeatures.resolvePreview(selectedTargetSetting)
            if (state.targetClasses.isEmpty() && ! state.melodyOnly) selectedTargetSetting = null
        }
    }

    private fun buildPreviewPlayers(targetClasses: Set<DungeonClass>): List<DungeonPlayer> {
        val ordered = LinkedHashSet<DungeonClass>(4)
        for (c in targetClasses) if (ordered.size < 4 && c in mockPlayers) ordered.add(c)
        for (c in mockPlayers.keys) if (ordered.size < 4) ordered.add(c)
        return ordered.mapNotNull(mockPlayers::get)
    }
}
