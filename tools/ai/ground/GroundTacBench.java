import com.yourname.radaraddon.ai.ground.GroundBench;
import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundDriveOutput;
import com.yourname.radaraddon.ai.ground.GroundDriver;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundNavBridge;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.gun.GroundGunFrame;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMath;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;
import com.yourname.radaraddon.ai.ground.tac.GroundBallistics;
import com.yourname.radaraddon.ai.ground.tac.GroundCrewPort;
import com.yourname.radaraddon.ai.ground.tac.GroundSmokeField;
import com.yourname.radaraddon.ai.ground.tac.GroundSmokeSight;
import com.yourname.radaraddon.ai.ground.tac.GroundDrivable;
import com.yourname.radaraddon.ai.ground.tac.GroundGunPort;
import com.yourname.radaraddon.ai.ground.tac.GroundLos;
import com.yourname.radaraddon.ai.ground.tac.GroundMode;
import com.yourname.radaraddon.ai.ground.tac.GroundNavPort;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundPicture;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;
import com.yourname.radaraddon.ai.ground.tac.GroundRcwsAim;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.ai.ground.tac.GroundSightBudget;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.ai.ground.tac.GroundTactician;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.vehicle.wheel.WheelCommand;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * GV-4 对局台：GV-INT 的真车闭环（GroundNavPilot → GroundNavBridge → GroundDriver → WheelVehicleSolver，GV-3 质量表）之上加 L5 感知 +
 * L6 战术（{@link GroundTactician}）与真实 GV-3 火控（{@link GroundGunnery}，炮塔 / 装填 / CBC 弹道由本台实现 {@link GroundTurretPort}），
 * 对手 = 脚本"玩家"（步行 / 在车里 / 低空直升机 / 躲掩体 / 豁免）。输出 "M 场景 指标 值" 行给 {@code tools/ai/test_ground_tac.py}；
 * {@code --replay=DIR} 写 GV-2 格式回放 JSON（含 GV-4 扩展字段，格式见 docs/ai/assets/ground_nav/replay-format.md）。
 * 用法：java GroundTacBench [all|scenarios|unit] [只跑的场景,逗号分隔] [--replay=DIR] [--replay-all] [--frame=N]
 */
public final class GroundTacBench {
	static final double DT = 0.05;
	static String replayDir = null;
	static int frameEvery = 4;
	/** Write a replay for every scenario run (not only the replay ones): diagnosis with --only. */
	static boolean replayAll;
	/** GV-17 training: "--rules=key=value;key=value" sets public fields of the tanks' GroundTacRules (tools/ai/tac_train.py sweeps them). */
	static String rulesOverride = null;
	/** GV-17 training: "--train" adds enemy gunner seeds 4..9 to the GV-13 duels (54 instead of 18; the regression suite keeps 1..3). */
	static boolean trainSeeds;
	/** GV-18 AI-vs-AI duels: "--rulesB=…" sets the rules of team 2 (team 1 takes --rules=); unset = the defaults. */
	static String rulesOverrideB = null;

	/** GV-17: applies {@link #rulesOverride} to {@code r} by reflection (double / int / boolean / long fields). */
	static void override(GroundTacRules r) {
		override(r, rulesOverride);
	}

	static void override(GroundTacRules r, String spec) {
		if (spec == null || spec.isEmpty()) return;
		for (String kv : spec.split(";")) {
			int eq = kv.indexOf('=');
			if (eq <= 0) continue;
			try {
				java.lang.reflect.Field f = GroundTacRules.class.getField(kv.substring(0, eq).trim());
				String v = kv.substring(eq + 1).trim();
				Class<?> ty = f.getType();
				if (ty == double.class) f.setDouble(r, Double.parseDouble(v));
				else if (ty == int.class) f.setInt(r, Integer.parseInt(v));
				else if (ty == long.class) f.setLong(r, Long.parseLong(v));
				else if (ty == boolean.class) f.setBoolean(r, Boolean.parseBoolean(v));
				else throw new IllegalArgumentException("field type " + ty);
			} catch (ReflectiveOperationException | RuntimeException e) {
				throw new IllegalArgumentException("--rules " + kv + ": " + e, e);
			}
		}
	}

	// ------------------------------------------------------------------ scripted target
	static final class Tgt {
		long id;
		int kind;
		double radius, height, agl;
		Mover mover;
		boolean exempt, appears;
		double appearAt, vanishAt = Double.POSITIVE_INFINITY;
		double x, y, z, vx, vz, heading;
		int hits;
		/** GV-11 armed target: from {@code fireFrom} s it fires every {@code fireEvery} ticks at the nearest live tank it sees (terrain + smoke), {@code damage} health a hit. */
		double fireFrom = Double.POSITIVE_INFINITY, damage, fireRange = 450.0;
		int fireEvery, turretShots;
		/** GV-11: smoke salvos the target throws toward its shooter when hit (10 s apart). */
		int smokeOnHit;
		/**
		 * GV-13 duels: hits that destroy it (0 = never; it stops firing and leaves the field) and the gunner model — {@code hitP} > 0: a shot
		 * hits with probability hitP × range factor (1.2 − r/500, 0.3..1) × e^(−crossing speed / 6 m/s) (a moving tank is harder to hit;
		 * only the turret showing ×0.35), from a seeded generator; 0 = the GV-11 gunner (always hits what it sees, turret-only one in three).
		 */
		int killHits;
		double hitP, killedT = -1;
		/** GV-15: damage taken in kill units (a T-72 round 1, an autocannon round 0.1 on a hull, a missile 1.5). */
		double dmg;
		java.util.Random gunner;
		double lastSmokeT = -1e9, firstSmokeT = -1;
		/** GV-14 vision: how hard it is to see (crouching in a bush ≈ 0.1), the last tick it fired (heard / flash), the tick it was reported (intel). */
		double conceal = 1.0;
		long lastFireTick = Long.MIN_VALUE, reportTick = -1;
		/** GV-18: the AI tank this target stands for in an AI-vs-AI duel (its place read from the tank each tick); −1 = scripted. */
		int tankIdx = -1;

		Tgt(long id, int kind, double radius, double height, Mover mover) {
			this.id = id;
			this.kind = kind;
			this.radius = radius;
			this.height = height;
			this.mover = mover;
		}

		boolean present(double time) {
			return time >= appearAt && time < vanishAt;
		}

		void at(double time, SynthTerrain t, double[] mv) {
			mover.at(time, mv);
			x = mv[0];
			z = mv[1];
			vx = mv[2];
			vz = mv[3];
			if (Math.hypot(vx, vz) > 0.1) heading = Math.atan2(vx, vz);
			double g = t.trueHeight(x, z);
			if (Double.isNaN(g)) g = 64.0;
			y = g + agl + height * 0.5;
		}

		/** Distance from a point to the target box (0 inside): foot = cylinder-ish box, vehicle = oriented box. */
		double dist(double px, double py, double pz) {
			double dx = px - x, dy = py - y, dz = pz - z;
			double fx = Math.sin(heading), fz = Math.cos(heading);
			double along = dx * fx + dz * fz, across = dx * fz - dz * fx;
			double hl = kind == GroundTrack.FOOT ? radius : radius, hw = kind == GroundTrack.FOOT ? radius : radius * 0.5;
			double ex = Math.max(0, Math.abs(across) - hw), ey = Math.max(0, Math.abs(dy) - height * 0.5), ez = Math.max(0, Math.abs(along) - hl);
			return Math.sqrt(ex * ex + ey * ey + ez * ez);
		}
	}

	// ------------------------------------------------------------------ scenario
	static final class Scen {
		final String name;
		SynthTerrain terrain;
		final List<double[]> tanks = new ArrayList<>();   // x, z, navHeading
		final List<Tgt> targets = new ArrayList<>();
		int platoon;
		double timeLimit = 90.0;
		double homeX = -30, homeZ = 60;
		double marchX = Double.NaN, marchZ = Double.NaN;
		GroundRoadGraph roads;
		int immobileTank = -1;
		double immobileAt = Double.NaN;
		/** GV-11: the crew can fix the track; the track break is a hit from the first target (bearing, health); smoke salvos (−1 = rules default). */
		boolean canRepair, immobileByHit;
		int smokeCharges = -1;
		double startHp = 1.0;
		boolean replay;
		/** GV-7: seed of a start-pose jitter (±0.3 m per tank, deterministic); 0 = none. */
		long jitter;
		/**
		 * GV-14: every target is reported to the tanks once when it appears (campaign / test intel: "enemy over there", within
		 * {@code intelErr} m) — the GV-4…13 scenarios test tactics given that; the vis_* scenarios turn it off and test the eyes and ears.
		 */
		boolean intel = true;
		double intelErr = 0.0;
		/** GV-21 P3: the report repeated every intelEvery s (the campaign's running reports / the town's soldiers); 0 = once. */
		double intelEvery;
		/** GV-21 shared vision: a town soldier sees target 0 from shareFrom to shareTo s and reports it every tick (SiegeSightings.REPORT_ERR 4 m). */
		double shareFrom = Double.NaN, shareTo = Double.NaN;
		/** GV-15: the tanks are IFVs (heavy RCWS: autocannon + missiles, {@code GroundTacRules.ifv()}). */
		boolean ifv;
		/** GV-20: the IFVs are the wheeled IFV ({@code GroundModel.IFV_W}, car hull; the nav map stays T-72 as in the game). */
		boolean car;
		/**
		 * GV-18 (user 11-04 "对峙时间太久了 两边就纯蹲坑"): the team of each tank (1 / 2) — an AI-vs-AI duel: each tank is also a target of the
		 * other team (it dies after {@code teamKillHits} rounds), both sides under the real tactics; null = the scripted-target scenarios.
		 */
		int[] teams;
		int teamKillHits = 4;
		/** GV-18: varies the guns' dispersion seeds (the AI-vs-AI duels have no scripted gunner to seed). */
		long seed;
		/** GV-21 P3: a platoon against scripted gunners - the run ends 2 s after one side is gone (all armed targets or all our hulls). */
		boolean groupEnd;

		Scen(String name) {
			this.name = name;
		}

		Scen tank(double x, double z, double h) {
			tanks.add(new double[] {x, z, h});
			return this;
		}

		Scen target(Tgt t) {
			targets.add(t);
			return this;
		}
	}

	static Tgt foot(long id, Mover m) {
		return new Tgt(id, GroundTrack.FOOT, 0.4, 1.8, m);
	}

	static Tgt vehicle(long id, Mover m) {
		return new Tgt(id, GroundTrack.VEHICLE, 3.5, 3.0, m);
	}

	static Tgt heli(long id, double agl, Mover m) {
		Tgt t = new Tgt(id, GroundTrack.HELI, 4.0, 3.0, m);
		t.agl = agl;
		return t;
	}

	static Mover still(double x, double z) {
		return new Mover("player", 0.5, 0.0, 0.0, x, z, x, z);
	}

