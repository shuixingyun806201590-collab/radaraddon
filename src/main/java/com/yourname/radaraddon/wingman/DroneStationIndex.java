package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 无人机站坐标 ↔ 僚机 UUID 列表（最多 4）。服务端内存索引，权威仍在站 BE。
 */
public final class DroneStationIndex {

	public static final int MAX_SLOTS = WingmanFormation.MAX_SLOTS;

	private static final Map<Long, CopyOnWriteArrayList<UUID>> POS_TO_WINGMEN = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> WINGMAN_TO_POS = new ConcurrentHashMap<>();

	private DroneStationIndex() {}

	public static boolean bind(ServerLevel sl, BlockPos station, UUID wingman) {
		if (sl == null || station == null || wingman == null) return false;
		long key = station.asLong();
		CopyOnWriteArrayList<UUID> list = POS_TO_WINGMEN.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
		Long oldPos = WINGMAN_TO_POS.get(wingman);
		if (oldPos != null && oldPos != key) {
			CopyOnWriteArrayList<UUID> prev = POS_TO_WINGMEN.get(oldPos);
			if (prev != null) prev.remove(wingman);
		}
		if (!list.contains(wingman)) {
			dropDestroyed(sl, station);
			list = POS_TO_WINGMEN.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
			if (list.size() >= MAX_SLOTS) return false;
			list.add(wingman);
		}
		WINGMAN_TO_POS.put(wingman, key);
		if (ExistingBlockEntities.get(sl, station) instanceof DroneStationBlockEntity be) {
			be.addBoundWingman(wingman);
		}
		return true;
	}

	/** 关服：键是不带维度的 BlockPos.asLong，不能带进下一个存档；权威在站 BE，加载后会重登记。 */
	public static void clearAll() {
		POS_TO_WINGMEN.clear();
		WINGMAN_TO_POS.clear();
	}

	public static void unbindStation(BlockPos station) {
		if (station == null) return;
		CopyOnWriteArrayList<UUID> list = POS_TO_WINGMEN.remove(station.asLong());
		if (list == null) return;
		for (UUID u : list) {
			WINGMAN_TO_POS.remove(u, station.asLong());
		}
	}

	public static void unbindWingman(UUID wingman) {
		if (wingman == null) return;
		Long key = WINGMAN_TO_POS.remove(wingman);
		if (key == null) return;
		CopyOnWriteArrayList<UUID> list = POS_TO_WINGMEN.get(key);
		if (list != null) {
			list.remove(wingman);
			if (list.isEmpty()) POS_TO_WINGMEN.remove(key, list);
		}
	}

	/** 着舰拆解 / 坠毁：清内存索引并从站 BE 丢掉死人 UUID，否则 rememberAll 会把幽灵写回槽。 */
	public static void unbindWingman(@Nullable ServerLevel sl, UUID wingman) {
		BlockPos station = stationOf(wingman);
		unbindWingman(wingman);
		if (sl == null || wingman == null) return;
		if (station != null && ExistingBlockEntities.get(sl, station) instanceof DroneStationBlockEntity be) {
			be.removeBound(wingman);
		}
	}

	/** 本维已加载的活实体才算占槽。用 UUID 查找，不要 384m AABB（远距仍在的机也会被误剪）。 */
	private static boolean loadedLive(ServerLevel sl, UUID id) {
		if (sl == null || id == null) return false;
		var e = sl.getEntity(id);
		return e instanceof LoyalWingmanEntity w && w.isAlive();
	}

	private static void dropDestroyed(ServerLevel sl, BlockPos station) {
		if (sl == null || station == null) return;
		long key = station.asLong();
		CopyOnWriteArrayList<UUID> list = POS_TO_WINGMEN.get(key);
		if (list != null) {
			for (UUID id : new ArrayList<>(list)) {
				if (loadedLive(sl, id)) continue;
				list.remove(id);
				WINGMAN_TO_POS.remove(id, key);
			}
			if (list.isEmpty()) POS_TO_WINGMEN.remove(key, list);
		}
		if (ExistingBlockEntities.get(sl, station) instanceof DroneStationBlockEntity be) {
			for (UUID id : new ArrayList<>(be.boundAll())) {
				if (!loadedLive(sl, id)) be.removeBound(id);
			}
		}
	}

	@Nullable
	public static UUID wingmanOf(BlockPos station) {
		List<UUID> all = wingmenOf(station);
		return all.isEmpty() ? null : all.get(0);
	}

	public static List<UUID> wingmenOf(BlockPos station) {
		if (station == null) return List.of();
		CopyOnWriteArrayList<UUID> list = POS_TO_WINGMEN.get(station.asLong());
		return list == null || list.isEmpty() ? List.of() : List.copyOf(list);
	}

	@Nullable
	public static BlockPos stationOf(UUID wingman) {
		if (wingman == null) return null;
		Long p = WINGMAN_TO_POS.get(wingman);
		return p == null ? null : BlockPos.of(p);
	}

	public static int slotOf(BlockPos station, UUID wingman) {
		List<UUID> all = wingmenOf(station);
		int i = all.indexOf(wingman);
		return i < 0 ? 0 : i;
	}

