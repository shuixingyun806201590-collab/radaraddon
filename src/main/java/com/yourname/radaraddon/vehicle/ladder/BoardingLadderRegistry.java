package com.yourname.radaraddon.vehicle.ladder;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Boarding ladder (BL-1): new ids only (entity and item "boarding_ladder"); the main creative tab lists leftover items. */
public final class BoardingLadderRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final RegistryObject<EntityType<BoardingLadderEntity>> LADDER = ENTITIES.register("boarding_ladder",
            () -> EntityType.Builder.<BoardingLadderEntity>of(BoardingLadderEntity::new, MobCategory.MISC).sized(1.5f, .5f)
                    .clientTrackingRange(10).updateInterval(1).fireImmune().build("boarding_ladder"));
    public static final RegistryObject<Item> ITEM = ITEMS.register("boarding_ladder", () -> new BoardingLadderItem(new Item.Properties().stacksTo(1)));

    private BoardingLadderRegistry() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
    }
}
