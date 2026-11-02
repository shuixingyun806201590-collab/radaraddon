import com.yourname.radaraddon.RackReleaseVisual;

import java.util.Locale;

/**
 * RLV-5 offline check of the real RackReleaseVisual: a round drawn in the aircraft's DRAWN frame, handed over to the
 * real entity before ignition. Models the draw-clock mismatch as the entity being drawn {@code lag} ticks ahead of the
 * aircraft (aircraft at 3 b/t). Prints PASS/FAIL lines.
 */
public final class RlvVisualCheck {
	static int fails = 0;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "PASS " : "FAIL ") + what);
		if (!ok) fails++;
	}

	public static void main(String[] a) {
		int ig = 10;
		check(RackReleaseVisual.realWeight(0, ig) == 0.0 && RackReleaseVisual.realWeight(ig - RackReleaseVisual.BLEND_TICKS, ig) == 0.0,
				"weight: drawn glued to the aircraft until ignite - " + RackReleaseVisual.BLEND_TICKS + " ticks");
		check(RackReleaseVisual.realWeight(ig, ig) == 1.0 && RackReleaseVisual.realWeight(ig + 5, ig) == 1.0,
				"weight: the real entity from ignition on (exhaust spawns on the drawn round)");
		check(RackReleaseVisual.realWeight(5, 0) == 1.0 && RackReleaseVisual.realWeight(0, 0) == 1.0, "weight: ignite 0 -> never glued");
		check(RackReleaseVisual.realWeight(0.0, 3) == 0.0 && RackReleaseVisual.realWeight(3.0, 3) == 1.0
				&& RackReleaseVisual.realWeight(1.5, 3) > 0.0, "weight: short ignite (3) blends over [0, 3]");
		check(RackReleaseVisual.realWeight(Double.NaN, ig) == 1.0, "weight: NaN time -> the entity as is");
		double prev = -1, maxStep = 0;
		boolean mono = true;
		for (int i = 0; i <= 600; i++) {
			double t = i * 0.02;
			double w = RackReleaseVisual.realWeight(t, ig);
			if (w < prev - 1e-12) mono = false;
			if (prev >= 0) maxStep = Math.max(maxStep, w - prev);
			prev = w;
		}
		check(mono && maxStep < 0.02, String.format(Locale.ROOT, "weight: monotonic, smooth (max %.4f per 1/50 tick)", maxStep));
		check(RackReleaseVisual.drop(0) == 0.0 && RackReleaseVisual.drop(10) > 4.0 && RackReleaseVisual.drop(10) < 5.0,
				String.format(Locale.ROOT, "drop: 0 at release, %.2f blocks at 10 ticks (4 m/s eject + gravity)", RackReleaseVisual.drop(10)));
		check(RackReleaseVisual.slide(0, 0.6) == 0 && Math.abs(RackReleaseVisual.slide(10, 0.6) - 6.0) < 0.1
				&& RackReleaseVisual.validSlide(0.6) && !RackReleaseVisual.validSlide(2) && !RackReleaseVisual.validSlide(Double.NaN),
				String.format(Locale.ROOT, "slide (RLV-6): drawn %.2f blocks along the rack after 10 ticks at 12 m/s; bad values rejected",
						RackReleaseVisual.slide(10, 0.6)));
		check(RackReleaseVisual.sinkDeg(0) == 0 && RackReleaseVisual.sinkDeg(100) == RackReleaseVisual.SINK_MAX_DEG, "nose sink capped");
		check(!RackReleaseVisual.valid(Double.NaN, 0, 0, 0, 0, 1, 10, 40) && !RackReleaseVisual.valid(0, 0, 0, 0, 0, 0, 10, 40)
				&& !RackReleaseVisual.valid(0, 0, 0, 0, 0, 1, 41, 40) && RackReleaseVisual.valid(1e7, 64, -1e7, 0, -.02, 1, 10, 40),
				"packet: NaN / zero axis / ignite > max rejected, shipyard-size coordinates accepted");

		// Draw clock mismatch: aircraft drawn at P(t) = (0,0,3t); entity drawn `lag` ticks ahead along the same velocity.
		for (int lag : new int[] { 0, 1, 2, 3 }) {
			double maxJump = 0, err0 = 0, errIg = 0;
			double[] last = null;
			for (int i = 0; i <= (ig + 4) * 30; i++) {
				double t = i / 30.0; // 30 frames a tick = 600 fps, finer than any real frame
				double[] seatDrawn = { 0, -RackReleaseVisual.drop(t), 3 * t };          // glued: drawn aircraft + drop
				double[] entity = { 0, -RackReleaseVisual.drop(t), 3 * (t + lag) };      // where the entity is drawn
				double[] drawn = RackReleaseVisual.mix(seatDrawn, entity, RackReleaseVisual.realWeight(t, ig));
				if (i == 0) err0 = Math.abs(drawn[2] - seatDrawn[2]) + Math.abs(drawn[1] - seatDrawn[1]);
				if (Math.abs(t - ig) < 1e-9) errIg = Math.abs(drawn[2] - entity[2]);
				if (last != null) {
					// motion relative to the drawn aircraft, per frame
					double rel = Math.abs((drawn[2] - 3 * t) - (last[2] - 3 * (t - 1 / 30.0)))
							+ Math.abs(drawn[1] - last[1]);
					maxJump = Math.max(maxJump, rel);
				}
				last = drawn;
			}
			check(err0 < 1e-9 && errIg < 1e-9 && maxJump < 0.12,
					String.format(Locale.ROOT, "lag %d tick(s): drawn at the pylon at release, on the entity at ignition, max %.3f blocks a frame relative to the aircraft",
							lag, maxJump));
		}
		// Without RLV-5 (weight 1 from the start) the same lag puts the round 3 blocks a tick ahead of its pylon at release.
		double ahead = 3 * 3;
		check(ahead > 5, "baseline: with a 3-tick draw lag at 60 m/s the entity is drawn " + ahead + " blocks ahead of its pylon");
		System.out.println(fails == 0 ? "VISUAL PASS" : "VISUAL FAIL " + fails);
		System.exit(fails == 0 ? 0 : 1);
	}
}
