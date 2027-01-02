package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.campaign.CampaignNatural;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vehicle.tree.TreeLevel;
import com.yourname.radaraddon.vehicle.tree.TreeWorld;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.common.Tags;

/**
 * TR-6 G R2 {@link TrackCrushWorld} 的游戏实现：服务端主线程，一个真实世界（调用方先 {@code VsPhysics.isLiveLevel}），
 * 只读已加载区块（{@code getChunkNow}，不为查询去加载）。顶层类，用完即弃（不跨 tick 存）。
 * <p>
 * 方块事实（原 TrackCrushService.facts，G R1 起）：在不在船上（{@link VsPhysics#shipAt}：船坞方块一律不拆，本船、别的船都一样）、
 * 空气 / 流体 / 方块实体 / 碰撞箱 / 硬度、天然地形、项目破坏保护（米卢打击区、打击区、装了 CBC 再看它的禁止方块破坏）。
 * <p>
 * TC-1 碾树：同时是 {@link TreeWorld}（交给 {@link TreeLevel}，"不许动" = 在船上或受上面这些保护），{@link TrackCrushPlan} 据此认树。
 */
public final class TrackCrushLevel implements TrackCrushWorld, TreeWorld {
	private final ServerLevel level;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
	private final TreeLevel trees;
	private final boolean giant;

	public TrackCrushLevel(ServerLevel level) {
		this(level, false);
	}

	TrackCrushLevel(ServerLevel level, boolean giant) {
		this.level = level;
		this.giant = giant;
		this.trees = new TreeLevel(level, p -> VsPhysics.shipAt(level, p) != null || guarded(p));
	}

	@Override public TrackCrushWorld giantView() { return giant ? this : new TrackCrushLevel(level, true); }

	@Override
	public int part(int x, int y, int z) { return trees.part(x, y, z); }

	@Override
	public int leafDistance(int x, int y, int z) { return trees.leafDistance(x, y, z); }

	@Override
	public boolean blocked(int x, int y, int z) { return trees.blocked(x, y, z); }

	@Override
	public boolean ground(int x, int y, int z) { return trees.ground(x, y, z); }

	/** 这一格受项目破坏保护或在船上（巨型履带推树用）。 */
	public boolean guardedOrShip(BlockPos p) {
		return VsPhysics.shipAt(level, p) != null || guarded(p);
	}

	@Override
	public boolean loaded(int x, int y, int z) {
		return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
	}

	@Override
	public boolean solid(int x, int y, int z) {
		if (!loaded(x, y, z)) return false;
		cursor.set(x, y, z);
		BlockState st = level.getBlockState(cursor);
		return !st.isAir() && (!st.getCollisionShape(level,cursor).isEmpty() || softContact(st) || giant && st.is(BlockTags.BUTTONS));
	}

	@Override
	public double top(int x, int y, int z) {
		if (!loaded(x, y, z)) return 0.0;
		cursor.set(x, y, z);
		BlockState st = level.getBlockState(cursor);
		if (st.isAir()) return 0.0;
		VoxelShape shape = st.getCollisionShape(level, cursor);
		return shape.isEmpty() ? (softContact(st) || giant && st.is(BlockTags.BUTTONS) ? 1 : 0) : shape.max(Direction.Axis.Y);
	}

	@Override
	public TrackCrushBlock block(int x, int y, int z, int thick) {
		if (!loaded(x, y, z)) return new TrackCrushBlock(false, false, false, false, false, false, -1.0, TrackCrush.THICK_MAX + 1, false, true);
		BlockPos p = new BlockPos(x, y, z);
		BlockState st = level.getBlockState(p);
		boolean air = st.isAir();
		boolean fragile = fragile(st, giant);
        boolean solid = !air && (fragile || !st.getCollisionShape(level,p).isEmpty());
        // Allow vanilla furniture/containers/beds/signs to be crushed; keep modded machinery and unbreakable blocks exempt.
        boolean keepEntity = st.hasBlockEntity() && !vanillaFurniture(st, level, p);
		return new TrackCrushBlock(true, VsPhysics.shipAt(level, p) != null, air, !st.getFluidState().isEmpty(), keepEntity, solid,
				st.getDestroySpeed(level,p), fragile ? 1 : thick, terrain(st) || giant && natural(st),
				giant && armored(st) || guarded(p), st.is(BlockTags.LOGS) || st.is(Blocks.BEE_NEST),fragile);
    }

    private static boolean softContact(BlockState state) {
        if (state.getBlock() instanceof SignBlock || state.is(Blocks.COBWEB)) return true;
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return id.equals("barbed_wire") || id.equals("razor_wire") || id.equals("concertina_wire");
    }

    static boolean fragile(BlockState state) {
        return fragile(state, false);
    }

    private static boolean armored(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return id.contains("armor") || id.contains("armour") || id.contains("reinforced");
    }

