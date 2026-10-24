package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.KinematicShipVelocity;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The stronghold's ace (user 10-25 "做一个王牌机，会做特别帅的机动和攻击，学习皇牌空战"): one named fighter comes in at the start of
 * the final wave, outside the slots, with twice a fighter's hit points and three times its bounty. Its normal flying stays with
 * the fighter AI; on top of it the ace flies scripted figures that TAOV's flight controller cannot (it fights any nose-up past the
 * flight path): a cobra or kulbit when chased from behind (the chaser overshoots; the nose comes down and the guns open), a
 * defensive barrel roll with flares when a missile is about to arrive, a split-S when pressed from above, guns on a head-on pass
 * and an immelmann back round after it. During a figure the hull is held static and posed each tick (AceManeuver), with vapour
 * at the wingtips; at the end it goes back to physics at the exit velocity. Top-level class, no lambdas in the tick path.
 */
public final class CampaignAce {
	private CampaignAce() {}

	/** The ace's blueprint; until its own blueprint ships, the gun-and-FOX2 fighter. Falls back like any fighter (CampaignBodies.materialize). */
	static final String BLUEPRINT = "default:noxes-FOX2";
	static final String CALLSIGN = "赤蝎";
	static final int HP_MULT = 2, REWARD_MULT = 3;
	/** Figures: global gap, per-figure cooldown (ticks). */
	static final long GAP = 100, COOLDOWN = 360, ROLL_COOLDOWN = 200;
	/** Chased: target behind within CHASE_RANGE and closing. Head-on: guns inside HEADON_RANGE, immelmann once past. */
	static final double CHASE_RANGE = 400, HEADON_RANGE = 600, GUN_CONE = .9, MISSILE_TTI = 2.5, MIN_AGL = 45;

	private static final Map<UUID, AceManeuver> ACTIVE = new HashMap<>();
	private static final Map<UUID, long[]> READY = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>(), RADIO = new HashMap<>(), STOCKED = new HashMap<>();
	private static final Set<UUID> HEADON = new HashSet<>();
	private static final Set<Long> SEEN = new HashSet<>();
	private static final String[][] LINES = {
			{"想咬我的尾巴？太嫩了。", "冲过头了吧，菜鸟。"},
			{"看好了，这才叫飞行。", "转一圈你就跟丢了？"},
			{"导弹？给我滚开。", "这种东西也想打中我？"},
			{"想从上面压我？做梦。", "高度换速度，懂吗。"},
			{"对头？你先眨眼。", "再来一次，这次你跑不掉。"}};

	static boolean maneuvering(CampaignUnit u) {
		return ACTIVE.containsKey(u.id);
	}

