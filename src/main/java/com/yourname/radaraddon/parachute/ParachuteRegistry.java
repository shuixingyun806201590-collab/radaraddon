package com.yourname.radaraddon.parachute;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * PC-1 / PC-2 / PC-3 canopies: new ids only - items "paraglider" (滑翔伞), "parachute" (降落伞包, round), "cargo_chute"
 * (物资空投伞), "heavy_cargo_chute" (重型空投伞, three canopies), "airdrop_crate" (空投物资箱); entity types "parachute"
 * (a jumper's canopy, either kind) and "airdrop_crate".
 * No channel, packet or saved data (the entities' own tags). The items are listed in the main tab by its leftovers.
 * Top-level class.
 */
public final class ParachuteRegistry {
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Item> PARAGLIDER = ITEMS.register("paraglider", () -> new ParachuteItem(ParachuteEntity.GLIDER));
	public static final RegistryObject<Item> PACK = ITEMS.register("parachute", () -> new ParachuteItem(ParachuteEntity.ROUND));
	public static final RegistryObject<Item> CARGO_CHUTE = ITEMS.register("cargo_chute", () -> new CargoChuteItem(false));
	public static final RegistryObject<Item> HEAVY_CARGO_CHUTE = ITEMS.register("heavy_cargo_chute", () -> new CargoChuteItem(true));
	public static final RegistryObject<Item> AIRDROP_CRATE = ITEMS.register("airdrop_crate", AirdropCrateItem::new);
	/** The jumper's box (the canopy is drawn above it); tracked like a boat, every 2 ticks. */
	public static final RegistryObject<EntityType<ParachuteEntity>> PARACHUTE = ENTITIES.register("parachute",
			() -> EntityType.Builder.<ParachuteEntity>of(ParachuteEntity::new, MobCategory.MISC).sized(0.6F, 1.8F)
					.clientTrackingRange(10).updateInterval(2).build("radaraddon:parachute"));
	/** A crate's box (the block is drawn in it, the canopy above); the server flies it, tracked every 2 ticks. */
	public static final RegistryObject<EntityType<AirdropCrateEntity>> AIRDROP = ENTITIES.register("airdrop_crate",
			() -> EntityType.Builder.<AirdropCrateEntity>of(AirdropCrateEntity::new, MobCategory.MISC).sized(0.98F, 0.98F).fireImmune()
					.clientTrackingRange(10).updateInterval(2).build("radaraddon:airdrop_crate"));

	private ParachuteRegistry() {}

	public static void register(IEventBus bus) {
		ITEMS.register(bus);
		ENTITIES.register(bus);
	}
}
