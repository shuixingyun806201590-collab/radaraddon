package com.yourname.radaraddon.parachute;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * PC-1 parachute: new ids only (item and entity type "parachute"); no channel, packet or saved data (the entity's own
 * tag: Color, State). The item is listed in the main tab by its leftovers. Top-level class.
 */
public final class ParachuteRegistry {
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Item> PACK = ITEMS.register("parachute", ParachuteItem::new);
	/** The jumper's box (the canopy is drawn above it); tracked like a boat, every 2 ticks. */
	public static final RegistryObject<EntityType<ParachuteEntity>> PARACHUTE = ENTITIES.register("parachute",
			() -> EntityType.Builder.<ParachuteEntity>of(ParachuteEntity::new, MobCategory.MISC).sized(0.6F, 1.8F)
					.clientTrackingRange(10).updateInterval(2).build("radaraddon:parachute"));

	private ParachuteRegistry() {}

	public static void register(IEventBus bus) {
		ITEMS.register(bus);
		ENTITIES.register(bus);
	}
}
