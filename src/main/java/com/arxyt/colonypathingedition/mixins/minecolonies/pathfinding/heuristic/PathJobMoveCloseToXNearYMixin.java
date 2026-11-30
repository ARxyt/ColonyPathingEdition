package com.arxyt.colonypathingedition.mixins.minecolonies.pathfinding.heuristic;

import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.core.entity.pathfinding.MNode;
import com.minecolonies.core.entity.pathfinding.SurfaceType;
import com.minecolonies.core.entity.pathfinding.pathjobs.AbstractPathJob;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobMoveToLocation;
import com.minecolonies.core.entity.pathfinding.pathresults.PathResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobMoveCloseToXNearY;

@Mixin(value = PathJobMoveCloseToXNearY.class, remap = false)
public abstract class PathJobMoveCloseToXNearYMixin extends AbstractPathJob {
    @Final @Shadow(remap = false) public BlockPos desiredPosition;
    @Final @Shadow(remap = false) public BlockPos nearbyPosition;
    @Final @Shadow(remap = false) public int distToDesired;

    @Unique
    private double distBetweenTarget = 0;

    public PathJobMoveCloseToXNearYMixin(final Level world, @NotNull final BlockPos start, @NotNull final BlockPos end, final Mob entity)
    {
        super(world, start, end, new PathResult<PathJobMoveToLocation>(), entity);
    }

    @Override
    protected Path search()
    {
        distBetweenTarget = DistanceUtils.manhattanDistanceHorizon(desiredPosition, nearbyPosition);
        return super.search();
    }

    @Inject(method = "computeHeuristic(III)D", at = @At("HEAD"), cancellable = true, remap = false)
    protected void computeHeuristic(int x, int y, int z, CallbackInfoReturnable<Double> cir) {
        final double distHorizon = (DistanceUtils.manhattanDistanceHorizon(x, z, desiredPosition) * 2 + DistanceUtils.manhattanDistanceHorizon(x, z, nearbyPosition) - distBetweenTarget) / 3;
        final double yDist = DistanceUtils.yDistanceWithHorizonDecay(distHorizon, y, desiredPosition.getY());
        cir.setReturnValue(yDist + (distHorizon + 99) * distHorizon / 100);
    }

    @Override
    protected double getEndNodeScore(MNode n) {
        return BlockPosUtil.distManhattan(desiredPosition, n.x, n.y, n.z);
    }

    @Override
    protected boolean isAtDestination(@NotNull final MNode n)
    {
        return BlockPosUtil.distManhattan(desiredPosition, n.x, n.y, n.z) <= distToDesired
                && SurfaceType.getSurfaceType(world, cachedBlockLookup.getBlockState(n.x, n.y - 1, n.z), tempWorldPos.set(n.x, n.y - 1, n.z), getPathingOptions())
                == SurfaceType.WALKABLE;
    }
}
