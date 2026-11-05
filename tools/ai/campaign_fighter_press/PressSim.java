package com.yourname.radaraddon.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * AGGR-1 offline bench: a campaign noxes fighter against a player aircraft, top-down, 20 ticks a second.
 * AFTER  = the production CampaignFighterPress (compiled from src/main/java), wired as FighterAirPilot.applyPress / tickPress do.
 * BEFORE = a port of the old graph BVR path: DsGraphProgram.makeBvrMix decisions, FighterAirPilot.applyBvrEnvelope, tickBvr and the
 *          FIRE_FAR / FIRE_CLOSE gates (fireBvrFar / fireFox2), and the CHAFF defend line (beam while a missile is inbound).
 * Point-mass flight (same turn and speed limits for both). Prints one JSON object per run. Not a flight model.
 */
public final class PressSim {
	static final double DT = 0.05;
	static final double TURN = Math.toRadians(15.0) * DT; // per tick
	static final int TICKS = 3000; // 150 s

	public static void main(String[] args) {
		List<String> out = new ArrayList<>();
		String[] scen = {"cross", "orbit", "weave", "headon"};
		String[] loads = {"FOX3", "FOX2"};
		for (String s : scen) for (String l : loads) for (boolean after : new boolean[]{false, true}) {
			out.add(new PressSim().run(s, l, after));
		}
		for (String o : out) System.out.println(o);
	}

	// ---- world ----
	double fx, fz, fyaw; // fighter (yaw: atan2(dx, dz))
	double px, pz, pyaw, pspd = 45.0;
	int tick;
	final List<double[]> foeMissiles = new ArrayList<>(); // x z yaw age
	final List<double[]> ownMissiles = new ArrayList<>(); // x z yaw age speed life
	int playerShots = 6;
	long playerLast = -100000;
	int far, fox;
	Random rnd = new Random(7);
	String scen;

