import com.yourname.radaraddon.limb.LimbTentacleWheel;
import java.util.Arrays;

/**
 * LIMB-10 offline check of the tentacle wheel's rules (card 2026-11-18-limb10-tentacle-claw.md §4 item 2): what the
 * crosshair is on, the orders offered for it and for what is held, which order a mouse direction picks, and that an
 * order not offered is refused (LimbTentacleWheel#offered: the server checks every order with it). Run: javac -d out
 * -sourcepath src/main/java TentacleWheelTest.java; java -cp out TentacleWheelTest. Exit status 1 on any failure.
 */
public final class TentacleWheelTest {
	static int pass, fail;

	static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL " + what);
		}
	}

	static boolean has(int[] a, int v) {
		return Arrays.stream(a).anyMatch(x -> x == v);
	}

	public static void main(String[] args) {
		// aim kinds
		check(LimbTentacleWheel.aimOf(true, 1, false, false) == LimbTentacleWheel.AIM_GROUND, "a block's top face: ground");
		check(LimbTentacleWheel.aimOf(true, -1, false, false) == LimbTentacleWheel.AIM_CEILING, "a block's bottom face: ceiling");
		check(LimbTentacleWheel.aimOf(true, 0, false, false) == LimbTentacleWheel.AIM_WALL, "a block's side: wall");
		check(LimbTentacleWheel.aimOf(true, 1, true, false) == LimbTentacleWheel.AIM_SHIP, "a ship's block (any face): a ship");
		check(LimbTentacleWheel.aimOf(true, 1, false, true) == LimbTentacleWheel.AIM_MOB, "a living thing in front of a block: the living thing");
		check(LimbTentacleWheel.aimOf(false, 0, false, false) == LimbTentacleWheel.AIM_NONE, "nothing hit: none");
		// free tentacles
		int N = LimbTentacleWheel.HOLD_NONE, M = LimbTentacleWheel.HOLD_MOB, S = LimbTentacleWheel.HOLD_SHIP;
		check(has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_GROUND, N), LimbTentacleWheel.BRACE), "ground: brace on it");
		check(has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_CEILING, N), LimbTentacleWheel.HANG), "ceiling: hang from it");
		check(has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_MOB, N), LimbTentacleWheel.GRAB), "a living thing: grab");
		int[] ship = LimbTentacleWheel.options(LimbTentacleWheel.AIM_SHIP, N);
		check(has(ship, LimbTentacleWheel.LIFT_SHIP) && has(ship, LimbTentacleWheel.STING) && has(ship, LimbTentacleWheel.SWARM),
				"a ship: lift it, sting it, swarm it (formation) - " + Arrays.toString(ship));
		for (int aim = 0; aim <= 5; aim++) {
			check(has(LimbTentacleWheel.options(aim, N), LimbTentacleWheel.RETRACT), "free, aim " + aim + ": draw back offered");
			check(!has(LimbTentacleWheel.options(aim, N), LimbTentacleWheel.SLAM), "free, aim " + aim + ": nothing to slam");
		}
		// holding a living thing
		int[] hm = LimbTentacleWheel.options(LimbTentacleWheel.AIM_GROUND, M);
		check(has(hm, LimbTentacleWheel.SLAM) && has(hm, LimbTentacleWheel.FLING) && has(hm, LimbTentacleWheel.PLACE) && has(hm, LimbTentacleWheel.RELEASE),
				"holding a living thing, on the ground: slam, fling, put it here, let go - " + Arrays.toString(hm));
		check(!has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_NONE, M), LimbTentacleWheel.PLACE), "holding, looking at the sky: nowhere to put it");
		check(!has(hm, LimbTentacleWheel.GRAB), "holding: no second grab from the wheel");
		// LIMB-12: holding something, the hull still crawls (real client scene L: Alt+9 did nothing while a spare arm held a villager)
		check(has(hm, LimbTentacleWheel.MOVE) && LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_MOVE, LimbTentacleWheel.AIM_GROUND, M) == LimbTentacleWheel.MOVE
				&& has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_WALL, M), LimbTentacleWheel.MOVE)
				&& has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_GROUND, S), LimbTentacleWheel.MOVE)
				&& !has(LimbTentacleWheel.options(LimbTentacleWheel.AIM_NONE, M), LimbTentacleWheel.MOVE),
				"holding: move (the crawl) still offered on the ground / a wall, not at the sky");
		// holding a ship
		int[] hs = LimbTentacleWheel.options(LimbTentacleWheel.AIM_GROUND, S);
		check(has(hs, LimbTentacleWheel.SLAM) && has(hs, LimbTentacleWheel.PLACE) && has(hs, LimbTentacleWheel.RELEASE) && !has(hs, LimbTentacleWheel.FLING),
				"holding a ship: slam, put down, let go (no fling) - " + Arrays.toString(hs));
		// the server's check
		check(!LimbTentacleWheel.offered(LimbTentacleWheel.GRAB, LimbTentacleWheel.AIM_GROUND, N), "refused: grab the ground");
		check(!LimbTentacleWheel.offered(LimbTentacleWheel.SLAM, LimbTentacleWheel.AIM_MOB, N), "refused: slam with nothing held");
		check(!LimbTentacleWheel.offered(99, LimbTentacleWheel.AIM_MOB, N), "refused: an order that does not exist");
		check(LimbTentacleWheel.offered(LimbTentacleWheel.GRAB, LimbTentacleWheel.AIM_MOB, N), "offered: grab a living thing");
		// the server's refusals (card §4 item 2): not seated, too far, a boss, a player with PvP off / who cannot be hurt
		check("not_seated".equals(LimbTentacleWheel.refusal(false, 3, true, false, false, true, false)), "refused: not on a seat");
		check("too_far".equals(LimbTentacleWheel.refusal(true, LimbTentacleWheel.RANGE + 0.5, false, false, false, true, false)), "refused: past the range");
		check("too_far".equals(LimbTentacleWheel.refusal(true, Double.NaN, false, false, false, true, false)), "refused: a target that is not a number");
		check(LimbTentacleWheel.refusal(true, LimbTentacleWheel.RANGE - 0.5, false, true, true, false, true) == null, "an order that is not a grab: only the seat and range count");
		check("cannot_grab".equals(LimbTentacleWheel.refusal(true, 5, true, true, false, true, false)), "refused: grab a boss");
		check("pvp_off".equals(LimbTentacleWheel.refusal(true, 5, true, false, true, false, false)), "refused: grab a player with PvP off");
		check("cannot_grab".equals(LimbTentacleWheel.refusal(true, 5, true, false, true, true, true)), "refused: grab a creative player");
		check(LimbTentacleWheel.refusal(true, 5, true, false, true, true, false) == null, "allowed: grab a player with PvP on");
		check(LimbTentacleWheel.refusal(true, 5, true, false, false, false, false) == null, "allowed: grab a sheep (PvP is about players)");
		check(LimbTentacleWheel.KEYS.length == LimbTentacleWheel.MOVE + 1, "every order has a lang key (LIMB-12: the last, MOVE)");
		// LIMB-10 C: a tentacle's hold (LimbTentacleAnchor#force), ship mass 1000, g 9.81: weight 9810
		double m = 1000, g = 9.81, max = com.yourname.radaraddon.limb.LimbTentacleAnchor.MAX_WEIGHTS * m * g;
		com.yourname.radaraddon.limb.LimbTentacleAnchor br = new com.yourname.radaraddon.limb.LimbTentacleAnchor(
				com.yourname.radaraddon.limb.LimbTentacleAnchor.BRACE, 0, 0, 0, 0, 64, 0, 0, 1, 0, 0, 0);
		double[] f = br.force(0, 64.3, 0, 0, 0, 0, m, g);
		check(f[0] == 0 && f[1] == 0 && f[2] == 0, "brace: the claw above the ground pushes nothing (never pulls) - " + Arrays.toString(f));
		f = br.force(0, 63.8, 0, 0, 0, 0, m, g);
		check(f[1] > 0 && f[0] == 0 && f[2] == 0, "brace: the claw 0.2 into the ground pushes up - " + Arrays.toString(f));
		f = br.force(0, 60.0, 0, 0, 0, 0, m, g);
		check(Math.abs(f[1] - max) < 1e-6, "brace: capped at " + com.yourname.radaraddon.limb.LimbTentacleAnchor.MAX_WEIGHTS + " weights - " + f[1]);
		f = br.force(0, 63.8, 0, 5, 0, 0, m, g);
		check(f[0] < 0 && -f[0] <= com.yourname.radaraddon.limb.LimbTentacleAnchor.FRICTION * f[1] + 1e-6,
				"brace: sliding held back, at most FRICTION of the push - " + Arrays.toString(f));
		f = br.force(0, 63.9, 0, 0, 5, 0, m, g);
		check(f[1] >= 0, "brace: rising fast, the damper never turns the push into a pull - " + Arrays.toString(f));
		com.yourname.radaraddon.limb.LimbTentacleAnchor hg = new com.yourname.radaraddon.limb.LimbTentacleAnchor(
				com.yourname.radaraddon.limb.LimbTentacleAnchor.HANG, 0, 0, 0, 0, 80, 0, 0, -1, 0, 0.3, 0);
		f = hg.force(0, 79.8, 0, 0, 0, 0, m, g);
		check(f[0] == 0 && f[1] == 0 && f[2] == 0, "hang: within the slack nothing (a rope never pushes) - " + Arrays.toString(f));
		f = hg.force(0, 79.0, 0, 0, 0, 0, m, g);
		check(f[1] > 0, "hang: 1 below the hold pulls up - " + Arrays.toString(f));
		double sag = 0.3 + m * g / (m * com.yourname.radaraddon.limb.LimbTentacleAnchor.OMEGA * com.yourname.radaraddon.limb.LimbTentacleAnchor.OMEGA);
		f = hg.force(0, 80 - sag, 0, 0, 0, 0, m, g);
		check(Math.abs(f[1] - m * g) < 1e-6, String.format("hang: holds the ship's weight %.2f below the hold (sag) - %.1f N", sag, f[1]));
		f = hg.force(0, 70, 0, 0, 0, 0, m, g);
		check(Math.abs(f[1] - max) < 1e-6, "hang: capped - " + f[1]);
		f = hg.force(0, 79.0, 0, 0, 20, 0, m, g);
		check(f[1] >= 0, "hang: swinging up fast, never pushing - " + Arrays.toString(f));
		// LIMB-14c (user 11-19 「目标VS实体在移动的话 本体VS会鬼畜」): a hull on a rope to a ship moving 6 blocks/s, the rope told 20
		// times a second, the physics at 60 Hz - with the other end's speed (carried on, damped relative to it) the pull stays
		// steady; told without it (the point jumping each tick, damped as if it stood still) it is shaken
		double[] still = ropeChase(true), shaken = ropeChase(false);
		check(still[0] < 0.25 * shaken[0] && still[1] < 0.15, String.format("moving hold: the pull swings %.0f N tick to tick with the speed told, %.0f without; "
				+ "the hull keeps %.2f within its mean distance (< 0.15)", still[0], shaken[0], still[1]));
		// LIMB-14c (user 11-19 「如果目标重力比本体vs大的话被举起的反而是vs本体」): a hull lifted by the heavier ship it holds - its base
		// held 2.5 over where it was, both ways, the pair's reduced mass, at most LIFT_LIGHTER of its weight: up there in 2 s
		double rise = liftRise(1000, 2000);
		check(rise > 2.2 && rise < 2.8, String.format("pair lift: a 1000 kg hull held by a 2000 kg ship rises %.2f of 2.5 in 2 s", rise));
		// the cap: LIFT_LIGHTER of the lighter one's weight - a lighter one held is lifted (no 0.4-of-the-heavier dead zone)
		com.yourname.radaraddon.limb.LimbTentacleAnchor rope = com.yourname.radaraddon.limb.LimbTentacleAnchor.pairHang(0, 0, 0, 0, 80, 0, 0.2, 0, 2000.0 / 3000.0,
				com.yourname.radaraddon.limb.LimbTentacleAnchor.LIFT_LIGHTER * 1000, 0, 0, 0);
		f = rope.force(0, 70, 0, 0, 0, 0, 1000, g);
		check(f[1] > 1000 * g && f[1] <= com.yourname.radaraddon.limb.LimbTentacleAnchor.LIFT_LIGHTER * 1000 * g + 1e-6, String.format(
				"pair rope: a 1000 kg ship held by a 2000 kg hull is pulled up at most %.1f of its weight, more than its weight (%.0f N > %.0f)",
				com.yourname.radaraddon.limb.LimbTentacleAnchor.LIFT_LIGHTER, f[1], 1000 * g));
		check(com.yourname.radaraddon.limb.LimbTentacleAnchor.pairLift(0, 0, 0, 0, 0, 0, 0, 0.5, 100, 0, 0, 0).capKg > 0,
				"pair lift: not a hold on the world (a cap: VsFootInducer#worldHolds leaves it out)");
		System.out.println("tentacle wheel: " + pass + "/" + (pass + fail) + " checks passed");
		System.exit(fail == 0 ? 0 : 1);
	}

	/**
	 * A 1000 kg point on a rope (slack 0.2) dragged along the ground (half its weight) after a point moving +x at 6 blocks/s; physics 60 Hz, the rope re-told every
	 * third step. Returns {the biggest change of the pull step to step over the last 3 s, the most the distance strays from its
	 * mean over those}.
	 */
	static double[] ropeChase(boolean speedTold) {
		double m = 1000, dt = 1.0 / 60.0, v = 6.0;
		double px = -1.0, vx = v;
		com.yourname.radaraddon.limb.LimbTentacleAnchor a = null;
		double told = 0, last = Double.NaN, worstJump = 0;
		java.util.List<Double> d = new java.util.ArrayList<>();
		for (int i = 0; i < 600; i++) {
			double t = i * dt, hx = v * t;
			if (i % 3 == 0) {
				a = com.yourname.radaraddon.limb.LimbTentacleAnchor.pairHang(0, 0, 0, hx, 0, 0, 0.2, 0, 1.0, Double.NaN, speedTold ? v : 0, 0, 0);
				told = t;
			}
			double[] f = a.force(px, 0, 0, vx, 0, 0, m, 9.81, t - told);
			vx += (f[0] - 0.5 * m * 9.81) / m * dt;   // dragged along the ground: the rope pulls all the time
			px += vx * dt;
			if (i >= 420) {
				if (!Double.isNaN(last)) worstJump = Math.max(worstJump, Math.abs(f[0] - last));
				d.add(hx - px);
			}
			last = f[0];
		}
		double mean = d.stream().mapToDouble(x -> x).average().orElse(0), stray = 0;
		for (double x : d) stray = Math.max(stray, Math.abs(x - mean));
		return new double[] {worstJump, stray};
	}

	/** A hull (mass {@code mh}) under gravity held by a pair lift toward 2.5 over its start (the held ship {@code ms}); its rise after 2 s. */
	static double liftRise(double mh, double ms) {
		double dt = 1.0 / 60.0, y = 0, vy = 0;
		for (int i = 0; i < 120; i++) {
			com.yourname.radaraddon.limb.LimbTentacleAnchor a = com.yourname.radaraddon.limb.LimbTentacleAnchor.pairLift(0, 0, 0, 0, 2.5, 0, 0, ms / (ms + mh),
					com.yourname.radaraddon.limb.LimbTentacleAnchor.LIFT_LIGHTER * Math.min(ms, mh), 0, 0, 0);
			double[] f = a.force(0, y, 0, 0, vy, 0, mh, 9.81, 0);
			double ground = y <= 0 && vy <= 0 ? Math.max(0, mh * 9.81 - f[1]) : 0;   // standing on the ground until lifted
			vy += (f[1] - mh * 9.81 + ground) / mh * dt;
			y = Math.max(0, y + vy * dt);
			if (y == 0 && vy < 0) vy = 0;
		}
		return y;
	}
}
