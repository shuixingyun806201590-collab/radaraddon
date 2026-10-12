package com.yourname.radaraddon.ai;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/** BVR 瞄准：敌舰或敌玩家 + 世界点。顶层类，勿写成 BE 内部 record。 */
public final class BvrAirAim {

	public static final BvrAirAim NONE = new BvrAirAim(0L, null, 0.0, 0.0, 0.0);

	public final long shipId;
	@Nullable
	public final UUID playerId;
	public final double x;
	public final double y;
	public final double z;

	public BvrAirAim(long shipId, @Nullable UUID playerId, double x, double y, double z) {
		this.shipId = shipId;
		this.playerId = playerId;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public static BvrAirAim ofShip(long shipId, Vec3 pos) {
		if (shipId == 0L || pos == null) return NONE;
		return new BvrAirAim(shipId, null, pos.x, pos.y, pos.z);
	}

	public static BvrAirAim ofPlayer(UUID playerId, Vec3 pos) {
		if (playerId == null || pos == null) return NONE;
		return new BvrAirAim(0L, playerId, pos.x, pos.y, pos.z);
	}

	public boolean isEmpty() {
		return shipId == 0L && playerId == null;
	}

	public Vec3 pos() {
		return new Vec3(x, y, z);
	}
}
