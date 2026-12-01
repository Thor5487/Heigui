package com.iq200.heigui.features.impl.skyblock

import com.iq200.heigui.events.BlockUpdateEvent
import com.iq200.heigui.events.TickEvent
import com.iq200.heigui.events.WorldEvent
import com.iq200.heigui.events.core.on
import com.iq200.heigui.features.Category
import com.iq200.heigui.features.Module
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.CrossCollisionBlock
import net.minecraft.world.level.block.IronBarsBlock
import net.minecraft.world.level.block.WallBlock
import net.minecraft.world.level.block.state.BlockState

object ConnectedBlockFix : Module(
    name = "Connected Block Fix",
    description = "Repairs stale glass pane, iron bar, and wall connections after nearby block updates.",
    category = Category.SKYBLOCK
) {
    private val pendingPositions = linkedSetOf<BlockPos>()
    private var applyingFix = false

    init {
        on<BlockUpdateEvent> {
            if (applyingFix) return@on

            val changedPos = pos.immutable()
            pendingPositions.add(changedPos)
            Direction.entries.forEach { direction ->
                pendingPositions.add(changedPos.relative(direction))
            }
        }

        on<TickEvent.End> {
            if (pendingPositions.isEmpty()) return@on

            val positions = pendingPositions.toList()
            pendingPositions.clear()

            applyingFix = true
            try {
                positions.forEach { pos -> recomputeConnections(world, pos) }
            } finally {
                applyingFix = false
            }
        }

        on<WorldEvent.Load> {
            reset()
        }

        on<WorldEvent.Unload> {
            reset()
        }
    }

    private fun recomputeConnections(level: ClientLevel, pos: BlockPos) {
        if (!level.isLoaded(pos)) return

        val original = level.getBlockState(pos)
        if (original.block !is IronBarsBlock && original.block !is WallBlock) return

        val neighbors = Direction.entries.associateWith(pos::relative)
        if (neighbors.values.any { neighborPos -> !level.isLoaded(neighborPos) }) return

        var updated = original
        neighbors.forEach { (direction, neighborPos) ->
            updated = updated.updateShape(
                level,
                level,
                pos,
                direction,
                neighborPos,
                level.getBlockState(neighborPos),
                level.random
            )
        }

        updated = applyLegacyIsolatedCross(updated)

        if (updated == original) return

        level.setBlock(
            pos,
            updated,
            Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE,
            Block.UPDATE_LIMIT
        )
    }

    /** Hypixel's legacy connected-block state renders an isolated pane or bar as a full cross. */
    private fun applyLegacyIsolatedCross(state: BlockState): BlockState {
        if (state.block !is IronBarsBlock) return state
        if (HORIZONTAL_DIRECTIONS.any { direction ->
                state.getValue(CrossCollisionBlock.PROPERTY_BY_DIRECTION.getValue(direction))
            }) return state

        return HORIZONTAL_DIRECTIONS.fold(state) { updated, direction ->
            updated.setValue(CrossCollisionBlock.PROPERTY_BY_DIRECTION.getValue(direction), true)
        }
    }

    private fun reset() {
        pendingPositions.clear()
        applyingFix = false
    }

    override fun onDisable() {
        reset()
        super.onDisable()
    }

    private val HORIZONTAL_DIRECTIONS = listOf(
        Direction.NORTH,
        Direction.EAST,
        Direction.SOUTH,
        Direction.WEST
    )
}
