import com.yourname.radaraddon.ai.ground.nav.GroundColumnFloor;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * GV-20: what the ground AI's game-side terrain reader ({@code GroundTerrainLevel.classify}, {@code GroundColumnRead.kind}) needs to know of
 * a block, offline, from its id ("minecraft:stone_brick_slab[type=bottom]" or a bare "stone_brick_slab"): the collision shape (height of
 * its top, thin in footprint, a full cube), whether it blocks motion (the MOTION_BLOCKING_NO_LEAVES heightmap), the block tags the reader
 * tests (logs, leaves, fences, walls, fence gates, doors, trapdoors, glass, bars / panes, the ROAD and SOFT block lists) and what the
 * TR-6 G track-crush rule reads (hardness, block entity, natural terrain). Vanilla 1.20.1 values for the blocks the road and town
 * generators place; anything unknown is a full cube of hardness 1.5. Default package, no Minecraft classes.
 */
final class WorldBlocks {
	private WorldBlocks() {
	}

	/** One block's properties, cached per id. */
	static final class Props {
		final String name;
		/** Top of the collision shape over the block's own y (0..1.5); NaN = no collision. */
		final double top;
		/** Bottom of the collision shape (a top slab: 0.5). */
		final double bottom;
		/** Collision footprint at most half a block on both axes (chain, lantern, flower pot, end rod). */
		final boolean narrow;
		/** Collision is a full cube ({@code isCollisionShapeFullBlock}). */
		final boolean full;
		/** {@code fluid}: the block has a fluid state (water / lava, or waterlogged); {@code air}: {@code isAir} (air, cave / void air). */
		final boolean fluid, lava, log, leaves, fenceLike, wallTag, bars, fire, road, soft, snowLayer, air;
		/** Fence, wall or fence gate (GV-20 hanging layer). */
		boolean hangable;
		/**
		 * {@code blocksMotion} (1.20.1 {@code BlockStateBase.isSolid}: forced on for lanterns / chains / bells, else a collision box whose
		 * mean size is ≥ 0.729 or that is a full block high): carpets, flower pots, candles, heads, lily pads do not stop the heightmap.
		 */
		final boolean solid;
		final double hardness;
		final boolean blockEntity, terrain;

		Props(String name, double top, double bottom, boolean narrow, boolean full, boolean fluid, boolean lava, boolean log, boolean leaves,
				boolean fenceLike, boolean wallTag, boolean bars, boolean fire, boolean road, boolean soft, boolean snowLayer, double hardness,
				boolean blockEntity, boolean terrain, boolean air, boolean solid) {
			this.name = name;
			this.air = air;
			this.solid = solid;
			this.top = top;
			this.bottom = bottom;
			this.narrow = narrow;
			this.full = full;
			this.fluid = fluid;
			this.lava = lava;
			this.log = log;
			this.leaves = leaves;
			this.fenceLike = fenceLike;
			this.wallTag = wallTag;
			this.bars = bars;
			this.fire = fire;
			this.road = road;
			this.soft = soft;
			this.snowLayer = snowLayer;
			this.hardness = hardness;
			this.blockEntity = blockEntity;
			this.terrain = terrain;
		}

		boolean collides() {
			return !Double.isNaN(top);
		}

		/** The MOTION_BLOCKING_NO_LEAVES heightmap stops here: {@code blocksMotion} or a fluid state, not leaves. */
		boolean motionBlocking() {
			return !leaves && (solid || fluid);
		}

		/** {@code GroundColumnRead.kind}: FLUID, AIR (no collision), SOLID (fences / walls / gates / doors / logs / leaves / full cube), THIN. */
		int columnKind() {
			// [kind fluid]
			if (fluid) return GroundColumnFloor.FLUID;
			// [kind air]
			if (!collides()) return GroundColumnFloor.AIR;
			// [kind solid]
			if (fenceLikeForKind() || log || leaves || full) return GroundColumnFloor.SOLID;
			// [kind bars]
			if (bars) return GroundColumnFloor.THIN;
			// [kind thin]
			double h = top - bottom;
			return h <= 0.5 + 1.0e-6 || narrow ? GroundColumnFloor.THIN : GroundColumnFloor.SOLID;
		}

