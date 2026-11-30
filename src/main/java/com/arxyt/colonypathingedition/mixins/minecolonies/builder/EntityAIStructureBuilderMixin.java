package com.arxyt.colonypathingedition.mixins.minecolonies.builder;

import com.arxyt.colonypathingedition.core.config.PathingConfig;
import com.arxyt.colonypathingedition.core.util.NewFoodUtils;
import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.managers.interfaces.IRegisteredStructureManager;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.api.util.FoodUtils;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.MathUtils;
import com.minecolonies.core.colony.buildings.modules.BedHandlingModule;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIStructureWithWorkOrder;
import com.minecolonies.core.entity.ai.workers.builder.EntityAIStructureBuilder;
import com.minecolonies.core.entity.pathfinding.navigation.MinecoloniesAdvancedPathNavigate;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobMoveCloseToXNearY;
import com.minecolonies.core.entity.pathfinding.pathresults.PathResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.List;

import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.*;
import static com.minecolonies.api.research.util.ResearchConstants.BLOCK_PLACE_SPEED;
import static com.minecolonies.api.util.constant.CitizenConstants.PROGRESS_MULTIPLIER;
import static com.minecolonies.api.util.constant.CitizenConstants.STANDARD_WORKING_RANGE;
import static com.minecolonies.core.colony.buildings.modules.BuildingModules.BED;

@Mixin(value = EntityAIStructureBuilder.class, remap = false)
public abstract class EntityAIStructureBuilderMixin extends AbstractEntityAIStructureWithWorkOrder<JobBuilder, BuildingBuilder> {

    @Shadow(remap = false) PathResult<?> gotoPath;

    @Unique private int repathCounter = 0;

    /**
     * 这是为了通过 abstract 语法才创建的实例化方法，实际上任何情况下这个类都不应该被实例化。
     * @param job 工作
     * @author sxtkl
     * @since 2025/7/21
     */
    public EntityAIStructureBuilderMixin(@NotNull JobBuilder job) {
        super(job);
        throw new RuntimeException("EntityAIStructureBuilderMixin 类不应被实例化！");
    }

    @Unique
    private boolean hasFood()
    {
        return NewFoodUtils.getBestFoodForCitizenWithRestaurantCheck(worker.getInventoryCitizen(), worker.getCitizenData() ,null ,true) != -1;
    }

    /**
     * 像矿工一样一边走一边工作，而非等到到达目的地，这个步骤需要开启一个寻路代理。
     * Work while moving like a miner, instead of waiting to reach the destination; this step requires activating a pathfinding proxy.
     * @return Whether block can be placed.
     * @author sxtkl
     * @since 2025/7/21
     */
    @Unique
    private boolean formalist(final BlockPos currentBlock) {
        workFrom = currentBlock;
        walkWithProxy(workFrom, STANDARD_WORKING_RANGE);
        return true;
    }

    /**
     * 像哨兵一样站在工地的某个位置开始工作。
     * Start working at a specific position on the construction site, like a sentinel.
     * @return Whether worker reached work site.
     * @author sxtkl ARxyt
     * @since 2025/8/19
     * repathCounter: use to count how many times we repath.
     */
    @Unique
    private boolean sentry() {
        BlockPos workPos = building.getWorkOrder().getLocation();
        if (workFrom == null) {
            if (gotoPath == null || gotoPath.isCancelled()) {
                final PathJobMoveCloseToXNearY pathJob = new PathJobMoveCloseToXNearY(world,
                        workPos,
                        workPos,
                        4,
                        worker);
                gotoPath = ((MinecoloniesAdvancedPathNavigate) worker.getNavigation()).setPathJob(pathJob, workPos, 1.0, false);
                pathJob.getPathingOptions().dropCost = 1.5;
                pathJob.extraNodes = 0;
            }
            else if (gotoPath.isDone()) {
                if (gotoPath.getPath() != null)
                {
                    workFrom = gotoPath.getPath().getTarget();
                }
                gotoPath = null;
            }
            return repathCounter >= 3;
        }
        BlockPos workerPos = worker.blockPosition();
        if (!walkToSafePos(workFrom) && DistanceUtils.distLightY(workerPos, workFrom) >= 10){
            return repathCounter >= 3;
        }
        if(DistanceUtils.distLightY(workPos, workFrom) >= 10){
            if(++repathCounter >= 3) {
                return true;
            }
            else {
                workFrom = null;
                return false;
            }
        }
        return true;
    }

