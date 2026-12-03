package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 僚机合成接触 id：高位 {@code 0x574D}，避开 VS shipId 与幽灵机 {@code 0x4C47}。
 */
public final class WingmanContactRegistry {

	public static final long ID_PREFIX = 0x574D_0000_0000_0000L;

	private static final Map<Long, WingmanContact> BY_ID = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> UUID_TO_ID = new ConcurrentHashMap<>();
	/** 同步挂架生成链的精确发射者；必须在 finally 中清除。 */
	private static final ThreadLocal<LoyalWingmanEntity> ACTIVE_LAUNCH = new ThreadLocal<>();
	private static final double ACTIVE_LAUNCH_MAX_RANGE_SQR = 32.0 * 32.0;

	private WingmanContactRegistry() {}

	public static boolean isWingmanId(long id) {
		return (id & 0xFFFF_0000_0000_0000L) == ID_PREFIX;
	}

	public static long idOf(UUID uuid) {
		if (uuid == null) return 0L;
		long h = uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits();
		if (h < 0L) h = -h;
		return ID_PREFIX | (h & 0x0000_FFFF_FFFF_FFFFL);
	}

	public static void tick(ServerLevel sl, LoyalWingmanEntity wm) {
		if (sl == null || wm == null || !wm.isAlive()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		long id = idOf(wm.getUUID());
		AABB box = wm.getBoundingBox();
		double scale = wm.podProfile().rcsScale;
		double dx = Math.max(4.0, box.getXsize()) * scale;
		double dy = Math.max(2.0, box.getYsize()) * scale;
		double dz = Math.max(6.0, box.getZsize()) * scale;
		long host = hostShipOf(sl, wm);
		BlockPos station = wm.stationBlock();
		WingmanContact c = new WingmanContact(id, wm.getUUID(), wm.getId(), sl.dimension().location(),
				wm.position(), wm.getDeltaMovement().scale(20.0), dx, dy, dz, host,
				station == null ? BlockPos.ZERO : station);
		BY_ID.put(id, c);
		UUID_TO_ID.put(wm.getUUID(), id);
	}

	public static void forget(UUID uuid) {
		if (uuid == null) return;
		Long id = UUID_TO_ID.remove(uuid);
		if (id != null) BY_ID.remove(id);
	}

	public static void clearAll() {
		BY_ID.clear();
		UUID_TO_ID.clear();
	}

	@Nullable
	public static WingmanContact get(long id) {
		return BY_ID.get(id);
	}

	@Nullable
	public static WingmanContact get(ServerLevel sl, long id) {
		WingmanContact c = BY_ID.get(id);
		if (c == null || sl == null) return c;
		ResourceLocation dim = sl.dimension().location();
		if (c.dim != null && !c.dim.equals(dim)) return null;
		return c;
	}

	public static List<WingmanContact> inRange(ServerLevel sl, Vec3 origin, double radius) {
		List<WingmanContact> out = new ArrayList<>();
		if (sl == null || origin == null || radius <= 0) return out;
		ResourceLocation dim = sl.dimension().location();
		double r2 = radius * radius;
		for (WingmanContact c : BY_ID.values()) {
			if (c == null || c.dim == null || !c.dim.equals(dim)) continue;
			if (c.pos.distanceToSqr(origin) <= r2) out.add(c);
		}
		return out;
	}

	/** Snapshot of already registered contacts in this level; never queries or loads chunks. */
	public static List<WingmanContact> all(ServerLevel sl) {
		List<WingmanContact> out = new ArrayList<>();
		if (sl == null) return out;
		ResourceLocation dim = sl.dimension().location();
		for (WingmanContact c : BY_ID.values()) {
			if (c != null && c.dim != null && c.dim.equals(dim)) out.add(c);
		}
		return out;
	}

	@Nullable
	public static LoyalWingmanEntity nearest(ServerLevel sl, Vec3 origin, double radius) {
		if (sl == null || origin == null || radius <= 0) return null;
		AABB box = AABB.ofSize(origin, radius * 2.0, radius * 2.0, radius * 2.0);
		LoyalWingmanEntity best = null;
		double bestD = radius * radius;
		for (LoyalWingmanEntity wm : sl.getEntitiesOfClass(LoyalWingmanEntity.class, box,
				e -> e != null && e.isAlive())) {
			double d = wm.position().distanceToSqr(origin);
			if (d < bestD) {
				bestD = d;
				best = wm;
			}
		}
		return best;
	}

	/** 僚机弹上的母舰 id。近防认这个，不认僚机 UUID。 */
	public static final String NBT_HOST_SHIP = "radaraddon_host_ship";

	public static long hostShipOf(ServerLevel sl, LoyalWingmanEntity wm) {
		if (sl == null || wm == null) return 0L;
		BlockPos st = wm.stationBlock();
		if (st == null || st.equals(BlockPos.ZERO)) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, st);
		return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
	}

	public static void stampLaunch(Entity munition, LoyalWingmanEntity wm) {
		if (munition == null || wm == null || munition.level().isClientSide()) return;
		munition.getPersistentData().putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, idOf(wm.getUUID()));
		if (!(munition.level() instanceof ServerLevel sl)) return;
		long host = hostShipOf(sl, wm);
		if (host != 0L) {
			munition.getPersistentData().putLong(NBT_HOST_SHIP, host);
		}
		int iff = host != 0L ? IffRegistry.get(sl, host) : 0;
		if (iff != 0) {
			munition.getPersistentData().putInt(com.yourname.radaraddon.item.LaserPointerOps.NBT_LAUNCH_IFF, iff);
		}
	}

	public static void beginLaunch(LoyalWingmanEntity wm) {
		if (wm == null || !wm.isAlive()) {
			ACTIVE_LAUNCH.remove();
		} else {
			ACTIVE_LAUNCH.set(wm);
		}
	}

	public static void endLaunch() {
		ACTIVE_LAUNCH.remove();
	}

	/** 只给当前同步发射链实际生成的弹体盖章，不再猜附近所有新实体。 */
	public static boolean stampActiveLaunch(Entity munition) {
		if (munition == null || munition.level().isClientSide()) return false;
		LoyalWingmanEntity wm = ACTIVE_LAUNCH.get();
		if (wm == null || !wm.isAlive() || wm.level() != munition.level()) return false;
		if (wm.distanceToSqr(munition) > ACTIVE_LAUNCH_MAX_RANGE_SQR) return false;
		long expected = idOf(wm.getUUID());
		long current = munition.getPersistentData().getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
		if (current != 0L && current != expected) return false;
		stampLaunch(munition, wm);
		return true;
	}

	@Nullable
	public static LoyalWingmanEntity resolveLaunch(ServerLevel sl, long contactId) {
		if (sl == null || !isWingmanId(contactId)) return null;
		LoyalWingmanEntity active = ACTIVE_LAUNCH.get();
		if (active != null && active.isAlive() && active.level() == sl
				&& idOf(active.getUUID()) == contactId) {
			return active;
		}
		WingmanContact contact = get(sl, contactId);
		if (contact == null) return null;
		Entity entity = sl.getEntity(contact.uuid);
		return entity instanceof LoyalWingmanEntity wm && wm.isAlive() ? wm : null;
	}
}
