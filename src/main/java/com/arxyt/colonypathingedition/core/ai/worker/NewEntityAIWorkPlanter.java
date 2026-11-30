package com.arxyt.colonypathingedition.core.ai.worker;

import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.ldtteam.structurize.util.BlockUtils;
import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.api.colony.buildingextensions.plantation.IPlantationModule;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IConcreteDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.requestable.StackList;
import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.api.entity.citizen.VisibleCitizenStatus;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.equipment.registry.EquipmentTypeEntry;
import com.minecolonies.api.inventory.InventoryCitizen;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.Tuple;
import com.minecolonies.api.util.constant.TypeConstants;
import com.minecolonies.api.util.constant.translation.RequestSystemTranslationConstants;
import com.minecolonies.core.colony.buildingextensions.PlantationField;
import com.minecolonies.core.colony.buildings.modules.BuildingExtensionsModule;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingPlantation;
import com.minecolonies.core.colony.interactionhandling.StandardInteraction;
import com.minecolonies.core.colony.jobs.JobPlanter;
import com.minecolonies.core.entity.ai.workers.crafting.AbstractEntityAICrafting;
import com.minecolonies.core.entity.pathfinding.pathresults.PathResult;
import com.minecolonies.core.util.citizenutils.CitizenItemUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static com.arxyt.colonypathingedition.core.costants.AdditionalContants.*;
import static com.arxyt.colonypathingedition.core.costants.AdditionalContants.IMMEDIATELY_DELAY;
import static com.arxyt.colonypathingedition.core.costants.states.NewAIWorkerState.PLANTATION_GATHER_HARVESTS;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.*;
import static com.minecolonies.api.util.constant.CitizenConstants.TICKS_20;
import static com.minecolonies.api.util.constant.StatisticsConstants.ITEM_OBTAINED;
import static com.minecolonies.api.util.constant.TranslationConstants.NO_FREE_FIELDS;
import static com.minecolonies.core.colony.buildings.modules.BuildingModules.PLANTATION_FIELDS;
import static com.minecolonies.core.colony.buildings.modules.BuildingModules.STATS_MODULE;

public class NewEntityAIWorkPlanter extends AbstractEntityAICrafting<JobPlanter, BuildingPlantation>
{
    /**
     * The amount of bonemeal the worker should have at any time.
     */
    protected static final int BONEMEAL_TO_KEEP = 16;

    /**
     * Xp per harvesting block
     */
    private static final double XP_PER_HARVEST = 1;

    /**
     * The amount of actions performed on the current field.
     */
    private int currentFieldActionCount = 0;

    /**
     * The active result object.
     */
    private IPlantationModule.PlantationModuleResult activeModuleResult = null;

    private IConcreteDeliverable currentDeliverable;

    /**
     * If we return to a working state after pick up.
     */
    private AIWorkerState withSpecialReturn = START_WORKING;

    /**
     * If we should ignore distance to target.
     */
    private int timeOutWalking = 0;

    /**
     * If we had collected surrounding items.
     */
    private boolean hasGatheredHarvests = false;

    /**
     * Constructor for the planter.
     *
     * @param job a planter job to use.
     */
    public NewEntityAIWorkPlanter(@NotNull final JobPlanter job)
    {
        super(job);
        super.registerTargets(
                new AITarget(PREPARING, this::prepare, IMMEDIATELY_DELAY),
                new AITarget(PLANTATION_PICK_FIELD, this::pickField, IMMEDIATELY_DELAY),
                new AITarget(PLANTATION_DECIDE_FIELD_WORK, this::decideFieldWork, IMMEDIATELY_DELAY),
                new AITarget(PLANTATION_WORK_FIELD, this::workField, IMMEDIATELY_DELAY),
                new AITarget(PLANTATION_RETURN_TO_BUILDING, this::returnToBuilding, IMMEDIATELY_DELAY),
                new AITarget(PLANTATION_GATHER_HARVESTS, this::gatherHarvests, WALKING_DELAY));
        worker.setCanPickUpLoot(true);
    }

