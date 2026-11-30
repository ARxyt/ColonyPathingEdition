package com.arxyt.colonypathingedition.mixins.minecolonies.pathfinding.navigator;

import com.arxyt.colonypathingedition.core.config.PathingConfig;
import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.ldtteam.domumornamentum.block.decorative.PanelBlock;
import com.minecolonies.api.entity.ModEntities;
import com.minecolonies.api.entity.other.MinecoloniesMinecart;
import com.minecolonies.api.entity.pathfinding.IStuckHandler;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.api.util.ShapeUtil;
import com.minecolonies.api.util.Vec3Mutable;
import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.core.entity.other.SittingEntity;
import com.minecolonies.core.entity.other.cavalry.CavalryHorseEntity;
import com.minecolonies.core.entity.pathfinding.PathFindingStatus;
import com.minecolonies.core.entity.pathfinding.PathPointExtended;
import com.minecolonies.core.entity.pathfinding.PathfindingUtils;
import com.minecolonies.core.entity.pathfinding.navigation.AbstractAdvancedPathNavigate;
import com.minecolonies.core.entity.pathfinding.navigation.MinecoloniesAdvancedPathNavigate;
import com.minecolonies.core.entity.pathfinding.pathjobs.AbstractPathJob;
import com.minecolonies.core.entity.pathfinding.pathresults.PathResult;
import com.minecolonies.core.util.WorkerUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import java.util.HashSet;

import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;

@Mixin(value = MinecoloniesAdvancedPathNavigate.class, remap = false)
public abstract class MinecoloniesAdvancedPathNavigateMixin extends AbstractAdvancedPathNavigate
{
    @Shadow(remap = false) public abstract double getSpeedFactor();
    @Shadow(remap = false) protected abstract Path convertPath(Path path);
    @Shadow(remap = false) protected abstract void onPathFinish();
    @Shadow(remap = false) protected abstract void processCompletedCalculationResult();
    @Shadow(remap = false) protected abstract BlockPos findBlockUnderEntity(@NotNull Entity parEntity);

    @Final @Shadow(remap = false) public static double MIN_Y_DISTANCE;
    @Final @Shadow(remap = false) private static double ON_PATH_SPEED_MULTIPLIER;

    @Shadow(remap = false) private @Nullable PathResult<? extends AbstractPathJob> pathResult;
    @Shadow(remap = false) private int checkStuckDelay;
    @Shadow(remap = false) private int pauseTicks;
    @Shadow(remap = false) private Vec3Mutable wantedPosition;
    @Shadow(remap = false) private boolean isSneaking;
    @Shadow(remap = false) private BlockPos.MutableBlockPos tempPos;
    @Shadow(remap = false) private long finishTime;
    @Shadow(remap = false) private int pauseTickBackupAmount;
    @Shadow(remap = false) private IStuckHandler<MinecoloniesAdvancedPathNavigate> stuckHandler;
    @Shadow(remap = false) private BlockPos spawnedPos;

    @Unique private int randomTimer = 15 + level.random.nextInt(5);
    @Unique private double lastDistanceToNextNodeOnRail = 0;

    @Unique private MinecoloniesAdvancedPathNavigate asNavigator() {
        return (MinecoloniesAdvancedPathNavigate)(Object)this;
    }

    public MinecoloniesAdvancedPathNavigateMixin(@NotNull final Mob entity, final Level world) {
        super(entity, world);
    }

    /**
     * Change 900 * 900 to (maxDistance)^2
     */
    @ModifyConstant(
            method = "setPathJob",
            constant = @Constant(doubleValue = 900 * 900),
            remap = false
    )
    private double modifyMaxDistanceSqr(double original)
    {
        return PathingConfig.MAX_PATHING_DISTANCE.get() * PathingConfig.MAX_PATHING_DISTANCE.get();
    }


