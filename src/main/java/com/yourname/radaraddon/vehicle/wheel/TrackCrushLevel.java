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
        // Only a stock sign may carry text data. Never exempt containers, machinery or modded sign entities.
        boolean sign = st.getBlock() instanceof SignBlock && st.is(BlockTags.ALL_SIGNS)
                && BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals("minecraft");
		return new TrackCrushBlock(true, VsPhysics.shipAt(level, p) != null, air, !st.getFluidState().isEmpty(), st.hasBlockEntity() && !sign, solid,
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
                || state.is(Blocks.GLASS) || state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassBlock)) return true;
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return state.is(Blocks.IRON_BARS) || state.is(Blocks.GLASS_PANE) || state.getBlock() instanceof IronBarsBlock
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

	/** Adjacent structural failures have a tighter material filter than direct contact. */
	public boolean structure(BlockPos pos, BlockState state) {
		if (!loaded(pos.getX(), pos.getY(), pos.getZ()) || state.isAir() || state.hasBlockEntity()
				|| !state.getFluidState().isEmpty() || state.isSignalSource() || armored(state)
				|| state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON) || state.is(Blocks.PISTON_HEAD)
				|| state.is(Blocks.REDSTONE_LAMP) || state.is(Blocks.TNT) || state.is(BlockTags.RAILS)
				|| terrain(state) || natural(state) || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
				|| CampaignNatural.treeName(state) || CampaignNatural.plant(state)) return false;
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