    private IAIState prepare()
    {
        if (job.getCurrentTask() != null)
        {
            return getNextCraftingState();
        }
        if (activeModuleResult != null)
        {
            setDelay(STUCK_DELAY);
            return PLANTATION_WORK_FIELD;
        }
        return PLANTATION_PICK_FIELD;
    }

    /**
     * Start the AI off by picking a field which to move towards.
     *
     * @return next state to go to.
     */
    private IAIState pickField()
    {
        worker.getCitizenData().setJobStatus(JobStatus.IDLE);
        if (building == null || building.getBuildingLevel() < 1)
        {
            worker.getCitizenData().setJobStatus(JobStatus.STUCK);
            setDelay(STUCK_DELAY);
            return IDLE;
        }

        BuildingExtensionsModule module = building.getFirstModuleOccurance(BuildingExtensionsModule.class);
        if (module.hasNoExtensions())
        {
            if (worker.getCitizenData() != null)
            {
                worker.getCitizenData().triggerInteraction(new StandardInteraction(Component.translatable(NO_FREE_FIELDS), ChatPriority.BLOCKING));
            }
            worker.getCitizenData().setJobStatus(JobStatus.STUCK);
            setDelay(STUCK_DELAY);
            return IDLE;
        }

        // Get the next field to work on, if any.
        final IBuildingExtension lastField = module.getCurrentExtension();
        final IBuildingExtension fieldToWork = module.getExtensionToWorkOn();
        if (fieldToWork != null)
        {
            // If we suddenly have to work on a new field, always reset the working position.
            // This is because if a field is unassigned from the worker in the middle of an ongoing action inside a module
            // the AI may not be able to return the appropriate information and accidentally end up in a situation
            // where he thinks his working position is still on another field.
            if (lastField != fieldToWork)
            {
                currentFieldActionCount = 0;
            }

            worker.getCitizenData().setVisibleStatus(VisibleCitizenStatus.WORKING);
            worker.getCitizenData().setJobStatus(JobStatus.WORKING);
            return PLANTATION_DECIDE_FIELD_WORK;
        }
        setDelay(STUCK_DELAY);
        return IDLE;
    }

    /**
     * Start moving the AI towards a specific field and decide what to do on this field.
     *
     * @return next state to go to.
     */
    private IAIState decideFieldWork()
    {
        PlantationField currentPlantationField = getCurrentField();
        if (currentPlantationField == null)
        {
            return PLANTATION_PICK_FIELD;
        }

        IPlantationModule planterModule = currentPlantationField.getModule();
        BlockPos position = planterModule.getNextWorkingPosition(world);
        if (position == null)
        {
            resetActiveField();
            setDelay(STUCK_DELAY);
            return PREPARING;
        }

        IPlantationModule.PlantationModuleResult.Builder result = planterModule.decideFieldWork(world, position);
        activeModuleResult = result.build(planterModule, position);
        return PLANTATION_WORK_FIELD;
    }

    private boolean reachSafePosToWork(BlockPos pos) {
        if (walkToSafePos(pos) || timeOutWalking >= DistanceUtils.dist(worker.blockPosition(), pos) * 5) {
            return true;
        }
        timeOutWalking ++;
        PathResult<?> navigator = worker.getNavigation().getPathResult();
        return (navigator == null || navigator.isDone()) && worker.getY() < pos.getY() && BlockPosUtil.distSqr(pos, worker.getBlockX(), pos.getY(), worker.getBlockZ()) < 4 * 4;
    }


