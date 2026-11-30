package com.arxyt.colonypathingedition.mixins.minecolonies.pathfinding.heuristic;

import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobPathway;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PathJobPathway.class, remap = false)
public class PathJobPathwayMixin {
    @Final @Shadow(remap = false) private BlockPos end;

    @Inject(method = "computeHeuristic(III)D", at = @At("HEAD"), cancellable = true,remap = false)
    protected void computeHeuristic(int x, int y, int z, CallbackInfoReturnable<Double> cir) {
        final int distHorizon = DistanceUtils.manhattanDistanceHorizon(x, z, end);
        final double distY = DistanceUtils.yDistanceWithHorizonDecay(distHorizon, y, end.getY());
        cir.setReturnValue(distY + (distHorizon + 99) * distHorizon / 100);
    }
}

