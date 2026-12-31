package com.yourname.radaraddon.vehicle.wheel;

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

	public TrackCrushLevel(ServerLevel level) {
		this.level = level;
		this.trees = new TreeLevel(level, p -> VsPhysics.shipAt(level, p) != null || guarded(p));
	}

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
		return !st.isAir() && (!st.getCollisionShape(level,cursor).isEmpty() || softContact(st));
	}

	@Override
	public double top(int x, int y, int z) {
		if (!loaded(x, y, z)) return 0.0;
		cursor.set(x, y, z);
		BlockState st = level.getBlockState(cursor);
		if (st.isAir()) return 0.0;
		VoxelShape shape = st.getCollisionShape(level, cursor);
		return shape.isEmpty() ? (softContact(st) ? 1 : 0) : shape.max(Direction.Axis.Y);
	}

	@Override
	public TrackCrushBlock block(int x, int y, int z, int thick) {
		if (!loaded(x, y, z)) return new TrackCrushBlock(false, false, false, false, false, false, -1.0, TrackCrush.THICK_MAX + 1, false, true);
		BlockPos p = new BlockPos(x, y, z);
		BlockState st = level.getBlockState(p);
		boolean air = st.isAir();
		boolean fragile = fragile(st);
        boolean solid = !air && (fragile || !st.getCollisionShape(level,p).isEmpty());
        // Only a stock sign may carry text data. Never exempt containers, machinery or modded sign entities.
        boolean sign = st.getBlock() instanceof SignBlock && st.is(BlockTags.ALL_SIGNS)
                && BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals("minecraft");
		return new TrackCrushBlock(true, VsPhysics.shipAt(level, p) != null, air, !st.getFluidState().isEmpty(), st.hasBlockEntity() && !sign, solid,
				st.getDestroySpeed(level,p), fragile ? 1 : thick, terrain(st), guarded(p), st.is(BlockTags.LOGS) || st.is(Blocks.BEE_NEST),fragile);
    }

    private static boolean softContact(BlockState state) {
        if (state.getBlock() instanceof SignBlock || state.is(Blocks.COBWEB)) return true;
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return id.equals("barbed_wire") || id.equals("razor_wire") || id.equals("concertina_wire");
    }

    static boolean fragile(BlockState state) {
        if (state.isAir()) return false;
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (id.contains("armor") || id.contains("armour") || id.contains("reinforced")) return false;
        return state.is(Blocks.IRON_BARS) || state.is(Blocks.GLASS_PANE) || state.getBlock() instanceof IronBarsBlock
                || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS)
                || state.is(Blocks.CHAIN) || state.is(Blocks.END_ROD) || state.is(Blocks.LIGHTNING_ROD)
                || id.equals("iron_fence") || id.equals("thin_post") || id.equals("metal_post") || softContact(state);
	}

	/** TR-6 G R1 天然地形方块（土堆 / 山坡的料）：泥土类、沙、天然石头（含深板岩 / 下界岩）、菌岩、砂砾、黏土、泥巴、雪块、灵魂沙土、末地石、方解石。 */
	static boolean terrain(BlockState st) {
		return st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.BASE_STONE_NETHER)
				|| st.is(BlockTags.NYLIUM) || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.MUD) || st.is(Blocks.SNOW_BLOCK)
				|| st.is(Blocks.SOUL_SAND) || st.is(Blocks.SOUL_SOIL) || st.is(Blocks.END_STONE) || st.is(Blocks.CALCITE);
	}

	/** 项目破坏服务的保护：米卢打击区、打击区；装了 CBC 再看它的"禁止方块破坏"（同 WeaponDestructionService.mayAlterSurface）。 */
	private boolean guarded(BlockPos p) {
		Vec3 c = Vec3.atCenterOf(p);
		if (!MiluStrikeOps.mayBreakAt(level, c) || StrikeZoneOps.protectsBlocks(level, c.x, c.z)) return true;
		return ModList.get().isLoaded("createbigcannons") && !WeaponDestructionService.mayAlterSurface(level, p);
	}
}