    /**
     * @author ARxyt
     * @reason Try to rework, as minecolonies has said to rework this.
     */
    @Overwrite(remap = false)
    protected void followThePath()
    {
        getSpeedFactor();
        final int curNode = path.getNextNodeIndex();
        final int curNodeNext = curNode + 1;
        if (curNodeNext < path.getNodeCount())
        {
            if (!(path.getNode(curNode) instanceof PathPointExtended))
            {
                path = convertPath(path);
            }

            final PathPointExtended pEx = (PathPointExtended) path.getNode(curNode);
            final PathPointExtended pExNext = (PathPointExtended) path.getNode(curNodeNext);
            final PathPointExtended pExPre = getPreviousNodeI();


            final boolean isOnScaffold = this.level.getBlockState(pEx.asBlockPos()).getBlock() instanceof ScaffoldingBlock;
            final boolean pExPreOnLadder = pExPre != null && pExPre.isOnLadder();
            final boolean guessGoingDown = pExPre != null && pExPre.y > pEx.y;

            // We should press shift as we're on scaffolding.
            if (isOnScaffold) {
                ourEntity.setShiftKeyDown(guessGoingDown);
            }

            // As we're entering ladder, shouldn't do anything. We have done that in handleLadder already.
            if (pEx.isOnLadder() && !pExPreOnLadder) {
                return;
            }

            // An exact exit movement handle going down, official code works fine.
            if (pEx.isOnLadder() && !pExNext.isOnLadder() && guessGoingDown)
            {
                final Vec3 vec3 = getTempMobPos();
                if ((vec3.y - (double) pEx.y) < MIN_Y_DISTANCE) {
                    this.path.setNextNodeIndex(curNodeNext);
                }
                return;
            }

            // An exact exit movement handle going up, to handle jump on ladders.
            if (pExPreOnLadder && !pEx.isOnLadder() && pExNext.y > pEx.y) {
                final Vec3 vec3 = getTempMobPos();
                if (((double) pEx.y - vec3.y) <= 0 && readyForJump(pEx.asBlockPos().getCenter(), vec3)) {
                    this.path.setNextNodeIndex(curNodeNext);
                }
                return;
            }

            if (!pEx.isOnRails() && ourEntity.getVehicle() != null && !(ourEntity.getVehicle() instanceof CavalryHorseEntity))
            {
                final Entity entity = ourEntity.getVehicle();
                ourEntity.stopRiding();
                entity.remove(Entity.RemovalReason.DISCARDED);
            }
        }

        this.maxDistanceToWaypoint = 0.5F;
        boolean isTracking = PathfindingUtils.trackingMap.containsValue(ourEntity.getUUID());

        HashSet<BlockPos> reached = null;
        if (isTracking)
        {
            reached = new HashSet<>();
        }

        if (path.isDone())
        {
            onPathFinish();
            return;
        }

        // Look at multiple points, in case we're too fast
        final int thisIndex = this.path.getNextNodeIndex();
        final Node thisNode = path.getNode(thisIndex);
        final Vec3 thisPos = thisNode.asBlockPos().getCenter();
        double minDist = DistanceUtils.manhattanDistanceVWithYWeight(ourEntity.getX(), ourEntity.getY() + 0.5D, ourEntity.getZ(), thisPos, 0.5);
        boolean skipOnce = false;
        if(minDist < 0.5D){
            this.path.advance();
            skipOnce = true;
            if (isTracking)
            {
                reached.add(new BlockPos(thisNode.x, thisNode.y, thisNode.z));
            }
        }

        for (int i = thisIndex + 1; i < Math.min(this.path.getNodeCount() - 1, thisIndex + 5); i++)
        {
            final Vec3 pos = path.getNode(i).asBlockPos().getCenter();
            final double thisDist = DistanceUtils.manhattanDistanceVWithYWeight(ourEntity.getX(), ourEntity.getY() + 0.5D, ourEntity.getZ(), pos, 0.5);
            if(!skipOnce && thisDist < minDist) {
                if(DistanceUtils.dist2D(ourEntity.getX(), ourEntity.getZ(), pos) < 1.5 && ourEntity.getY() - pos.y > 1.5) {
                    break;
                }
                minDist = thisDist;
                this.path.advance();
                if (isTracking)
                {
                    final Node point = path.getNode(i - 1);
                    reached.add(new BlockPos(point.x, point.y, point.z));
                }
                continue;
            }
            if(thisDist < 0.5D) {
                this.path.advance();
                if (isTracking)
                {
                    final Node point = path.getNode(i);
                    reached.add(new BlockPos(point.x, point.y, point.z));
                }
            }
            break;
        }

        if (isTracking)
        {
            PathfindingUtils.syncDebugReachedPositions(reached, pathResult.getDebugWatchers());
            reached.clear();
        }

        if (path.isDone())
        {
            onPathFinish();
        }
    }

