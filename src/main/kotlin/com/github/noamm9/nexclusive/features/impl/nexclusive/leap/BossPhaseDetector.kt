package com.github.noamm9.nexclusive.features.impl.nexclusive.leap

import com.github.noamm9.NoammAddons.mc
import com.github.noamm9.event.EventBus
import com.github.noamm9.event.impl.ChatMessageEvent
import com.github.noamm9.event.impl.DungeonEvent
import com.github.noamm9.event.impl.MainThreadPacketReceivedEvent
import com.github.noamm9.event.impl.WorldChangeEvent
import com.github.noamm9.features.impl.floor7.MelodyDisplay
import com.github.noamm9.features.impl.floor7.devices.I4Helper
import com.github.noamm9.init.types.ISelfInit
import com.github.noamm9.utils.MathUtils.aabb
import com.github.noamm9.utils.containsOneOf
import com.github.noamm9.utils.dungeons.F7Listener
import com.github.noamm9.utils.dungeons.enums.TerminalSection
import com.github.noamm9.utils.dungeons.enums.WitherRelic
import com.github.noamm9.utils.location.LocationUtils
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand

object BossPhaseDetector: ISelfInit {
    var isMaxorDead = false
        private set
    var inStorm = false
        private set
    var isI4Done = false
        private set
    var leapedAfterI4 = false
        private set
    var relicsPlaced = false
        private set

    var lastLeapSection = 1
        private set
    private val leapIndices = IntArray(4)

    private var melodyPlayerName: String? = null
    private var melodySection = 0
    private var lastFinishedMelodyPlayer: String? = null
    private var lastFinishedMelodyTime = 0L

    fun getLeapIndex(sectionIndex: Int) = leapIndices.getOrElse(sectionIndex) { 0 }

    private val pre4Box = aabb(62, 127, 34, 65, 130, 37)
    private val partyChatRegex = Regex("""^Party > (?:\[[^]]+]\s)?(\w+):\s*(.+)$""")

    val inCorePhase get() = F7Listener.section.ordinal > 4
    val currentSection get() = LocationUtils.P3Section ?: F7Listener.section.ordinal.takeIf { it in 1 .. 4 } ?: 1
    val isGoldorPhase get() = ! inStorm && LocationUtils.F7Phase == 3
    val isStormPhase get() = inStorm || LocationUtils.F7Phase == 2
    val activeMelodyPlayer get() = melodyPlayerName?.takeIf { isGoldorPhase && melodySection == currentSection }

    override fun init() {
        EventBus.register<WorldChangeEvent> { reset() }
        EventBus.register<ChatMessageEvent> { onChat(event.unformattedText) }
        EventBus.register<MainThreadPacketReceivedEvent.Post> { onPacketPost(event) }
        EventBus.register<DungeonEvent.NecronDeathEvent> { relicsPlaced = false }
        EventBus.register<DungeonEvent.TerminalStageEvent.Start> { clearMelody() }
        EventBus.register<DungeonEvent.TerminalStageEvent.End> { clearMelody() }
        EventBus.register<DungeonEvent.TerminalStageEvent.Task> { onTerminalTask(event) }
        EventBus.register<DungeonEvent.PlayerDeathEvent> {
            if (event.name.equals(melodyPlayerName, true)) clearMelody()
        }
    }

    fun areRelicsPlaced(): Boolean {
        if (relicsPlaced) return true
        if (LocationUtils.F7Phase != 5) return false
        val level = mc.level ?: return false
        val stands = level.entitiesForRendering().filterIsInstance<ArmorStand>().filter {
            it.getItemBySlot(EquipmentSlot.HEAD).hoverName.string.contains("Relic")
        }
        if (stands.size < WitherRelic.entries.size) return false

        val allPlaced = WitherRelic.entries.all { relic ->
            val rx = relic.coords.first.toDouble()
            val rz = relic.coords.second.toDouble()
            stands.any { stand ->
                val dx = stand.x - rx
                val dz = stand.z - rz
                dx * dx + dz * dz < 2.25
            }
        }
        if (allPlaced) relicsPlaced = true
        return relicsPlaced
    }

    fun recordLeapSection() {
        lastLeapSection = currentSection
    }

