package com.github.noamm9.nexclusive.features.impl.nexclusive.leap

import com.github.noamm9.config.ConfigHolder
import com.github.noamm9.config.types.*
import com.github.noamm9.event.impl.*
import com.github.noamm9.event.priority.EventPriority
import com.github.noamm9.features.Feature
import com.github.noamm9.features.IFeatureWindow
import com.github.noamm9.features.impl.dungeon.leapmenu.GridLeapRenderer
import com.github.noamm9.features.impl.dungeon.leapmenu.LeapMenu
import com.github.noamm9.nexclusive.ui.PlusMinusSetting
import com.github.noamm9.utils.ChatUtils
import com.github.noamm9.utils.MathUtils.aabb
import com.github.noamm9.utils.SoundUtils
import com.github.noamm9.utils.dungeons.DungeonListener
import com.github.noamm9.utils.dungeons.DungeonPlayer
import com.github.noamm9.utils.dungeons.enums.DungeonClass
import com.github.noamm9.utils.equalsOneOf
import com.github.noamm9.utils.location.LocationUtils
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.sounds.SoundEvents
import java.awt.Color

object LeapMenuFeatures: Feature(
    name = "Leap Menu Highlight",
    description = "Enhances Noamm's Leap Menu with boss mode selections, targets, scaling, highlights, and protection.",
    jsonName = "Leap Menu Features"
), IFeatureWindow {
    override fun Feature.createWindow() = LeapMenuWindow(this)

    // 1. Visuals
    private val highlightCorrect by ToggleSetting("Highlight Correct Player", true).section("Visuals")
    private val useClassColor by ToggleSetting("Use Class Color for Highlight", true).showIf { highlightCorrect.value }
    private val customHighlightColor by ColorSetting("Custom Highlight Color", Color(0, 255, 120, 220), true).showIf { highlightCorrect.value && ! useClassColor.value }
    private val darkenOthers by ToggleSetting("Darken Others", true)
    private val darkenFactor by SliderSetting("Darken Factor", 0.5, 0.1, 0.9, 0.05).showIf { darkenOthers.value }

    // 2. Functionality
    private val changeSize by ToggleSetting("Change Size", true).section("Functionality")
    private val targetScale by SliderSetting("Target Scale", 1.25, 1.0, 2.0, 0.05).showIf { changeSize.value }
    private val otherScale by SliderSetting("Other Scale", 0.65, 0.1, 1.0, 0.05).showIf { changeSize.value }
    private val trueSizeClick by ToggleSetting("True Size Click", false).withDescription("Requires clicking directly inside non-target players' boxes instead of their quadrant when a target is active.")
    private val blockWrongClicks by ToggleSetting("Block Wrong Clicks", false)
    private val overrideClicks by SliderSetting("Override Clicks", 3, 1, 10, 1).showIf { blockWrongClicks.value }

    // 3. Boss Phase Selection
    private val selectedBoss by DropdownSetting(
        "Boss Section", 0, listOf("P1", "P2", "P3", "P5", "Misc Leap")
    ).section("Boss Phase Selection")
    private val classOptions = listOf("None", "Archer", "Mage", "Berserk", "Healer", "Tank")

    private fun defaultP3Targets() = mutableMapOf(
        "Archer" to false, "Mage" to false, "Berserk" to false, "Healer" to false, "Tank" to false, "Melody" to false
    )

    // --- P1 (Boss 0) ---
    private val p1Enabled by ToggleSetting("Enable P1", true).showIf { selectedBoss.value == 0 }
    private val p1Leap by DropdownSetting("P1 Leap", 0, classOptions).showIf { selectedBoss.value == 0 && p1Enabled.value }

    // --- P2 (Boss 1) ---
    private val p2Enabled by ToggleSetting("Enable P2", true).showIf { selectedBoss.value == 1 }
    private val purplePillarLeap by DropdownSetting("Purple Pillar Leap", 0, classOptions).withDescription("When near purple pillar targets selected class.").showIf { selectedBoss.value == 1 && p2Enabled.value }
    private val purplePadLeap by DropdownSetting("Purple Pad Leap", 0, classOptions).withDescription("For going down after padding purple.").showIf { selectedBoss.value == 1 && p2Enabled.value }
    private val acaciaSpotLeap by DropdownSetting("Acacia Spot Leap", 0, classOptions).withDescription("Targets selected class when near purple pillar.").showIf { selectedBoss.value == 1 && p2Enabled.value }
    private val yellowPadLeap by DropdownSetting("Yellow Pad Leap", 0, classOptions).withDescription("Its gonna target this person while near yellow pad.").showIf { selectedBoss.value == 1 && p2Enabled.value }
    private val yellowPillarLeap by DropdownSetting("Yellow Pillar Leap", 0, classOptions).withDescription("Targets selected class when near yellow pillar.").showIf { selectedBoss.value == 1 && p2Enabled.value }

    private val purplePillarBox = aabb(94, 169, 60, 106, 175, 70)
    private val purplePadBox = aabb(106, 170, 86, 122, 175, 102)
    private val acaciaSpotBox = aabb(78, 163, 92, 91, 168, 82)
    private val yellowPadBox = aabb(58, 160, 85, 24, 177, 102)
    private val yellowPillarBox = aabb(59, 169, 75, 32, 173, 56)

    // --- P3 (Goldor) (Boss 2) ---
    private val p3Enabled by ToggleSetting("Enable P3", true).showIf { selectedBoss.value == 2 }

    private class P3Section(val count: PlusMinusSetting, val leaps: List<MultiCheckboxSetting>)

    private fun p3Section(index: Int, label: String, max: Int): P3Section {
        val visible = { selectedBoss.value == 2 && p3Enabled.value }
        val count = PlusMinusSetting(label, maxCount = max)
            .jsonName("s${index}_count")
            .showIf(visible)
            .apply(configSettings::add)
        val leaps = (1 .. max).map { step ->
            MultiCheckboxSetting("S$index Leap $step", defaultP3Targets())
                .jsonName("s${index}_target_$step")
                .showIf { visible() && count.value >= step }
                .apply(configSettings::add)
        }
        return P3Section(count, leaps)
    }

    private val p3Sections = listOf(
        p3Section(1, "§aSection 1 (S1)", 4),
        p3Section(2, "§eSection 2 (S2)", 4),
        p3Section(3, "§cSection 3 (S3)", 4),
        p3Section(4, "§bSection 4 (S4)", 3)
    )

    // --- P5 (Boss 3) ---
    private val p5Enabled by ToggleSetting("Enable P5", true).showIf { selectedBoss.value == 3 }
    private val relicLeap by DropdownSetting("Relic Leap", 0, classOptions).withDescription("Targets selected class in P5 until all 5 relics are placed.").showIf { selectedBoss.value == 3 && p5Enabled.value }

    // --- Misc Leap (Boss 4) ---
    private val miscEnabled by ToggleSetting("Enable Misc Leap", true).showIf { selectedBoss.value == 4 }
    private val i4Leap by DropdownSetting("I4 Leap", 0, classOptions).showIf { selectedBoss.value == 4 && miscEnabled.value }
    private val pdLeap by DropdownSetting("PD Leap", 0, classOptions).showIf { selectedBoss.value == 4 && miscEnabled.value }

    private val targetSettings: Set<ConfigHolder<*>> by lazy {
        buildSet {
            add(p1Leap)
            add(purplePillarLeap)
            add(purplePadLeap)
            add(acaciaSpotLeap)
            add(yellowPadLeap)
            add(yellowPillarLeap)
            p3Sections.forEach { addAll(it.leaps) }
            add(relicLeap)
            add(i4Leap)
            add(pdLeap)
        }
    }

    internal class PreviewState(val label: String, val targetClasses: Set<DungeonClass>, val melodyOnly: Boolean = false)

    internal val selectedBossIndex get() = selectedBoss.value

    internal fun isTargetSetting(setting: ConfigHolder<*>) = setting in targetSettings

    internal fun defaultTargetSettingForBoss(boss: Int): ConfigHolder<*>? = when (boss) {
        0 -> p1Leap
        1 -> purplePillarLeap
        2 -> p3Sections.firstOrNull()?.leaps?.firstOrNull()
        3 -> relicLeap
        4 -> i4Leap
        else -> null
    }

    internal fun resolvePreview(setting: ConfigHolder<*>?): PreviewState {
        return when (setting) {
            is DropdownSetting -> PreviewState(setting.name, classFromChoice(setting.value))
            is MultiCheckboxSetting -> PreviewState(
                label = setting.name,
                targetClasses = setting.selectedClasses(),
                melodyOnly = setting.value["Melody"] == true
            )
            else -> PreviewState("Example", setOf(DungeonClass.Archer))
        }
    }

    internal fun renderPreview(
        ctx: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        label: String,
        players: List<DungeonPlayer>,
        targetIndices: Set<Int>,
        melodyIndex: Int
    ) {
        LeapMenuRenderer.renderPreview(
            ctx = ctx,
            x = x,
            y = y,
            width = width,
            height = height,
            label = label,
            players = players,
            targetIndices = targetIndices,
            melodyIndex = melodyIndex,
            useClassColor = useClassColor.value,
            changeSize = changeSize.value,
            targetScale = targetScale.value.toFloat(),
            otherScale = otherScale.value.toFloat(),
            trueSizeClick = trueSizeClick.value,
            highlightCorrect = highlightCorrect.value,
            borderCol = customHighlightColor.value,
            darkenOthers = darkenOthers.value,
            darkenFactor = darkenFactor.value.toFloat()
        )
    }

    private var consecutiveWrongClicks = 0

    fun isCoreHighlightActive(): Boolean {
        if (! LeapMenu.highlightInCore.value) return false
        return DungeonListener.dungeonTeammatesNoSelf.any { LeapMenuRenderer.isPlayerInCore(it) }
    }

    override fun init() {
        register<WorldChangeEvent> { consecutiveWrongClicks = 0 }
        register<ContainerEvent.Open> { consecutiveWrongClicks = 0 }
        register<ContainerEvent.Close> { consecutiveWrongClicks = 0 }

        register<ScreenEvent.PreRender>(EventPriority.HIGHEST) {
            if (! isApplicable()) return@register

            BossPhaseDetector.recordLeapSection()
            LeapMenu.updateLeapMenu()
            val players = LeapMenu.players

            val targetIndices = getTargetPlayerIndices(players).toSet()
            if (targetIndices.isEmpty()) return@register

            event.isCanceled = true

            LeapMenuRenderer.render(
                event = event,
                players = players,
                targetIndices = targetIndices,
                useClassColor = useClassColor.value,
                changeSize = changeSize.value,
                targetScale = targetScale.value.toFloat(),
                otherScale = otherScale.value.toFloat(),
                trueSizeClick = trueSizeClick.value,
                highlightCorrect = highlightCorrect.value,
                borderCol = customHighlightColor.value,
                darkenOthers = darkenOthers.value,
                darkenFactor = darkenFactor.value.toFloat()
            )
        }

        register<ContainerEvent.MouseClick>(EventPriority.HIGHEST) {
            if (! isApplicable()) return@register
            if (! trueSizeClick.value && ! blockWrongClicks.value) return@register
            if (! event.button.equalsOneOf(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT)) return@register

            if (LeapMenu.players.all { it == null }) LeapMenu.updateLeapMenu()
            val targetIndices = getTargetPlayerIndices(LeapMenu.players)
            if (targetIndices.isEmpty()) return@register
            val hoveredIndex = GridLeapRenderer.getHoveredIndex() ?: return@register

            if (hoveredIndex !in targetIndices) {
                val outsideBox = trueSizeClick.value && ! LeapMenuRenderer.isMouseInsideBox(
                    hoveredIndex,
                    if (changeSize.value) otherScale.value.toFloat() else 1.0f
                )

                if (blockWrongClicks.value) {
                    consecutiveWrongClicks ++
                    if (consecutiveWrongClicks < overrideClicks.value) {
                        event.isCanceled = true
                        SoundUtils.playSound(SoundEvents.UI_BUTTON_CLICK, 1f, 1f)
                        val needed = overrideClicks.value - consecutiveWrongClicks
                        ChatUtils.modMessage("§cBlocked wrong leap! Click §e$needed §cmore time(s) to override.")
                        return@register
                    }
                }

                if (outsideBox) {
                    event.isCanceled = true
                    return@register
                }
            }

            consecutiveWrongClicks = 0
        }
    }

    override fun onDisable() {
        super.onDisable()
        consecutiveWrongClicks = 0
    }

    private fun isApplicable() = LocationUtils.inBoss && LocationUtils.dungeonFloorNumber == 7 && LeapMenu.isActive()

    private fun classFromChoice(choice: Int): Set<DungeonClass> {
        if (choice <= 0) return emptySet()
        val c = DungeonClass.fromName(classOptions[choice])
        return if (c != DungeonClass.Empty) setOf(c) else emptySet()
    }

    private fun resolveP3Indices(players: Array<LeapMenu.LeapMenuPlayer?>): List<Int> {
        if (! p3Enabled.value) return emptyList()
        val idx = BossPhaseDetector.currentSection - 1
        val section = p3Sections.getOrNull(idx) ?: return emptyList()
        val activeSteps = section.leaps.take(section.count.value)
        if (activeSteps.isEmpty()) return emptyList()

        val step = activeSteps.getOrElse(BossPhaseDetector.getLeapIndex(idx)) { activeSteps.last() }
        if (step.value["Melody"] == true) {
            val melodyName = BossPhaseDetector.activeMelodyPlayer
            if (melodyName != null) {
                val melodyIdx = players.indexOfFirst { entry ->
                    val p = entry?.player
                    p != null && ! p.isDead && p.name.equals(melodyName, true)
                }
                if (melodyIdx != - 1) return listOf(melodyIdx)
            }
        }

        return indicesByClasses(players, step.selectedClasses())
    }

    private fun MultiCheckboxSetting.selectedClasses() =
        value.filterValues { it }.keys.map(DungeonClass::fromName).filterNot { it == DungeonClass.Empty }.toSet()

    private fun indicesByClasses(players: Array<LeapMenu.LeapMenuPlayer?>, targetClasses: Set<DungeonClass>): List<Int> {
        if (targetClasses.isEmpty()) return emptyList()
        return players.mapIndexedNotNull { i, entry ->
            val p = entry?.player
            if (p != null && ! p.isDead && p.clazz in targetClasses) i else null
        }
    }

    fun getTargetPlayerIndices(players: Array<LeapMenu.LeapMenuPlayer?> = LeapMenu.players): List<Int> {
        if (isCoreHighlightActive()) return emptyList()
        if (! LocationUtils.inBoss || LocationUtils.dungeonFloorNumber != 7) return emptyList()

        // 1. Misc Leaps (I4 / PD)
        if (miscEnabled.value) {
            if (i4Leap.value > 0 && BossPhaseDetector.isGoldorPhase && BossPhaseDetector.isI4Done && ! BossPhaseDetector.leapedAfterI4) {
                return indicesByClasses(players, classFromChoice(i4Leap.value))
            }
            if (pdLeap.value > 0 && BossPhaseDetector.isStormPhase && BossPhaseDetector.isInP3Section()) {
                return indicesByClasses(players, classFromChoice(pdLeap.value))
            }
        }

        // 2. Boss-specific progression leaps
        return when {
            LocationUtils.F7Phase == 1 -> {
                if (p1Enabled.value && ! BossPhaseDetector.isMaxorDead) indicesByClasses(players, classFromChoice(p1Leap.value)) else emptyList()
            }
            BossPhaseDetector.isStormPhase -> {
                if (! p2Enabled.value) return emptyList()
                val pos = mc.player?.position() ?: return emptyList()
                val choice = when {
                    purplePillarBox.contains(pos) -> purplePillarLeap.value
                    purplePadBox.contains(pos) -> purplePadLeap.value
                    acaciaSpotBox.contains(pos) -> acaciaSpotLeap.value
                    yellowPadBox.contains(pos) -> yellowPadLeap.value
                    yellowPillarBox.contains(pos) -> yellowPillarLeap.value
                    else -> 0
                }
                indicesByClasses(players, classFromChoice(choice))
            }
            BossPhaseDetector.isGoldorPhase -> resolveP3Indices(players)
            LocationUtils.F7Phase == 5 -> {
                if (p5Enabled.value && ! BossPhaseDetector.areRelicsPlaced()) indicesByClasses(players, classFromChoice(relicLeap.value)) else emptyList()
            }
            else -> emptyList()
        }
    }
}
