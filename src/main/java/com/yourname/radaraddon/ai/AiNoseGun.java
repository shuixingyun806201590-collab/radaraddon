package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.deadlystrike.DsNoxesSpar;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.cannon.AiCannonBridge;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.ai.tac.GaBallistics;
import com.yourname.radaraddon.ai.tac.TacV;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnLease;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
/**
 * 机头固定机炮：炮弹沿当前机头飞，不跟踪。
 * 一次攻击最长点射 3 秒，打满再冷却 5 秒；过靶/拉开后剩余点射作废，下一趟重新给满 3 秒。
 * 顶层类，勿写内部 record。
 */
public final class AiNoseGun {

	public static final float MUZZLE = 34.0f;
	/** 格/秒；`MUZZLE` 是格/tick。 */
	public static final double MUZZLE_MPS = MUZZLE * 20.0;
	/** 0.5 × 0.003 格/tick² × 20²。 */
	public static final double DROP_K = 0.6;
	public static final double TOF_MAX = 1.0;
	/** 对空开火线：180 再提前约 1 秒接近（~70 格/秒）。450 只拉机头。 */
	public static final double FIRE_HORIZ = 250.0;
	/** 对空机头锥约 8°。4° 会拖到贴脸，16° 横切打空。 */
	public static final double AIR_DOT = 0.99;
	public static final int BURST_TICKS = 60;
	public static final int COOL_TICKS = 100;
	private static final int IDLE_FLUSH = 10;
	/** 约 16°：机头没拉到提前点就不打，避免 78° 锥里把点射打空再冷却。 */
	public static final double MIN_DOT = 0.96;
	private final AircraftCannonProfile profile;
	private int burstLeft, coolLeft, idleTicks;

	public AiNoseGun() { this(AircraftCannonProfile.TWIN); }

	public AiNoseGun(AircraftCannonProfile profile) {
		if (profile != AircraftCannonProfile.TWIN && profile != AircraftCannonProfile.ROTARY_20)
			throw new IllegalArgumentException("Unsupported aircraft gun");
		this.profile = profile;
	}

	/** Compatibility for pilots that used to switch between mounts and a virtual gun. */
	public void virtual(boolean on) {
		// The nose gun is always virtual. Only external stores still switch modes.
	}

	/**
	 * Ground-attack strafe (GA-1, ai/tac/GaPilot; user 10-25 "做成连续的扫射"): no BURST_TICKS cap, no COOL_TICKS pause and the rate is
	 * kept for as long as the pilot holds the trigger. Other pilots use timed bursts.
	 */
	private boolean continuous;

	public void continuous(boolean on) {
		continuous = on;
		if (on) coolLeft = 0;
	}

	/**
	 * JH-1 (ground-attack AI, GaPilot): the direction the rounds leave along, the ballistic solution to its strike point that GaWeapons.gunLay
	 * keeps within the gun cone of the nose. Null means straight ahead.
	 */
	private Vec3 lay;

	public void lay(Vec3 dir) {
		lay = !finite(dir) || dir.lengthSqr() < 1.0e-8 ? null : dir.normalize();
	}

	public boolean bursting() {
		return burstLeft > 0;
	}

	public boolean cooling() {
		return coolLeft > 0;
	}

	/** 炮弹不继承本机速度：瞄准点 = 目标 + 目标速度(m/s)×飞行秒 + 重力抬高。 */
	public static Vec3 intercept(Vec3 own, Vec3 tgt, Vec3 tgtVelMps) {
		if (own == null || tgt == null) {
			return tgt;
		}
		Vec3 tv = tgtVelMps == null ? Vec3.ZERO : tgtVelMps;
		double t = own.distanceTo(tgt) / MUZZLE_MPS;
		if (t > TOF_MAX) {
			t = TOF_MAX;
		}
		Vec3 aim = tgt;
		for (int i = 0; i < 3; i++) {
			aim = new Vec3(
					tgt.x + tv.x * t,
					tgt.y + tv.y * t + DROP_K * t * t,
					tgt.z + tv.z * t);
			t = own.distanceTo(aim) / MUZZLE_MPS;
			if (t > TOF_MAX) {
				t = TOF_MAX;
			}
		}
		return aim;
	}

	public static double fireDot(double range) {
		if (range < 60.0) {
			return 0.80;
		}
		if (range < 120.0) {
			return 0.88;
		}
		return 0.94;
	}