    /**
     * 你的建筑工人会和神一样，无视物理法则直接在小屋平地起高楼。
     * Your construction workers will be like gods, ignoring the laws of physics and building tall structures directly on flat hut grounds.
     * @return always true
     * @author sxtkl
     * @since 2025/7/22
     */
    @Unique
    private boolean god() {
        return true;
    }

    /**
     * 你的建筑工人会像长臂猿一样，一边在工地上蹿下跳，一边无限距离得建造，当然前提是他们已经来到工地附近。
     * Your construction workers will behave like gibbons, leaping around the construction site while building at unlimited distances—of course, provided they are near the site.
     * @param currentBlock: As its name.
     * @return if we reach the region we can work, or if we spent too much time on the way.
     * @author sxtkl arxyt
     * @since 2026/5/1
     * repathCounter: use to count how much time we used on pathing.
     */
    @Unique
    private boolean gibbon(final BlockPos currentBlock) {
        boolean success = MathUtils.twoDimDistance(worker.blockPosition(), currentBlock) < PathingConfig.GIBBON_RANGE.get();
        if (workFrom == null || success) {
            if (gotoPath == null || gotoPath.isCancelled()) {
                final PathJobMoveCloseToXNearY pathJob = new PathJobMoveCloseToXNearY(world,
                        currentBlock,
                        building.getWorkOrder().getLocation(),
                        4,
                        worker);
                gotoPath = ((MinecoloniesAdvancedPathNavigate) worker.getNavigation()).setPathJob(pathJob, currentBlock, 1.0, false);
                pathJob.getPathingOptions().dropCost = 1.5;
                pathJob.extraNodes = 0;
            }
            else if (gotoPath.isDone()) {
                if (gotoPath.getPath() != null)
                {
                    workFrom = gotoPath.getPath().getTarget();
                }
                gotoPath = null;
            }
            if (workFrom == null) {
                return success || repathCounter >= 300;
            }
        }
        boolean hasReached = walkToSafePos(workFrom);
        if(hasReached){
            workFrom = null;
            repathCounter = 300;
        }
        if(success || repathCounter >= 300) {
            return true;
        }
        final double decrease = 1 - worker.getCitizenColonyHandler().getColonyOrRegister().getResearchManager().getResearchEffects().getEffectStrength(BLOCK_PLACE_SPEED);
        repathCounter += Math.max(2, (int)(BUILD_BLOCK_DELAY * PROGRESS_MULTIPLIER / (getPlaceSpeedLevel() / 2.0 + PROGRESS_MULTIPLIER) * decrease));
        if(repathCounter < 0) {
            repathCounter = 300;
            return true;
        }
        return false;
    }

    /**
     * 注入修改，使建筑工可以一边走一边放置方块
     * Main @Inject for builder mode.
     * @param currentBlock: As its name, and sometime useless.
     * @param cir: Callback information
     * @author sxtkl
     * @since 2025/7/21
     */
    @Inject(at = @At("HEAD"), method = "walkToConstructionSite", cancellable = true, remap = false)
    private void injectWalkToConstructionSite(BlockPos currentBlock, CallbackInfoReturnable<Boolean> cir) {
        switch (PathingConfig.BUILDER_MODE.get()) {
            case FORMALIST -> cir.setReturnValue(formalist(currentBlock));
            case SENTRY -> cir.setReturnValue(sentry());
            case GOD -> cir.setReturnValue(god());
            case GIBBON -> cir.setReturnValue(gibbon(currentBlock));
        }
    }