    /**
     * Start moving the AI towards a specific field and decide what to do on this field.
     *
     * @return next state to go to.
     */
    private IAIState workField()
    {
        IPlantationModule planterModule = activeModuleResult.getModule();
        if (activeModuleResult.getActionPosition() != null && !reachSafePosToWork(planterModule.getPositionToWalkTo(world, activeModuleResult.getActionPosition())))
        {
            setDelay(WALKING_DELAY);
            return PLANTATION_WORK_FIELD;
        }

        final IPlantationModule.ActionToPerform action = activeModuleResult.getAction();
        ActionHandlerResult handlerResult = switch (action)
        {
            case NONE -> NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED;
            case PLANT -> handlePlantingAction();
            case BONEMEAL -> handleBonemealAction();
            case HARVEST -> handleMiningAction(true);
            case CLEAR -> handleMiningAction(false);
        };

        if (handlerResult.equals(NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED))
        {
            CitizenItemUtils.removeHeldItem(worker);

            if(action == IPlantationModule.ActionToPerform.HARVEST && !hasGatheredHarvests) {
                hasGatheredHarvests = true;
                setDelay(WALKING_DELAY);
                return PLANTATION_GATHER_HARVESTS;
            }
            hasGatheredHarvests = false;

            if (activeModuleResult.getAction().increasesActionCount())
            {
                currentFieldActionCount++;
                incrementActionsDone();
                worker.decreaseSaturationForContinuousAction();
            }

            IAIState result = PLANTATION_WORK_FIELD;
            if (activeModuleResult.shouldResetWorkingPosition())
            {
                result = PLANTATION_DECIDE_FIELD_WORK;
            }
            if (activeModuleResult.shouldResetCurrentField() || currentFieldActionCount >= planterModule.getActionLimit())
            {
                resetActiveField();

                result = PLANTATION_PICK_FIELD;
            }
            timeOutWalking = 0;
            activeModuleResult = null;
            return result;
        }
        else if (handlerResult.equals(NewEntityAIWorkPlanter.ActionHandlerResult.NEEDS_ITEM))
        {
            activeModuleResult = null;
            timeOutWalking = 0;
            return PLANTATION_RETURN_TO_BUILDING;
        }

        return PLANTATION_WORK_FIELD;
    }

    private IAIState gatherHarvests()
    {
        List<ItemEntity> itemEntityList = searchForItemEntity(new AABB(worker.blockPosition())
                .expandTowards(8, RANGE_VERTICAL_PICKUP * 4, 8)
                .expandTowards(-8, -RANGE_VERTICAL_PICKUP, -8));
        if (itemEntityList != null && !itemEntityList.isEmpty())
        {
            for (ItemEntity item: itemEntityList) {
                item.absMoveTo(worker.getBlockX() + 0.5d,worker.getBlockY(),worker.getBlockZ() + 0.5d);
            }
        }
        return PLANTATION_WORK_FIELD;
    }

    public List<ItemEntity> searchForItemEntity(final AABB boundingBox)
    {
        return  world.getEntitiesOfClass(ItemEntity.class, boundingBox)
                .stream()
                .filter(item -> item != null && item.isAlive() &&
                        (!item.getPersistentData().contains("PreventRemoteMovement") || !item.getPersistentData().getBoolean("PreventRemoteMovement")) &&
                        isItemWorthPickingUp(item.getItem()))
                .collect(Collectors.toList());
    }

    @Override
    public void onBlockDropReception(final List<ItemStack> blockDrops)
    {
        super.onBlockDropReception(blockDrops);
        for (final ItemStack stack : blockDrops)
        {
            building.getModule(STATS_MODULE).incrementBy(ITEM_OBTAINED + ";" + stack.getItem().getDescriptionId(), stack.getCount());
        }
    }

    /**
     * Start moving the AI back to their building for pickup requests, if no pickup request was made, return to IDLE.
     *
     * @return next state to go to.
     */
    private IAIState returnToBuilding()
    {
        if (!walkToBuilding())
        {
            setDelay(WALKING_DELAY);
            return getState();
        }

        if (needsCurrently != null)
        {
            withSpecialReturn = PREPARING;
            return GATHERING_REQUIRED_MATERIALS;
        }
        setDelay(STUCK_DELAY);
        return IDLE;
    }

    @Nullable
    private PlantationField getCurrentField()
    {
        BuildingExtensionsModule fieldsModule = building.getFirstModuleOccurance(BuildingExtensionsModule.class);
        if (fieldsModule.getCurrentExtension() instanceof PlantationField field)
        {
            return field;
        }
        return null;
    }

    private void resetActiveField()
    {
        BuildingExtensionsModule fieldsModule = building.getFirstModuleOccurance(BuildingExtensionsModule.class);
        fieldsModule.resetCurrentExtension();
        currentFieldActionCount = 0;
    }