	/** Final wave of a stronghold: send the ace once (CampaignFront.siege). */
	static void site(ServerLevel l, CampaignSavedData d, CampaignSite s, List<ServerPlayer> in) {
		if (in.isEmpty() || s.wave < CampaignSiege.WAVES || s.aceWave == s.wave) return;
		CampaignNode from = CampaignFront.owner(d, s);
		if (from == null) return;
		CampaignUnit u = CampaignRuntime.newUnit(d, from, CampaignKind.FIGHTER, CampaignFront.entry(l, s).add(0, 220, 0));
		u.blueprint = BLUEPRINT;
		u.ace = true;
		u.hp = CampaignKind.FIGHTER.hp * HP_MULT;
		u.skill = 1;
		CampaignFront.aim(d, u, s, in.get(0).getUUID(), "REINFORCE");
		s.aceWave = s.wave;
		d.setDirty();
		l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§4[战役] 警报：敌方王牌「" + CALLSIGN + "」从"
				+ CampaignFront.bearing(s, u.pos) + "方向进入据点 #" + s.id + " 空域！击落它可获得 " + REWARD_MULT + " 倍奖励。"), false);
		RadarAddonMod.LOGGER.info("Campaign ace {} sent to site {} ({})", u.id, s.id, u.blueprint);
	}

	/** Shot down: one line for everyone (CampaignRewards.destroyed). */
	static void downed(ServerLevel l, CampaignUnit u) {
		if (l != null) l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§6[战役] 王牌「" + CALLSIGN + "」被击落！"), false);
	}

	/** Every tick for a live ace hull (CampaignBodies.update). */
	static void tick(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {
		long sid = u.shipId, now = d.clock;
		// VS saves "static" with the ship: a hull saved mid-figure would come back frozen in the air. First sight after a start: dynamic.
		if (SEEN.add(sid) && !ACTIVE.containsKey(u.id)) VsPhysics.setStatic(ship, false);
		if (SEEN.size() > 256) SEEN.clear();
		AceManeuver m = ACTIVE.get(u.id);
		if (m != null) {
			if (CampaignWreck.falling(u) || !u.alive() || u.shell) end(l, u, ship, m, false);
			else fly(l, d, u, ship, m);
			return;
		}
		if (u.shell || CampaignWreck.falling(u) || !u.alive() || now % 5 != 0) return;
		Object foe = VsPhysics.shipById(l, CampaignBodies.focus(l, sid));
		Vec3 pos = VsPhysics.worldPos(ship), vel = VsPhysics.pointVelocity(ship, pos);
		if (pos == null || vel == null) return;
		Vec3 nose = nose(ship);
		guns(l, u, ship, sid, pos, nose, foe);
		if (now - LAST.getOrDefault(u.id, -GAP) < GAP) return;
		double agl = agl(l, pos);
		if (agl < MIN_AGL) return;
		// A missile about to arrive: roll and flare, breaking away from it.
		Entity missile = incoming(l, sid, pos, vel);
		if (missile != null && ready(u, AceManeuver.ROLL, now)) {
			Vec3 to = missile.position().subtract(pos);
			double side = nose.x * to.z - nose.z * to.x;
			start(l, u, ship, AceManeuver.ROLL, pos, vel, side > 0 ? -1.05 : 1.05, now);
			return;
		}
		if (foe == null) return;
		Vec3 fp = VsPhysics.worldPos(foe);
		if (fp == null) return;
		Vec3 rel = fp.subtract(pos);
		double dist = rel.length();
		if (dist < 1) return;
		Vec3 dir = rel.scale(1 / dist);
		double ahead = nose.dot(dir);
		Vec3 fv = VsPhysics.pointVelocity(foe, fp);
		double closing = fv == null ? 0 : -fv.subtract(vel).dot(dir);
		// Chased from behind (and closing): cobra, or kulbit when the cobra is resting; from above with height to spare: split-S.
		if (ahead < -.5 && dist < CHASE_RANGE && closing > 0) {
			if (rel.y > 25 && agl > splitDepth(vel.length()) + 40 && ready(u, AceManeuver.SPLIT_S, now)) start(l, u, ship, AceManeuver.SPLIT_S, pos, vel, 0, now);
			else if (ready(u, AceManeuver.COBRA, now)) start(l, u, ship, AceManeuver.COBRA, pos, vel, 0, now);
			else if (ready(u, AceManeuver.KULBIT, now)) start(l, u, ship, AceManeuver.KULBIT, pos, vel, 0, now);
			return;
		}
		// Head-on: armed while closing nose to nose; once past, come back round over the top.
		if (ahead > .9 && dist < HEADON_RANGE && closing > 0) HEADON.add(u.id);
		else if (HEADON.contains(u.id) && ahead < 0 && dist < 300) {
			HEADON.remove(u.id);
			if (ready(u, AceManeuver.IMMELMANN, now)) start(l, u, ship, AceManeuver.IMMELMANN, pos, vel, 0, now);
		}
	}

	private static boolean ready(CampaignUnit u, int type, long now) {
		long[] r = READY.get(u.id);
		return r == null || now >= r[type];
	}

	private static void start(ServerLevel l, CampaignUnit u, Object ship, int type, Vec3 pos, Vec3 vel, double breakYaw, long now) {
		Vec3 flat = new Vec3(vel.x, 0, vel.z);
		Vec3 fwd = flat.lengthSqr() < 1 ? nose(ship).multiply(1, 0, 1) : flat;
		if (fwd.lengthSqr() < 1e-6) return;
		fwd = fwd.normalize();
		double speed = Math.max(20, Math.min(90, vel.length()));
		AceManeuver m = new AceManeuver(type, now, pos, fwd, speed, breakYaw);
		ACTIVE.put(u.id, m);
		LAST.put(u.id, now);
		long[] r = READY.get(u.id);
		if (r == null) {
			r = new long[AceManeuver.TYPES];
			READY.put(u.id, r);
		}
		r[type] = now + (type == AceManeuver.ROLL ? ROLL_COOLDOWN : COOLDOWN);
		VsPhysics.setStatic(ship, true);
		radio(l, u, type, now);
		RadarAddonMod.LOGGER.info("Campaign ace {} ship {}: {} at {} m/s", u.id, u.shipId, AceManeuver.NAME[type], Math.round(speed));
	}

	/** One tick of a figure: next pose along its path, terrain check, vapour, flares, guns. */
	private static void fly(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship, AceManeuver m) {
		double t = m.t(d.clock);
		pose(m, t);
		Vec3 next = m.pos.add(m.vel.scale(1 / 20.0));
		BlockPos col = BlockPos.containing(next);
		if (CampaignChunks.loaded(l, col) && next.y < l.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ()) + 12) {
			m.vel = new Vec3(m.vel.x, Math.abs(m.vel.y) + 10, m.vel.z); // pull out: never into the ground
			end(l, u, ship, m, true);
			return;
		}
		m.pos = next;
		u.pos = next;
		u.vel = m.vel;
		VS2ShipOps.teleportKinematic(l, ship, m.pos, m.rot, m.vel);
		KinematicShipVelocity.put(u.shipId, m.vel);
		if (d.clock % 2 == 0) vapour(l, ship, m);
		if (m.type == AceManeuver.ROLL && t < .6 && (d.clock - m.start) % 4 == 0) flares(l, u.shipId, m);
		// Nose coming down at the end of a cobra / kulbit: the chaser who overshot is in front of the guns.
		if ((m.type == AceManeuver.COBRA && t > .55 || m.type == AceManeuver.KULBIT && t > .75) && d.clock % 2 == 0) {
			Object foe = VsPhysics.shipById(l, CampaignBodies.focus(l, u.shipId));
			guns(l, u, ship, u.shipId, m.pos, m.rot.transform(new Vector3d(0, 0, 1)), foe);
		}
		if (t >= 1) end(l, u, ship, m, true);
	}

	/** Pose and velocity at t (0..1) of the figure, in its level frame. */
	static void pose(AceManeuver m, double t) {
		double s = m.speed;
		Quaterniond q = new Quaterniond(m.level);
		Vec3 v;
		switch (m.type) {
			case AceManeuver.COBRA -> {
				double th = t < .35 ? Math.toRadians(110) * smooth(t / .35) : t < .55 ? Math.toRadians(110) : Math.toRadians(110) * (1 - smooth((t - .55) / .45));
				double sp = t < .55 ? s * (1 - .6 * smooth(t / .55)) : s * (.4 + .35 * smooth((t - .55) / .45));
				q.rotateX(-th);
				v = m.fwd.scale(sp).add(0, t < .55 ? 2 : 0, 0);
			}
			case AceManeuver.KULBIT -> {
				double th = Math.PI * 2 * smooth(t);
				q.rotateX(-th);
				v = m.fwd.scale(s * (1 - .65 * Math.sin(Math.PI * t))).add(0, 3 * Math.sin(Math.PI * t), 0);
			}
			case AceManeuver.ROLL -> {
				double psi = m.breakYaw * smooth(t), phi = Math.PI * 2 * smooth(t);
				q = new Quaterniond().rotationY(Math.atan2(m.fwd.x, m.fwd.z) + psi).rotateZ(phi);
				Vec3 f = rotY(m.fwd, psi), side = new Vec3(f.z, 0, -f.x);
				double r = 6, w = Math.PI * 2 / (m.length() / 20.0); // helix round the flight path
				v = f.scale(s).add(side.scale(-r * w * Math.sin(phi))).add(0, .5 * r * w * Math.cos(phi), 0); // flattened vertically
			}
			case AceManeuver.SPLIT_S -> {
				double phi = Math.PI * smooth(Math.min(1, t / .25)), th = t < .25 ? 0 : Math.PI * smooth((t - .25) / .75);
				q.rotateZ(phi).rotateX(-th);
				double sp = s * (1 + .2 * smooth(t));
				v = m.fwd.scale(sp * Math.cos(th)).add(0, -sp * Math.sin(th), 0);
			}
			default -> { // IMMELMANN
				double th = Math.PI * smooth(Math.min(1, t / .7)), phi = t < .7 ? 0 : Math.PI * smooth((t - .7) / .3);
				q.rotateX(-th).rotateZ(phi);
				double sp = s * (1 - .2 * smooth(t));
				v = m.fwd.scale(sp * Math.cos(th)).add(0, sp * Math.sin(th), 0);
			}
		}
		m.rot = q;
		m.vel = v;
	}

	/** Loop depth of a split-S at this speed (blocks): twice the loop radius. */
	static double splitDepth(double speed) {
		double s = Math.max(20, Math.min(90, speed)), loopSeconds = AceManeuver.LENGTH[AceManeuver.SPLIT_S] * .75 / 20.0;
		return 2 * s * loopSeconds / Math.PI;
	}

	private static void end(ServerLevel l, CampaignUnit u, Object ship, AceManeuver m, boolean flyOn) {
		ACTIVE.remove(u.id);
		KinematicShipVelocity.remove(u.shipId);
		VsPhysics.setStatic(ship, false);
		if (flyOn) VS2ShipOps.teleportKinematic(l, ship, m.pos, m.rot, m.vel);
	}

	/** Hull nose in the world (local +Z, the aircraft convention). */
	private static Vec3 nose(Object ship) {
		Quaterniond q = VsPhysics.rotation(ship);
		if (q == null) return new Vec3(0, 0, 1);
		Vector3d n = q.transform(new Vector3d(0, 0, 1));
		return new Vec3(n.x, n.y, n.z);
	}

	private static double agl(ServerLevel l, Vec3 p) {
		BlockPos col = BlockPos.containing(p);
		if (!CampaignChunks.loaded(l, col)) return 1000;
		return p.y - l.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ());
	}

	/** A guided round aimed at this hull that arrives within MISSILE_TTI seconds (radaraddon missiles carry target_ship). */
	private static Entity incoming(ServerLevel l, long sid, Vec3 pos, Vec3 vel) {
		for (Entity e : l.getEntities((Entity) null, new AABB(pos, pos).inflate(300))) {
			if (e.getPersistentData().getLong("target_ship") != sid) continue;
			Vec3 to = pos.subtract(e.position());
			double dist = to.length();
			double closing = e.getDeltaMovement().scale(20).subtract(vel).dot(to.scale(1 / Math.max(1, dist)));
			if (closing > 1 && dist / closing < MISSILE_TTI) return e;
		}
		return null;
	}

	/** Guns at the foe when it sits inside GUN_CONE of the nose within gun range; the magazines are kept stocked as for gunships. */
	private static void guns(ServerLevel l, CampaignUnit u, Object ship, long sid, Vec3 pos, Vector3d nose, Object foe) {
		guns(l, u, ship, sid, pos, new Vec3(nose.x, nose.y, nose.z), foe);
	}

	private static void guns(ServerLevel l, CampaignUnit u, Object ship, long sid, Vec3 pos, Vec3 nose, Object foe) {
		if (foe == null) return;
		Vec3 fp = VsPhysics.worldPos(foe);
		if (fp == null) return;
		Vec3 rel = fp.subtract(pos);
		double dist = rel.length();
		if (dist > 500 || dist < 5 || nose.dot(rel.scale(1 / dist)) < GUN_CONE) return;
		long now = l.getGameTime();
		if (now >= STOCKED.getOrDefault(u.id, 0L)) {
			STOCKED.put(u.id, now + 100);
			com.yourname.radaraddon.deadlystrike.DsMountedGuns.stock(l, ship, 16);
		}
		Vec3 fv = VsPhysics.pointVelocity(foe, fp);
		Vec3 aim = fp.add(fv == null ? Vec3.ZERO : fv.scale(dist / 300.0)); // lead for a round at about 15 blocks/tick
		com.yourname.radaraddon.deadlystrike.DsMountedGuns.fire(l, ship, sid, aim, GUN_CONE);
	}

	/** Condensation off both wingtips while pulling. */
	private static void vapour(ServerLevel l, Object ship, AceManeuver m) {
		AABB local = VsPhysics.localBounds(ship);
		double half = local == null ? 6 : Math.max(2, Math.min(20, local.getXsize() / 2));
		Vector3d r = m.rot.transform(new Vector3d(1, 0, 0));
		for (int side = -1; side <= 1; side += 2) {
			l.sendParticles(ParticleTypes.CLOUD, m.pos.x + r.x * half * side, m.pos.y + r.y * half * side, m.pos.z + r.z * half * side,
					1, 0, 0, 0, 0);
		}
	}

	/** Two flares behind and below, through the countermeasure index IR seekers already read. */
	private static void flares(ServerLevel l, long sid, AceManeuver m) {
		Vec3 back = m.vel.lengthSqr() < 1e-6 ? m.fwd.scale(-1) : m.vel.normalize().scale(-1);
		for (int i = -1; i <= 1; i += 2) {
			Vec3 dir = back.add(new Vec3(back.z, 0, -back.x).scale(.6 * i)).add(0, -.4, 0).normalize();
			Vec3 at = m.pos.add(dir.scale(4));
			Vec3 v = com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.shootVel(l, dir, 1.2f, 8f).add(m.vel.scale(1 / 20.0));
			com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.spawn(l, at, v, com.yourname.radaraddon.guidance.aam.CountermeasureCloud.TYPE_FLARE, sid);
			l.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 4, .3, .3, .3, .02);
		}
	}

	/** A taunt in chat, at most one every 15 s. */
	private static void radio(ServerLevel l, CampaignUnit u, int type, long now) {
		if (now - RADIO.getOrDefault(u.id, -1000L) < 300) return;
		RADIO.put(u.id, now);
		String[] lines = LINES[type];
		String line = lines[(int) Math.floorMod(now / 5, (long) lines.length)];
		l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§6[无线电] 「" + CALLSIGN + "」：§f" + line), false);
	}

	private static double smooth(double x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}

	private static Vec3 rotY(Vec3 v, double a) {
		double c = Math.cos(a), s = Math.sin(a);
		return new Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
	}

	static void clear() {
		ACTIVE.clear();
		READY.clear();
		LAST.clear();
		RADIO.clear();
		STOCKED.clear();
		HEADON.clear();
		SEEN.clear();
	}
}
