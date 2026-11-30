package com.arxyt.colonypathingedition.mixins.minecolonies.pathfinding.heuristic;

import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.core.entity.pathfinding.MNode;
import com.minecolonies.core.entity.pathfinding.pathjobs.AbstractPathJob;
import com.minecolonies.core.entity.pathfinding.pathjobs.IDestinationPathJob;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobMoveAwayFromLocation;
import com.minecolonies.core.entity.pathfinding.pathresults.PathResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = PathJobMoveAwayFromLocation.class, remap = false)
public abstract class PathJobMoveAwayFromLocationMixin extends AbstractPathJob implements IDestinationPathJob {
    @NotNull @Final @Shadow(remap = false) protected BlockPos avoid;

    @Final @Shadow(remap = false) protected int avoidDistance;

    public PathJobMoveAwayFromLocationMixin(
            final Level world,
            @NotNull final BlockPos start,
            final int range,
            final Mob entity
    ) {
        super(world, start, range, new PathResult<PathJobMoveAwayFromLocation>(), entity);
    }

    @Override
    protected double computeHeuristic(final int x, final int y, final int z)
    {
        final double manhattanHeavyY = DistanceUtils.manhattanDistanceV(x, y, z, avoid);
        return 2 * Math.max(avoidDistance, 15) / (1 + manhattanHeavyY);
    }

    @Override
    protected double modifyCost(
            final double cost,
            final MNode parent,
            final boolean swimstart,
            final boolean swimming,
            final int x,
            final int y,
            final int z,
            final BlockState state, final BlockState below)
    {
        final double dist = BlockPosUtil.dist(avoid, x, y, z);
        if ( dist <= 10 && BlockPosUtil.dist(avoid, parent.x, parent.y, parent.z) <= dist)
        {
            return cost + 500 / (1 + dist);
        }

        return cost;
    }

    @Override
    protected double getEndNodeScore(@NotNull final MNode n)
    {
        return n.getHeuristic();
    }

    @Override
    protected boolean isAtDestination(@NotNull final MNode n)
    {
        return DistanceUtils.manhattanDistanceV(n.x, n.y, n.z, avoid) > avoidDistance;
    }
}
