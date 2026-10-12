package com.yourname.radaraddon.wingman;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 挂架朝向前方体积内，按强力胶 AABB 收集连通方块。只读已加载 chunk，禁止 {@code getBlockEntity}。
 * 挂架在 VS 船上时：船坞体积 + 世界体积两边找胶，胶覆盖的船体素可以装载（僚机仍是 Contraption，不改成 VS 船）。
 */
public final class LoyalWingmanGlueScan {

	public static final int MAX_BLOCKS = 512;
	private static final int FORWARD = 20;
	private static final int SIDE = 10;
	private static final int UP = 10;
	private static final int DOWN = 6;
	private static final int MAX_HARVEST_SPAN = 64;
	private static final int MAX_NEAR_SHIPS = 8;

	private LoyalWingmanGlueScan() {}

	public static LoyalWingmanScanResult scan(Level level, BlockPos rackPos, Direction facing) {
		if (level == null || rackPos == null || facing == null) {
			return LoyalWingmanScanResult.fail("无效挂架");
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return LoyalWingmanScanResult.fail("无效世界");
		}
		AABB volumeYard = searchVolume(rackPos, facing);
		Object rackShip = VS2ReflectionHelper.getShipManagingPos(level, rackPos);
		AABB volumeWorld = rackShip != null ? aabbYardToWorld(rackShip, volumeYard) : volumeYard;

		List<SuperGlueEntity> glues = new ArrayList<>();
		Set<UUID> seenGlue = new HashSet<>();
		addGlues(level, volumeYard, glues, seenGlue);
		if (volumeWorld != null && volumeWorld != volumeYard) {
			addGlues(level, volumeWorld, glues, seenGlue);
		}
		if (glues.isEmpty()) {
			return LoyalWingmanScanResult.fail("前方没有强力胶机体");
		}

		List<AABB> glueBoxes = new ArrayList<>();
		Set<BlockPos> glued = new HashSet<>();
		List<Object> ships = nearbyShips(level, volumeWorld, rackShip);
		for (SuperGlueEntity glue : glues) {
			if (glue == null || !glue.isAlive()) continue;
			AABB raw = glue.getBoundingBox();
			if (raw == null) continue;
			harvest(level, raw, volumeYard, glued, glueBoxes);
			for (Object ship : ships) {
				AABB mapped = aabbWorldToYard(ship, raw);
				if (mapped == null) continue;
				AABB clip = (rackShip != null && ship == rackShip)
						? volumeYard
						: clipToShipYard(ship, mapped);
				if (clip == null) continue;
				harvest(level, mapped, clip, glued, glueBoxes);
			}
		}
		if (glued.isEmpty()) {
			return LoyalWingmanScanResult.fail("胶没有粘到方块");
		}
		BlockPos start = nearest(glued, rackPos.relative(facing));
		if (start == null) {
			return LoyalWingmanScanResult.fail("胶簇不在挂架前方");
		}
		List<BlockPos> cluster = bfs(level, start, glued, rackPos);
		absorbTouching(level, cluster, glued, rackPos);
		if (cluster.isEmpty()) {
			return LoyalWingmanScanResult.fail("机体不连通");
		}
		if (cluster.size() > MAX_BLOCKS) {
			return LoyalWingmanScanResult.fail("机体超过 " + MAX_BLOCKS + " 块");
		}
		if (!hasAvionics(level, cluster)) {
			return LoyalWingmanScanResult.fail("需要机载火控 / 雷达 / 光电吊舱");
		}
		BlockPos origin = BlockPos.containing(clusterCenter(cluster));
		return LoyalWingmanScanResult.ok(cluster, glueBoxes, origin);
	}

	private static void addGlues(Level level, AABB volume, List<SuperGlueEntity> out, Set<UUID> seen) {
		if (level == null || volume == null) return;
		List<SuperGlueEntity> found;
		try {
			found = level.getEntitiesOfClass(SuperGlueEntity.class, volume, e -> e != null && e.isAlive());
		} catch (Throwable t) {
			return;
		}
		for (SuperGlueEntity g : found) {
			if (g == null || !seen.add(g.getUUID())) continue;
			out.add(g);
		}
	}

