package com.github.noamm9.nexclusive.features.impl.nexclusive.leap

import com.github.noamm9.NoammAddons.mc
import com.github.noamm9.event.impl.ScreenEvent
import com.github.noamm9.features.impl.dungeon.leapmenu.GridLeapRenderer
import com.github.noamm9.features.impl.dungeon.leapmenu.LeapMenu
import com.github.noamm9.ui.utils.Resolution
import com.github.noamm9.utils.ColorUtils.withAlpha
import com.github.noamm9.utils.MathUtils.aabb
import com.github.noamm9.utils.dungeons.DungeonPlayer
import com.github.noamm9.utils.render.Render2D.drawBorder
import com.github.noamm9.utils.render.Render2D.drawCenteredString
import com.github.noamm9.utils.render.Render2D.drawFloatingRect
import com.github.noamm9.utils.render.Render2D.drawPlayerHead
import com.github.noamm9.utils.render.Render2D.drawRect
import com.github.noamm9.utils.render.Render2D.drawString
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.awt.Color
import kotlin.math.min

object LeapMenuRenderer {
    private const val BASE_BOX_W = 128f * 1.3f
    private const val BASE_BOX_H = 80f * 0.8f
    private const val PADDING = 40f
    private const val BASE_HEAD_SIZE = 50f
    private const val GRID_W = (BASE_BOX_W * 2f) + PADDING
    private const val GRID_H = (BASE_BOX_H * 2f) + PADDING

    private val inCoreBox = aabb(68, 106, 54, 42, 155, 119)

    private fun userScale() = (LeapMenu.scale.value.toFloat() / 100f) * 2.0f

    fun isPlayerInCore(player: DungeonPlayer): Boolean {
        if (! BossPhaseDetector.inCorePhase) return false
        val entity = player.entity ?: return false
        return ! player.isDead && inCoreBox.contains(entity.x, entity.y, entity.z)
    }

    fun isMouseInsideBox(index: Int, scaleFactor: Float): Boolean {
        val userScale = userScale()
        val startX = (Resolution.width / userScale - GRID_W) / 2f
        val startY = (Resolution.height / userScale - GRID_H) / 2f
        val mx = (mc.mouseHandler.xpos() / mc.window.screenWidth * Resolution.width).toFloat() / userScale
        val my = (mc.mouseHandler.ypos() / mc.window.screenHeight * Resolution.height).toFloat() / userScale
        return isPointInsideBox(mx, my, index, startX, startY, scaleFactor)
    }

    private fun isPointInsideBox(px: Float, py: Float, index: Int, startX: Float, startY: Float, scaleFactor: Float): Boolean {
        val boxWidth = BASE_BOX_W * scaleFactor
        val boxHeight = BASE_BOX_H * scaleFactor
        val cx = startX + (index % 2) * (BASE_BOX_W + PADDING) + BASE_BOX_W / 2f
        val cy = startY + (index / 2) * (BASE_BOX_H + PADDING) + BASE_BOX_H / 2f
        val x = cx - boxWidth / 2f
        val y = cy - boxHeight / 2f
        return px in x .. (x + boxWidth) && py in y .. (y + boxHeight)
    }

    fun render(
        event: ScreenEvent.PreRender,
        players: Array<LeapMenu.LeapMenuPlayer?>,
        targetIndices: Set<Int>,
        useClassColor: Boolean,
        changeSize: Boolean,
        targetScale: Float,
        otherScale: Float,
        trueSizeClick: Boolean,
        highlightCorrect: Boolean,
        borderCol: Color,
        darkenOthers: Boolean,
        darkenFactor: Float
    ) {
        Resolution.push(event.context)

        val userScale = userScale()
        val startX = (Resolution.width / userScale - GRID_W) / 2f
        val startY = (Resolution.height / userScale - GRID_H) / 2f
        val mx = (mc.mouseHandler.xpos() / mc.window.screenWidth * Resolution.width).toFloat() / userScale
        val my = (mc.mouseHandler.ypos() / mc.window.screenHeight * Resolution.height).toFloat() / userScale

        val pose = event.context.pose()
        pose.pushMatrix()
        pose.scale(userScale)

        drawCards(
            ctx = event.context,
            players = players.map { it?.player },
            targetIndices = targetIndices,
            startX = startX,
            startY = startY,
            hoveredIndex = GridLeapRenderer.getHoveredIndex(),
            mouseX = mx,
            mouseY = my,
            useClassColor = useClassColor,
            changeSize = changeSize,
            targetScale = targetScale,
            otherScale = otherScale,
            trueSizeClick = trueSizeClick,
            highlightCorrect = highlightCorrect,
            borderCol = borderCol,
            darkenOthers = darkenOthers,
            darkenFactor = darkenFactor
        )

        pose.popMatrix()
        Resolution.pop(event.context)
    }

