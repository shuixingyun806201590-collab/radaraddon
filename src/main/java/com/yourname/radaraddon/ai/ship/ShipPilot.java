package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.TacV;
import com.yourname.radaraddon.compat.taov.TaovHelmBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * One warship flown by the ship AI (SH-1). Every tick: its own state from the hull (position, velocity, heading from the ai_helm facing,
 * yaw rate), the targets (ShipSense every SCAN_EVERY ticks, followed every tick), the tactics (ShipPlanner), the steering and the weapons.
 * <ul>
 * <li>Steering: a route goal is sailed straight at for now (SH-NAV's route planning replaces this), slowing in to it; a formation slot is
 * held at the lead's course and speed once within SLOT_HOLD m. What comes out goes through the shoal guard (ShipShoal, every GUARD_EVERY
 * ticks) and ShipHelmControl to the helm (TaovHelmBridge, owner SHIP).</li>
 * <li>Pivot sign: from the helm's pivot axis in the world (up = front x left: a positive pivot turns positively about it, so heading
 * rises when the axis points up), then checked on the water: SIGN_SAMPLES turning ticks mostly against the command flip it (logged).</li>
 * <li>A hull whose helm cannot be written for DEAD_TICKS (shot off, TAOV gone) is let go ({@link #dead}).</li>
 * </ul>
 * Server thread. Top-level class.
 */
public final class ShipPilot {
	static final long SCAN_EVERY = 10, GUARD_EVERY = 5, PROBE_EVERY = 200;
	static final int DEAD_TICKS = 40, SIGN_SAMPLES = 60, SIGN_FLIP = 30, LOG_KEEP = 12;
	/** Within this of its slot a wingman takes the lead's course and speed; it gains SLOT_GAIN m/s per metre short of the slot. */
	static final double SCAN_REACH = 8000, SLOT_HOLD = 80, SLOT_GAIN = 0.02, ARRIVE = 12, MIN_ROUTE_SPEED = 2;

	public final long sid;
	public final ShipLoadout loadout;
	final ShipMemory mem = new ShipMemory();
	final ShipPicture pic = new ShipPicture();
	public ShipCommand cmd;
	/** Campaign side: home (the stronghold), hit points left (0..1), recalled, the unit's contact (CampaignSource of its shells). */
	Vec3 home;
	double hp = 1;
	boolean recall;
	final long source;
	ShipTarget target, air;
	int asm, sam;
	/** Fleet (ShipDriver.fleets): the lead this hull follows (null = it leads or sails alone) and its slot number. */
	ShipPilot lead;
	int slotIndex;
	/** Own state of the last tick. */
	Vec3 pos;
	double heading = Double.NaN, speed, yawRate;
	double[] frontLocal, upLocal;
	int pivotSign = 1;
	private boolean signFlipped;
	private int signScore, signSamples;
	private long probedAt = Long.MIN_VALUE;
	double[] guard;
	private long guardAt = Long.MIN_VALUE;
	public double thrust, pivot;
	public String steer = "", gunWhy = "";
	int refusals;
	public boolean dead;
	private final ArrayDeque<String> log = new ArrayDeque<>();

	ShipPilot(long sid, ShipLoadout loadout, Vec3 home, long source) {
		this.sid = sid;
		this.loadout = loadout;
		this.home = home;
		this.source = source;
		this.asm = loadout.asmRounds;
		this.sam = loadout.samRounds;
	}

	void tick(ServerLevel l, Object ship) {
		long now = l.getGameTime();
		Vec3 p = VsPhysics.worldPos(ship);
		if (p == null) return;
		Vec3 v = VsPhysics.pointVelocity(ship, p);
		if (v == null) v = Vec3.ZERO;
		if (frontLocal == null || now - probedAt >= PROBE_EVERY) {
			double[] probe = TaovHelmBridge.probe(l, ship);
			probedAt = now;
			if (probe == null) {
				if (++refusals >= DEAD_TICKS) dead = true;
				return;
			}
			frontLocal = new double[]{probe[0], probe[1], probe[2]};
			upLocal = Double.isNaN(probe[3]) ? null : new double[]{probe[3], probe[4], probe[5]};
		}
		Vec3 fwd = VS2ReflectionHelper.transformDirectionToWorld(ship, new Vec3(frontLocal[0], frontLocal[1], frontLocal[2]));
		if (fwd == null || fwd.x * fwd.x + fwd.z * fwd.z < 1.0e-6) return;
		if (!signFlipped && upLocal != null) {
			Vec3 up = VS2ReflectionHelper.transformDirectionToWorld(ship, new Vec3(upLocal[0], upLocal[1], upLocal[2]));
			if (up != null && Math.abs(up.y) > 0.5) pivotSign = up.y > 0 ? 1 : -1;
		}
		double h = Math.atan2(fwd.x, fwd.z);
		double rate = Double.isNaN(heading) ? 0 : ShipPlanner.wrap(h - heading) * 20;
		yawRate += (rate - yawRate) * 0.3;
		heading = h;
		pos = p;
		Vec3 flatFwd = new Vec3(fwd.x, 0, fwd.z).normalize();
		speed = v.dot(flatFwd);

		if (now % SCAN_EVERY == sid % SCAN_EVERY) {
			ShipTarget t = ShipSense.surface(l, sid, p, SCAN_REACH);
			if (t == null && lead != null && lead.target != null) t = ShipSense.now(l, sid, lead.target, p);
			if (t != null && (target == null || t.shipId != target.shipId || t.player != target.player)) note(now, "目标 " + t.label() + " " + Math.round(t.dist) + " m");
			target = t;
			air = ShipSense.air(l, sid, p, loadout.samMax);
		} else {
			target = ShipSense.now(l, sid, target, p);
			air = ShipSense.now(l, sid, air, p);
		}

		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		double radius = yard == null ? 20 : Math.max(yard.getXsize(), yard.getZsize()) / 2;
		fill(now, radius);
		ShipMode was = mem.mode;
		cmd = ShipPlanner.plan(pic, mem, loadout);
		if (cmd.mode != was) note(now, cmd.mode.label + "：" + cmd.why);

		double[] want = want();
		if (guard == null || now - guardAt >= GUARD_EVERY) {
			guard = ShipShoal.filter(l, p, radius, want[0], want[1]);
			guardAt = now;
			steer = guard[3] > 0 ? "前方浅水/陆地，倒车" : guard[2] != 0 ? "避浅水，偏 " + Math.round(Math.toDegrees(guard[2])) + "°" : "";
		}
		double gh = want[0] + guard[2], gs = guard[3] > 0 ? guard[1] : Math.min(want[1], Math.max(guard[1], want[1] * 0.4));
		double[] helm = ShipHelmControl.command(heading, speed, gh, gs, loadout.maxPivot);
		thrust = helm[0];
		pivot = helm[1] * pivotSign;
		calibrate(now, helm[1]);
		if (!TaovHelmBridge.drive(l, ship, TaovPilotOwner.SHIP, thrust, pivot)) {
			if (++refusals >= DEAD_TICKS) dead = true;
			return;
		}
		refusals = 0;
		fire(l, ship, now, v);
	}

	/** The ShipPicture of this tick (seconds, the ShipPlanner frame). */
	private void fill(long now, double radius) {
		pic.t = now / 20.0;
		pic.pos = tv(pos);
		pic.heading = heading;
		pic.speed = speed;
		pic.yawRate = yawRate;
		pic.hp = hp;
		pic.radius = radius;
		pic.home = tv(home);
		pic.recall = recall;
		pic.hasTarget = target != null;
		pic.tpos = target == null ? TacV.ZERO : tv(target.pos);
		pic.tvel = target == null ? TacV.ZERO : tv(target.vel);
		pic.targetShip = target != null && target.shipId > 0;
		pic.hasAir = air != null;
		pic.apos = air == null ? TacV.ZERO : tv(air.pos);
		pic.asm = asm;
		pic.sam = sam;
		pic.wing = lead != null && lead.pos != null && !Double.isNaN(lead.heading);
		pic.slot = pic.wing ? ShipFleet.slot(tv(lead.pos), lead.heading, slotIndex) : TacV.ZERO;
	}

	/** {heading, speed} the command wants before the shoal guard. */
	private double[] want() {
		if (!cmd.route) return new double[]{cmd.heading, cmd.speed};
		double dist = cmd.goal.sub(pic.pos).flat().len();
		if (cmd.mode == ShipMode.FORM && lead != null) {
			double ahead = cmd.goal.sub(pic.pos).flat().dot(new TacV(Math.sin(lead.heading), 0, Math.cos(lead.heading)));
			if (dist < SLOT_HOLD) return new double[]{lead.heading, clamp(lead.speed + ahead * SLOT_GAIN * 5, 0, loadout.maxSpeed)};
			return new double[]{cmd.heading, clamp(lead.speed + dist * SLOT_GAIN + 1, MIN_ROUTE_SPEED, loadout.maxSpeed)};
		}
		return new double[]{cmd.heading, Math.min(cmd.speed, MIN_ROUTE_SPEED + dist / ARRIVE)};
	}

	private void fire(ServerLevel l, Object ship, long now, Vec3 v) {
		AABB hull = VsPhysics.worldBounds(ship);
		if (hull == null) return;
		if (cmd.fireGun && target != null) {
			String no = ShipWeapons.gun(l, hull, v, target, loadout, source, loadout.gunSalvo);
			gunWhy = no == null ? "开炮 " + Math.round(target.dist) + " m" : no;
		}
		BlockPos rack = rack(ship);
		if (cmd.asm > 0 && target != null && target.shipId > 0) {
			int n = ShipWeapons.missiles(l, hull, rack, sid, target.shipId, loadout.asmRound, cmd.asm);
			asm -= n;
			if (n > 0) note(now, "反舰导弹 ×" + n + " → " + target.label() + "（剩 " + asm + "）");
		}
		if (cmd.fireSam && air != null) {
			int n = ShipWeapons.missiles(l, hull, rack, sid, air.shipId, loadout.samRound, 1);
			sam -= n;
			if (n > 0) note(now, "防空导弹 → " + air.label() + "（剩 " + sam + "）");
		}
	}

	/**
	 * The pivot sign checked on the water: while turning at speed, does the heading go the way the command asks? SIGN_SAMPLES samples mostly
	 * the wrong way (score under -SIGN_FLIP) flip it once.
	 */
	private void calibrate(long now, double wanted) {
		if (signFlipped || Math.abs(wanted) < 0.05 || speed < 3 || Math.abs(yawRate) < 0.005) return;
		signScore += Math.signum(yawRate) == Math.signum(wanted) ? 1 : -1;
		if (++signSamples < SIGN_SAMPLES) return;
		if (signScore < -SIGN_FLIP) {
			pivotSign = -pivotSign;
			signFlipped = true;
			note(now, "实测舵向相反，pivot 取反");
			com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Ship AI: ship {} turns against its pivot, sign flipped", sid);
		}
		signScore = 0;
		signSamples = 0;
	}

	void release(ServerLevel l, Object ship, String why) {
		if (ship != null) TaovHelmBridge.release(l, ship, TaovPilotOwner.SHIP);
		note(l.getGameTime(), "交还：" + why);
	}

	void note(long now, String s) {
		log.addLast(Math.round(now / 20.0) + " s " + s);
		while (log.size() > LOG_KEEP) log.removeFirst();
	}

	public List<String> recent() {
		return new ArrayList<>(log);
	}

	public boolean hasTarget() {
		return target != null || air != null;
	}

	/** One line for /radar_ai ship show. */
	public String describe() {
		StringBuilder b = new StringBuilder();
		b.append("模式 ").append(cmd == null ? "-" : cmd.mode.label).append("（").append(cmd == null ? "" : cmd.why).append("）");
		b.append("，航速 ").append(Math.round(speed)).append(" m/s，航向 ").append(Double.isNaN(heading) ? "?" : Math.round(Math.toDegrees(heading))).append("°");
		b.append("，血量 ").append(Math.round(hp * 100)).append("%");
		b.append("，目标 ").append(target == null ? "无" : target.label() + " " + Math.round(target.dist) + " m");
		b.append("，空中 ").append(air == null ? "无" : air.label() + " " + Math.round(air.dist) + " m");
		b.append("，反舰 ").append(asm).append("/").append(loadout.asmRounds).append("，防空 ").append(sam).append("/").append(loadout.samRounds);
		b.append("，舰队 ").append(lead == null ? "旗舰/单舰" : "随舰#" + slotIndex + "（旗舰 " + lead.sid + "）");
		b.append("，thrust ").append(String.format("%.1f", thrust)).append(" pivot ").append(String.format("%.3f", pivot)).append("（符号 ").append(pivotSign).append("）");
		if (!steer.isEmpty()) b.append("，").append(steer);
		if (!gunWhy.isEmpty()) b.append("，主炮：").append(gunWhy);
		return b.toString();
	}

	static TacV tv(Vec3 v) {
		return v == null ? TacV.ZERO : new TacV(v.x, v.y, v.z);
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	static BlockPos rack(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		return box == null ? null : BlockPos.containing(box.getCenter());
	}
}