	private static List<Object> nearbyShips(Level level, AABB volumeWorld, Object rackShip) {
		List<Object> out = new ArrayList<>();
		if (rackShip != null) out.add(rackShip);
		if (volumeWorld == null || !VS2ReflectionHelper.isVS2Present()) return out;
		AABB query = volumeWorld.inflate(4.0);
		try {
			for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
				if (ship == null || ship == rackShip) continue;
				AABB world = VS2ReflectionHelper.getShipAABB(ship);
				if (world == null || !world.intersects(query)) continue;
				out.add(ship);
				if (out.size() >= MAX_NEAR_SHIPS) break;
			}
		} catch (Throwable ignored) {
		}
		return out;
	}

	private static AABB clipToShipYard(Object ship, AABB mapped) {
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null || mapped == null || !yard.intersects(mapped)) return null;
		return mapped.intersect(yard);
	}

	private static void harvest(Level level, AABB box, AABB clip, Set<BlockPos> glued, List<AABB> glueBoxes) {
		if (level == null || box == null || clip == null) return;
		AABB use = box.inflate(0.08);
		if (!clip.intersects(use)) return;
		AABB area = use.intersect(clip);
		if (tooBig(area)) return;
		int minX = (int) Math.floor(area.minX);
		int minY = (int) Math.floor(area.minY);
		int minZ = (int) Math.floor(area.minZ);
		int maxX = (int) Math.floor(area.maxX);
		int maxY = (int) Math.floor(area.maxY);
		int maxZ = (int) Math.floor(area.maxZ);
		boolean any = false;
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					BlockPos p = new BlockPos(x, y, z);
					if (!clip.intersects(new AABB(p))) continue;
					if (!chunkLoaded(level, p)) continue;
					BlockState st = ExistingBlockEntities.blockState(level, p);
					if (st.isAir()) continue;
					if (st.is(RadarAddonMod.LOYAL_WINGMAN_RACK.get())) continue;
					if (st.is(RadarAddonMod.DRONE_STATION.get())) continue;
					glued.add(p.immutable());
					any = true;
				}
			}
		}
		if (any) glueBoxes.add(box);
	}

	private static boolean tooBig(AABB area) {
		if (area == null) return true;
		return area.getXsize() > MAX_HARVEST_SPAN
				|| area.getYsize() > MAX_HARVEST_SPAN
				|| area.getZsize() > MAX_HARVEST_SPAN;
	}

	static AABB aabbYardToWorld(Object ship, AABB yard) {
		if (ship == null || yard == null) return null;
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < 8; i++) {
			double x = (i & 1) == 0 ? yard.minX : yard.maxX;
			double y = (i & 2) == 0 ? yard.minY : yard.maxY;
			double z = (i & 4) == 0 ? yard.minZ : yard.maxZ;
			Vec3 t = VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
			if (t == null || !Double.isFinite(t.x) || !Double.isFinite(t.y) || !Double.isFinite(t.z)) {
				return null;
			}
			minX = Math.min(minX, t.x);
			minY = Math.min(minY, t.y);
			minZ = Math.min(minZ, t.z);
			maxX = Math.max(maxX, t.x);
			maxY = Math.max(maxY, t.y);
			maxZ = Math.max(maxZ, t.z);
		}
		if (!(maxX >= minX && maxY >= minY && maxZ >= minZ)) return null;
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}

	private static AABB aabbWorldToYard(Object ship, AABB world) {
		if (ship == null || world == null) return null;
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < 8; i++) {
			double x = (i & 1) == 0 ? world.minX : world.maxX;
			double y = (i & 2) == 0 ? world.minY : world.maxY;
			double z = (i & 4) == 0 ? world.minZ : world.maxZ;
			Vec3 t = VS2ReflectionHelper.worldPosToShipyard(ship, x, y, z);
			if (t == null || !Double.isFinite(t.x) || !Double.isFinite(t.y) || !Double.isFinite(t.z)) {
				return null;
			}
			minX = Math.min(minX, t.x);
			minY = Math.min(minY, t.y);
			minZ = Math.min(minZ, t.z);
			maxX = Math.max(maxX, t.x);
			maxY = Math.max(maxY, t.y);
			maxZ = Math.max(maxZ, t.z);
		}
		if (!(maxX >= minX && maxY >= minY && maxZ >= minZ)) return null;
		AABB out = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
		return tooBig(out) ? null : out;
	}

	private static List<BlockPos> bfs(Level level, BlockPos start, Set<BlockPos> glued, BlockPos rackPos) {
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		List<BlockPos> out = new ArrayList<>();
		q.add(start);
		seen.add(start);
		while (!q.isEmpty()) {
			BlockPos cur = q.removeFirst();
			if (cur.equals(rackPos)) continue;
			if (!glued.contains(cur)) continue;
			if (!chunkLoaded(level, cur)) continue;
			BlockState st = ExistingBlockEntities.blockState(level, cur);
			if (st.isAir() || st.is(RadarAddonMod.LOYAL_WINGMAN_RACK.get())
					|| st.is(RadarAddonMod.DRONE_STATION.get())) continue;
			out.add(cur);
			if (out.size() > MAX_BLOCKS + 8) break;
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (seen.add(n) && glued.contains(n)) {
					q.add(n);
				}
			}
		}
		return out;
	}

	/** 对角/薄层伪装（Copycats、Copy Foxies）常不 6-连通，胶盒里贴着机体的都收进来。 */
	private static void absorbTouching(Level level, List<BlockPos> cluster, Set<BlockPos> glued, BlockPos rackPos) {
		if (cluster.isEmpty() || glued.isEmpty()) return;
		Set<BlockPos> have = new HashSet<>(cluster);
		boolean grew = true;
		while (grew && cluster.size() <= MAX_BLOCKS) {
			grew = false;
			for (BlockPos p : glued) {
				if (p == null || have.contains(p) || p.equals(rackPos)) continue;
				if (!chunkLoaded(level, p)) continue;
				BlockState st = ExistingBlockEntities.blockState(level, p);
				if (st.isAir() || st.is(RadarAddonMod.LOYAL_WINGMAN_RACK.get())
						|| st.is(RadarAddonMod.DRONE_STATION.get())) continue;
				if (!touchesChebyshev(have, p)) continue;
				have.add(p);
				cluster.add(p);
				grew = true;
				if (cluster.size() > MAX_BLOCKS) return;
			}
		}
	}

	private static boolean touchesChebyshev(Set<BlockPos> have, BlockPos p) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					if (have.contains(p.offset(dx, dy, dz))) return true;
				}
			}
		}
		return false;
	}

	private static boolean hasAvionics(Level level, List<BlockPos> cluster) {
		for (BlockPos p : cluster) {
			Block b = ExistingBlockEntities.blockState(level, p).getBlock();
			if (b == RadarAddonMod.AIRBORNE_FCR_BLOCK.get()
					|| b == RadarAddonMod.AIRBORNE_RADAR_BLOCK.get()
					|| b == RadarAddonMod.AESA_ARRAY_BLOCK.get()
					|| b == RadarAddonMod.LASER_TARGETING_POD_BLOCK.get()
					|| b == RadarAddonMod.ELECTROOPTICALPOD_2_BLOCK.get()) {
				return true;
			}
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
			if (id != null && "taov_core".equals(id.getNamespace()) && "ai_flight".equals(id.getPath())) {
				return true;
			}
		}
		return false;
	}

	private static AABB searchVolume(BlockPos rack, Direction facing) {
		BlockPos far = rack.relative(facing, FORWARD);
		int minX = Math.min(rack.getX(), far.getX()) - SIDE;
		int maxX = Math.max(rack.getX(), far.getX()) + SIDE;
		int minY = rack.getY() - DOWN;
		int maxY = rack.getY() + UP;
		int minZ = Math.min(rack.getZ(), far.getZ()) - SIDE;
		int maxZ = Math.max(rack.getZ(), far.getZ()) + SIDE;
		if (facing.getAxis() == Direction.Axis.Y) {
			minX = rack.getX() - SIDE;
			maxX = rack.getX() + SIDE;
			minZ = rack.getZ() - SIDE;
			maxZ = rack.getZ() + SIDE;
			minY = Math.min(rack.getY(), far.getY()) - 2;
			maxY = Math.max(rack.getY(), far.getY()) + 2;
		}
		return new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
	}

	private static boolean chunkLoaded(Level level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}

	private static BlockPos nearest(Set<BlockPos> set, BlockPos hint) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : set) {
			double d = p.distSqr(hint);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	public static Vec3 clusterCenter(List<BlockPos> blocks) {
		if (blocks == null || blocks.isEmpty()) return Vec3.ZERO;
		double x = 0, y = 0, z = 0;
		for (BlockPos p : blocks) {
			x += p.getX() + 0.5;
			y += p.getY() + 0.5;
			z += p.getZ() + 0.5;
		}
		double n = blocks.size();
		return new Vec3(x / n, y / n, z / n);
	}
}