	/** Unclamped prediction used by the firing gate, not the steering preview. */
	public static Vec3 firingAim(Vec3 own, Vec3 target, Vec3 velocity) {
		if (!finite(own) || !finite(target) || !finite(velocity)) return null;
		double seconds = own.distanceTo(target) / MUZZLE_MPS;
		Vec3 aim = target;
		for (int i = 0; i < 3; i++) {
			aim = target.add(velocity.scale(seconds)).add(0, DROP_K * seconds * seconds, 0);
			seconds = own.distanceTo(aim) / MUZZLE_MPS;
		}
		return finite(aim) ? aim : null;
	}

	public boolean ammoAvailable(ServerLevel level, Object ship) {
		return true;
	}

	/** GUN-1: why the last fireLearned refused with the nose on target (null when it fired or the nose was off): the pilot logs it. */
	private String lastHold;

	public String lastHold() {
		return lastHold;
	}

	/** Shared by legacy and V2 pilots: derive real range, lead, alignment and weapon availability. */
	public int fireLearned(DsLearnLease lease, ServerLevel sl, Object ship, long myId,
			Vec3 target, Vec3 velocity, double minDot) {
		lastHold = null;
		if (sl == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return -1;
		if (!DsLearnPilot.owns(lease, sl, myId)) {
			lastHold = "learn lease not owned";
			return -1;
		}
		Vec3 own = VS2ReflectionHelper.getRawPositionInWorld(ship);
		if (own == null) own = VS2ReflectionHelper.getShipPos(ship);
		Vec3 aim = firingAim(own, target, velocity);
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) nose = VS2ReflectionHelper.getShipForward(ship);
		double need = minDot > 0.5 && minDot < 1.0 ? minDot : MIN_DOT;
		boolean aligned = aim != null && finite(nose) && nose.lengthSqr() > 1.0e-8
				&& aim.subtract(own).lengthSqr() > 1.0e-8
				&& nose.normalize().dot(aim.subtract(own).normalize()) >= need;
		double range = finite(own) && finite(target) ? own.distanceTo(target) : Double.NaN;
		double lead = aim == null ? Double.NaN : own.distanceTo(aim) / MUZZLE_MPS;
		boolean ammo = ammoAvailable(sl, ship);
		// B1 is a weapon gate; threat/closing maneuvers remain owned by the existing pilot.
		int spawned = DsLearnPilot.nose(lease, sl.getGameTime(), target == null, false, true, aligned,
				ammo, range, lead,
				() -> fireCounted(sl, ship, myId, aim.x, aim.y, aim.z, minDot));
		if (spawned < 0 && aligned) {
			lastHold = String.format(java.util.Locale.ROOT, "learn rule held (range %.0f m, lead %.2f s)", range, lead);
		}
		return spawned;
	}

	private static boolean finite(Vec3 v) {
		return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
	}

	public static double tofSec(Vec3 own, Vec3 aim) {
		if (own == null || aim == null) {
			return 0.0;
		}
		double t = own.distanceTo(aim) / MUZZLE_MPS;
		return t > TOF_MAX ? TOF_MAX : t;
	}

	/** 本 tick 没进机炮窗口：冷却继续走，点射剩余超过半秒空隙就作废。 */
	public void rest() {
		idleTicks++;
		if (coolLeft > 0) {
			coolLeft--;
		}
		if (idleTicks >= IDLE_FLUSH && burstLeft > 0) {
			burstLeft = 0;
		}
	}

	public void tick(ServerLevel sl, Object ship, long myId, double tx, double ty, double tz) {
		fireCounted(sl, ship, myId, tx, ty, tz, MIN_DOT);
	}

	public void tick(ServerLevel sl, Object ship, long myId, double tx, double ty, double tz, double minDot) {
		fireCounted(sl, ship, myId, tx, ty, tz, minDot);
	}

	/** @return rounds accepted by the flight manager */
	public int fireCounted(ServerLevel sl, Object ship, long myId, double tx, double ty, double tz, double minDot) {
        return fireCounted(sl,ship,myId,tx,ty,tz,minDot,Integer.MAX_VALUE);
    }