    /**
     * Handles actions for planting an item on the ground.
     *
     * @return finished if the item was planted, busy if the worker is still busy planting, needs item if the item to plant does not exist.
     */
    private NewEntityAIWorkPlanter.ActionHandlerResult handlePlantingAction()
    {
        if (!Objects.isNull(activeModuleResult.getActionPosition()))
        {
            IPlantationModule planterModule = activeModuleResult.getModule();

            ItemStack currentStack = new ItemStack(planterModule.getItem());
            if (checkIfItemsUnavailable(new Stack(currentStack, planterModule.getPlantsToRequest(), 1)))
            {
                return NewEntityAIWorkPlanter.ActionHandlerResult.NEEDS_ITEM;
            }

            final int slot = InventoryUtils.findFirstSlotInItemHandlerWith(worker.getItemHandlerCitizen(), currentStack.getItem());
            CitizenItemUtils.setMainHeldItem(worker, slot);

            BlockState blockState = planterModule.getPlantingBlockState(world, activeModuleResult.getWorkingPosition(), BlockUtils.getBlockStateFromStack(currentStack));
            if (world.setBlockAndUpdate(activeModuleResult.getActionPosition(), blockState))
            {
                InventoryUtils.reduceStackInItemHandler(worker.getItemHandlerCitizen(), currentStack);
                CitizenItemUtils.removeHeldItem(worker);
                return NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED;
            }

            return NewEntityAIWorkPlanter.ActionHandlerResult.BUSY;
        }
        return NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED;
    }

    /**
     * Handles actions for using bonemeal on the ground.
     *
     * @return finished result if bonemeal was used, busy if the planter is busy planting, needs item if he's missing bonemeal.
     */
    private NewEntityAIWorkPlanter.ActionHandlerResult handleBonemealAction()
    {
        if (!Objects.isNull(activeModuleResult.getActionPosition()))
        {
            IPlantationModule planterModule = activeModuleResult.getModule();

            List<ItemStack> bonemeal = planterModule.getValidBonemeal().stream().map(ItemStack::new).toList();
            if (checkIfItemsUnavailable(new StackList(bonemeal,
                    RequestSystemTranslationConstants.REQUEST_TYPE_FERTILIZER,
                    BONEMEAL_TO_KEEP,
                    1)))
            {
                return NewEntityAIWorkPlanter.ActionHandlerResult.NEEDS_ITEM;
            }

            final int boneMealSlot =
                    InventoryUtils.findFirstSlotInItemHandlerWith(worker.getInventoryCitizen(), stack -> planterModule.getValidBonemeal().contains(stack.getItem()));
            final ItemStack stackInSlot = worker.getInventoryCitizen().getStackInSlot(boneMealSlot);
            planterModule.applyBonemeal(worker, activeModuleResult.getActionPosition(), stackInSlot, getFakePlayer());
        }
        return NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED;
    }

    /**
     * Handles actions for harvesting/clearing plants/blocks.
     *
     * @return finished if the item was harvested, busy if the worker is still busy harvesting, needs item if he's missing the necessary tool.
     */
    private NewEntityAIWorkPlanter.ActionHandlerResult handleMiningAction(boolean isHarvest)
    {
        if (!Objects.isNull(activeModuleResult.getActionPosition()))
        {
            if (!holdEfficientTool(world.getBlockState(activeModuleResult.getActionPosition()), activeModuleResult.getActionPosition()))
            {
                return NewEntityAIWorkPlanter.ActionHandlerResult.NEEDS_ITEM;
            }

            boolean mineResult = mineBlock(activeModuleResult.getActionPosition());
            if (mineResult)
            {
                CitizenItemUtils.pickupItems(worker);

                if (isHarvest)
                {
                    worker.getCitizenExperienceHandler().addExperience(XP_PER_HARVEST);
                }
            }

            return mineResult ? NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED : NewEntityAIWorkPlanter.ActionHandlerResult.BUSY;
        }
        return NewEntityAIWorkPlanter.ActionHandlerResult.FINISHED;
    }

    @Override
    public boolean holdEfficientTool(@NotNull final BlockState target, final BlockPos pos)
    {
        if (ModEquipmentTypes.shears.get().equals(activeModuleResult.getModule().getRequiredTool()))
        {
            int shearsSlot = getShears();
            if (shearsSlot != -1) {
                CitizenItemUtils.setHeldItem(worker, InteractionHand.MAIN_HAND, shearsSlot);
                return true;
            }
            checkForToolOrWeapon(ModEquipmentTypes.shears.get());
            return false;
        }
        return super.holdEfficientTool(target, pos);
    }

