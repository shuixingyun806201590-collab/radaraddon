package com.yourname.radaraddon.parachute;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * PC-1 / PC-2 / PC-3 canopies: new ids only - items "paraglider" (滑翔伞), "parachute" (降落伞包, round), "cargo_chute"
 * (物资空投伞), "heavy_cargo_chute" (重型空投伞, three canopies), "airdrop_crate" (空投物资箱); entity types "parachute"
 * (a jumper's canopy, either kind) and "airdrop_crate"; PC-4 block / item / block entity "retro_chute" (火箭反推伞包) and
 * entity type "retro_canopy" (its canopies over a VS tank, not saved); PC-4 r5 particle types "retro_flame",
 * "retro_smoke", "retro_dust" (its exhaust, on the bread arsenal's frames); PC-5 blocks / items "drag_chute" (减速伞舱, one
 * ribbon canopy) and "twin_drag_chute" (双减速伞舱, a cruciform pair), their block entity "drag_chute", and entity type
 * "drag_canopy" (one canopy of a fighter's drag chute, not saved). PC-6 block / item / block entity "static_line_cable"
 * (伞兵钢索, the hooked jumpers and used lines synced, not saved) and block / item "jump_light" (跳伞灯); PC-6 adds its
 * own channel, ParachuteNetwork (radaraddon:parachute).
 * No saved data of their own (the entities' and the block entities' own tags); PC-1 to PC-5 have no packet here. The items are listed in the main tab
 * by its leftovers.
 * Top-level class.
 */
public final class ParachuteRegistry {
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
	public static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, "radaraddon");
	public static final RegistryObject<Item> PARAGLIDER = ITEMS.register("paraglider", () -> new ParachuteItem(ParachuteEntity.GLIDER));
	public static final RegistryObject<Item> PACK = ITEMS.register("parachute", () -> new ParachuteItem(ParachuteEntity.ROUND));
	public static final RegistryObject<Item> CARGO_CHUTE = ITEMS.register("cargo_chute", () -> new CargoChuteItem(false));
	public static final RegistryObject<Item> HEAVY_CARGO_CHUTE = ITEMS.register("heavy_cargo_chute", () -> new CargoChuteItem(true));
	public static final RegistryObject<Item> AIRDROP_CRATE = ITEMS.register("airdrop_crate", AirdropCrateItem::new);
	/** The jumper's box (the canopy is drawn above it); tracked like a boat, every 2 ticks. */
	public static final RegistryObject<EntityType<com.yourname.radaraddon.testflight.craft.EscapeSeat>> ESCAPE_SEAT = ENTITIES.register("escape_seat",
            () -> EntityType.Builder.<com.yourname.radaraddon.testflight.craft.EscapeSeat>of(com.yourname.radaraddon.testflight.craft.EscapeSeat::new, MobCategory.MISC)
                .sized(.95f,1.65f).noSave().fireImmune().clientTrackingRange(32).updateInterval(1).build("radaraddon:escape_seat"));
    public static final RegistryObject<EntityType<ParachuteEntity>> PARACHUTE = ENTITIES.register("parachute",
			() -> EntityType.Builder.<ParachuteEntity>of(ParachuteEntity::new, MobCategory.MISC).sized(0.6F, 1.8F)
					.clientTrackingRange(10).updateInterval(2).build("radaraddon:parachute"));
	/** A crate's box (the block is drawn in it, the canopy above); the server flies it, tracked every 2 ticks. */
	public static final RegistryObject<EntityType<AirdropCrateEntity>> AIRDROP = ENTITIES.register("airdrop_crate",
			() -> EntityType.Builder.<AirdropCrateEntity>of(AirdropCrateEntity::new, MobCategory.MISC).sized(0.98F, 0.98F).fireImmune()
					.clientTrackingRange(10).updateInterval(2).build("radaraddon:airdrop_crate"));

	/** PC-4: the pack on a tank's deck, its item, its watch. */
	public static final RegistryObject<Block> RETRO_CHUTE = BLOCKS.register("retro_chute", RetroChuteBlock::new);
	public static final RegistryObject<Item> RETRO_CHUTE_ITEM = ITEMS.register("retro_chute", () -> new BlockItem(RETRO_CHUTE.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<RetroChuteBlockEntity>> RETRO_CHUTE_BE = BES.register("retro_chute",
			() -> BlockEntityType.Builder.of(RetroChuteBlockEntity::new, RETRO_CHUTE.get()).build(null));
	/** PC-4: the canopies over a tank (drawn on the client's render of its ship, not at this small box); tracked far. */
	public static final RegistryObject<EntityType<RetroCanopyEntity>> RETRO_CANOPY = ENTITIES.register("retro_canopy",
			() -> EntityType.Builder.<RetroCanopyEntity>of(RetroCanopyEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
					.clientTrackingRange(12).updateInterval(2).build("radaraddon:retro_canopy"));

	/**
	 * PC-4 r5: the retro rockets' flame, smoke and dust (client only, spawned by RetroExhaust; RetroPlumeParticle), on the
	 * bread arsenal's own frames (particles/retro_*.json name them; no new texture).
	 */
	public static final RegistryObject<SimpleParticleType> RETRO_FLAME = PARTICLES.register("retro_flame", () -> new SimpleParticleType(true));
	public static final RegistryObject<SimpleParticleType> RETRO_SMOKE = PARTICLES.register("retro_smoke", () -> new SimpleParticleType(true));
	public static final RegistryObject<SimpleParticleType> RETRO_DUST = PARTICLES.register("retro_dust", () -> new SimpleParticleType(true));

	/** PC-5: a fighter's drag chute housings (one ribbon canopy; a cruciform pair), their items, their watch; a canopy (not saved). */
	public static final RegistryObject<Block> DRAG_CHUTE = BLOCKS.register("drag_chute", () -> new DragChuteBlock(false));
	public static final RegistryObject<Item> DRAG_CHUTE_ITEM = ITEMS.register("drag_chute", () -> new BlockItem(DRAG_CHUTE.get(), new Item.Properties()));
	public static final RegistryObject<Block> TWIN_DRAG_CHUTE = BLOCKS.register("twin_drag_chute", () -> new DragChuteBlock(true));
	public static final RegistryObject<Item> TWIN_DRAG_CHUTE_ITEM = ITEMS.register("twin_drag_chute", () -> new BlockItem(TWIN_DRAG_CHUTE.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<DragChuteBlockEntity>> DRAG_CHUTE_BE = BES.register("drag_chute",
			() -> BlockEntityType.Builder.of(DragChuteBlockEntity::new, DRAG_CHUTE.get(), TWIN_DRAG_CHUTE.get()).build(null));
	public static final RegistryObject<EntityType<DragCanopyEntity>> DRAG_CANOPY = ENTITIES.register("drag_canopy",
			() -> EntityType.Builder.<DragCanopyEntity>of(DragCanopyEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
					.clientTrackingRange(12).updateInterval(1).build("radaraddon:drag_canopy"));

	/** PC-6: the anchor line cable under a cabin roof, its item, its watch (hooks and used lines, not saved); the jump light. */
	public static final RegistryObject<Block> STATIC_LINE_CABLE = BLOCKS.register("static_line_cable", StaticLineCableBlock::new);
	public static final RegistryObject<Item> STATIC_LINE_CABLE_ITEM = ITEMS.register("static_line_cable",
			() -> new BlockItem(STATIC_LINE_CABLE.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<StaticLineCableBlockEntity>> STATIC_LINE_CABLE_BE = BES.register("static_line_cable",
			() -> BlockEntityType.Builder.of(StaticLineCableBlockEntity::new, STATIC_LINE_CABLE.get()).build(null));
	public static final RegistryObject<Block> JUMP_LIGHT = BLOCKS.register("jump_light", JumpLightBlock::new);
	public static final RegistryObject<Item> JUMP_LIGHT_ITEM = ITEMS.register("jump_light", () -> new BlockItem(JUMP_LIGHT.get(), new Item.Properties()));

	private ParachuteRegistry() {}

	public static void register(IEventBus bus) {
		PARTICLES.register(bus);
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
		ENTITIES.register(bus);
	}
}
