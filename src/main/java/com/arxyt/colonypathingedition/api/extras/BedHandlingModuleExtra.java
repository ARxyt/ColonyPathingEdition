package com.arxyt.colonypathingedition.api.extras;

import net.minecraft.core.BlockPos;

public interface BedHandlingModuleExtra {
    int getBedSize();
    void addBedPos(BlockPos pos);
}
