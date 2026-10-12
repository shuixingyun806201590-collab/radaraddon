package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.entity.FirebombfiretansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.List;

/**
 * 面包凝固汽油弹：焦化方块 + explosionlarge 贴图 + 下压火舌。
 * 独立顶层类，禁止匿名内部类 / 内部 record（弹道弹 tick 引爆会 CNF）。
 */
public final class FireBombScorch {

	private static final double FX_RANGE = 384.0;
	private static final double SNAP_DOWN = 48.0;
	private static final double SHIP_ABOVE_SLACK = 28.0;

	private FireBombScorch() {}

	/**
	 * 空爆点往下贴到甲板/地面，避免焦化球和 igniteBurst 停在目标上方十几格空气里。
	 * 船优先：船坞向下找实心（甲板优先于桅杆），再跟世界射线比，取更高的那层，免得穿船砸到海床。
	 */
	public static Vec3 snapDown(ServerLevel sl, Vec3 from, long skipShipId) {
		if (sl == null || from == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return from == null ? Vec3.ZERO : from;
		}
		Vec3 best = null;
		double bestY = Double.NEGATIVE_INFINITY;
		if (VS2ReflectionHelper.isVS2Present()) {
			List<Object> ships = VS2ReflectionHelper.getAllShips(sl);
			if (ships != null) {
				for (Object ship : ships) {
					long id = VS2ReflectionHelper.getShipId(ship);
					if (id == 0L || id == -1L || (skipShipId != 0L && id == skipShipId)) {
						continue;
					}
					AABB box = VS2ReflectionHelper.getShipAABB(ship);
					if (box == null) {
						continue;
					}
					if (from.x < box.minX - 8.0 || from.x > box.maxX + 8.0
							|| from.z < box.minZ - 8.0 || from.z > box.maxZ + 8.0) {
						continue;
					}
					if (from.y < box.minY - 2.0 || from.y > box.maxY + SHIP_ABOVE_SLACK) {
						continue;
					}
					Vec3 deck = walkShipyardDown(sl, ship, from);
					if (deck != null && deck.y <= from.y + 0.6 && deck.y > bestY) {
						best = deck;
						bestY = deck.y;
					}
				}
			}
		}
		Vec3 to = new Vec3(from.x, from.y - SNAP_DOWN, from.z);
		Vec3 worldHit = WorldShipRayClip.hitOrEnd(sl, from, to, skipShipId);
		if (worldHit != null && worldHit.y < from.y - 0.35 && worldHit.y > bestY
				&& worldHit.distanceToSqr(to) > 0.25) {
			best = worldHit;
			bestY = worldHit.y;
		}
		if (best == null) {
			int hx = Mth.floor(from.x);
			int hz = Mth.floor(from.z);
			BlockPos hp = new BlockPos(hx, Mth.floor(from.y), hz);
			if (FireSpreadHandler.chunkReady(sl, hp)) {
				int hy = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, hx, hz);
				if (hy > sl.getMinBuildHeight() && hy < from.y - 0.35 && from.y - hy <= SNAP_DOWN) {
					best = new Vec3(from.x, hy + 0.05, from.z);
				}
			}
		}
		return best != null ? best : from;
	}

	private static Vec3 walkShipyardDown(ServerLevel sl, Object ship, Vec3 worldFrom) {
		Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, worldFrom.x, worldFrom.y, worldFrom.z);
		if (yard == null) {
			return null;
		}
		int x = Mth.floor(yard.x);
		int z = Mth.floor(yard.z);
		int startY = Mth.floor(yard.y);
		BlockPos first = null;
		BlockPos deck = null;
		int firstI = -1;
		int max = (int) SNAP_DOWN;
		for (int i = 0; i <= max; i++) {
			BlockPos p = new BlockPos(x, startY - i, z);
			if (!FireSpreadHandler.chunkReady(sl, p)) {
				break;
			}
			if (!isSurface(sl, p)) {
				continue;
			}
			if (first == null) {
				first = p;
				firstI = i;
			}
			if (deckiness(sl, p) >= 3) {
				deck = p;
				break;
			}
			if (firstI >= 0 && i - firstI > 16) {
				break;
			}
		}
		BlockPos use = deck != null ? deck : first;
		if (use == null) {
			return null;
		}
		return VS2ReflectionHelper.shipyardPosToWorld(ship, use.getX() + 0.5, use.getY() + 1.05, use.getZ() + 0.5);
	}

	private static boolean isSurface(ServerLevel sl, BlockPos pos) {
		BlockState st = sl.getBlockState(pos);
		if (st.isAir()) {
			return false;
		}
		if (st.getBlock() instanceof LiquidBlock || !st.getFluidState().isEmpty()) {
			return true;
		}
		return !st.getCollisionShape(sl, pos, CollisionContext.empty()).isEmpty();
	}

	private static int deckiness(ServerLevel sl, BlockPos pos) {
		int n = 0;
		if (isSurface(sl, pos.north())) {
			n++;
		}
		if (isSurface(sl, pos.south())) {
			n++;
		}
		if (isSurface(sl, pos.east())) {
			n++;
		}
		if (isSurface(sl, pos.west())) {
			n++;
		}
		return n;
	}

	public static void sphere(LevelAccessor world, double x, double y, double z, int radius) {
		if (world == null) {
			return;
		}
		int h = Math.max(1, radius - 1);
		int v = h;
		ServerLevel sl = world instanceof ServerLevel s ? s : null;
		SimpleParticleType large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		RandomSource rng = sl != null ? sl.random : RandomSource.create();
		int painted = 0;
		for (int i = -v; i <= v; i++) {
			for (int xi = -h; xi <= h; xi++) {
				for (int zi = -h; zi <= h; zi++) {
					double dist = (xi * xi) / (double) (h * h)
							+ (i * i) / (double) (v * v)
							+ (zi * zi) / (double) (h * h);
					if (dist > 1.0 || dist < 0.52) {
						continue;
					}
					if (painted < 24 && sl != null && (xi & 3) == 0 && (zi & 3) == 0 && (i & 3) == 0) {
						burstLarge(sl, large, x + xi + Mth.nextInt(rng, -1, 1),
								y + i + Mth.nextInt(rng, -1, 1),
								z + zi + Mth.nextInt(rng, -1, 1));
						painted++;
					}
					scorchCell(world, BlockPos.containing(x + xi, y + i, z + zi));
				}
			}
		}
	}

	public static void spawnStreams(ServerLevel sl, double x, double y, double z, Entity source) {
		if (sl == null || sl.isClientSide()) {
			return;
		}
		long skip = BreadMissileVsSafety.launchShipId(source);
		for (int i = 0; i < 8; i++) {
			double yaw = i * (Math.PI * 2.0 / 8.0) + sl.random.nextDouble() * 0.35;
			double spread = 0.22 + sl.random.nextDouble() * 0.40;
			double dx = Math.cos(yaw) * spread;
			double dz = Math.sin(yaw) * spread;
			double dy = -0.85 - sl.random.nextDouble() * 0.50;
			FirebombfiretansheEntity e = new FirebombfiretansheEntity(
					MianbaosModernwarfareModEntities.FIREBOMBFIRETANSHE.get(), sl);
			e.setBaseDamage(5);
			e.setKnockback(1);
			e.setSilent(true);
			e.setNoGravity(false);
			e.setPos(x, y + 0.35, z);
			e.shoot(dx, dy, dz, 1.25F, 3.5F);
			if (skip != 0L) {
				e.getPersistentData().putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, skip);
			}
			sl.addFreshEntity(e);
		}
	}

	private static void burstLarge(ServerLevel sl, SimpleParticleType large, double x, double y, double z) {
		if (sl == null || large == null || sl.getServer() == null) {
			return;
		}
		Vec3 at = new Vec3(x, y, z);
		double r2 = FX_RANGE * FX_RANGE;
		for (ServerPlayer p : sl.players()) {
			if (p.distanceToSqr(at) > r2) {
				continue;
			}
			sl.sendParticles(p, large, true, x, y, z, 1, 0.0, 1.0, 0.0, 0.5);
		}
	}

	static void scorchCell(LevelAccessor world, BlockPos pos) {
		BlockState block = world.getBlockState(pos);
		if (block.isAir() && Blocks.FIRE.defaultBlockState().canSurvive(world, pos)) {
			world.setBlock(pos, Blocks.FIRE.defaultBlockState(), 3);
		}
		if (block.is(BlockTags.create(new ResourceLocation("minecraft:dirt")))) {
			if (Math.random() < 0.35) {
				world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDLAND.get().defaultBlockState(), 3);
			} else if (Math.random() < 0.7) {
				world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDLAND_2.get().defaultBlockState(), 3);
			} else {
				world.setBlock(pos, Blocks.PACKED_MUD.defaultBlockState(), 3);
			}
		} else if (block.is(BlockTags.create(new ResourceLocation("minecraft:mineable/pickaxe")))) {
			if (Math.random() < 0.35) {
				world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDSTONE.get().defaultBlockState(), 3);
			} else if (Math.random() < 0.7) {
				world.setBlock(pos, Blocks.COAL_BLOCK.defaultBlockState(), 3);
			} else if (Math.random() < 0.85) {
				world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDSTONE_2.get().defaultBlockState(), 3);
			} else {
				world.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
			}
		} else if (block.is(BlockTags.create(new ResourceLocation("minecraft:logs")))) {
			world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDWOOD.get().defaultBlockState(), 3);
		} else if (block.is(BlockTags.create(new ResourceLocation("minecraft:sand")))) {
			if (Math.random() < 0.5) {
				world.setBlock(pos, Blocks.PRISMARINE.defaultBlockState(), 3);
			} else {
				world.setBlock(pos, Blocks.SANDSTONE.defaultBlockState(), 3);
			}
		} else if (block.getBlock() == Blocks.GRAVEL) {
			world.setBlock(pos, Blocks.MUD.defaultBlockState(), 3);
		} else if (block.getBlock() instanceof LiquidBlock || block.getFluidState().isSource()) {
			world.setBlock(pos, Blocks.LAVA.defaultBlockState(), 3);
		}
	}
}
