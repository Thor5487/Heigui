package com.iq200.heigui.utils.skyblock

import com.iq200.heigui.Heigui.mc
import com.iq200.heigui.utils.multiply
import com.iq200.heigui.utils.toBlockPos
import com.iq200.heigui.utils.vec3FromRotation
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.BlockPos.MutableBlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.entity.Pose
import net.minecraft.world.level.block.*
import net.minecraft.world.level.block.piston.PistonHeadBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.ChunkAccess
import net.minecraft.world.phys.Vec3
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer
import kotlin.math.*

object EtherUtils {
    const val STAND_EYE_HEIGHT: Double = 1.6200000047683716
    const val SNEAK_EYE_HEIGHT: Double = 1.27 // Change to 1.27d when update to 1.21.10
    const val SNEAK_HEIGHT_INVERTED: Double = 0.0800000429153443
    const val DEGREES_TO_RADIAN: Double = Math.PI / 180.0
    const val EPSILON: Double = 0.001

    private val validTypes: MutableSet<Class<out Block?>> = HashSet<Class<out Block?>>(
        listOf<Class<out Block?>?>(
            ButtonBlock::class.java, SkullBlock::class.java, DoublePlantBlock::class.java,
            WallSkullBlock::class.java, LadderBlock::class.java, SaplingBlock::class.java,
            FlowerBlock::class.java, StemBlock::class.java, CropBlock::class.java,
            RailBlock::class.java, BubbleColumnBlock::class.java, SnowLayerBlock::class.java,
            TripWireBlock::class.java, TripWireHookBlock::class.java, FireBlock::class.java,
            AirBlock::class.java, TorchBlock::class.java, FlowerPotBlock::class.java,
            TallFlowerBlock::class.java, TallDryGrassBlock::class.java, BushBlock::class.java,
            SeagrassBlock::class.java, TallSeagrassBlock::class.java, SugarCaneBlock::class.java,
            LiquidBlock::class.java, VineBlock::class.java, MushroomBlock::class.java, TallGrassBlock::class.java,
            PistonHeadBlock::class.java, WebBlock::class.java, ShortDryGrassBlock::class.java,
            DryVegetationBlock::class.java, SmallDripleafBlock::class.java, LeverBlock::class.java,
            NetherWartBlock::class.java, NetherPortalBlock::class.java, RedstoneWireBlock::class.java,
            ComparatorBlock::class.java, RedstoneTorchBlock::class.java, RepeaterBlock::class.java
        )
    )

    private val invalidTypes: MutableSet<Class<out Block?>> = HashSet<Class<out Block?>>(
        listOf<Class<out Block?>?>(
            LadderBlock::class.java, VineBlock::class.java,
            SkullBlock::class.java, FlowerPotBlock::class.java
        )
    )

    private val aboveTypes: MutableSet<Class<out Block?>> = HashSet<Class<out Block?>>(
        listOf<Class<out Block?>?>(
            FenceBlock::class.java, FenceGateBlock::class.java, WallBlock::class.java
        )
    )

    // teleport
    private const val STEPS: Double = 1000.0

    private val IGNORED_BLOCKS_CLASSES: MutableSet<Class<out Block?>?> = HashSet<Class<out Block?>?>(
        listOf<Class<out Block?>?>(
            ButtonBlock::class.java,
            AirBlock::class.java,
            CarpetBlock::class.java,
            RedstoneWireBlock::class.java,
            MushroomBlock::class.java,
            FlowerBlock::class.java,
            TorchBlock::class.java,
            StemBlock::class.java,
            CropBlock::class.java,
            TripWireBlock::class.java,
            RailBlock::class.java
        )
    )

    private val IGNORED_BLOCKS: MutableList<Block?> = listOf<Block?>(
        Blocks.LAVA,
        Blocks.WATER
    ) as MutableList<Block?>

    private val SPECIAL_BLOCKS: MutableSet<Class<out Block?>?> = HashSet<Class<out Block?>?>(
        listOf<Class<out Block?>?>(
            LadderBlock::class.java, LilyPadBlock::class.java
        )
    )

    private val validEtherwarpSpaceIds = BitSet(0)
    private val invalidEtherwarpSpaceIds = BitSet(0)
    private val aboveEtherwarpIds = BitSet(0)

    init {
        initIDs()
    }

    fun initIDs() {
        BuiltInRegistries.BLOCK.forEach(Consumer { block: Block? ->
            val blockId = Block.getId(block!!.defaultBlockState())
            for (type in validTypes) {
                if (type.isInstance(block)) {
                    validEtherwarpSpaceIds.set(blockId)
                    break
                }
            }

            for (type in invalidTypes) {
                if (type.isInstance(block)) {
                    invalidEtherwarpSpaceIds.set(blockId)
                    break
                }
            }
            for (type in aboveTypes) {
                if (type.isInstance(block)) {
                    aboveEtherwarpIds.set(blockId)
                    break
                }
            }
        })
    }

    fun getYawAndPitch(dx: Double, dy: Double, dz: Double): FloatArray {
        val horizontalDistance = sqrt(dx * dx + dz * dz)

        val yaw = Math.toDegrees(atan2(-dx, dz))
        val pitch = -Math.toDegrees(atan2(dy, horizontalDistance))

        val normalizedYaw = if (yaw < -180) yaw + 360 else yaw

        return floatArrayOf(normalizedYaw.toFloat(), pitch.toFloat())
    }

    fun getYawAndPitch(pos: Vec3, sneaking: Boolean, playerSP: LocalPlayer, doY: Boolean): FloatArray {
        val dx = pos.x - playerSP.x
        val dy =
            if (!doY) 0.0 else (pos.y - (playerSP.y + getEyeHeight(if (sneaking) Pose.CROUCHING else Pose.STANDING)))
        val dz = pos.z - playerSP.z
        return getYawAndPitch(dx, dy, dz)
    }