	String run(String scen, String load, boolean after) {
		this.scen = scen;
		far = load.equals("FOX3") ? 4 : 0;
		fox = load.equals("FOX3") ? 2 : 4;
		fx = 0; fz = 0; fyaw = 0;
		switch (scen) {
			case "cross" -> { px = 300; pz = 2600; pyaw = Math.toRadians(-90); }
			case "orbit" -> { px = 600; pz = 2000; pyaw = 0; }
			case "weave" -> { px = 0; pz = 2200; pyaw = 0; }
			default -> { px = 0; pz = 3000; pyaw = Math.PI; }
		}
		CampaignFighterPress press = new CampaignFighterPress();
		press.target(1L);
		Old old = new Old();
		List<Double> ranges = new ArrayList<>();
		List<String> shots = new ArrayList<>();
		List<Double> shotR = new ArrayList<>();
		List<double[]> evades = new ArrayList<>(); // startTick endTick open endRange minRangeAfter
		boolean evading = false;
		double evStart = 0, evOpen = 0;
		int evTick = 0, beamTicks = 0, beamEntries = 0;
		boolean beamWas = false;
		int gunTicks = 0, hits = 0;
		for (tick = 0; tick < TICKS; tick++) {
			movePlayer();
			double dx = px - fx, dz = pz - fz, range = Math.hypot(dx, dz);
			ranges.add(range);
			double brg = Math.atan2(dx, dz);
			double dot = Math.cos(wrap(brg - fyaw));
			double[] m = nearestInbound();
			boolean inbound = m != null;
			double mx = m == null ? Double.NaN : m[0], mz = m == null ? Double.NaN : m[1];
			boolean flying = ownFlying();
			double want; double spd;
			boolean beam;
			if (after) {
				int act = press.step(tick, range, inbound, fx, fz, px, pz, mx, mz, Math.toDegrees(fyaw));
				beam = act == CampaignFighterPress.ACT_EVADE;
				if (beam) { want = Math.toRadians(press.evadeYaw()); spd = 52; }
				else if (act == CampaignFighterPress.ACT_BREAK) { want = brg + Math.PI; spd = 58; }
				else { want = lead(); spd = 52; }
				int w = press.weapon(tick, act, range, dot, Double.NaN, fox, far, flying);
				if (w != CampaignFighterPress.WPN_NONE && launchOk(w == CampaignFighterPress.WPN_IR, dot)) {
					boolean ir = w == CampaignFighterPress.WPN_IR;
					fire(ir); press.fired(tick, range);
					shots.add(ir ? "IR" : "RADAR"); shotR.add(range);
				}
				if (act == CampaignFighterPress.ACT_GUN && dot >= 0.97) gunTicks++;
				if (beam && !evading) { evading = true; evStart = range; evOpen = 0; evTick = tick; }
				if (evading) evOpen = Math.max(evOpen, range - evStart);
				if (!beam && evading) { evading = false; evades.add(new double[]{evTick, tick, evOpen, range, range}); }
			} else {
				String kind = old.decide(range, dot, inbound, far, fox);
				beam = kind.equals("CHAFF");
				if (beam) {
					double los = Math.atan2(mx - fx, mz - fz);
					double a = wrap(los + Math.PI / 2), b = wrap(los - Math.PI / 2);
					want = Math.abs(wrap(a - fyaw)) <= Math.abs(wrap(b - fyaw)) ? a : b; spd = 52;
				} else if (kind.equals("SEPARATE")) { want = brg + Math.PI; spd = 58; }
				else { want = lead(); spd = 52; }
				String f = old.fire(kind, range, dot, flying, far, fox, rnd);
				if (f != null && launchOk(f.equals("IR"), dot)) {
					boolean ir = f.equals("IR");
					fire(ir); old.fired(ir, range);
					shots.add(f); shotR.add(range);
				}
				if (kind.equals("FIRE_GUN") && range <= 250 && dot >= 0.97) gunTicks++;
				if (beam && !evading) { evading = true; evStart = range; evOpen = 0; evTick = tick; }
				if (evading) evOpen = Math.max(evOpen, range - evStart);
				if (!beam && evading) { evading = false; evades.add(new double[]{evTick, tick, evOpen, range, range}); }
			}
			if (beam) beamTicks++;
			if (beam && !beamWas) beamEntries++;
			beamWas = beam;
			// fly the fighter
			double d = wrap(want - fyaw);
			fyaw = wrap(fyaw + Math.max(-TURN, Math.min(TURN, d)));
			fx += Math.sin(fyaw) * spd * DT; fz += Math.cos(fyaw) * spd * DT;
			hits += stepMissiles();
			playerFire(range);
		}
		if (evading) evades.add(new double[]{evTick, TICKS, evOpen, ranges.get(TICKS - 1), ranges.get(TICKS - 1)});
		// pressing resumed: the smallest range in the 15 s after each evade ended
		for (double[] e : evades) {
			int end = (int) e[1];
			double min = e[3];
			for (int t = end; t < Math.min(TICKS, end + 300); t++) min = Math.min(min, ranges.get(t));
			e[4] = min;
		}
		StringBuilder b = new StringBuilder();
		b.append("{\"scen\":\"").append(scen).append("\",\"load\":\"").append(load).append("\",\"variant\":\"")
				.append(after ? "after" : "before").append("\"");
		b.append(",\"thirds\":[");
		int n = ranges.size() / 3;
		for (int i = 0; i < 3; i++) {
			double s = 0;
			for (int t = i * n; t < (i + 1) * n; t++) s += ranges.get(t);
			b.append(i > 0 ? "," : "").append(fmt(s / n));
		}
		b.append("],\"windows\":[");
		for (int i = 0; i < 6; i++) {
			double s = 0; int w = TICKS / 6;
			for (int t = i * w; t < (i + 1) * w; t++) s += ranges.get(t);
			b.append(i > 0 ? "," : "").append(fmt(s / w));
		}
		double all = 0; int beyond = 0;
		for (double r : ranges) { all += r; if (r > 800) beyond++; }
		b.append("],\"mean\":").append(fmt(all / ranges.size()));
		b.append(",\"beyond800\":").append(fmt((double) beyond / ranges.size()));
		b.append(",\"shots\":[");
		for (int i = 0; i < shots.size(); i++) b.append(i > 0 ? "," : "").append("[\"").append(shots.get(i)).append("\",").append(fmt(shotR.get(i))).append("]");
		b.append("],\"evades\":[");
		for (int i = 0; i < evades.size(); i++) {
			double[] e = evades.get(i);
			b.append(i > 0 ? "," : "").append("[").append((int) e[0]).append(",").append((int) e[1]).append(",").append(fmt(e[2]))
					.append(",").append(fmt(e[3])).append(",").append(fmt(e[4])).append("]");
		}
		b.append("],\"beamTicks\":").append(beamTicks).append(",\"beamEntries\":").append(beamEntries);
		b.append(",\"gunTicks\":").append(gunTicks).append(",\"hitsTaken\":").append(hits);
		b.append(",\"evadeCount\":").append(after ? press.evades() + (press.evading() ? 1 : 0) : beamEntries);
		b.append("}");
		return b.toString();
	}

