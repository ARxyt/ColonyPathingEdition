package com.arxyt.colonypathingedition.mixins.minecolonies.tavern;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.colony.interactionhandling.RecruitmentInteraction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import static com.arxyt.colonypathingedition.core.minecolonies.module.BuildingModules.TAVERN_RECRUIT;

@Mixin(value = RecruitmentInteraction.class, remap = false)
public abstract class RecruitmentInteractionMixin {

    /**
     * Wrap the trackStat call instead of capturing locals: the tavern building is the
     * call's first argument and its signature is unchanged across MineColonies versions,
     * so no LocalCapture (and no locals that can go out of sync) is needed.
     */
    @WrapOperation(
        method = "onServerResponseTriggered",
        at = @At(value = "INVOKE",
                 target = "Lcom/minecolonies/api/util/StatsUtil;trackStat(Lcom/minecolonies/api/colony/buildings/IBuilding;Ljava/lang/String;I)V"))
    private void colonypathingedition$markTavernDirtyAfterTrackStat(IBuilding building, String stat, int count,
                                                                   Operation<Void> original) {
        original.call(building, stat, count);
        if (building != null && building.hasModule(TAVERN_RECRUIT)) {
            building.getModule(TAVERN_RECRUIT).markDirty();
        }
    }
}