    /**
     * @author ARxyt
     * @reason Try to rework panel pathing.
     */
    @Overwrite(remap = false)
    public static double getSmartGroundY(final BlockGetter world, final BlockPos.MutableBlockPos pos, final double orgY)
    {
        BlockState state = world.getBlockState(pos);

        if (!state.isAir())
        {
            if (state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof PanelBlock)
            {
                return orgY;
            }

            final VoxelShape voxelshape = state.getCollisionShape(world, pos);
            if (!ShapeUtil.isEmpty(voxelshape))
            {
                return pos.getY() + ShapeUtil.max(voxelshape, Direction.Axis.Y);
            }
        }

        pos.set(pos.getX(), pos.getY() - 1, pos.getZ());

        state = world.getBlockState(pos);
        if (!state.isAir())
        {
            double alterY = 0;
            if(!state.getFluidState().isEmpty()) {
                alterY = 0.7;
            }
            final VoxelShape voxelshape = state.getCollisionShape(world, pos);
            if (!ShapeUtil.isEmpty(voxelshape))
            {
                return pos.getY() + Math.max(ShapeUtil.max(voxelshape, Direction.Axis.Y), alterY);
            }
        }

        return orgY;
    }

    @Override
    public void tick()
    {
        if (checkStuckDelay-- < 0)
        {
            checkStuckDelay = 10;
            stuckHandler.checkStuck(asNavigator());
        }

        if (pauseTicks > 0)
        {
            pauseTicks--;
        }

        if (pathResult != null)
        {
            if (!pathResult.isDone())
            {
                return;
            }
            else if (pathResult.getStatus() == PathFindingStatus.CALCULATION_COMPLETE)
            {
                processCompletedCalculationResult();
                wantedPosition.setEmpty();
            }
        }

        if (this.path == null || this.path.isDone())
        {
            if (pathResult != null)
            {
                pathResult.setStatus(PathFindingStatus.COMPLETE);

                // Cleanup pathresult if the entity forgot about it
                if (ourEntity.level().getGameTime() - finishTime > TICKS_SECOND * 20 + pauseTickBackupAmount)
                {
                    pathResult = null;
                }
            }

            if (!wantedPosition.empty())
            {
                mob.getMoveControl().setWantedPosition(wantedPosition.getX(), wantedPosition.getY(), wantedPosition.getZ(), speedModifier);
                wantedPosition.setEmpty();
            }
            return;
        }

        this.ourEntity.setYya(0);
        if (handleLadderLikePathing())
        {
            followThePath();
            return;
        }

        // we don't know if this will lower tps, so leave it as usual;
        if (--randomTimer < 0)
        {
            randomTimer = 15 + level.random.nextInt(5);
            if (WorkerUtil.isPathBlock(level.getBlockState(findBlockUnderEntity(ourEntity)).getBlock()))
            {
                speedModifier = ON_PATH_SPEED_MULTIPLIER * getSpeedFactor();
            }
            else
            {
                speedModifier = getSpeedFactor();
            }
        }

        if (isSneaking)
        {
            isSneaking = false;
            mob.setShiftKeyDown(false);
        }

        newHandleRails();

        ++this.tick;
        if (this.hasDelayedRecomputation)
        {
            this.recomputePath();
        }

        // The following block replaces mojangs super.tick(). Why you may ask? Because it's broken, that's why.
        // The moveHelper won't move up if standing in a block with an empty bounding box (put grass, 1 layer snow, mushroom in front of a solid block and have them try jump up).
        if (!this.isDone())
        {
            final int currentPathIndex = path.getNextNodeIndex();
            this.followThePath();

            if (this.path != null && !this.path.isDone())
            {
                if ((wantedPosition.empty() || currentPathIndex != path.getNextNodeIndex() && path.getNextNodeIndex() < path.getNodeCount()))
                {
                    Vec3 vector3d2 = path.getNextEntityPos(mob);
                    tempPos.set(Mth.floor(vector3d2.x), Mth.floor(vector3d2.y), Mth.floor(vector3d2.z));
                    if (ChunkPos.asLong(tempPos) == mob.chunkPosition().toLong() || WorldUtil.isEntityBlockLoaded(level, tempPos))
                    {
                        double xOffset = 0;
                        double zOffset = 0;
                        BlockState blockstate = this.mob.getBlockStateOn();
                        if(!(blockstate.getBlock() instanceof LadderBlock || blockstate.getBlock() instanceof VineBlock)) {
                            blockstate = level.getBlockState(this.mob.blockPosition().below());
                        }
                        if(blockstate.getBlock() instanceof LadderBlock) {
                            switch (blockstate.getValue(HorizontalDirectionalBlock.FACING)) {
                                case EAST -> xOffset = -0.2;
                                case WEST -> xOffset = 0.2;
                                case NORTH -> zOffset = 0.2;
                                case SOUTH -> zOffset = -0.2;
                            }
                            PathPointExtended previousNode = this.getPreviousNodeI();
                            PathPointExtended thisNode = this.getThisNodeI();
                            if(previousNode != null && previousNode.isOnLadder() && thisNode.y < previousNode.y) {
                                xOffset = -xOffset / 2;
                                zOffset = -zOffset / 2;
                            }
                        }
                        if(blockstate.getBlock() instanceof VineBlock && blockstate.hasProperty(HorizontalDirectionalBlock.FACING)) {
                            switch (blockstate.getValue(HorizontalDirectionalBlock.FACING)) {
                                case EAST -> xOffset = -0.2;
                                case WEST -> xOffset = 0.2;
                                case NORTH -> zOffset = 0.2;
                                case SOUTH -> zOffset = -0.2;
                            }
                        }
                        wantedPosition.set(vector3d2.x + xOffset,
                                getSmartGroundY(this.level, tempPos, vector3d2.y),
                                vector3d2.z + zOffset);
                    }
                }
            }

            if (!wantedPosition.empty())
            {
                mob.getMoveControl().setWantedPosition(wantedPosition.getX(), wantedPosition.getY(), wantedPosition.getZ(), speedModifier);
            }
        }
        // End of super.tick.

        if (pathResult != null && isDone())
        {
            pathResult.setStatus(PathFindingStatus.COMPLETE);

            // Cleanup pathresult if the entity forgot about it
            if (ourEntity.level().getGameTime() - finishTime > TICKS_SECOND * 20 + pauseTickBackupAmount)
            {
                pathResult = null;
            }
        }
    }

