package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * 开火瞬间给新弹打 AI 制导标记。只在服务端主线程用。
 */
public final class DsLaunchContext {

	private static final ThreadLocal<DsLaunchContext> CUR = new ThreadLocal<>();

	/** Same key ShipDamageEvents.attackerShip / IncomingMunitionFilter / TorpedoOps read. */
	public static final String NBT_HOST_SHIP = "radaraddon_host_ship";

	public final long targetShipId;
	public final boolean sam;
	/** Launching ship stamped as {@link #NBT_HOST_SHIP}; 0 = do not stamp (every pre-PL-008 caller). */
	public final long hostShipId;
	private final java.util.List<Entity> candidates = new java.util.ArrayList<>();

	private DsLaunchContext(long targetShipId, boolean sam, long hostShipId) {
		this.targetShipId = targetShipId;
		this.sam = sam;
		this.hostShipId = hostShipId;
	}

	public static void begin(long targetShipId, boolean sam) {
		begin(targetShipId, sam, 0L);
	}

	/** PL-008 ACM: also stamp the launching ship so AAM kills are attributed (EW-11 CSV / insurance). */
	public static void begin(long targetShipId, boolean sam, long hostShipId) {
		CUR.set(new DsLaunchContext(targetShipId, sam, hostShipId));
	}

	public static void end() {
		CUR.remove();
	}

    public static long aiHost() { DsLaunchContext context = CUR.get(); return context == null ? 0L : context.hostShipId; }

	/** Join notifications are intentions until the entity is actually admitted by its owner. */
	public static Entity confirmed() {
		DsLaunchContext cur = CUR.get();
		if (cur == null) return null;
		for (Entity entity : cur.candidates) {
			if (!(entity.level() instanceof net.minecraft.server.level.ServerLevel level)) continue;
			if ((!entity.isRemoved() && level.getEntity(entity.getUUID()) == entity)
					|| com.yourname.radaraddon.munition.runtime.MunitionRuntime.live(entity) != null) return entity;
		}
		return null;
	}

	public static void stampIfPending(Entity entity) {
		DsLaunchContext cur = CUR.get();
		if (cur == null || entity == null) {
			return;
		}
		if (entity instanceof net.minecraft.world.entity.projectile.Projectile
				&& !cur.candidates.contains(entity) && cur.candidates.size() < 16) cur.candidates.add(entity);
		CompoundTag nbt = entity.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
		if (cur.hostShipId > 0L && nbt.getLong(NBT_HOST_SHIP) == 0L) {
			nbt.putLong(NBT_HOST_SHIP, cur.hostShipId);
		}
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(entity)) return;
		if (cur.targetShipId != 0L) {
			nbt.putLong("ai_target_ship", cur.targetShipId);
			nbt.putLong("target_ship", cur.targetShipId);
		}
		if (cur.sam) {
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", true);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
			nbt.putString("radaraddon_guidance", "PROPORTIONAL");
		}
	}
}
