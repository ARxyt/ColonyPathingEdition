package com.arxyt.colonypathingedition.mixins.minecolonies.farm;


import com.minecolonies.api.util.BlockPosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.util.List;

@Mixin(value = BlockPosUtil.class, remap = false)
public class getBlockDropMixin {

    /**
     * @author ARxyt
     * @reason Add missing this_entity
     */
    @Overwrite(remap = false)
    public static List<ItemStack> getBlockDrops(@NotNull final Level world, @NotNull final BlockPos coords, final int fortune, final ItemStack stack, final LivingEntity entity)
    {
        return world.getBlockState(coords).getDrops(new LootParams.Builder((ServerLevel) world)
                .withLuck(fortune)
                .withOptionalParameter(LootContextParams.BLOCK_ENTITY, world.getBlockEntity(coords))
                .withOptionalParameter(LootContextParams.THIS_ENTITY, entity)
                .withParameter(LootContextParams.ORIGIN, entity.position())
                .withParameter(LootContextParams.TOOL, stack));
    }
}