    // Handle rails
    private void newHandleRails()
    {
        if (this.path != null && !this.path.isDone())
        {

            final PathPointExtended pEx = (PathPointExtended) this.path.getNextNode();
            PathPointExtended pExNext = getNextNodeI();

            if (pEx.isOnRails())
            {
                handlePathOnRails(pEx, pExNext);
            }
            handleExitRails(pEx);
        }
        else {
            if (ourEntity.getVehicle() == null) {
                return;
            }

            final Entity entity = ourEntity.getVehicle();
            if(entity instanceof SittingEntity){
                return;
            }

            if ( this.getPath() == null || this.getPath().isDone() ){
                ourEntity.stopRiding();
                entity.remove(Entity.RemovalReason.DISCARDED);
            }
        }
    }

    private void handlePathOnRails(final PathPointExtended pEx, final PathPointExtended pExNext)
    {
        if (pEx.isRailsEntry())
        {
            tempPos.set(pEx.x, pEx.y, pEx.z);
            if (!spawnedPos.equals(tempPos))
            {
                final BlockState blockstate = level.getBlockState(tempPos);
                RailShape railshape = blockstate.getBlock() instanceof BaseRailBlock
                        ? ((BaseRailBlock) blockstate.getBlock()).getRailDirection(blockstate, level, tempPos, null)
                        : RailShape.NORTH_SOUTH;
                double yOffset = 0.0D;
                if (railshape.isAscending())
                {
                    yOffset = 0.5D;
                }

                if (mob.getVehicle() instanceof MinecoloniesMinecart minecart)
                {
                    minecart.setHurtDir(1);
                }
                else
                {
                    MinecoloniesMinecart minecart = ModEntities.MINECART.create(level);
                    final double x = pEx.x + 0.5D;
                    final double y = pEx.y + 0.625D + yOffset;
                    final double z = pEx.z + 0.5D;
                    minecart.setPos(x, y, z);
                    minecart.setDeltaMovement(Vec3.ZERO);
                    minecart.xo = x;
                    minecart.yo = y;
                    minecart.zo = z;


                    level.addFreshEntity(minecart);
                    minecart.setHurtDir(1);
                    mob.startRiding(minecart, true);
                }
                spawnedPos = tempPos.immutable();
            }
        }
        else
        {
            spawnedPos = BlockPos.ZERO;
        }

        if (mob.getVehicle() instanceof MinecoloniesMinecart minecart && pExNext != null)
        {
            final Vec3 motion = minecart.getDeltaMovement();
            double forward;
            switch (BlockPosUtil.directionFromDelta(pExNext.x - pEx.x, 0, pExNext.z - pEx.z).getOpposite())
            {
                case EAST:
                    forward = Math.min(Math.max(motion.x() - 1 * 0.01D, -1), 0);
                    minecart.setDeltaMovement(motion.add(forward == -1 ? -1 : -0.01D, 0.0D, 0.0D));
                    break;
                case WEST:
                    forward = Math.max(Math.min(motion.x() + 0.01D, 1), 0);
                    minecart.setDeltaMovement(motion.add(forward == 1 ? 1 : 0.01D, 0.0D, 0.0D));
                    break;
                case NORTH:
                    forward = Math.max(Math.min(motion.z() + 0.01D, 1), 0);
                    minecart.setDeltaMovement(motion.add(0.0D, 0.0D, forward == 1 ? 1 : 0.01D));
                    break;
                case SOUTH:
                    forward = Math.min(Math.max(motion.z() - 1 * 0.01D, -1), 0);
                    minecart.setDeltaMovement(motion.add(0.0D, 0.0D, forward == -1 ? -1 : -0.01D));
                    break;

                case DOWN:
                case UP:
                    // unreachable
                    break;
            }
        }
    }

