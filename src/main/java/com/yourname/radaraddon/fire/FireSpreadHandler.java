package com.yourname.radaraddon.fire;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.FireBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.WeakHashMap;

import java.util.List;

/**
 * 点本模组弱火（{@code radaraddon:fire}）。不蔓延；持续命中会加速燃烧。
 * <p>
 * 船坞坐标绝不能再走 {@code worldToShipyard}，也绝不能对未加载区块
 * {@code getBlockState}/{@code setBlock}（会生成主世界噪声，Aquifer 越界崩服）。
 */
public class FireSpreadHandler {

	private static final int FEED_TICKS = 4;
	private static final int WORLD_BORDER = 30_000_000;

	private FireSpreadHandler() {}

	public static boolean isOurFire(BlockState state) {
		return state != null && RadarAddonMod.FIRE_BLOCK.isPresent() && state.is(RadarAddonMod.FIRE_BLOCK.get());
	}

	public static boolean ignite(ServerLevel level, BlockPos pos) {
		if (!chunkReady(level, pos) || !chunkReady(level, pos.below())) {
			return false;
		}
		if (!peek(level, pos).isAir()) {
			return false;
		}
		if (!FireBlockEntity.isFuel(peek(level, pos.below()))) {
			return false;
		}
		level.setBlock(pos, RadarAddonMod.FIRE_BLOCK.get().defaultBlockState(), 3);
		return true;
	}

	public static boolean igniteAtImpact(Level level, Vec3 impactPos) {
		if (!(level instanceof ServerLevel sl) || impactPos == null) {
			return false;
		}
		BlockPos pos = BlockPos.containing(impactPos);
		if (!chunkReady(sl, pos)) {
			return false;
		}
		if (isOurFire(peek(sl, pos))) {
			feedAt(sl, pos, FEED_TICKS);
			return true;
		}
		BlockPos above = pos.above();
		if (chunkReady(sl, above) && peek(sl, above).isAir() && ignite(sl, above)) {
			return true;
		}
		if (peek(sl, pos).isAir() && ignite(sl, pos)) {
			return true;
		}
		if (FireBlockEntity.isFuel(peek(sl, pos))) {
			return igniteOrFeed(sl, pos, Direction.UP);
		}
		return false;
	}

	/**
	 * 在命中的实心块上点火或加油。{@code solid} 已是船坞则原样用，不再变换。
	 */
	public static boolean igniteOrFeed(Level level, BlockPos solid, @Nullable Direction hitFace) {
		if (!(level instanceof ServerLevel sl) || solid == null) {
			return false;
		}
		if (!chunkReady(sl, solid)) {
			return false;
		}
		solid = resolveAdjacentFuel(sl, solid);
		if (!chunkReady(sl, solid)) {
			return false;
		}
		BlockState hit = peek(sl, solid);
		if (!FireBlockEntity.isFuel(hit)) {
			if (isOurFire(hit)) {
				feedAt(sl, solid, FEED_TICKS);
				return true;
			}
			return false;
		}
		Direction[] order = orderFaces(hitFace);
		for (Direction d : order) {
			BlockPos air = solid.relative(d);
			if (!chunkReady(sl, air)) {
				continue;
			}
			BlockState st = peek(sl, air);
			if (isOurFire(st)) {
				BlockEntity be = sl.getBlockEntity(air);
				if (be instanceof FireBlockEntity fire) {
					fire.setBurnTarget(solid);
					fire.feed(FEED_TICKS);
				}
				return true;
			}
		}
		for (Direction d : order) {
			BlockPos air = solid.relative(d);
			if (!chunkReady(sl, air) || !peek(sl, air).isAir()) {
				continue;
			}
			sl.setBlock(air, RadarAddonMod.FIRE_BLOCK.get().defaultBlockState(), 3);
			BlockEntity be = sl.getBlockEntity(air);
			if (be instanceof FireBlockEntity fire) {
				fire.setBurnTarget(solid);
			}
			WeakFireNerf.publish(sl, solid, 0.2f);
			return true;
		}
		searSolid(sl, solid);
		return true;
	}