		/** {@code GroundColumnRead.layerKind} (GV-20): a fence, wall or gate in the hanging layer is THIN. */
		int layerKind() {
			int k = columnKind();
			return k == GroundColumnFloor.SOLID && hangable && !full ? GroundColumnFloor.THIN : k;
		}

		/** The kind rule's tag test: fences, walls, fence gates, doors (not trapdoors, glass, bars). */
		private boolean fenceLikeForKind() {
			return wallTag;
		}
	}

	static final Props AIR = new Props("air", Double.NaN, 0, false, false, false, false, false, false, false, false, false, false, false, false, false, 0, false, false,
			true, false);
	private static final Map<String, Props> CACHE = new HashMap<>();

	static Props of(String id) {
		if (id == null) return AIR;
		Props p = CACHE.get(id);
		if (p == null) {
			p = parse(id);
			CACHE.put(id, p);
		}
		return p;
	}

	/** "minecraft:oak_slab[type=top]" → "oak_slab". */
	static String base(String id) {
		String s = id;
		int c = s.indexOf(':');
		if (c >= 0 && (s.indexOf('[') < 0 || c < s.indexOf('['))) s = s.substring(c + 1);
		int b = s.indexOf('[');
		return b >= 0 ? s.substring(0, b) : s;
	}

	static String prop(String id, String key) {
		int b = id.indexOf('[');
		if (b < 0) return null;
		for (String kv : id.substring(b + 1, id.length() - (id.endsWith("]") ? 1 : 0)).split(",")) {
			int e = kv.indexOf('=');
			if (e > 0 && kv.substring(0, e).trim().equals(key)) return kv.substring(e + 1).trim();
		}
		return null;
	}

	static final Set<String> NO_COLLISION_EXACT = Set.of("air", "cave_air", "void_air", "short_grass", "grass", "tall_grass", "fern", "large_fern",
			"dead_bush", "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "oxeye_daisy", "cornflower", "lily_of_the_valley",
			"sunflower", "lilac", "rose_bush", "peony", "wither_rose", "torchflower", "pink_petals", "vine", "lever", "tripwire", "tripwire_hook",
			"redstone_wire", "string", "seagrass", "tall_seagrass", "kelp", "kelp_plant", "sugar_cane", "wheat", "carrots", "potatoes",
			"beetroots", "sweet_berry_bush", "cobweb", "light", "structure_void", "glow_lichen", "sculk_vein", "brown_mushroom",
			"red_mushroom", "crimson_roots", "warped_roots", "nether_sprouts", "hanging_roots", "spore_blossom", "powder_snow",
			"fire", "soul_fire", "moss_carpet_none", "big_dripleaf_stem", "small_dripleaf", "pitcher_plant", "torchflower_crop",
			"cave_vines", "cave_vines_plant", "weeping_vines", "weeping_vines_plant", "twisting_vines", "twisting_vines_plant");

	static final Set<String> ROAD_EXACT = Set.of("dirt_path", "gravel", "cobblestone", "mossy_cobblestone", "bricks", "smooth_stone",
			"stone_brick_slab", "cobblestone_slab", "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "chiseled_stone_bricks",
			"infested_stone_bricks", "infested_mossy_stone_bricks", "infested_cracked_stone_bricks", "infested_chiseled_stone_bricks");
	static final Set<String> SOFT_EXACT = Set.of("sand", "red_sand", "suspicious_sand", "soul_sand", "soul_soil", "mud", "snow_block", "slime_block",
			"honey_block");
	/** {@code TrackCrushLevel.terrain}: DIRT / SAND / BASE_STONE_OVERWORLD / BASE_STONE_NETHER / NYLIUM tags, gravel, clay, mud, snow block, soul sand / soil, end stone, calcite. */
	static final Set<String> TERRAIN_EXACT = Set.of("dirt", "grass_block", "coarse_dirt", "podzol", "mycelium", "rooted_dirt", "moss_block", "mud",
			"muddy_mangrove_roots", "sand", "red_sand", "suspicious_sand", "stone", "granite", "diorite", "andesite", "tuff", "deepslate",
			"netherrack", "basalt", "blackstone", "crimson_nylium", "warped_nylium", "gravel", "clay", "snow_block", "soul_sand", "soul_soil",
			"end_stone", "calcite");
	/** Collision but not {@code blocksMotion} (small boxes, no forced solidity): the heightmap passes through them. */
	static final Set<String> NOT_SOLID_EXACT = Set.of("flower_pot", "candle", "lily_pad", "end_rod", "ladder", "scaffolding", "moss_carpet",
			"sea_pickle", "turtle_egg", "frogspawn", "small_amethyst_bud", "medium_amethyst_bud", "large_amethyst_bud", "amethyst_cluster",
			"pointed_dripstone");
	static final Set<String> BLOCK_ENTITY_EXACT = Set.of("chest", "trapped_chest", "barrel", "furnace", "smoker", "blast_furnace", "hopper",
			"dispenser", "dropper", "bell", "lectern", "brewing_stand", "campfire", "soul_campfire", "beacon", "conduit", "jukebox",
			"enchanting_table", "spawner", "decorated_pot", "chiseled_bookshelf", "beehive", "bee_nest", "ender_chest", "end_gateway",
			"sculk_sensor", "calibrated_sculk_sensor", "sculk_shrieker", "sculk_catalyst", "comparator", "daylight_detector", "command_block");

