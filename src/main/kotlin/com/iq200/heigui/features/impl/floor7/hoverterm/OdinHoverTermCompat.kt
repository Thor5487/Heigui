package com.iq200.heigui.features.impl.floor7.hoverterm

import com.iq200.heigui.Heigui
import com.odtheking.odin.events.ScreenEvent
import com.odtheking.odin.events.core.EventBus
import com.odtheking.odin.events.core.EventPriority
import com.odtheking.odin.features.impl.boss.TerminalSolver
import com.odtheking.odin.features.impl.boss.termGUI.TermGui
import com.odtheking.odin.utils.skyblock.dungeon.terminals.TerminalTypes
import com.odtheking.odin.utils.skyblock.dungeon.terminals.TerminalUtils
import com.odtheking.odin.utils.skyblock.dungeon.terminals.terminalhandler.RubixHandler
import com.odtheking.odin.utils.skyblock.dungeon.terminals.terminalhandler.TerminalHandler
import com.odtheking.odin.utils.ui.widget.CustomGUIImpl
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

internal object OdinHoverTermCompat : HoverTermCompat {
    private const val RUBIX_SAME_SLOT_MIN_DELAY_MS = 50L

    private var customHoveredSlot: ((TerminalHandler) -> Int?)? = null
    private var customGuiUnavailable = false
    private val shouldProtect = TerminalHandler::class.java.methods
        .filter { it.name == "shouldProtect" }
        .let { methods ->
            methods.firstOrNull { it.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType)) }
                ?: methods.firstOrNull { it.parameterCount == 0 }
        }
    private var lastClickTime = 0L
    private var lastClickedSlot: Int? = null

    init {
        EventBus.registerListener(
            javaClass,
            ScreenEvent.Render::class.java,
            EventPriority.LOWEST,
            true
        ) { event -> handleFrame(event) }
    }

    private fun handleFrame(event: ScreenEvent.Render) {
        if (HoverTerm.mode != "Odin" || !TerminalSolver.enabled) {
            return
        }

        val handler = TerminalUtils.currentTerm ?: return
        if (handler.type == TerminalTypes.MELODY) {
            return
        }
        if (HoverTerm.isAutoTermEnabledFor(handler.type.autoTermSettingName())) {
            return
        }

        val hoveredSlot = getHoveredSlot(event, handler) ?: return

        val button = getClickButton(handler, hoveredSlot) ?: return
        val now = System.currentTimeMillis()
        val requiredDelay = if (handler is RubixHandler && hoveredSlot == lastClickedSlot) {
            maxOf(HoverTerm.clickDelay.toLong(), RUBIX_SAME_SLOT_MIN_DELAY_MS)
        } else HoverTerm.clickDelay.toLong()
        if (now - lastClickTime < requiredDelay) return
        val protection = shouldProtect ?: return
        val protected = if (protection.parameterCount == 0) {
            protection.invoke(handler)
        } else {
            protection.invoke(handler, hoveredSlot)
        }
        if (protected != false) return

        handler.click(hoveredSlot, button, true)
        lastClickTime = now
        lastClickedSlot = hoveredSlot
    }

    private fun getHoveredSlot(event: ScreenEvent.Render, handler: TerminalHandler): Int? {
        val screen = event.screen as? AbstractContainerScreen<*> ?: return null
        if (!TerminalSolver.customGuiEnabled) {
            if (event.isCancelled) return null
            val relativeMouseX = event.mouseX - screen.leftPos
            val relativeMouseY = event.mouseY - screen.topPos
            return screen.menu.slots.firstOrNull { slot ->
                slot.isActive &&
                        relativeMouseX >= slot.x && relativeMouseX < slot.x + 16 &&
                        relativeMouseY >= slot.y && relativeMouseY < slot.y + 16
            }?.index
        }

        // Odin renders its overlay at highest priority and cancels the container render.
        if (!event.isCancelled || customGuiUnavailable) return null
        return try {
            val hoveredSlot = customHoveredSlot ?: resolveCustomHoveredSlot().also { customHoveredSlot = it }
            hoveredSlot(handler)
        } catch (e: ReflectiveOperationException) {
            customGuiUnavailable = true
            Heigui.logger.warn("Hover Term could not read Odin's custom terminal GUI", e)
            null
        }
    }

    private fun resolveCustomHoveredSlot(): (TerminalHandler) -> Int? {
        val legacyField = TermGui::class.java.declaredFields.firstOrNull { it.name == "hoveredSlotIndex" }
        if (legacyField != null) {
            if (!legacyField.trySetAccessible()) throw IllegalAccessException(legacyField.name)
            val customGuis = mutableMapOf<TerminalTypes, TermGui>()
            return { handler ->
                val gui = customGuis.getOrPut(handler.type) {
                    // Odin implements getGUI on package-private enum subclasses.
                    val getGui = handler.type.javaClass.getMethod("getGUI")
                    if (!getGui.trySetAccessible()) throw IllegalAccessException(getGui.name)
                    getGui.invoke(handler.type) as TermGui
                }
                legacyField.get(gui) as? Int
            }
        }

        val overlayClass = Class.forName("${CustomGUIImpl::class.java.name}\$Overlay")
        val overlaysField = CustomGUIImpl::class.java.getDeclaredField("overlays")
        if (!overlaysField.trySetAccessible()) throw IllegalAccessException(overlaysField.name)
        val getEnabled = overlayClass.getMethod("getEnabled")
        val hovered = overlayClass.getMethod("hovered")
        val solverClass = TerminalSolver::class.java
        // Select the overlay registered by TerminalSolver rather than another Odin feature.
        val terminalOverlay = (overlaysField.get(null) as? List<*>)?.singleOrNull { overlay ->
            if (!overlayClass.isInstance(overlay)) return@singleOrNull false
            val callbackClass = getEnabled.invoke(overlay).javaClass
            callbackClass.enclosingClass == solverClass || callbackClass.nestHost == solverClass
        } ?: throw NoSuchFieldException("Odin terminal overlay")

        return { handler ->
            (hovered.invoke(terminalOverlay) as? Int)?.takeIf { handler.getSlotRendering(it) != null }
        }
    }

    private fun getClickButton(handler: TerminalHandler, slot: Int): Int? = when {
        handler.canClick(slot, 0) -> 0
        handler.canClick(slot, 1) -> 1
        else -> null
    }

    private fun TerminalTypes.autoTermSettingName(): String = when (this) {
        TerminalTypes.PANES -> "Red-Green"
        TerminalTypes.RUBIX -> "Rubix"
        TerminalTypes.NUMBERS -> "Numbers"
        TerminalTypes.STARTS_WITH -> "Start-With"
        TerminalTypes.SELECT -> "Colors"
        TerminalTypes.MELODY -> "Melody"
    }

    override fun start() {
        resetHoverState()
        EventBus.subscribe(this)
    }

    override fun stop() {
        EventBus.unsubscribe(this)
        resetHoverState()
    }

    private fun resetHoverState() {
        lastClickTime = 0L
        lastClickedSlot = null
    }
}
