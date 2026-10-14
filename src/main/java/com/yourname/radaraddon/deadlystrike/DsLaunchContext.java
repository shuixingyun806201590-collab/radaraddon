package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * 开火瞬间给新弹打 AI 制导标记。只在服务端主线程用。
 */
public final class DsLaunchContext {

	private static final ThreadLocal<DsLaunchContext> CUR = new ThreadLocal<>();

	public final long targetShipId;
	public final boolean sam;

	private DsLaunchContext(long targetShipId, boolean sam) {
		this.targetShipId = targetShipId;
		this.sam = sam;
	}

	public static void begin(long targetShipId, boolean sam) {
		CUR.set(new DsLaunchContext(targetShipId, sam));
	}

	public static void end() {
		CUR.remove();
	}

	public static void stampIfPending(Entity entity) {
		DsLaunchContext cur = CUR.get();
		if (cur == null || entity == null) {
			return;
		}
		CompoundTag nbt = entity.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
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
