package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 航弹 / 巡航 / 钻地弹爆后：内圈拆掉方块，外圈才允许焦化，
 * 焦化过的块仍有大概率被拆掉。船坞走世界点→船坞坐标，不 {@code getBlockEntity}。
 * <p>
 * 一发 HE 椭球可达上万格；{@code destroyBlock} 会连锁光照/邻居。一颗航弹就会把世界 tick 打成尖刺。
 * 拆块封顶 + 跳过邻居更新；先船后地，船体仍能打穿。
 */
public final class BlastDestroyPass {

	private static final double INNER = 0.70;
	private static final double RIM_DESTROY = 0.78;
	/** 单次坑口最多拆这么多格（含焦化）。原版 explode 已经挖过一遍。 */
	private static final int MAX_BREAKS = 480;
	/** 客户端同步 + 已知形状；不要 UPDATE_NEIGHBORS（1）把光照打爆。 */
	private static final int QUIET_FLAGS = 2 | 16;

	private BlastDestroyPass() {}

	public static void crater(LevelAccessor world, double x, double y, double z, int horiz, int vert, boolean scorchRim) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (!com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreakAt(sl, x, y, z)) {
			return;
		}
		int h = Mth.clamp(horiz, 1, 24);
		int v = Mth.clamp(vert, 1, 20);
		RandomSource rng = sl.getRandom();
		int[] budget = new int[] { MAX_BREAKS };
		applyShips(sl, x, y, z, h, v, rng, budget);
		if (budget[0] > 0) {
			applyEllipsoid(sl, x, y, z, h, v, scorchRim, rng, budget);
		}
	}

	/**
	 * 从坑壁外侧往里找第一块实心，按 beta 的规则换成焦木 / 焦土 / 焦石。
	 * 不跟 {@link #MAX_BREAKS} 抢额度，换上的块不再拆掉。
	 */
	public static void paintScorchedShell(ServerLevel sl, double x, double y, double z, int horiz, int vert, int cap) {
		if (sl == null || sl.isClientSide() || cap <= 0) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (!com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreakAt(sl, x, y, z)) return;
		if (Math.abs(x) > 8_000_000.0 || Math.abs(z) > 8_000_000.0) return;
		int h = Mth.clamp(horiz, 4, 28);
		int v = Mth.clamp(vert, 4, 22);
		int left = Math.min(cap, 420);
		RandomSource rng = sl.getRandom();
		int rings = 16;
		int spokes = 24;
		for (int ring = 0; ring < rings && left > 0; ring++) {
			double pitch = Math.PI * (ring + 0.5) / rings - Math.PI / 2.0;
			double cy = Math.sin(pitch);
			double ch = Math.cos(pitch);
			for (int spoke = 0; spoke < spokes && left > 0; spoke++) {
				double yaw = Math.PI * 2.0 * spoke / spokes;
				double dx = Math.cos(yaw) * ch;
				double dz = Math.sin(yaw) * ch;
				for (int s = h; s >= 3; s--) {
					double scale = s / (double) h;
					BlockPos pos = BlockPos.containing(x + dx * s, y + cy * v * scale, z + dz * s);
					if (!FireSpreadHandler.chunkReady(sl, pos)) continue;
					BlockState st = sl.getBlockState(pos);
					if (!canBreak(sl, pos, st)) continue;
					paintRim(sl, pos, st, rng);
					BlockState now = sl.getBlockState(pos);
					if (now != st) {
						left--;
					}
					break;
				}
			}
		}
	}

	public static void afterHe(ServerLevel sl, Vec3 at, float power) {
		if (sl == null || at == null) {
			return;
		}
		int r = Mth.clamp(Math.round(power * 0.58F), 5, 20);
		crater(sl, at.x, at.y, at.z, r, Math.max(4, (int) (r * 0.78)), true);
	}

	public static void breakSolid(ServerLevel sl, BlockPos pos) {
		breakSolid(sl, pos, null);
	}

	private static boolean breakSolid(ServerLevel sl, BlockPos pos, int[] budget) {
		if (sl == null || pos == null || (budget != null && budget[0] <= 0)) {
			return false;
		}
		if (!FireSpreadHandler.chunkReady(sl, pos)) {
			return false;
		}
		BlockState st = sl.getBlockState(pos);
		if (!canBreak(sl, pos, st)) {
			return false;
		}
		sl.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET_FLAGS);
		if (budget != null) {
			budget[0]--;
		}
		return true;
	}

	private static void applyEllipsoid(ServerLevel sl, double x, double y, double z, int h, int v,
			boolean scorchRim, RandomSource rng, int[] budget) {
		double h2 = (double) h * (double) h;
		double v2 = (double) v * (double) v;
		for (int pass = 0; pass < 2; pass++) {
			if (budget[0] <= 0) {
				return;
			}
			for (int i = -v; i <= v; i++) {
				for (int xi = -h; xi <= h; xi++) {
					for (int zi = -h; zi <= h; zi++) {
						if (budget[0] <= 0) {
							return;
						}
						double dist = (xi * xi) / h2 + (i * i) / v2 + (zi * zi) / h2;
						if (dist > 1.0) {
							continue;
						}
						boolean inner = dist <= INNER;
						if (pass == 0 && !inner) {
							continue;
						}
						if (pass == 1 && inner) {
							continue;
						}
						hit(sl, BlockPos.containing(x + xi, y + i, z + zi), dist, scorchRim, rng, budget);
					}
				}
			}
		}
	}

	private static void applyShips(ServerLevel sl, double x, double y, double z, int h, int v,
			RandomSource rng, int[] budget) {
		if (!VS2ReflectionHelper.isVS2Present() || budget[0] <= 0) {
			return;
		}
		List<Object> ships = VS2ReflectionHelper.getAllShips(sl);
		if (ships == null || ships.isEmpty()) {
			return;
		}
		AABB blast = new AABB(x - h, y - v, z - h, x + h, y + v, z + h);
		double h2 = (double) h * (double) h;
		double v2 = (double) v * (double) v;
		for (Object ship : ships) {
			if (budget[0] <= 0) {
				return;
			}
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null || !box.inflate(1.0).intersects(blast)) {
				continue;
			}
			AABB fat = box.inflate(0.75);
			for (int i = -v; i <= v; i++) {
				for (int xi = -h; xi <= h; xi++) {
					for (int zi = -h; zi <= h; zi++) {
						if (budget[0] <= 0) {
							return;
						}
						double dist = (xi * xi) / h2 + (i * i) / v2 + (zi * zi) / h2;
						if (dist > 1.0) {
							continue;
						}
						Vec3 world = new Vec3(x + xi, y + i, z + zi);
						if (!fat.contains(world)) {
							continue;
						}
						Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, world.x, world.y, world.z);
						if (yard == null) {
							continue;
						}
						hit(sl, BlockPos.containing(yard), dist, false, rng, budget);
					}
				}
			}
		}
	}

	private static void hit(ServerLevel sl, BlockPos pos, double dist, boolean scorchRim, RandomSource rng,
			int[] budget) {
		if (budget[0] <= 0 || !FireSpreadHandler.chunkReady(sl, pos)) {
			return;
		}
		BlockState st = sl.getBlockState(pos);
		if (!canBreak(sl, pos, st)) {
			return;
		}
		boolean inner = dist <= INNER;
		if (inner) {
			breakSolid(sl, pos, budget);
			return;
		}
		if (scorchRim) {
			paintRim(sl, pos, st, rng);
			if (budget[0] <= 0) {
				return;
			}
			budget[0]--;
			st = sl.getBlockState(pos);
			if (!canBreak(sl, pos, st)) {
				return;
			}
		}
		if (rng.nextDouble() < RIM_DESTROY) {
			breakSolid(sl, pos, budget);
		}
	}

	private static boolean canBreak(ServerLevel sl, BlockPos pos, BlockState st) {
		if (WeaponSolids.passesThrough(st)) {
			return false;
		}
		if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE) || FireSpreadHandler.isOurFire(st)) {
			return false;
		}
		if (RadarAddonMod.FIRE_BLOCK.isPresent() && st.is(RadarAddonMod.FIRE_BLOCK.get())) {
			return false;
		}
		float dest = st.getDestroySpeed(sl, pos);
		if (dest < 0.0F) {
			return false;
		}
		if (st.getBlock().getExplosionResistance() >= 1200.0F && dest > 20.0F) {
			return false;
		}
		return st.getBlock() != Blocks.BEDROCK && st.getBlock() != Blocks.BARRIER
				&& st.getBlock() != Blocks.COMMAND_BLOCK
				&& st.getBlock() != Blocks.CHAIN_COMMAND_BLOCK
				&& st.getBlock() != Blocks.REPEATING_COMMAND_BLOCK
				&& st.getBlock() != Blocks.STRUCTURE_BLOCK
				&& st.getBlock() != Blocks.JIGSAW
				&& st.getBlock() != Blocks.END_PORTAL
				&& st.getBlock() != Blocks.END_PORTAL_FRAME
				&& st.getBlock() != Blocks.NETHER_PORTAL;
	}

	private static void paintRim(ServerLevel sl, BlockPos pos, BlockState st, RandomSource rng) {
		try {
			if (st.is(BlockTags.LOGS) || st.is(BlockTags.PLANKS)) {
				sl.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDWOOD.get().defaultBlockState(), QUIET_FLAGS);
			} else if (st.is(BlockTags.DIRT) || st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT_PATH)
					|| st.is(Blocks.PODZOL) || st.is(Blocks.MYCELIUM)) {
				sl.setBlock(pos, rng.nextBoolean()
						? MianbaosModernwarfareModBlocks.SCORCHEDLAND.get().defaultBlockState()
						: MianbaosModernwarfareModBlocks.SCORCHEDLAND_2.get().defaultBlockState(), QUIET_FLAGS);
			} else if (st.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
				sl.setBlock(pos, rng.nextBoolean()
						? MianbaosModernwarfareModBlocks.SCORCHEDSTONE.get().defaultBlockState()
						: MianbaosModernwarfareModBlocks.SCORCHEDSTONE_2.get().defaultBlockState(), QUIET_FLAGS);
			}
		} catch (Throwable ignored) {
		}
	}
}
