package com.arxyt.colonypathingedition.core.building;

import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.api.equipment.registry.EquipmentTypeEntry;
import com.minecolonies.core.colony.buildings.workerbuildings.plantation.AbstractPlantationModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.stream.Stream;

import static com.arxyt.colonypathingedition.core.costants.AdditionalContants.PLANTATION_CHORUS_FRUIT;

public class ChorusFruitPlantModule extends AbstractPlantationModule {

    protected BlockPos harvestPos = null;

    private static final Direction[] CHORUS_GROWTH_DIRECTIONS = {
            Direction.UP,
            Direction.NORTH,
            Direction.SOUTH,
            Direction.EAST,
            Direction.WEST
    };

    /**
     * Default constructor.
     *
     * @param field    the field instance this module is working on.
     * @param fieldTag the tag of the field anchor block.
     * @param workTag  the tag of the working positions.
     * @param item     the item which is harvested.
     */
    public ChorusFruitPlantModule(
            final IBuildingExtension field,
            final String fieldTag,
            final String workTag,
            final Item item)
    {
        super(field, fieldTag, workTag, item);
    }

    @Override
    public PlantationModuleResult.Builder decideFieldWork(final Level world, final @NotNull BlockPos workingPosition)
    {
        ActionToPerform action = decideWorkAction(world, workingPosition);
        return switch (action)
        {
            case HARVEST -> new PlantationModuleResult.Builder()
                    .harvest(harvestPos != null ? harvestPos : workingPosition.above())
                    .pickNewPosition();
            case PLANT -> new PlantationModuleResult.Builder()
                    .plant(workingPosition.above())
                    .pickNewPosition();
            case CLEAR -> new PlantationModuleResult.Builder()
                    .clear(workingPosition.above())
                    .pickNewPosition();
            default -> PlantationModuleResult.NONE;
        };
    }

    /**
     * Responsible for deciding what action the AI is going to perform on a specific field position
     * depending on the state of the working position.
     *
     * @param world               the world reference that can be used for block state lookups.
     * @param plantingPosition    the specific position to check for.
     * @return the {@link PlantationModuleResult} that the AI is going to perform.
     */
    private ActionToPerform decideWorkAction(final Level world, final BlockPos plantingPosition)
    {
        BlockState blockState = world.getBlockState(plantingPosition.above());
        if (isValidPlantingBlock(blockState))
        {
            return ActionToPerform.PLANT;
        }

        if (isValidClearingBlock(blockState))
        {
            return ActionToPerform.CLEAR;
        }

        if (canHarvest(world, plantingPosition))
        {
            return ActionToPerform.HARVEST;
        }

        return ActionToPerform.NONE;
    }

    /**
     * Check if the block is a correct block for planting.
     * Defaults to being any air block.
     *
     * @param blockState the block state.
     * @return whether the block can be planted.
     */
    protected boolean isValidPlantingBlock(BlockState blockState)
    {
        return blockState.isAir();
    }

    /**
     * Check if the block is a correct block for clearing.
     *
     * @param blockState the block state.
     * @return whether the block can be cleared.
     */
    protected boolean isValidClearingBlock(BlockState blockState)
    {
        return !isValidHarvestBlock(blockState);
    }

    /**
     * Checks if the provided block at the given location is harvestable.
     *
     * @param world               the world reference that can be used for block state lookups.
     * @param plantingPosition    the specific position to check for.
     * @return true if plant is harvestable.
     */
    private boolean canHarvest(final Level world,
                               final BlockPos plantingPosition)
    {
        // Simple logic, we use AI coding here.
        BlockPos rootPos = null;
        for (int dy = 0; dy <= 1; dy++)
        {
            BlockPos candidate = plantingPosition.above(dy);
            if (isValidHarvestBlock(world.getBlockState(candidate)))
            {
                rootPos = candidate;
                break;
            }
        }

        if (rootPos == null)
        {
            return false;
        }

        Set<BlockPos> visited = new HashSet<>();
        boolean shouldHarvest = dfsChorusCount(world, rootPos, visited);

        if(!shouldHarvest || harvestPos == null) {
            harvestPos = rootPos;
        }
        return shouldHarvest;
    }

    private boolean dfsChorusCount(final Level world,
                                   final BlockPos pos,
                                   final Set<BlockPos> visited)
    {
        Deque<BlockPos> stack = new ArrayDeque<>();
        int count = 0;
        boolean hasActiveFlower = false;
        BlockPos recordedFlower = null;

        visited.add(pos);
        stack.push(pos);

        while (!stack.isEmpty())
        {
            BlockPos current = stack.pop();
            BlockState state = world.getBlockState(current);
            if (!isValidHarvestBlock(state))
            {
                continue;
            }

            if (++count > 16 && (harvestPos != null || count >= 36))
            {
                harvestPos = recordedFlower;
                return true;
            }

            if (state.is(Blocks.CHORUS_FLOWER)) {
                if(recordedFlower == null) {
                    recordedFlower = current;
                }
                if(state.getValue(ChorusFlowerBlock.AGE) < 5) {
                    hasActiveFlower = true;
                }
            }

            for (Direction dir : CHORUS_GROWTH_DIRECTIONS)
            {
                BlockPos neighbor = current.relative(dir);
                if (visited.add(neighbor)
                        && isValidHarvestBlock(world.getBlockState(neighbor)))
                {
                    stack.push(neighbor);
                }
            }
        }

        harvestPos = recordedFlower;
        return !hasActiveFlower;
    }

    /**
     * Check if the block is a correct block for harvesting.
     *
     * @param blockState the block state.
     * @return whether the block can be harvested.
     */
    protected boolean isValidHarvestBlock(BlockState blockState) {
        return (blockState.is(Blocks.CHORUS_PLANT) || blockState.is(Blocks.CHORUS_FLOWER));
    }

    @Override
    public EquipmentTypeEntry getRequiredTool() {
        return null;
    }

    @Override
    public BlockPos getNextWorkingPosition(final Level world)
    {
        for (BlockPos position : getWorkingPositions())
        {
            if (decideWorkAction(world, position) != ActionToPerform.NONE)
            {
                return position;
            }
        }

        return null;
    }

    @Override
    public int getActionLimit()
    {
        return 10;
    }

    @Override
    public List<ItemStack> getRequiredItemsForOperation()
    {
        return List.of(new ItemStack(getItem()));
    }

    @Override
    public BlockPos getPositionToWalkTo(final Level world, final BlockPos workingPosition)
    {
        return Stream.of(workingPosition.north(), workingPosition.south(), workingPosition.west(), workingPosition.east())
                .filter(pos -> world.getBlockState(pos).isAir())
                .findFirst()
                .orElse(workingPosition);
    }

    @Override
    public ResourceLocation getRequiredResearchEffect()
    {
        return PLANTATION_CHORUS_FRUIT;
    }
}