    fun fastGetEtherFromOrigin(start: Vec3, yaw: Float, pitch: Float, dist: Int): BlockPos? {
        return fastGetEtherFromOrigin(start, yaw, pitch, dist, false)
    }

    fun fastGetEtherFromOrigin(start: Vec3, yaw: Float, pitch: Float, dist: Int, fullOnly: Boolean): BlockPos? {
        if (Minecraft.getInstance().player == null || Minecraft.getInstance().level == null) return null
        val end = Vec3.directionFromRotation(pitch, yaw).scale(dist.toDouble()).add(start)
        val world: ClientLevel = Minecraft.getInstance().level!!

        val direction = end.subtract(start)

        val step = IntArray(3)
        for (i in 0..2) {
            step[i] = sign(getCoord(direction, i)).toInt()
        }

        val invDirection = DoubleArray(3)
        for (i in 0..2) {
            val d = getCoord(direction, i)
            invDirection[i] = if (d != 0.0) (1.0 / d) else Double.Companion.MAX_VALUE
        }

        val tDelta = DoubleArray(3)
        for (i in 0..2) {
            tDelta[i] = invDirection[i] * step[i]
        }

        val currentPos = IntArray(3)
        val endPos = IntArray(3)
        for (i in 0..2) {
            currentPos[i] = floor(getCoord(start, i)).toInt()
            endPos[i] = floor(getCoord(end, i)).toInt()
        }

        val tMax = DoubleArray(3)
        for (i in 0..2) {
            val startCoord = getCoord(start, i)
            tMax[i] = abs((floor(startCoord) + max(step[i], 0) - startCoord) * invDirection[i])
        }

        val pos = MutableBlockPos()
        repeat(1000) {
            pos.set(currentPos[0], currentPos[1], currentPos[2])

            if (!Minecraft.getInstance().level!!.hasChunk(pos.x shr 4, pos.z shr 4)) return null
            val chunk = world.getChunk(pos)

            val blockState = chunk.getBlockState(pos)
            val currentBlock = blockState.block
            val currentBlockId = Block.getId(currentBlock.defaultBlockState())

            if (aboveEtherwarpIds.get(currentBlockId)) {
                pos.set(pos.x, pos.y + 1, pos.z)
            }

            if (!validEtherwarpSpaceIds.get(currentBlockId)) {
                val footBlockId = Block.getId(
                    chunk.getBlockState(
                        BlockPos(
                            pos.x,
                            pos.y + 1,
                            pos.z
                        )
                    )
                        .block.defaultBlockState()
                )
                if (!validEtherwarpSpaceIds.get(footBlockId) || invalidEtherwarpSpaceIds.get(footBlockId) || (fullOnly && !blockState.isCollisionShapeFullBlock(
                        Minecraft.getInstance().level!!,
                        pos
                    ))
                ) return null

                val headBlockId = Block.getId(
                    chunk.getBlockState(
                        BlockPos(
                            pos.getX(),
                            pos.getY() + 2,
                            pos.getZ()
                        )
                    )
                        .getBlock().defaultBlockState()
                )
                if (!validEtherwarpSpaceIds.get(headBlockId) || invalidEtherwarpSpaceIds.get(headBlockId)) return null

                return pos
            }

            if (currentPos[0] == endPos[0] && currentPos[1] == endPos[1] && currentPos[2] == endPos[2]) {
                return null
            }
            val minIndex: Int = if (tMax[0] <= tMax[1]) {
                if (tMax[0] <= tMax[2]) 0 else 2
            } else {
                if (tMax[1] <= tMax[2]) 1 else 2
            }

            tMax[minIndex] += tDelta[minIndex]
            currentPos[minIndex] += step[minIndex]
        }

        return null
    }

    fun getEtherPosFromOrigin(origin: Vec3, yaw: Float, pitch: Float, dist: Int): Pair<BlockPos?, Boolean> {
        if (mc.player == null) return Pair(null, false)

        val endPos = Vec3.directionFromRotation(pitch, yaw).scale(dist.toDouble()).add(origin)
        return traverseVoxels(origin, endPos)
    }

    fun getEtherPosFromOrigin(origin: Vec3, distance: Int): Pair<BlockPos?, Boolean> {
        if (mc.player == null) return Pair(null, false)

        val endPos = mc.player!!.lookAngle.scale(distance.toDouble()).add(origin)
        return traverseVoxels(origin, endPos)
    }

    private fun getCoord(vec: Vec3, i: Int): Double {
        return when (i) {
            0 -> vec.x
            1 -> vec.y
            2 -> vec.z
            else -> 0.0
        }
    }