    private void handleExitRails(final PathPointExtended pEx) {
        assert path != null;
        final Entity entity = ourEntity.getVehicle();
        if (!(entity instanceof MinecoloniesMinecart minecoloniesMinecart)) return;

        // Path correction: after dismounting, citizens will always teleport to the next path point, preventing path recalculation caused by random dismount positions.
        if(!pEx.isOnRails()) {
            ourEntity.stopRiding();
            entity.remove(Entity.RemovalReason.DISCARDED);
            ourEntity.teleportTo(pEx.x + 0.5, pEx.y, pEx.z + 0.5);
            return;
        }

        // Cache distance, to handle miss exit or wrongly railway selection.
        boolean shouldTeleport = false;
        final double nowDistance = DistanceUtils.dist(pEx.asBlockPos(), entity.blockPosition());
        if (lastDistanceToNextNodeOnRail > 5 && nowDistance > lastDistanceToNextNodeOnRail) {
            shouldTeleport = true;
        }
        lastDistanceToNextNodeOnRail = nowDistance;

        // Added derailment compensation: if derailed at a turn, they will teleport farther ahead, depending on the current speed.
        if (shouldTeleport || !minecoloniesMinecart.isOnRails()){
            Vec3 movement = minecoloniesMinecart.getDeltaMovement();
            double speed = movement.length();
            int nodeIndex = Math.min(this.path.getNodeCount() - 1, this.path.getNextNodeIndex() + (int) Math.ceil(speed / 0.4F));
            @NotNull final PathPointExtended tpPlace = (PathPointExtended) this.path.getNode(nodeIndex);
            this.path.setNextNodeIndex(nodeIndex);
            if (!tpPlace.isOnRails()) {
                ourEntity.stopRiding();
                entity.remove(Entity.RemovalReason.DISCARDED);
                ourEntity.teleportTo(tpPlace.x + 0.5, tpPlace.y, tpPlace.z + 0.5);
                return;
            }
            BlockPos tpPos = tpPlace.asBlockPos();
            if (entity.level().getBlockState(tpPos.below()).is(BlockTags.RAILS)) {
                tpPos = tpPos.below();
            }
            BlockState blockstate = entity.level().getBlockState(tpPos);
            double yOffset = 0.0D;
            RailShape railshape = blockstate.getBlock() instanceof BaseRailBlock
                    ? ((BaseRailBlock) blockstate.getBlock()).getRailDirection(blockstate, level, tpPos, null)
                    : RailShape.NORTH_SOUTH;
            if (railshape.isAscending()) {
                yOffset = 0.5D;
            }
            final double x = tpPlace.x + 0.5D;
            final double y = tpPlace.y + 0.625D + yOffset;
            final double z = tpPlace.z + 0.5D;
            minecoloniesMinecart.setPos(x, y, z);
            minecoloniesMinecart.xo = x;
            minecoloniesMinecart.yo = y;
            minecoloniesMinecart.zo = z;
            mob.startRiding(minecoloniesMinecart, true);
        }
    }