    public int fireCounted(ServerLevel sl, Object ship, long myId, double tx, double ty, double tz, double minDot, int remaining) {
		if (remaining <= 0 || sl == null || ship == null || myId == 0L
				|| !Double.isFinite(tx) || !Double.isFinite(ty) || !Double.isFinite(tz)) {
			return 0;
		}
		double need = minDot > 0.5 && minDot < 1.0 ? minDot : MIN_DOT;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return 0;
		}
		idleTicks = 0;
		if (coolLeft > 0) {
			coolLeft--;
			return 0;
		}
		Vec3 center = VS2ReflectionHelper.getRawPositionInWorld(ship);
		if (center == null) {
			center = VS2ReflectionHelper.getShipPos(ship);
		}
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (!finite(center) || !finite(nose) || nose.lengthSqr() < 1.0e-8) {
			return 0;
		}
		nose = nose.normalize();
		double fx = tx - center.x;
		double fy = ty - center.y;
		double fz = tz - center.z;
		double ahead = fx * nose.x + fy * nose.y + fz * nose.z;
		double nlen = Math.sqrt(fx * fx + fy * fy + fz * fz);
		double ndot = nlen < 1.0e-4 ? 0.0 : ahead / nlen;
		if (ahead <= 0.0 || ndot < need) return 0;
		Vec3 spawn = muzzle(ship, center, nose);
		Vec3 axis = lay == null ? nose : lay;
		if (!finite(axis) || allyOnLine(sl, myId, center, axis, nlen)) return 0;
		int spawned = AiCannonBridge.fire(sl, ship, myId, profile, spawn, axis, remaining);
		if (spawned > 0) {
			com.yourname.radaraddon.debug.AirCombatProbe.aircraftRounds(false, spawned);
			if (!continuous) {
				if (burstLeft <= 0) burstLeft = BURST_TICKS;
				if (--burstLeft == 0) coolLeft = COOL_TICKS;
			}
		}
		return spawned;
	}

	public static Vec3 muzzle(Object ship, Vec3 center, Vec3 nose) {
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		double half = 8.0;
		if (box != null) {
			half = Math.abs(nose.x) * box.getXsize() * 0.5
					+ Math.abs(nose.y) * box.getYsize() * 0.5
					+ Math.abs(nose.z) * box.getZsize() * 0.5;
			if (half < 4.0) {
				half = 4.0;
			}
		}
		Vec3 spawn = center.add(nose.scale(half + 2.5));
		if (box != null) {
			AABB own = box.inflate(1.0);
			for (int i = 0; i < 24 && own.contains(spawn); i++) {
				spawn = spawn.add(nose.scale(1.2));
			}
		}
		return spawn;
	}

	/** Steered nose stations. Target velocity is in world blocks per second. */
	public static int engage(ServerLevel level, Object ship, long id, AircraftCannonProfile profile,
			Vec3 center, Vec3 nose, Vec3 target, Vec3 velocity, double cone) {
		if (!finite(center) || !finite(nose) || !finite(target) || nose.lengthSqr() < 1e-8) return 0;
		nose = nose.normalize();
		Vec3 at = muzzle(ship, center, nose);
		int kind = profile == AircraftCannonProfile.ROTARY_20 ? GaBallistics.ROTARY : GaBallistics.GUN;
		TacV d = GaBallistics.solve(kind, vector(at), TacV.ZERO, vector(target),
				finite(velocity) ? vector(velocity) : TacV.ZERO, null);
		if (d == null) return 0;
		Vec3 axis = new Vec3(d.x, d.y, d.z);
		if (nose.dot(axis) < cone || allyOnLine(level, id, at, axis, at.distanceTo(target))) return 0;
		return AiCannonBridge.fire(level, ship, id, profile, at, axis, Integer.MAX_VALUE);
	}

	private static TacV vector(Vec3 v) { return new TacV(v.x, v.y, v.z); }

	private static boolean allyOnLine(ServerLevel sl, long myId, Vec3 from, Vec3 nose, double toTgt) {
		if (sl == null || from == null || nose == null || toTgt < 16.0) {
			return false;
		}
		for (VsShipCache.CachedShip c : VsShipCache.all(sl)) {
			if (c == null || c.id() == myId) {
				continue;
			}
			if (DsNoxesSpar.rivals(sl, myId, c.id())) {
				continue;
			}
			if (!(IffRegistry.isFriend(sl, myId, c.id()) || TaovAllyIff.isSameTeamOrAlly(sl, myId, c.id())
					|| com.yourname.radaraddon.campaign.CampaignBodies.airAllies(sl, myId, c.id()))) {
				continue;
			}
			Vec3 p = c.pos();
			if (p == null) {
				continue;
			}
			double dx = p.x - from.x;
			double dy = p.y - from.y;
			double dz = p.z - from.z;
			double along = dx * nose.x + dy * nose.y + dz * nose.z;
			if (along < 10.0 || along > toTgt - 6.0) {
				continue;
			}
			double side = Math.sqrt(Math.max(0.0, dx * dx + dy * dy + dz * dz - along * along));
			if (side < 16.0) {
				return true;
			}
		}
		return false;
	}
}
