package com.arxyt.colonypathingedition.mixins.minecolonies.pathfinding.heuristic;

import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.arxyt.colonypathingedition.mixins.minecolonies.pathfinding.AbstractPathJobMixin;
import com.minecolonies.core.entity.pathfinding.MNode;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobRaiderPathing;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PathJobRaiderPathing.class, remap = false)
public abstract class PathJobRaiderPathingMixin extends AbstractPathJobMixin {
    @Final @Shadow(remap = false) private BlockPos direction;

    @Override
    protected double modifyHeuristic(MNode nextNode, double heuristic, final BlockState state) {
        return heuristic;
    }

    @Override
    protected double modifyHeuristic(MNode node, MNode nextNode, double heuristic, double nextCost, boolean onRoad, boolean onRails)
    {
        if (onRails || onRoad) {
            heuristic *= onRoadPreference;
        }
        return heuristic;
    }

    @Override
    protected double getEndNodeScore(MNode n) {
        return DistanceUtils.chebyshevDistance(n.x, n.y, n.z, direction);
    }

    @Inject(method = "computeHeuristic(III)D", at = @At("HEAD"), cancellable = true,remap = false)
    protected void computeHeuristic(int x, int y, int z, CallbackInfoReturnable<Double> cir) {
        double heuristic = DistanceUtils.chebyshevDistance(x, y, z, direction) ;
        cir.setReturnValue((heuristic + 99) * heuristic / 100);
    }
}