    private fun traverseVoxels(start: Vec3, end: Vec3): Pair<BlockPos?, Boolean> {
        if (mc.level == null) return Pair(null, false)
        val world: ClientLevel = mc.level!!

        val direction = end.subtract(start)

        val step = IntArray(3)
        for (i in 0..2) {
            step[i] = sign(getCoord(direction, i)).toInt()
        }

        val invDirection = DoubleArray(3)
        for (i in 0..2) {
            val d = getCoord(direction, i)
            invDirection[i] = if (d != 0.0) (1.0 / d) else Double.Companion.MAX_VALUE
        }

        val tDelta = DoubleArray(3)
        for (i in 0..2) {
            tDelta[i] = invDirection[i] * step[i]
        }

        val currentPos = IntArray(3)
        val endPos = IntArray(3)
        for (i in 0..2) {
            currentPos[i] = floor(getCoord(start, i)).toInt()
            endPos[i] = floor(getCoord(end, i)).toInt()
        }

        val tMax = DoubleArray(3)
        for (i in 0..2) {
            val startCoord = getCoord(start, i)
            tMax[i] = abs((floor(startCoord) + max(step[i], 0) - startCoord) * invDirection[i])
        }

        val pos = MutableBlockPos()

        repeat(1000) {
            pos.set(currentPos[0], currentPos[1], currentPos[2])

            if (!Minecraft.getInstance().level!!.hasChunk(pos.x shr 4, pos.z shr 4)) return Pair(null, false)
            val chunk = world.getChunk(pos)

            val blockState = chunk.getBlockState(pos)
            val currentBlock = blockState.getBlock()
            val currentBlockId = Block.getId(currentBlock.defaultBlockState())

            if (aboveEtherwarpIds.get(currentBlockId)) {
                pos.set(pos.x, pos.y + 1, pos.z)
            }

            if (!validEtherwarpSpaceIds.get(currentBlockId)) {
                val footPos = BlockPos(
                    pos.x,
                    pos.y + 1,
                    pos.z
                )

                val footState = chunk.getBlockState(footPos)
                val footBlock = footState.block
                val footBlockId = Block.getId(footBlock.defaultBlockState())

                if (!validEtherwarpSpaceIds.get(footBlockId) || invalidEtherwarpSpaceIds.get(footBlockId)) return Pair(
                    pos,
                    false
                )

                val headPos = BlockPos(
                    pos.x,
                    pos.y + 2,
                    pos.z
                )

                val headState = chunk.getBlockState(headPos)
                val headBlock = headState.block
                val headBlockId = Block.getId(headBlock.defaultBlockState())

                if (!validEtherwarpSpaceIds.get(headBlockId) || invalidEtherwarpSpaceIds.get(headBlockId)) return Pair(
                    pos,
                    false
                )

                return Pair(pos, true)
            }

            if (currentPos.contentEquals(endPos)) {
                return Pair(null, false)
            }

            val minIndex: Int
            if (tMax[0] <= tMax[1]) {
                minIndex = if (tMax[0] <= tMax[2]) 0 else 2
            } else {
                minIndex = if (tMax[1] <= tMax[2]) 1 else 2
            }

            tMax[minIndex] += tDelta[minIndex]
            currentPos[minIndex] += step[minIndex]
        }

        return Pair(null, false)
    }

    private fun getBlockId(pos: BlockPos, chunk: ChunkAccess): Int {
        return Block.getId(chunk.getBlockState(pos).block.defaultBlockState())
    }

    fun isValidEtherwarpPosition(pos: BlockPos): Boolean {
        if (Minecraft.getInstance().level == null) return false
        val chunk = Minecraft.getInstance().level!!.getChunk(pos)

        if (validEtherwarpSpaceIds.get(getBlockId(pos, chunk))) return false

        val footBlockId = getBlockId(pos.above(1), chunk)
        if (!validEtherwarpSpaceIds.get(footBlockId) || invalidEtherwarpSpaceIds.get(footBlockId)) return false

        val headBlockId = getBlockId(pos.above(2), chunk)
        return validEtherwarpSpaceIds.get(headBlockId) && !invalidEtherwarpSpaceIds.get(headBlockId)
    }

    fun rayTraceBlock(maxDistance: Int, yaw: Float, pitch: Float, playerEyePos: Vec3): Vec3? {
        val roundedYaw = round(yaw.toDouble(), 14) * DEGREES_TO_RADIAN
        val roundedPitch = round(pitch.toDouble(), 14) * DEGREES_TO_RADIAN

        val cosPitch = cos(roundedPitch)
        val dx = -cosPitch * sin(roundedYaw)
        val dy = -sin(roundedPitch)
        val dz = cosPitch * cos(roundedYaw)

        var x = floor(playerEyePos.x()).toInt()
        var y = floor(playerEyePos.y()).toInt()
        var z = floor(playerEyePos.z()).toInt()

        val stepX = if (dx < 0) -1 else 1
        val stepY = if (dy < 0) -1 else 1
        val stepZ = if (dz < 0) -1 else 1

        val tDeltaX = abs(1.0 / dx)
        val tDeltaY = abs(1.0 / dy)
        val tDeltaZ = abs(1.0 / dz)

        var tMaxX = (if (dx < 0) playerEyePos.x() - x else x + 1 - playerEyePos.x()) * tDeltaX
        var tMaxY = (if (dy < 0) playerEyePos.y() - y else y + 1 - playerEyePos.y()) * tDeltaY
        var tMaxZ = (if (dz < 0) playerEyePos.z() - z else z + 1 - playerEyePos.z()) * tDeltaZ

        if (!isAir(BlockPos(x, y, z))) {
            return Vec3(playerEyePos.x(), playerEyePos.y(), playerEyePos.z())
        }

        var i = 0
        while (i < maxDistance) {
            i++

            val c = min(tMaxX, min(tMaxY, tMaxZ))

            val hitX = ((playerEyePos.x() + dx * c) * 1e10).roundToInt() * 1e-10
            val hitY = ((playerEyePos.y() + dy * c) * 1e10).roundToInt() * 1e-10
            val hitZ = ((playerEyePos.z() + dz * c) * 1e10).roundToInt() * 1e-10

            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                x += stepX
                tMaxX += tDeltaX
            } else if (tMaxY < tMaxZ) {
                y += stepY
                tMaxY += tDeltaY
            } else {
                z += stepZ
                tMaxZ += tDeltaZ
            }

            if (!isAir(BlockPos(x, y, z))) {
                return Vec3(hitX, hitY, hitZ)
            }
        }