	@Nullable
	public static BlockPos nearest(Level level, BlockPos from, double range) {
		if (level == null || from == null) return null;
		BlockPos best = null;
		double bestD = range * range;
		for (Long packed : POS_TO_WINGMEN.keySet()) {
			BlockPos p = BlockPos.of(packed);
			double d = p.distSqr(from);
			if (d <= bestD) {
				bestD = d;
				best = p;
			}
		}
		if (best != null) return best;
		int r = (int) Math.ceil(range);
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -4; dy <= 4; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					BlockPos p = from.offset(dx, dy, dz);
					if (p.distSqr(from) > bestD) continue;
					if (level.getBlockState(p).getBlock() instanceof DroneStationBlock) {
						return p;
					}
				}
			}
		}
		return null;
	}

	@Nullable
	public static LoyalWingmanEntity findWingman(ServerLevel sl, BlockPos station) {
		if (sl == null || station == null) return null;
		DroneStationBlockEntity be = ExistingBlockEntities.get(sl, station) instanceof DroneStationBlockEntity s
				? s : null;
		return findWingman(sl, station, be);
	}

	@Nullable
	public static LoyalWingmanEntity findWingman(ServerLevel sl, DroneStationBlockEntity be) {
		if (sl == null || be == null) return null;
		return findWingman(sl, be.getBlockPos(), be);
	}

	@Nullable
	private static LoyalWingmanEntity findWingman(ServerLevel sl, BlockPos station, @Nullable DroneStationBlockEntity be) {
		List<UUID> ids = new ArrayList<>(wingmenOf(station));
		int selected = 0;
		if (be != null) {
			selected = be.selectedIndex();
			if (ids.isEmpty()) ids.addAll(be.boundAll());
		}
		if (ids.isEmpty()) return null;
		UUID prefer = selected >= 0 && selected < ids.size() ? ids.get(selected) : ids.get(0);
		LoyalWingmanEntity hit = findById(sl, station, prefer);
		if (hit != null) return hit;
		for (UUID id : ids) {
			hit = findById(sl, station, id);
			if (hit != null) return hit;
		}
		return null;
	}

	public static List<LoyalWingmanEntity> findAll(ServerLevel sl, BlockPos station) {
		if (sl == null || station == null) return List.of();
		DroneStationBlockEntity be = ExistingBlockEntities.get(sl, station) instanceof DroneStationBlockEntity s
				? s : null;
		return findAll(sl, station, be);
	}

	public static List<LoyalWingmanEntity> findAll(ServerLevel sl, DroneStationBlockEntity be) {
		if (sl == null || be == null) return List.of();
		return findAll(sl, be.getBlockPos(), be);
	}

	private static List<LoyalWingmanEntity> findAll(ServerLevel sl, BlockPos station, @Nullable DroneStationBlockEntity be) {
		List<UUID> ids = new ArrayList<>(wingmenOf(station));
		if (be != null && ids.isEmpty()) ids.addAll(be.boundAll());
		List<LoyalWingmanEntity> out = new ArrayList<>();
		for (UUID id : ids) {
			LoyalWingmanEntity w = findById(sl, station, id);
			if (w != null) out.add(w);
		}
		return out;
	}

	@Nullable
	public static LoyalWingmanEntity findByUuid(ServerLevel sl, BlockPos station, UUID id) {
		return findById(sl, station, id);
	}

	@Nullable
	private static LoyalWingmanEntity findById(ServerLevel sl, BlockPos station, UUID id) {
		if (id == null || sl == null) return null;
		var e = sl.getEntity(id);
		if (e instanceof LoyalWingmanEntity w && w.isAlive()) return w;
		Vec3 c = VsShipCache.getBlockWorldPos(sl, station);
		if (c == null || Math.abs(c.x) > 8_000_000.0 || Math.abs(c.z) > 8_000_000.0) return null;
		try {
			for (LoyalWingmanEntity w : sl.getEntitiesOfClass(LoyalWingmanEntity.class,
					new net.minecraft.world.phys.AABB(c, c).inflate(384.0), ent -> ent != null && ent.isAlive())) {
				if (id.equals(w.getUUID())) return w;
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	public static void rememberFromBe(BlockPos station, @Nullable UUID wingman) {
		if (station == null) return;
		if (wingman == null) return;
		CopyOnWriteArrayList<UUID> list = POS_TO_WINGMEN.computeIfAbsent(station.asLong(), k -> new CopyOnWriteArrayList<>());
		if (!list.contains(wingman) && list.size() < MAX_SLOTS) {
			list.add(wingman);
		}
		WINGMAN_TO_POS.put(wingman, station.asLong());
	}

	public static void rememberAll(BlockPos station, List<UUID> ids) {
		if (station == null) return;
		unbindStation(station);
		if (ids == null || ids.isEmpty()) return;
		CopyOnWriteArrayList<UUID> list = new CopyOnWriteArrayList<>();
		for (UUID id : ids) {
			if (id == null || list.size() >= MAX_SLOTS) continue;
			list.add(id);
			WINGMAN_TO_POS.put(id, station.asLong());
		}
		if (!list.isEmpty()) POS_TO_WINGMEN.put(station.asLong(), list);
	}

	public static int liveCount(BlockPos station) {
		return wingmenOf(station).size();
	}
}
