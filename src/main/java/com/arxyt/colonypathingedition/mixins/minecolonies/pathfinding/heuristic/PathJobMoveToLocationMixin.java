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
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PathJobMoveToLocation.class, remap = false)
public abstract class PathJobMoveToLocationMixin extends AbstractPathJob {
    @Final @Shadow(remap = false) protected BlockPos destination;

    public PathJobMoveToLocationMixin(final Level world, @NotNull final BlockPos start, @NotNull final BlockPos end, final Mob entity)
    {
        super(world, start, end, new PathResult<PathJobMoveToLocation>(), entity);
    }

    @Inject(method = "computeHeuristic(III)D", at = @At("HEAD"), cancellable = true,remap = false)
    protected void computeHeuristic(int x, int y, int z, CallbackInfoReturnable<Double> cir) {
        final int distHorizon = DistanceUtils.manhattanDistanceHorizon(x, z, destination);
        final double distY = DistanceUtils.yDistanceWithHorizonDecay(distHorizon, y, destination.getY());
        cir.setReturnValue(distY + (distHorizon + 99) * distHorizon / 100);
    }

    @Override
    protected double getEndNodeScore(MNode n) {
        return BlockPosUtil.distManhattan(destination, n.x, n.y, n.z);
    }

    @Nullable
    @Override
    protected Path search()
    {
        return super.search();
    }

    @Override
    protected boolean isAtDestination(@NotNull final MNode n)
    {
        return BlockPosUtil.distSqr(destination, n.x, n.y, n.z) < 4 * 4 && SurfaceType.getSurfaceType(world, cachedBlockLookup.getBlockState(n.x, n.y - 1, n.z), tempWorldPos.set(n.x, n.y - 1, n.z), getPathingOptions())
                == SurfaceType.WALKABLE;
    }
}