    protected int getShears()
    {
        final EquipmentTypeEntry toolType = ModEquipmentTypes.shears.get();

        @NotNull final InventoryCitizen inventory = worker.getInventoryCitizen();

        for (int i = 0; i < worker.getInventoryCitizen().getSlots(); i++)
        {
            final ItemStack item = inventory.getStackInSlot(i);
            final int level = toolType.getMiningLevel(item);

            if (level > -1)
            {
                return i;
            }
        }
        return -1;
    }

    /**
     * Checks if the planter has enough of a certain item in their inventory, or in their hut.
     *
     * @param deliverable the request that needs to be delivered.
     * @return false if the items are present in their own inventory, true if the items are in the hut or not present at all.
     */
    private boolean checkIfItemsUnavailable(final IConcreteDeliverable deliverable)
    {
        final int invCount =
                InventoryUtils.getItemCountInItemHandler(worker.getInventoryCitizen(), deliverable::matches);
        if (invCount >= deliverable.getMinimumCount())
        {
            return false;
        }

        currentDeliverable = deliverable;
        needsCurrently = new Tuple<>(deliverable::matches, deliverable.getCount());
        return true;
    }

    @Override
    protected void updateRenderMetaData()
    {
        worker.setRenderMetadata(getState() == CRAFT
                || getState() == PLANTATION_WORK_FIELD
                || getState() == PLANTATION_DECIDE_FIELD_WORK ? RENDER_META_WORKING : "");
    }

    @Override
    protected IAIState decide()
    {
        IAIState state = super.decide();

        if (state == IDLE)
        {
            return PREPARING;
        }
        return state;
    }

    @Override
    public IAIState getStateAfterPickUp()
    {
        if (currentDeliverable != null && !InventoryUtils.hasItemInItemHandler(worker.getInventoryCitizen(), currentDeliverable.getResult().getItem())
                && building.getOpenRequestsOfTypeFiltered(worker.getCitizenData(), TypeConstants.DELIVERABLE,
                (IRequest<? extends IDeliverable> r) -> currentDeliverable.getRequestedItems().stream().anyMatch(r.getRequest()::matches)).isEmpty()
                && building.getCompletedRequestsOfTypeFiltered(worker.getCitizenData(), TypeConstants.DELIVERABLE,
                (IRequest<? extends IDeliverable> r) -> currentDeliverable.getRequestedItems().stream().anyMatch(r.getRequest()::matches)).isEmpty())
        {
            worker.getCitizenData().createRequestAsync(currentDeliverable);
        }
        currentDeliverable = null;
        needsCurrently = null;

        AIWorkerState returnState = withSpecialReturn;
        withSpecialReturn = START_WORKING;
        return returnState;

    }

    @Override
    public IAIState afterDump(){
        IAIState state = super.afterDump();
        if (state == IDLE) {
            return START_WORKING;
        }
        return state;
    }

    @Override
    protected int getActionsDoneUntilDumping()
    {
        if (getState() != PLANTATION_DECIDE_FIELD_WORK && getState() != PLANTATION_WORK_FIELD)
        {
            return super.getActionsDoneUntilDumping();
        }

        PlantationField currentPlantationField = getCurrentField();
        if (currentPlantationField == null)
        {
            return super.getActionsDoneUntilDumping();
        }

        return currentPlantationField.getModule().getActionLimit();
    }

    @Override
    public Class<BuildingPlantation> getExpectedBuildingClass()
    {
        return BuildingPlantation.class;
    }

    @Override
    public boolean hasWorkToDo()
    {
        return true;
    }

    @Override
    public boolean canGoIdle()
    {
        if (building.getModule(PLANTATION_FIELDS).getExtensionToWorkOn() == null)
        {
            return !super.hasWorkToDo();
        }

        return false;
    }

    private enum ActionHandlerResult
    {
        FINISHED,
        BUSY,
        NEEDS_ITEM,
    }
}