	static String fmt(double v) { return String.format(Locale.ROOT, "%.1f", v); }

	/** FACE / gunToward: aim at the target with a short lead. */
	double lead() {
		double vx = Math.sin(pyaw) * pspd, vz = Math.cos(pyaw) * pspd;
		double r = Math.hypot(px - fx, pz - fz), t = Math.min(4.0, r / 150.0);
		return Math.atan2(px + vx * t - fx, pz + vz * t - fz);
	}

	/** launch(): the radar shot needs BvrShotWindow.noseOn (18 degrees); the IR shot was already nose-checked by its gate. */
	boolean launchOk(boolean ir, double dot) {
		return ir ? fox > 0 : far > 0 && dot >= Math.cos(Math.toRadians(18.0));
	}

	void fire(boolean ir) {
		if (ir) fox--; else far--;
		ownMissiles.add(new double[]{fx, fz, fyaw, 0, ir ? 120 : 130, ir ? 160 : 360});
	}

	boolean ownFlying() {
		for (double[] m : ownMissiles) if (m[3] < 80) return true;
		return false;
	}

	void movePlayer() {
		switch (scen) {
			case "cross" -> { }
			case "orbit" -> pyaw = wrap(pyaw + pspd / 600.0 * DT);
			case "weave" -> pyaw = Math.toRadians(40) * Math.sin(2 * Math.PI * tick / 400.0);
			default -> { if (tick > 300) pyaw = wrap(pyaw + Math.toRadians(3) * DT); }
		}
		px += Math.sin(pyaw) * pspd * DT; pz += Math.cos(pyaw) * pspd * DT;
	}

	void playerFire(double range) {
		if (playerShots <= 0 || tick - playerLast < 240 || range > 1500 || range < 150) return;
		playerShots--; playerLast = tick;
		foeMissiles.add(new double[]{px, pz, Math.atan2(fx - px, fz - pz), 0});
	}

	double[] nearestInbound() {
		double[] best = null; double bd = 1e18;
		for (double[] m : foeMissiles) {
			double dx = fx - m[0], dz = fz - m[1], d = Math.hypot(dx, dz);
			if (d > 2000) continue;
			double dot = (Math.sin(m[2]) * dx + Math.cos(m[2]) * dz) / Math.max(1e-6, d);
			if (dot < 0.12) continue;
			if (d < bd) { bd = d; best = m; }
		}
		return best;
	}

	int stepMissiles() {
		int hit = 0;
		for (int i = foeMissiles.size() - 1; i >= 0; i--) {
			double[] m = foeMissiles.get(i);
			double want = Math.atan2(fx - m[0], fz - m[1]);
			m[2] = wrap(m[2] + Math.max(-Math.toRadians(25) * DT, Math.min(Math.toRadians(25) * DT, wrap(want - m[2]))));
			m[0] += Math.sin(m[2]) * 110 * DT; m[1] += Math.cos(m[2]) * 110 * DT; m[3]++;
			if (Math.hypot(fx - m[0], fz - m[1]) < 12) { hit++; foeMissiles.remove(i); continue; }
			if (m[3] > 240) foeMissiles.remove(i);
		}
		for (int i = ownMissiles.size() - 1; i >= 0; i--) {
			double[] m = ownMissiles.get(i);
			m[3]++;
			if (m[3] > m[5]) ownMissiles.remove(i);
		}
		return hit;
	}

	static double wrap(double a) {
		while (a > Math.PI) a -= 2 * Math.PI;
		while (a < -Math.PI) a += 2 * Math.PI;
		return a;
	}

	/** Port of the pre-AGGR graph BVR path (constants as in FighterAirPilot / DsGraphProgram.makeBvrMix). */
	static final class Old {
		boolean bvrPass, foxPass, bvrSeen, foxNearRolled, foxNearPassed;
		int bvrShots, foxShots;