    static boolean fragile(BlockState state, boolean giant) {
        if (state.isAir() || armored(state)) return false;
        if (giant && (state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.DOORS) || state.is(BlockTags.BUTTONS) || state.is(Tags.Blocks.GLASS)
                || state.is(Blocks.GLASS) || state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassBlock
                || state.is(BlockTags.BEDS) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.BANNERS)
                || state.is(Blocks.LANTERN) || state.is(Blocks.SOUL_LANTERN) || state.is(Blocks.HAY_BLOCK)
                || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.BARREL) || state.is(Blocks.CHEST)
                || state.is(Blocks.TRAPPED_CHEST) || state.is(Blocks.FURNACE) || state.is(Blocks.SMOKER)
                || state.is(Blocks.BLAST_FURNACE))) return true;
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return state.is(Blocks.IRON_BARS) || state.is(Blocks.GLASS_PANE) || state.getBlock() instanceof IronBarsBlock
                || state.is(Blocks.IRON_DOOR) || state.is(Blocks.IRON_TRAPDOOR)
                || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS)
                || state.is(Blocks.CHAIN) || state.is(Blocks.END_ROD) || state.is(Blocks.LIGHTNING_ROD)
                || id.equals("iron_fence") || id.equals("thin_post") || id.equals("metal_post") || softContact(state);
	}

	/** TR-6 G R1 天然地形方块（土堆 / 山坡的料）：泥土类、沙、天然石头（含深板岩 / 下界岩）、菌岩、砂砾、黏土、泥巴、雪块、灵魂沙土、末地石、方解石。 */
	public static boolean terrain(BlockState st) {
		return st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.BASE_STONE_NETHER)
				|| st.is(BlockTags.NYLIUM) || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.MUD) || st.is(Blocks.SNOW_BLOCK)
				|| st.is(Blocks.SOUL_SAND) || st.is(Blocks.SOUL_SOIL) || st.is(Blocks.END_STONE) || st.is(Blocks.CALCITE);
	}

	private static boolean natural(BlockState state) {
		return state.is(Tags.Blocks.ORES) || state.is(BlockTags.ICE) || state.is(BlockTags.SNOW)
				|| state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND) || CampaignNatural.groundOrDeposit(state);
	}

	/** Vanilla furniture/containers/beds/signs that can be crushed or swept during building collapse. */
	public static boolean vanillaFurniture(BlockState state, ServerLevel level, BlockPos pos) {
		if (state.isAir() || armored(state)) return false;
		if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")) return false;
		if (state.is(Blocks.BEACON) || state.is(Blocks.CONDUIT) || state.is(Blocks.SPAWNER)
				|| state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY) || state.is(Blocks.COMMAND_BLOCK)
				|| state.is(Blocks.CHAIN_COMMAND_BLOCK) || state.is(Blocks.REPEATING_COMMAND_BLOCK)
				|| state.is(Blocks.STRUCTURE_BLOCK) || state.is(Blocks.JIGSAW)) return false;
		float h = state.getDestroySpeed(level, pos);
		return h >= 0 && h <= TrackCrush.HARDNESS_MAX;
	}

	/** Hanging/decor blocks or vanilla furniture that should be swept when their supporting structure detaches. */
	public boolean looseAttachment(BlockPos pos, BlockState state) {
		if (!loaded(pos.getX(), pos.getY(), pos.getZ()) || state.isAir() || !state.getFluidState().isEmpty()
				|| terrain(state) || natural(state) || armored(state) || guardedOrShip(pos)) return false;
		if (state.hasBlockEntity()) return vanillaFurniture(state, level, pos);
		if (state.is(BlockTags.BEDS) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.BANNERS)
				|| state.is(BlockTags.ALL_SIGNS) || state.is(BlockTags.BUTTONS) || state.is(BlockTags.PRESSURE_PLATES)
				|| state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.SOUL_TORCH)
				|| state.is(Blocks.SOUL_WALL_TORCH) || state.is(Blocks.LANTERN) || state.is(Blocks.SOUL_LANTERN)
				|| state.is(Blocks.LADDER) || state.is(Blocks.FLOWER_POT) || state.is(Blocks.CRAFTING_TABLE)
				|| state.is(Blocks.HAY_BLOCK) || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES)) {
			float h = state.getDestroySpeed(level, pos);
			return h >= 0 && h <= TrackCrush.HARDNESS_MAX;
		}
		return false;
	}

	private boolean nearNaturalLeaves(BlockPos pos) {
		var p = new BlockPos.MutableBlockPos();
		for (int dy = 0; dy <= 2; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					p.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
					if (!loaded(p.getX(), p.getY(), p.getZ())) continue;
					var st = level.getBlockState(p);
					if (st.is(BlockTags.LEAVES) && (!st.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
							|| !st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))) return true;
				}
			}
		}
		return false;
	}

	/** Adjacent structural failures have a tighter material filter than direct contact. */
	public boolean structure(BlockPos pos, BlockState state) {
		if (!loaded(pos.getX(), pos.getY(), pos.getZ()) || state.isAir() || state.hasBlockEntity()
				|| !state.getFluidState().isEmpty() || state.isSignalSource() || armored(state)
				|| state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON) || state.is(Blocks.PISTON_HEAD)
				|| state.is(Blocks.TNT) || state.is(BlockTags.RAILS)
				|| terrain(state) || natural(state) || state.is(BlockTags.LEAVES)
				|| (state.is(BlockTags.LOGS) && nearNaturalLeaves(pos))
				|| CampaignNatural.plant(state)) return false;
		double hardness = state.getDestroySpeed(level, pos);
		return hardness >= 0 && hardness <= TrackCrush.HARDNESS_MAX && !state.getCollisionShape(level, pos).isEmpty()
				&& !guardedOrShip(pos);
	}

	/** 项目破坏服务的保护：米卢打击区、打击区；装了 CBC 再看它的"禁止方块破坏"（同 WeaponDestructionService.mayAlterSurface）。 */
	private boolean guarded(BlockPos p) {
		Vec3 c = Vec3.atCenterOf(p);
		if (!MiluStrikeOps.mayBreakAt(level, c) || StrikeZoneOps.protectsBlocks(level, c.x, c.z)) return true;
		return ModList.get().isLoaded("createbigcannons") && !WeaponDestructionService.mayAlterSurface(level, p);
	}
}
