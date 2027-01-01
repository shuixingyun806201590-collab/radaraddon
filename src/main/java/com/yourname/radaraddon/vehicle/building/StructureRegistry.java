package com.yourname.radaraddon.vehicle.building;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class StructureRegistry {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
    public static final RegistryObject<EntityType<FallingStructureEntity>> FALLING_STRUCTURE=TYPES.register("falling_structure",
            ()->EntityType.Builder.<FallingStructureEntity>of(FallingStructureEntity::new, MobCategory.MISC)
                    .sized(.5f,.5f).fireImmune().clientTrackingRange(12).updateInterval(20).build("radaraddon:falling_structure"));

    private StructureRegistry() {}

    public static void register(IEventBus bus) { TYPES.register(bus); }
}