	static Props parse(String id) {
		String n = base(id);
		boolean liquid = n.equals("water") || n.equals("lava") || n.equals("bubble_column");
		boolean fluid = liquid || "true".equals(prop(id, "waterlogged"));
		boolean air = n.equals("air") || n.equals("cave_air") || n.equals("void_air");
		boolean lava = n.equals("lava");
		boolean fire = n.equals("fire") || n.equals("soul_fire") || n.equals("magma_block");
		boolean log = n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_stem") || n.endsWith("_hyphae") || n.equals("bamboo_block")
				|| n.equals("stripped_bamboo_block");
		boolean leaves = n.endsWith("_leaves");
		boolean fence = n.endsWith("_fence") && !n.endsWith("fence_gate");
		boolean gate = n.endsWith("_fence_gate");
		boolean wall = n.endsWith("_wall") && !n.endsWith("wall_torch") && !n.endsWith("wall_sign") && !n.endsWith("wall_banner")
				&& !n.endsWith("wall_head") && !n.endsWith("wall_skull") && !n.endsWith("wall_hanging_sign") && !n.endsWith("wall_fan");
		boolean door = n.endsWith("_door");
		boolean trapdoor = n.endsWith("_trapdoor");
		boolean bars = n.equals("iron_bars") || n.endsWith("glass_pane") || n.equals("glass_pane");
		boolean glass = n.equals("glass") || n.endsWith("_stained_glass") || n.equals("tinted_glass");
		boolean wallTag = fence || gate || wall || door;
		boolean fenceLike = wallTag || trapdoor || glass || bars || n.equals("powder_snow") || n.equals("cactus") || n.equals("bamboo");
		boolean road = ROAD_EXACT.contains(n) || n.endsWith("_planks");
		boolean snowLayer = n.equals("snow");
		boolean soft = SOFT_EXACT.contains(n);
		boolean noCollision = NO_COLLISION_EXACT.contains(n) || n.endsWith("_sapling") || n.endsWith("_tulip") || n.endsWith("torch")
				|| n.endsWith("_sign") || n.equals("sign") || n.endsWith("_banner") || n.endsWith("rail") || n.endsWith("_button")
				|| n.endsWith("_pressure_plate") || n.endsWith("_coral") || n.endsWith("_coral_fan") || n.endsWith("_hanging_sign")
				|| n.endsWith("_mushroom") && !n.endsWith("_mushroom_block") || liquid;
		double top = 1.0, bottom = 0.0;
		boolean narrow = false, full = true;
		if (noCollision) {
			top = Double.NaN;
			full = false;
		} else if (n.endsWith("_slab")) {
			String t = prop(id, "type");
			if ("top".equals(t)) {
				bottom = 0.5;
				full = false;
			} else if (!"double".equals(t)) {
				top = 0.5;
				full = false;
			}
		} else if (n.endsWith("_stairs")) {
			full = false;
		} else if (fence || gate || wall) {
			top = 1.5;
			full = false;
		} else if (door) {
			full = false;
		} else if (trapdoor) {
			boolean open = "true".equals(prop(id, "open"));
			if (!open) {
				if ("top".equals(prop(id, "half"))) bottom = 0.8125;
				else top = 0.1875;
			}
			full = false;
		} else if (bars) {
			full = false;
		} else if (n.endsWith("_carpet") || n.equals("moss_carpet")) {
			top = 0.0625;
			full = false;
		} else if (snowLayer) {
			int layers = 1;
			try {
				String l = prop(id, "layers");
				if (l != null) layers = Integer.parseInt(l);
			} catch (NumberFormatException ignored) {
			}
			top = (layers - 1) / 8.0;
			full = false;
			if (layers <= 1) {
				top = Double.NaN;
			}
		} else if (n.equals("chain")) {
			narrow = true;
			full = false;
		} else if (n.equals("lantern") || n.equals("soul_lantern")) {
			boolean hanging = "true".equals(prop(id, "hanging"));
			top = hanging ? 0.625 : 0.5625;
			bottom = hanging ? 0.0625 : 0.0;
			narrow = true;
			full = false;
		} else if (n.equals("flower_pot") || n.startsWith("potted_")) {
			top = 0.375;
			narrow = true;
			full = false;
		} else if (n.equals("end_rod") || n.equals("lightning_rod")) {
			narrow = true;
			full = false;
		} else if (n.endsWith("_bed")) {
			top = 0.5625;
			full = false;
		} else if (n.equals("campfire") || n.equals("soul_campfire")) {
			top = 0.4375;
			full = false;
		} else if (n.equals("dirt_path") || n.equals("farmland")) {
			top = 0.9375;
			full = false;
		} else if (n.equals("cactus")) {
			top = 0.9375;
			full = false;
		} else if (n.equals("chest") || n.equals("trapped_chest") || n.equals("ender_chest")) {
			top = 0.875;
			full = false;
		} else if (n.endsWith("_head") || n.endsWith("_skull")) {
			top = 0.5;
			narrow = true;
			full = false;
		} else if (n.equals("cauldron") || n.endsWith("_cauldron") || n.equals("hopper") || n.equals("composter") || n.equals("anvil")
				|| n.endsWith("_anvil") || n.equals("bell") || n.equals("lectern") || n.equals("grindstone") || n.equals("brewing_stand")
				|| n.equals("ladder") || n.equals("scaffolding") || n.equals("bamboo") || n.equals("lily_pad")) {
			full = false;
			if (n.equals("lily_pad")) top = 0.09375;
		} else if (n.equals("stonecutter")) {
			top = 0.5625;
			full = false;
		} else if (n.equals("candle") || n.endsWith("_candle")) {
			top = 0.375;
			narrow = true;
			full = false;
		}
		boolean solid = !Double.isNaN(top) && !NOT_SOLID_EXACT.contains(n) && !n.endsWith("_carpet") && !n.startsWith("potted_")
				&& !n.endsWith("_candle") && !n.endsWith("_head") && !n.endsWith("_skull");
		Props out = new Props(n, top, bottom, narrow, full, fluid, lava, log, leaves, fenceLike, wallTag, bars, fire, road, soft, snowLayer,
				hardness(n), BLOCK_ENTITY_EXACT.contains(n) || n.endsWith("_shulker_box") || n.equals("shulker_box"),
				TERRAIN_EXACT.contains(n), air, solid);
		out.hangable = fence || gate || wall;
		return out;
	}