    fun isInP3Section() = LocationUtils.P3Section != null

    fun isAtI4(): Boolean {
        val pos = mc.player?.position() ?: return false
        return LocationUtils.P3Section == 4 && (I4Helper.isOnDev() || pre4Box.contains(pos))
    }

    private fun onChat(msg: String) {
        if (! LocationUtils.inBoss || LocationUtils.dungeonFloorNumber != 7) return

        if (msg.startsWith("You have teleported to ") && msg.endsWith("!")) {
            val targetName = msg.removePrefix("You have teleported to ").removeSuffix("!")
            if (isI4Done) leapedAfterI4 = true
            if (targetName.equals(melodyPlayerName, true)) markMelodyFinished(targetName)
            if (isGoldorPhase && lastLeapSection in 1 .. 4) leapIndices[lastLeapSection - 1] ++
            return
        }

        when (msg) {
            "[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!" -> {
                isMaxorDead = false
                inStorm = false
                isI4Done = false
                leapedAfterI4 = false
                relicsPlaced = false
            }
            "[BOSS] Maxor: I'M TOO YOUNG TO DIE AGAIN!" -> isMaxorDead = true
            "[BOSS] Storm: Pathetic Maxor, just like expected." -> {
                isMaxorDead = true
                inStorm = true
            }
            "[BOSS] Goldor: Who dares trespass into my domain?" -> {
                inStorm = false
                resetGoldorIndices()
            }
            "[BOSS] Wither King: I no longer wish to fight, but I know that will not stop you." -> {
                relicsPlaced = true
            }
        }

        if (msg.contains("completed a device!")) {
            val isUser = I4Helper.DEVICE_DONE_REGEX.find(msg)?.groupValues?.get(1) == mc.user.name
            if (isUser && isAtI4()) isI4Done = true
        }

        if (isGoldorPhase && F7Listener.section.ordinal in 1 .. 4) checkMelodyChat(msg)
    }

    private fun checkMelodyChat(msg: String) {
        if (! msg.startsWith("Party > ")) return

        MelodyDisplay.parseMelodyMessage(msg)?.let {
            setMelodyPlayer(it.name)
            return
        }

        val (sender, body) = partyChatRegex.find(msg)?.destructured ?: return
        if (sender.equals(mc.user.name, true)) return

        val lower = body.lowercase()
        if ("melody" in lower && ! lower.containsOneOf("done", "finished", "complete", "no melody", "skip")) {
            setMelodyPlayer(sender)
        }
    }

    private fun setMelodyPlayer(name: String) {
        if (name.equals(lastFinishedMelodyPlayer, true) && System.currentTimeMillis() - lastFinishedMelodyTime < 3000L) return
        melodyPlayerName = name
        melodySection = F7Listener.section.ordinal
    }

    private fun markMelodyFinished(name: String) {
        lastFinishedMelodyPlayer = name
        lastFinishedMelodyTime = System.currentTimeMillis()
        clearMelody()
    }

    private fun clearMelody() {
        melodyPlayerName = null
        melodySection = 0
    }

    private fun onTerminalTask(event: DungeonEvent.TerminalStageEvent.Task) {
        if (event.task != TerminalSection.Task.TERMINAL) return
        val finisher = event.player?.name ?: return
        if (finisher.equals(melodyPlayerName, true)) markMelodyFinished(finisher)
    }

    private fun onPacketPost(event: MainThreadPacketReceivedEvent.Post) {
        if (! LocationUtils.inBoss || LocationUtils.dungeonFloorNumber != 7 || LocationUtils.P3Section != 4 || isI4Done) return
        val packet = event.packet as? ClientboundSetEntityDataPacket ?: return
        val level = mc.level ?: return
        if (I4Helper.isOnDev() && level.getEntity(packet.id)?.name?.string == "Active") {
            isI4Done = true
        }
    }

    private fun resetGoldorIndices() {
        leapIndices.fill(0)
        lastLeapSection = 1
        clearMelody()
        lastFinishedMelodyPlayer = null
        lastFinishedMelodyTime = 0L
    }

    private fun reset() {
        isMaxorDead = false
        inStorm = false
        isI4Done = false
        leapedAfterI4 = false
        relicsPlaced = false
        resetGoldorIndices()
    }
}
