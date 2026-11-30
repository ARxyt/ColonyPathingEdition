package com.arxyt.colonypathingedition.core.initializer;

import com.arxyt.colonypathingedition.ColonyPathingEdition;
import com.arxyt.colonypathingedition.core.building.ChorusFruitPlantModule;
import com.minecolonies.api.colony.buildingextensions.registry.BuildingExtensionRegistries;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.minecolonies.core.colony.buildingextensions.PlantationField;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Consumer;

import static com.arxyt.colonypathingedition.core.costants.AdditionalContants.CHORUS_FRUIT;
import static com.arxyt.colonypathingedition.core.costants.AdditionalContants.CHORUS_FRUIT_FIELD;

public class BuildingInitializer {
    public static final DeferredRegister<BuildingExtensionRegistries.BuildingExtensionEntry> DEFERRED_REGISTER =
            DeferredRegister.create(
                    CommonMinecoloniesAPIImpl.BUILDING_EXTENSIONS,
                    ColonyPathingEdition.MODID
            );

    public static final ResourceLocation PLANTATION_CHORUS_FRUIT_PLANTS_FIELD_ID =
            ResourceLocation.fromNamespaceAndPath(ColonyPathingEdition.MODID, "plantation_chorus_fruit");

    public static final DeferredHolder<BuildingExtensionRegistries.BuildingExtensionEntry, BuildingExtensionRegistries.BuildingExtensionEntry> plantationChorusFruit =
            createEntry(
                    PLANTATION_CHORUS_FRUIT_PLANTS_FIELD_ID,
                    builder -> builder.setExtensionProducer(PlantationField::new)
                            .addExtensionModuleProducer(field -> new ChorusFruitPlantModule(
                                    field,
                                    CHORUS_FRUIT_FIELD,
                                    CHORUS_FRUIT,
                                    Items.CHORUS_FLOWER
                            ))
            );

    private static DeferredHolder<BuildingExtensionRegistries.BuildingExtensionEntry, BuildingExtensionRegistries.BuildingExtensionEntry> createEntry(
            final ResourceLocation registryName,
            final Consumer<BuildingExtensionRegistries.BuildingExtensionEntry.Builder> builder)
    {
        BuildingExtensionRegistries.BuildingExtensionEntry.Builder field =
                new BuildingExtensionRegistries.BuildingExtensionEntry.Builder().setRegistryName(registryName);
        builder.accept(field);
        return DEFERRED_REGISTER.register(registryName.getPath(), field::createExtensionEntry);
    }

    private BuildingInitializer()
    {
        throw new IllegalStateException("Tried to initialize: BuildingInitializer but this is a Utility class.");
    }
}