        return null
    }

    private fun isAir(pos: BlockPos): Boolean {
        if (Minecraft.getInstance().level == null
            || !Minecraft.getInstance().level!!.hasChunk(pos.x shr 4, pos.z shr 4)
        ) return true
        val block = Minecraft.getInstance().level!!.getBlockState(pos).block
        val currentBlockId = Block.getId(block.defaultBlockState())
        // ChatUtils.chat(block.getName() + " : " + bl);
        return validEtherwarpSpaceIds.get(currentBlockId)
    }

    private fun round(value: Double, places: Int): Double {
        val scale = 10.0.pow(places.toDouble())
        return (value * scale).roundToInt() / scale
    }

    fun predictTeleport(distance: Int, start: Vec3, yaw: Float, pitch: Float): Vec3? {
        return predictTeleportCandidates(distance, start, yaw, pitch).firstOrNull()
    }

    fun predictTeleportCandidates(distance: Int, start: Vec3, yaw: Float, pitch: Float): List<Vec3> {
        val forward: Vec3 = vec3FromRotation(pitch, yaw).multiply(1.0 / STEPS)
        val player: Vec3 = start.add(0.0, getEyeHeight().toDouble(), 0.0)
        var cur: Vec3 = player
        var i = 0

        fun candidatesFrom(rayPoint: Vec3): List<Vec3> {
            val traversedVoxels = traceVoxelPath(player, rayPoint)
            val primaryBlock = rayPoint.toBlockPos()
            val primaryIndex = traversedVoxels.indexOfLast { it == primaryBlock }
            val primary = Vec3(
                primaryBlock.x + 0.5,
                primaryBlock.y.toDouble(),
                primaryBlock.z + 0.5
            )
            if (primaryIndex < 0) return listOf(primary)

            return buildList {
                add(primary)
                for (index in primaryIndex - 1 downTo 0) {
                    val block = traversedVoxels[index]
                    add(Vec3(block.x + 0.5, block.y.toDouble(), block.z + 0.5))
                }
            }
        }

        while (true) {
            if (i.toDouble() < distance.toDouble() * STEPS) {
                // full block

                if (i.toDouble() % STEPS == 0.0 && !isSpecial(cur) && !isIgnored(cur)) {
                    cur = cur.add(forward.multiply(-STEPS))
                    return if (i != 0 && isIgnored(cur))
                        candidatesFrom(cur)
                    else
                        emptyList()
                }

                //
                if ((isIgnored2(cur) || !inBB(cur)) && (isIgnored2(cur.add(0.0, 1.0, 0.0)) || !inBB(
                        cur.add(
                            0.0,
                            1.0,
                            0.0
                        )
                    ))
                ) {
                    cur = cur.add(forward)
                    ++i
                    continue
                }

                cur = cur.add(forward.multiply(-STEPS))
                if (i == 0 || !isIgnored(cur) && inBB(cur) || !isIgnored(cur.add(0.0, 1.0, 0.0)) && inBB(
                        cur.add(
                            0.0,
                            1.0,
                            0.0
                        )
                    )
                ) {
                    return emptyList()
                }
            }

            val pos: Vec3 = player.add(vec3FromRotation(pitch, yaw).multiply(floor(i.toDouble() / STEPS)))
            if ((isIgnored(cur) || !inBB(cur)) && (isIgnored(cur.add(0.0, 1.0, 0.0)) || !inBB(
                    cur.add(
                        0.0,
                        1.0,
                        0.0
                    )
                ))
            ) {
                return candidatesFrom(pos)
            }

            return emptyList()
        }
    }

    private fun traceVoxelPath(start: Vec3, end: Vec3): List<BlockPos> {
        var x = floor(start.x).toInt()
        var y = floor(start.y).toInt()
        var z = floor(start.z).toInt()
        val endX = floor(end.x).toInt()
        val endY = floor(end.y).toInt()
        val endZ = floor(end.z).toInt()

        val direction = end.subtract(start)
        val stepX = sign(direction.x).toInt()
        val stepY = sign(direction.y).toInt()
        val stepZ = sign(direction.z).toInt()

        val tDeltaX = if (direction.x == 0.0) Double.POSITIVE_INFINITY else abs(1.0 / direction.x)
        val tDeltaY = if (direction.y == 0.0) Double.POSITIVE_INFINITY else abs(1.0 / direction.y)
        val tDeltaZ = if (direction.z == 0.0) Double.POSITIVE_INFINITY else abs(1.0 / direction.z)

        var tMaxX = if (stepX == 0) Double.POSITIVE_INFINITY
        else ((if (stepX > 0) x + 1.0 else x.toDouble()) - start.x) / direction.x
        var tMaxY = if (stepY == 0) Double.POSITIVE_INFINITY
        else ((if (stepY > 0) y + 1.0 else y.toDouble()) - start.y) / direction.y
        var tMaxZ = if (stepZ == 0) Double.POSITIVE_INFINITY
        else ((if (stepZ > 0) z + 1.0 else z.toDouble()) - start.z) / direction.z

        val path = mutableListOf<BlockPos>()
        val tieEpsilon = 1.0E-10

        while (x != endX || y != endY || z != endZ) {
            val exitT = min(tMaxX, min(tMaxY, tMaxZ))
            path.add(BlockPos(x, y, z))

            if (abs(tMaxX - exitT) <= tieEpsilon) {
                x += stepX
                tMaxX += tDeltaX
            }
            if (abs(tMaxY - exitT) <= tieEpsilon) {
                y += stepY
                tMaxY += tDeltaY
            }
            if (abs(tMaxZ - exitT) <= tieEpsilon) {
                z += stepZ
                tMaxZ += tDeltaZ
            }
        }

        path.add(BlockPos(endX, endY, endZ))
        return path
    }

    // hypixel probably isnt using the other poses yet
    fun getPose(): Pose {
        if (isSneaking()) return Pose.CROUCHING
        if (isSwimming()) return Pose.SWIMMING
        return Pose.STANDING
    }

    fun getSneakHeight(): Float {
        return mc.player!!.getEyeHeight(Pose.CROUCHING)
    }

    fun getEyeHeight(): Float {
        return mc.player!!.getEyeHeight(getPose())
    }

    fun getEyeHeight(pose: Pose?): Float {
        return mc.player!!.getEyeHeight(pose!!)
    }

    fun isSneaking(): Boolean {
        if (mc.player == null) return false
        return mc.player!!.lastSentInput.shift()
    }

    fun isSwimming(): Boolean {
        if (mc.player == null) return false
        return mc.player!!.isVisuallySwimming
    }


    // so like do we just use pose now orrr
    // yes
    /**
     * Deprecated
     * Use [EtherUtils.getEyeHeight] instead
     * @param sneak If the player should be sneaking
     * @return The eye height
     */
    @Deprecated("")
    fun getEyeHeight(sneak: Boolean): Double {
        return (if (sneak) getSneakHeight() else STAND_EYE_HEIGHT) as Double
    }

    fun predictTeleportNoCheck(distance: Int, start: Vec3, yaw: Float, pitch: Float): Vec3 {
        val player: Vec3 = start.add(0.0, STAND_EYE_HEIGHT, 0.0)
        val dir: Vec3 = vec3FromRotation(pitch, yaw)
        val end: Vec3 = player.add(dir.multiply(distance.toDouble()))
        return Vec3(
            floor(end.x()) + 0.5,
            floor(end.y()),
            floor(end.z()) + 0.5
        )
    }

    private fun isIgnored(pos: Vec3): Boolean {
        val blockPos = pos.toBlockPos()
        if (hasProtrudingCollisionFromBelow(blockPos)) return false

        val state = mc.level!!.getBlockState(blockPos)
        return isIgnored(state)
    }

    private fun isIgnored(state: BlockState): Boolean {
        return IGNORED_BLOCKS.contains(state.getBlock())
                || IGNORED_BLOCKS_CLASSES.stream()
            .anyMatch { c: Class<out Block?>? -> c!!.isInstance(state.getBlock()) }
    }

    private fun isIgnored2(pos: Vec3): Boolean {
        val blockPos = pos.toBlockPos()
        if (hasProtrudingCollisionFromBelow(blockPos)) return false

        val state = mc.level!!.getBlockState(blockPos)
        return isIgnored(state) || state.block is SlabBlock
    }

    private fun hasProtrudingCollisionFromBelow(pos: BlockPos): Boolean {
        val level = mc.level ?: return false
        val below = pos.below()
        val belowShape = level.getBlockState(below).getCollisionShape(level, below)
        return !belowShape.isEmpty && belowShape.bounds().maxY > 1.0
    }

    fun isSpecial(pos: Vec3): Boolean {
        val state = mc.level!!.getBlockState(pos.toBlockPos())
        return SPECIAL_BLOCKS.stream().anyMatch { c: Class<out Block?>? -> c!!.isInstance(state.getBlock()) }
    }

    fun inBB(pos: Vec3): Boolean {
        val blockPos = pos.toBlockPos()

        // Hypixel treats a collision shape extending from the block below as occupying
        // this whole voxel for Instant Transmission ray prediction.
        if (hasProtrudingCollisionFromBelow(blockPos)) return true

        // if (!isSpecial(x, y, z)) return true;
        val block = mc.level!!.getBlockState(blockPos)
        val bb = block.getShape(mc.level!!, blockPos).bounds()
        return bb.contains(pos)
    }

    /** EngineerClient's measured Hypixel 1.8 blink law for Instant Transmission and Wither Impact. */
    fun predictBlinkTeleport(
        distance: Int,
        start: Vec3,
        yaw: Float,
        pitch: Float,
        swimming: Boolean
    ): Vec3? {
        val level = mc.level ?: return null
        val eye = if (swimming) BlinkTeleportLaw.SWIM_EYE else BlinkTeleportLaw.STAND_EYE
        return BlinkTeleportLaw.blink(
            start.x, start.y, start.z,
            yaw, pitch,
            distance,
            BlinkTeleportCells(level),
            eye
        )?.let { Vec3(it[0], it[1], it[2]) }
    }

    private class BlinkTeleportCells(private val level: ClientLevel) : BlinkTeleportLaw.Cells {
        private val pos = BlockPos.MutableBlockPos()

        override fun id(x: Int, y: Int, z: Int): String =
            BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.set(x, y, z)).block).path

        override fun top(x: Int, y: Int, z: Int): Double {
            val shape = level.getBlockState(pos.set(x, y, z)).getCollisionShape(level, pos)
            return if (shape.isEmpty) 0.0 else shape.max(Direction.Axis.Y)
        }

        override fun boxes(x: Int, y: Int, z: Int): List<DoubleArray> {
            val state = level.getBlockState(pos.set(x, y, z))
            return blinkTeleportShapes.getOrPut(state) {
                val properties = HashMap<String, String>()
                state.getValues().forEach { properties[it.property().name] = it.valueName() }
                BlinkTeleportLaw.shapes(BuiltInRegistries.BLOCK.getKey(state.block).path) { properties[it] }
            }
        }
    }

    private val blinkTeleportShapes = IdentityHashMap<BlockState, List<DoubleArray>>()

    private object BlinkTeleportLaw {
        const val STAND_EYE = 1.62
        /** Swimming (or crawling): the server casts from this eye whatever the sneak key. */
        const val SWIM_EYE = 0.4

        /** One cell of the world: its block id (no "minecraft:") and the top of its collision shape (0 when it has none). */
        interface Cells {
            fun id(x: Int, y: Int, z: Int): String
            fun top(x: Int, y: Int, z: Int): Double

            /**
             * The cell's collision boxes, each (minX, minY, minZ, maxX, maxY, maxZ) relative to the cell (the blink's line check).
             * Default: one box over the whole cell up to [top], exact for full blocks and bottom slabs only. A world that has the
             * block states should give [shapes]: a wall or fence as a whole cell 1.5 high ends a blink that passes beside it
             * (2026-11-12 misses: two AOTV blinks past cobblestone walls and stairs refused by the law, moved by the server).
             */
            fun boxes(x: Int, y: Int, z: Int): List<DoubleArray> {
                val t = top(x, y, z)
                return if (t > 0.0) listOf(doubleArrayOf(0.0, 0.0, 0.0, 1.0, t, 1.0)) else emptyList()
            }
        }

        private fun box(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double) = doubleArrayOf(x0, y0, z0, x1, y1, z1)
        private val FULL = listOf(box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0))
        private val HALF = mapOf(
            "north" to box(0.0, 0.0, 0.0, 1.0, 1.0, 0.5), "south" to box(0.0, 0.0, 0.5, 1.0, 1.0, 1.0),
            "west" to box(0.0, 0.0, 0.0, 0.5, 1.0, 1.0), "east" to box(0.5, 0.0, 0.0, 1.0, 1.0, 1.0),
        )
        private val LEFT = mapOf("north" to "west", "west" to "south", "south" to "east", "east" to "north")
        private val OPP = mapOf("north" to "south", "south" to "north", "east" to "west", "west" to "east")
        private fun inter(a: DoubleArray, b: DoubleArray) = DoubleArray(6) { if (it < 3) max(a[it], b[it]) else min(a[it], b[it]) }

        /**
         * A solid block's collision boxes on Hypixel's 1.8 server, relative to the cell (alldata query/world.mjs boxesOf, the shapes
         * the blink's line check was measured with): [id] without "minecraft:", [prop] a property of its modern state ("facing",
         * "half", "north", ...). Not-solid blocks get none: the line check only looks at solid ones.
         */
        fun shapes(id: String, prop: (String) -> String?): List<DoubleArray> {
            if (!isSolid(id)) return emptyList()
            fun on(k: String) = prop(k).let { it != null && it != "none" && it != "false" }
            return when {
                id.endsWith("_slab") -> when (prop("type")) {
                    "double" -> FULL
                    "top" -> listOf(box(0.0, 0.5, 0.0, 1.0, 1.0, 1.0))
                    else -> listOf(box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0))
                }
                id.endsWith("_stairs") -> {
                    val top = prop("half") == "top"
                    val slab = if (top) box(0.0, 0.5, 0.0, 1.0, 1.0, 1.0) else box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0)
                    val f = prop("facing") ?: "north"
                    val l = LEFT.getValue(f); val r = OPP.getValue(l)
                    val h = HALF.getValue(f)
                    val up = when (prop("shape")) {
                        "outer_left" -> listOf(inter(h, HALF.getValue(l)))
                        "outer_right" -> listOf(inter(h, HALF.getValue(r)))
                        "inner_left" -> listOf(h, inter(HALF.getValue(OPP.getValue(f)), HALF.getValue(l)))
                        "inner_right" -> listOf(h, inter(HALF.getValue(OPP.getValue(f)), HALF.getValue(r)))
                        else -> listOf(h)
                    }
                    listOf(slab) + up.map { it.copyOf().also { b -> b[1] = if (top) 0.0 else 0.5; b[4] = if (top) 0.5 else 1.0 } }
                }
                id.endsWith("_wall") -> {
                    val n = on("north"); val s = on("south"); val w = on("west"); val e = on("east")
                    var x0 = 0.25; var x1 = 0.75; var z0 = 0.25; var z1 = 0.75
                    if (n) z0 = 0.0; if (s) z1 = 1.0; if (w) x0 = 0.0; if (e) x1 = 1.0
                    if (n && s && !w && !e) { x0 = 0.3125; x1 = 0.6875 } else if (!n && !s && w && e) { z0 = 0.3125; z1 = 0.6875 }
                    listOf(box(x0, 0.0, z0, x1, 1.5, z1))
                }
                id.endsWith("_fence") -> {
                    val n = on("north"); val s = on("south"); val w = on("west"); val e = on("east")
                    val out = mutableListOf(box(0.375, 0.0, 0.375, 0.625, 1.5, 0.625))
                    if (n || s) out += box(0.375, 0.0, if (n) 0.0 else 0.375, 0.625, 1.5, if (s) 1.0 else 0.625)
                    if (w || e) out += box(if (w) 0.0 else 0.375, 0.0, 0.375, if (e) 1.0 else 0.625, 1.5, 0.625)
                    out
                }
                id.endsWith("_fence_gate") -> when {
                    prop("open") == "true" -> emptyList()
                    prop("facing") == "north" || prop("facing") == "south" -> listOf(box(0.0, 0.0, 0.375, 1.0, 1.5, 0.625))
                    else -> listOf(box(0.375, 0.0, 0.0, 0.625, 1.5, 1.0))
                }
                id == "iron_bars" || id.endsWith("glass_pane") -> {
                    val n = on("north"); val s = on("south"); val w = on("west"); val e = on("east"); val any = n || s || w || e
                    val out = mutableListOf<DoubleArray>()
                    if ((!w || !e) && any) { if (w) out += box(0.0, 0.0, 0.4375, 0.5, 1.0, 0.5625) else if (e) out += box(0.5, 0.0, 0.4375, 1.0, 1.0, 0.5625) }
                    else out += box(0.0, 0.0, 0.4375, 1.0, 1.0, 0.5625)
                    if ((!n || !s) && any) { if (n) out += box(0.4375, 0.0, 0.0, 0.5625, 1.0, 0.5) else if (s) out += box(0.4375, 0.0, 0.5, 0.5625, 1.0, 1.0) }
                    else out += box(0.4375, 0.0, 0.0, 0.5625, 1.0, 1.0)
                    out
                }
                id.endsWith("_trapdoor") -> {
                    val t = 0.1875
                    if (prop("open") == "true") listOf(when (prop("facing")) {
                        "north" -> box(0.0, 0.0, 1 - t, 1.0, 1.0, 1.0); "south" -> box(0.0, 0.0, 0.0, 1.0, 1.0, t)
                        "west" -> box(1 - t, 0.0, 0.0, 1.0, 1.0, 1.0); else -> box(0.0, 0.0, 0.0, t, 1.0, 1.0)
                    }) else listOf(if (prop("half") == "top") box(0.0, 1 - t, 0.0, 1.0, 1.0, 1.0) else box(0.0, 0.0, 0.0, 1.0, t, 1.0))
                }
                id.endsWith("_door") -> {
                    val t = 0.1875; val r = prop("hinge") == "right"
                    fun side(f: String?) = when (f) {
                        "east" -> box(0.0, 0.0, 0.0, t, 1.0, 1.0); "west" -> box(1 - t, 0.0, 0.0, 1.0, 1.0, 1.0)
                        "south" -> box(0.0, 0.0, 0.0, 1.0, 1.0, t); else -> box(0.0, 0.0, 1 - t, 1.0, 1.0, 1.0)
                    }
                    if (prop("open") != "true") listOf(side(prop("facing"))) else listOf(when (prop("facing")) {
                        "east" -> if (r) box(0.0, 0.0, 1 - t, 1.0, 1.0, 1.0) else box(0.0, 0.0, 0.0, 1.0, 1.0, t)
                        "west" -> if (r) box(0.0, 0.0, 0.0, 1.0, 1.0, t) else box(0.0, 0.0, 1 - t, 1.0, 1.0, 1.0)
                        "south" -> if (r) box(0.0, 0.0, 0.0, t, 1.0, 1.0) else box(1 - t, 0.0, 0.0, 1.0, 1.0, 1.0)
                        else -> if (r) box(1 - t, 0.0, 0.0, 1.0, 1.0, 1.0) else box(0.0, 0.0, 0.0, t, 1.0, 1.0)
                    })
                }
                (flags(id) and F_CHEST) != 0 -> listOf(box(0.0625, 0.0, 0.0625, 0.9375, 0.875, 0.9375))
                id == "hopper" || id == "cauldron" || id == "water_cauldron" || id == "lava_cauldron" -> listOf(
                    box(0.0, 0.0, 0.0, 1.0, if (id == "hopper") 0.625 else 0.3125, 1.0), box(0.0, 0.0, 0.0, 0.125, 1.0, 1.0),
                    box(0.0, 0.0, 0.0, 1.0, 1.0, 0.125), box(0.875, 0.0, 0.0, 1.0, 1.0, 1.0), box(0.0, 0.0, 0.875, 1.0, 1.0, 1.0),
                )
                id.endsWith("anvil") -> listOf(if (prop("facing") == "east" || prop("facing") == "west") box(0.0, 0.0, 0.125, 1.0, 1.0, 0.875) else box(0.125, 0.0, 0.0, 0.875, 1.0, 1.0))
                id == "end_portal_frame" -> listOf(box(0.0, 0.0, 0.0, 1.0, 0.8125, 1.0)) + (if (prop("eye") == "true") listOf(box(0.3125, 0.8125, 0.3125, 0.6875, 1.0, 0.6875)) else emptyList())
                id == "enchanting_table" -> listOf(box(0.0, 0.0, 0.0, 1.0, 0.75, 1.0))
                id.endsWith("daylight_detector") -> listOf(box(0.0, 0.0, 0.0, 1.0, 0.375, 1.0))
                id == "brewing_stand" -> listOf(box(0.4375, 0.0, 0.4375, 0.5625, 0.875, 0.5625), box(0.0, 0.0, 0.0, 1.0, 0.125, 1.0))
                id == "cake" -> listOf(box(0.0625 + 0.125 * (prop("bites")?.toIntOrNull() ?: 0), 0.0, 0.0625, 0.9375, 0.5, 0.9375))
                id.endsWith("_bed") -> listOf(box(0.0, 0.0, 0.0, 1.0, 0.5625, 1.0))
                id == "soul_sand" -> listOf(box(0.0, 0.0, 0.0, 1.0, 0.875, 1.0))
                id == "dragon_egg" -> listOf(box(0.0625, 0.0, 0.0625, 0.9375, 1.0, 0.9375))
                id == "cactus" -> listOf(box(0.0625, 0.0, 0.0625, 0.9375, 0.9375, 0.9375))
                id == "cobweb" || id.endsWith("_sign") || id.endsWith("_banner") || id.endsWith("_pressure_plate") || id == "moving_piston" -> emptyList()
                else -> FULL
            }
        }

        /** The look vector for a yaw and pitch in degrees (Minecraft's). */
        private fun look(yaw: Float, pitch: Float): DoubleArray {
            val y = Math.toRadians(yaw.toDouble()); val p = Math.toRadians(pitch.toDouble())
            return doubleArrayOf(-sin(y) * cos(p), -sin(p), cos(y) * cos(p))
        }

        /**
         * The blink (AOTE, AOTV, Wither Impact): #items.blink-ray and #items.blink-refusal, LAW = tall + body + exact. 92.7%
         * exactly right over 13,443 BR casts (items-teleports-br's "line between steps checked exactly" row: 31 more blinks and
         * 14 more refusals right than without the line check).
         *
         * - From the eye (feet + 1.62 standing, 1.27 sneaking) along the look, whole-block steps p_i = eye + i * look, i = 1..D.
         * - The line from the step before (p_0 the eye) to the step must not enter a solid block's collision box: a corner the
         *   ray grazes between two steps ends the walk.
         * - A step whose cell is solid (1.8 material) or sits on a block taller than a cell ends the walk.
         * - A step you fit in is a landing: feet in the cell under the step's cell, or the step's cell itself when the one under
         *   is solid or tall; the feet cell and the one above it not solid, and the feet cell not on a tall block. A step you
         *   don't fit in is passed over and the walk goes on (alldata ends the walk there): four blinks through a one-high gap in
         *   an iron bar wall went through it (2026-11-12 misses), and none in that capture stopped at one.
         * - You land on the last landing at (x.5, feet, z.5). None: refused.
         * - A landing in your own column is refused when it's your spot, under 1.5 straight up, or under 0.55 straight down.
         */
        fun blink(fx: Double, fy: Double, fz: Double, yaw: Float, pitch: Float, distance: Int, w: Cells, eye: Double): DoubleArray? {
            val d = look(yaw, pitch)
            val ey = fy + eye
            fun solid(x: Int, y: Int, z: Int) = isSolid(w.id(x, y, z))
            fun tall(x: Int, y: Int, z: Int) = w.top(x, y - 1, z) > 1.0
            fun feet(x: Int, y: Int, z: Int) = if (solid(x, y - 1, z) || tall(x, y - 1, z)) y else y - 1
            fun at(i: Int) = doubleArrayOf(fx + d[0] * i, ey + d[1] * i, fz + d[2] * i)
            var land: DoubleArray? = null
            for (i in 1..distance) {
                if (lineHits(at(i - 1), at(i), w)) break
                val x = floor(fx + d[0] * i).toInt(); val y = floor(ey + d[1] * i).toInt(); val z = floor(fz + d[2] * i).toInt()
                if (solid(x, y, z) || tall(x, y, z)) break
                val f = feet(x, y, z)
                if (solid(x, f, z) || tall(x, f, z) || solid(x, f + 1, z)) continue
                land = doubleArrayOf(x + 0.5, f.toDouble(), z + 0.5)
            }
            val to = land ?: return null
            if (to[0] == floor(fx) + 0.5 && to[2] == floor(fz) + 0.5) {
                val dy = to[1] - fy
                if (if (dy >= 0) dy < 1.5 else -dy < 0.55) return null
            }
            return to
        }

        /** Whether the segment [a] -> [b] enters the collision box of a solid block (items-teleports-br's lineHits). */
        private fun lineHits(a: DoubleArray, b: DoubleArray, w: Cells): Boolean {
            for (x in floor(min(a[0], b[0])).toInt()..floor(max(a[0], b[0])).toInt())
                for (y in floor(min(a[1], b[1])).toInt()..floor(max(a[1], b[1])).toInt())
                    for (z in floor(min(a[2], b[2])).toInt()..floor(max(a[2], b[2])).toInt()) {
                        if (!isSolid(w.id(x, y, z))) continue
                        val cell = intArrayOf(x, y, z)
                        for (k in w.boxes(x, y, z)) {
                            var t0 = 0.0; var t1 = 1.0; var ok = true
                            for (n in 0..2) {
                                val lo = cell[n] + k[n]; val hi = cell[n] + k[n + 3]
                                val s = b[n] - a[n]
                                if (abs(s) < 1e-9) { ok = a[n] >= lo && a[n] <= hi; if (!ok) break; continue }
                                val u = (lo - a[n]) / s; val v = (hi - a[n]) / s
                                t0 = max(t0, min(u, v)); t1 = min(t1, max(u, v))
                                ok = t0 < t1
                                if (!ok) break
                            }
                            if (ok) return true
                        }
                    }
            return false
        }

        private val CHEST = Regex("^(chest|trapped_chest|ender_chest)$")

        /**
         * Hypixel 1.8 materials that aren't solid (alldata query/world.mjs NOT_SOLID), by block id without "minecraft:".
         * Anything else counts as solid.
         */
        private val NOT_SOLID = listOf(
            Regex("^(air|cave_air|void_air|water|lava|fire|soul_fire|nether_portal|end_portal|end_gateway)$"),
            Regex("(^|_)(torch|wall_torch)$"), Regex("^lever$"), Regex("_button$"), Regex("(^|_)rail$"), Regex("^redstone_wire$"),
            Regex("^tripwire(_hook)?$"), Regex("^ladder$"),
            Regex("(_head|_skull|_wall_head|_wall_skull)$"), Regex("^(flower_pot|potted_.*)$"), Regex("^(repeater|comparator)$"),
            Regex("_carpet$"), Regex("^snow$"), Regex("^vine$"),
            Regex("^(short_grass|tall_grass|grass|fern|large_fern|dead_bush|dandelion|poppy|blue_orchid|allium|azure_bluet|.*_tulip|oxeye_daisy|sunflower|lilac|rose_bush|peony|brown_mushroom|red_mushroom|wheat|carrots|potatoes|sugar_cane|lily_pad|.*_sapling|nether_wart|melon_stem|pumpkin_stem|attached_.*_stem|cocoa)$"),
        )

        private fun isSolid(blockId: String): Boolean = (flags(blockId) and F_SOLID) != 0

        private const val F_SOLID = 1
        private const val F_CHEST = 2

        // Block ids are a fixed set, so each one's regex answers are worked out once.
        private val FLAGS = ConcurrentHashMap<String, Int>()

        private fun flags(id: String): Int = FLAGS[id] ?: FLAGS.getOrPut(id) {
            (if (NOT_SOLID.none { it.containsMatchIn(id) }) F_SOLID else 0) or
                (if (CHEST.containsMatchIn(id)) F_CHEST else 0)
        }
    }
}

