package com.yourname.radaraddon.deadlystrike;

import net.minecraft.world.phys.Vec3;

/**
 * 编程节点只读快照。
 */
public final class DsWorldView {

	public final long shipId;
	public final Vec3 pos;
	public final long suggestedTarget;
	public final int rackSlots;
	public final int ordinanceSlots;
	public final DsEngagePolicy policy;
	public final boolean ammo;
	public final boolean inbound;
	public final double rangeToTarget;
	public final double speed;
	public final double noseDot;
	public final boolean closing;
	public final int rounds;
	/** 相对目标高度（自身 Y − 目标 Y）。无目标时为 NaN，高度积木退回世界 Y。 */
	public final double altAbove;
	/** 目标世界 XZ。有限时「距敌」只用水平距，不含高度。 */
	public final double aimX;
	public final double aimZ;
	/** 本机雷达最远发现距（无圈时 400）。 */
	public final double radarRange;
	/** 探测率 0–100（朝向回波 / 峰值）。 */
	public final double detectPct;
	public final long gameTime;
	/** 0 导弹 / 1 机炮 / 2 炸弹。 */
	public final int wepClass;
	/** 被敌方火控雷达锁定（照射 rank≥TRACK）。 */
	public final boolean fcLock;
	/** 最近来袭导弹世界 XZ。没有则为 NaN。 */
	public final double missileX;
	public final double missileZ;
	/** 离地高度（格）。未知为 NaN。 */
	public final double agl;

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, true, false, 0.0, 0.0, 0.0, false, 1);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, ammo, inbound, rangeToTarget,
				0.0, 0.0, false, ammo ? 1 : 0);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget,
			double speed, double noseDot, boolean closing, int rounds) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, ammo, inbound, rangeToTarget,
				speed, noseDot, closing, rounds, Double.NaN);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget,
			double speed, double noseDot, boolean closing, int rounds, double altAbove) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, ammo, inbound, rangeToTarget,
				speed, noseDot, closing, rounds, altAbove, Double.NaN, Double.NaN);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget,
			double speed, double noseDot, boolean closing, int rounds, double altAbove,
			double aimX, double aimZ) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, ammo, inbound, rangeToTarget,
				speed, noseDot, closing, rounds, altAbove, aimX, aimZ, 400.0, 0.0, 0L, 0);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget,
			double speed, double noseDot, boolean closing, int rounds, double altAbove,
			double aimX, double aimZ, double radarRange, double detectPct, long gameTime) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, ammo, inbound, rangeToTarget,
				speed, noseDot, closing, rounds, altAbove, aimX, aimZ, radarRange, detectPct, gameTime, 0);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget,
			double speed, double noseDot, boolean closing, int rounds, double altAbove,
			double aimX, double aimZ, double radarRange, double detectPct, long gameTime, int wepClass) {
		this(shipId, pos, suggestedTarget, rackSlots, ordinanceSlots, policy, ammo, inbound, rangeToTarget,
				speed, noseDot, closing, rounds, altAbove, aimX, aimZ, radarRange, detectPct, gameTime, wepClass,
				false, Double.NaN, Double.NaN, Double.NaN);
	}

	public DsWorldView(long shipId, Vec3 pos, long suggestedTarget, int rackSlots, int ordinanceSlots,
			DsEngagePolicy policy, boolean ammo, boolean inbound, double rangeToTarget,
			double speed, double noseDot, boolean closing, int rounds, double altAbove,
			double aimX, double aimZ, double radarRange, double detectPct, long gameTime, int wepClass,
			boolean fcLock, double missileX, double missileZ, double agl) {
		this.shipId = shipId;
		this.pos = pos == null ? Vec3.ZERO : pos;
		this.suggestedTarget = suggestedTarget;
		this.rackSlots = rackSlots;
		this.ordinanceSlots = ordinanceSlots;
		this.policy = policy == null ? DsEngagePolicy.fromDifficulty(2) : policy;
		this.ammo = ammo;
		this.inbound = inbound;
		this.rangeToTarget = Double.isFinite(rangeToTarget) ? rangeToTarget : 0.0;
		this.speed = Double.isFinite(speed) ? speed : 0.0;
		this.noseDot = Double.isFinite(noseDot) ? noseDot : 0.0;
		this.closing = closing;
		this.rounds = Math.max(0, rounds);
		this.altAbove = altAbove;
		this.aimX = aimX;
		this.aimZ = aimZ;
		this.radarRange = Double.isFinite(radarRange) && radarRange > 0.0 ? radarRange : 400.0;
		this.detectPct = Double.isFinite(detectPct) ? Math.max(0.0, Math.min(100.0, detectPct)) : 0.0;
		this.gameTime = gameTime;
		this.wepClass = wepClass < 0 || wepClass > 2 ? 0 : wepClass;
		this.fcLock = fcLock;
		this.missileX = missileX;
		this.missileZ = missileZ;
		this.agl = agl;
	}

	/** 轰炸机距敌：水平 XZ。没有瞄准点时退回传入的 rangeToTarget。 */
	public double rangeHoriz() {
		if (suggestedTarget == 0L) {
			return 0.0;
		}
		if (Double.isFinite(aimX) && Double.isFinite(aimZ)) {
			return Math.hypot(pos.x - aimX, pos.z - aimZ);
		}
		return rangeToTarget;
	}
}