    fun renderPreview(
        ctx: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        label: String,
        players: List<DungeonPlayer>,
        targetIndices: Set<Int>,
        melodyIndex: Int,
        useClassColor: Boolean,
        changeSize: Boolean,
        targetScale: Float,
        otherScale: Float,
        trueSizeClick: Boolean,
        highlightCorrect: Boolean,
        borderCol: Color,
        darkenOthers: Boolean,
        darkenFactor: Float
    ) {
        ctx.drawCenteredString("§7Preview: §f$label", x + width / 2f, y + 8f, scale = 0.85f)

        val extraScale = if (changeSize) (maxOf(targetScale, otherScale, 1f) - 1f).coerceAtLeast(0f) else 0f
        val totalW = GRID_W + BASE_BOX_W * extraScale
        val totalH = GRID_H + BASE_BOX_H * extraScale
        val areaTop = y + 22f
        val areaHeight = (height - 40f).coerceAtLeast(40f)
        val previewScale = min((width - 16f) / totalW, areaHeight / totalH)

        val originX = x + (width - GRID_W * previewScale) / 2f
        val originY = areaTop + (areaHeight - GRID_H * previewScale) / 2f

        val rawMx = Resolution.getMouseX().toFloat()
        val rawMy = Resolution.getMouseY().toFloat()
        val inPreview = rawMx in x .. (x + width) && rawMy in areaTop .. (areaTop + areaHeight)
        val pmx = (rawMx - originX) / previewScale
        val pmy = (rawMy - originY) / previewScale
        val hoveredQuadrant = if (inPreview) {
            val midX = GRID_W / 2f
            val midY = GRID_H / 2f
            when {
                pmx < midX && pmy < midY -> 0
                pmx >= midX && pmy < midY -> 1
                pmx < midX && pmy >= midY -> 2
                else -> 3
            }
        } else null

        val pose = ctx.pose()
        pose.pushMatrix()
        pose.translate(originX, originY)
        pose.scale(previewScale)

        drawCards(
            ctx = ctx,
            players = players,
            targetIndices = targetIndices,
            startX = 0f,
            startY = 0f,
            hoveredIndex = hoveredQuadrant,
            mouseX = if (inPreview) pmx else - 1000f,
            mouseY = if (inPreview) pmy else - 1000f,
            useClassColor = useClassColor,
            changeSize = changeSize,
            targetScale = targetScale,
            otherScale = otherScale,
            trueSizeClick = trueSizeClick,
            highlightCorrect = highlightCorrect,
            borderCol = borderCol,
            darkenOthers = darkenOthers,
            darkenFactor = darkenFactor,
            melodyIndex = melodyIndex
        )

        pose.popMatrix()

        val footer = when {
            melodyIndex != - 1 -> "§d♫ Melody Priority Active"
            targetIndices.isEmpty() -> "§8No target selected"
            else -> null
        }
        footer?.let { ctx.drawCenteredString(it, x + width / 2f, y + height - 14f, scale = 0.8f) }
    }

    private fun drawCards(
        ctx: GuiGraphicsExtractor,
        players: List<DungeonPlayer?>,
        targetIndices: Set<Int>,
        startX: Float,
        startY: Float,
        hoveredIndex: Int?,
        mouseX: Float,
        mouseY: Float,
        useClassColor: Boolean,
        changeSize: Boolean,
        targetScale: Float,
        otherScale: Float,
        trueSizeClick: Boolean,
        highlightCorrect: Boolean,
        borderCol: Color,
        darkenOthers: Boolean,
        darkenFactor: Float,
        melodyIndex: Int = - 1
    ) {
        val hasTargets = targetIndices.isNotEmpty()

        players.forEachIndexed { i, player ->
            player ?: return@forEachIndexed

            val isTarget = i in targetIndices
            val scaleFactor = if (changeSize) when {
                isTarget -> targetScale
                hasTargets -> otherScale
                else -> 1.0f
            } else 1.0f

            val boxWidth = BASE_BOX_W * scaleFactor
            val boxHeight = BASE_BOX_H * scaleFactor
            val headSize = (BASE_HEAD_SIZE * scaleFactor).toInt()

            val cx = startX + (i % 2) * (BASE_BOX_W + PADDING) + BASE_BOX_W / 2f
            val cy = startY + (i / 2) * (BASE_BOX_H + PADDING) + BASE_BOX_H / 2f
            val x = cx - (boxWidth / 2f)
            val y = cy - (boxHeight / 2f)
            val isHovered = if (trueSizeClick && hasTargets && ! isTarget) {
                isPointInsideBox(mouseX, mouseY, i, startX, startY, scaleFactor)
            } else i == hoveredIndex

            val playerHighlightColor = if (useClassColor) player.clazz.color else borderCol

            val cardBg = if (isTarget && highlightCorrect) {
                val alpha = if (playerHighlightColor.alpha in 1 .. 254) playerHighlightColor.alpha else 180
                val finalAlpha = if (isHovered) (alpha + 35).coerceAtMost(255) else alpha
                playerHighlightColor.withAlpha(finalAlpha)
            } else {
                GridLeapRenderer.leapBoxColor(player, isHovered).withAlpha(190)
            }

            ctx.drawFloatingRect(x, y, boxWidth, boxHeight, cardBg)

            if (isTarget && highlightCorrect) {
                ctx.drawBorder(x, y, boxWidth, boxHeight, playerHighlightColor, thickness = 2)
            }

            val headX = (x + (10f * scaleFactor)).toInt()
            val headY = (y + (boxHeight / 2f) - (headSize / 2f)).toInt()

            ctx.drawPlayerHead(headX, headY, headSize, player.skin)
            ctx.drawBorder(headX, headY, headSize, headSize, player.clazz.color)

            val textX = (x + (10f * scaleFactor) + headSize + (5f * scaleFactor)).toInt()
            val textY = (y + (boxHeight / 2f) - mc.font.lineHeight).toInt()

            ctx.drawString(player.name, textX, textY + 2, player.clazz.color)

            val statusText = when {
                player.isDead -> "§cDEAD"
                i == melodyIndex && isTarget -> "§d♫ MELODY"
                isTarget && highlightCorrect -> "§a★ TARGET"
                else -> player.clazz.name
            }
            ctx.drawString(statusText, textX, textY + 12, player.clazz.color)

            if (hasTargets && darkenOthers && ! isTarget) {
                val overlayAlpha = (darkenFactor.coerceIn(0f, 1f) * 255).toInt()
                ctx.drawRect(x, y, boxWidth, boxHeight, Color.BLACK.withAlpha(overlayAlpha))
            }
        }
    }
}