    private boolean handleLadderLikePathing()
    {
        // we have tested !this.path.isDone();
        assert this.path != null;
        final PathPointExtended thisNode = (PathPointExtended)(this.path.getNextNode());
        final PathPointExtended previousNode = getPreviousNodeI();
        final boolean preOnLadder = previousNode != null && previousNode.isOnLadder();
        if (!thisNode.isOnLadder())
        {
            if(preOnLadder) {
                wantedPosition.setEmpty();
            }
            return false;
        }

        final PathPointExtended nextNode = getNextNodeI();
        final boolean nextOnLadder = nextNode != null && nextNode.isOnLadder();
        final boolean guessGoingDown = previousNode != null && previousNode.y > thisNode.y;
        if(thisNode.isOnLadder() && !nextOnLadder && guessGoingDown) {
            return true;
        }

        final Entity entity;
        if ((entity = ourEntity.getVehicle()) != null)
        {
            ourEntity.stopRiding();
            if (!(entity instanceof CavalryHorseEntity))
            {
                entity.remove(Entity.RemovalReason.DISCARDED);
            }
        }

        // Ladder path follow
        if (path.getNextNodeIndex() < path.getNodeCount())
        {
            HashSet<BlockPos> reached = null;
            if (PathfindingUtils.trackingMap.containsValue(ourEntity.getUUID()))
            {
                reached = new HashSet<>();
            }

            final double nextX = thisNode.x + 0.5D;
            final double nextY = thisNode.y;
            final double nextZ = thisNode.z + 0.5D;
            // Ladder entry needs more exact position tracking, we want to center the citizen before doing movement in another axis
            if (thisNode.isOnLadder() && !preOnLadder)
            {
                double xOffset = 0;
                double zOffset = 0;
                BlockState blockstate = level.getBlockState(thisNode.asBlockPos());
                // Magic number 0.1, just sufficient.
                if(blockstate.getBlock() instanceof LadderBlock) {
                    switch (blockstate.getValue(HorizontalDirectionalBlock.FACING)) {
                        case EAST -> xOffset = 0.1;
                        case WEST -> xOffset = -0.1;
                        case NORTH -> zOffset = -0.1;
                        case SOUTH -> zOffset = 0.1;
                    }
                }
                ourEntity.xxa = 0;
                ourEntity.zza = 0;
                wantedPosition.set(nextX + xOffset, nextY, nextZ + zOffset);
                double distHorizon = wantedPosition.getX() + wantedPosition.getZ() - this.mob.getX() - this.mob.getZ();
                if (distHorizon < 0.2)
                {
                    if (reached != null)
                    {
                        reached.add(thisNode.asBlockPos());
                        PathfindingUtils.syncDebugReachedPositions(reached, pathResult.getDebugWatchers());
                    }
                    this.path.advance();
                }
                this.ourEntity.getMoveControl().setWantedPosition(nextX + xOffset, nextY, nextZ + zOffset, guessGoingDown ? 0.2 : 1);
            }
            // Scaling ladder, move
            else
            {
                final double diffX = Math.abs(this.mob.getX() - nextX);
                final double diffY = this.mob.getY() - nextY;
                final double diffZ = Math.abs(this.mob.getZ() - nextZ);
                if (diffX < 0.3 && diffZ < 0.3 && (Math.abs(diffY - 0.2) < 0.2 || (previousNode != null && previousNode.y == thisNode.y)))
                {
                    if (reached != null)
                    {
                        reached.add(thisNode.asBlockPos());
                        PathfindingUtils.syncDebugReachedPositions(reached, pathResult.getDebugWatchers());
                    }
                    this.path.setNextNodeIndex(path.getNextNodeIndex() + 1);
                }

                if (isDone())
                {
                    return true;
                }

                //  Ladder Workaround
                if (thisNode.isOnLadder())
                {
                    return doLadderMovement(thisNode, nextOnLadder, guessGoingDown);
                }
                return false;
            }
        }
        return true;
    }