	static List<Scen> scenarios() {
		List<Scen> l = new ArrayList<>();
		Scen s;
		// 1 single tank, still person 300 m east
		s = new Scen("tac_still_1");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(270, 60)));
		l.add(s);
		// 2 person crossing at 5 m/s
		s = new Scen("tac_moving_1");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, new Mover("player", 0.5, 5.0, 0.0, 250, -30, 250, 150, 250, -30, 250, 150)));
		l.add(s);
		// 3 person behind a wall (3 m high SOLID, 20 m long): no shot without a line of sight, reposition to get one
		l.add(cover("tac_cover_1", 0));
		// 4 player in a vehicle, 8 m/s along z at x = 300
		s = new Scen("tac_vehicle_1");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(vehicle(1, new Mover("ship", 4.0, 8.0, 0.0, 300, -60, 300, 180, 300, -60, 300, 180)));
		l.add(s);
		// 5 two tanks vs a still person: the follower flanks
		s = new Scen("tac_platoon2_flank");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).tank(-45, 60, ScenarioLib.EAST).target(foot(1, still(270, 60)));
		s.platoon = 1;
		s.timeLimit = 120.0;
		s.replay = true;
		l.add(s);
		// 6 four tanks march along a road; a vehicle appears off the road
		l.add(march("tac_platoon4_march", 0));
		// 7 hull-down: a 1.5 m crest 60 m ahead of the tank (its own spot sees the target but is not covered: beyond hullCoverMax); the spot
		// 25 m ahead hides the running gear behind the crest with the gun still clearing it
		s = new Scen("tac_hulldown");
		s.terrain = ScenarioLib.std().ridgeX(10, 1.5, 12);
		s.tank(-50, 60, ScenarioLib.EAST).target(foot(1, still(290, 60)));
		s.timeLimit = 90.0;
		s.replay = true;
		l.add(s);
		// 8 shoot and scoot: 3 shots then a new position, repeatedly
		s = new Scen("tac_scoot");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(270, 60)));
		s.timeLimit = 110.0;
		l.add(s);
		// 9 lost target: the person walks behind a hill out of sight; search the last position, give up
		s = new Scen("tac_lost_search");
		s.terrain = ScenarioLib.std().ridgeX(200, 10, 20);   // 10 m ridge, max slope 17° (passable); hides the far side
		Tgt lost = foot(1, new Mover("player", 0.5, 6.0, 12.0, 150, 60, 230, 60, 250, 60));
		lost.vanishAt = 40.0;
		s.tank(-30, 60, ScenarioLib.EAST).target(lost);
		s.timeLimit = 150.0;   // GV-14: the search drives round the last position (vision) before giving up
		l.add(s);
		// 10 a belt shot off at 12 s: fight from the spot
		s = new Scen("tac_immobile");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(260, 60)));
		s.immobileTank = 0;
		s.immobileAt = 12.0;
		l.add(s);
		// 11 target beyond flat reach (420 m); a 15 m hill beside the tank extends it
		s = new Scen("tac_highground");
		s.terrain = new SynthTerrain(-128, -96, 640, 320, ScenarioLib.FORD).ridgeX(0, 15, 24);
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(390, 60)));
		s.timeLimit = 120.0;
		l.add(s);
		// 12 exempt player (not a candidate at all) 200 m away: patrol, no track, no shot
		s = new Scen("tac_exempt");
		s.terrain = ScenarioLib.std();
		Tgt ex = foot(1, still(170, 60));
		ex.exempt = true;
		s.tank(-30, 60, ScenarioLib.EAST).target(ex);
		s.timeLimit = 40.0;
		l.add(s);
		// 13 helicopter high (120 m): not a target; 14 low (25 m, 200 m out): engaged
		s = new Scen("tac_heli_high");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(heli(1, 120.0, new Mover("heli", 4.0, 10.0, 0.0, 220, -40, 220, 160, 220, -40)));
		s.timeLimit = 40.0;
		l.add(s);
		s = new Scen("tac_heli_low");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(heli(1, 25.0, new Mover("heli", 4.0, 10.0, 0.0, 170, -40, 170, 160, 170, -40)));
		s.timeLimit = 60.0;
		l.add(s);
		// 15 a mate standing in the lane to the target: no shot through it
		s = new Scen("tac_platoon2_lane");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).tank(10, 61, ScenarioLib.EAST).target(foot(1, still(250, 60)));
		s.platoon = 1;
		s.timeLimit = 90.0;
		l.add(s);
		// GV-11 16 track broken at 12 s, the crew fixes it (15 s of work) and the tank fights on
		s = new Scen("tac_repair");
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(260, 60)));
		s.immobileTank = 0;
		s.immobileAt = 12.0;
		s.canRepair = true;
		s.timeLimit = 70.0;
		l.add(s);
		// GV-11 17 the hull that shot the track keeps firing every 2.5 s: without smoke every hit stops the repair; a screen blinds it
		s = new Scen("tac_smoke_repair");
		s.terrain = ScenarioLib.std();
		Tgt gunner = vehicle(1, still(230, 60));
		armed(gunner, 12.0, 50, 0.03);
		s.tank(-30, 60, ScenarioLib.EAST).target(gunner);
		s.immobileTank = 0;
		s.immobileAt = 12.0;
		s.immobileByHit = true;
		s.canRepair = true;
		s.timeLimit = 70.0;
		s.replay = true;
		l.add(s);
		// GV-11 17b the same gun and no smoke aboard: the crew cannot work under fire (a hit stops it), the hull holds and fights
		s = new Scen("tac_repair_underfire");
		s.terrain = ScenarioLib.std();
		Tgt gunner2 = vehicle(1, still(230, 60));
		armed(gunner2, 12.0, 50, 0.03);
		s.tank(-30, 60, ScenarioLib.EAST).target(gunner2);
		s.immobileTank = 0;
		s.immobileAt = 12.0;
		s.immobileByHit = true;
		s.canRepair = true;
		s.smokeCharges = 0;
		s.timeLimit = 70.0;
		l.add(s);
		// GV-11 17c the enemy hull smokes toward us whenever it is hit (twice): fire into the smoke, move out of its shadow, keep hitting
		s = new Scen("tac_enemy_smoke");
		s.terrain = ScenarioLib.std();
		Tgt smoker = vehicle(1, still(230, 60));
		armed(smoker, 4.0, 60, 0.05);
		smoker.smokeOnHit = 2;
		s.tank(-30, 60, ScenarioLib.EAST).target(smoker);
		s.timeLimit = 90.0;
		s.replay = true;
		l.add(s);
		// GV-11 17d an armed hull at 260 m: the nose held about 30° off the threat bearing while standing and firing
		s = new Scen("tac_angle");
		s.terrain = ScenarioLib.std();
		Tgt duel = vehicle(1, still(230, 60));
		armed(duel, 4.0, 60, 0.02);
		s.tank(-30, 60, ScenarioLib.EAST).target(duel);
		s.timeLimit = 60.0;
		l.add(s);
		// GV-11 17e half-wrecked on a 4-block crest (2-block steps, passable) facing a heavy gun: it backs down the reverse slope, front to the gun
		s = new Scen("tac_reverse");
		s.terrain = ScenarioLib.std().setHeight(-28, 30, -26, 90, 65).setHeight(-26, 30, -24, 90, 66).setHeight(-24, 30, -22, 90, 67)
				.setHeight(-22, 30, -18, 90, 68).setHeight(-18, 30, -16, 90, 67).setHeight(-16, 30, -14, 90, 66).setHeight(-14, 30, -12, 90, 65);
		Tgt heavy = vehicle(1, still(230, 60));
		armed(heavy, 2.0, 60, 0.1);
		s.tank(-20, 60, ScenarioLib.EAST).target(heavy);
		s.smokeCharges = 0;
		s.startHp = 0.5;
		s.timeLimit = 60.0;
		s.replay = true;
		l.add(s);
		// GV-11 18 a heavy gun out-ranges the tank in the open: badly hurt → smoke, withdraw behind the 6 m ridge 45 m back, then fight again
		l.add(breakScen("tac_break", -1));
		// GV-11 19 the same with no smoke aboard: the cover alone has to save it
		l.add(breakScen("tac_break_dry", 0));
		// GV-11 (user 11-02: MC terrain rises in 1 m block steps): the hull-down crest and the high-ground hill as whole-block stairs
		s = new Scen("tac_hulldown_blocky");
		s.terrain = ScenarioLib.std().ridgeX(10, 2.6, 12).blocky();   // a 2-block crest (a 1-block one cannot hide the 1.2 m running gear)
		s.tank(-50, 60, ScenarioLib.EAST).target(foot(1, still(290, 60)));
		s.timeLimit = 90.0;
		l.add(s);
		s = new Scen("tac_highground_blocky");
		s.replay = true;
		s.terrain = new SynthTerrain(-128, -96, 640, 320, ScenarioLib.FORD).ridgeX(0, 15, 24).blocky();
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(390, 60)));
		s.timeLimit = 120.0;
		l.add(s);
		// GV-7: the same fights from starts jittered by ±0.3 m (the bench is chaotic: after TR-6 the 4-tank march met mates in 6 of 10 jittered
		// starts; seeds 1 / 5 / 10 collided 577 / 81 / 722 ticks before GV-7, the wall fight with seed 4 parked blind before the on-spot rule)
		for (long j : new long[] {1, 5, 10}) l.add(march("tac_platoon4_march_j" + j, j));
		l.add(cover("tac_cover_1_j4", 4));
		// GV-12 (user 11-03 "巷战里主动性很低，不肯主动出击，喜欢爬窝"): a town of 30 m blocks, 10 m high, 10 m streets; the enemy hull stands in
		// an east-west street the tank does not see from where it starts — it has to drive into a street with a line along it and fight
		l.add(urban("tac_urban", vehicle(1, still(185, 105)), 0));
		l.add(urban("tac_urban_j3", vehicle(1, still(185, 105)), 3));
		// the same with an armed hull (it fires at what it sees): getting into its street means a duel, and the tank still has to go
		Tgt hull = vehicle(1, still(185, 105));
		armed(hull, 2.0, 80, 0.05);
		l.add(urban("tac_urban_duel", hull, 0));
		// a person on foot in a side street (N-S street x 150..160): only a short corridor sees them
		l.add(urban("tac_urban_foot", foot(1, still(155, 135)), 0));
		l.add(shared("tac_shared_cross", true));   // GV-21
		// GV-21 (user 11-13 "打墙压制"): a man in the open 280 m out walks behind the 3 m wall at 23 s and stays there - HE into the wall
		{
			Scen sp = cover("tac_suppress", 0);
			sp.targets.clear();
			sp.target(foot(1, new Mover("player", 0.5, 2.0, 6.0, 252, 25, 255, 60)));
			sp.timeLimit = 90.0;
			sp.replay = true;
			l.add(sp);
		}
		l.add(shared("tac_shared_cross_off", false));
		// round a corner: the person stands 25 m down the side street from the crossing the tank drives into — the shot is at 25–35 m,
		// under the 60 m firing-position range (before GV-12 the fire permission needed 60 m: it drove away to a spot 64 m out first)
		// 10 m streets: the 5 m wide T-72 has a 2.5 m drivable band (GV-2 clearance 3.75 m) and crawls at 1–3 m/s — the way to a street
		// mouth takes far longer than the straight-line estimate (before GV-12 the re-search swapped street mouths mid-way)
		Scen narrow = urban("tac_urban_narrow", vehicle(1, still(185, 105)), 0);
		narrow.terrain = town(10);
		narrow.timeLimit = 150.0;
		l.add(narrow);
		// GV-13 (user 11-03 "窄街…履带在一定速度上能碾压一点方块清除障碍"): the 12 m town with garden fences (1.5 m, one layer) two blocks in
		// from the houses along every north-south street — 6 m between the fences, no room for the 5 m hull by the clearance rule — and a
		// garden wall across the x 149..161 street, the east-west streets closed at the town's edge; only a tank that knows its tracks
		// crush them gets into the town
		Scen crush = urban("tac_urban_crush", vehicle(1, still(185, 105)), 0);
		for (int x : new int[] {55, 105, 155}) {
			for (int[] zr : new int[][] {{-30, 19}, {31, 59}, {71, 99}, {111, 139}, {151, 170}}) {
				crush.terrain.crushWall(x - 4, zr[0], x - 3, zr[1], 1.5, 1.0).crushWall(x + 3, zr[0], x + 4, zr[1], 1.5, 1.0);
			}
		}
		crush.terrain.crushWall(149, 45, 161, 46, 2.0, 1.0);
		// the east-west streets end in houses (no way round the outside into the target's street)
		for (int z : new int[] {25, 65, 105, 145}) crush.terrain.setHeight(10, z - 6, 12, z + 6, 74.0).setHeight(208, z - 6, 210, z + 6, 74.0);
		// and a three-layer wall across the x 99..111 street that needs 15 m/s (more than crushNeedMax): planned round, not into
		crush.terrain.crushWall(99, 44, 111, 47, 2.0, 15.0);
		crush.timeLimit = 150.0;
		l.add(crush);
		// GV-13 duels (user 11-03 "继续模拟 提升 ai 聪明程度"): an enemy T-72 that dies after 4 hits and kills us with 4 (0.25 a hit),
		// reloading 4 s, gunner 80 % at rest (range, our crossing speed and a hull-down silhouette lower it), seeded; open ground, a crest
		// that offers hull-down, the town. Outcome 1 = it died first
		for (int seed = 1; seed <= (trainSeeds ? 9 : 3); seed++) {
			l.add(duel("tac_duel_open_s" + seed, ScenarioLib.std(), -30, 60, ScenarioLib.EAST, 230, 60, seed, false));
			l.add(duel("tac_duel_ridge_s" + seed, ScenarioLib.std().ridgeX(10, 1.5, 12), -50, 60, ScenarioLib.EAST, 230, 60, seed, false));
			l.add(duel("tac_duel_urban_s" + seed, town(), 55, -50, ScenarioLib.NORTH, 185, 105, seed, false));
			// a better enemy: 3 s reload, 3 hits kill us, 85 % — standing and trading shots loses; how it moves and covers decides
			l.add(duel("tac_hard_open_s" + seed, ScenarioLib.std(), -30, 60, ScenarioLib.EAST, 230, 60, seed, true));
			l.add(duel("tac_hard_ridge_s" + seed, ScenarioLib.std().ridgeX(10, 1.5, 12), -50, 60, ScenarioLib.EAST, 230, 60, seed, true));
			l.add(duel("tac_hard_urban_s" + seed, town(), 55, -50, ScenarioLib.NORTH, 185, 105, seed, true));
			// GV-20: the same fight in 10 m streets — the effective street width the GV-12 town had before the nav map stopped blocking the cell
			// at a wall's foot (GV-20 one-sided cliff rule): the room where a hit tank finds no nearby fire position and falls back to the
			// approach search (GV-18)
			l.add(duel("tac_hard_urban10_s" + seed, town(10), 55, -50, ScenarioLib.NORTH, 185, 105, seed, true));
		}
		// GV-18 (user 11-04 "对峙时间太久了 两边就纯蹲坑 … ai要学会主动出击"): two T-72s, both under the real tactics — open ground, a crest
		// in front of each side (both can go hull-down), the town; each with the sides swapped (team 1 = west / east) for the training
		for (int seed = 1; seed <= (trainSeeds ? 9 : 3); seed++) {
			l.add(mirror("mir_open_s" + seed, ScenarioLib.std(), -30, 60, ScenarioLib.EAST, 230, 60, ScenarioLib.WEST, seed));
			l.add(mirror("mir_ridge_s" + seed, ScenarioLib.std().ridgeX(10, 1.5, 12).ridgeX(190, 1.5, 12), -30, 60, ScenarioLib.EAST, 230, 60,
					ScenarioLib.WEST, seed));
			l.add(mirror("mir_urban_s" + seed, town(), 55, -50, ScenarioLib.NORTH, 155, 195, ScenarioLib.SOUTH, seed));
			if (!trainSeeds && seed == 3) {
				// GV-20: the town seed where both hulls end at 25 % and one would hide for good for want of a hull-down spot (hurtHideMax)
				l.add(mirror("mir_urban_s5", town(), 55, -50, ScenarioLib.NORTH, 155, 195, ScenarioLib.SOUTH, 5));
			}
			if (trainSeeds) {
				l.add(mirror("mir_open_x" + seed, ScenarioLib.std(), 230, 60, ScenarioLib.WEST, -30, 60, ScenarioLib.EAST, seed));
				l.add(mirror("mir_ridge_x" + seed, ScenarioLib.std().ridgeX(10, 1.5, 12).ridgeX(190, 1.5, 12), 230, 60, ScenarioLib.WEST, -30, 60,
						ScenarioLib.EAST, seed));
				l.add(mirror("mir_urban_x" + seed, town(), 155, 195, ScenarioLib.SOUTH, 55, -50, ScenarioLib.NORTH, seed));
			}
		}
		// GV-21 P3 (user 11-14 "坦克之间的协同"): three T-72s against one hard gunner (a player's tank: it can shoot one at a time), against
		// three spread 40 m apart (open, a crest in front of each side, the town), and three against three AI T-72s
		// (the suite runs the gated ones - grp3v3_open_s1, grp3v3_urban_s1..s9 (GV-21 P4: judged on all nine; s4: the kill in the smoke),
		// tm3_open_s1 (GV-21 P4: the AI-vs-AI fight where a mate's report fired into the smoke without the own-sighting rule); --train all)
		for (int seed = 1; seed <= (trainSeeds ? 9 : 2); seed++) {
			double[][] three = {{-30, 60}, {-45, 40}, {-45, 80}};
			if (!trainSeeds) {
				if (seed == 1) l.add(group("grp3v3_open_s1", ScenarioLib.std(), three, ScenarioLib.EAST, new double[][] {{230, 20}, {240, 60}, {230, 100}}, 1, false));
				if (seed == 1) l.add(teamFight("tm3_open_s1", ScenarioLib.std(), three, ScenarioLib.EAST, new double[][] {{230, 60}, {245, 80}, {245, 40}}, ScenarioLib.WEST, 1));
				for (int us : seed == 1 ? new int[] {1, 3, 5, 7, 9} : new int[] {2, 4, 6, 8}) {
					l.add(group("grp3v3_urban_s" + us, town(), new double[][] {{55, -50}, {55, -65}, {55, -80}}, ScenarioLib.NORTH,
							new double[][] {{185, 105}, {130, 145}, {80, 65}}, us, false));
				}
				continue;
			}
			l.add(group("grp3v1_open_s" + seed, ScenarioLib.std(), three, ScenarioLib.EAST, new double[][] {{230, 60}}, seed, true));
			l.add(group("grp3v3_open_s" + seed, ScenarioLib.std(), three, ScenarioLib.EAST, new double[][] {{230, 20}, {240, 60}, {230, 100}}, seed, false));
			l.add(group("grp3v3_ridge_s" + seed, ScenarioLib.std().ridgeX(10, 1.5, 12).ridgeX(190, 1.5, 12), three, ScenarioLib.EAST,
					new double[][] {{230, 20}, {240, 60}, {230, 100}}, seed, false));
			l.add(group("grp3v3_urban_s" + seed, town(), new double[][] {{55, -50}, {55, -65}, {55, -80}}, ScenarioLib.NORTH,
					new double[][] {{185, 105}, {130, 145}, {80, 65}}, seed, false));
			// one hard gunner in a street of the town (tac_urban_duel's spot): the platoon comes in down one street
			l.add(group("grp3v1_urban_s" + seed, town(), new double[][] {{55, -50}, {55, -65}, {55, -80}}, ScenarioLib.NORTH,
					new double[][] {{185, 105}}, seed, true));
			l.add(teamFight("tm3_open_s" + seed, ScenarioLib.std(), three, ScenarioLib.EAST, new double[][] {{230, 60}, {245, 80}, {245, 40}}, ScenarioLib.WEST, seed));
			l.add(teamFight("tm3_urban_s" + seed, town(), new double[][] {{55, -50}, {105, -50}, {155, -50}}, ScenarioLib.NORTH,
					new double[][] {{55, 195}, {105, 195}, {155, 195}}, ScenarioLib.SOUTH, seed));
		}
		Scen corner = urban("tac_urban_corner", foot(1, still(130, 105)), 0);
		corner.tanks.clear();
		corner.tank(105, 70, ScenarioLib.NORTH);
		corner.homeX = 105;
		corner.homeZ = 70;
		corner.timeLimit = 60.0;
		l.add(corner);
		// GV-14 vision (user 11-03 "给他做视觉系统，难度只做最高"): no intel — only what the crew sees and hears. The tank faces east; the
		// "hold" ones cannot drive (a patrol turns the hull and its view cones round at random), the turret still scans and turns
		l.add(vis("vis_front", foot(1, still(220, 60)), 30.0, false));                                  // 250 m ahead: the gunner's sight
		l.add(vis("vis_behind", foot(1, still(-150, 60)), 40.0, true));                                 // 120 m behind, still, silent: never seen
		l.add(vis("vis_behind_fire", armed(foot(1, still(-150, 60)), 10.0, 100, 0.02), 45.0, true));    // the same, firing from 10 s: heard, turned on
		Tgt bush = foot(1, still(143.2, 160));                                                          // 200 m, 30° off the bow, crouched in a bush
		bush.conceal = 0.1;
		l.add(vis("vis_bush", bush, 40.0, true));
		l.add(vis("vis_open30", foot(1, still(143.2, 160)), 40.0, true));                               // the same spot standing in the open
		l.add(vis("vis_engine", vehicle(1, new Mover("ship", 4.0, 6.0, 0.0, -280, 60, -75, 60)), 60.0, true));   // a hull driving up from behind
		// GV-15 IFV (user 11-03 "步战车 … 重型机炮武器站 … 发射导弹和机炮开火"): the heavy RCWS — autocannon at persons, missiles at hulls
		l.add(ifvScen("ifv_foot", foot(1, still(130, 60)), 40.0));                                                          // 160 m, standing
		l.add(ifvScen("ifv_runner", foot(1, new Mover("player", 0.5, 5.0, 0.0, 90, -20, 90, 140, 90, -20, 90, 140)), 40.0));   // 120 m, running across
		Tgt crossing = vehicle(1, new Mover("ship", 4.0, 5.0, 0.0, 170, -40, 170, 160, 170, -40));                          // 200 m, driving across
		crossing.killHits = 3;
		l.add(ifvScen("ifv_vehicle", crossing, 60.0));
		for (int seed = 1; seed <= 3; seed++) {
			Scen dl = duel("ifv_duel_s" + seed, ScenarioLib.std(), -30, 60, ScenarioLib.EAST, 200, 60, seed, false);   // the GV-13 enemy tank, 230 m
			dl.ifv = true;
			l.add(dl);
		}
		l.addAll(worldEncounters());
		return l;
	}

	/**
	 * GV-20 (user 11-05 "野外道路遭遇 / 城镇遭遇 / 首都遭遇"): encounters on worlds the real road and town generators built
	 * ({@code WorldScenes}, exported by the test into {@code -Dgw.dir}): the GV-13 enemy tank (armed, 4 hits) ahead on the road beyond the
	 * river bridge, beyond the ridge tunnel, at the far end of the steel truss sea bridge; in a town street near the middle; across the
	 * capital's round square. The tank (T-72; "_ifv": the wheeled IFV with its RCWS) starts on the road / main street heading along it,
	 * marches toward a point past the enemy and has the campaign's one intel report of it. None without the exported worlds.
	 */
	static List<Scen> worldEncounters() {
		List<Scen> l = new ArrayList<>();
		if (!WorldScenes.available()) return l;
		for (int seed = 1; seed <= worldSeeds; seed++)
		for (int v = 0; v < 2; v++) {
			boolean ifv = v == 1;
			String sfx = (ifv ? "_ifv" : "") + (seed > 1 ? "_s" + seed : "");
			int at = l.size();
			l.add(roadEnc("wenc_bridge" + sfx, "road-river", 4, 380, 560, 620, ifv, 150));
			l.add(roadEnc("wenc_tunnel" + sfx, "road-ridge", 1, 240, 520, 560, ifv, 150));
			l.add(roadEnc("wenc_truss" + sfx, "road-strait", 1, 40, 540, 565, ifv, 240));   // on the truss (its east joint: WorldScenes)
			WorldGrid.Street main = WorldGrid.streets("city-mc-river-hills").get(0);
			double[] tc = WorldGrid.city("city-mc-river-hills");
			double[] e = WorldScenes.nearestStreet("city-mc-river-hills", tc[0], tc[1]);
			l.add(townEnc("wenc_town" + sfx, "city-mc-river-hills", main, 12, e[0], e[1], ifv, 200));
			WorldGrid.Street cmain = WorldGrid.streets("city-capital").get(0);
			double[] cc = WorldGrid.city("city-capital");
			double rr = Math.max(8, cc[7] - 5);
			double[] ce = WorldScenes.nearestStreet("city-capital", cc[5] - Math.cos(cc[3]) * rr, cc[6] - Math.sin(cc[3]) * rr);
			l.add(townEnc("wenc_capital" + sfx, "city-capital", cmain, 12, ce[0], ce[1], ifv, 240));
			for (int k = at; k < l.size(); k++) l.get(k).seed = seed - 1;   // GV-20 training: the guns' dispersion (as the GV-18 duels)
			if (seed > 1) for (int k = at; k < l.size(); k++) l.get(k).targets.get(0).gunner = new Random(4242L * seed + 17);
		}
		return l;
	}

	/** GV-20: enemy gunner / dispersion seeds of the world encounters ({@code --worldSeeds=N}; the regression suite runs seed 1). */
	static int worldSeeds = 1;

	static Scen roadEnc(String name, String world, int lineId, int i0, int iEnemy, int iMarch, boolean ifv, double limit) {
		WorldGrid.Line ln = WorldScenes.line(world, lineId);
		SynthTerrain t = WorldScenes.crop(world, ln.x, ln.z, i0, iMarch, 96);
		Scen s = duel(name, t, ln.x[i0] + 0.5, ln.z[i0] + 0.5, WorldScenes.heading(ln.x, ln.z, i0), ln.x[iEnemy] + 0.5, ln.z[iEnemy] + 0.5, 1, false);
		s.marchX = ln.x[iMarch] + 0.5;
		s.marchZ = ln.z[iMarch] + 0.5;
		s.timeLimit = limit;
		s.ifv = ifv;
		s.car = ifv;
		return s;
	}

	static Scen townEnc(String name, String world, WorldGrid.Street main, int from, double ex, double ez, boolean ifv, double limit) {
		SynthTerrain t = WorldGrid.load(world, ScenarioLib.FORD);
		Scen s = duel(name, t, main.x[from] + 0.5, main.z[from] + 0.5, WorldScenes.heading(main.x, main.z, from), ex, ez, 1, false);
		s.marchX = ex;
		s.marchZ = ez;
		s.timeLimit = limit;
		s.ifv = ifv;
		s.car = ifv;
		return s;
	}

	/**
	 * GV-12 town: open ground (64) with a 200 × 200 m town (x 10..210, z −30..170): blocks 10 m high, streets 12 m wide — east-west at
	 * z 19..31, 59..71, 99..111, 139..151 and north-south at x 49..61, 99..111, 149..161. The tank starts south of the town in front of
	 * the x 49..61 street. 12 m, not 10: the T-72 is 5 m wide and the GV-2 clearance (half width + 0.75 m margin + half a cell = 3.75 m)
	 * leaves a 2.5 m drivable band in a 10 m street — the local sampler then creeps at ~1 m/s (bench 11-03, narrow-street driving is a
	 * separate GV-2 item on the card).
	 */
	static SynthTerrain town() {
		return town(12);
	}

	/** The same town with {@code w}-metre streets (centred on z 25, 65, 105, 145 and x 55, 105, 155). */
	static SynthTerrain town(int w) {
		SynthTerrain t = new SynthTerrain(-64, -96, 320, 320, ScenarioLib.FORD).setHeight(10, -30, 210, 170, 74.0);
		int a = w / 2;
		for (int z : new int[] {25, 65, 105, 145}) t.setHeight(10, z - a, 210, z - a + w, 64.0);
		for (int x : new int[] {55, 105, 155}) t.setHeight(x - a, -30, x - a + w, 170, 64.0);
		return t;
	}

	static Scen duel(String name, SynthTerrain terrain, double x, double z, double h, double ex, double ez, int seed, boolean hard) {
		Scen s = new Scen(name);
		s.terrain = terrain;
		Tgt e = vehicle(1, still(ex, ez));
		armed(e, 2.0, hard ? 60 : 80, hard ? 0.34 : 0.25);
		e.killHits = 4;
		e.hitP = hard ? 0.85 : 0.8;
		e.gunner = new Random(4242L * seed + 17);
		s.tank(x, z, h).target(e);
		s.homeX = x;
		s.homeZ = z;
		s.timeLimit = 120.0;
		s.replay = true;
		return s;
	}

	static Scen urban(String name, Tgt target, long jitter) {
		Scen s = new Scen(name);
		s.terrain = town();
		s.tank(55, -50, ScenarioLib.NORTH).target(target);
		s.homeX = 55;
		s.homeZ = -50;
		s.timeLimit = 120.0;
		s.jitter = jitter;
		s.replay = jitter == 0;
		return s;
	}

	static Tgt armed(Tgt g, double from, int every, double damage) {
		g.fireFrom = from;
		g.fireEvery = every;
		g.damage = damage;
		return g;
	}

	static Scen breakScen(String name, int smoke) {
		Scen s = new Scen(name);
		// the gun out-ranges the tank: every 2 s (5 s without smoke) 15 % a hit. Cover: with smoke a passable ridge (max slope 11°) 45 m
		// behind the tank (the crest is crossed in the open: smoke has to cover it); without smoke a 4 m wall 10-30 m north, 10 m toward the gun
		// (a 3 m one does not hide the 3.2 m T-72 from a 3 m eye)
		s.terrain = smoke < 0 ? new SynthTerrain(-160, -96, 416, 320, ScenarioLib.FORD).ridgeX(-75, 5, 14).blocky()   // 1 m steps, as in MC
				: new SynthTerrain(-160, -96, 416, 320, ScenarioLib.FORD).setHeight(-21, 70, -18, 90, 65).fill(-21, 70, -18, 90, GroundCell.SOLID);
		Tgt gun = vehicle(1, still(220, 60));
		armed(gun, 2.0, smoke < 0 ? 40 : 100, 0.15);
		s.tank(-30, 60, ScenarioLib.EAST).target(gun);
		s.smokeCharges = smoke;
		s.timeLimit = 80.0;
		s.replay = true;
		return s;
	}

	/** GV-15: one IFV at (-30, 60) facing east on open ground (one report of the target at the start, as the GV-4…13 scenarios). */
	static Scen ifvScen(String name, Tgt g, double limit) {
		Scen s = new Scen(name);
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(g);
		s.ifv = true;
		s.timeLimit = limit;
		s.replay = true;
		return s;
	}

	/** GV-14: a vision scenario — one tank at (-30, 60) facing east on open ground, no intel; {@code hold}: tracks off from the start. */
	/**
	 * GV-21 shared vision (user 11-12 "步兵和坦克ai共享视野"): a player walks west along the GV-12 town's street z 25 at 1.5 m/s and crosses
	 * the tank's street (x 55) between about 33 and 41 s; the tank stands 75 m south of that junction, nose north, no intel. "_shared":
	 * a town soldier sees the player all along and reports it (the tank turns to the reports and closes; it fires once it sees him).
	 */
	static Scen shared(String name, boolean share) {
		Scen s = new Scen(name);
		s.terrain = town();
		s.tank(55, -50, ScenarioLib.NORTH).target(foot(1, new Mover("player", 0.5, 1.5, 0.0, 110, 25, 0, 25)));
		s.intel = false;
		if (share) {
			s.shareFrom = 0.0;
			s.shareTo = 60.0;
		}
		s.timeLimit = 70.0;
		s.replay = true;
		return s;
	}
	
	static Scen vis(String name, Tgt g, double limit, boolean hold) {
		Scen s = new Scen(name);
		s.terrain = ScenarioLib.std();
		s.tank(-30, 60, ScenarioLib.EAST).target(g);
		s.intel = false;
		if (hold) {
			s.immobileTank = 0;
			s.immobileAt = 0.0;
		}
		s.timeLimit = limit;
		s.replay = true;
		return s;
	}

	static Scen cover(String name, long jitter) {
		Scen s = new Scen(name);
		s.terrain = ScenarioLib.std().fill(248, 48, 251, 73, GroundCell.SOLID);
		s.tank(-30, 60, ScenarioLib.EAST).target(foot(1, still(258, 60)));
		s.timeLimit = 120.0;
		s.jitter = jitter;
		return s;
	}

	static Scen march(String name, long jitter) {
		Scen s = new Scen(name);
		s.terrain = new SynthTerrain(-128, -96, 448, 320, ScenarioLib.FORD).fill(-64, 56, 300, 64, GroundCell.ROAD);
		s.tank(-60, 60, ScenarioLib.EAST).tank(-75, 60, ScenarioLib.EAST).tank(-90, 60, ScenarioLib.EAST).tank(-105, 60, ScenarioLib.EAST);
		s.platoon = 3;
		s.homeX = -60;
		s.marchX = 230;
		s.marchZ = 60;
		s.roads = new GroundRoadGraph();
		int a = s.roads.addVertex(-60, 60), b = s.roads.addVertex(120, 60), c = s.roads.addVertex(290, 60);
		s.roads.addEdge(a, b, null);
		s.roads.addEdge(b, c, null);
		Tgt tv = vehicle(1, still(300, 190));
		tv.appearAt = 25.0;
		s.target(tv);
		s.timeLimit = 150.0;
		s.jitter = jitter;
		return s;
	}

	// ------------------------------------------------------------------ bench ports
	/** Heightmap + block ray on the synthetic terrain (hard columns stand 3 m, like GroundChainBench.NavTerrain). */
	static final class Sight implements GroundSight {
		final SynthTerrain t;
		long rays;

		Sight(SynthTerrain t) {
			this.t = t;
		}

		@Override
		public double ground(double x, double z) {
			int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
			if (!t.inside(bx, bz)) return Double.NaN;
			int i = t.idx(bx, bz);
			int c = t.cls[i];
			if (c == GroundCell.SOLID || c == GroundCell.TREE) return t.hgt[i] + 3.0;
			return t.standing(i);   // GV-13: a fence / wall not crushed yet blocks the view
		}

		@Override
		public boolean rayClear(double ax, double ay, double az, double bx, double by, double bz) {
			rays++;
			return trueLos(t, ax, ay, az, bx, by, bz);
		}
	}

	/** Ground truth: the segment sampled every 1 m against the surface (hard columns 3 m; a 1 m column is never skipped). */
	static boolean trueLos(SynthTerrain t, double ax, double ay, double az, double bx, double by, double bz) {
		double dx = bx - ax, dy = by - ay, dz = bz - az, len = Math.sqrt(dx * dx + dz * dz);
		int n = Math.max(1, (int) Math.ceil(len / 1.0));
		for (int i = 1; i < n; i++) {
			double f = (double) i / n;
			int cx = (int) Math.floor(ax + dx * f), cz = (int) Math.floor(az + dz * f);
			if (!t.inside(cx, cz)) continue;
			int k = t.idx(cx, cz);
			double g = t.cls[k] == GroundCell.SOLID || t.cls[k] == GroundCell.TREE ? t.hgt[k] + 3.0 : t.standing(k);
			if (ay + dy * f < g) return false;
		}
		return true;
	}

	static double groundTrue(SynthTerrain t, double x, double z) {
		int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
		if (!t.inside(cx, cz)) return 64.0;
		int k = t.idx(cx, cz);
		return t.cls[k] == GroundCell.SOLID || t.cls[k] == GroundCell.TREE ? t.hgt[k] + 3.0 : t.standing(k);
	}

	/** Bench twin of GroundTacDrivable: an unknown chunk is built inside the nav budget first. */
	static final class Drv implements GroundDrivable {
		final GroundNavMap map;
		final GroundNavRules rules;
		final GroundNavBudget budget;

		Drv(GroundNavMap map, GroundNavRules rules, GroundNavBudget budget) {
			this.map = map;
			this.rules = rules;
			this.budget = budget;
		}

		@Override
		public boolean drivable(double x, double z) {
			int c = map.clear8At(x, z);
			if (c < 0) {
				map.ensureDerivedAt(x, z, budget);
				c = map.clear8At(x, z);
			}
			return c >= rules.clearNeed8;
		}
	}

	/** One shell: position, velocity, shooter, tick fired, true LOS at firing, range at firing, outcome. */
	static final class Shell {
		double x, y, z, vx, vy, vz;
		/** GV-15: gravity (blocks/tick², T-72 CBC 0.05, RCWS autocannon 0.025) and the damage a hit does to a person / a hull (target kill units). */
		double gravity = 0.05, dmgFoot = 1.0, dmgHull = 1.0;
		int shooter;
		long tick0;
		boolean losAtFire, moving;
		double range;
		int outcome;   // 0 flying, 1 target, 2 ground, 3 friend, 4 lost
		long targetId;
		/** GV-21: a deliberate HE round into a just-hidden person's cover (not a blocked / stale shot). */
		boolean suppress;
	}

	/** The simulated turret of one bench tank: TEL azimuth servo (slew/20 per tick, next tick), CBC pitch at once, quick-firing breech. */
	static final class Turret implements GroundTurretPort {
		final GroundBench.Tank k;
		final GroundGunSpec spec;
		final Random rnd;
		long tick;
		double yaw, yawTarget, slew = 24.0, pitch;
		int bore = BORE_READY, cooldown;
		final List<Shell> shells;
		int shooter;
		int commands;

		Turret(GroundBench.Tank k, GroundGunSpec spec, long seed, List<Shell> shells, int shooter) {
			this.k = k;
			this.spec = spec;
			this.rnd = new Random(seed);
			this.shells = shells;
			this.shooter = shooter;
			yaw = spec.hullYawLocal;
			yawTarget = yaw;
		}

		void beTick(long t) {
			tick = t;
			double diff = GroundGunFrame.wrap(yawTarget - yaw), step = slew / 20.0;
			yaw = GroundGunFrame.wrap(yaw + Math.max(-step, Math.min(step, diff)));
			if (cooldown > 0) cooldown--;
		}

		@Override
		public boolean alive() {
			return true;
		}

		@Override
		public long gameTime() {
			return tick;
		}

		@Override
		public double[] shipRotation() {
			return k.rotation();
		}

		@Override
		public double[] shipOmega() {
			return new double[] {k.omega.x, k.omega.y, k.omega.z};
		}

		@Override
		public double[] shipWorld() {
			return new double[] {k.pos.x, k.pos.y, k.pos.z};
		}

		@Override
		public double[] pointVelocity(double[] p) {
			WheelVec v = k.pointVelocity(new WheelVec(p[0], p[1], p[2]));
			return new double[] {v.x, v.y, v.z};
		}

		WheelVec trunnionLocal(double y) {
			double[] d = GroundGunFrame.dir(y, 0);
			return new WheelVec(k.comShip.x + d[0] * 1.0, k.comShip.y + 1.0, k.comShip.z + d[2] * 1.0);
		}

		@Override
		public double[] trunnionWorld() {
			WheelVec w = k.toWorld(trunnionLocal(yaw));
			return new double[] {w.x, w.y, w.z};
		}

		@Override
		public double gunYawLocal() {
			return yaw;
		}

		@Override
		public double gunPitchLocal() {
			return pitch;
		}

		@Override
		public void command(double y, double p, double s, boolean urgent) {
			commands++;
			yawTarget = y;
			pitch = p;
			slew = s;
		}

		@Override
		public int bore() {
			return bore;
		}

		@Override
		public boolean insert(boolean cartridge) {
			if (cooldown > 0) return false;
			if (!cartridge && bore == BORE_EMPTY) {
				bore = BORE_SHOT;
				cooldown = 40;
				return true;
			}
			if (cartridge && bore == BORE_SHOT) {
				bore = BORE_READY;
				cooldown = 40;
				return true;
			}
			return false;
		}

		@Override
		public boolean fire() {
			if (bore != BORE_READY) return false;
			bore = BORE_EMPTY;
			double[] q = k.rotation();
			double[] dir = GroundGunFrame.rotate(q, GroundGunFrame.dir(yaw, pitch));
			double a = 0.0172275 * 0.025;
			dir = norm(new double[] {dir[0] + tri(a), dir[1] + tri(a), dir[2] + tri(a)});
			double[] tr = trunnionWorld();
			double[] sp = GroundGunFrame.add(tr, dir, spec.spawnOffset);
			double[] u = pointVelocity(sp);
			Shell sh = new Shell();
			sh.x = sp[0];
			sh.y = sp[1];
			sh.z = sp[2];
			sh.vx = dir[0] * spec.muzzleBpt + u[0] / 20;
			sh.vy = dir[1] * spec.muzzleBpt + u[1] / 20;
			sh.vz = dir[2] * spec.muzzleBpt + u[2] / 20;
			sh.shooter = shooter;
			sh.tick0 = tick;
			sh.moving = Math.abs(k.gs().speed()) > 0.5;
			shells.add(sh);
			return true;
		}

		double tri(double a) {
			return a * (rnd.nextDouble() - rnd.nextDouble());
		}

		static double[] norm(double[] v) {
			double l = GroundGunFrame.length(v);
			return new double[] {v[0] / l, v[1] / l, v[2] / l};
		}
	}

	/** GV-11 bench crew: a health model hit by the armed targets, smoke into the shared field, a repair flag the run loop applies. */
	static final class Crew implements GroundCrewPort {
		final GroundBench.Tank k;
		final GroundSmokeField smoke;
		final GroundSight sight;
		final GroundTacRules rules;
		double hp = 1.0, bearing = Double.NaN;
		long lastHit = Long.MIN_VALUE;
		boolean canRepair, repairedFlag, dead;
		int hitsTaken;

		Crew(GroundBench.Tank k, GroundSmokeField smoke, GroundSight sight, GroundTacRules rules) {
			this.k = k;
			this.smoke = smoke;
			this.sight = sight;
			this.rules = rules;
		}

		void hit(long tick, double fromX, double fromZ, double damage) {
			GroundState g = k.gs();
			hp = Math.max(0.0, hp - damage);
			lastHit = tick;
			bearing = Math.atan2(fromX - g.x(), fromZ - g.z());
			hitsTaken++;
			if (hp <= 0.0) dead = true;
		}

		@Override
		public double hp() {
			return hp;
		}

		@Override
		public long lastHitTick() {
			return lastHit;
		}

		@Override
		public double hitBearing() {
			return bearing;
		}

		@Override
		public boolean canRepair() {
			return canRepair;
		}

		@Override
		public boolean smoke(double heading) {
			GroundState g = k.gs();
			double gy = sight.ground(g.x(), g.z());
			smoke.screen(sight, g.x(), Double.isNaN(gy) ? g.y() : gy, g.z(), heading, rules);
			return true;
		}

		@Override
		public void repaired() {
			repairedFlag = true;
		}
	}

	static final class Gun implements GroundGunPort {
		final GroundGunnery g;

		Gun(GroundGunnery g) {
			this.g = g;
		}

		@Override
		public void aimAt(double[] worldPos, double[] velMps, double radius) {
			g.aimAt(worldPos, velMps, radius);
		}

		@Override
		public void hold() {
			g.hold();
		}

		@Override
		public boolean ready() {
			return g.ready();
		}

		@Override
		public boolean fire() {
			return g.fire();
		}

		@Override
		public int ammo() {
			return g.ammo();
		}

		@Override
		public double aimError() {
			return g.aimError();
		}

		@Override
		public String blockReason() {
			return g.blockReason();
		}

		@Override
		public double[] muzzleWorld() {
			return g.muzzle();
		}

		/** GV-21 coax rounds asked for this tick ({aim x, y, z, sigma°, range}), rolled by the run loop; the kind of shot loaded next. */
		final List<double[]> coaxQ = new ArrayList<>();
		boolean he;

		@Override
		public boolean coax(double[] worldPos, double[] velMps, double radius, double sigmaDeg, float damage, double range) {
			if (g.muzzle() == null) return false;
			coaxQ.add(new double[] {worldPos[0], worldPos[1], worldPos[2], sigmaDeg, range});
			return true;
		}

		@Override
		public void loadHe(boolean he) {
			this.he = he;
		}

		@Override
		public boolean limited() {
			return g.limited();
		}

		@Override
		public double heading() {
			return g.gunHeading();
		}
	}

	/** GV-15: one anti-tank missile in flight (lock mode: it homes on the locked hull by itself, as RcwsHeatGuide does). */
	static final class Missile {
		double x, y, z, speed = 1.6;
		long targetId, tick0;
		int shooter, outcome;   // 0 flying, 1 hit, 4 lost
	}

	/**
	 * GV-15 bench twin of the game's GroundRcwsGun: the heavy RCWS laid through the same {@link GroundRcwsAim} (rate-limited, station
	 * world angles), CBC autocannon rounds solved with the game's {@code GunPodBallistics.lead} (200 m/s, g 0.025, drag 0.01; 10 ticks a
	 * round, 100 a box, 4 boxes in reserve, 5 s to reload an empty box), and the missile job: straight at the hull, "lock along the barrel"
	 * = the target hull is a vehicle with a clear terrain line within 256 m, launch, guide for the time of flight.
	 */
	static final class BenchRcws implements GroundGunPort {
		final GroundBench.Tank k;
		final SynthTerrain terrain;
		final Scen sc;
		final List<Shell> shells;
		final List<Missile> out;
		final int shooter;
		final GroundRcwsAim a = new GroundRcwsAim();
		final Random rnd;
		long tick;
		int gunAmmo = 100, reserve = 400, heat = 8;
		long nextGun, reloadUntil = -1;
		double aimErr = 180.0, range, tol = 1.0;
		boolean sol;
		String why = "no target";
		final double[] d = new double[3];

		BenchRcws(GroundBench.Tank k, SynthTerrain terrain, Scen sc, List<Shell> shells, List<Missile> out, int shooter, long seed) {
			this.k = k;
			this.terrain = terrain;
			this.sc = sc;
			this.shells = shells;
			this.out = out;
			this.shooter = shooter;
			this.rnd = new Random(seed);
		}

		double[] muzzle() {
			WheelVec w = k.toWorld(new WheelVec(k.comShip.x, k.comShip.y + 1.4, k.comShip.z));
			return new double[] {w.x, w.y, w.z};
		}

		double[] shipVelPerTick(double[] p) {
			WheelVec v = k.pointVelocity(new WheelVec(p[0], p[1], p[2]));
			return new double[] {v.x / 20.0, v.y / 20.0, v.z / 20.0};
		}

		double hullYawDeg() {
			double h = GroundNavBridge.yawToNavHeading(k.gs().yaw());
			return Math.toDegrees(-h);
		}

		private void reload() {
			if (gunAmmo == 0 && reserve > 0) {
				if (reloadUntil < 0) reloadUntil = tick + 100;
				if (tick >= reloadUntil) {
					int box = Math.min(100, reserve);
					reserve -= box;
					gunAmmo = box;
					reloadUntil = -1;
				}
			}
		}

		private static com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d v3(double x, double y, double z) {
			return new com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d(x, y, z);
		}

		@Override
		public void aimAt(double[] worldPos, double[] velMps, double radius) {
			reload();
			a.seed(hullYawDeg(), 0.0);
			double[] m = muzzle(), u = shipVelPerTick(m);
			double vx = velMps == null ? 0 : velMps[0] / 20.0, vy = velMps == null ? 0 : velMps[1] / 20.0, vz = velMps == null ? 0 : velMps[2] / 20.0;
			com.yourname.radaraddon.rcws.GunPodBallistics.Solution s = com.yourname.radaraddon.rcws.GunPodBallistics.lead(v3(m[0], m[1], m[2]),
					v3(worldPos[0], worldPos[1], worldPos[2]), v3(vx, vy, vz), v3(u[0], u[1], u[2]));
			range = Math.sqrt(sq(worldPos[0] - m[0], worldPos[1] - m[1], worldPos[2] - m[2]));
			double dx, dy, dz;
			if (s == null) {
				sol = false;
				why = "out of range";
				dx = worldPos[0] - m[0];
				dy = worldPos[1] - m[1];
				dz = worldPos[2] - m[2];
			} else {
				sol = true;
				why = "ready";
				dx = s.dir().x();
				dy = s.dir().y();
				dz = s.dir().z();
			}
			aimErr = a.slew(GroundRcwsAim.yawDeg(dx, dy, dz), GroundRcwsAim.pitchDeg(dx, dy, dz));
			tol = GroundRcwsAim.tolerance(range, radius);
		}

		@Override
		public void hold() {
			reload();
			a.seed(hullYawDeg(), 0.0);
			a.slew(hullYawDeg(), 0.0);
			sol = false;
			why = "no target";
		}

		@Override
		public boolean ready() {
			return sol && !a.busy() && aimErr <= tol && gunAmmo > 0 && tick >= nextGun;
		}

		@Override
		public boolean fire() {
			if (!ready()) return false;
			GroundRcwsAim.dir(a.cmdYaw + rnd.nextGaussian() * 0.15, a.cmdPitch + rnd.nextGaussian() * 0.15, d);   // the CBC 0.3 spread
			double[] m = muzzle(), u = shipVelPerTick(m);
			Shell sh = new Shell();
			sh.x = m[0] + d[0] * 0.45;
			sh.y = m[1] + d[1] * 0.45;
			sh.z = m[2] + d[2] * 0.45;
			sh.vx = d[0] * com.yourname.radaraddon.rcws.GunPodBallistics.SPEED + u[0];
			sh.vy = d[1] * com.yourname.radaraddon.rcws.GunPodBallistics.SPEED + u[1];
			sh.vz = d[2] * com.yourname.radaraddon.rcws.GunPodBallistics.SPEED + u[2];
			sh.gravity = -com.yourname.radaraddon.rcws.GunPodBallistics.GRAVITY;
			sh.dmgFoot = 1.0;
			sh.dmgHull = 0.1;
			sh.shooter = shooter;
			sh.tick0 = tick;
			shells.add(sh);
			gunAmmo--;
			nextGun = tick + 10;
			return true;
		}

		@Override
		public int ammo() {
			return gunAmmo + reserve;
		}

		@Override
		public double aimError() {
			return aimErr;
		}

		@Override
		public String blockReason() {
			return why;
		}

		@Override
		public double heading() {
			return Double.isNaN(a.cmdYaw) ? Double.NaN : GroundRcwsAim.navHeading(a.cmdYaw);
		}

		@Override
		public int missiles() {
			return heat;
		}

		@Override
		public boolean missileReady() {
			return a.ready(tick, heat);
		}

		@Override
		public boolean missileBusy() {
			return a.busy();
		}

		@Override
		public boolean missile(double[] pos, double radius, long targetId) {
			reload();
			a.seed(hullYawDeg(), 0.0);
			if (a.state == GroundRcwsAim.IDLE) {
				if (pos == null || !a.ready(tick, heat)) return false;
				a.start(tick, targetId);
			}
			double[] m = muzzle();
			if (a.state == GroundRcwsAim.AIMING) {
				if (pos == null || targetId != a.jobTarget) {
					a.lockFailed(tick);
					return false;
				}
				double dx = pos[0] - m[0], dy = pos[1] - m[1], dz = pos[2] - m[2];
				range = Math.sqrt(dx * dx + dy * dy + dz * dz);
				aimErr = a.slew(GroundRcwsAim.yawDeg(dx, dy, dz), GroundRcwsAim.pitchDeg(dx, dy, dz));
				why = "missile: laying";
				if (aimErr <= a.lockTol) {
					Tgt g = find(sc, targetId);
					boolean lock = g != null && g.present(tick * DT) && g.kind != GroundTrack.FOOT && range <= 256.0
							&& trueLos(terrain, m[0], m[1], m[2], g.x, g.y, g.z);
					if (lock) {
						heat--;
						Missile ms = new Missile();
						ms.x = m[0];
						ms.y = m[1];
						ms.z = m[2];
						ms.targetId = targetId;
						ms.tick0 = tick;
						ms.shooter = shooter;
						out.add(ms);
						a.launched(tick, range);
						why = "missile: guiding";
						return true;
					}
				}
				if (a.aimTimedOut(tick)) {
					a.lockFailed(tick);
					why = "missile: no lock";
				}
				return false;
			}
			if (a.state == GroundRcwsAim.GUIDING) {
				if (pos != null) {
					double dx = pos[0] - m[0], dy = pos[1] - m[1], dz = pos[2] - m[2];
					aimErr = a.slew(GroundRcwsAim.yawDeg(dx, dy, dz), GroundRcwsAim.pitchDeg(dx, dy, dz));
				}
				if (a.guideDone(tick)) a.end(tick);
			}
			return false;
		}
	}

	static double sq(double x, double y, double z) {
		return x * x + y * y + z * z;
	}

	/** Bench twin of GroundTacNav: nav pilot → bridge → the bench tank's driver (face / cap applied the same way). */
	static final class Nav implements GroundNavPort {
		final GroundNavPilot pilot;
		final GroundBench.Tank k;
		double face = Double.NaN, cap = Double.NaN;
		GroundRoute lastRoute;
		int goTos, faces;

		Nav(GroundNavPilot pilot, GroundBench.Tank k) {
			this.pilot = pilot;
			this.k = k;
		}

		@Override
		public void goTo(double x, double z) {
			pilot.goTo(x, z);
			k.driver.reset();
			goTos++;
		}

		@Override
		public void halt() {
			pilot.halt();
		}

		@Override
		public void face(double navHeading) {
			if (!Double.isNaN(navHeading) && Double.isNaN(face)) faces++;
			face = navHeading;
		}

		@Override
		public void cap(double speed) {
			cap = speed;
		}

		int avoids;
		double backX = Double.NaN, backZ = Double.NaN, backSpeed;
		String branch = "-";   // GV-20 trace: who drove the last tick (tactical back / face, or the nav pilot and its reason)

		@Override
		public void back(double x, double z, double speed) {
			backX = x;
			backZ = z;
			backSpeed = speed;
		}

		@Override
		public void avoid(double x, double z, double radius, double cost, int ttl) {
			if (Double.isNaN(x) || radius <= 0.0 || cost <= 0.0) return;
			pilot.map.penalize(x, z, radius, cost, pilot.map.tick() + ttl, pilot.team);
			avoids++;
		}

		@Override
		public boolean arrived() {
			return pilot.arrived();
		}

		@Override
		public boolean failed() {
			return pilot.failed();
		}

		@Override
		public boolean driving() {
			return pilot.mode == GroundNavPilot.PLANNING || pilot.mode == GroundNavPilot.FOLLOWING || pilot.mode == GroundNavPilot.SEEKING;
		}

		void drive(GroundNavState own, GroundContact[] contacts, int n, GroundNavBudget budget, double leaderCap) {
			if (GroundNavBridge.driverBusy(k.lastOut)) pilot.follower.touchProgress(budget.tick);
			com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = pilot.tick(own, contacts, n, budget);
			GroundNavBridge.cap(in, cap);
			if (leaderCap >= 0) GroundNavBridge.cap(in, leaderCap);
			GroundRoute r = pilot.route();
			if (r != lastRoute) {
				lastRoute = r;
				k.driver.reset();
			}
			boolean standing = pilot.mode == GroundNavPilot.IDLE || pilot.mode == GroundNavPilot.ARRIVED || pilot.mode == GroundNavPilot.FAILED;
			if (!Double.isNaN(backX) && standing) {
				k.intent = GroundNavBridge.back(backX, backZ, backSpeed);
				branch = "back";
			} else if (!Double.isNaN(face) && standing && pilot.local.canPivotTo(own, face, pilot.map)) {
				k.intent = GroundNavBridge.face(face);   // GV-13: room to pivot
				branch = "face";
			} else {
				k.intent = GroundNavBridge.toDrive(in, own, pilot.arrived());
				branch = in == null ? "nav" : "nav:" + in.why + String.format(Locale.ROOT, "@%.1f/tc%.1f", in.speed, cap);
			}
			k.intentAge = 0.0;
		}
	}

	static void out(StringBuilder sb, String scen, String key, double v) {
		sb.append("M ").append(scen).append(' ').append(key).append(' ').append(String.format(Locale.ROOT, "%.6g", v)).append('\n');
	}

	// ------------------------------------------------------------------ run
	static String run(Scen sc) throws Exception {
		StringBuilder sb = new StringBuilder();
		SynthTerrain t = sc.terrain;
		t.computeHardDist();
		GroundChainBench.NavTerrain terrain = new GroundChainBench.NavTerrain(t);
		GroundModel model = sc.car ? GroundModel.IFV_W : GroundModel.T72;   // GV-20: the wheeled IFV drives and plans as a car
		GroundNavRules rules = new GroundNavRules(GroundModel.T72);
		GroundNavBudget budget = new GroundNavBudget();   // count budgets only: a wall-clock cap would make the runs irreproducible (GV-2 lesson)
		GroundNavMap map = new GroundNavMap(t, rules);
		GroundTacRules tr = sc.ifv ? GroundTacRules.ifv() : new GroundTacRules();   // GV-15
		if (sc.smokeCharges >= 0) tr.smokeCharges = sc.smokeCharges;
		if (!sc.ifv) override(tr);   // GV-17 training sweeps (the T-72 rules only)
		// GV-18: team 2 of an AI-vs-AI duel has its own rules (--rulesB=; default rules when unset)
		boolean teamMode = sc.teams != null;
		GroundTacRules trB = tr;
		if (teamMode) {
			trB = new GroundTacRules();
			if (sc.smokeCharges >= 0) trB.smokeCharges = sc.smokeCharges;
			override(trB, rulesOverrideB);
		}
		GroundSightBudget sightBudget = new GroundSightBudget();
		Sight sight = new Sight(t);
		GroundSmokeField smoke = new GroundSmokeField();
		GroundSmokeSight smokeSight = new GroundSmokeSight(sight, smoke);
		Crew[] crews = new Crew[sc.tanks.size()];
		Drv drv = new Drv(map, rules, budget);
		int n = sc.tanks.size();
		GroundReservations res = new GroundReservations(Math.max(8, n));
		GroundNavPilot[] pilots = new GroundNavPilot[n];
		GroundBench.Tank[] tanks = new GroundBench.Tank[n];
		GroundNavState[] states = new GroundNavState[n];
		GroundTactician[] tacs = new GroundTactician[n];
		Nav[] navs = new Nav[n];
		Turret[] turrets = new Turret[n];
		GroundGunnery[] guns = new GroundGunnery[n];
		GroundGunPort[] gunPorts = new GroundGunPort[n];
		BenchRcws[] rcws = new BenchRcws[n];
		List<Missile> missiles = new ArrayList<>();
		GroundPicture[] pics = new GroundPicture[n];
		List<Shell> shells = new ArrayList<>();
		GroundGunSpec spec = new GroundGunSpec(24.0, 6.0, -6.0, 14.0, GroundGunSpec.T72_DEPRESSION, 5, 180.0, 150, 8.0, -0.05, 0.01, true, 200, 4.0, 39);
		for (int i = 0; i < n; i++) {
			double[] v = sc.tanks.get(i);
			pilots[i] = new GroundNavPilot(i, model, map, res);
			if (sc.teams != null) pilots[i].team = sc.teams[i];   // GV-18: as the red / blue test tanks (one shared map)
			double jx = 0.0, jz = 0.0;
			if (sc.jitter != 0) {
				Random jr = new Random(sc.jitter * 31 + i);
				jx = (jr.nextDouble() - 0.5) * 0.6;
				jz = (jr.nextDouble() - 0.5) * 0.6;
			}
			tanks[i] = new GroundBench.Tank(terrain, v[0] + jx, v[1] + jz, GroundNavBridge.navHeadingToYaw(v[2]), 0.0, 0.0, sc.car);
			tanks[i].intent = GroundDriveIntent.STOP;
			states[i] = new GroundNavState();
			GroundTacRules ri = teamMode && sc.teams[i] == 2 ? trB : tr;
			tacs[i] = new GroundTactician(i, ri);
			navs[i] = new Nav(pilots[i], tanks[i]);
			turrets[i] = new Turret(tanks[i], spec, 1234 + i + 97 * (int) sc.seed, shells, i);
			guns[i] = new GroundGunnery(turrets[i], spec, 100 + i + 97 * (int) sc.seed);
			gunPorts[i] = new Gun(guns[i]);
			if (sc.ifv) {
				rcws[i] = new BenchRcws(tanks[i], t, sc, shells, missiles, i, 4321 + i);
				gunPorts[i] = rcws[i];
			}
			crews[i] = new Crew(tanks[i], smoke, sight, ri);
			crews[i].canRepair = sc.canRepair;
			crews[i].hp = sc.startHp;
			pics[i] = new GroundPicture();
			pics[i].homeX = teamMode ? v[0] : sc.homeX;   // GV-18: each side patrols round its own start
			pics[i].homeZ = teamMode ? v[1] : sc.homeZ;
			pics[i].rank = sc.platoon > 0 ? i : 0;
			if (i == 0) {
				pics[i].marchX = sc.marchX;
				pics[i].marchZ = sc.marchZ;
			}
		}
		GroundPlatoon platoon = null;
		GroundPlatoonNet net = n > 1 ? new GroundPlatoonNet() : null;
		// GV-18: one platoon net per team (the other team is no mate: lane rule, flank pairing); each tank also a target of the other team
		GroundPlatoonNet[] nets = teamMode ? new GroundPlatoonNet[] {null, new GroundPlatoonNet(), new GroundPlatoonNet()} : null;
		// GV-21 P3: each side of an AI-vs-AI fight with more than one hull is a platoon (its first hull leads; GV-2 stations when idle)
		GroundPlatoon[] teamPlat = new GroundPlatoon[3];
		int[][] teamIdx = new int[3][];
		double[] teamCap = {-1, -1, -1};
		double[][] teamFx = new double[3][], teamFz = new double[3][];
		if (teamMode) {
			for (int tm = 1; tm <= 2; tm++) {
				int c = 0;
				for (int i = 0; i < n; i++) if (sc.teams[i] == tm) c++;
				teamIdx[tm] = new int[c];
				c = 0;
				for (int i = 0; i < n; i++) if (sc.teams[i] == tm) teamIdx[tm][c++] = i;
				if (teamIdx[tm].length > 1) {
					GroundNavPilot[] f = new GroundNavPilot[teamIdx[tm].length - 1];
					for (int k = 1; k < teamIdx[tm].length; k++) f[k - 1] = pilots[teamIdx[tm][k]];
					teamPlat[tm] = new GroundPlatoon(pilots[teamIdx[tm][0]], f);
					teamFx[tm] = new double[f.length];
					teamFz[tm] = new double[f.length];
				}
			}
		}
		double ourWipeT = -1;
		int focusShots = 0, wreckHits = 0, ownShots = 0;
		int wreckSearchTicks = 0;   // GV-21 P3: tank-ticks spent searching for / closing on a target already destroyed
		int[] yieldRun = new int[n];   // GV-21 P4: per tank, the current run of ticks standing yielding to traffic (nav "yield")
		int yieldMaxTicks = 0;
		Tgt[] proxies = new Tgt[n];
		if (teamMode) {
			for (int i = 0; i < n; i++) {
				proxies[i] = vehicle(101 + i, null);
				proxies[i].tankIdx = i;
				proxies[i].killHits = sc.teamKillHits;
				sc.targets.add(proxies[i]);
			}
		}
		if (sc.platoon > 0) {
			GroundNavPilot[] f = new GroundNavPilot[sc.platoon];
			for (int i = 0; i < sc.platoon; i++) f[i] = pilots[i + 1];
			platoon = new GroundPlatoon(pilots[0], f);
		}
		for (GroundBench.Tank k : tanks) k.run(2.0);
		GroundContact[][] contacts = new GroundContact[n][Math.max(1, n)];
		for (int i = 0; i < n; i++) for (int j = 0; j < Math.max(1, n); j++) contacts[i][j] = new GroundContact();
		int nt = sc.targets.size();
		GroundObs[] obs = new GroundObs[nt];
		for (int i = 0; i < nt; i++) obs[i] = new GroundObs();
		Tgt[] obsTgt = new Tgt[nt];
		GroundObs[][] obsT = new GroundObs[n][nt];   // GV-18: what tank i may see (scripted targets + the other team's tanks)
		int[] nObsT = new int[n];
		double[] teamDeadT = {-1, -1, -1};
		double contactT = -1, lastShotT = -1, quietMax = 0, quietFrom = -1;
		int stillTicks = 0, contactTicks = 0;
		int[] teamShots = new int[3], teamHits = new int[3];
		double[] mv = new double[4];
		double[] followerX = new double[Math.max(1, sc.platoon)], followerZ = new double[Math.max(1, sc.platoon)];
		// metrics
		int maxTicks = (int) (sc.timeLimit * 20);
		double detectT = -1, firstLosT = -1, firstShotT = -1, holdT = -1, searchT = -1, firstEngageT = -1, giveUpT = -1;
		int shots = 0, hits = 0, blockedShots = 0, friendlyHits = 0, groundHits = 0, outOfReach = 0, movingShots = 0;
		double yAtFirstShot = Double.NaN, maxShotRange = 0, minShotRange = 1e9;
		boolean exemptTracked = false, heliTracked = false;
		double flankSpread = 0, holdMoveX = Double.NaN, holdMoveZ = Double.NaN, holdMoved = 0;
		int shotsAfterHold = 0, shotsFlankBoth = 0;
		boolean searchReached = false, marchDone = false, hullDownEvent = false;
		int overlapTicks = 0;
		double minGapRun = 1e9;
		double[] tgtP = new double[3];
		boolean immobileSet = false;
		// GV-11
		double repairT = -1, breakT = -1, coverT = -1, deadT = -1, firstSmokeT = -1, repairX = Double.NaN, repairZ = Double.NaN, movedAfterRepair = 0;
		int hitsInRepair = 0, hitsAfterCover = 0, shotsAfterRepair = 0, enemyShots = 0, smokeBlocked = 0, hitsAfterSmoke = 0, shotsScreened = 0;
		int crushes = 0, enemyMisses = 0, shotsAfterKill = 0, blindShots = 0, staleShots = 0;
		// GV-21: HE rounds into cover, the first one's time, HE bursts within 3 m of a person; coax rounds rolled, hits, blocked, first
		int suppressShots = 0, splashNear = 0, coaxHits = 0, coaxBlocked = 0;
		double suppressT = -1, coaxFirstT = -1;
		java.util.Random coaxRng = new java.util.Random(7919L + 31L * sc.seed);
		double travelled0 = 0.0;
		int weaves0 = 0, hurtWeaves = 0;
		int missileHits = 0, missileOrderFoot = 0;   // GV-15
		double[][] crushPrev = new double[n][3];
		for (double[] cp : crushPrev) cp[0] = Double.NaN;
		double losRegainT = -1, angleSum = 0, settledSum = 0;
		int angleTicks = 0, rearTicks = 0, reverseTicks = 0, settledTicks = 0, standTicks = 0;
		// GV-17 (user 11-04 "T72就是感觉不喜欢移动"): ticks tank 0 fights a target (ENGAGE / SCOOT / FLANK / CLOSE) and of them moving > 1 m/s
		int fightTicks = 0, fightMovingTicks = 0;
		// GV-21 WoT scorecard (tank 0 against the armed target 0): exposed = the target's eye sees our hull or turret (true terrain, smoke
		// screens), as its gunner fires; the longest stretch exposed with our gun loaded and no round away; reload ticks (a round away, gun
		// not loaded) and of them exposed; the longest stretch loaded, standing, the target seen within 3 s and out of sight now
		double loadedExposedRun = 0, loadedExposedMax = 0, lostIdleRun = 0, lostIdleMax = 0;
		int reloadTicks0 = 0, reloadExposed0 = 0, exposedTicks0 = 0;
		boolean shot0 = false;
		double[] tickTac = new double[maxTicks];
		int tickCount = 0;
		PrintWriter rp = null;
		StringBuilder events = new StringBuilder();
		String[] lastEvent = new String[n], lastTacEvent = new String[n], lastGate = new String[n], lastGun = new String[n];
		java.util.Arrays.fill(lastGate, "");
		GroundMode[] lastMode = new GroundMode[n];
		GroundRoute[] routeWritten = new GroundRoute[n];
		if (replayDir != null && (sc.replay || replayAll)) {
			rp = new PrintWriter(new FileWriter(replayDir + "/" + sc.name + ".json"));
			writeHead(rp, sc, t, n, model);
		}
		boolean firstFrame = true;
		int tick;
		for (tick = 0; tick < maxTicks; tick++) {
			double time = tick * DT;
			shot0 = false;
			budget.beginTick();
			sightBudget.beginTick();
			smoke.setTick(tick);
			// targets this tick
			int nObs = 0;
			for (Tgt g : sc.targets) {
				if (g.tankIdx >= 0) proxyAt(g, tanks[g.tankIdx].gs());
				else g.at(time, t, mv);
				if (!g.present(time) || g.exempt) continue;
				obsTgt[nObs] = g;
				GroundObs ob = obs[nObs++];
				ob.set(g.id, g.kind, g.x, g.y, g.z, g.vx, 0.0, g.vz, g.radius, g.height, g.agl);
				ob.conceal = g.conceal;
				ob.firedTick = g.lastFireTick;
				if (g == sc.targets.get(0) && time >= sc.shareFrom && time <= sc.shareTo) ob.reportErr = 4.0;   // GV-21 shared vision
				if (sc.intel) {
					if (g.reportTick < 0 || sc.intelEvery > 0 && tick - g.reportTick >= sc.intelEvery / DT) g.reportTick = tick;
					if (tick - g.reportTick < 4) ob.reportErr = Math.max(0.01, sc.intelErr);   // one sense period: every tank senses once in it
				}
			}
			if (sc.immobileTank >= 0 && !immobileSet && time >= sc.immobileAt) {
				tanks[sc.immobileTank].setTrackDamage(true, WheelCommand.TRACK_NO_DRIVE);
				pics[sc.immobileTank].immobile = true;   // the GV-5 track-damage hook would set GroundTacUnit.immobile
				immobileSet = true;
				if (sc.immobileByHit && !sc.targets.isEmpty()) {
					Tgt g = sc.targets.get(0);
					crews[sc.immobileTank].hit(tick, g.x, g.z, 0.05);
				}
				events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"track shot off\"},", time, sc.immobileTank));
			}
			// nav contacts (friends)
			for (int i = 0; i < n; i++) {
				int k = 0;
				for (int j = 0; j < n; j++) {
					if (j == i) continue;
					GroundState g = tanks[j].gs();
					GroundContact c = contacts[i][k++];
					c.id = j;
					c.kind = GroundContact.FRIEND;
					c.priority = pilots[j].priority;
					c.x = g.x();
					c.z = g.z();
					double hj = GroundNavBridge.yawToNavHeading(g.yaw());
					c.vx = Math.sin(hj) * g.speed();
					c.vz = Math.cos(hj) * g.speed();
					c.radius = rules.halfDiag;
					c.heading = hj;
					c.halfLength = rules.halfLength;
					c.halfWidth = rules.halfWidth;
				}
			}
			// platoon stations (GV-2), detached followers excluded
			double leaderCap = -1;
			if (platoon != null) {
				for (int i = 0; i < sc.platoon; i++) {
					GroundState g = tanks[i + 1].gs();
					followerX[i] = g.x();
					followerZ[i] = g.z();
					platoon.detached[i] = fighting(tacs[i + 1].memory.mode);
				}
				GroundState g0 = tanks[0].gs();
				platoon.update(g0.x(), g0.z(), GroundNavBridge.yawToNavHeading(g0.yaw()), g0.speed(), followerX, followerZ, budget);
				leaderCap = platoon.suggestedCap;
			}
			if (teamMode) {
				for (int tm = 1; tm <= 2; tm++) {
					GroundPlatoon tp = teamPlat[tm];
					if (tp == null) continue;
					int[] ix = teamIdx[tm];
					for (int k = 1; k < ix.length; k++) {
						GroundState g = tanks[ix[k]].gs();
						teamFx[tm][k - 1] = g.x();
						teamFz[tm][k - 1] = g.z();
						tp.detached[k - 1] = fighting(tacs[ix[k]].memory.mode) || crews[ix[k]].dead;
					}
					GroundState g0 = tanks[ix[0]].gs();
					tp.update(g0.x(), g0.z(), GroundNavBridge.yawToNavHeading(g0.yaw()), g0.speed(), teamFx[tm], teamFz[tm], budget);
					teamCap[tm] = tp.suggestedCap;
				}
			}
			// GV-21 P3: a platoon re-ranks over its live hulls (the game's CampaignGroundTanks.tickPlatoon): a lost member's net slot is forgotten
			if (teamMode || sc.platoon > 0) {
				for (int tm = teamMode ? 1 : 0; tm <= (teamMode ? 2 : 0); tm++) {
					int live = 0;
					for (int j = 0; j < n; j++) if (!crews[j].dead && (!teamMode || sc.teams[j] == tm)) live++;
					GroundPlatoonNet tn = teamMode ? nets[tm] : net;
					if (tn != null) tn.trim(live);
				}
			}
			// tactics + nav per tank
			long tacNanos = 0;
			for (int i = 0; i < n; i++) {
				GroundBench.Tank k = tanks[i];
				GroundNavBridge.toNav(k.gs(), k.lastOut, states[i]);
				GroundPicture p = pics[i];
				p.t = tick;
				p.x = states[i].x;
				p.y = states[i].y;
				p.z = states[i].z;
				p.heading = states[i].heading;
				p.speed = states[i].speed;
				p.mates = 0;
				p.matesEngaged = 0;
				for (int j = 0; j < n && p.mates < 4; j++) {
					if (j == i || crews[j].dead || teamMode && sc.teams[j] != sc.teams[i]) continue;   // GV-21 P3: a wreck is no mate (as in the game)
					GroundState g = tanks[j].gs();
					p.mateX[p.mates] = g.x();
					p.mateZ[p.mates] = g.z();
					p.mates++;
					if (fighting(tacs[j].memory.mode)) p.matesEngaged++;
				}
				// GV-21 P3: rank among the live hulls of its side, the side's leader (was tank 0 for every side: team 2 flanked off the enemy)
				int lead = 0;
				if (teamMode || sc.platoon > 0) {
					int rk = 0;
					lead = -1;
					for (int j = 0; j < n; j++) {
						if (crews[j].dead || teamMode && sc.teams[j] != sc.teams[i]) continue;
						if (lead < 0) lead = j;
						if (j < i) rk++;
					}
					if (lead < 0) lead = i;
					p.rank = rk;
				}
				GroundState g0 = tanks[lead].gs();
				p.leaderX = g0.x();
				p.leaderZ = g0.z();
				turrets[i].beTick(tick);
				if (rcws[i] != null) rcws[i].tick = tick;
				if (crews[i].dead) {
					k.intent = GroundDriveIntent.STOP;
					k.intentAge = 0.0;
					continue;
				}
				GroundObs[] seen = obs;
				int nSeen = nObs;
				if (teamMode) {
					nObsT[i] = 0;
					for (int k2 = 0; k2 < nObs; k2++) {
						Tgt g = obsTgt[k2];
						if (g.tankIdx >= 0 && sc.teams[g.tankIdx] == sc.teams[i]) continue;
						obsT[i][nObsT[i]++] = obs[k2];
					}
					seen = obsT[i];
					nSeen = nObsT[i];
				}
				long t0 = System.nanoTime();
				tacs[i].tick(p, seen, nSeen, smokeSight, sightBudget, drv, sc.roads, teamMode ? nets[sc.teams[i]] : net, teamMode || sc.platoon > 0 ? p.rank : i, gunPorts[i], navs[i], crews[i]);
				tacNanos += System.nanoTime() - t0;
				if (tacs[i].order.smoke && firstSmokeT < 0) firstSmokeT = time;
				if (crews[i].repairedFlag) {
					// the GV-5 hook would see TrackRowWatch rows whole again
					crews[i].repairedFlag = false;
					k.setTrackDamage(true, 0);
					p.immobile = false;
					if (repairT < 0) {
						repairT = time;
						repairX = states[i].x;
						repairZ = states[i].z;
					}
					events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"track repaired\"},", time, i));
				}
				guns[i].tick();
				navs[i].drive(states[i], contacts[i], n - 1, budget, i == 0 ? leaderCap : teamMode && teamPlat[sc.teams[i]] != null && teamIdx[sc.teams[i]][0] == i ? teamCap[sc.teams[i]] : -1);
			}
			tickTac[tickCount++] = tacNanos / 1e6 / n;
			// GV-11 armed targets: a hit on the nearest live tank whose turret they see (terrain and smoke)
			for (Tgt g : sc.targets) {
				if (g.fireEvery <= 0 || !g.present(time) || time < g.fireFrom || Math.floorMod(tick + (int) g.id, g.fireEvery) != 0) continue;
				int best = -1;
				double bestD = g.fireRange;
				boolean screened = false, turretOnly = false;
				for (int i = 0; i < n; i++) {
					if (crews[i].dead) continue;
					GroundState gs = tanks[i].gs();
					double d = Math.hypot(gs.x() - g.x, gs.z() - g.z);
					if (d > bestD) continue;
					// aim point: the hull (centre + 0.2 m); hull-down = only the turret (centre + 1.2 m, inside the 3.2 m silhouette) shows: one shot in three hits
					double ey = g.y + g.height * 0.5, hy = gs.y() + 0.2, ty = gs.y() + 1.2;
					boolean hull = trueLos(t, g.x, ey, g.z, gs.x(), hy, gs.z());
					if (!hull && !trueLos(t, g.x, ey, g.z, gs.x(), ty, gs.z())) continue;
					if (smoke.blocks(g.x, ey, g.z, gs.x(), hull ? hy : ty, gs.z())) {
						screened = true;
						continue;
					}
					best = i;
					bestD = d;
					turretOnly = !hull;
				}
				if (screened && best < 0) smokeBlocked++;
				if (best < 0) continue;
				g.lastFireTick = tick;   // GV-14: heard far, its flash seen
				if (g.hitP > 0.0) {
					// GV-13 gunner: range, the target's crossing speed and a hull-down silhouette lower the odds
					GroundState gs = tanks[best].gs();
					double hd = GroundNavBridge.yawToNavHeading(gs.yaw()), vx = Math.sin(hd) * gs.speed(), vz = Math.cos(hd) * gs.speed();
					double lx = gs.x() - g.x, lz = gs.z() - g.z, lr = Math.max(1.0, Math.hypot(lx, lz));
					double cross = Math.abs(vx * lz - vz * lx) / lr;
					double pHit = g.hitP * Math.max(0.3, Math.min(1.0, 1.2 - lr / 500.0)) * Math.exp(-cross / 6.0) * (turretOnly ? 0.35 : 1.0);
					if (g.gunner == null) g.gunner = new Random(977 + g.id);
					if (g.gunner.nextDouble() >= pHit) {
						enemyShots++;
						enemyMisses++;
						continue;
					}
				} else if (turretOnly && (g.turretShots++ % 3) != 2) {
					enemyShots++;
					continue;
				}
				enemyShots++;
				Crew c = crews[best];
				c.hit(tick, g.x, g.z, g.damage);
				GroundMode md = tacs[best].memory.mode;
				if (md == GroundMode.REPAIR) hitsInRepair++;
				if (coverT >= 0 && md == GroundMode.BREAK && tacs[best].memory.breakSafeSince >= 0) hitsAfterCover++;
				if (c.dead && deadT < 0) deadT = time;
				if (c.dead && ourWipeT < 0) {
					boolean all = true;
					for (int j = 0; j < n; j++) if (!crews[j].dead) all = false;
					if (all) ourWipeT = time;
				}
				events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"HIT by %d hp %.2f\"},", time, best, g.id, c.hp));
			}
			// shells fired this tick: bookkeeping
			for (Shell sh : shells) {
				if (sh.tick0 != tick || sh.range > 0) continue;
				GroundTactician tc = tacs[sh.shooter];
				GroundTrack tg = tc.memory.target();
				sh.targetId = tg == null ? 0 : tg.id;
				Tgt target = find(sc, sh.targetId);
				double[] gunW = turrets[sh.shooter].trunnionWorld();
				if (!sc.targets.isEmpty() && sc.targets.get(0).killedT >= 0) shotsAfterKill++;   // GV-13: rounds at a hull already destroyed
				sh.suppress = tc.memory.lastSuppressTick == tick;   // GV-21: a round into a just-hidden person's cover
				if (sh.suppress) {
					suppressShots++;
					if (suppressT < 0) suppressT = time;
				}
				if (tg != null && (tg.heard || !tg.everSeen())) blindShots++;   // GV-14: a round laid on a heard / reported spot
				if (tg != null && tg.age(tick) > tr.vanishTicks + 10 && !sh.suppress) staleShots++;   // GV-18: a round at a track with no fix for over a second
				if (target != null) {
					sh.range = Math.hypot(target.x - gunW[0], target.z - gunW[2]);
					sh.losAtFire = trueLos(t, gunW[0], gunW[1] + 0.5, gunW[2], target.x, target.y, target.z);
					double reach = GroundBallistics.maxRange(target.y - gunW[1]);
					if (sh.range > reach + 10.0) outOfReach++;
					maxShotRange = Math.max(maxShotRange, sh.range);
					minShotRange = Math.min(minShotRange, sh.range);
				} else {
					sh.range = 1;
					sh.losAtFire = true;
				}
				if (!sh.losAtFire && !sh.suppress) blockedShots++;
				if (target != null && sh.losAtFire && smoke.blocks(gunW[0], gunW[1] + 0.5, gunW[2], target.x, target.y, target.z)) shotsScreened++;
				if (sh.moving) movingShots++;
				// GV-21 P3: a round of ours (the platoon / team 1) at a target a live mate fights too (focus fire)
				if (!teamMode || sc.teams[sh.shooter] == 1) {
					ownShots++;
					if (tg != null) {
						for (int j = 0; j < n; j++) {
							if (j == sh.shooter || crews[j].dead || teamMode && sc.teams[j] != sc.teams[sh.shooter]) continue;
							if (tacs[j].memory.targetId == tg.id && fighting(tacs[j].memory.mode)) {
								focusShots++;
								break;
							}
						}
					}
				}
				if (sh.shooter == 0) shot0 = true;
				shots++;
				if (teamMode) {
					proxies[sh.shooter].lastFireTick = tick;   // its gun heard, its flash seen
					teamShots[sc.teams[sh.shooter]]++;
					if (contactT >= 0 && time - (lastShotT >= 0 ? lastShotT : contactT) > quietMax) {
						quietMax = time - (lastShotT >= 0 ? lastShotT : contactT);
						quietFrom = lastShotT >= 0 ? lastShotT : contactT;
					}
					lastShotT = time;
				}
				if (firstShotT < 0) {
					firstShotT = time;
					yAtFirstShot = tanks[sh.shooter].gs().y();
				}
				if (holdT >= 0) shotsAfterHold++;
				if (repairT >= 0) shotsAfterRepair++;
				events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"shot %d m%s (trunnion y %.2f, hull y %.2f, pitch %.1f deg)\"},", time, sh.shooter, Math.round(sh.range), sh.losAtFire ? "" : " NO-LOS", gunW[1], tanks[sh.shooter].gs().y(), Math.toDegrees(Math.atan2(sh.vy, Math.hypot(sh.vx, sh.vz)))));
			}
			// GV-21 coax rounds asked this tick: the person nearest the aim point, true line from beside the muzzle, then a dispersion roll
			for (int i = 0; i < n; i++) {
				if (!(gunPorts[i] instanceof Gun gp) || gp.coaxQ.isEmpty()) continue;
				double[] mz = guns[i].muzzle();
				for (double[] q : gp.coaxQ) {
					if (coaxFirstT < 0 && i == 0) coaxFirstT = time;
					Tgt best = null;
					double bd = 3.0;
					for (Tgt g : sc.targets) {
						if (!g.present(time) || g.tankIdx >= 0) continue;
						double dd = Math.hypot(g.x - q[0], g.z - q[2]);
						if (dd < bd) {
							bd = dd;
							best = g;
						}
					}
					if (best == null || mz == null) continue;
					if (!trueLos(t, mz[0], mz[1], mz[2], best.x, best.y, best.z)) {
						coaxBlocked++;
						continue;
					}
					double rr = Math.hypot(best.x - mz[0], best.z - mz[2]), sd = Math.tan(Math.toRadians(q[3])) * rr;
					if (rr > q[4]) continue;
					if (Math.abs(coaxRng.nextGaussian() * sd) <= best.radius + 0.1 && Math.abs(coaxRng.nextGaussian() * sd) <= best.height * 0.5) {
						if (i == 0) coaxHits++;
						if (best.kind == GroundTrack.FOOT) best.dmg += 0.25;   // a player: 20 health, 5 a round
						if (best.killHits > 0 && best.dmg >= best.killHits - 1.0e-9 && best.killedT < 0) {
							best.killedT = time;
							best.vanishAt = time;
							events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"target %d killed by the coax\"},", time, i, best.id));
						}
					}
				}
				gp.coaxQ.clear();
			}
			// shells in flight
			for (Shell sh : shells) {
				if (sh.outcome != 0) continue;
				if (tick - sh.tick0 > 200) {
					sh.outcome = 4;
					continue;
				}
				double sp = Math.sqrt(sh.vx * sh.vx + sh.vy * sh.vy + sh.vz * sh.vz);
				double drag = Math.min(0.01 * sp, sp);
				double ax = -sh.vx / sp * drag, ay = -sh.vy / sp * drag - sh.gravity, az = -sh.vz / sp * drag;
				double nx = sh.x + sh.vx + 0.5 * ax, ny = sh.y + sh.vy + 0.5 * ay, nz = sh.z + sh.vz + 0.5 * az;
				for (int s = 1; s <= 16 && sh.outcome == 0; s++) {
					double f = s / 16.0;
					double qx = sh.x + (nx - sh.x) * f, qy = sh.y + (ny - sh.y) * f, qz = sh.z + (nz - sh.z) * f;
					for (Tgt g : sc.targets) {
						if (!g.present(time)) continue;
						if (g.tankIdx >= 0 && sc.teams[g.tankIdx] == sc.teams[sh.shooter]) continue;   // GV-18: own team = the friend check below
						if (g.dist(qx, qy, qz) <= 0.0) {
							sh.outcome = 1;
							g.hits++;
							g.dmg += g.kind == GroundTrack.FOOT ? sh.dmgFoot : sh.dmgHull;
							hits++;
							if (g.tankIdx >= 0) {
								// GV-18: an AI tank hit — its crew takes 1 / teamKillHits and knows where the round came from
								GroundState sg = tanks[sh.shooter].gs();
								Crew c = crews[g.tankIdx];
								c.hit(tick, sg.x(), sg.z(), 1.0 / g.killHits);
								teamHits[sc.teams[sh.shooter]]++;
								events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"HIT by %d hp %.2f\"},", time, g.tankIdx, sh.shooter, c.hp));
								if (g.dmg >= g.killHits - 1.0e-9) {
									c.dead = true;
									int tm = sc.teams[g.tankIdx];
									boolean all = true;
									for (int j = 0; j < n; j++) if (sc.teams[j] == tm && !crews[j].dead) all = false;
									if (all && teamDeadT[tm] < 0) teamDeadT[tm] = time;
								}
							}
							if (g.killHits > 0 && g.dmg >= g.killHits - 1.0e-9 && g.killedT < 0) {
								g.killedT = time;
								g.vanishAt = time;   // destroyed: no more fire, off the field
								events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"target %d destroyed\"},", time, sh.shooter, g.id));
							}
							if (g.firstSmokeT >= 0) hitsAfterSmoke++;
							if (g.smokeOnHit > 0 && time - g.lastSmokeT >= 10.0) {
								// the hit hull smokes toward the gun that hit it (the GV-11 crew rule, scripted)
								g.smokeOnHit--;
								g.lastSmokeT = time;
								if (g.firstSmokeT < 0) g.firstSmokeT = time;
								GroundState sg = tanks[sh.shooter].gs();
								double gy = sight.ground(g.x, g.z);
								smoke.screen(sight, g.x, Double.isNaN(gy) ? g.y : gy, g.z, Math.atan2(sg.x() - g.x, sg.z() - g.z), tr);
								events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"target %d smokes\"},", time, sh.shooter, g.id));
							}
							events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"hit target %d\"},", time, sh.shooter, g.id));
							break;
						}
					}
					if (sh.outcome != 0) break;
					for (int j = 0; j < n; j++) {
						if (j == sh.shooter || tick - sh.tick0 < 1) continue;
						if (teamMode && sc.teams[j] != sc.teams[sh.shooter]) continue;   // GV-18: an enemy tank is hit through its target box
						GroundState g = tanks[j].gs();
						if (boxDist(qx, qy, qz, g.x(), g.y(), g.z(), g.yaw(), 4.0, 2.5, 1.4) <= 0.0) {
							if (crews[j].dead) {   // GV-21 P3: a mate's wreck stops the round (no mate any more: the lane rule ignores it, as in the game)
								sh.outcome = 2;
								wreckHits++;
								break;
							}
							sh.outcome = 3;
							friendlyHits++;
							events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"HIT FRIEND %d\"},", time, sh.shooter, j));
							break;
						}
					}
					if (sh.outcome != 0) break;
					if (qy < groundTrue(t, qx, qz)) {
						sh.outcome = 2;
						groundHits++;
						// GV-21: an HE round bursting within 3 m of a person (in the open or behind the wall it hit) - splash
						Tgt near = find(sc, sh.targetId);
						if (near != null && near.kind == GroundTrack.FOOT && near.present(time) && Math.hypot(qx - near.x, qz - near.z) <= 3.0) {
							splashNear++;
							near.dmg += 0.5;
							if (near.killHits > 0 && near.dmg >= near.killHits - 1.0e-9 && near.killedT < 0) {
								near.killedT = time;
								near.vanishAt = time;
							}
						}
						if (replayAll || sc.replay) events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"round into the ground at %.1f %.1f %.1f (%.0f m short)\"},", time, sh.shooter, qx, qy, qz, find(sc, sh.targetId) == null ? -1.0 : Math.hypot(qx - find(sc, sh.targetId).x, qz - find(sc, sh.targetId).z)));
					}
				}
				sh.x = nx;
				sh.y = ny;
				sh.z = nz;
				sh.vx += ax;
				sh.vy += ay;
				sh.vz += az;
			}
			// GV-15 missiles in flight: home on the locked hull (accelerate 1.6 blocks/tick ×1.06 for 8 ticks, then 2.6), hit within its
			// radius + 1 m; lost when the hull is gone for good or after 15 s
			for (Missile ms : missiles) {
				if (ms.outcome != 0) continue;
				Tgt g = find(sc, ms.targetId);
				if (g == null || !g.present(time) || tick - ms.tick0 > 300) {
					if (tick - ms.tick0 > 20 || g == null) ms.outcome = 4;
					continue;
				}
				ms.speed = tick - ms.tick0 < 8 ? ms.speed * 1.06 : 2.6;
				double dx = g.x - ms.x, dy = g.y - ms.y, dz = g.z - ms.z, dm = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (dm <= g.radius + 1.0 + ms.speed) {
					ms.outcome = 1;
					missileHits++;
					hits++;
					g.hits++;
					g.dmg += 1.5;
					events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"missile hit target %d\"},", time, ms.shooter, g.id));
					if (g.killHits > 0 && g.dmg >= g.killHits - 1.0e-9 && g.killedT < 0) {
						g.killedT = time;
						g.vanishAt = time;
						events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"target %d destroyed\"},", time, ms.shooter, g.id));
					}
					continue;
				}
				ms.x += dx / dm * ms.speed;
				ms.y += dy / dm * ms.speed;
				ms.z += dz / dm * ms.speed;
			}
			for (int i = 0; i < n; i++) {
				GroundTrack mt = tacs[i].memory.target();
				if (tacs[i].order.missile && mt != null && mt.kind == GroundTrack.FOOT) missileOrderFoot++;
			}
			// GV-13: the game's TR-6 G track crush — a fence / thin wall a point of the hull's outline runs into (front, tail, either side
			// while turning) faster than the obstacle needs is broken before the hull stops on it; slower, it stands like any wall. The
			// point's speed into the obstacle comes from the outline's pose last tick and now (no yaw-rate sign convention to get wrong)
			for (int i = 0; i < n; i++) {
				GroundState gs = tanks[i].gs();
				double hd = GroundNavBridge.yawToNavHeading(gs.yaw());
				if (!Double.isNaN(crushPrev[i][0])) {
					double fx = Math.sin(hd), fz = Math.cos(hd), rx = fz, rz = -fx;
					double ph = crushPrev[i][2], pfx = Math.sin(ph), pfz = Math.cos(ph), prx = pfz, prz = -pfx;
					double hl = 0.5 * model.length + 0.3, hw = 0.5 * model.width + 0.3;
					for (int side = 0; side < 4; side++) {
						boolean ends = side < 2;
						double sg = side % 2 == 0 ? 1.0 : -1.0, span = ends ? hw - 0.3 : hl - 0.3;
						for (double q = -span; q <= span + 1.0e-9; q += 0.5) {
							double a = ends ? sg * hl : q, c = ends ? q : sg * hw;
							double px = gs.x() + fx * a + rx * c, pz = gs.z() + fz * a + rz * c;
							double need = t.crushNeedAt(px, pz);
							if (Double.isNaN(need)) continue;
							double qx = crushPrev[i][0] + pfx * a + prx * c, qz = crushPrev[i][1] + pfz * a + prz * c;
							double nx = ends ? sg * fx : sg * rx, nz = ends ? sg * fz : sg * rz;
							double vn = ((px - qx) * nx + (pz - qz) * nz) / DT;
							if (vn > 0.5 && vn >= need && t.crushAt(px, pz)) {
								crushes++;
								// replay: every crushed column with its cell (the 2D demo removes it from the map at that time)
								events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"crushed %d at %d %d\"},", time, i, crushes,
										(int) Math.floor(px), (int) Math.floor(pz)));
							}
						}
					}
				}
				crushPrev[i][0] = gs.x();
				crushPrev[i][1] = gs.z();
				crushPrev[i][2] = hd;
			}
			// physics
			for (int i = 0; i < n; i++) tanks[i].run(DT);
			travelled0 += Math.abs(tanks[0].gs().speed()) * DT;   // GV-20
			// GV-20 debugging: -Dtac.trace=scenario prints tank 0 once a second (-Dtac.every=ticks)
			if (sc.name.equals(System.getProperty("tac.trace")) && tick % Integer.getInteger("tac.every", 20) == 0) {
				for (int i = 0; i < (teamMode || Boolean.getBoolean("tac.traceAll") ? n : 1); i++) {
					GroundState g = tanks[i].gs();
					System.err.println(String.format(Locale.ROOT, "TT %s %.2f #%d x %.2f z %.2f v %.2f pitch %.1f gear %d eng %.2f yaw %.0f mode %s hp %.2f wall %.3f drv %s", sc.name, tick * DT, i, g.x(), g.z(),
							g.speed(), Math.toDegrees(g.pitch()), tanks[i].solver.gearbox().gear(), tanks[i].solver.gearbox().engine(), Math.toDegrees(GroundNavBridge.yawToNavHeading(g.yaw())), tacs[i].memory.mode, crews[i].hp, tanks[i].wallPush,
							(tanks[i].lastOut == null ? "-" : String.valueOf(tanks[i].lastOut.status())) + " " + navs[i].branch + " | " + tacs[i].order.why.replace(' ', '_') + " brk " + String.format(Locale.ROOT, "%.1f,%.1f", tacs[i].memory.breakX, tacs[i].memory.breakZ)
							+ " pilot " + pilots[i].mode + (pilots[i].route() == null ? " noroute" : String.format(Locale.ROOT, " st%d len %.1f prog %.1f goal %.1f,%.1f cap %.1f capHere %.1f", pilots[i].route().status,
									pilots[i].route().length(), pilots[i].follower.progress, pilots[i].route().goalX, pilots[i].route().goalZ, pilots[i].follower.cap,
									pilots[i].route().capAt(pilots[i].follower.progress)))));
				}
			}
			// GV-21 P4 debugging: -Dtac.local=scenario -Dtac.localFrom/To=s [-Dtac.localTank=i] turn on that tank's local-planner candidate trace (stdout)
			if (sc.name.equals(System.getProperty("tac.local"))) {
				double tl = tick * DT;
				int lt = Math.min(n - 1, Integer.getInteger("tac.localTank", 0));
				pilots[lt].local.trace = tl >= Double.parseDouble(System.getProperty("tac.localFrom", "0")) && tl < Double.parseDouble(System.getProperty("tac.localTo", "1"));
				if (pilots[lt].local.trace && System.getProperty("tac.localMap") != null) {
					GroundState g0 = tanks[lt].gs();
					GroundRoute rr = pilots[lt].route();
					if (rr != null) {
						StringBuilder rl = new StringBuilder(String.format(Locale.ROOT, "ROUTE prog %.1f hdg %.0f:", pilots[lt].follower.progress, Math.toDegrees(g0.yaw())));
						for (int q = 0; q < rr.n(); q++) rl.append(String.format(Locale.ROOT, " (%.1f,%.1f)", rr.x[q], rr.z[q]));
						System.out.println(rl);
					}
					for (int dz = -12; dz <= 12; dz++) {
						StringBuilder ml = new StringBuilder(String.format(Locale.ROOT, "MAP z%6.1f ", g0.z() + dz));
						for (int dx = -12; dx <= 12; dx++) {
							int c8 = pilots[lt].map.clear8At(g0.x() + dx, g0.z() + dz);
							ml.append(dx == 0 && dz == 0 ? " @@" : String.format(Locale.ROOT, "%3d", Math.max(-9, Math.min(99, c8))));
						}
						System.out.println(ml);
					}
				}
			}
			// GV-21 P3 debugging: -Dtac.trk=scenario prints each tank's target track once a second
			if (sc.name.equals(System.getProperty("tac.trk")) && tick % Integer.getInteger("tac.trkEvery", 20) == 0) {
				for (int i = 0; i < n; i++) {
					GroundTrack kt = tacs[i].memory.target();
					if (kt == null) continue;
					System.err.println(String.format(Locale.ROOT, "TK %.2f #%d id %d age %d los %d losAge %d fixVis %b heard %b shared %b still %d v %.2f seenAge %d lastShotAge %d mode %s",
							time, i, kt.id, kt.age(tick), kt.losState, kt.losTick == Long.MIN_VALUE ? -1 : tick - kt.losTick, kt.fixVisible, kt.heard, kt.shared, kt.stillSince,
							kt.speed(), kt.seenTick == Long.MIN_VALUE ? -1 : tick - kt.seenTick, tacs[i].memory.lastShotTick == Long.MIN_VALUE ? -1 : tick - tacs[i].memory.lastShotTick, tacs[i].memory.mode)
							+ String.format(Locale.ROOT, " smokeFire %d gate %s pos %.1f,%.1f trk %.1f,%.1f trueLos %b", tacs[i].memory.smokeFire, tacs[i].memory.fireGate, tanks[i].gs().x(), tanks[i].gs().z(), kt.x, kt.z,
							trueLos(t, tanks[i].gs().x(), tanks[i].gs().y() + 2.5, tanks[i].gs().z(), kt.x, kt.y + 1.0, kt.z)));
				}
			}
			// GV-20: weave legs tank 0 starts while hurt under its rules' weaveHp (GV-17: hurt, it takes the reload cover instead)
			if (tacs[0].memory.weaves > weaves0) {
				if (crews[0].hp < (teamMode && sc.teams[0] == 2 ? trB : tr).weaveHp) hurtWeaves++;
				weaves0 = tacs[0].memory.weaves;
			}
			// GV-18 AI-vs-AI: contact = a tank sees the other side; then how long nobody fires and how long everyone stands still
			if (teamMode) {
				boolean ended = teamDeadT[1] >= 0 || teamDeadT[2] >= 0;
				if (contactT < 0) {
					for (int i = 0; i < n && contactT < 0; i++) {
						GroundTrack trk = crews[i].dead ? null : tacs[i].memory.target();
						if (trk != null && trk.everSeen() && !trk.heard) contactT = time;
					}
				}
				if (contactT >= 0 && !ended) {
					contactTicks++;
					boolean still = true;
					for (int i = 0; i < n; i++) if (!crews[i].dead && Math.abs(tanks[i].gs().speed()) > 1.0) still = false;
					if (still) stillTicks++;
				}
				if (ended && time > Math.max(teamDeadT[1], teamDeadT[2]) + 2.0) {
					tick++;
					break;
				}
			}
			if (sc.groupEnd) {
				// GV-21 P3: one side gone - every armed target destroyed, or all our hulls
				boolean gone = true;
				double last = -1;
				for (Tgt g : sc.targets) {
					if (g.killHits <= 0 || g.fireEvery <= 0) continue;
					if (g.killedT < 0) gone = false;
					else last = Math.max(last, g.killedT);
				}
				double endAt = gone ? last : ourWipeT;
				if (endAt >= 0 && time > endAt + 2.0) {
					tick++;
					break;
				}
			}
			// metrics per tick
			for (int i = 0; i < n; i++) {
				GroundTactician tc = tacs[i];
				// GV-21 P4: the longest stand of one living tank yielding (a wingman yielded 30 s to its leader parked in cover in the street)
				yieldRun[i] = !crews[i].dead && navs[i].branch.startsWith("nav:yield@") && Math.abs(tanks[i].gs().speed()) < 0.3 ? yieldRun[i] + 1 : 0;
				if (yieldRun[i] > yieldMaxTicks) yieldMaxTicks = yieldRun[i];
				if (!crews[i].dead && (tc.memory.mode == GroundMode.SEARCH || tc.memory.mode == GroundMode.CLOSE)) {
					Tgt wg = find(sc, tc.memory.targetId);
					if (wg != null && wg.killedT >= 0 && time > wg.killedT + 2.0) wreckSearchTicks++;
				}
				for (GroundTrack trk : tc.memory.tracks) {
					if (!trk.used) continue;
					Tgt g = find(sc, trk.id);
					if (g != null && g.exempt) exemptTracked = true;
					if (g != null && g.kind == GroundTrack.HELI) heliTracked = true;
					if (detectT < 0 && trk.everSeen() && !trk.shared && g != null && !g.exempt) detectT = time - g.appearAt;   // GV-14: seen, not heard / reported
					if (firstLosT < 0 && trk.losState == GroundTrack.LOS_CLEAR && g != null) firstLosT = time - g.appearAt;
				}
				GroundMode mode = tc.memory.mode;
				if (mode != lastMode[i]) {
					lastMode[i] = mode;
					events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"mode %s\"},", time, i, mode.name()));
					if (mode == GroundMode.HOLD && holdT < 0) {
						holdT = time;
						GroundState g = tanks[i].gs();
						holdMoveX = g.x();
						holdMoveZ = g.z();
					}
					if (mode == GroundMode.SEARCH && searchT < 0) searchT = time;
					if (mode == GroundMode.BREAK && breakT < 0) breakT = time;
					if ((mode == GroundMode.ENGAGE || mode == GroundMode.FLANK) && firstEngageT < 0) firstEngageT = time;
				}
				if (coverT < 0 && mode == GroundMode.BREAK && tc.memory.breakSafeSince >= 0) coverT = time;
				if (i == 0 && !crews[0].dead && tc.memory.targetId != 0
						&& (mode == GroundMode.ENGAGE || mode == GroundMode.SCOOT || mode == GroundMode.FLANK || mode == GroundMode.CLOSE)) {
					fightTicks++;
					if (Math.abs(tanks[0].gs().speed()) > 1.0) fightMovingTicks++;
				}
				if (i == 0 && !sc.targets.isEmpty() && sc.targets.get(0).fireEvery > 0 && sc.targets.get(0).present(time) && !crews[0].dead) {
					GroundState gs = tanks[0].gs();
					Tgt th = sc.targets.get(0);
					double hd = GroundNavBridge.yawToNavHeading(gs.yaw()), toThreat = Math.atan2(th.x - gs.x(), th.z - gs.z());
					double off = Math.toDegrees(Math.abs(Math.atan2(Math.sin(hd - toThreat), Math.cos(hd - toThreat))));
					if (mode == GroundMode.ENGAGE && Math.abs(gs.speed()) < 0.3 && tc.memory.hasFirePos()) {
						angleSum += off;
						angleTicks++;
						// GV-12: the stance once settled (2 s standing on the spot, the pivot done): the hull is hit and scoots every few seconds
						// in tac_angle, so angleMean is mostly arrival headings (11-03: a nose-on mutant read 37° there)
						if (++standTicks >= 40 && Math.abs(gs.yawRate()) < 0.05) {
							settledSum += off;
							settledTicks++;
						}
					} else {
						standTicks = 0;
					}
					if (mode == GroundMode.BREAK && Math.abs(gs.speed()) > 0.5) {
						if (off > 100.0) rearTicks++;
						if (gs.speed() < -0.3) reverseTicks++;
					}
				}
				if (i == 0 && !sc.targets.isEmpty() && sc.targets.get(0).fireEvery > 0 && sc.targets.get(0).present(time) && sc.targets.get(0).killedT < 0 && !crews[0].dead) {
					GroundState gs = tanks[0].gs();
					Tgt th = sc.targets.get(0);
					double ey = th.y + th.height * 0.5, hy = gs.y() + 0.2, ty = gs.y() + 1.2;
					boolean exposed = trueLos(t, th.x, ey, th.z, gs.x(), hy, gs.z()) && !smoke.blocks(th.x, ey, th.z, gs.x(), hy, gs.z())
							|| trueLos(t, th.x, ey, th.z, gs.x(), ty, gs.z()) && !smoke.blocks(th.x, ey, th.z, gs.x(), ty, gs.z());
					boolean loaded = guns[0].loaded();
					if (exposed) exposedTicks0++;
					if (!loaded && guns[0].shots() > 0) {
						reloadTicks0++;
						if (exposed) reloadExposed0++;
					}
					loadedExposedRun = exposed && loaded && !shot0 ? loadedExposedRun + DT : 0.0;
					loadedExposedMax = Math.max(loadedExposedMax, loadedExposedRun);
					GroundTrack tt = tc.memory.target();
					boolean lostRecently = tt != null && tt.everSeen() && tt.losState != GroundTrack.LOS_CLEAR && tt.losTick != Long.MIN_VALUE && tick - tt.losTick <= 60;
					lostIdleRun = lostRecently && loaded && Math.abs(gs.speed()) < 0.5 ? lostIdleRun + DT : 0.0;
					lostIdleMax = Math.max(lostIdleMax, lostIdleRun);
				}
				if (i == 0 && losRegainT < 0 && !sc.targets.isEmpty() && sc.targets.get(0).firstSmokeT >= 0 && time > sc.targets.get(0).firstSmokeT + 1.5) {
					GroundTrack tt = tc.memory.target();
					if (tt != null && tt.visible(tick, tr.losHold)) losRegainT = time - sc.targets.get(0).firstSmokeT;
				}
				if (repairT >= 0 && i == sc.immobileTank) {
					GroundState g = tanks[i].gs();
					movedAfterRepair = Math.max(movedAfterRepair, Math.hypot(g.x() - repairX, g.z() - repairZ));
				}
				if (holdT >= 0 && i == sc.immobileTank) {
					GroundState g = tanks[i].gs();
					holdMoved = Math.max(holdMoved, Math.hypot(g.x() - holdMoveX, g.z() - holdMoveZ));
				}
				if (mode == GroundMode.SEARCH) {
					GroundState g = tanks[i].gs();
					if (Math.hypot(g.x() - tc.memory.searchX, g.z() - tc.memory.searchZ) < 25.0) searchReached = true;
				}
				// GV-21: why the gun itself holds while the gate is open (laying, hull rolling, reloading...), replay diagnosis of slow first rounds
				if ((replayAll || sc.replay) && guns[i] != null) {
					String gb = tc.memory.targetId == 0 || !tc.memory.fireGate.isEmpty() ? "" : String.valueOf(guns[i].blockReason());
					if (!gb.equals(lastGun[i] == null ? "" : lastGun[i])) {
						lastGun[i] = gb;
						events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"gun %s\"},", time, i, gb.isEmpty() ? "-" : gb));
					}
				}
				// GV-18: why the gun holds (the fire gate), when it changes while a target is held (replay diagnosis of quiet stretches)
				String gate = tc.memory.targetId == 0 ? "" : tc.memory.fireGate;
				if (!gate.equals(lastGate[i])) {
					lastGate[i] = gate;
					if (replayAll || sc.replay) events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"gate %s\"},", time, i, gate.isEmpty() ? "open" : gate));
				}
				if (tc.planner.lastEventTick == tick && !tc.planner.lastEvent.equals(lastTacEvent[i])) {
					lastTacEvent[i] = tc.planner.lastEvent;
					events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"%s\"},", time, i, tc.planner.lastEvent));
					if (tc.planner.lastEvent.endsWith("hull-down")) hullDownEvent = true;
					if (tc.planner.lastEvent.equals("search given up") && giveUpT < 0) giveUpT = time;
					if (tc.planner.lastEvent.equals("march done")) marchDone = true;
				}
				if (pilots[i].lastEventTick == budget.tick && !pilots[i].lastEvent.equals(lastEvent[i])) {
					lastEvent[i] = pilots[i].lastEvent;
					events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"nav %s\"},", time, i, pilots[i].lastEvent));
				}
			}
			// hull boxes of two tanks overlapping (collision), and the closest they came
			for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
				GroundState a = tanks[i].gs(), b = tanks[j].gs();
				double ha = GroundNavBridge.yawToNavHeading(a.yaw()), hb = GroundNavBridge.yawToNavHeading(b.yaw());
				if (GroundNavMath.boxesOverlap(a.x(), a.z(), ha, rules.halfLength, rules.halfWidth, b.x(), b.z(), hb, rules.halfLength, rules.halfWidth, 0.0)) {
					overlapTicks++;
					events.append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"overlap with %d\"},", time, i, j));
				}
				minGapRun = Math.min(minGapRun, Math.hypot(a.x() - b.x(), a.z() - b.z()));
			}
			// flank spread: both fighting the same target → angle between their bearings from it
			if (n >= 2 && sc.targets.size() > 0) {
				Tgt g = sc.targets.get(0);
				GroundState a = tanks[0].gs(), b = tanks[1].gs();
				if (fighting(tacs[0].memory.mode) && fighting(tacs[1].memory.mode)) {
					double ba = Math.atan2(a.x() - g.x, a.z() - g.z), bb = Math.atan2(b.x() - g.x, b.z() - g.z);
					flankSpread = Math.max(flankSpread, Math.toDegrees(Math.abs(Math.atan2(Math.sin(ba - bb), Math.cos(ba - bb)))));
				}
			}
			if (rp != null && tick % frameEvery == 0) {
				writeFrame(rp, firstFrame, time, tanks, pilots, tacs, n, sc, routeWritten, platoon, shells, tick, smoke);
				firstFrame = false;
			}
		}
		if (rp != null) {
			rp.print("],\"events\":[" + (events.length() > 0 ? events.substring(0, events.length() - 1) : "") + "]}");
			rp.close();
		}
		// report
		String name = sc.name;
		int engageTicks = 0, hullTicks = 0, scoots = 0, searches = 0;
		long laneRefusals = 0;
		double tacMs = 0;
		for (GroundTactician tc : tacs) {
			engageTicks += tc.memory.engageTicks;
			hullTicks += tc.memory.hullDownTicks;
			scoots += tc.memory.scoots;
			searches += tc.memory.firePosSearches;
			laneRefusals += tc.laneRefusals + tc.memory.laneBlocks;
			tacMs += tc.msPerTick();
		}
		int tracked = 0;
		for (GroundTactician tc : tacs) for (GroundTrack trk : tc.memory.tracks) if (trk.used) tracked++;
		out(sb, name, "time", tick * DT);
		out(sb, name, "travelled", travelled0);   // GV-20 driving: how far tank 0 drove, stuck events, a partial route (goal unreachable)
		out(sb, name, "navStuck", pilots[0].stuckEventsTotal);
		out(sb, name, "partial", pilots[0].partial ? 1 : 0);
		out(sb, name, "detectT", detectT);
		out(sb, name, "firstLosT", firstLosT);
		out(sb, name, "firstShotT", firstShotT);
		out(sb, name, "reactFirst", firstShotT >= 0 && firstLosT >= 0 ? firstShotT - firstLosT : -1);   // GV-21: first clear sight to first round
		out(sb, name, "firstEngageT", firstEngageT);
		out(sb, name, "shots", shots);
		out(sb, name, "hits", hits);
		out(sb, name, "hitRate", shots > 0 ? (double) hits / shots : -1);
		out(sb, name, "blockedShots", blockedShots);
		out(sb, name, "friendlyHits", friendlyHits);
		out(sb, name, "laneRefusals", laneRefusals);
		out(sb, name, "groundHits", groundHits);
		out(sb, name, "outOfReach", outOfReach);
		out(sb, name, "movingShots", movingShots);
		out(sb, name, "fightMoveFrac", fightTicks > 0 ? (double) fightMovingTicks / fightTicks : -1);
		// GV-21 WoT scorecard (tank 0 vs the armed target 0; -1 when the scenario has none)
		out(sb, name, "loadedExposedMax", loadedExposedMax);
		out(sb, name, "reloadExposedFrac", reloadTicks0 > 0 ? (double) reloadExposed0 / reloadTicks0 : -1);
		out(sb, name, "exposedT", exposedTicks0 * DT);
		out(sb, name, "lostIdleMax", lostIdleMax);
		// GV-21 pressure: HE into cover, coax
		out(sb, name, "suppressShots", suppressShots);
		out(sb, name, "suppressT", suppressT);
		out(sb, name, "splashNear", splashNear);
		out(sb, name, "coaxRounds", tacs[0].memory.coaxRounds);
		out(sb, name, "coaxHits", coaxHits);
		out(sb, name, "coaxBlocked", coaxBlocked);
		out(sb, name, "coaxFirstT", coaxFirstT);
		out(sb, name, "maxShotRange", maxShotRange);
		out(sb, name, "minShotRange", shots > 0 ? minShotRange : -1);
		out(sb, name, "yAtFirstShot", yAtFirstShot);
		out(sb, name, "hullDownFrac", engageTicks > 0 ? (double) hullTicks / engageTicks : 0);
		out(sb, name, "hullDownEvent", hullDownEvent ? 1 : 0);
		out(sb, name, "scoots", scoots);
		out(sb, name, "firePosSearches", searches);
		out(sb, name, "tracked", tracked);
		out(sb, name, "exemptTracked", exemptTracked ? 1 : 0);
		out(sb, name, "heliTracked", heliTracked ? 1 : 0);
		out(sb, name, "flankSpread", flankSpread);
		out(sb, name, "holdT", holdT);
		out(sb, name, "holdMoved", holdMoved);
		out(sb, name, "shotsAfterHold", shotsAfterHold);
		long smokes = 0;
		int avoids = 0, repairs = 0, breaks = 0;
		for (int i = 0; i < n; i++) {
			smokes += tacs[i].smokes;
			avoids += navs[i].avoids;
			repairs += tacs[i].memory.repairs;
			breaks += tacs[i].memory.breaks;
		}
		out(sb, name, "smokes", smokes);
		out(sb, name, "firstSmokeT", firstSmokeT);
		out(sb, name, "smokeBlocked", smokeBlocked);
		out(sb, name, "repairT", repairT);
		out(sb, name, "repairDur", repairT >= 0 && !Double.isNaN(sc.immobileAt) ? repairT - sc.immobileAt : -1);
		out(sb, name, "repairs", repairs);
		out(sb, name, "hitsInRepair", hitsInRepair);
		out(sb, name, "shotsAfterRepair", shotsAfterRepair);
		out(sb, name, "movedAfterRepair", movedAfterRepair);
		out(sb, name, "mobileEnd", pics[0].immobile ? 0 : 1);
		out(sb, name, "breakT", breakT);
		out(sb, name, "breaks", breaks);
		out(sb, name, "coverT", coverT);
		out(sb, name, "hitsAfterCover", hitsAfterCover);
		out(sb, name, "enemyShots", enemyShots);
		out(sb, name, "hitsTaken", crews[0].hitsTaken);
		out(sb, name, "hpEnd", crews[0].hp);
		out(sb, name, "deadT", deadT);
		out(sb, name, "avoids", avoids);
		out(sb, name, "hitsAfterSmoke", hitsAfterSmoke);
		out(sb, name, "angleMean", angleTicks > 0 ? angleSum / angleTicks : -1);
		out(sb, name, "angleSettled", settledTicks > 0 ? settledSum / settledTicks : -1);
		out(sb, name, "crushes", crushes);
		out(sb, name, "enemyMisses", enemyMisses);
		// GV-13 duels: when the first target was destroyed, and the outcome (1 it died first, −1 we died first, 0 neither)
		double killT = sc.targets.isEmpty() ? -1 : sc.targets.get(0).killedT;
		if (teamMode) {
			// GV-18: team 1's view — killT team 2 wiped out, deadT team 1 wiped out; how long the fight stood still
			killT = teamDeadT[2];
			deadT = teamDeadT[1];
			double end = killT >= 0 && deadT >= 0 ? Math.min(killT, deadT) : Math.max(killT, deadT);
			double stop = end >= 0 ? end : tick * DT;
			if (contactT >= 0 && stop - (lastShotT >= 0 ? lastShotT : contactT) > quietMax) {
				quietMax = stop - (lastShotT >= 0 ? lastShotT : contactT);
				quietFrom = lastShotT >= 0 ? lastShotT : contactT;
			}
			out(sb, name, "endT", end);
			out(sb, name, "contactT", contactT);
			out(sb, name, "quietMax", contactT >= 0 ? quietMax : -1);
			out(sb, name, "quietFrom", quietFrom);   // GV-20: when the longest quiet stretch began
			out(sb, name, "stillFrac", contactTicks > 0 ? (double) stillTicks / contactTicks : -1);
			out(sb, name, "shotsA", teamShots[1]);
			out(sb, name, "shotsB", teamShots[2]);
			out(sb, name, "hitsA", teamHits[1]);
			out(sb, name, "hitsB", teamHits[2]);
		}
		out(sb, name, "killT", killT);
		out(sb, name, "outcome", killT >= 0 && (deadT < 0 || killT < deadT) ? 1 : deadT >= 0 ? -1 : 0);
		// GV-21 P3: the platoon's (team 1's) fight - enemies destroyed, own hulls lost, hits taken, health left, when the last enemy fell, the
		// win (all of them before all of us), the share of our rounds at a target a live mate fought too
		int grpEnemy = 0, grpEnemyDead = 0, grpOwnDead = 0, grpHits = 0;
		double grpKillT = -1, grpHp = 0, wipe = ourWipeT;
		if (teamMode) {
			for (int i = 0; i < n; i++) {
				if (sc.teams[i] == 2) {
					grpEnemy++;
					if (crews[i].dead) grpEnemyDead++;
				} else {
					if (crews[i].dead) grpOwnDead++;
					grpHits += crews[i].hitsTaken;
					grpHp += crews[i].hp;
				}
			}
			grpKillT = teamDeadT[2];
			wipe = teamDeadT[1];
		} else {
			for (Tgt g : sc.targets) {
				if (g.killHits <= 0 || g.fireEvery <= 0) continue;
				grpEnemy++;
				if (g.killedT >= 0) {
					grpEnemyDead++;
					grpKillT = Math.max(grpKillT, g.killedT);
				}
			}
			if (grpEnemyDead < grpEnemy) grpKillT = -1;
			for (int i = 0; i < n; i++) {
				if (crews[i].dead) grpOwnDead++;
				grpHits += crews[i].hitsTaken;
				grpHp += crews[i].hp;
			}
		}
		out(sb, name, "grpEnemyDead", grpEnemyDead);
		out(sb, name, "grpOwnDead", grpOwnDead);
		out(sb, name, "grpHitsTaken", grpHits);
		out(sb, name, "grpHp", grpHp);
		out(sb, name, "grpKillT", grpKillT);
		out(sb, name, "grpWin", grpEnemy > 0 && grpKillT >= 0 && (wipe < 0 || grpKillT < wipe) ? 1 : wipe >= 0 ? -1 : 0);
		out(sb, name, "focusFrac", ownShots > 0 ? (double) focusShots / ownShots : -1);
		out(sb, name, "ownShots", ownShots);
		out(sb, name, "wreckHits", wreckHits);
		out(sb, name, "wreckSearch", wreckSearchTicks * DT);
		out(sb, name, "yieldMax", yieldMaxTicks * DT);
		out(sb, name, "shotsAfterKill", shotsAfterKill);
		out(sb, name, "blindShots", blindShots);
		out(sb, name, "staleShots", staleShots);
		long launched = 0;
		for (GroundTactician tc : tacs) launched += tc.missiles;
		out(sb, name, "missiles", launched);
		out(sb, name, "missileHits", missileHits);
		out(sb, name, "missileOrderFoot", missileOrderFoot);
		out(sb, name, "peeks", tacs[0].memory.peeks);
		out(sb, name, "weaves", tacs[0].memory.weaves);   // GV-17 fight-on-the-move legs
		out(sb, name, "hurtWeaves", hurtWeaves);
		out(sb, name, "peekTicks", tacs[0].memory.peekTicks);
		out(sb, name, "vanished", tacs[0].memory.vanished);
		out(sb, name, "settledTicks", settledTicks);
		out(sb, name, "rearTicks", rearTicks);
		out(sb, name, "reverseTicks", reverseTicks);
		out(sb, name, "shotsScreened", shotsScreened);
		out(sb, name, "losRegainT", losRegainT);
		out(sb, name, "enemySmokeT", sc.targets.isEmpty() ? -1 : sc.targets.get(0).firstSmokeT);
		int smokeFlanks = 0;
		for (GroundTactician tc : tacs) smokeFlanks += tc.memory.smokeFlanks;
		out(sb, name, "smokeFlanks", smokeFlanks);
		out(sb, name, "searchT", searchT);
		out(sb, name, "searchReached", searchReached ? 1 : 0);
		out(sb, name, "giveUpT", giveUpT);
		out(sb, name, "marchDone", marchDone ? 1 : 0);
		out(sb, name, "tacMsAvg", tacMs / n);
		out(sb, name, "tacMsP99", GroundNavHarness.percentile(tickTac, tickCount, 0.99));
		out(sb, name, "raysPerTick", (double) sight.rays / Math.max(1, tick));
		out(sb, name, "raysDenied", sightBudget.raysDenied);
		out(sb, name, "coarseBlocked", sightBudget.coarseBlocked);
		boolean flip = false;
		int hardHits = 0;
		for (GroundBench.Tank k : tanks) {
			if (k.maxRoll > 60 || k.maxPitch > 60) flip = true;
			if (k.wallPush > 0.5) hardHits++;
		}
		out(sb, name, "flip", flip ? 1 : 0);
		out(sb, name, "wallTanks", hardHits);
		out(sb, name, "wallPush0", tanks[0].wallPush);   // GV-20: our hull's wall contact (point-seconds / points)
		out(sb, name, "wallPushMax", java.util.Arrays.stream(tanks).mapToDouble(k -> k.wallPush).max().orElse(0.0));
		int endMode = tacs[0].memory.mode.ordinal();
		out(sb, name, "endMode", endMode);
		out(sb, name, "ammo0", guns[0].ammo());
		double minGap = 1e9;
		for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
			GroundState a = tanks[i].gs(), b = tanks[j].gs();
			minGap = Math.min(minGap, Math.hypot(a.x() - b.x(), a.z() - b.z()));
		}
		out(sb, name, "vehGapEnd", n > 1 ? minGap : -1);
		out(sb, name, "vehGapMin", n > 1 ? minGapRun : -1);
		out(sb, name, "vehOverlap", overlapTicks);
		int shooters = 0;
		for (GroundTactician tc : tacs) if (tc.shots > 0) shooters++;
		out(sb, name, "shooters", shooters);
		return sb.toString();
	}

	static boolean fighting(GroundMode m) {
		return m == GroundMode.ENGAGE || m == GroundMode.SCOOT || m == GroundMode.FLANK || m == GroundMode.CLOSE || m == GroundMode.HOLD || m == GroundMode.SEARCH
				|| m == GroundMode.REPAIR || m == GroundMode.BREAK;
	}

	/** GV-18: an AI tank's target box follows the tank (centre 0.3 m over its body origin ≈ 1.3 m over the ground, nav heading, velocity). */
	static void proxyAt(Tgt g, GroundState gs) {
		double h = GroundNavBridge.yawToNavHeading(gs.yaw());
		g.x = gs.x();
		g.z = gs.z();
		g.y = gs.y() + 0.3;
		g.heading = h;
		g.vx = Math.sin(h) * gs.speed();
		g.vz = Math.cos(h) * gs.speed();
	}

	/**
	 * GV-18 AI-vs-AI duel: team 1 at (ax, az) facing ah, team 2 at (bx, bz) facing bh, both T-72s under the real tactics, vision and the
	 * game's test intel (as the red / blue test tanks), one shared nav map, 4 rounds kill; the guns' dispersion and start poses vary with
	 * the seed.
	 */
	static Scen mirror(String name, SynthTerrain terrain, double ax, double az, double ah, double bx, double bz, double bh, int seed) {
		Scen s = new Scen(name);
		s.terrain = terrain;
		s.tank(ax, az, ah).tank(bx, bz, bh);
		s.teams = new int[] {1, 2};
		s.intelErr = 15.0;   // the game's test intel: each enemy reported once when it shows up, within 15 m (GroundTacTest.report)
		s.seed = seed;
		s.jitter = seed;
		s.homeX = ax;
		s.homeZ = az;
		s.timeLimit = 180.0;
		s.replay = seed == 1;
		return s;
	}

	/**
	 * GV-21 P3 (user 11-14 "坦克之间的协同"): a platoon of T-72s ({@code ours}: x, z each; the first leads, the rest follow with the platoon net
	 * and GV-2 stations) against scripted GV-13 gunners at {@code theirs} (still; each fires at the nearest live hull it sees; 4 hits destroy
	 * one; hard = 3 s reload, 85 %, 3 hits kill ours). One intel report of each at the start, as the campaign's.
	 */
	static Scen group(String name, SynthTerrain terrain, double[][] ours, double h, double[][] theirs, int seed, boolean hard) {
		Scen s = new Scen(name);
		s.terrain = terrain;
		for (double[] o : ours) s.tank(o[0], o[1], h);
		s.platoon = ours.length - 1;
		for (int k = 0; k < theirs.length; k++) {
			Tgt e = vehicle(k + 1, still(theirs[k][0], theirs[k][1]));
			armed(e, 2.0, hard ? 60 : 80, hard ? 0.34 : 0.25);
			e.killHits = 4;
			e.hitP = hard ? 0.85 : 0.8;
			e.gunner = new Random(4242L * seed + 17 + 7919L * k);
			s.target(e);
		}
		s.homeX = ours[0][0];
		s.homeZ = ours[0][1];
		s.seed = seed;
		s.jitter = seed;
		s.groupEnd = true;
		s.intelEvery = 30.0;
		s.timeLimit = 180.0;
		s.replay = seed == 1;
		return s;
	}

	/** GV-21 P3: an AI-vs-AI fight of platoons - team 1 at {@code a} facing ah, team 2 at {@code b} facing bh, both under the real tactics. */
	static Scen teamFight(String name, SynthTerrain terrain, double[][] a, double ah, double[][] b, double bh, int seed) {
		Scen s = new Scen(name);
		s.terrain = terrain;
		int[] teams = new int[a.length + b.length];
		int i = 0;
		for (double[] o : a) {
			s.tank(o[0], o[1], ah);
			teams[i++] = 1;
		}
		for (double[] o : b) {
			s.tank(o[0], o[1], bh);
			teams[i++] = 2;
		}
		s.teams = teams;
		s.intelErr = 15.0;
		s.seed = seed;
		s.jitter = seed;
		s.homeX = a[0][0];
		s.homeZ = a[0][1];
		s.timeLimit = 240.0;
		s.replay = seed == 1;
		return s;
	}

	static Tgt find(Scen sc, long id) {
		for (Tgt g : sc.targets) if (g.id == id) return g;
		return null;
	}

	/** Distance from a point to an oriented box (GV-1 yaw: forward = (sin yaw, −cos yaw)). */
	static double boxDist(double px, double py, double pz, double cx, double cy, double cz, double yaw, double hl, double hw, double hh) {
		double dx = px - cx, dy = py - cy, dz = pz - cz;
		double fx = Math.sin(yaw), fz = -Math.cos(yaw);
		double along = dx * fx + dz * fz, across = dx * fz - dz * fx;
		double ex = Math.max(0, Math.abs(across) - hw), ey = Math.max(0, Math.abs(dy) - hh), ez = Math.max(0, Math.abs(along) - hl);
		return Math.sqrt(ex * ex + ey * ey + ez * ez);
	}

	// ------------------------------------------------------------------ replay (GV-2 format + GV-4 extension)
	static void writeHead(PrintWriter w, Scen sc, SynthTerrain t, int n, GroundModel model) {
		w.print("{\"format\":\"radaraddon-ground-nav-replay-1\",\"ext\":\"gv4-tactics-1\",\"scenario\":\"" + sc.name + "\",\"dt\":" + (DT * frameEvery) + ",\"vehicles\":" + n
				+ ",\"hull\":{\"length\":" + model.length + ",\"width\":" + model.width + "},\"targets\":[");
		for (int i = 0; i < sc.targets.size(); i++) {
			Tgt g = sc.targets.get(i);
			w.print((i > 0 ? "," : "") + "{\"id\":" + g.id + ",\"kind\":" + g.kind + ",\"radius\":" + g.radius + ",\"height\":" + g.height + ",\"exempt\":" + g.exempt + "}");
		}
		w.print("],\"map\":{\"x0\":" + t.x0 + ",\"z0\":" + t.z0 + ",\"w\":" + t.w + ",\"h\":" + t.h + ",\"classRows\":[");
		for (int z = 0; z < t.h; z++) {
			StringBuilder sb = new StringBuilder();
			int run = 0, last = -1;
			for (int x = 0; x <= t.w; x++) {
				int c = x < t.w ? (t.loaded(x + t.x0, z + t.z0) ? t.cls[z * t.w + x] : 0) : -1;
				if (c == last) run++;
				else {
					if (last >= 0) sb.append(last).append('x').append(run).append(' ');
					last = c;
					run = 1;
				}
			}
			w.print((z > 0 ? "," : "") + "\"" + sb.toString().trim() + "\"");
		}
		w.print("],\"heightRows\":[");
		for (int z = 0; z < t.h; z++) {
			StringBuilder sb = new StringBuilder();
			int run = 0;
			double last = Double.NaN;
			for (int x = 0; x <= t.w; x++) {
				double c = x < t.w ? (t.loaded(x + t.x0, z + t.z0) ? Math.round(t.hgt[z * t.w + x] * 4) / 4.0 : -1) : Double.NEGATIVE_INFINITY;
				if (c == last) run++;
				else {
					if (!Double.isNaN(last)) sb.append(last == Math.floor(last) ? Long.toString((long) last) : Double.toString(last)).append('x').append(run).append(' ');
					last = c;
					run = 1;
				}
			}
			w.print((z > 0 ? "," : "") + "\"" + sb.toString().trim() + "\"");
		}
		w.print("],\"crush\":[");
		boolean firstC = true;
		for (int z = 0; z < t.h; z++) {
			for (int x = 0; x < t.w; x++) {
				int i = z * t.w + x;
				if (Float.isNaN(t.crushNeed[i])) continue;
				w.print((firstC ? "" : ",") + "[" + (x + t.x0) + "," + (z + t.z0) + "," + t.crushNeed[i] + "]");
				firstC = false;
			}
		}
		w.print("]},\"frames\":[");
	}

	static void writeFrame(PrintWriter w, boolean first, double time, GroundBench.Tank[] tanks, GroundNavPilot[] pilots, GroundTactician[] tacs, int n, Scen sc,
			GroundRoute[] routeWritten, GroundPlatoon platoon, List<Shell> shells, long tick, GroundSmokeField smoke) {
		StringBuilder sb = new StringBuilder();
		sb.append(first ? "" : ",").append("{\"t\":").append(String.format(Locale.ROOT, "%.2f", time)).append(",\"v\":[");
		for (int i = 0; i < n; i++) {
			GroundState g = tanks[i].gs();
			com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = pilots[i].intent;
			sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.2f,%.2f,%.2f,%.3f,%.2f,%d,\"%s\",%.2f,%.3f]", g.x(), g.z(), g.y(),
					GroundNavBridge.yawToNavHeading(g.yaw()), g.speed(), in.mode, in.why, in.speed, in.curvature));
		}
		sb.append("]");
		boolean any = false;
		for (int i = 0; i < n; i++) {
			GroundRoute r = pilots[i].route();
			if (r == null || r == routeWritten[i]) continue;
			sb.append(any ? "," : ",\"routes\":{").append("\"").append(i).append("\":[");
			for (int p = 0; p < r.n(); p++) sb.append(p > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.1f,%.1f,%.1f]", r.x[p], r.z[p], r.vCap[p]));
			sb.append("]");
			routeWritten[i] = r;
			any = true;
		}
		if (any) sb.append("}");
		sb.append(",\"cand\":[");
		for (int i = 0; i < n; i++) {
			sb.append(i > 0 ? "," : "").append("[");
			int c = pilots[i].local.bestCount;
			for (int p = 0; p < c; p += 2) sb.append(p > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.1f,%.1f]", pilots[i].local.bestX[p], pilots[i].local.bestZ[p]));
			sb.append("]");
		}
		sb.append("]");
		if (platoon != null) {
			sb.append(String.format(Locale.ROOT, ",\"platoon\":{\"lambda\":%.2f,\"cap\":%.1f,\"slots\":[", platoon.lambda, platoon.suggestedCap));
			for (int i = 0; i < platoon.followers.length; i++) sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.1f,%.1f]", platoon.slotX[i], platoon.slotZ[i]));
			sb.append("]}");
		}
		// GV-4 extension: tactics per vehicle, targets, line of sight, shells in flight
		sb.append(",\"tac\":[");
		for (int i = 0; i < n; i++) {
			GroundTactician tc = tacs[i];
			sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "[%d,\"%s\",%d,%d,%s,%s,%d,\"%s\"]", tc.memory.mode.ordinal(), tc.order.why.replace('"', '\''),
					tc.memory.targetId, tc.order.fire ? 1 : 0, num(tc.memory.firePosX), num(tc.memory.firePosZ), tc.memory.firePosHullDown ? 1 : 0, tc.order.mode.name()));
		}
		sb.append("],\"tgt\":[");
		boolean firstT = true;
		for (Tgt g : sc.targets) {
			if (!g.present(time)) continue;
			sb.append(firstT ? "" : ",").append(String.format(Locale.ROOT, "[%d,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%d]", g.id, g.x, g.z, g.y, g.vx, g.vz, g.kind, g.hits));
			firstT = false;
		}
		sb.append("],\"los\":[");
		boolean firstL = true;
		for (int i = 0; i < n; i++) {
			for (GroundTrack trk : tacs[i].memory.tracks) {
				if (!trk.used) continue;
				sb.append(firstL ? "" : ",").append(String.format(Locale.ROOT, "[%d,%d,%d,%d,%.1f,%.1f]", i, trk.id, trk.losState, trk.shared ? 1 : 0, trk.x, trk.z));
				firstL = false;
			}
		}
		sb.append("],\"shells\":[");
		boolean firstS = true;
		for (Shell sh : shells) {
			if (sh.outcome != 0 || sh.tick0 > tick) continue;
			sb.append(firstS ? "" : ",").append(String.format(Locale.ROOT, "[%d,%.1f,%.1f,%.1f]", sh.shooter, sh.x, sh.z, sh.y));
			firstS = false;
		}
		// GV-13: live smoke clouds [x, z, radius now] (grown as the field's blocks() grows them)
		sb.append("],\"smk\":[");
		boolean firstK = true;
		for (int k = 0; k < smoke.count(); k++) {
			if (smoke.until(k) <= tick || smoke.born(k) > tick) continue;
			double rad = smoke.radius(k) * Math.min(1.0, 0.25 + (tick - smoke.born(k)) / smoke.grow);
			sb.append(firstK ? "" : ",").append(String.format(Locale.ROOT, "[%.1f,%.1f,%.1f]", smoke.x(k), smoke.z(k), rad));
			firstK = false;
		}
		sb.append("]}");
		w.print(sb);
	}

	static String num(double v) {
		return Double.isNaN(v) ? "null" : String.format(Locale.ROOT, "%.1f", v);
	}

	// ------------------------------------------------------------------ unit checks ("C 名 值")
	static void c(StringBuilder sb, String name, boolean ok) {
		sb.append("C ").append(name).append(' ').append(ok ? 1 : 0).append('\n');
	}

	static String unit() {
		StringBuilder sb = new StringBuilder();
		// ballistics: flat reach 370..400 m (GV-3: about 390), higher gun = longer, lower = shorter, monotone
		double flat = GroundBallistics.flatRange();
		c(sb, "reach_flat", flat > 370 && flat < 400);
		c(sb, "reach_high_ground", GroundBallistics.maxRange(-15) > flat + 15 && GroundBallistics.maxRange(-15) < flat + 80);
		c(sb, "reach_low_ground", GroundBallistics.maxRange(15) < flat - 15);
		boolean mono = true;
		for (int dh = -79; dh <= 80; dh++) mono &= GroundBallistics.maxRange(dh) <= GroundBallistics.maxRange(dh - 1) + 1e-9;
		c(sb, "reach_monotone", mono);
		// GV-21 coax: bursts of coaxBurst rounds coaxGap ticks apart, coaxPause between, a belt change after coaxBelt; nothing off target
		{
			GroundTacRules cr = new GroundTacRules();
			com.yourname.radaraddon.ai.ground.tac.GroundCoax cx = new com.yourname.radaraddon.ai.ground.tac.GroundCoax(cr);
			int first = 0;
			for (long tt = 0; tt < (cr.coaxBurst - 1) * cr.coaxGap + cr.coaxPause; tt++) if (cx.trigger(tt, true, 0.5)) first++;   // up to the next burst
			c(sb, "coax_burst", first == cr.coaxBurst);
			com.yourname.radaraddon.ai.ground.tac.GroundCoax off = new com.yourname.radaraddon.ai.ground.tac.GroundCoax(cr);
			int offAim = 0;
			for (long tt = 0; tt < 200; tt++) if (off.trigger(tt, true, cr.coaxCone + 2.0)) offAim++;
			c(sb, "coax_needs_lay", offAim == 0);
			com.yourname.radaraddon.ai.ground.tac.GroundCoax belt = new com.yourname.radaraddon.ai.ground.tac.GroundCoax(cr);
			int n1 = 0;
			long tt = 0;
			for (; n1 < cr.coaxBelt && tt < 100000; tt++) if (belt.trigger(tt, true, 0.0)) n1++;
			boolean gap = true;
			for (long k = tt; k < tt + cr.coaxReload - 2; k++) if (belt.trigger(k, true, 0.0)) gap = false;
			c(sb, "coax_belt_change", n1 == cr.coaxBelt && gap);
		}
		// GV-21: firing spots the gun cannot depress onto the target from (bench 11-12 wenc_town: a hills street raised the nose, the target
		// lay under the gun's floor): a 1:4 rise under the hull toward the target refuses a line 1.3° down (-15° to the hull, the T-72's
		// floor 13°); the same spot toward the downhill side, flat ground, and the rule off are fine
		{
			GroundTacRules dr = new GroundTacRules();
			dr.depressCheck = true;
			com.yourname.radaraddon.ai.ground.tac.GroundFirePos dp = new com.yourname.radaraddon.ai.ground.tac.GroundFirePos(dr);
			GroundTacRules off = new GroundTacRules();
			off.depressCheck = false;
			SynthTerrain ft = new SynthTerrain(-100, -100, 300, 300, ScenarioLib.FORD).setHeight(-100, -100, 200, 200, 64.0);
			SynthTerrain rt = new SynthTerrain(-100, -100, 300, 300, ScenarioLib.FORD).setHeight(-100, -100, -10, 200, 61.5).setHeight(10, -100, 200, 200, 66.5);
			for (int x = -10; x < 10; x++) rt.setHeight(x, -100, x + 1, 200, 64.0 + 0.25 * x);
			Sight flatS = new Sight(ft), riseS = new Sight(rt);
			double gy = 64.0 + dr.gunHeight;
			c(sb, "depress_flat_ok", dp.depressible(flatS, 0.5, gy, 0.5, 67.5, gy - 2.0, 0.5));
			c(sb, "depress_rise_refused", !dp.depressible(riseS, 0.5, gy, 0.5, 67.5, gy - 2.0, 0.5));
			c(sb, "depress_downhill_ok", dp.depressible(riseS, 0.5, gy, 0.5, -66.5, gy - 2.0, 0.5));
			c(sb, "depress_rule_off", new com.yourname.radaraddon.ai.ground.tac.GroundFirePos(off).depressible(riseS, 0.5, gy, 0.5, 67.5, gy - 2.0, 0.5));
		}
		// GV-13 crush-aware nav: a fence line (one layer, needs 1 m/s) reads CRUSH at the ground height, not a cliff — the hull may plan
		// through it and the clearance ignores it — but the local layer only lets an outline into it at 1 m/s or more; a 15 m/s wall is
		// blocked outright (over crushNeedMax)
		{
			SynthTerrain ct = ScenarioLib.std().crushWall(20, 40, 21, 80, 1.5, 1.0).crushWall(40, 40, 41, 80, 2.0, 15.0);
			GroundNavRules cr = new GroundNavRules(GroundModel.T72);
			GroundNavMap cm = new GroundNavMap(ct, cr);
			GroundNavBudget cb = new GroundNavBudget();
			for (int k = 0; k < 200; k++) {
				cb.beginTick();
				cm.ensureDerivedAround(30, 60, 2, cb);
			}
			c(sb, "crush_cell_class", cm.classAt(20.5, 60.5) == com.yourname.radaraddon.ai.ground.nav.GroundCell.CRUSH && cm.waterDepthAt(20.5, 60.5) == 1.0);
			c(sb, "crush_fence_drivable", cm.clear8At(20.5, 60.5) >= cr.clearNeed8);
			c(sb, "crush_thick_blocked", cm.clear8At(40.5, 60.5) < cr.clearNeed8);
			com.yourname.radaraddon.ai.ground.nav.GroundLocal cl = new com.yourname.radaraddon.ai.ground.nav.GroundLocal(cr);
			// hull centre 3.8 m west of the fence, nose east (nav heading π/2): the front outline points stand in the fence column
			c(sb, "crush_slow_refused", cl.crushTooSlow(cm, 16.8, 60.5, Math.PI / 2, 0.4));
			c(sb, "crush_fast_allowed", !cl.crushTooSlow(cm, 16.8, 60.5, Math.PI / 2, 2.0));
			c(sb, "crush_clear_pose", !cl.crushTooSlow(cm, 10.0, 60.5, Math.PI / 2, 0.0));
		}
		// GV-11 smoke: a screen thrown east 25 m out blocks the line east through it, not the line north, not the line under the
		// threshold of its life; the smoke sight is blocked where the terrain sight is clear; terrainOnly() ignores the smoke
		{
			GroundTacRules sr = new GroundTacRules();
			GroundSmokeField f = new GroundSmokeField();
			f.setTick(100);
			SynthTerrain st = ScenarioLib.std();
			Sight base = new Sight(st);
			f.screen(base, 0.0, 64.0, 60.0, Math.PI / 2, sr);
			c(sb, "smoke_not_before_burst", !f.blocks(0.0, 66.0, 60.0, 200.0, 66.0, 60.0));
			f.setTick(100 + sr.smokeDelay + 60);   // burst, grown to full size (the game cloud: 25 % → 100 % over 60 ticks)
			c(sb, "smoke_blocks_toward", f.blocks(0.0, 66.0, 60.0, 200.0, 66.0, 60.0));
			c(sb, "smoke_spans_width", f.blocks(0.0, 66.0, 60.0, 200.0, 66.0, 60.0 + 30.0) && f.blocks(0.0, 66.0, 60.0, 200.0, 66.0, 60.0 - 30.0));
			c(sb, "smoke_not_sideways", !f.blocks(0.0, 66.0, 60.0, 0.0, 66.0, 260.0));
			GroundSmokeSight ss = new GroundSmokeSight(base, f);
			c(sb, "smoke_sight_blocks", base.rayClear(0.0, 67.0, 60.0, 200.0, 67.0, 60.0) && !ss.rayClear(0.0, 67.0, 60.0, 200.0, 67.0, 60.0)
					&& ss.screened(0.0, 67.0, 60.0, 200.0, 67.0, 60.0) && ss.terrainOnly() == base);
			f.setTick(100 + sr.smokeDelay + sr.smokeLife + 1);
			c(sb, "smoke_expires", !f.blocks(0.0, 66.0, 60.0, 200.0, 66.0, 60.0) && f.live() == 0);
		}
		// GV-17 weave rule (GV-20: its platoon bench overlap no longer shows in 12 jitter seeds): a lone hull weaves, one with a mate 10 m off not
		{
			com.yourname.radaraddon.ai.ground.tac.GroundPlanner wp = new com.yourname.radaraddon.ai.ground.tac.GroundPlanner(new GroundTacRules());
			com.yourname.radaraddon.ai.ground.tac.GroundPicture wpic = new com.yourname.radaraddon.ai.ground.tac.GroundPicture();
			com.yourname.radaraddon.ai.ground.tac.GroundTrack wt = new com.yourname.radaraddon.ai.ground.tac.GroundTrack();
			wt.kind = com.yourname.radaraddon.ai.ground.tac.GroundTrack.VEHICLE;
			boolean alone = wp.weaveAllowed(wpic, wt, 200.0, true, true, true);
			wpic.mates = 1;
			wpic.mateX[0] = 10.0;
			wpic.mateZ[0] = 0.0;
			c(sb, "weave_not_beside_mate", alone && !wp.weaveAllowed(wpic, wt, 200.0, true, true, true));
		}
		// coarse LOS: flat clear; a 3 m wall between blocks; a wall beside the line does not
		SynthTerrain t = ScenarioLib.std();
		Sight s = new Sight(t);
		c(sb, "los_flat_clear", GroundLos.coarseClear(s, 0, 66, 60, 200, 65, 60));
		t.fill(100, 55, 104, 66, GroundCell.SOLID);   // 4 m thick: a 1 m wall slips between coarse samples and is the ray's job
		c(sb, "los_wall_blocks", !GroundLos.coarseClear(s, 0, 66, 60, 200, 65, 60));
		c(sb, "los_wall_aside", GroundLos.coarseClear(s, 0, 66, 40, 200, 65, 40));
		// budget: rays rationed, coarse-blocked lines cost no ray
		GroundSightBudget b = new GroundSightBudget();
		b.raysPerTick = 2;
		b.beginTick();
		int r1 = GroundLos.check(s, b, 0, 66, 40, 200, 65, 40), r2 = GroundLos.check(s, b, 0, 66, 40, 200, 65, 40), r3 = GroundLos.check(s, b, 0, 66, 40, 200, 65, 40);
		c(sb, "budget_rays", r1 == GroundTrack.LOS_CLEAR && r2 == GroundTrack.LOS_CLEAR && r3 == GroundTrack.LOS_UNKNOWN && b.raysDenied == 1);
		b.beginTick();
		int r4 = GroundLos.check(s, b, 0, 66, 60, 200, 65, 60);
		c(sb, "budget_coarse_no_ray", r4 == GroundTrack.LOS_BLOCKED && b.raysUsed() == 0);
		// hull-down geometry: a 1.6 m ridge 24 m ahead covers the running gear (1.2) and not the gun (2.0, clearing by 0.3)
		SynthTerrain h = ScenarioLib.std().ridgeX(20, 1.6, 12);
		Sight hs = new Sight(h);
		com.yourname.radaraddon.ai.ground.tac.GroundFirePos fp = new com.yourname.radaraddon.ai.ground.tac.GroundFirePos(new GroundTacRules());
		double g5 = hs.ground(-4, 60);
		c(sb, "hulldown_cover", fp.hullCovered(hs, -4, g5 + 1.2, 60, 290, 64 + 1.5, 60));
		c(sb, "hulldown_gun_clear", GroundLos.clearAbove(hs, -4, g5 + 2.0, 60, 290, 64.5, 60, 0.3));
		c(sb, "hulldown_on_crest_none", !fp.hullCovered(hs, 20, hs.ground(20, 60) + 1.2, 60, 290, 64 + 1.5, 60));
		c(sb, "hulldown_flat_none", !fp.hullCovered(s, 5, 64 + 1.2, 40, 290, 64 + 1.5, 40));
		// road graph: waypoints follow the route through the middle vertex
		GroundRoadGraph rg = new GroundRoadGraph();
		int a = rg.addVertex(0, 0), m = rg.addVertex(100, 100), z = rg.addVertex(200, 0);
		rg.addEdge(a, m, null);
		rg.addEdge(m, z, null);
		double[] w = rg.waypoints(2, 1, 198, 3, 50, 50);
		boolean viaMid = false;
		for (int i = 0; i + 1 < w.length; i += 2) if (Math.hypot(w[i] - 100, w[i + 1] - 100) < 1) viaMid = true;
		c(sb, "road_waypoints_via_vertex", viaMid && w.length >= 8 && w[w.length - 2] == 198 && w[w.length - 1] == 3);
		c(sb, "road_offnet_goal_only", rg.waypoints(1000, 1000, 1200, 1000, 50, 50).length == 2);
		// GV-15: the RCWS angle convention (yaw 0 = +Z, +90 = −X, pitch + = down), the rate limit, the missile job
		{
			double[] dv = new double[3];
			boolean round = true;
			double[][] vs = {{0, 0, 1}, {-1, 0, 0}, {0.3, -0.2, -0.9}, {0.5, 0.4, 0.2}};
			for (double[] v : vs) {
				double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
				GroundRcwsAim.dir(GroundRcwsAim.yawDeg(v[0], v[1], v[2]), GroundRcwsAim.pitchDeg(v[0], v[1], v[2]), dv);
				round &= Math.abs(dv[0] - v[0] / l) < 1e-9 && Math.abs(dv[1] - v[1] / l) < 1e-9 && Math.abs(dv[2] - v[2] / l) < 1e-9;
			}
			c(sb, "rcws_angles", round && Math.abs(GroundRcwsAim.yawDeg(0, 0, 1)) < 1e-9 && Math.abs(GroundRcwsAim.yawDeg(-1, 0, 0) - 90.0) < 1e-9
					&& GroundRcwsAim.pitchDeg(0, -1, 1) > 44.9 && Math.abs(GroundRcwsAim.navHeading(90.0) + Math.PI / 2) < 1e-9);
			GroundRcwsAim ra = new GroundRcwsAim();
			ra.seed(0.0, 0.0);
			double e40 = 0, e80 = 0;
			for (int k = 1; k <= 80; k++) {
				double e = ra.slew(180.0, 0.0);
				if (k == 40) e40 = e;
				if (k == 80) e80 = e;
			}
			c(sb, "rcws_slew_rate", Math.abs(e40 - 90.0) < 0.5 && e80 < 1e-6);
			GroundRcwsAim mj = new GroundRcwsAim();
			boolean job = mj.ready(0, 1) && !mj.ready(0, 0);
			mj.start(0, 7);
			job &= mj.busy() && !mj.ready(10, 1) && !mj.aimTimedOut(mj.aimTimeout) && mj.aimTimedOut(mj.aimTimeout + 1);
			mj.lockFailed(100);
			job &= !mj.busy() && !mj.ready(150, 1) && mj.ready(100 + mj.failCool, 1);
			mj.start(300, 7);
			mj.launched(310, 180.0);
			int gt = mj.guideTicks(180.0);
			job &= mj.busy() && !mj.guideDone(310 + gt - 1) && mj.guideDone(310 + gt) && gt >= 80;
			mj.end(310 + gt);
			job &= !mj.busy() && !mj.ready(310 + gt + 1, 1) && mj.ready(310 + gt + mj.launchGap, 1) && mj.launched == 1 && mj.lockFails == 1;
			c(sb, "rcws_missile_job", job);
		}
		// GV-14: a heard / reported fix never makes a track visible, even with a clear line to the spot (the gun is never laid on a sound):
		// reported east of a tank whose hull and gun face west, then silent — the line to the spot is clear, nobody has seen it
		{
			GroundTacRules vr = new GroundTacRules();
			com.yourname.radaraddon.ai.ground.tac.GroundSense vs = new com.yourname.radaraddon.ai.ground.tac.GroundSense(vr);
			com.yourname.radaraddon.ai.ground.tac.GroundMemory vm = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
			GroundObs vo = new GroundObs();
			vo.set(9, GroundTrack.FOOT, 150, 64.9, 60, 0, 0, 0, 0.4, 1.8, 0);
			vo.reportErr = 5.0;
			GroundObs[] vobs = {vo};
			Sight vsight = new Sight(ScenarioLib.std());
			GroundSightBudget vb = new GroundSightBudget();
			vb.beginTick();
			vs.tick(vm, 0, -30, 67, 60, -Math.PI / 2, -Math.PI / 2, vobs, 1, vsight, vb);
			GroundTrack ht = vm.track(9);
			vm.targetId = 9;
			vo.set(9, GroundTrack.FOOT, 150, 64.9, 60, 0, 0, 0, 0.4, 1.8, 0);
			vb.beginTick();
			vs.tick(vm, 4, -30, 67, 60, -Math.PI / 2, -Math.PI / 2, vobs, 1, vsight, vb);
			c(sb, "heard_not_visible", ht != null && ht.heard && ht.losState == GroundTrack.LOS_CLEAR && !ht.visible(4, vr.losHold) && !ht.everSeen());
			// the same candidate in the gunner's sight (hull and gun east): seen within a second
			GroundTrack seen = null;
			long at = 0;
			for (int k = 2; k <= 6 && (seen == null || !seen.everSeen()); k++) {
				at = 4L * k;
				vb.beginTick();
				vs.tick(vm, at, -30, 67, 60, Math.PI / 2, Math.PI / 2, vobs, 1, vsight, vb);
				seen = vm.track(9);
			}
			c(sb, "seen_in_gunner_sight", seen != null && seen.everSeen() && !seen.heard && seen.visible(at, vr.losHold) && at <= 24);
		}
		// platoon share: a fix reported by member 0 shows up as a shared track for member 1, never with a line of sight
		GroundPlatoonNet net = new GroundPlatoonNet();
		GroundTacRules tr = new GroundTacRules();
		com.yourname.radaraddon.ai.ground.tac.GroundMemory m0 = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4), m1 = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
		GroundTrack tk = m0.allocate(7, 100);
		tk.x = 50;
		tk.z = 60;
		tk.lastSeen = 100;
		tk.losState = GroundTrack.LOS_CLEAR;
		tk.losTick = 100;
		net.report(0, m0, 100, tr.memoryTtl);
		net.merge(1, m1, 101, tr.memoryTtl);
		GroundTrack sh = m1.track(7);
		c(sb, "share_merge", sh != null && sh.shared && sh.x == 50 && sh.losState == GroundTrack.LOS_UNKNOWN && !sh.visible(101, tr.losHold));
		// GV-21 P4: the telemetry line is one JSON object - a reason with quotes / a backslash / a newline escaped, no NaN, the keys there
		{
			GroundPicture tp0 = new GroundPicture();
			tp0.x = 1.25;
			tp0.z = -3.5;
			com.yourname.radaraddon.ai.ground.tac.GroundMemory tm0 = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
			GroundTrack tt0 = tm0.allocate(7, 0);
			tt0.x = 100;
			tm0.targetId = 7;
			tm0.fireGate = "看不见";
			com.yourname.radaraddon.ai.ground.tac.GroundOrder to0 = new com.yourname.radaraddon.ai.ground.tac.GroundOrder();
			to0.why = "接敌 \"街口\" \\ 1\n2";
			String js = com.yourname.radaraddon.ai.ground.tac.GroundTacStatusLine.json("tick", 9, "123", tp0, tm0, to0, new GroundTacRules(), 20, 1, 1, 80.0, 12.0, false, 0, 30, "", 3);
			int depth = 0, maxDepth = 0;
			boolean inStr = false, ok = true;
			for (int i = 0; i < js.length(); i++) {
				char ch = js.charAt(i);
				if (inStr) {
					if (ch == '\\') i++;
					else if (ch == '"') inStr = false;
					else if (ch < 0x20) ok = false;
				} else if (ch == '"') inStr = true;
				else if (ch == '{' || ch == '[') maxDepth = Math.max(maxDepth, ++depth);
				else if (ch == '}' || ch == ']') depth--;
			}
			c(sb, "telemetry_line_json", ok && !inStr && depth == 0 && js.startsWith("{\"t\":\"gv_tank\"") && js.endsWith("}") && !js.contains("NaN")
					&& js.contains("\"why\":\"接敌 \\\"街口\\\" \\\\ 1\\u000a2\"") && js.contains("\"tgt\":7") && js.contains("\"goal\":null"));
		}
		// GV-21 P3: a lost member (re-ranked away) leaves no engagement in the net; a destruction report drops a mate's older track, not a
		// newer one, and an older fix is neither published nor merged again
		{
			GroundPlatoonNet kn = new GroundPlatoonNet();
			kn.engaging[2] = 7;
			kn.members = 3;
			kn.trim(2);
			c(sb, "net_trim_lost", kn.engagedBy(7, 0) == 0 && kn.members == 2);
			com.yourname.radaraddon.ai.ground.tac.GroundMemory km = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
			GroundTrack kOld = km.allocate(7, 100);
			kOld.lastSeen = 100;
			GroundTrack kNew = km.allocate(8, 100);
			kNew.lastSeen = 130;
			km.targetId = 7;
			kn.killed(7, 120);
			kn.killed(8, 120);
			int dropped = kn.forgetKilled(km, 125, tr.killedTtl);
			c(sb, "net_kill_shared", dropped == 1 && km.track(7) == null && km.track(8) != null && km.targetId == 0);
			com.yourname.radaraddon.ai.ground.tac.GroundMemory km2 = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4), km3 = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
			GroundTrack k2 = km2.allocate(7, 100);
			k2.lastSeen = 110;
			kn.report(1, km2, 126, tr.memoryTtl);
			kn.merge(2, km3, 127, tr.memoryTtl);
			c(sb, "net_kill_stale", km3.track(7) == null);
			// an own fix of the last second is not overwritten by a mate's fresher one (it stays the gun's own track); an older one is
			GroundPlatoonNet fresh = new GroundPlatoonNet();
			com.yourname.radaraddon.ai.ground.tac.GroundMemory mA = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4), mB = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
			GroundTrack ownB = mB.allocate(9, 100);
			ownB.lastSeen = 100;
			GroundTrack seenA = mA.allocate(9, 100);
			seenA.lastSeen = 105;
			seenA.x = 77;
			fresh.report(0, mA, 106, tr.memoryTtl);
			fresh.merge(1, mB, 110, tr.memoryTtl);
			boolean keptOwn = !ownB.shared && ownB.lastSeen == 100;
			fresh.merge(1, mB, 130, tr.memoryTtl);
			c(sb, "share_own_fresh", keptOwn && ownB.shared && ownB.x == 77);
		}
		// GV-21 P3 focus fire: two hulls in sight at 150 and 200 m, a mate fights the far one - with focus it is ours too; without, the near one
		{
			GroundTacRules fr = new GroundTacRules(), f0 = new GroundTacRules();
			fr.focus = true;
			fr.spread = false;
			f0.focus = false;
			f0.spread = false;
			GroundPlatoonNet fn = new GroundPlatoonNet();
			fn.engaging[1] = 2;
			fn.members = 2;
			GroundPicture fpic = new GroundPicture();
			fpic.t = 10;
			long[] picks = new long[2];
			for (int v = 0; v < 2; v++) {
				com.yourname.radaraddon.ai.ground.tac.GroundMemory fm = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
				for (int k = 1; k <= 2; k++) {
					GroundTrack ft = fm.allocate(k, 0);
					ft.kind = GroundTrack.VEHICLE;
					ft.x = k == 1 ? 150 : 200;
					ft.lastSeen = 10;
					ft.seenTick = 10;
					ft.losTick = 10;
					ft.losState = GroundTrack.LOS_CLEAR;
				}
				GroundTrack pick = new com.yourname.radaraddon.ai.ground.tac.GroundPlanner(v == 0 ? fr : f0).selectTarget(fpic, fm, 10, fn, 0);
				picks[v] = pick == null ? 0 : pick.id;
			}
			c(sb, "focus_mates_target", picks[0] == 2 && picks[1] == 1);
			// the mate's target only reported to us (not in our sight): the hull in front of us stays our target
			com.yourname.radaraddon.ai.ground.tac.GroundMemory fm2 = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
			for (int k = 1; k <= 2; k++) {
				GroundTrack ft = fm2.allocate(k, 0);
				ft.kind = GroundTrack.VEHICLE;
				ft.x = k == 1 ? 250 : 150;
				ft.lastSeen = 10;
				if (k == 1) {
					ft.seenTick = 10;
					ft.losTick = 10;
					ft.losState = GroundTrack.LOS_CLEAR;
				}
			}
			GroundPlatoonNet fn2 = new GroundPlatoonNet();
			fn2.engaging[1] = 2;
			fn2.engaging[2] = 2;
			fn2.members = 3;
			GroundTrack pick2 = new com.yourname.radaraddon.ai.ground.tac.GroundPlanner(fr).selectTarget(fpic, fm2, 10, fn2, 0);
			c(sb, "focus_needs_sight", pick2 != null && pick2.id == 1);
			// fire distribution: of two hulls in sight, the one no mate fights (the far one here) - with the rule; the near one without
			GroundTacRules sr = new GroundTacRules(), s0 = new GroundTacRules();
			sr.spread = true;
			sr.focus = false;
			s0.spread = false;
			s0.focus = false;
			long[] sp = new long[2];
			for (int v = 0; v < 2; v++) {
				com.yourname.radaraddon.ai.ground.tac.GroundMemory sm = new com.yourname.radaraddon.ai.ground.tac.GroundMemory(4);
				for (int k = 1; k <= 2; k++) {
					GroundTrack st = sm.allocate(k, 0);
					st.kind = GroundTrack.VEHICLE;
					st.x = k == 1 ? 150 : 200;
					st.lastSeen = 10;
					st.seenTick = 10;
					st.losTick = 10;
					st.losState = GroundTrack.LOS_CLEAR;
				}
				GroundPlatoonNet sn = new GroundPlatoonNet();
				sn.engaging[1] = 1;
				sn.members = 2;
				GroundTrack spk = new com.yourname.radaraddon.ai.ground.tac.GroundPlanner(v == 0 ? sr : s0).selectTarget(fpic, sm, 10, sn, 0);
				sp[v] = spk == null ? 0 : spk.id;
			}
			c(sb, "spread_unengaged", sp[0] == 2 && sp[1] == 1);
		}
		// GV-21 P3 lanes: on open ground a mate 40 m short of our spot ring stands west, the target 200 m east - with laneBack the spot is
		// not on the mate's line to the target
		{
			GroundTacRules lr = new GroundTacRules(), l0 = new GroundTacRules();
			lr.laneBack = true;
			l0.laneBack = false;
			SynthTerrain lt = new SynthTerrain(-100, -100, 400, 300, ScenarioLib.FORD).setHeight(-100, -100, 300, 200, 64.0);
			Sight ls = new Sight(lt);
			boolean[] inLane = new boolean[2];
			for (int v = 0; v < 2; v++) {
				com.yourname.radaraddon.ai.ground.tac.GroundFirePos lp = new com.yourname.radaraddon.ai.ground.tac.GroundFirePos(v == 0 ? lr : l0);
				boolean ok = lp.search(ls, (qx, qz) -> true, 40, 0, 40, 0, 240, 65.5, 0, new double[] {0}, new double[] {0}, 1, Double.NaN, 200.0, Double.NaN, Double.NaN, 0, lr.laneCost);
				inLane[v] = ok && com.yourname.radaraddon.ai.ground.tac.GroundFirePos.inLane(0, 0, 240, 0, lp.bestX, lp.bestZ, lr.fratricideLane);
			}
			c(sb, "lane_back_spot", !inLane[0] && inLane[1]);
		}
		// lane rule: a mate on the line blocks, a mate beside it does not
		com.yourname.radaraddon.ai.ground.tac.GroundPlanner pl = new com.yourname.radaraddon.ai.ground.tac.GroundPlanner(tr);
		GroundPicture pic = new GroundPicture();
		pic.x = 0;
		pic.z = 0;
		pic.mates = 1;
		pic.mateX[0] = 50;
		pic.mateZ[0] = 2;
		c(sb, "lane_blocked", !pl.laneClear(pic, 200, 0));
		pic.mateZ[0] = 20;
		c(sb, "lane_clear", pl.laneClear(pic, 200, 0));
		// GV-12 (user 11-03): a second AI left on a reused ship id is a "mate" on our own spot, a hair toward the target — never our lane
		pic.mateX[0] = 0.05;
		pic.mateZ[0] = 0.0;
		c(sb, "lane_own_spot_clear", pl.laneClear(pic, 200, 0));
		pic.mateX[0] = 3.0;
		c(sb, "lane_3m_ahead_blocked", !pl.laneClear(pic, 200, 0));
		return sb.toString();
	}

	public static void main(String[] args) throws Exception {
		String mode = "all", only = null;
		for (String a : args) {
			if (a.startsWith("--replay=")) replayDir = a.substring(9);
			else if (a.startsWith("--frame=")) frameEvery = Integer.parseInt(a.substring(8));
			else if (a.equals("--replay-all")) replayAll = true;
			else if (a.startsWith("--rules=")) rulesOverride = a.substring(8);
			else if (a.startsWith("--rulesB=")) rulesOverrideB = a.substring(9);
			else if (a.equals("--train")) trainSeeds = true;
			else if (a.startsWith("--worldSeeds=")) worldSeeds = Integer.parseInt(a.substring(13));
			else if (mode.equals("all") && (a.equals("scenarios") || a.equals("unit"))) mode = a;
			else if (!a.equals("all")) only = a;
		}
		StringBuilder all = new StringBuilder();
		if (mode.equals("unit") || mode.equals("all")) all.append(unit());
		if (mode.equals("scenarios") || mode.equals("all")) {
			List<Callable<String>> jobs = new ArrayList<>();
			for (Scen sc : scenarios()) {
				if (only != null && !Arrays.asList(only.split(",")).contains(sc.name)) continue;
				jobs.add(() -> run(sc));
			}
			ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(jobs.size(), Runtime.getRuntime().availableProcessors())));
			List<Future<String>> fs = new ArrayList<>();
			for (Callable<String> j : jobs) fs.add(ex.submit(j));
			for (Future<String> f : fs) all.append(f.get());
			ex.shutdown();
		}
		System.out.print(all);
		System.out.println("DONE");
	}
}