	/** Vanilla destroy time (the crush rule reads it; ≤ 4 crushable). Families first, then exceptions; unknown 1.5. */
	static double hardness(String n) {
		if (n.equals("iron_bars") || n.equals("chain") || n.equals("bell") || n.endsWith("anvil") || n.equals("iron_block") || n.equals("iron_door")
				|| n.equals("iron_trapdoor")) return 5.0;
		if (n.equals("obsidian") || n.equals("crying_obsidian")) return 50.0;
		if (n.equals("lantern") || n.equals("soul_lantern") || n.equals("stonecutter") || n.startsWith("polished_deepslate") || n.startsWith("deepslate_tile")
				|| n.startsWith("deepslate_brick")) return 3.5;
		if (n.equals("deepslate") || n.startsWith("cobbled_deepslate")) return 3.5;
		if (n.contains("copper")) return 3.0;
		if (n.endsWith("_door") || n.endsWith("_trapdoor")) return 3.0;
		if (n.endsWith("glass") || n.endsWith("glass_pane") || n.equals("glowstone") || n.equals("sea_lantern") || n.endsWith("froglight")
				|| n.equals("redstone_lamp")) return 0.3;
		if (n.endsWith("_leaves")) return 0.2;
		if (n.endsWith("_bed")) return 0.2;
		if (n.endsWith("_wool")) return 0.8;
		if (n.endsWith("_carpet") || n.equals("moss_carpet") || n.equals("snow") || n.equals("moss_block")) return 0.1;
		if (n.equals("hay_block")) return 0.5;
		if (n.endsWith("_planks") || n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_fence") || n.endsWith("_fence_gate")
				|| n.equals("barrel") || n.equals("chest") || n.equals("crafting_table") || n.equals("lectern") || n.endsWith("_table")
				|| n.equals("loom")) return n.equals("barrel") || n.equals("chest") || n.equals("crafting_table") || n.equals("lectern")
						|| n.endsWith("_table") || n.equals("loom") ? 2.5 : 2.0;
		if (n.startsWith("oak_") || n.startsWith("spruce_") || n.startsWith("birch_") || n.startsWith("jungle_") || n.startsWith("acacia_")
				|| n.startsWith("dark_oak_") || n.startsWith("mangrove_") || n.startsWith("cherry_") || n.startsWith("bamboo_")
				|| n.startsWith("crimson_") || n.startsWith("warped_")) return 2.0;
		if (n.equals("cobblestone") || n.startsWith("cobblestone_") || n.startsWith("mossy_cobblestone") || n.equals("bricks") || n.startsWith("brick_")
				|| n.equals("smooth_stone") || n.startsWith("smooth_stone_") || n.startsWith("stone_slab") || n.equals("cauldron")
				|| n.endsWith("_cauldron") || n.equals("campfire") || n.equals("grindstone")) return 2.0;
		if (n.contains("stone_brick") || n.equals("stone") || n.startsWith("stone_") || n.contains("andesite") || n.contains("diorite")
				|| n.contains("granite") || n.equals("mud_bricks") || n.startsWith("mud_brick") || n.equals("bookshelf")
				|| n.equals("tuff") || n.equals("chiseled_stone_bricks")) return 1.5;
		if (n.endsWith("terracotta")) return 1.25;
		if (n.endsWith("_concrete")) return 1.8;
		if (n.contains("sandstone") || n.contains("quartz")) return 0.8;
		if (n.equals("packed_mud") || n.equals("melon") || n.equals("pumpkin") || n.equals("carved_pumpkin") || n.equals("jack_o_lantern")
				|| n.equals("bamboo") || n.equals("shroomlight")) return 1.0;
		if (n.equals("dirt") || n.equals("coarse_dirt") || n.equals("rooted_dirt") || n.equals("mud") || n.equals("sand") || n.equals("red_sand")
				|| n.equals("ice") || n.equals("packed_ice") || n.equals("dirt_path") || n.equals("farmland") || n.equals("soul_sand")
				|| n.equals("soul_soil")) return n.equals("dirt_path") || n.equals("farmland") ? 0.65 : 0.5;
		if (n.equals("grass_block") || n.equals("gravel") || n.equals("clay") || n.equals("podzol") || n.equals("mycelium") || n.equals("composter")
				|| n.equals("beehive") || n.equals("sponge")) return 0.6;
		if (n.equals("cactus")) return 0.4;
		if (n.equals("ladder")) return 0.4;
		if (n.equals("snow_block")) return 0.2;
		if (n.equals("flower_pot") || n.startsWith("potted_") || n.equals("decorated_pot") || n.equals("scaffolding") || n.endsWith("torch")
				|| n.equals("end_rod")) return 0.0;
		if (n.endsWith("_head") || n.endsWith("_skull")) return 1.0;
		if (n.equals("candle") || n.endsWith("_candle")) return 0.1;
		return 1.5;
	}
}
