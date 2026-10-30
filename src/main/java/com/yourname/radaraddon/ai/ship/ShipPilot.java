package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.ship.core.ShipCoreBlockEntity;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.ai.ship.nav.ShipNavCommand;
import com.yourname.radaraddon.ai.ship.nav.ShipNavContact;
import com.yourname.radaraddon.ai.ship.nav.ShipNavFormation;
import com.yourname.radaraddon.ai.ship.nav.ShipNavMap;
import com.yourname.radaraddon.ai.ship.nav.ShipNavSlot;
import com.yourname.radaraddon.ai.ship.nav.ShipNavState;
import com.yourname.radaraddon.ai.tac.TacV;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One warship flown by the ship AI (SH-1). Every tick: its own state from the hull (position, velocity, heading from the ai_helm facing,
 * yaw rate), the targets (ShipSense every SCAN_EVERY ticks, followed every tick), the tactics (ShipPlanner), the steering and the weapons.
 * <ul>
 * <li>Steering: ShipNavDrive (SH-NAV: A* routes round land and shoals, the follower and the guard's rules for land and other ships, the
 * fleet's formation along the flagship's route, folding to a column in narrow water) straight to the helm (ShipHelm: the hull's
 * ship_ai_core, else TAOV's ai_helm). A wingman without the flagship's formation (the flagship fighting or not on a route) holds the
 * ShipFleet wedge slot at the flagship's course and speed.</li>
 * <li>Pivot sign: the helm turns about the ship's +Y (AIHelmForceInducer), so heading rises with the pivot while that axis points up in
 * the world; then checked on the water: SIGN_SAMPLES turning ticks mostly against the command flip it (logged).</li>
 * <li>A hull whose helm cannot be written for DEAD_TICKS (shot off, TAOV gone) is let go ({@link #dead}).</li>
 * <li>SH-3, a hull with a player-placed core ({@link #owner} set): the owner's order, rules of engagement, radius, centre and GOTO point
 * are read from the core every tick; targets by the owner's IFF rule (ShipOwnerPolicy); the guns are the hull's real CBC cannons
 * (ShipGuns), the missiles virtual as SH-1 (rounds come back slowly, ASM_REGEN / SAM_REGEN); FOLLOW keeps a slot behind the owner's
 * hull (ShipDriver.escorts). A core switched off or removed hands the hull back ({@link #coreGone}).</li>
 * </ul>
 * Server thread. Top-level class.
 */
public final class ShipPilot {
	static final long SCAN_EVERY = 10, PROBE_EVERY = 200, ASM_REGEN = 2400, SAM_REGEN = 400;
	static final int DEAD_TICKS = 40, SIGN_SAMPLES = 60, SIGN_FLIP = 30, LOG_KEEP = 12;
	static final double SCAN_REACH = 8000;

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
	/** Whose targets: the campaign's rule, or the owner's IFF rule (SH-3). */
	public final ShipTargetPolicy policy;
	/** SH-3: the player whose core this is (null for the campaign's hulls). */
	public final UUID owner;
	final ShipGuns guns = new ShipGuns();
	ShipTarget target, air;
	int asm, sam;
	private long asmAt, samAt;
	/** Fleet (ShipDriver.fleets): the lead this hull follows (null = it leads or sails alone) and its slot number. */
	ShipPilot lead;
	int slotIndex, followers;
	/** SH-3 FOLLOW: a lead that is not a pilot (the owner's own hull, or the owner on foot), refreshed by ShipDriver every tick. */
	boolean extLead;
	Vec3 leadPos;
	double leadHeading, leadSpeed;
	/** As flagship: its wingmen in slot order; every member: the fleet's ship ids (the guard's smaller member margins). */
	final List<ShipPilot> wings = new ArrayList<>();
	List<Long> fleet;
	/** SH-NAV navigation of this hull (made on the first tick, when the hull's size is known). */
	ShipNavDrive nav;
	private final ShipNavState state = new ShipNavState();
	private final ShipNavSlot freeSlot = new ShipNavSlot();
	/** Own state of the last tick. */
	Vec3 pos;
	double heading = Double.NaN, speed, yawRate;
	double[] frontLocal;
	int pivotSign = 1;
	private boolean signFlipped;
	private int signScore, signSamples;
	private long probedAt = Long.MIN_VALUE;
	public double thrust, pivot;
	public String steer = "", gunWhy = "";
	int refusals;
	public boolean dead;
	/** SH-3: the core is switched off or no longer on the hull: hand it back (may be taken again when a core is back). */
	public boolean coreGone;
	/** SH-4 buoyancy: the hull's measured draft this tick, the wanted draft, and whether TAOV's own buoyancy is on the hull (probed every PROBE_EVERY). */
	private double submersion = Double.NaN, draft = ShipBuoyancyLaw.DRAFT_DEFAULT;
	private boolean taovBuoyant;
	private long buoyProbedAt = -1;
	double buoyFactor;
	private final ArrayDeque<String> log = new ArrayDeque<>();

	ShipPilot(long sid, ShipLoadout loadout, Vec3 home, long source, ShipTargetPolicy policy, UUID owner) {
		this.sid = sid;
		this.loadout = loadout;
		this.home = home;
		this.source = source;
		this.policy = policy;
		this.owner = owner;
		this.asm = loadout.asmRounds;
		this.sam = loadout.samRounds;
	}

	void tick(ServerLevel l, Object ship) {
		long now = l.getGameTime();
		Vec3 p = VsPhysics.worldPos(ship);
		if (p == null) return;
		Vec3 v = VsPhysics.pointVelocity(ship, p);
		if (v == null) v = Vec3.ZERO;
		if (owner != null && !settings(l, p)) {
			coreGone = true;
			return;
		}
		if (frontLocal == null || now - probedAt >= PROBE_EVERY) {
			double[] bow = ShipHelm.bow(l, ship, sid);
			probedAt = now;
			if (bow == null) {
				frontLocal = null;
				if (++refusals >= DEAD_TICKS) dead = true;
				return;
			}
			frontLocal = bow;
		}
		Vec3 fwd = VS2ReflectionHelper.transformDirectionToWorld(ship, new Vec3(frontLocal[0], frontLocal[1], frontLocal[2]));
		if (fwd == null || fwd.x * fwd.x + fwd.z * fwd.z < 1.0e-6) return;
		if (!signFlipped) {
			Vec3 up = VS2ReflectionHelper.transformDirectionToWorld(ship, new Vec3(0, 1, 0));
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
			if (owner != null) ShipAttackLog.scan(l, sid, VsPhysics.worldBounds(ship), now);
			ShipTarget t = null;
			long attacker = owner == null ? 0 : ShipAttackLog.attackerOf(sid, now);
			if (attacker > 0) t = ShipSense.hull(l, sid, attacker, p, SCAN_REACH, policy);
			if (t == null) t = ShipSense.surface(l, sid, p, SCAN_REACH, policy);
			if (t == null && lead != null && lead.target != null) t = ShipSense.now(l, sid, lead.target, p, policy);
			if (t != null && (target == null || t.shipId != target.shipId || t.player != target.player)) note(now, "目标 " + t.label() + " " + Math.round(t.dist) + " m");
			target = t;
			air = ShipSense.air(l, sid, p, loadout.samMax, policy);
		} else {
			target = ShipSense.now(l, sid, target, p, policy);
			air = ShipSense.now(l, sid, air, p, policy);
		}
		if (owner != null) regen(now);

		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		double radius = yard == null ? 20 : Math.max(yard.getXsize(), yard.getZsize()) / 2;
		if (nav == null) nav = new ShipNavDrive(ShipNavDrive.hull(loadout, radius));
		nav.hull.radius = radius;
		ShipNavSlot slot = slot();
		fill(l, now, radius, slot);
		ShipMode was = mem.mode;
		cmd = ShipPlanner.plan(pic, mem, loadout);
		if (cmd.mode != was) note(now, cmd.mode.label + "：" + cmd.why);

		ShipNavMap map = ShipNav.map(l);
		List<ShipNavContact> contacts = ShipNav.contacts(l, sid, p.x, p.z, fleet);
		state.set(p.x, p.z, heading, speed, yawRate);
		ShipNavFormation form = nav.formation;
		double cap = form != null && !wings.isEmpty() ? form.suggestedSpeed : Double.POSITIVE_INFINITY;
		ShipNavCommand nc = nav.drive(cmd, state, contacts, map, ShipNav.BUDGET, slot, cap);
		steer = nav.why;
		thrust = nc.thrust;
		pivot = nc.pivot * pivotSign;
		calibrate(now, nc.pivot);
		if (!wings.isEmpty()) leadFleet(map);
		else nav.formation = null;
		if (!ShipHelm.drive(l, ship, sid, frontLocal, thrust, pivot, loadout)) {
			if (++refusals >= DEAD_TICKS) dead = true;
			return;
		}
		refusals = 0;
		buoyancy(l, ship, now);
		fire(l, ship, now, v);
	}

	/**
	 * SH-4: keep a hull with a core afloat at the wanted draft (ShipHelm.buoyancy, then VsHelmInducer with ShipBuoyancyLaw): the draft is measured
	 * from the hull's world box against the sea level; a hull that carries TAOV's own buoyancy (floaters / ai_manager, probed every
	 * PROBE_EVERY ticks), or TAOV's own helm (which rights the hull itself), keeps them: the core applies nothing twice.
	 */
	private void buoyancy(ServerLevel l, Object ship, long now) {
		AABB box = VsPhysics.worldBounds(ship);
		if (box == null) return;
		submersion = ShipBuoyancyLaw.submersion(box.minY, box.maxY, l.getSeaLevel());
		if (buoyProbedAt < 0 || now - buoyProbedAt >= PROBE_EVERY) {
			buoyProbedAt = now;
			taovBuoyant = com.yourname.radaraddon.compat.taov.TaovBuoyancyProbe.taovBuoyant(ship) || ShipHelm.taovHelm(l, ship);
		}
		ShipHelm.buoyancy(l, ship, sid, submersion, draft, taovBuoyant);
		buoyFactor = ShipHelm.buoyantFactor(ship);
	}

	/**
	 * SH-3: the owner's settings from the core this tick (order, rules of engagement, radius, centre, GOTO point, the engage-unset
	 * switch); the centre is set to where the hull is the first time. False when the core is gone or switched off.
	 */
	private boolean settings(ServerLevel l, Vec3 p) {
		ShipCoreBlockEntity core = ShipCores.entity(l, sid);
		if (core == null || !core.on()) return false;
		if (!core.centreSet()) core.setCentre((int) Math.floor(p.x), (int) Math.floor(p.z));
		home = new Vec3(core.centreX() + 0.5, p.y, core.centreZ() + 0.5);
		pic.order = core.order();
		pic.patrolRadius = core.radius();
		draft = core.draft() / 100.0;
		pic.goal = core.goalSet() ? new TacV(core.goalX() + 0.5, p.y, core.goalZ() + 0.5) : tv(p);
		if (policy instanceof ShipOwnerPolicy op) {
			op.roe = core.roe();
			op.engageUnset = core.engageUnset();
		}
		return true;
	}

	/** SH-3: the virtual missiles come back slowly (one anti-ship round every ASM_REGEN ticks, one surface-to-air every SAM_REGEN). */
	private void regen(long now) {
		if (asmAt == 0) asmAt = now;
		if (samAt == 0) samAt = now;
		if (asm < loadout.asmRounds && now - asmAt >= ASM_REGEN) {
			asm++;
			asmAt = now;
		} else if (asm >= loadout.asmRounds) asmAt = now;
		if (sam < loadout.samRounds && now - samAt >= SAM_REGEN) {
			sam++;
			samAt = now;
		} else if (sam >= loadout.samRounds) samAt = now;
	}

	/**
	 * A wingman's station: the flagship's formation slot when it keeps one (sailing a route), else the ShipFleet wedge slot at the
	 * flagship's course and speed (or, SH-3 FOLLOW, behind the owner's hull); null for a flagship or a lone hull.
	 */
	private ShipNavSlot slot() {
		if (lead != null && lead.pos != null && !Double.isNaN(lead.heading)) {
			ShipNavFormation f = lead.nav == null ? null : lead.nav.formation;
			if (f != null && slotIndex >= 1 && slotIndex <= f.count) return f.slot(slotIndex);
			return wedge(tv(lead.pos), lead.heading, Math.max(0, lead.speed));
		}
		if (extLead && leadPos != null && !Double.isNaN(leadHeading)) return wedge(tv(leadPos), leadHeading, Math.max(0, leadSpeed));
		return null;
	}

	private ShipNavSlot wedge(TacV at, double h, double v) {
		TacV s = ShipFleet.slot(at, h, slotIndex);
		freeSlot.index = slotIndex;
		freeSlot.x = s.x;
		freeSlot.z = s.z;
		freeSlot.heading = h;
		freeSlot.speed = v;
		return freeSlot;
	}

	/** As flagship on a route: the escorts' stations along it (ShipNavFormation), from their positions this tick. */
	private void leadFleet(ShipNavMap map) {
		int n = Math.min(5, wings.size());
		double[] xs = new double[n], zs = new double[n];
		double er = 0;
		for (int i = 0; i < n; i++) {
			ShipPilot w = wings.get(i);
			xs[i] = w.pos == null ? pos.x : w.pos.x;
			zs[i] = w.pos == null ? pos.z : w.pos.z;
			er = Math.max(er, w.nav == null ? 20 : w.nav.hull.radius);
		}
		nav.lead(n, er, speed, xs, zs, map, ShipNav.BUDGET);
	}

	/** The ShipPicture of this tick (seconds, the ShipPlanner frame). */
	private void fill(ServerLevel l, long now, double radius, ShipNavSlot slot) {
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
		pic.followers = followers;
		pic.wing = slot != null;
		pic.slot = slot == null ? TacV.ZERO : new TacV(slot.x, pos.y, slot.z);
		pic.mayFire = policy.mayFire(l, sid);
		if (owner == null) {
			pic.order = ShipOrder.PATROL;
			pic.patrolRadius = 0;
		}
	}

	private void fire(ServerLevel l, Object ship, long now, Vec3 v) {
		AABB hull = VsPhysics.worldBounds(ship);
		if (hull == null) return;
		// real guns first (SH-3): every CBC cannon on the hull; the campaign's virtual gun only for a campaign hull without any
		guns.tick(l, ship, sid, target, v, now, policy, pic.mayFire);
		if (guns.total > 0) gunWhy = guns.why;
		else if (owner == null && cmd.fireGun && target != null) {
			String no = ShipWeapons.gun(l, hull, v, target, loadout, source, loadout.gunSalvo);
			gunWhy = no == null ? "开炮 " + Math.round(target.dist) + " m" : no;
		} else if (owner != null) gunWhy = "船上没有火炮";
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
		if (ship != null) ShipHelm.release(l, ship);
		guns.release();
		ShipAttackLog.forget(sid);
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

	public ShipGuns guns() {
		return guns;
	}

	public double heading() {
		return heading;
	}

	/** SH-4: the hull's measured draft (0..1; NaN before the first tick). */
	public double submersion() {
		return submersion;
	}

	/** SH-4: the buoyancy factor the core's inducer has settled on (1 = the hull's own displacement; 0 without an inducer). */
	public double buoyantFactor() {
		return buoyFactor;
	}

	public boolean taovBuoyant() {
		return taovBuoyant;
	}

	public double speed() {
		return speed;
	}

	public int asm() {
		return asm;
	}

	public int sam() {
		return sam;
	}

	/** SH-3: the order the hull sails under this tick (the campaign's hulls: PATROL). */
	public ShipOrder order() {
		return pic.order;
	}

	/** The rules of engagement let the hull fire this tick. */
	public boolean mayFire() {
		return pic.mayFire;
	}

	/** For the core's screen: 0 none, 1 a hull, 2 a player on foot (ShipCoreData.T_*). */
	public int targetKind() {
		return target == null ? 0 : target.shipId > 0 ? 1 : 2;
	}

	public double targetDist() {
		return target == null ? 0 : target.dist;
	}

	public double airDist() {
		return air == null ? 0 : air.dist;
	}

	/** One line for /radar_ai ship show. */
	public String describe() {
		StringBuilder b = new StringBuilder();
		if (owner != null) b.append("主人 ").append(owner).append("，命令 ").append(pic.order.label).append("，交战 ")
				.append(policy instanceof ShipOwnerPolicy op ? op.roe.label : "-").append(pic.mayFire ? "" : "（现在不许开火）").append("，");
		b.append("模式 ").append(cmd == null ? "-" : cmd.mode.label).append("（").append(cmd == null ? "" : cmd.why).append("）");
		b.append("，航速 ").append(Math.round(speed)).append(" m/s，航向 ").append(Double.isNaN(heading) ? "?" : Math.round(Math.toDegrees(heading))).append("°");
		b.append("，血量 ").append(Math.round(hp * 100)).append("%");
		b.append("，目标 ").append(target == null ? "无" : target.label() + " " + Math.round(target.dist) + " m");
		b.append("，空中 ").append(air == null ? "无" : air.label() + " " + Math.round(air.dist) + " m");
		b.append("，反舰 ").append(asm).append("/").append(loadout.asmRounds).append("，防空 ").append(sam).append("/").append(loadout.samRounds);
		b.append("，舰队 ").append(lead != null ? "随舰#" + slotIndex + "（旗舰 " + lead.sid + "）" : extLead ? "护航#" + slotIndex + "（主人）" : "旗舰/单舰");
		b.append("，thrust ").append(String.format("%.1f", thrust)).append(" pivot ").append(String.format("%.3f", pivot)).append("（符号 ").append(pivotSign).append("）");
		if (!Double.isNaN(submersion)) b.append("，吃水 ").append(Math.round(submersion * 100)).append("%/目标 ").append(Math.round(draft * 100)).append("%，浮力系数 ")
				.append(String.format("%.2f", buoyFactor)).append(taovBuoyant ? "（TAOV 浮力，核心只扶正）" : "");
		if (!steer.isEmpty()) b.append("，").append(steer);
		if (!gunWhy.isEmpty()) b.append("，主炮：").append(gunWhy);
		if (guns.total > 0) b.append("，火炮 ").append(guns.describe());
		return b.toString();
	}

	static TacV tv(Vec3 v) {
		return v == null ? TacV.ZERO : new TacV(v.x, v.y, v.z);
	}

	static BlockPos rack(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		return box == null ? null : BlockPos.containing(box.getCenter());
	}
}
