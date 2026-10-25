package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.deadlystrike.DsNoxesSpar;
import com.yourname.radaraddon.vs2.KinematicShipVelocity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * The ace's flying on top of the fighter AI (user 10-25 "王牌机…学习皇牌空战"), per hull: a cobra or kulbit when chased from behind
 * (the chaser overshoots; the nose comes down and the guns open), a defensive barrel roll with flares when a missile is about to
 * arrive, a split-S when pressed from above, guns on a head-on pass and an immelmann back round after it. TAOV's flight controller
 * fights any nose-up past the flight path, so during a figure the hull is held static and posed each tick (AceManeuver), with vapour
 * at the wingtips, then handed back to physics at the exit velocity. Flies the campaign's ace (CampaignAce) and any TAOV AI spawned
 * from the ace blueprint (user 10-25: "/cai spawn 也能直接召唤出来"; BvrAirGhost / AiFarKeep note those hulls, the target is the
 * nearest player: their VS vehicle, else the player). TAOV's own AI keeps the flying and targeting between figures (our fighter AI
 * picks VS ships only: on it the ace ignored a player on foot, user 10-25 "更笨了"). A foe is a VS ship or an entity. Keyed by ship id;
 * a hull id not flown for STALE ticks starts fresh (ids are reused). Top-level class, no lambdas.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AcePilot {
	private AcePilot() {}

	/** Blueprint name (TAOV AI_INFO name) of the ace aircraft. */
	public static final String BLUEPRINT_NAME = "FV-80";
	/** Figures: global gap, per-figure cooldown (ticks). */
	static final long GAP = 60, COOLDOWN = 220, ROLL_COOLDOWN = 120, STALE = 40;
	/** Chased: target behind within CHASE_RANGE and closing. Head-on: guns inside HEADON_RANGE, immelmann once past. */
	static final double CHASE_RANGE = 650, KULBIT_RANGE = 450, HEADON_RANGE = 700, GUN_CONE = .9, MISSILE_TTI = 2.5, MIN_AGL = 45, NATIVE_FOE_RANGE = 1500;
	/** Cobra nose-up (degrees); figure speeds clamp (m/s). User 10-25: "机动也不大胆". */
	static final double COBRA_PITCH = 125, FIGURE_SPEED_MAX = 130;
	/** Cobra / kulbit guns from this far into the figure. */
	static final double GUN_FROM = .2;
	/**
	 * Afterburner (user 10-25 "给他更高的速度和加速度"): between figures the hull gets BOOST_ACC m/s^2 more along its nose while slower
	 * than BOOST_TOP m/s, on top of whatever TAOV asks for, only while the foe is ahead (BOOST_CONE) beyond BOOST_MIN: full time it
	 * widened every turn and overran the target.
	 */
	static final double BOOST_ACC = 12, BOOST_TOP = 115, BOOST_CONE = .8, BOOST_MIN = 250;
	/**
	 * TAOV flight knobs for the ace (tune): ideal speed m/s, yaw / pitch rate (fighter-program units, / 5 = rad/s; gun dogfight 52 / 12 /
	 * 6). 10-25 (TK-006 fix #6): 90 m/s left noxes2 (48-52) no way to stay with it (tools/ai/ace_viewer.html, TAOV law); 72 keeps the
	 * ace the faster one but inside a turning fight. Yaw = pitch: TAOV caps yaw at maxYaw x wm / maxPitch and roll at
	 * twist x wm / maxPitch, so 18 / 10 put the yaw cap at 7.4 rad/s (14 / 14: every axis 4.0, roll 11).
	 */
	static final float TUNE_SPEED = 72, TUNE_YAW = 14, TUNE_PITCH = 14;
	/** Figure exit speed cap (m/s, fix #5): back to physics no faster than the far pursuit speed. */
	static final double EXIT_SPEED_MAX = TUNE_SPEED + 20;
	/** After a figure, count TAOV's dropped physics steps (TaovStepWatch) for this many ticks and trace them. */
	static final long EXIT_WATCH = 40;
	static final long RETUNE = 600;
	/**
	 * Terrain floor between figures (10-25 trace: TAOV nosed a fresh spawn from standstill into the ground, 243 m to 0 in 12 s): when
	 * the hull would be under FLOOR_AGL within FLOOR_LOOK seconds, set it level, climbing FLOOR_CLIMB m/s at FLOOR_SPEED or more (at most
	 * once every FLOOR_EVERY ticks).
	 */
	static final double FLOOR_AGL = 35, FLOOR_LOOK = 3, FLOOR_SPEED = 60, FLOOR_CLIMB = 12;
	static final long FLOOR_EVERY = 10;
	/** Launch of a fresh spawn: below LAUNCH_BELOW m/s on its first flown tick, set level at LAUNCH_SPEED. */
	static final double LAUNCH_BELOW = 20, LAUNCH_SPEED = 60;
	/**
	 * Feud pursuit (dogfight), as gaps between the two hulls (centre distance minus both hull radii, bodyRadius; 10-25 12:18 trace: the
	 * old "40 m above it inside 90 m" rode 30-40 m over the rival at its speed, a few metres of air between the hulls): hold GUN_GAP behind
	 * it while the guns work (user 10-25 "在机炮使用下80m左右最好"); under BREAK_GAP break away to the side and up for BREAK_TICKS; no guns
	 * under GUN_MIN_GAP. DOGFIGHT_FLOOR: lowest height we steer down from (m).
	 */
	static final double GUN_GAP = 80, BREAK_GAP = 40, GUN_MIN_GAP = 25, DOGFIGHT_FLOOR = 80;
	static final long BREAK_TICKS = 60;
	/**
	 * Heat missiles (user 10-25 "给王牌发近距离空空导弹": virtual, 8): FOX2_ROUNDS of the same virtual IR rounds the fighter AI spawns
	 * (TacWeapons.missile), at a VS ship that is airborne, FOX2_MIN..FOX2_MAX m out, inside FOX2_CONE of the nose, FOX2_GAP ticks apart;
	 * refilled after FOX2_REFILL ticks without a foe. Never racks (campaign aces too, user's choice).
	 */
	static final int FOX2_ROUNDS = 8;
	static final double FOX2_MIN = 85, FOX2_MAX = 800, FOX2_CONE = Math.cos(Math.toRadians(18)), FOX2_AIR_AGL = 20;
	static final long FOX2_GAP = 80, FOX2_REFILL = 600;
	/**
	 * Cobra pointing (user 10-25 "做响尾蛇机动时 可以把机头瞄准目标机炮射击目标", = the cobra): the scripted attitude is turned toward the
	 * gun lead point on the foe with weight cobraAimWeight(t) (in over 0.15-0.35, held to 0.8, out by 1.0, so the exit attitude is the
	 * script's), when the foe is within COBRA_AIM_RANGE m and the point within COBRA_AIM_MAX of the scripted nose. Attitude only: the
	 * flight path stays the script's.
	 */
	static final double COBRA_AIM_RANGE = 600, COBRA_AIM_MAX = Math.toRadians(150);
	/** Figures only against a real chaser (FIG_FOE_MIN m/s) and from FIG_SPEED_MIN m/s (12:18: a kulbit at 25 m/s on a parked rival). */
	static final double FIG_FOE_MIN = 20, FIG_SPEED_MIN = 45;
	/** Overshot (foe behind and opening, past REVERSE_MIN): back round over the top or under the bottom at once. */
	static final double REVERSE_MIN = 120;

	private static final Map<Long, AceManeuver> ACTIVE = new HashMap<>();
	private static final Map<Long, long[]> READY = new HashMap<>();
	private static final Map<Long, Long> LAST = new HashMap<>(), RADIO = new HashMap<>(), STOCKED = new HashMap<>(), TICKED = new HashMap<>();
	private static final Set<Long> HEADON = new HashSet<>();
	/** TAOV AI hulls of the ace blueprint (not campaign units): ship id to the game time AiFarKeep last noted it. */
	private static final Map<Long, Long> NATIVE = new HashMap<>();
	private static final Set<Long> LOGGED = new HashSet<>();
	private static final Map<Long, Long> TUNED = new HashMap<>(), FLOORED = new HashMap<>();
	private static final Set<Long> LAUNCHED = new HashSet<>(), STEERING = new HashSet<>();
	private static final Map<Long, long[]> RIVAL = new HashMap<>();
	/** Ship id to heat missiles left / last launch tick / last tick a foe ship was seen. */
	private static final Map<Long, Integer> FOX2_LEFT = new HashMap<>();
	private static final Map<Long, Long> FOX2_LAST = new HashMap<>(), FOX2_SEEN = new HashMap<>();
	/** Ship id to the game time the dogfight break-away ends. */
	private static final Map<Long, Long> BREAK = new HashMap<>();
	/** Ship id to {game time the figure ended, TaovStepWatch count then, figure type}. */
	private static final Map<Long, long[]> EXIT = new HashMap<>();
	private static final String[][] LINES = {
			{"想咬我的尾巴？太嫩了。", "冲过头了吧，菜鸟。"},
			{"看好了，这才叫飞行。", "转一圈你就跟丢了？"},
			{"导弹？给我滚开。", "这种东西也想打中我？"},
			{"想从上面压我？做梦。", "高度换速度，懂吗。"},
			{"对头？你先眨眼。", "再来一次，这次你跑不掉。"}};

	static boolean flying(long sid) {
		return ACTIVE.containsKey(sid);
	}

	/** AiFarKeep: a TAOV AI manager of this blueprint name is alive on this hull. */
	public static void note(Object level, long sid, String name) {
		if (sid <= 0 || !BLUEPRINT_NAME.equals(name) || !(level instanceof ServerLevel)) return;
		if (NATIVE.size() > 64) NATIVE.clear();
		if (NATIVE.put(sid, ((ServerLevel) level).getGameTime()) == null) RadarAddonMod.LOGGER.info("Ace hull {} recognised ({})", sid, name);
	}

	/** TAOV-spawned aces: flown here (campaign aces are flown from CampaignBodies.update instead). */
	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || NATIVE.isEmpty()) return;
		long now = l.getGameTime();
		for (Iterator<Map.Entry<Long, Long>> it = NATIVE.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, Long> row = it.next();
			long sid = row.getKey();
			Object ship = VsPhysics.shipById(l, sid);
			if (ship == null) {
				if (now - row.getValue() > 200) it.remove(); // gone
				continue;
			}
			// VS finds a ship from any level: fly it only in its own (10-25 trace: every hull flown once per dimension, six times a tick,
			// with the other dimensions' terrain and players).
			if (!VS2ReflectionHelper.isShipInDimension(ship, l)) continue;
			// 10-25 12:18: a hull parked in TAOV's pool was launched and flew figures beside the hull parked 31 m away.
			if (com.yourname.radaraddon.arena.TaovAiBridge.pooled(sid)) {
				release(l, sid, ship);
				continue;
			}
			if (com.yourname.radaraddon.ai.tac.TacRoster.flies(sid)) { // TAC-1: the tactical AI flies it; no figures, no ace pursuit
				release(l, sid, ship);
				continue;
			}
			if (now - row.getValue() > 200 || CampaignBodies.member(l, sid)) {
				release(l, sid, ship);
				it.remove();
				continue;
			}
			if (now >= TUNED.getOrDefault(sid, 0L)) {
				if (TUNED.size() > 64) TUNED.clear();
				TUNED.put(sid, now + RETUNE);
				tune(l, sid);
			}
			// A /radar_ai feud enemy first (user 10-25: hostility by command, AiFeud; TAOV leaves AIs of one team alone, so we fly the
			// pursuit ourselves); the nearest player when the ace has no feud.
			Object rival = rival(l, sid, now);
			AceManeuver fig = tick(l, sid, ship, rival != null ? rival : nearestFoe(l, VsPhysics.worldPos(ship), sid), true);
			if (fig == null && rival != null) dogfight(l, sid, ship, rival);
			else if (STEERING.remove(sid)) TaovAirFlightBridge.release(l, ship, TaovPilotOwner.ACE);
		}
	}

	/**
	 * TAOV's own flight limits for the ace (user 10-25 "给他更高的速度和加速度"; the 10-25 trace held 47-48 m/s, the default a noxes
	 * program sets): ideal speed and yaw / pitch rate knobs written through DsTaovTuneApply, as a fighter program's CFG knobs are.
	 * Again every RETUNE ticks in case TAOV writes its own back.
	 */
	private static void tune(ServerLevel l, long sid) {
		java.util.List<com.yourname.radaraddon.deadlystrike.DsGraphNode> nodes = new java.util.ArrayList<>();
		nodes.add(knob(1, com.yourname.radaraddon.deadlystrike.DsNodeKind.CFG_SPEED, TUNE_SPEED));
		nodes.add(knob(2, com.yourname.radaraddon.deadlystrike.DsNodeKind.CFG_YAW_RATE, TUNE_YAW));
		nodes.add(knob(3, com.yourname.radaraddon.deadlystrike.DsNodeKind.CFG_PITCH_RATE, TUNE_PITCH));
		com.yourname.radaraddon.deadlystrike.DsTaovTuneApply.apply(l, sid, new com.yourname.radaraddon.deadlystrike.DsGraphProgram(nodes));
	}

	private static com.yourname.radaraddon.deadlystrike.DsGraphNode knob(int id, com.yourname.radaraddon.deadlystrike.DsNodeKind kind, float v) {
		com.yourname.radaraddon.deadlystrike.DsGraphNode n = new com.yourname.radaraddon.deadlystrike.DsGraphNode(id, kind, 0, 0, -1, -1, 0, 0, v, new float[]{v});
		n.ensureTune();
		if (n.tune != null && n.tune.length > 0) n.tune[0] = v;
		n.argVal = v;
		return n;
	}

	/** The ship this ace has a live /radar_ai feud with (AiFeud.peer), or null; logged when it changes. */
	private static Object rival(ServerLevel l, long sid, long now) {
		long peer = com.yourname.radaraddon.ai.AiFeud.peer(l, sid);
		long[] seen = RIVAL.get(sid);
		long was = seen == null ? 0 : seen[0];
		Object foe = peer == 0 ? null : VsPhysics.shipById(l, peer);
		if (peer != was) {
			if (RIVAL.size() > 64) RIVAL.clear();
			RIVAL.put(sid, new long[]{peer, now});
			if (peer != 0) {
				String name = foeLabel(l, foe);
				RadarAddonMod.LOGGER.info("Ace ship {} engages feud ship {} ({})", sid, peer, name);
				AceTrace.event(l, sid, "engage feud ship " + peer + " (" + name + ")");
			} else {
				AceTrace.event(l, sid, "feud with ship " + was + " over");
			}
		}
		return foe;
	}

	/**
	 * Gun pursuit of a rival hull through TAOV's flight controller (TaovAirFlightBridge, as the fighter AI steers): nose at where it will
	 * be after the rounds' flight time, speed set to sit GUN_GAP of air behind it (its speed + (gap - GUN_GAP) / 8, within -15..+20);
	 * fast while far; under BREAK_GAP a break-away to the side and up for BREAK_TICKS; never down near the ground. The guns fire from
	 * tick() when it sits in the cone.
	 */
	private static void dogfight(ServerLevel l, long sid, Object ship, Object foe) {
		Vec3 pos = VsPhysics.worldPos(ship), fp = VsPhysics.worldPos(foe);
		if (pos == null || fp == null) return;
		Vec3 fv = VsPhysics.pointVelocity(foe, fp);
		if (fv == null) fv = Vec3.ZERO;
		double d = fp.distanceTo(pos), gap = d - bodyRadius(ship) - bodyRadius(foe);
		long now = l.getGameTime();
		if (gap < BREAK_GAP && now >= BREAK.getOrDefault(sid, 0L)) {
			if (BREAK.size() > 64) BREAK.clear();
			BREAK.put(sid, now + BREAK_TICKS);
			AceTrace.event(l, sid, "too close to the rival (" + Math.round(gap) + " m between hulls): break away");
		}
		Vec3 dir;
		double speed;
		if (now < BREAK.getOrDefault(sid, 0L)) {
			Vec3 away = pos.subtract(fp).multiply(1, 0, 1), nose = nose(ship);
			if (away.lengthSqr() < 1e-4) away = new Vec3(nose.x, 0, nose.z);
			Vec3 side = new Vec3(-away.z, 0, away.x);
			if (side.dot(nose) < 0) side = side.scale(-1);
			dir = away.normalize().add(side.normalize()).add(0, .5, 0);
			speed = TUNE_SPEED + 20;
		} else {
			Vec3 aim = fp.add(fv.scale(Math.min(1.5, d / 300.0)));
			dir = aim.subtract(pos);
			speed = d > 600 ? TUNE_SPEED + 20 : Math.max(50, Math.min(TUNE_SPEED + 20, fv.length() + Math.max(-15, Math.min(20, (gap - GUN_GAP) / 8))));
		}
		if (dir.lengthSqr() < 1e-6) return;
		dir = dir.normalize();
		if (agl(l, pos) < DOGFIGHT_FLOOR && dir.y < .3) dir = new Vec3(dir.x, .3, dir.z).normalize();
		TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.ACE, dir.x, dir.y, dir.z, speed);
		STEERING.add(sid);
	}

	/** Cobra pointing weight over the figure (class constants): 0 to 0.15, in to 1 by 0.35, held to 0.8, out to 0 at 1. */
	static double cobraAimWeight(double t) {
		if (t < .15 || t >= 1) return 0;
		if (t < .35) return smooth((t - .15) / .2);
		if (t < .8) return 1;
		return 1 - smooth((t - .8) / .2);
	}

	/** Turns the cobra's posed attitude toward the gun lead point on the foe (COBRA_AIM_*); the posed velocity is left alone. */
	static void aimCobra(AceManeuver m, double t, Object foe) {
		double w = cobraAimWeight(t);
		Vec3 fp = foePos(foe);
		if (w <= 0 || fp == null || fp.distanceTo(m.pos) > COBRA_AIM_RANGE) return;
		Vec3 to = gunLead(m.pos, fp, foeVel(foe, fp)).subtract(m.pos);
		if (to.lengthSqr() < 1) return;
		Vec3 dir = to.normalize();
		Vector3d n = m.rot.transform(new Vector3d(0, 0, 1));
		if (Math.acos(Math.max(-1, Math.min(1, n.x * dir.x + n.y * dir.y + n.z * dir.z))) > COBRA_AIM_MAX) return;
		Quaterniond onTarget = new Quaterniond().rotationY(Math.atan2(dir.x, dir.z)).rotateX(-Math.asin(Math.max(-1, Math.min(1, dir.y))));
		m.rot = new Quaterniond(m.rot).slerp(onTarget, w);
	}

	/** Heat missile at the foe ship when in the FOX2 envelope (class constants); refills after FOX2_REFILL ticks without a foe ship. */
	private static void missiles(ServerLevel l, long sid, Object ship, Vec3 pos, Vec3 nose, Object foe, long now) {
		long fid = foe == null || foe instanceof Entity ? 0L : VsPhysics.shipId(foe);
		if (fid <= 0L) {
			if (now - FOX2_SEEN.getOrDefault(sid, now) >= FOX2_REFILL && FOX2_LEFT.getOrDefault(sid, FOX2_ROUNDS) < FOX2_ROUNDS) FOX2_LEFT.remove(sid);
			return;
		}
		if (FOX2_SEEN.size() > 64) {
			FOX2_SEEN.clear();
			FOX2_LAST.clear();
		}
		FOX2_SEEN.put(sid, now);
		int left = FOX2_LEFT.getOrDefault(sid, FOX2_ROUNDS);
		if (left <= 0 || now - FOX2_LAST.getOrDefault(sid, -FOX2_GAP) < FOX2_GAP) return;
		Vec3 fp = foePos(foe);
		if (fp == null || nose == null) return;
		Vec3 rel = fp.subtract(pos);
		double dist = rel.length();
		if (dist < FOX2_MIN || dist > FOX2_MAX || dist - bodyRadius(ship) - bodyRadius(foe) < GUN_MIN_GAP) return;
		if (nose.normalize().dot(rel.scale(1 / dist)) < FOX2_CONE || agl(l, fp) <= FOX2_AIR_AGL) return;
		if (!com.yourname.radaraddon.ai.tac.TacWeapons.missile(l, ship, sid, fid, pos, nose, fp, true)) return;
		if (FOX2_LEFT.size() > 64) FOX2_LEFT.clear();
		FOX2_LEFT.put(sid, left - 1);
		FOX2_LAST.put(sid, now);
		AceTrace.event(l, sid, "FOX2 at ship " + fid + ", " + Math.round(dist) + " m, " + (left - 1) + " left");
	}

	/** Horizontal half-diagonal of a hull (m), 2-40; a player / entity: half its width. */
	static double bodyRadius(Object o) {
		if (o instanceof Entity e) return e.getBbWidth() / 2;
		AABB b = VsPhysics.localBounds(o);
		return b == null ? 12 : Math.max(2, Math.min(40, Math.hypot(b.getXsize(), b.getZsize()) / 2));
	}

	/** The nearest player within NATIVE_FOE_RANGE: their VS vehicle when in one, else the player (on foot or in an entity vehicle). */
	static Object nearestFoe(ServerLevel l, Vec3 from, long self) {
		if (from == null) return null;
		Object best = null;
		double bestD = NATIVE_FOE_RANGE * NATIVE_FOE_RANGE;
		Object own = VsPhysics.shipById(l, self);
		AABB onBoard = own == null ? null : VS2ReflectionHelper.getShipAABB(own);
		if (onBoard != null) onBoard = onBoard.inflate(4);
		for (ServerPlayer p : l.players()) {
			if (p.isSpectator() || !p.isAlive()) continue;
			// Not a rider: /cai spawn builds the hull around the player, who is then carried on it (10-25 trace: "foe" 1-2 m away for
			// 140 s, a cobra flown against the player standing on the wing).
			if (onBoard != null && onBoard.contains(p.position())) continue;
			long ps = CampaignIntel.playerShip(p);
			// Never itself: a player standing by a hull just spawned around them counts as "in" it (10-25 trace: foe at 0 m, our own speed).
			Object ship = ps == 0 || ps == self ? null : VsPhysics.shipById(l, ps);
			Object foe = ship != null && VsPhysics.worldPos(ship) != null ? ship : p;
			Vec3 at = foePos(foe);
			if (at == null) continue;
			double d = at.distanceToSqr(from);
			if (d < bestD) {
				bestD = d;
				best = foe;
			}
		}
		return best;
	}

	static Vec3 foePos(Object foe) {
		if (foe instanceof Entity e) return e.position().add(0, e.getBbHeight() * .5, 0);
		return foe == null ? null : VsPhysics.worldPos(foe);
	}

	/** m/s. */
	static Vec3 foeVel(Object foe, Vec3 at) {
		if (foe instanceof Entity e) return e.getRootVehicle().getDeltaMovement().scale(20);
		return foe == null || at == null ? null : VsPhysics.pointVelocity(foe, at);
	}

	/**
	 * One tick for an ace hull. Returns the figure being flown this tick (the caller mirrors its pose), else null.
	 * mayFly false (shot down, retired, a teleported shell): any figure ends and the hull goes back to physics.
	 */
	static AceManeuver tick(ServerLevel l, long sid, Object ship, Object foe, boolean mayFly) {
		long now = l.getGameTime();
		Long ticked = TICKED.put(sid, now);
		if (TICKED.size() > 256) TICKED.clear();
		if (ticked == null || now - ticked > STALE) {
			// A new hull on a reused id, or the first tick after a restart: VS saves "static" with the ship, so a hull saved mid-figure
			// would stay frozen in the air.
			forget(sid);
			VsPhysics.setStatic(ship, false);
		}
		watchExit(l, sid, now);
		AceManeuver m = ACTIVE.get(sid);
		if (m != null) {
			if (!mayFly) {
				end(l, sid, ship, m, false);
				return null;
			}
			return fly(l, sid, ship, m, foe, now) ? m : null;
		}
		if (!mayFly) return null;
		Vec3 pos = VsPhysics.worldPos(ship), vel = VsPhysics.pointVelocity(ship, pos);
		if (pos == null || vel == null) return null;
		Vec3 nose = nose(ship);
		if (LOGGED.add(sid)) {
			if (LOGGED.size() > 256) LOGGED.clear();
			RadarAddonMod.LOGGER.info("Ace ship {} flown by AcePilot (foe {})", sid, foe == null ? "none in range" : foe instanceof Entity ? "player" : "VS vehicle");
		}
		// A fresh spawn hangs at standstill and TAOV noses it down to gain speed (10-25 traces: into the ground from 240 m both times):
		// launch it level at LAUNCH_SPEED along its heading once.
		if (vel.length() < LAUNCH_BELOW && LAUNCHED.add(sid)) {
			if (LAUNCHED.size() > 256) LAUNCHED.clear();
			Vec3 flat = new Vec3(nose.x, 0, nose.z);
			if (flat.lengthSqr() > 1e-4) {
				flat = flat.normalize();
				VS2ShipOps.teleportKinematic(l, ship, pos, new Quaterniond().rotationY(Math.atan2(flat.x, flat.z)), flat.scale(LAUNCH_SPEED));
				AceTrace.event(l, sid, "launch: level at " + Math.round(LAUNCH_SPEED) + " m/s");
				return null;
			}
		}
		Vec3 fp = foePos(foe);
		boolean boost = false;
		if (fp != null && vel.length() < BOOST_TOP) {
			Vec3 rel = fp.subtract(pos);
			double d = rel.length();
			boost = d > BOOST_MIN && nose.dot(rel.scale(1 / d)) > BOOST_CONE;
			if (boost) VsPhysics.applyForce(ship, nose.scale(VsPhysics.mass(ship) * BOOST_ACC));
		}
		double aglNow = agl(l, pos);
		if (vel.y < 0 && aglNow + vel.y * FLOOR_LOOK < FLOOR_AGL && now - FLOORED.getOrDefault(sid, -100L) >= FLOOR_EVERY) {
			// A force lost to TAOV's own controller (10-25: floor at 109 m, ground 4 s later): set the climb outright, nose level along the
			// heading, at least FLOOR_SPEED forward.
			Vec3 flat = new Vec3(vel.x, 0, vel.z);
			if (flat.lengthSqr() < 1e-4) flat = new Vec3(nose.x, 0, nose.z);
			if (flat.lengthSqr() > 1e-4) {
				Vec3 dir = flat.normalize();
				Vec3 out = dir.scale(Math.max(FLOOR_SPEED, flat.length())).add(0, FLOOR_CLIMB, 0);
				Quaterniond q = new Quaterniond().rotationY(Math.atan2(dir.x, dir.z)).rotateX(-Math.toRadians(10));
				VS2ShipOps.teleportKinematic(l, ship, pos, q, out);
				AceTrace.event(l, sid, "terrain floor: " + Math.round(aglNow) + " m above ground, sinking " + Math.round(-vel.y) + " m/s; pulled level, climbing");
			}
			if (FLOORED.size() > 64) FLOORED.clear();
			FLOORED.put(sid, now);
		}
		if (now % AceTrace.SAMPLE == 0) AceTrace.fly(l, sid, "taov", -1, pos, vel, nose, local(ship, 1, 0, 0), aglNow, foe, fp, foeVel(foe, fp), boost);
		if (now % 5 != 0) return null;
		guns(l, sid, ship, pos, nose, foe);
		missiles(l, sid, ship, pos, nose, foe, now);
		if (now - LAST.getOrDefault(sid, -GAP) < GAP) return null;
		double agl = agl(l, pos);
		if (agl < MIN_AGL || vel.length() < FIG_SPEED_MIN) return null;
		// A missile about to arrive: roll and flare, breaking away from it.
		Entity missile = incoming(l, sid, pos, vel);
		if (missile != null && ready(sid, AceManeuver.ROLL, now)) {
			Vec3 to = missile.position().subtract(pos);
			double side = nose.x * to.z - nose.z * to.x;
			start(l, sid, ship, AceManeuver.ROLL, pos, vel, side > 0 ? -1.05 : 1.05, now);
			return null;
		}
		if (fp == null) return null;
		Vec3 rel = fp.subtract(pos);
		double dist = rel.length();
		if (dist < 1) return null;
		Vec3 dir = rel.scale(1 / dist);
		double ahead = nose.dot(dir);
		Vec3 fv = foeVel(foe, fp);
		if (fv == null || fv.length() < FIG_FOE_MIN) return null; // a parked or slow foe is not a chaser
		double closing = -fv.subtract(vel).dot(dir);
		// Chased from behind (and closing): cobra when the chaser is close enough to overshoot during it, else a kulbit; from above
		// with height to spare: split-S.
		if (ahead < -.35 && dist < CHASE_RANGE && closing > 0) {
			if (rel.y > 25 && agl > splitDepth(vel.length()) + 40 && ready(sid, AceManeuver.SPLIT_S, now)) start(l, sid, ship, AceManeuver.SPLIT_S, pos, vel, 0, now);
			else if (dist < cobraReach(closing, vel.length()) && ready(sid, AceManeuver.COBRA, now)) start(l, sid, ship, AceManeuver.COBRA, pos, vel, 0, now);
			else if (dist < KULBIT_RANGE && ready(sid, AceManeuver.KULBIT, now)) start(l, sid, ship, AceManeuver.KULBIT, pos, vel, 0, now);
			return null;
		}
		// The foe well behind, out of chase range or opening after a pass: turn on it over the top or under the bottom instead of a slow
		// flat turn.
		if (ahead < -.2 && dist < NATIVE_FOE_RANGE && (dist >= CHASE_RANGE || closing <= 0 && dist > REVERSE_MIN)) {
			int fig = agl > splitDepth(vel.length()) + 40 && rel.y < 0 ? AceManeuver.SPLIT_S : AceManeuver.IMMELMANN;
			if (ready(sid, fig, now)) start(l, sid, ship, fig, pos, vel, 0, now);
			return null;
		}
		// Head-on: armed while closing nose to nose; once past, come back round over the top.
		if (ahead > .9 && dist < HEADON_RANGE && closing > 0) HEADON.add(sid);
		else if (HEADON.contains(sid) && ahead < 0 && dist < 300) {
			HEADON.remove(sid);
			if (ready(sid, AceManeuver.IMMELMANN, now)) start(l, sid, ship, AceManeuver.IMMELMANN, pos, vel, 0, now);
		}
		return null;
	}

	/** Ends any figure on this hull and gives it back to physics where it is. */
	static void release(ServerLevel l, long sid, Object ship) {
		AceManeuver m = ACTIVE.get(sid);
		if (m != null) end(l, sid, ship, m, false);
		if (STEERING.remove(sid)) TaovAirFlightBridge.release(l, ship, TaovPilotOwner.ACE);
		RIVAL.remove(sid);
		BREAK.remove(sid);
	}

	private static void forget(long sid) {
		ACTIVE.remove(sid);
		EXIT.remove(sid);
		READY.remove(sid);
		LAST.remove(sid);
		HEADON.remove(sid);
		LAUNCHED.remove(sid);
		FOX2_LEFT.remove(sid);
		FOX2_LAST.remove(sid);
		FOX2_SEEN.remove(sid);
		KinematicShipVelocity.remove(sid);
	}

	private static boolean ready(long sid, int type, long now) {
		long[] r = READY.get(sid);
		return r == null || now >= r[type];
	}

	private static void start(ServerLevel l, long sid, Object ship, int type, Vec3 pos, Vec3 vel, double breakYaw, long now) {
		Vec3 flat = new Vec3(vel.x, 0, vel.z);
		Vec3 fwd = flat.lengthSqr() < 1 ? nose(ship).multiply(1, 0, 1) : flat;
		if (fwd.lengthSqr() < 1e-6) return;
		fwd = fwd.normalize();
		double speed = Math.max(25, Math.min(FIGURE_SPEED_MAX, vel.length()));
		ACTIVE.put(sid, new AceManeuver(type, now, pos, fwd, speed, breakYaw));
		LAST.put(sid, now);
		long[] r = READY.get(sid);
		if (r == null) {
			r = new long[AceManeuver.TYPES];
			READY.put(sid, r);
		}
		r[type] = now + (type == AceManeuver.ROLL ? ROLL_COOLDOWN : COOLDOWN);
		VsPhysics.setStatic(ship, true);
		radio(l, sid, type, now);
		RadarAddonMod.LOGGER.info("Ace ship {}: {} at {} m/s", sid, AceManeuver.NAME[type], Math.round(speed));
		AceTrace.event(l, sid, "start " + AceManeuver.NAME[type] + " at " + Math.round(speed) + " m/s, pos " + Math.round(pos.x) + "," + Math.round(pos.y)
				+ "," + Math.round(pos.z) + ", heading " + Math.round(Math.toDegrees(Math.atan2(fwd.x, fwd.z))));
	}

	/** One tick of a figure: next pose along its path, terrain check, vapour, flares, guns. False when it ended this tick. */
	private static boolean fly(ServerLevel l, long sid, Object ship, AceManeuver m, Object foe, long now) {
		double t = m.t(now);
		pose(m, t);
		if (m.type == AceManeuver.COBRA) aimCobra(m, t, foe);
		Vec3 next = m.pos.add(m.vel.scale(1 / 20.0));
		BlockPos col = BlockPos.containing(next);
		if (CampaignChunks.loaded(l, col) && next.y < l.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ()) + 12) {
			m.vel = new Vec3(m.vel.x, Math.abs(m.vel.y) + 10, m.vel.z); // pull out: never into the ground
			AceTrace.event(l, sid, "pull out of " + AceManeuver.NAME[m.type] + ": ground ahead");
			end(l, sid, ship, m, true);
			return false;
		}
		m.pos = next;
		VS2ShipOps.teleportKinematic(l, ship, m.pos, m.rot, m.vel);
		KinematicShipVelocity.put(sid, m.vel);
		if ((now - m.start) % AceTrace.FIGURE_SAMPLE == 0) {
			Vector3d n = m.rot.transform(new Vector3d(0, 0, 1)), w = m.rot.transform(new Vector3d(1, 0, 0));
			Vec3 fp = foePos(foe);
			AceTrace.fly(l, sid, AceManeuver.NAME[m.type], t, m.pos, m.vel, new Vec3(n.x, n.y, n.z), new Vec3(w.x, w.y, w.z), agl(l, m.pos), foe,
					fp, foeVel(foe, fp), false);
		}
		if (now % 2 == 0) vapour(l, ship, m);
		if (m.type == AceManeuver.ROLL && t < .6 && (now - m.start) % 4 == 0) flares(l, sid, m);
		// Cobra / kulbit: the chaser who overshoots passes above and ahead while the nose is high, so the guns are live from GUN_FROM
		// of the figure on (tools/ai/ace_viewer.html, 10-25: with fire only while the nose came down, the overshooter sat 41-120 degrees
		// above the nose and was never in the cone).
		if ((m.type == AceManeuver.COBRA || m.type == AceManeuver.KULBIT) && t > GUN_FROM && now % 2 == 0) {
			Vector3d n = m.rot.transform(new Vector3d(0, 0, 1));
			guns(l, sid, ship, m.pos, new Vec3(n.x, n.y, n.z), foe);
			if (m.type == AceManeuver.COBRA) missiles(l, sid, ship, m.pos, new Vec3(n.x, n.y, n.z), foe, now);
		}
		if (t >= 1) {
			end(l, sid, ship, m, true);
			return false;
		}
		return true;
	}

	/** Pose and velocity at t (0..1) of the figure, in its level frame (tools/ai/test_campaign_ace.py models this). */
	static void pose(AceManeuver m, double t) {
		double s = m.speed;
		Quaterniond q = new Quaterniond(m.level);
		Vec3 v;
		switch (m.type) {
			case AceManeuver.COBRA -> {
				double peak = Math.toRadians(COBRA_PITCH);
				double th = t < .35 ? peak * smooth(t / .35) : t < .55 ? peak : peak * (1 - smooth((t - .55) / .45));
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

	/**
	 * Farthest chaser (blocks) a cobra makes overshoot: it closes at its own closing speed plus the ~40% of our speed the cobra
	 * sheds, over the figure, with a quarter kept as margin so it ends in front of the guns. tools/ai/ace_viewer.html, 10-25: at
	 * 18 m/s closing the chaser came out ahead only inside ~100-190 m (80-130 m/s); from farther the cobra just bled speed.
	 */
	static double cobraReach(double closing, double speed) {
		return .75 * (closing + .4 * speed) * AceManeuver.LENGTH[AceManeuver.COBRA] / 20.0;
	}

	/** Loop depth of a split-S at this speed (blocks): twice the loop radius. */
	static double splitDepth(double speed) {
		double s = Math.max(25, Math.min(FIGURE_SPEED_MAX, speed)), loopSeconds = AceManeuver.LENGTH[AceManeuver.SPLIT_S] * .75 / 20.0;
		return 2 * s * loopSeconds / Math.PI;
	}

	private static void end(ServerLevel l, long sid, Object ship, AceManeuver m, boolean flyOn) {
		AceTrace.event(l, sid, "end " + AceManeuver.NAME[m.type] + (flyOn ? "" : " (cut short)") + ", exit vel " + Math.round(m.vel.x) + ","
				+ Math.round(m.vel.y) + "," + Math.round(m.vel.z) + " " + Math.round(m.vel.length()) + " m/s");
		ACTIVE.remove(sid);
		KinematicShipVelocity.remove(sid);
		VsPhysics.setStatic(ship, false);
		if (flyOn) {
			if (m.vel.length() > EXIT_SPEED_MAX) m.vel = m.vel.normalize().scale(EXIT_SPEED_MAX);
			// teleportKinematic sets angular velocity 0: TAOV's next step sees no omega x v from the posed figure.
			VS2ShipOps.teleportKinematic(l, ship, m.pos, m.rot, m.vel);
		}
		if (EXIT.size() > 64) EXIT.clear();
		EXIT.put(sid, new long[]{l.getGameTime(), com.yourname.radaraddon.ship.TaovStepWatch.count(sid), m.type});
	}

	/** EXIT_WATCH ticks after a figure: how many physics steps TAOV dropped (no thrust, no anti-gravity), traced when any. */
	private static void watchExit(ServerLevel l, long sid, long now) {
		long[] e = EXIT.get(sid);
		if (e == null || now - e[0] < EXIT_WATCH) return;
		EXIT.remove(sid);
		long dropped = com.yourname.radaraddon.ship.TaovStepWatch.count(sid) - e[1];
		if (dropped <= 0) return;
		String name = AceManeuver.NAME[(int) Math.max(0, Math.min(AceManeuver.TYPES - 1, e[2]))];
		RadarAddonMod.LOGGER.warn("Ace ship {}: TAOV dropped {} physics steps in the {} ticks after {}", sid, dropped, EXIT_WATCH, name);
		AceTrace.event(l, sid, "TAOV dropped " + dropped + " physics steps after " + name);
	}

	/** Hull nose in the world (local +Z, the aircraft convention). */
	private static Vec3 nose(Object ship) {
		return local(ship, 0, 0, 1);
	}

	/** A hull-local direction in the world (+X: the wing the trace draws the ribbon along). */
	private static Vec3 local(Object ship, double x, double y, double z) {
		Quaterniond q = VsPhysics.rotation(ship);
		if (q == null) return new Vec3(x, y, z);
		Vector3d n = q.transform(new Vector3d(x, y, z));
		return new Vec3(n.x, n.y, n.z);
	}

	static String foeKind(Object foe) {
		return foe instanceof Entity ? "player" : "vs";
	}

	/** The foe's name for the trace: the player's, else the blueprint TAOV carries on the hull now (noxes2 …), else its stored label. */
	static String foeLabel(ServerLevel l, Object foe) {
		if (foe instanceof Entity e) return e.getName().getString();
		long id = foe == null ? 0 : VS2ReflectionHelper.getShipId(foe);
		if (id <= 0) return "";
		String live = com.yourname.radaraddon.ai.AiInfoName.of(foe);
		return live.isEmpty() ? DsNoxesSpar.label(l, id) : live;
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

	/** Guns at the foe when it sits inside GUN_CONE of the nose within gun range; magazines kept stocked as for gunships. */
	private static void guns(ServerLevel l, long sid, Object ship, Vec3 pos, Vec3 nose, Object foe) {
		Vec3 fp = foePos(foe);
		if (fp == null) return;
		Vec3 rel = fp.subtract(pos);
		double dist = rel.length();
		if (dist > 500 || dist - bodyRadius(ship) - bodyRadius(foe) < GUN_MIN_GAP || nose.dot(rel.scale(1 / dist)) < GUN_CONE) return;
		long now = l.getGameTime();
		if (now >= STOCKED.getOrDefault(sid, 0L)) {
			if (STOCKED.size() > 256) STOCKED.clear();
			STOCKED.put(sid, now + 100);
			com.yourname.radaraddon.deadlystrike.DsMountedGuns.stock(l, ship, 16);
		}
		com.yourname.radaraddon.deadlystrike.DsMountedGuns.fire(l, ship, sid, gunLead(pos, fp, foeVel(foe, fp)), GUN_CONE);
	}

	/** Gun lead point: the foe moved on by its flight time for a round at about 15 blocks/tick. */
	static Vec3 gunLead(Vec3 pos, Vec3 fp, Vec3 fv) {
		return fv == null ? fp : fp.add(fv.scale(fp.distanceTo(pos) / 300.0));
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

	/** A taunt in chat, at most one every 15 s per hull. */
	private static void radio(ServerLevel l, long sid, int type, long now) {
		if (now - RADIO.getOrDefault(sid, -1000L) < 300) return;
		if (RADIO.size() > 256) RADIO.clear();
		RADIO.put(sid, now);
		String[] lines = LINES[type];
		String line = lines[(int) Math.floorMod(now / 5, (long) lines.length)];
		l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§6[无线电] 「" + CampaignAce.CALLSIGN + "」：§f" + line), false);
	}

	private static double smooth(double x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}

	private static Vec3 rotY(Vec3 v, double a) {
		double c = Math.cos(a), s = Math.sin(a);
		return new Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload e) {
		if (!(e.getLevel() instanceof ServerLevel)) return;
		ACTIVE.clear();
		READY.clear();
		LAST.clear();
		RADIO.clear();
		STOCKED.clear();
		TICKED.clear();
		TUNED.clear();
		FLOORED.clear();
		LAUNCHED.clear();
		STEERING.clear();
		RIVAL.clear();
		HEADON.clear();
		NATIVE.clear();
		LOGGED.clear();
		AceTrace.close();
	}
}