    /**
     * Reset repath counter，delay remaster.
     * @return original return
     */
    @Override
    protected IAIState structureStep(){
        IAIState returnState = super.structureStep();
        if(returnState == MINE_BLOCK) {
            setDelay(0);
            return MINE_BLOCK;
        }
        if (returnState != getState()){
            repathCounter = 0;
        }
        return returnState;
    }

    /**
     * Reset repath counter，delay remaster.
     * @return original return
     */
    @Override
    public IAIState doMining(){
        setDelay(1);
        if (blockToMine == null)
        {
            return BUILDING_STEP;
        }

        if (structurePlacer == null)
        {
            repathCounter = 0;
            return IDLE;
        }

        final BlockState worldState = world.getBlockState(blockToMine);
        if (worldState.getBlock() instanceof AirBlock || worldState.getBlock() == Blocks.WATER)
        {
            return BUILDING_STEP;
        }

        if (!walkToConstructionSite(blockToMine))
        {
            return getState();
        }

        if (!mineBlock(blockToMine, null))
        {
            worker.swing(InteractionHand.MAIN_HAND);
            return getState();
        }
        worker.decreaseSaturationForContinuousAction();
        return BUILDING_STEP;
    }

    /**
     * Take food before work.
     */
    @Inject(at = @At("RETURN"), method = "checkForWorkOrder", remap = false)
    private void takeFoodAfterCheckForWorkOrder(CallbackInfoReturnable<Boolean> cir) {
        if(cir.getReturnValue()) {
            if(!hasFood()) {
                final ItemStorage storageToGet = FoodUtils.checkForFoodInBuilding(worker.getCitizenData(), null, building);
                if (storageToGet != null) {
                    InventoryUtils.transferItemStackIntoNextBestSlotInItemHandler(building, storageToGet, 5, worker.getInventoryCitizen());
                }
            }
        }
    }

    /**
     * Request the warehouse to retrieve materials each time a building is completed.
     */
    @Inject(at = @At("RETURN"),method = "sendCompletionMessage", remap = false)
    protected void pickUpAfterSendCompletionMessage(final IWorkOrder wo, CallbackInfo ci) {
        if(job.getColony() != null) {
            final IRegisteredStructureManager buildingManager = job.getColony().getServerBuildingManager();
            final IBuilding building = buildingManager.getBuilding(wo.getLocation());
            if(building != null && building.hasModule(BED)) {
                BedHandlingModule module = building.getModule(BED);
                List<BlockPos> bedList = module.getRegisteredBlocks();
                for(BlockPos pos : bedList) {
                    final BlockState state = world.getBlockState(pos);
                    if (!state.hasProperty(BedBlock.PART)) {
                        module.removeBed(pos);
                    }
                    else if(state.getValue(BedBlock.PART) == BedPart.FOOT) {
                        if(state.hasProperty(BedBlock.FACING) && bedList.contains(pos.relative(state.getValue(BedBlock.FACING)))) {
                            module.removeBed(pos);
                        }
                    }
                }
            }
        }
        if (building.getPickUpPriority() > 0) {
            try {
                building.createPickupRequest(building.getPickUpPriority());
            }
            catch (NoSuchMethodError e) {
                try {
                    Method createPickupRequest = building.getClass().getMethod("createPickupRequest", int.class, boolean.class);
                    createPickupRequest.invoke(building, 64, true);
                }
                catch (Exception e2){
                    // nothing happens
                }
            }
        }
    }

    /**
     * 注入修改，修改建筑工人的接单位置，让建筑工人可以随时随地接单。
     * Change the construction worker’s job assignment location, allowing them to accept tasks anytime and anywhere.
     * @param cir: Callback information。Enable to accept tasks anytime and anywhere via config.
     * @author sxtkl
     * @since 2025/8/8
     */
    @Inject(at = @At("HEAD"), method = "startWorkingAtOwnBuilding", cancellable = true, remap = false)
    private void injectStartWorkingAtOwnBuilding(CallbackInfoReturnable<IAIState> cir) {
        if (!PathingConfig.BUILDER_TAKE_ORDERS_EVERYWHERE.get()) {
            return;
        }
        cir.setReturnValue(LOAD_STRUCTURE);
    }
}