	public static void feedAt(ServerLevel level, BlockPos firePos, int ticks) {
		if (!chunkReady(level, firePos)) {
			return;
		}
		BlockEntity be = level.getBlockEntity(firePos);
		if (be instanceof FireBlockEntity fire) {
			fire.feed(ticks);
		}
	}

	public static boolean igniteAtWorld(Level level, Vec3 worldHit, @Nullable Vec3 motion) {
		return igniteAtWorld(level, worldHit, motion, 0L);
	}

	/**
	 * 世界命中点：若已在船坞 claim 内则直接点火；否则把该点折一次船坞。
	 * 不从 AABB 表面往里走——那会在外壳空盒处把弹体干掉。
	 */
	public static boolean igniteAtWorld(Level level, Vec3 worldHit, @Nullable Vec3 motion, long skipShipId) {
		if (!(level instanceof ServerLevel sl) || worldHit == null) {
			return false;
		}
		Direction face = faceFromMotion(motion);
		BlockPos bp = BlockPos.containing(worldHit);
		Object managing = VS2ReflectionHelper.getShipManagingPos(sl, bp);
		if (managing != null) {
			long id = VS2ReflectionHelper.getShipId(managing);
			if (skipShipId != 0L && id == skipShipId) {
				return false;
			}
			return igniteOrFeed(sl, bp, face);
		}
		if (chunkReady(sl, bp) && igniteOrFeed(sl, bp, face)) {
			return true;
		}
		Object ship = shipByWorldAabb(sl, worldHit, skipShipId);
		if (ship == null) {
			return false;
		}
		Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, worldHit.x, worldHit.y, worldHit.z);
		return yard != null && igniteOrFeed(sl, BlockPos.containing(yard), face);
	}

	/**
	 * 沿弹道采样：只有当前点折到船坞后贴着实心块才点火。
	 * 穿过 VS 世界 AABB 的空气段时返回 false，让火球继续飞到船体素。
	 */
	public static boolean tryIgniteShipsAlong(Level level, Vec3 from, Vec3 to, long skipShipId, @Nullable Vec3 motion) {
		if (!(level instanceof ServerLevel sl) || from == null || to == null) {
			return false;
		}
		List<Object> ships = VS2ReflectionHelper.getAllShips(sl);
		if (ships == null || ships.isEmpty()) {
			return false;
		}
		Vec3 delta = to.subtract(from);
		double len = Math.sqrt(delta.lengthSqr());
		int steps = Math.max(2, Math.min(16, (int) Math.ceil(len / 0.35) + 1));
		Direction face = faceFromMotion(motion != null && motion.lengthSqr() > 1.0E-8 ? motion : delta);
		AABB search = new AABB(from, to).inflate(0.2);
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == 0L || id == -1L || (skipShipId != 0L && id == skipShipId)) {
				continue;
			}
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null || !box.inflate(0.15).intersects(search)) {
				continue;
			}
			AABB fat = box.inflate(0.15);
			for (int i = 0; i <= steps; i++) {
				double t = i / (double) steps;
				Vec3 p = from.add(delta.scale(t));
				if (!fat.contains(p)) {
					continue;
				}
				Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, p.x, p.y, p.z);
				if (yard == null) {
					continue;
				}
				BlockPos yp = BlockPos.containing(yard);
				if (inShip(sl, ship, yp) && igniteOrFeed(sl, yp, face)) {
					return true;
				}
			}
		}
		return false;
	}

	public static boolean isIgnitableHit(Level level, BlockPos pos) {
		if (!chunkReady(level, pos)) {
			return false;
		}
		BlockState st = level.getBlockState(pos);
		if (FireBlockEntity.isFuel(st) || isOurFire(st)) {
			return true;
		}
		for (Direction d : Direction.values()) {
			BlockPos n = pos.relative(d);
			if (!chunkReady(level, n)) {
				continue;
			}
			BlockState ns = level.getBlockState(n);
			if (FireBlockEntity.isFuel(ns) || isOurFire(ns)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 燃烧弹：在落点铺本模组弱火（{@link FireBlockEntity} 烧透拆块），并折到近处 VS 船坞。
	 * 只读已加载 chunk，不 {@code getBlockEntity} 扫世界。
	 */
	public static void igniteBurst(Level level, Vec3 center, int radius, long skipShipId) {
		if (!(level instanceof ServerLevel sl) || center == null) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		int r = Math.max(2, Math.min(radius, 10));
		paintSphere(sl, BlockPos.containing(center), r);
		if (!VS2ReflectionHelper.isVS2Present()) {
			return;
		}
		List<Object> ships = VS2ReflectionHelper.getAllShips(sl);
		if (ships == null || ships.isEmpty()) {
			return;
		}
		double reach = r + 4.0;
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == 0L || id == -1L || (skipShipId != 0L && id == skipShipId)) {
				continue;
			}
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null) {
				continue;
			}
			Vec3 hull = new Vec3(
					Math.max(box.minX, Math.min(box.maxX, center.x)),
					Math.max(box.minY, Math.min(box.maxY, center.y)),
					Math.max(box.minZ, Math.min(box.maxZ, center.z)));
			if (hull.distanceToSqr(center) > reach * reach) {
				continue;
			}
			Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, center.x, center.y, center.z);
			if (yard == null) {
				yard = VS2ReflectionHelper.worldPosToShipyard(ship, hull.x, hull.y, hull.z);
			}
			if (yard == null) {
				continue;
			}
			paintSphere(sl, BlockPos.containing(yard), r);
		}
	}

	/** 圆心实心球，外圈随机残缺，避免隔格采样烧出一条一条。 */
	private static void paintSphere(ServerLevel sl, BlockPos origin, int r) {
		int r2 = r * r;
		int core2 = Math.max(4, (r * r) / 5);
		int lit = 0;
		int maxLit = 180;
		for (int dy = -r; dy <= r; dy++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					int d2 = dx * dx + dy * dy + dz * dz;
					if (d2 > r2) {
						continue;
					}
					if (d2 > core2) {
						float keep = 1.0F - (d2 / (float) r2) * 0.62F;
						if (sl.random.nextFloat() > keep) {
							continue;
						}
					}
					BlockPos p = origin.offset(dx, dy, dz);
					if (!chunkReady(sl, p)) {
						continue;
					}
					if (igniteOrFeed(sl, p, Direction.UP)) {
						feedNeighbors(sl, p, 28);
						lit++;
						if (lit >= maxLit) {
							return;
						}
					}
				}
			}
		}
	}

	private static void feedNeighbors(ServerLevel sl, BlockPos solid, int ticks) {
		feedAt(sl, solid, ticks);
		for (Direction d : Direction.values()) {
			BlockPos n = solid.relative(d);
			if (chunkReady(sl, n) && isOurFire(peek(sl, n))) {
				feedAt(sl, n, ticks);
			}
		}
	}

	public static boolean chunkReady(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return false;
		}
		if (Math.abs(pos.getX()) > WORLD_BORDER || Math.abs(pos.getZ()) > WORLD_BORDER) {
			return false;
		}
		return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}

	/** 弹体已进入其它船的世界 AABB（外壳空盒）时穿过去，直到船坞采样碰到实心块。 */
	public static boolean shouldPassThroughShips(Level level, Vec3 pos, @Nullable AABB self, long skipShipId) {
		if (level == null || pos == null || !VS2ReflectionHelper.isVS2Present()) {
			return false;
		}
		List<Object> ships = VS2ReflectionHelper.getAllShips(level);
		if (ships == null || ships.isEmpty()) {
			return false;
		}
		AABB probe = self != null ? self.inflate(0.4) : new AABB(pos, pos).inflate(0.6);
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == 0L || id == -1L || (skipShipId != 0L && id == skipShipId)) {
				continue;
			}
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box != null && box.inflate(0.4).intersects(probe)) {
				return true;
			}
		}
		return false;
	}

	private static boolean inShip(ServerLevel sl, Object ship, BlockPos pos) {
		if (!chunkReady(sl, pos) || ship == null) {
			return false;
		}
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		if (VS2ReflectionHelper.chunkClaimContains(ship, cx, cz)) {
			return true;
		}
		Object managing = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		return managing != null && VS2ReflectionHelper.getShipId(managing) == VS2ReflectionHelper.getShipId(ship);
	}

	private static BlockState peek(ServerLevel sl, BlockPos pos) {
		if (!chunkReady(sl, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		return sl.getBlockState(pos);
	}

	private static BlockPos resolveAdjacentFuel(ServerLevel sl, BlockPos pos) {
		if (FireBlockEntity.isFuel(peek(sl, pos))) {
			return pos;
		}
		for (Direction d : Direction.values()) {
			BlockPos n = pos.relative(d);
			if (chunkReady(sl, n) && FireBlockEntity.isFuel(peek(sl, n))) {
				return n;
			}
		}
		return pos;
	}

	private static Object shipByWorldAabb(ServerLevel sl, Vec3 world, long skipShipId) {
		List<Object> ships = VS2ReflectionHelper.getAllShips(sl);
		if (ships == null) {
			return null;
		}
		Object best = null;
		double bestVol = Double.POSITIVE_INFINITY;
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (skipShipId != 0L && id == skipShipId) {
				continue;
			}
			AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
			if (aabb != null && aabb.inflate(1.25).contains(world)) {
				double vol = aabb.getXsize() * aabb.getYsize() * aabb.getZsize();
				if (vol < bestVol) {
					bestVol = vol;
					best = ship;
				}
			}
		}
		return best;
	}

	// A fully enclosed impact has no adjacent fire block. Retain only recent, bounded exposure per level.
	private static final WeakHashMap<ServerLevel, LinkedHashMap<BlockPos, FireExposure>> SEALED = new WeakHashMap<>();

	private static void searSolid(ServerLevel sl, BlockPos solid) {
		BlockState st = peek(sl, solid);
		if (!FireBlockEntity.isFuel(st)) return;
		var recent = SEALED.computeIfAbsent(sl, k -> new LinkedHashMap<>(16, .75f, true));
		var burn = recent.computeIfAbsent(solid.immutable(), k -> new FireExposure());
		if (recent.size() > 512) recent.remove(recent.keySet().iterator().next());
		long tick = sl.getGameTime();
		if (burn.stale(tick)) burn.reset(.2f);
		if (!burn.sample(sl, solid, st)) return;
		burn.feed(tick, FEED_TICKS);
		if (!burn.pulse(sl, solid)) return;
		try {
			com.yourname.radaraddon.destruction.WeaponDestructionService.heatCell(sl, solid, FireExposure.DOSE);
		} catch (Throwable t) {
			long now = System.currentTimeMillis();
			if (now >= nextSearFailLogMs) {
				nextSearFailLogMs = now + 10_000L;
				RadarAddonMod.LOGGER.error("Fire sear damage could not be queued at {} ({}); further failures muted 10s",
						solid, st, t);
			}
		}
	}

	private static long nextSearFailLogMs;

	private static Direction faceFromMotion(@Nullable Vec3 motion) {
		if (motion != null && motion.lengthSqr() > 1.0E-8) {
			return Direction.getNearest(motion.x, motion.y, motion.z).getOpposite();
		}
		return Direction.UP;
	}

	private static Direction[] orderFaces(@Nullable Direction hitFace) {
		Direction[] all = {
				Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN
		};
		if (hitFace == null) {
			return all;
		}
		Direction[] out = new Direction[6];
		int n = 0;
		out[n++] = hitFace;
		for (Direction d : all) {
			if (d != hitFace) {
				out[n++] = d;
			}
		}
		return out;
	}
}