		String decide(double range, double dot, boolean inbound, int far, int fox) {
			String k;
			double noseDeg = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
			boolean ammo = far + fox > 0;
			if (!ammo) k = range < 25 ? "SEPARATE" : noseDeg <= 85 ? "FIRE_GUN" : "FACE";
			else if (inbound) return "CHAFF"; // CHAFF -> TURN_BEAM loop while inbound; the envelope leaves CHAFF / TURN alone
			else if (range > 2200) k = "FACE";
			else if (range < 25) k = "SEPARATE";
			else if (range < 450) k = noseDeg <= 85 ? "FIRE_GUN" : "FACE";
			else if (range < 800) k = noseDeg <= 95 ? "FIRE_CLOSE" : "FACE";
			else k = noseDeg <= 95 ? "FIRE_FAR" : "FACE";
			// applyBvrEnvelope
			if (far <= 0) { bvrPass = false; bvrShots = 0; }
			if (range >= 1600) bvrSeen = true;
			if (range > 2200) { bvrPass = false; bvrShots = 0; foxPass = false; foxShots = 0; k = "FACE"; }
			else if (range < 25) k = "SEPARATE";
			else if (range <= 250) k = "FIRE_GUN";
			else if (bvrPass && far > 0) { if (range > 2199) { bvrPass = false; bvrShots = 0; k = "FACE"; } else k = "SEPARATE"; }
			else if (far > 0 && bvrShots >= 2) { bvrPass = true; k = "SEPARATE"; }
			else if (far > 0 && range < 1600 && !bvrSeen) k = "SEPARATE";
			else if (foxPass) { if (range > 450) { foxPass = false; foxShots = 0; k = "FACE"; } else k = "SEPARATE"; }
			else if (far > 0 && range >= 800 && k.equals("FIRE_GUN")) k = "FACE";
			else if (far <= 0 && k.equals("FIRE_FAR")) k = "FACE";
			else if (fox <= 0 && k.equals("FIRE_CLOSE") && range >= 450) k = "FIRE_GUN";
			if (fox > 0 && foxShots >= 2) foxPass = true; // fireFox2 sets foxPass at the second IR shot
			return k;
		}

		/** applyGraphFire (FIRE_FAR / FIRE_CLOSE) then tickBvr, as one decision. */
		String fire(String k, double range, double dot, boolean flying, int far, int fox, Random rnd) {
			if (k.equals("SEPARATE") || k.equals("CHAFF") || k.equals("FIRE_GUN")) return null;
			boolean bvrRipple = bvrShots > 0 && bvrShots < 2 && far > 0;
			boolean foxRipple = foxShots > 0 && foxShots < 2 && fox > 0;
			if (k.equals("FIRE_FAR") && far > 0 && (!flying || bvrRipple) && farOk(range, far)) return "RADAR";
			if (k.equals("FIRE_CLOSE") && fox > 0 && (!flying || foxRipple) && foxOk(range, dot, fox, rnd)) return "IR";
			if (far > 0 && range >= 800 && range <= 2200 && !bvrPass && !k.equals("FIRE_FAR")) {
				if (flying && !bvrRipple) return null;
				return farOk(range, far) ? "RADAR" : null;
			}
			if (fox > 0 && range >= 85 && range <= 800 && !foxPass && !k.equals("FIRE_CLOSE")) {
				if (flying && !foxRipple) return null;
				return foxOk(range, dot, fox, rnd) ? "IR" : null;
			}
			return null;
		}

		boolean farOk(double range, int far) {
			return far > 0 && !foxPass && !bvrPass && bvrShots < 2 && range >= 800 && range <= 2200;
		}

		boolean foxOk(double range, double dot, int fox, Random rnd) {
			if (fox <= 0 || foxPass || foxShots >= 2 || range < 85 || range > 800) return false;
			boolean near = range < 450;
			if (dot < (near ? 0.96 : 0.95)) return false;
			if (range >= 450) { foxNearRolled = false; foxNearPassed = false; }
			if (near) {
				if (foxNearRolled) return false;
				if (!foxNearPassed) { if (rnd.nextFloat() > 0.20f) { foxNearRolled = true; return false; } foxNearPassed = true; }
			}
			return true;
		}

		void fired(boolean ir, double range) {
			if (ir) { foxShots++; if (range < 450) { foxNearRolled = true; foxNearPassed = false; } if (foxShots >= 2) foxPass = true; }
			else { bvrShots++; if (bvrShots >= 2) bvrPass = true; }
		}
	}
}