    /**
     * Handles movement on a ladder
     *
     * @return true if a ladder is being handled
     */
    private boolean doLadderMovement(PathPointExtended thisNode, boolean nextOnLadder, boolean guessGoingDown)
    {
        //This way he is less nervous and gets up the ladder
        assert this.path != null;
        Vec3 vec3 = thisNode.asBlockPos().getCenter();

        double xOffset = 0;
        double zOffset = 0;
        final BlockState blockstate = level.getBlockState(thisNode.asBlockPos());
        if(blockstate.hasProperty(HorizontalDirectionalBlock.FACING)) {
            switch (blockstate.getValue(HorizontalDirectionalBlock.FACING)) {
                case EAST -> xOffset = -0.2;
                case WEST -> xOffset = 0.2;
                case NORTH -> zOffset = 0.2;
                case SOUTH -> zOffset = -0.2;
            }
        }
        if (!guessGoingDown && nextOnLadder && mob.getY() < thisNode.y + 1) {
            wantedPosition.set(vec3.x + xOffset , thisNode.y + 1, vec3.z + zOffset);
            this.ourEntity.getMoveControl().setWantedPosition(wantedPosition.getX(), wantedPosition.getY(), wantedPosition.getZ(), 1);
        }
        else {
            // I really don't know why, 0 works bad, should give a 0.05 offset, 0.1 or 0.2 is too much.
            // As we not reach the end, should give a 0.2 yOffset to ensure not miss the pos to change direction.
            xOffset = -xOffset / 4;
            zOffset = -zOffset / 4;
            wantedPosition.set(vec3.x + xOffset , thisNode.y + 0.2D, vec3.z + zOffset);
            this.ourEntity.getMoveControl().setWantedPosition(wantedPosition.getX(), wantedPosition.getY(), wantedPosition.getZ(), 1);
        }
        return true;
    }

    @Nullable
    private PathPointExtended getPreviousNodeI()
    {
        assert path != null;
        if (path.getNextNodeIndex() > 0)
        {
            return (PathPointExtended) path.getNode(path.getNextNodeIndex() - 1);
        }

        return null;
    }

    @NotNull
    private PathPointExtended getThisNodeI()
    {
        assert path != null;
        return (PathPointExtended) path.getNode(path.getNextNodeIndex());
    }

    @Nullable
    private PathPointExtended getNextNodeI() {
        assert path != null;
        if (path.getNextNodeIndex() + 1 < path.getNodeCount()) {
            return (PathPointExtended) path.getNode(path.getNextNodeIndex() + 1);
        }

        return null;
    }

    private boolean readyForJump(Vec3 thisPosCenter, Vec3 entityPos){
        final BlockState blockstate = this.mob.getBlockStateOn();
        if(blockstate.getBlock() instanceof LadderBlock) {
            switch (blockstate.getValue(HorizontalDirectionalBlock.FACING)) {
                case EAST -> {
                    return Math.abs(thisPosCenter.x - 0.2 - entityPos.x) < 0.1;
                }
                case WEST -> {
                    return Math.abs(thisPosCenter.x + 0.2 - entityPos.x) < 0.1;
                }
                case NORTH -> {
                    return Math.abs(thisPosCenter.z + 0.2 - entityPos.z) < 0.1;
                }
                case SOUTH -> {
                    return Math.abs(thisPosCenter.z - 0.2 - entityPos.z) < 0.1;
                }
            }
        }
        return true;
    }
}
