import com.yourname.radaraddon.airc.AircWaterline;
import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircBvh;
import com.yourname.radaraddon.airc.AircClip;
import com.yourname.radaraddon.airc.AircEquilibrium;
import com.yourname.radaraddon.airc.AircForce;
import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircSegmenter;
import com.yourname.radaraddon.airc.AircStability;
import com.yourname.radaraddon.airc.AircTopology;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Arrays;
import java.util.Random;

/**
 * AIRC-1 offline checks (run by tools/ai/test_airc_core.py): the production classes of com.yourname.radaraddon.airc against brute-force
 * integration, an independent naive classifier and closed-form naval architecture. Prints PASS / FAIL lines and "AIRC_CORE pass=N fail=M".
 */
public final class AircCoreChecks {
	static int pass, fail;

	/** 4.11 (11-17): the dry room of the chambers under the sea. */
	static void chambersLift() {
		Hull h = new Hull(13, 6, 7).shell(0, 0, 0, 13, 6, 7).fill(6, 1, 1, 7, 5, 6, true);
		AircTopology t = AircSegmenter.run(h.grid());
		double all = t.poolVolume[0] + t.poolVolume[1];
		com.yourname.radaraddon.airc.AircLift a = new com.yourname.radaraddon.airc.AircLift(), b = new com.yourname.radaraddon.airc.AircLift();
		a.of(t, null, new AircPose(0, 1, 0, -100));
		// (taken whole by their boxes, with the moments a cutting gives: the same hull an inch under the sea is cut instead)
		double wholeMx = 0, wholeMy = 0, wholeMz = 0;
		for (AircBox bx : t.units) {
			wholeMx += bx.volume() * 0.5 * (bx.x0 + bx.x1);
			wholeMy += bx.volume() * 0.5 * (bx.y0 + bx.y1);
			wholeMz += bx.volume() * 0.5 * (bx.z0 + bx.z1);
		}
		check(Math.abs(a.vol - all) < 1.0e-9 && a.area == 0 && Math.abs(a.room - all) < 1.0e-9 && a.whollyUnder == 2 && Math.abs(a.mx - wholeMx) < 1.0e-9 && Math.abs(a.my - wholeMy) < 1.0e-9 && Math.abs(a.mz - wholeMz) < 1.0e-9,
				"lift: a dry hull deep under the sea lifts with all its room, at its rooms' own centroid");
		a.of(t, null, new AircPose(0, 1, 0, 100));
		check(a.vol == 0, "lift: a hull over the sea has no room under it");
		double[] water = {0.3 * t.poolVolume[0], 0};
		a.of(t, water, new AircPose(0, 1, 0, -100));
		// (the wet pool taken whole as well, less its own water: the moments are the rooms' less the water's)
		AircForce wf = new AircForce();
		AircHydro.floodWeight(t, water, new AircPose(0, 1, 0, -100), null, wf);
		check(Math.abs(a.vol - (all - water[0])) < 1.0e-9 && Math.abs(a.room - (all - water[0])) < 1.0e-9 && a.whollyUnder == 2 && Math.abs(a.mx - (wholeMx - wf.waterMx)) < 1.0e-6 && Math.abs(a.my - (wholeMy - wf.waterMy)) < 1.0e-6
				&& Math.abs(a.mz - (wholeMz - wf.waterMz)) < 1.0e-6, "lift: water in a pool takes its own volume and moments from the room under the sea");
		// the sea's plane through the rooms: the volume grows by the plane's area as the ship sinks
		boolean ok = true, cut = false;
		for (int i = 0; i < 40; i++) {
			double h0 = -AircGrid.PAD - 0.3 - 0.11 * i, d = 1.0e-4;
			AircPose p = new AircPose(0.07, 1, 0.03, h0), lower = new AircPose(0.07, 1, 0.03, h0 - d);
			a.of(t, null, p);
			b.of(t, null, lower);
			if (a.area > 0) cut = true;
			ok &= b.vol >= a.vol - 1.0e-12 && Math.abs((b.vol - a.vol) - a.area * d) < 1.0e-6 && a.vol <= a.room + 1.0e-9;
		}
		check(ok && cut, "lift: the room under the sea grows by the plane's area for every metre the hull sinks");
		// a pool whose own water stands as high as the sea outside lifts nothing; given the levels or solving them: one answer
		AircForce f = new AircForce();
		double[] level = new double[2];
		ok = true;
		boolean higher = false, solvedSome = false;
		com.yourname.radaraddon.airc.AircLift c2 = new com.yourname.radaraddon.airc.AircLift();
		for (int i = 0; i < 60; i++) {
			AircPose p = AircPose.ofAngles(0.2 * Math.sin(i), 0.1 * Math.cos(i * 0.7), 0, 6.5, 3, 3.5, -1.5 + 0.05 * i);
			double[] w = {(0.05 + 0.015 * i) * t.poolVolume[0], (0.9 - 0.014 * i) * t.poolVolume[1]};
			double[] each = new double[8];
			AircHydro.floodWeight(t, w, p, level, f, each);
			a.of(t, w, p, level, each);
			b.of(t, w, p);
			// (the pools' own water as the weighing hands it on: adds up to the weighing's own sums)
			ok &= a.cut == 0 && Math.abs(each[0] + each[4] - f.waterVol) < 1.0e-9 && Math.abs(each[1] + each[5] - f.waterMx) < 1.0e-9 && Math.abs(each[2] + each[6] - f.waterMy) < 1.0e-9 && Math.abs(each[3] + each[7] - f.waterMz) < 1.0e-9;
			c2.of(t, w, p, level);
			ok &= c2.solved == 0 && Math.abs(c2.vol - b.vol) < 1.0e-6 && Math.abs(c2.mx - b.mx) < 1.0e-5;
			if (b.solved > 0) solvedSome = true;
			ok &= a.solved == 0 && Math.abs(a.vol - b.vol) < 1.0e-6 && Math.abs(a.mx - b.mx) < 1.0e-5 && Math.abs(a.my - b.my) < 1.0e-5 && Math.abs(a.mz - b.mz) < 1.0e-5 && Math.abs(a.area - b.area) < 1.0e-6;
			// by hand: each pool's part under the sea less its part under its own water, when that is the lower
			double by = 0;
			for (int q = 0; q < 2; q++) {
				double eta = AircHydro.poolLevel(t, q, p, w[q], Double.NaN, new double[AircClip.SLOTS]), plane = -p.h0;
				if (eta >= plane) {
					higher = true;
					continue;
				}
				double[] s = new double[AircClip.SLOTS];
				AircHydro.poolVolumeAt(t, q, p, plane, s);
				by += s[AircClip.VOL] - w[q];
			}
			ok &= Math.abs(a.vol - by) < 1.0e-6;
		}
		check(ok && higher && solvedSome, "lift: with water in the pools, given their levels or solving them, as reckoned by hand (a pool whose water stands over the sea lifts nothing)");
		// reckoned anew only when the pose or the water has changed by more than the bounds
		com.yourname.radaraddon.airc.AircLift c = new com.yourname.radaraddon.airc.AircLift();
		double[] w = {5, 0};
		int still = 0;
		for (int i = 0; i < 100; i++) if (c.update(t, w, new AircPose(0, 1, 0, -4 + 1.0e-4 * i), null, null, 5)) still++;
		int heaving = 0;
		for (int i = 0; i < 100; i++) if (c.update(t, w, new AircPose(0, 1, 0, -4 + 0.03 * i), null, null, 5)) heaving++;
		int flooding = 0;
		for (int i = 0; i < 100; i++) if (c.update(t, new double[]{5 + 0.4 * i, 0}, new AircPose(0, 1, 0, -1), null, null, 5 + 0.4 * i)) flooding++;
		int turning = 0;
		for (int i = 0; i < 100; i++) if (c.update(t, new double[]{44.6, 0}, new AircPose(0.001 * i, 1, 0, -1), null, null, 44.6)) turning++;
		check(still == 5 && heaving >= 40 && heaving <= 60 && flooding >= 20 && flooding < 100 && turning >= 15 && turning <= 35 && c.reckoned == still + heaving + flooding + turning,
				"lift: a hull lying still is reckoned once in " + com.yourname.radaraddon.airc.AircLift.MOST_CALLS + " calls; heaving, flooding or turning, when it has changed by more than the bounds (" + still + ", " + heaving + ", " + flooding + ", " + turning + ")");
	}

	static void check(boolean ok, String what) {
		if (ok) pass++;
		else fail++;
		System.out.println((ok ? "PASS " : "FAIL ") + what);
	}

	public static void main(String[] args) {
		clipAgainstColumns();
		clipAgainstExact();
		clipMonotoneAndThreshold();
		levelRoundTrip();
		scenarios();
		invariantsOnRandomHulls();
		slicedEqualsWhole();
		hydrostaticsClosedForm();
		bvhEqualsBruteForce();
		equilibriumAndStability();
		robustness();
		roomsAndThroats();
		shipGroundTruth();
		chambersLift();
		AircPoolChecks.run();
		dryCabins();
		AircFlowChecks.run();
		kernelPathsAndPose();
		capsizeAndLimits();
		poolLevelRoundTrip();
		System.out.println("AIRC_CORE pass=" + pass + " fail=" + fail);
		if (fail > 0) System.exit(1);
	}

	// ---------------------------------------------------------------- the clip kernel

	/** An independent integral: columns along the axis of the largest normal component, midpoint rule over the other two. */
	static double[] columns(double sx, double sy, double sz, double nx, double ny, double nz, double dLow, int m) {
		double[] s = {sx, sy, sz}, nn = {nx, ny, nz};
		int main = Math.abs(nx) >= Math.abs(ny) && Math.abs(nx) >= Math.abs(nz) ? 0 : Math.abs(ny) >= Math.abs(nz) ? 1 : 2;
		int p = (main + 1) % 3, q = (main + 2) % 3;
		// the plane n.x = c, with c from the height above the lowest corner
		double c = dLow;
		for (int i = 0; i < 3; i++) if (nn[i] < 0) c += nn[i] * s[i];
		double[] out = new double[4];
		double cell = (s[p] / m) * (s[q] / m);
		for (int i = 0; i < m; i++) {
			double pp = (i + 0.5) * s[p] / m;
			for (int j = 0; j < m; j++) {
				double qq = (j + 0.5) * s[q] / m;
				double lim = (c - nn[p] * pp - nn[q] * qq) / nn[main];
				double a, b;
				if (nn[main] > 0) {
					a = 0;
					b = Math.max(0, Math.min(s[main], lim));
				} else {
					a = Math.max(0, Math.min(s[main], lim));
					b = s[main];
				}
				double len = b - a;
				out[0] += len * cell;
				out[1 + main] += 0.5 * (b * b - a * a) * cell;
				out[1 + p] += pp * len * cell;
				out[1 + q] += qq * len * cell;
			}
		}
		return out;
	}

	static double[] randomNormal(Random r, int kind) {
		double[] n = new double[3];
		if (kind == 0) {
			for (int i = 0; i < 3; i++) n[i] = r.nextGaussian();
		} else if (kind == 1) {
			// near an axis: the two small components between 1e-9 and 1e-2
			int main = r.nextInt(3);
			for (int i = 0; i < 3; i++) n[i] = i == main ? (r.nextBoolean() ? 1 : -1) : (r.nextBoolean() ? 1 : -1) * Math.pow(10, -9 + 7 * r.nextDouble());
		} else if (kind == 2) {
			// exactly on an axis or in a coordinate plane
			int main = r.nextInt(3);
			n[main] = r.nextBoolean() ? 1 : -1;
			if (r.nextBoolean()) n[(main + 1) % 3] = r.nextGaussian();
		} else {
			// one small component
			for (int i = 0; i < 3; i++) n[i] = r.nextGaussian();
			n[r.nextInt(3)] = Math.pow(10, -9 + 7 * r.nextDouble());
		}
		double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
		for (int i = 0; i < 3; i++) n[i] /= l;
		return n;
	}

	static void clipAgainstColumns() {
		Random r = new Random(20261115);
		double[] out = new double[AircClip.SLOTS];
		double worstV = 0, worstM = 0;
		int cases = 2000;
		for (int c = 0; c < cases; c++) {
			double sx = 1 + r.nextInt(40), sy = 1 + r.nextInt(40), sz = 1 + r.nextInt(40);
			double[] n = randomNormal(r, c % 4);
			double span = AircClip.span(sx, sy, sz, n[0], n[1], n[2]);
			double d = span * (c % 10 == 0 ? r.nextDouble() * 0.05 : c % 10 == 1 ? 1 - r.nextDouble() * 0.05 : r.nextDouble());
			AircClip.signed(sx, sy, sz, n[0], n[1], n[2], d, out);
			double[] ref = columns(sx, sy, sz, n[0], n[1], n[2], d, 256);
			double full = sx * sy * sz;
			worstV = Math.max(worstV, Math.abs(out[0] - ref[0]) / full);
			worstM = Math.max(worstM, Math.abs(out[1] - ref[1]) / (full * sx));
			worstM = Math.max(worstM, Math.abs(out[2] - ref[2]) / (full * sy));
			worstM = Math.max(worstM, Math.abs(out[3] - ref[3]) / (full * sz));
		}
		System.out.println("INFO clip vs column integration (256x256): worst volume error " + worstV + " of the box, worst moment error " + worstM);
		check(worstV <= 2.0e-3 && worstM <= 2.0e-3, "4.1 clip volume and moments within 2e-3 of the box against the independent integral (" + cases + " cases)");
		check(worstV <= 3.0e-4 && worstM <= 3.0e-4, "4.1 ... and in fact within 3e-4 (the level-axis threshold's own error)");
	}

	static final MathContext MC = new MathContext(120);

	/**
	 * The inclusion-exclusion in 120 digits over the axes with a non-zero normal component (an axis the plane is exactly level
	 * along is a prism): exact for every normal, however close to an axis.
	 */
	static double[] exact(double sx, double sy, double sz, double ax, double ay, double az, double d) {
		double[] av = {ax, ay, az}, sv = {sx, sy, sz};
		int k = 0;
		int[] act = new int[3];
		BigDecimal prism = BigDecimal.ONE;
		for (int i = 0; i < 3; i++) {
			if (av[i] != 0) act[k++] = i;
			else prism = prism.multiply(new BigDecimal(sv[i]), MC);
		}
		BigDecimal dd = new BigDecimal(d), vol = BigDecimal.ZERO, prod = BigDecimal.ONE, fact = new BigDecimal(k == 3 ? 6 : k == 2 ? 2 : 1);
		BigDecimal[] m = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
		for (int j = 0; j < k; j++) prod = prod.multiply(new BigDecimal(av[act[j]]), MC);
		for (int mask = 0; mask < (1 << k); mask++) {
			BigDecimal ds = dd;
			for (int j = 0; j < k; j++) if ((mask & (1 << j)) != 0) ds = ds.subtract(new BigDecimal(av[act[j]]).multiply(new BigDecimal(sv[act[j]]), MC), MC);
			if (ds.signum() <= 0) continue;
			BigDecimal t = ds.pow(k, MC).divide(prod.multiply(fact, MC), MC);
			if ((Integer.bitCount(mask) & 1) != 0) t = t.negate();
			vol = vol.add(t, MC);
			for (int j = 0; j < k; j++) {
				BigDecimal c = ds.divide(new BigDecimal(av[act[j]]).multiply(new BigDecimal(k + 1), MC), MC);
				if ((mask & (1 << j)) != 0) c = c.add(new BigDecimal(sv[act[j]]), MC);
				m[act[j]] = m[act[j]].add(t.multiply(c, MC), MC);
			}
		}
		vol = vol.multiply(prism, MC);
		double[] out = new double[4];
		out[0] = vol.doubleValue();
		for (int i = 0; i < 3; i++) out[1 + i] = av[i] != 0 ? m[i].multiply(prism, MC).doubleValue() : vol.doubleValue() * sv[i] / 2;
		return out;
	}

	static void clipAgainstExact() {
		Random r = new Random(7);
		double[] out = new double[AircClip.SLOTS];
		// errors as fractions of the box volume (and of volume x extent for the moments), by regime
		double slopedV = 0, slopedM = 0, levelV = 0, levelM = 0;
		int sloped = 0, level = 0;
		for (int c = 0; c < 6000; c++) {
			double sx = 1 + r.nextInt(40), sy = 1 + r.nextInt(40), sz = 1 + r.nextInt(40);
			double[] n = randomNormal(r, c % 4);
			double ax = Math.abs(n[0]), ay = Math.abs(n[1]), az = Math.abs(n[2]);
			double span = ax * sx + ay * sy + az * sz, d = span * (c % 9 == 0 ? 0.03 * r.nextDouble() : c % 9 == 1 ? 1 - 0.03 * r.nextDouble() : r.nextDouble());
			AircClip.low(sx, sy, sz, ax, ay, az, d, out);
			double[] ref = exact(sx, sy, sz, ax, ay, az, d);
			double full = sx * sy * sz, thr = AircClip.DEGENERATE * span;
			boolean allSloped = ax * sx >= thr && ay * sy >= thr && az * sz >= thr;
			double ev = Math.abs(out[0] - ref[0]) / full;
			double em = Math.max(Math.abs(out[1] - ref[1]) / (full * sx), Math.max(Math.abs(out[2] - ref[2]) / (full * sy), Math.abs(out[3] - ref[3]) / (full * sz)));
			if (allSloped) {
				sloped++;
				slopedV = Math.max(slopedV, ev);
				slopedM = Math.max(slopedM, em);
			} else {
				level++;
				levelV = Math.max(levelV, ev);
				levelM = Math.max(levelM, em);
			}
		}
		System.out.println("INFO clip vs 120-digit closed form: all axes sloped (" + sloped + " cases) volume " + slopedV + " moments " + slopedM + "; a nearly level axis ("
				+ level + " cases) volume " + levelV + " moments " + levelM + " (fractions of the box)");
		check(sloped > 1000 && slopedV <= 1.0e-8 && slopedM <= 1.0e-5, "4.1 clip agrees with the exact closed form where all axes slope: volume to 1e-8, moments to 1e-5 of the box");
		check(level > 1000 && levelV <= 2.0e-6 && levelM <= 5.0e-6, "4.1 clip agrees with the exact closed form where an axis is nearly level: volume to 2e-6, moments to 5e-6 of the box");
		// well away from the axes the closed form is good to rounding
		double worst = 0;
		for (int c = 0; c < 2000; c++) {
			double sx = 1 + r.nextInt(40), sy = 1 + r.nextInt(40), sz = 1 + r.nextInt(40);
			double ax = 0.05 + r.nextDouble(), ay = 0.05 + r.nextDouble(), az = 0.05 + r.nextDouble();
			double l = Math.sqrt(ax * ax + ay * ay + az * az);
			ax /= l;
			ay /= l;
			az /= l;
			double span = ax * sx + ay * sy + az * sz, d = span * (0.02 + 0.96 * r.nextDouble()), full = sx * sy * sz;
			AircClip.low(sx, sy, sz, ax, ay, az, d, out);
			double[] ref = exact(sx, sy, sz, ax, ay, az, d);
			worst = Math.max(worst, Math.abs(out[0] - ref[0]) / full);
			worst = Math.max(worst, Math.max(Math.abs(out[1] - ref[1]) / (full * sx), Math.max(Math.abs(out[2] - ref[2]) / (full * sy), Math.abs(out[3] - ref[3]) / (full * sz))));
		}
		System.out.println("INFO clip vs exact, normal components >= 0.05: worst " + worst + " of the box");
		check(worst <= 1.0e-9, "4.1 clip is good to 1e-9 of the box for normal components >= 0.05");
	}

	static void clipMonotoneAndThreshold() {
		Random r = new Random(11);
		double[] out = new double[AircClip.SLOTS];
		boolean mono = true, ends = true, areaOk = true;
		for (int c = 0; c < 200; c++) {
			double sx = 1 + r.nextInt(30), sy = 1 + r.nextInt(30), sz = 1 + r.nextInt(30);
			double[] n = randomNormal(r, c % 4);
			double span = AircClip.span(sx, sy, sz, n[0], n[1], n[2]), full = sx * sy * sz, last = 0;
			for (int k = 0; k <= 1000; k++) {
				double d = span * k / 1000.0;
				AircClip.signed(sx, sy, sz, n[0], n[1], n[2], d, out);
				if (out[0] < last - 1.0e-9 * full) mono = false;
				if (k == 0 && out[0] != 0) ends = false;
				if (k == 1000 && Math.abs(out[0] - full) > 1.0e-9 * full) ends = false;
				// the area is the slope of the volume
				if (k > 0 && k < 1000) {
					double e = span * 1.0e-6;
					double[] a = new double[AircClip.SLOTS], b = new double[AircClip.SLOTS];
					AircClip.signed(sx, sy, sz, n[0], n[1], n[2], d - e, a);
					AircClip.signed(sx, sy, sz, n[0], n[1], n[2], d + e, b);
					double slope = (b[0] - a[0]) / (2 * e);
					if (k % 97 == 0 && Math.abs(slope - out[AircClip.AREA]) > 1.0e-3 * Math.max(1, out[AircClip.AREA])) areaOk = false;
				}
				last = out[0];
			}
		}
		check(mono, "4.2 the clipped volume never falls as the plane rises (200 boxes x 1000 steps)");
		check(ends, "4.2 the clipped volume is 0 at the lowest corner and the whole box at the highest");
		check(areaOk, "4.2 the reported cut area is the slope of the volume");
		// across the level-axis threshold the volume and the moments may jump by at most 5e-5 of the box
		double worst = 0;
		for (int c = 0; c < 500; c++) {
			double sx = 1 + r.nextInt(30), sy = 1 + r.nextInt(30), sz = 1 + r.nextInt(30);
			double f = 0.05 + 0.9 * r.nextDouble();
			for (int axis = 1; axis <= 2; axis++) {
				// the slope of this axis just under and just over the threshold
				double sA = axis == 1 ? sy : sz;
				double[][] v = new double[2][4];
				for (int side = 0; side < 2; side++) {
					double tau = AircClip.DEGENERATE * (side == 0 ? 0.999 : 1.001);
					// span ~ sx (+ tau * span): the small component a with a * sA = tau * span
					double a = tau * sx / (sA * (1 - tau));
					double nx = 1, ny = axis == 1 ? a : 0, nz = axis == 2 ? a : 0, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
					double span = AircClip.span(sx, sy, sz, nx / l, ny / l, nz / l);
					AircClip.signed(sx, sy, sz, nx / l, ny / l, nz / l, span * f, out);
					System.arraycopy(out, 0, v[side], 0, 4);
				}
				double full = sx * sy * sz;
				worst = Math.max(worst, Math.abs(v[1][0] - v[0][0]) / full);
				worst = Math.max(worst, Math.abs(v[1][1] - v[0][1]) / (full * sx));
				worst = Math.max(worst, Math.abs(v[1][2] - v[0][2]) / (full * sy));
				worst = Math.max(worst, Math.abs(v[1][3] - v[0][3]) / (full * sz));
			}
		}
		System.out.println("INFO clip jump across the level-axis threshold: " + worst + " of the box");
		check(worst <= 5.0e-5, "4.2 volume and moments jump by at most 5e-5 of the box where an axis goes nearly level");
	}

	static void levelRoundTrip() {
		Random r = new Random(5);
		double[] s = new double[AircClip.SLOTS];
		double worst = 0, worstWarm = 0;
		boolean finite = true;
		for (int c = 0; c < 2000; c++) {
			double sx = 1 + r.nextInt(40), sy = 1 + r.nextInt(40), sz = 1 + r.nextInt(40), full = sx * sy * sz;
			double[] n = randomNormal(r, c % 4);
			double frac = c % 7 == 0 ? 1.0e-6 * (1 + r.nextInt(100)) : c % 7 == 1 ? 1 - 1.0e-6 * (1 + r.nextInt(100)) : r.nextDouble();
			double v0 = full * frac, span = AircClip.span(sx, sy, sz, n[0], n[1], n[2]);
			double cold = AircClip.level(sx, sy, sz, n[0], n[1], n[2], v0, Double.NaN, s);
			AircClip.signed(sx, sy, sz, n[0], n[1], n[2], cold, s);
			worst = Math.max(worst, Math.abs(s[0] - v0) / full);
			// warm starts from anywhere, including far below and far above the answer
			double guess = c % 3 == 0 ? span * 1.0e-7 : c % 3 == 1 ? span * (1 - 1.0e-7) : span * r.nextDouble();
			double warm = AircClip.level(sx, sy, sz, n[0], n[1], n[2], v0, guess, s);
			if (!Double.isFinite(warm) || !Double.isFinite(cold)) finite = false;
			AircClip.signed(sx, sy, sz, n[0], n[1], n[2], warm, s);
			worstWarm = Math.max(worstWarm, Math.abs(s[0] - v0) / full);
		}
		System.out.println("INFO level round trip: worst volume error cold " + worst + ", warm " + worstWarm + " of the box");
		check(finite, "4.3 the level solve returns a finite height from any starting guess");
		check(worst <= 1.0e-8, "4.3 volume(level(v)) = v to 1e-8 of the box, cold start (2000 cases)");
		check(worstWarm <= 1.0e-8, "4.3 the same from a warm start far from the answer");
	}

	// ---------------------------------------------------------------- hull building

	/** A small hull builder in block coordinates (x, y, z all >= 0, sizes given). */
	static final class Hull {
		final int sx, sy, sz;
		final boolean[] solid;

		Hull(int sx, int sy, int sz) {
			this.sx = sx;
			this.sy = sy;
			this.sz = sz;
			solid = new boolean[sx * sy * sz];
		}

		boolean in(int x, int y, int z) {
			return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz;
		}

		boolean get(int x, int y, int z) {
			return in(x, y, z) && solid[x + sx * (z + sz * y)];
		}

		Hull set(int x, int y, int z, boolean v) {
			solid[x + sx * (z + sz * y)] = v;
			return this;
		}

		Hull fill(int x0, int y0, int z0, int x1, int y1, int z1, boolean v) {
			for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) set(x, y, z, v);
			return this;
		}

		/** A solid box with its inside (one cell in from every face) cleared. */
		Hull shell(int x0, int y0, int z0, int x1, int y1, int z1) {
			fill(x0, y0, z0, x1, y1, z1, true);
			return fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, false);
		}

		AircGrid grid() {
			AircGrid g = AircGrid.ofBounds(0, 0, 0, sx - 1, sy - 1, sz - 1);
			for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) if (get(x, y, z)) g.setBlock(x, y, z, true);
			return g;
		}
	}

	static final int P = AircGrid.PAD, R = AircSegmenter.PROBE_RADIUS;

	/** The unit of a block position. */
	static int unit(AircTopology t, int x, int y, int z) {
		return t.unitAt(x + P, y + P, z + P);
	}

	static int exteriorArea(AircTopology t) {
		int a = 0;
		for (AircPortal p : t.portals) if (p.exterior()) a += p.area();
		return a;
	}

	static int exteriorCount(AircTopology t) {
		int a = 0;
		for (AircPortal p : t.portals) if (p.exterior()) a++;
		return a;
	}

	static boolean allUnit(AircTopology t, int x0, int y0, int z0, int x1, int y1, int z1, boolean wantInterior) {
		for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
			int u = unit(t, x, y, z);
			if (wantInterior ? u < 0 : u != AircTopology.CELL_EXTERIOR) return false;
		}
		return true;
	}

	// ---------------------------------------------------------------- an independent, naive classifier

	/** The exterior by the card's rule, written the slow obvious way (whole-cube loops, floods by repeated sweeps). */
	static boolean[] naiveExterior(AircGrid g) {
		int nx = g.nx, ny = g.ny, nz = g.nz, n = g.cells();
		boolean[] c3 = new boolean[n];
		for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
			boolean ok = true;
			for (int dy = -R; dy <= R && ok; dy++) for (int dz = -R; dz <= R && ok; dz++) for (int dx = -R; dx <= R && ok; dx++) if (g.solid(x + dx, y + dy, z + dz)) ok = false;
			c3[g.index(x, y, z)] = ok;
		}
		boolean[][] reach = new boolean[2][n];
		for (int dir = 0; dir < 2; dir++) {
			boolean[] rc = reach[dir];
			for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
				boolean shell = x == 0 || y == 0 || z == 0 || x == nx - 1 || y == ny - 1 || z == nz - 1;
				if (shell && c3[g.index(x, y, z)]) rc[g.index(x, y, z)] = true;
			}
			boolean changed = true;
			while (changed) {
				changed = false;
				for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
					int i = g.index(x, y, z);
					if (!c3[i] || rc[i]) continue;
					// reached from a neighbour beside it, or from below (the flood that goes up) / from above (the one that goes down)
					boolean from = (x > 0 && rc[i - 1]) || (x < nx - 1 && rc[i + 1]) || (z > 0 && rc[i - nx]) || (z < nz - 1 && rc[i + nx]);
					if (dir == 0) from |= y > 0 && rc[i - nx * nz];
					else from |= y < ny - 1 && rc[i + nx * nz];
					if (from) {
						rc[i] = true;
						changed = true;
					}
				}
			}
		}
		boolean[] ext = new boolean[n];
		for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
			int i = g.index(x, y, z);
			if (!(reach[0][i] && reach[1][i])) continue;
			for (int dy = -R; dy <= R; dy++) for (int dz = -R; dz <= R; dz++) for (int dx = -R; dx <= R; dx++) {
				if (g.inside(x + dx, y + dy, z + dz)) ext[g.index(x + dx, y + dy, z + dz)] = true;
			}
		}
		// pockets: interior components of at most NOOK_MAX cells with at least as many open faces as cells
		int[] comp = new int[n];
		Arrays.fill(comp, -1);
		int[] stack = new int[n];
		for (int s = 0; s < n; s++) {
			if (g.solidAt(s) || ext[s] || comp[s] >= 0) continue;
			int sp = 0, size = 0, faces = 0;
			stack[sp++] = s;
			comp[s] = s;
			int[] members = new int[AircSegmenter.NOOK_MAX + 1];
			while (sp > 0) {
				int i = stack[--sp];
				if (size <= AircSegmenter.NOOK_MAX) members[Math.min(size, AircSegmenter.NOOK_MAX)] = i;
				size++;
				int x = i % nx, t = i / nx, z = t % nz, y = t / nz;
				int[][] d = {{-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {0, -1, 0}, {0, 1, 0}};
				for (int[] o : d) {
					int xx = x + o[0], yy = y + o[1], zz = z + o[2];
					if (!g.inside(xx, yy, zz)) {
						faces++;
						continue;
					}
					int j = g.index(xx, yy, zz);
					if (g.solidAt(j)) continue;
					if (ext[j] && comp[j] < 0) {
						faces++;
						continue;
					}
					if (comp[j] < 0) {
						comp[j] = s;
						stack[sp++] = j;
					}
				}
			}
			if (size <= AircSegmenter.NOOK_MAX && faces >= size) for (int k = 0; k < size; k++) ext[members[k]] = true;
		}
		return ext;
	}

	/** Every invariant of a topology against its grid, by brute force; returns null or the first violation. */
	static String invariants(AircGrid g, AircTopology t) {
		int nx = g.nx, ny = g.ny, nz = g.nz;
		boolean[] ext = naiveExterior(g);
		long interior = 0, solid = 0;
		for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
			int i = g.index(x, y, z), u = t.cellUnit[i];
			if (g.solidAt(i)) {
				solid++;
				if (u != AircTopology.CELL_SOLID) return "solid cell not marked solid at " + x + "," + y + "," + z;
				continue;
			}
			if (ext[i] != (u == AircTopology.CELL_EXTERIOR)) return "exterior differs from the naive classifier at " + x + "," + y + "," + z + " unit " + u;
			if (u == AircTopology.CELL_EXTERIOR) continue;
			if (u < 0 || u >= t.units.length) return "bad unit " + u;
			if (!t.units[u].contains(x, y, z)) return "cell outside its unit's box";
			interior++;
		}
		for (AircBox[] set : new AircBox[][]{t.units, t.envelope}) {
			for (AircBox b : set) {
				if (b.sx() > AircSegmenter.MAX_RUN || b.sx() * b.sz() > AircSegmenter.MAX_SLAB || b.volume() > AircSegmenter.MAX_BOX) return "box over the size caps: " + b;
			}
		}
		long unitVol = 0;
		for (int u = 0; u < t.units.length; u++) {
			AircBox b = t.units[u];
			unitVol += b.volume();
			for (int y = b.y0; y < b.y1; y++) for (int z = b.z0; z < b.z1; z++) for (int x = b.x0; x < b.x1; x++) {
				if (t.cellUnit[g.index(x, y, z)] != u) return "unit " + u + " " + b + " covers a cell that is not its own";
			}
		}
		if (unitVol != interior) return "units do not tile the interior: " + unitVol + " vs " + interior;
		if (t.interiorCells != interior || t.solidCells != solid) return "cell counts wrong";
		long envVol = 0;
		boolean[] seen = new boolean[g.cells()];
		for (AircBox b : t.envelope) {
			envVol += b.volume();
			for (int y = b.y0; y < b.y1; y++) for (int z = b.z0; z < b.z1; z++) for (int x = b.x0; x < b.x1; x++) {
				int i = g.index(x, y, z);
				if (t.cellUnit[i] == AircTopology.CELL_EXTERIOR) return "envelope box covers an exterior cell";
				if (seen[i]) return "envelope boxes overlap";
				seen[i] = true;
			}
		}
		if (envVol != interior + solid) return "envelope does not tile solid + interior: " + envVol + " vs " + (interior + solid);
		if (Math.abs(t.envelopeVolume() - envVol) > 1.0e-6) return "bvh total volume wrong";
		// the openings: every cell face of every portal has the stated sides; the total area is the brute count
		long area = 0;
		boolean[] faceSeen = new boolean[g.cells() * 3];
		for (AircPortal p : t.portals) {
			if (p.a == p.b) return "portal with the same unit on both sides";
			if (p.area() <= 0) return "empty portal";
			area += p.area();
			for (int v = p.v0; v < p.v1; v++) for (int u = p.u0; u < p.u1; u++) {
				int x = p.axis == 0 ? p.plane : u, y = p.axis == 1 ? p.plane : p.axis == 0 ? u : v, z = p.axis == 2 ? p.plane : v;
				int xn = x - (p.axis == 0 ? 1 : 0), yn = y - (p.axis == 1 ? 1 : 0), zn = z - (p.axis == 2 ? 1 : 0);
				int neg = t.unitAt(xn, yn, zn), pos = t.unitAt(x, y, z);
				if (neg != (p.a == AircPortal.EXTERIOR ? AircTopology.CELL_EXTERIOR : p.a) || pos != (p.b == AircPortal.EXTERIOR ? AircTopology.CELL_EXTERIOR : p.b)) {
					return "portal " + p + " has other units at a cell face: " + neg + "|" + pos;
				}
				int key = g.index(x, y, z) * 3 + p.axis;
				if (faceSeen[key]) return "a cell face is in two portals";
				faceSeen[key] = true;
			}
		}
		long brute = 0;
		for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
			int u = t.cellUnit[g.index(x, y, z)];
			for (int axis = 0; axis < 3; axis++) {
				int o = t.unitAt(x - (axis == 0 ? 1 : 0), y - (axis == 1 ? 1 : 0), z - (axis == 2 ? 1 : 0));
				if (u == AircTopology.CELL_SOLID || o == AircTopology.CELL_SOLID || u == o) continue;
				brute++;
			}
		}
		if (brute != area) return "portal area " + area + " is not the count of open faces " + brute;
		for (int u = 0; u < t.units.length; u++) {
			for (int pi : t.unitPortals[u]) if (t.portals[pi].a != u && t.portals[pi].b != u) return "unitPortals lists a foreign portal";
		}
		// pools: a partition of the units, each pool connected through its own internal portals, volumes summed
		int members = 0;
		for (int q = 0; q < t.pools(); q++) {
			double v = 0;
			for (int u : t.poolUnits[q]) {
				if (t.unitPool[u] != q) return "poolUnits and unitPool disagree";
				v += t.units[u].volume();
				members++;
			}
			if (v != t.poolVolume[q] || t.poolUnits[q].length == 0) return "pool volume wrong";
			java.util.HashSet<Integer> seenU = new java.util.HashSet<>();
			java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
			todo.add(t.poolUnits[q][0]);
			seenU.add(t.poolUnits[q][0]);
			while (!todo.isEmpty()) {
				int u = todo.poll();
				for (int pi : t.unitPortals[u]) {
					AircPortal p = t.portals[pi];
					if (!t.internal(p)) continue;
					int o = p.a == u ? p.b : p.a;
					if (seenU.add(o)) todo.add(o);
				}
			}
			if (seenU.size() != t.poolUnits[q].length) return "pool " + q + " is not connected";
		}
		if (members != t.units.length) return "pools do not partition the units";
		return null;
	}

	static void expectInvariants(String name, Hull h, AircTopology t) {
		String bad = invariants(h.grid(), t);
		check(bad == null, "4.5 invariants hold for " + name + (bad == null ? "" : ": " + bad));
	}

	// ---------------------------------------------------------------- 4.4 classification scenarios

	static void scenarios() {
		// a: a closed hollow box, outside 8x6x7, inside 6x4x5
		Hull a = new Hull(8, 6, 7).shell(0, 0, 0, 8, 6, 7);
		AircTopology ta = AircSegmenter.run(a.grid());
		check(ta.units.length == 1 && ta.units[0].equals(new AircBox(1 + P, 1 + P, 1 + P, 7 + P, 5 + P, 6 + P)), "4.4a closed hollow box: the inside is one unit, exactly the room");
		check(ta.portals.length == 0, "4.4a closed hollow box: no openings");
		check(ta.envelopeVolume() == 8 * 6 * 7 && ta.envelope.length == 1, "4.4a closed hollow box: the envelope is the whole box in one piece");
		expectInvariants("4.4a", a, ta);

		// b: the same with a 1x1 hole in the x = 0 wall
		Hull b = new Hull(8, 6, 7).shell(0, 0, 0, 8, 6, 7).set(0, 2, 3, false);
		AircTopology tb = AircSegmenter.run(b.grid());
		boolean roomKept = false;
		for (AircBox u : tb.units) if (u.equals(ta.units[0])) roomKept = true;
		AircPortal hole = null;
		for (AircPortal p : tb.portals) if (p.exterior()) hole = p;
		check(roomKept && tb.units.length == 2 && tb.pools() == 1, "4.4b 1x1 hole: the room is still a unit, the hole's own cell a second one in the same pool");
		check(exteriorCount(tb) == 1 && hole != null && hole.area() == 1 && hole.axis == 0 && hole.plane == P && hole.u0 == 2 + P && hole.v0 == 3 + P
				&& hole.a == AircPortal.EXTERIOR && hole.b == unit(tb, 0, 2, 3), "4.4b 1x1 hole: one opening to the exterior, area 1, on the wall's outer face");
		int betweenB = 0;
		for (AircPortal p : tb.portals) if (!tb.internal(p)) betweenB++;
		check(tb.portals.length == 2 && exteriorArea(tb) == 1 && betweenB == 1, "4.4b 1x1 hole: the only opening between pools is the one to the sea (a single orifice, not two in a row)");
		expectInvariants("4.4b", b, tb);

		// c: a room 8 x 9 x 7 inside with a 5x5 hole in the side wall at y 3..7: as wide as the probe, the sea is let in
		Hull c = new Hull(10, 11, 9).shell(0, 0, 0, 10, 11, 9).fill(0, 3, 2, 1, 8, 7, false);
		AircTopology tc = AircSegmenter.run(c.grid());
		check(allUnit(tc, 1, 3, 1, 9, 8, 8, false), "4.4c 5x5 hole: the room's layers at the hole's heights are exterior (the design's behaviour, see the card's risks)");
		check(allUnit(tc, 1, 1, 1, 9, 3, 8, true) && allUnit(tc, 1, 8, 1, 9, 10, 8, true), "4.4c 5x5 hole: below and above the hole the room is still interior");
		check(tc.units.length == 2 && tc.pools() == 2 && exteriorArea(tc) == 112, "4.4c 5x5 hole: two units, each open to the flooded layer over its whole 8x7 face");
		expectInvariants("4.4c", c, tc);
		// c2: the same room with a 3x3 hole: narrower than the probe, it stays one room with a 9 m2 opening
		Hull c2 = new Hull(10, 11, 9).shell(0, 0, 0, 10, 11, 9).fill(0, 4, 3, 1, 7, 6, false);
		AircTopology tc2 = AircSegmenter.run(c2.grid());
		check(tc2.pools() == 1 && tc2.units.length == 2 && exteriorCount(tc2) == 1 && exteriorArea(tc2) == 9 && allUnit(tc2, 1, 1, 1, 9, 10, 8, true),
				"4.4c 3x3 hole: the room stays one pool, the hole is one opening of area 9");
		expectInvariants("4.4c 3x3", c2, tc2);

		// d: an open-topped tub, inside 5x5 and 3 deep
		Hull d = new Hull(7, 4, 7).fill(0, 0, 0, 7, 4, 7, true).fill(1, 1, 1, 6, 4, 6, false);
		AircTopology td = AircSegmenter.run(d.grid());
		check(td.units.length == 1 && td.units[0].equals(new AircBox(1 + P, 1 + P, 1 + P, 6 + P, 4 + P, 6 + P)), "4.4d open tub: the inside is one unit");
		check(td.portals.length == 1 && td.portals[0].axis == 1 && td.portals[0].area() == 25 && td.portals[0].plane == 4 + P && td.portals[0].b == AircPortal.EXTERIOR,
				"4.4d open tub: one opening, the whole 5x5 mouth, upwards to the exterior");
		expectInvariants("4.4d", d, td);

		// e: an upturned cup
		Hull e = new Hull(7, 4, 7).fill(0, 0, 0, 7, 4, 7, true).fill(1, 0, 1, 6, 3, 6, false);
		AircTopology te = AircSegmenter.run(e.grid());
		check(te.units.length == 1 && te.units[0].equals(new AircBox(1 + P, P, 1 + P, 6 + P, 3 + P, 6 + P)), "4.4e upturned cup: the inside is one unit");
		check(te.portals.length == 1 && te.portals[0].axis == 1 && te.portals[0].area() == 25 && te.portals[0].plane == P && te.portals[0].a == AircPortal.EXTERIOR,
				"4.4e upturned cup: one opening, the whole mouth, downwards");
		expectInvariants("4.4e", e, te);

		// f: a solid block with a 5x5 shaft right through, top to bottom: free to the sea and the air
		Hull f = new Hull(9, 6, 9).fill(0, 0, 0, 9, 6, 9, true).fill(2, 0, 2, 7, 6, 7, false);
		AircTopology tf = AircSegmenter.run(f.grid());
		check(tf.units.length == 0 && allUnit(tf, 2, 0, 2, 7, 6, 7, false), "4.4f through shaft 5x5: the shaft is exterior, no units");
		check(tf.envelopeVolume() == 9 * 6 * 9 - 25 * 6, "4.4f through shaft: the envelope is the solid only");
		expectInvariants("4.4f", f, tf);
		// f2: a 3x3 shaft is narrower than the probe: a unit open at both ends
		Hull f2 = new Hull(7, 6, 7).fill(0, 0, 0, 7, 6, 7, true).fill(2, 0, 2, 5, 6, 5, false);
		AircTopology tf2 = AircSegmenter.run(f2.grid());
		check(tf2.units.length == 1 && exteriorCount(tf2) == 2 && exteriorArea(tf2) == 18, "4.4f through shaft 3x3: one unit open to the sea at both ends");
		expectInvariants("4.4f 3x3", f2, tf2);

		// g: two rooms, a 1 wide 2 high doorway in the wall between them
		Hull g = new Hull(13, 6, 7).shell(0, 0, 0, 13, 6, 7).fill(6, 1, 1, 7, 5, 6, true).fill(6, 1, 3, 7, 3, 4, false);
		AircTopology tg = AircSegmenter.run(g.grid());
		int door = unit(tg, 6, 1, 3), ra = unit(tg, 2, 2, 2), rb = unit(tg, 9, 2, 2);
		boolean doorA = false, doorB = false;
		for (AircPortal p : tg.portals) {
			if (p.a == ra && p.b == door && p.area() == 2 && p.axis == 0) doorA = true;
			if (p.a == door && p.b == rb && p.area() == 2 && p.axis == 0) doorB = true;
		}
		check(tg.units.length == 3 && door >= 0 && ra >= 0 && rb >= 0 && ra != rb && door != ra && door != rb, "4.4g doorway: two rooms and the doorway, three units");
		check(tg.portals.length == 2 && doorA && doorB && exteriorCount(tg) == 0, "4.4g doorway: an opening of area 2 on each side of the doorway, none to the exterior");
		int betweenG = 0, betweenArea = 0;
		for (AircPortal p : tg.portals) if (!tg.internal(p)) {
			betweenG++;
			betweenArea += p.area();
		}
		check(tg.pools() == 2 && tg.unitPool[ra] != tg.unitPool[rb] && betweenG == 1 && betweenArea == 2, "4.4g doorway: two pools; the doorway's cell belongs to one room, a single opening of area 2 between the rooms");
		expectInvariants("4.4g", g, tg);

		// h: a solid block with a groove one cell deep along its side
		Hull h = new Hull(8, 5, 6).fill(0, 0, 0, 8, 5, 6, true).fill(2, 2, 0, 6, 3, 1, false);
		AircTopology th = AircSegmenter.run(h.grid());
		check(th.units.length == 0 && allUnit(th, 2, 2, 0, 6, 3, 1, false), "4.4h decorative groove: given to the exterior, no unit made");
		expectInvariants("4.4h", h, th);

		// i: a solid block
		Hull i = new Hull(5, 4, 6).fill(0, 0, 0, 5, 4, 6, true);
		AircTopology ti = AircSegmenter.run(i.grid());
		check(ti.units.length == 0 && ti.portals.length == 0 && ti.envelopeVolume() == 120 && ti.solidCells == 120, "4.4i solid block: no interior, envelope = the block count");
		expectInvariants("4.4i", i, ti);

		// k: a hall bigger than a box may be (78 x 10 x 38 inside): several units, still one pool with one water level
		Hull k = new Hull(80, 12, 40).shell(0, 0, 0, 80, 12, 40);
		AircTopology tk = AircSegmenter.run(k.grid());
		check(tk.units.length > 3 && tk.pools() == 1 && tk.poolVolume[0] == 78 * 10 * 38 && exteriorCount(tk) == 0 && tk.envelope.length > 3,
				"4.4k a hall over the box size caps: " + tk.units.length + " units, one pool of the whole volume");
		expectInvariants("4.4k", k, tk);

		// an L-shaped room (two boxes sharing a wide face) and a small sealed locker
		Hull l = new Hull(12, 6, 12).fill(0, 0, 0, 12, 6, 12, true).fill(1, 1, 1, 11, 5, 5, false).fill(1, 1, 5, 5, 5, 11, false).fill(8, 2, 8, 10, 4, 10, false);
		AircTopology tl = AircSegmenter.run(l.grid());
		check(tl.units.length == 3 && tl.portals.length == 1 && tl.portals[0].area() == 16 && exteriorCount(tl) == 0, "4.4 L-shaped room: two units sharing a 4x4 face; the sealed locker (8 cells) stays interior, a unit of its own");
		check(tl.pools() == 2 && tl.internal(tl.portals[0]), "4.4 L-shaped room: the two pieces are one pool, the locker another");
		expectInvariants("4.4 L-room", l, tl);
	}

	static Hull randomHull(Random r) {
		int sx = 8 + r.nextInt(14), sy = 5 + r.nextInt(8), sz = 6 + r.nextInt(10);
		Hull h = new Hull(sx, sy, sz);
		int blocks = 2 + r.nextInt(4);
		for (int b = 0; b < blocks; b++) {
			int x0 = r.nextInt(sx - 3), y0 = r.nextInt(sy - 3), z0 = r.nextInt(sz - 3);
			int x1 = Math.min(sx, x0 + 3 + r.nextInt(sx)), y1 = Math.min(sy, y0 + 3 + r.nextInt(sy)), z1 = Math.min(sz, z0 + 3 + r.nextInt(sz));
			if (r.nextInt(4) == 0) h.fill(x0, y0, z0, x1, y1, z1, true);
			else h.shell(x0, y0, z0, x1, y1, z1);
		}
		int holes = r.nextInt(12);
		for (int k = 0; k < holes; k++) {
			int x = r.nextInt(sx), y = r.nextInt(sy), z = r.nextInt(sz);
			int wx = 1 + r.nextInt(3), wy = 1 + r.nextInt(3), wz = 1 + r.nextInt(3);
			h.fill(x, y, z, Math.min(sx, x + wx), Math.min(sy, y + wy), Math.min(sz, z + wz), false);
		}
		int plugs = r.nextInt(6);
		for (int k = 0; k < plugs; k++) h.set(r.nextInt(sx), r.nextInt(sy), r.nextInt(sz), true);
		return h;
	}

	static void invariantsOnRandomHulls() {
		Random r = new Random(42);
		String bad = null;
		int units = 0, portals = 0;
		for (int k = 0; k < 30 && bad == null; k++) {
			Hull h = randomHull(r);
			AircGrid g = h.grid();
			AircTopology t = AircSegmenter.run(g);
			units += t.units.length;
			portals += t.portals.length;
			bad = invariants(g, t);
			if (bad != null) bad = "hull " + k + ": " + bad;
		}
		System.out.println("INFO 30 random hulls: " + units + " units, " + portals + " portals in all");
		check(bad == null && units > 30 && portals > 30, "4.5 invariants hold on 30 random hulls" + (bad == null ? "" : ": " + bad));
	}

	static boolean same(AircTopology a, AircTopology b) {
		return Arrays.equals(a.units, b.units) && Arrays.equals(a.portals, b.portals) && Arrays.equals(a.envelope, b.envelope) && Arrays.equals(a.cellUnit, b.cellUnit)
				&& Arrays.equals(a.unitPool, b.unitPool) && a.solidCells == b.solidCells && a.interiorCells == b.interiorCells;
	}

	static void slicedEqualsWhole() {
		Random r = new Random(99);
		boolean ok = true, twice = true;
		int steps = 0;
		for (int k = 0; k < 12; k++) {
			Hull h = randomHull(r);
			AircTopology whole = AircSegmenter.run(h.grid());
			AircSegmenter s = new AircSegmenter(h.grid());
			while (!s.step(257)) steps++;
			ok &= same(whole, s.result());
			AircSegmenter one = new AircSegmenter(h.grid());
			while (!one.step(1)) {
				// the smallest budget still ends
			}
			ok &= same(whole, one.result());
			twice &= same(whole, AircSegmenter.run(h.grid()));
		}
		check(ok && steps > 100, "4.6 the job cut into steps of 257 cells (and of 1 cell) gives the same topology as one call (" + steps + " steps)");
		check(twice, "4.6 the same bitmap gives the same topology twice");
	}

	// ---------------------------------------------------------------- 4.7 hydrostatics

	static void hydrostaticsClosedForm() {
		// a solid box L x D x B (x, y, z), keel at y = 0
		int L = 20, D = 8, B = 10;
		Hull h = new Hull(L, D, B).fill(0, 0, 0, L, D, B, true);
		AircTopology t = AircSegmenter.run(h.grid());
		AircForce f = new AircForce();
		double worst = 0;
		for (double T = 0.25; T < D; T += 0.37) {
			AircHydro.buoyancy(t, new AircPose(0, 1, 0, -(P + T)), f);
			worst = Math.max(worst, Math.abs(f.dispVol - L * B * T));
			worst = Math.max(worst, Math.abs(f.dispMy / f.dispVol - (P + T / 2)));
			worst = Math.max(worst, Math.abs(f.dispMx / f.dispVol - (P + L / 2.0)));
			worst = Math.max(worst, Math.abs(f.dispMz / f.dispVol - (P + B / 2.0)));
		}
		check(worst <= 1.0e-9, "4.7a upright box: displaced volume = waterplane x draft, centre of buoyancy at the middle of the wetted part");
		// heeled, wall-sided: the wedge formulas
		worst = 0;
		int n = 0;
		for (double T = 1; T <= 6; T += 0.5) {
			for (double deg = 1; deg <= 60; deg += 1) {
				double th = Math.toRadians(deg), tan = Math.tan(th);
				if (B / 2.0 * tan > Math.min(T, D - T) - 1.0e-9) continue;
				// the plane y = keel + T + (z - centre) tan(th)
				double zc = P + B / 2.0;
				AircPose p = new AircPose(0, Math.cos(th), -Math.sin(th), -(Math.cos(th) * (P + T) - Math.sin(th) * zc));
				AircHydro.buoyancy(t, p, f);
				worst = Math.max(worst, Math.abs(f.dispVol - L * B * T) / (L * B * T));
				worst = Math.max(worst, Math.abs(f.dispMz / f.dispVol - zc - B * B * tan / (12 * T)));
				worst = Math.max(worst, Math.abs(f.dispMy / f.dispVol - P - (T / 2 + B * B * tan * tan / (24 * T))));
				n++;
			}
		}
		System.out.println("INFO wedge formulas: " + n + " heeled cases, worst error " + worst);
		check(n > 100 && worst <= 1.0e-9, "4.7b heeled box (to 60 deg while wall-sided): centre of buoyancy moves B^2 tan/(12T) across and B^2 tan^2/(24T) up");
		// the same at a millionth of a degree: no dead band round upright
		double worstRel = 0;
		for (double th : new double[]{1.0e-9, 1.0e-8, 1.0e-7, 1.0e-6, 1.0e-5, 5.0e-5, 1.0e-4, 1.5e-4, 2.0e-4, 3.0e-4, 1.0e-3, -1.0e-6, -2.0e-4}) {
			double T = 3, tan = Math.tan(th), zc = P + B / 2.0;
			AircHydro.buoyancy(t, new AircPose(0, Math.cos(th), -Math.sin(th), -(Math.cos(th) * (P + T) - Math.sin(th) * zc)), f);
			double want = B * B * tan / (12 * T);
			worstRel = Math.max(worstRel, Math.abs(f.dispMz / f.dispVol - zc - want) / Math.abs(want));
		}
		System.out.println("INFO wedge at tiny heel (1e-9 .. 1e-3 rad): worst relative error of the transverse shift " + worstRel);
		check(worstRel <= 1.0e-5, "4.7b the centre of buoyancy moves by the wedge formula down to 1e-9 rad of heel (no dead band at upright)");
	}

	static void bvhEqualsBruteForce() {
		Random r = new Random(1234);
		double worst = 0;
		double[] s = new double[AircClip.SLOTS];
		AircForce f = new AircForce();
		int cut = 0;
		for (int k = 0; k < 200; k++) {
			Hull h = randomHull(r);
			AircTopology t = AircSegmenter.run(h.grid());
			double[] n = randomNormal(r, k % 4);
			AircPose p = new AircPose(n[0], n[1], n[2], (r.nextDouble() - 0.5) * 20 - (n[0] * t.nx + n[1] * t.ny + n[2] * t.nz) / 2);
			AircHydro.buoyancy(t, p, f);
			cut += f.cutBoxes;
			double v = 0, mx = 0, my = 0, mz = 0;
			for (AircBox b : t.envelope) {
				double lo = AircHydro.lowest(b, p);
				AircClip.signed(b.sx(), b.sy(), b.sz(), p.ux, p.uy, p.uz, -lo, s);
				v += s[0];
				mx += s[0] * b.x0 + s[1];
				my += s[0] * b.y0 + s[2];
				mz += s[0] * b.z0 + s[3];
			}
			double scale = Math.max(1, t.envelopeVolume());
			worst = Math.max(worst, Math.abs(v - f.dispVol) / scale);
			worst = Math.max(worst, Math.abs(mx - f.dispMx) / (scale * t.nx));
			worst = Math.max(worst, Math.abs(my - f.dispMy) / (scale * t.ny));
			worst = Math.max(worst, Math.abs(mz - f.dispMz) / (scale * t.nz));
		}
		check(worst <= 1.0e-9 && cut > 0, "4.7c the tree's displaced volume and moments equal the box-by-box sum (200 hulls x poses, worst " + worst + ")");
	}

	/** The level of a pool of several boxes: volume(level(v)) = v from any warm start, at any attitude. */
	static void poolLevelRoundTrip() {
		Hull hf = new Hull(22, 10, 22).fill(0, 0, 0, 22, 10, 22, true);
		for (int layer = 0; layer < 8; layer++) hf.fill(1, 1 + layer, 8 - layer, 21, 2 + layer, 14 + layer, false);
		Hull hp = new Hull(22, 8, 22).shell(0, 0, 0, 22, 8, 22).fill(10, 1, 10, 12, 7, 12, true);
		Random r = new Random(77);
		double[] s = new double[AircClip.SLOTS];
		double worst = 0, worstWeight = 0;
		boolean finite = true, inside = true, weightOk = true;
		AircForce fw = new AircForce();
		for (AircTopology t : new AircTopology[]{AircSegmenter.run(hf.grid()), AircSegmenter.run(hp.grid())}) {
			double full = t.poolVolume[0];
			for (int c = 0; c < 600; c++) {
				double[] n = randomNormal(r, c % 4);
				AircPose p = new AircPose(n[0], n[1], n[2], r.nextDouble());
				double frac = c % 5 == 0 ? 1.0e-7 * (1 + r.nextInt(1000)) : c % 5 == 1 ? 1 - 1.0e-7 * (1 + r.nextInt(1000)) : r.nextDouble();
				double lo = AircHydro.poolBottom(t, 0, p), hi = AircHydro.poolTop(t, 0, p);
				double guess = c % 3 == 0 ? lo + (hi - lo) * 1.0e-9 : c % 3 == 1 ? hi - (hi - lo) * 1.0e-9 : Double.NaN;
				double eta = AircHydro.poolLevel(t, 0, p, full * frac, guess, s);
				if (!Double.isFinite(eta)) {
					finite = false;
					continue;
				}
				inside &= eta >= lo - 1.0e-9 && eta <= hi + 1.0e-9;
				AircHydro.poolVolumeAt(t, 0, p, eta, s);
				worst = Math.max(worst, Math.abs(s[AircClip.VOL] - full * frac) / full);
				// the water weight from the same stale warm start: the same water, the centroid of the boxes cut at that level
				double mx = 0, my = 0, mz = 0, v = 0;
				for (int u : t.poolUnits[0]) {
					AircBox b = t.units[u];
					double blo = AircHydro.lowest(b, p) - p.h0;
					if (eta <= blo) continue;
					AircClip.signed(b.sx(), b.sy(), b.sz(), p.ux, p.uy, p.uz, eta - blo, s);
					v += s[0];
					mx += s[0] * b.x0 + s[1];
					my += s[0] * b.y0 + s[2];
					mz += s[0] * b.z0 + s[3];
				}
				double[] cache = {Double.isNaN(guess) ? 0 : guess - lo};
				AircHydro.floodWeight(t, new double[]{full * frac}, p, cache, fw);
				double k = full * frac / v, scale = full * frac * Math.max(t.nx, Math.max(t.ny, t.nz));
				if (!Double.isFinite(fw.waterMx + fw.waterMy + fw.waterMz + cache[0])) weightOk = false;
				else worstWeight = Math.max(worstWeight, (Math.abs(fw.waterMx - k * mx) + Math.abs(fw.waterMy - k * my) + Math.abs(fw.waterMz - k * mz)) / scale);
				weightOk &= Math.abs(fw.waterVol - full * frac) <= 1.0e-12 * full;
			}
		}
		System.out.println("INFO pool level round trip (15-box flared tank, 4-box pillar tank, any attitude): worst volume error " + worst + " of the pool");
		check(finite && inside, "4.3 the pool level solve returns a finite level inside the pool from any warm start");
		check(worst <= 1.0e-8, "4.3 pool volume(level(v)) = v to 1e-8 of the pool (1200 cases)");
		System.out.println("INFO water weight from stale warm starts: worst moment difference " + worstWeight);
		check(weightOk && worstWeight <= 1.0e-7, "4.3 the water weight of a pool (its own solve) is finite from any warm start and has the centroid of the boxes cut at the pool's level");
	}

	// ---------------------------------------------------------------- rooms: openings in every direction, a real hull

	/** Openings between pools (and to the sea): {count, total area}. */
	static int[] between(AircTopology t) {
		int n = 0, a = 0;
		for (AircPortal p : t.portals) if (!t.internal(p)) {
			n++;
			a += p.area();
		}
		return new int[]{n, a};
	}

	static int pool(AircTopology t, int x, int y, int z) {
		int u = unit(t, x, y, z);
		return u < 0 ? u : t.unitPool[u];
	}

	/** All cells of the block range are interior and of one pool: that pool, else -9. */
	static int onePool(AircTopology t, int x0, int y0, int z0, int x1, int y1, int z1) {
		int q = pool(t, x0, y0, z0);
		for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) if (pool(t, x, y, z) != q || q < 0) return -9;
		return q;
	}

	static void roomsAndThroats() {
		// two rooms 5 x 4 x 5 either side of a wall across x; the doorway against the side wall (z = 1), in the middle, at the ceiling
		for (int[] door : new int[][]{{1, 1}, {3, 1}, {5, 3}}) {
			Hull h = new Hull(13, 6, 7).shell(0, 0, 0, 13, 6, 7).fill(6, 1, 1, 7, 5, 6, true).fill(6, door[1], door[0], 7, door[1] + 2, door[0] + 1, false);
			AircTopology t = AircSegmenter.run(h.grid());
			int a = onePool(t, 1, 1, 1, 6, 5, 6), b = onePool(t, 7, 1, 1, 12, 5, 6);
			int[] bt = between(t);
			check(t.pools() == 2 && a >= 0 && b >= 0 && a != b && bt[0] == 1 && bt[1] == 2, "4.4g doorway at z=" + door[0] + " y=" + door[1] + " in a wall across x: each room one pool, one opening of area 2 between them");
			expectInvariants("4.4g door " + door[0] + "," + door[1], h, t);
		}
		// the same two rooms either side of a wall across z
		Hull hz = new Hull(7, 6, 13).shell(0, 0, 0, 7, 6, 13).fill(1, 1, 6, 6, 5, 7, true).fill(3, 1, 6, 4, 3, 7, false);
		AircTopology tz = AircSegmenter.run(hz.grid());
		int za = onePool(tz, 1, 1, 1, 6, 5, 6), zb = onePool(tz, 1, 1, 7, 6, 5, 12);
		check(tz.pools() == 2 && za >= 0 && zb >= 0 && za != zb && between(tz)[0] == 1 && between(tz)[1] == 2, "4.4g doorway in a wall across z: each room one pool, one opening of area 2");
		expectInvariants("4.4g door across z", hz, tz);
		// two decks, a 1x1 hatch in the deck between them
		Hull hd = new Hull(9, 10, 8).shell(0, 0, 0, 9, 10, 8).fill(1, 4, 1, 8, 5, 7, true).set(4, 4, 3, false);
		AircTopology td = AircSegmenter.run(hd.grid());
		int da = onePool(td, 1, 1, 1, 8, 4, 7), db = onePool(td, 1, 5, 1, 8, 9, 7);
		check(td.pools() == 2 && da >= 0 && db >= 0 && da != db && between(td)[0] == 1 && between(td)[1] == 1, "4.4g hatch 1x1 in a deck: the two decks are two pools, one opening of area 1");
		expectInvariants("4.4g hatch", hd, td);
		// a room, a doorway, a small cabin (2 wide), a doorway, a room, all in a line: the cabin is a room of its own, not part of the doorways
		Hull hk = new Hull(19, 6, 7).shell(0, 0, 0, 19, 6, 7).fill(6, 1, 1, 7, 5, 6, true).fill(10, 1, 1, 11, 5, 6, true).fill(7, 1, 1, 10, 5, 3, true).fill(7, 1, 5, 10, 5, 6, true)
				.fill(6, 1, 3, 7, 3, 4, false).fill(10, 1, 3, 11, 3, 4, false);
		AircTopology tk = AircSegmenter.run(hk.grid());
		int ka = onePool(tk, 1, 1, 1, 6, 5, 6), kb = onePool(tk, 7, 1, 3, 10, 5, 5), kc = onePool(tk, 11, 1, 1, 18, 5, 6);
		check(tk.pools() == 3 && ka >= 0 && kb >= 0 && kc >= 0 && ka != kb && kb != kc && ka != kc && between(tk)[0] == 2 && between(tk)[1] == 4,
				"4.4g a cabin between two doorways in a line is its own pool: three pools, two openings of area 2");
		// a wide low doorway (3 wide, 2 high) between two rooms 5 wide and 4 high: an opening of 6 cells
		Hull hw = new Hull(13, 6, 7).shell(0, 0, 0, 13, 6, 7).fill(6, 1, 1, 7, 5, 6, true).fill(6, 1, 2, 7, 3, 5, false);
		AircTopology tw = AircSegmenter.run(hw.grid());
		check(tw.pools() == 2 && onePool(tw, 1, 1, 1, 6, 5, 6) >= 0 && onePool(tw, 7, 1, 1, 12, 5, 6) >= 0 && between(tw)[0] == 1 && between(tw)[1] == 6,
				"4.4g a doorway 3 wide and 2 high: two pools, one opening of area 6");
		// a big room and a small one: the doorway's cells belong to the big one
		Hull hb = new Hull(13, 6, 7).shell(0, 0, 0, 13, 6, 7).fill(8, 1, 1, 9, 5, 6, true).fill(8, 1, 3, 9, 3, 4, false);
		AircTopology tb = AircSegmenter.run(hb.grid());
		check(tb.pools() == 2 && pool(tb, 8, 1, 3) == pool(tb, 2, 2, 2) && pool(tb, 8, 1, 3) != pool(tb, 10, 2, 2), "4.4g a doorway joins the larger of its two rooms");
		// a passage 2 x 2 and 70 long (over the box length cap) between two rooms: still two pools, an opening of area 4
		Hull hc = new Hull(84, 6, 7).fill(0, 0, 0, 84, 6, 7, true).fill(1, 1, 1, 6, 5, 6, false).fill(76, 1, 1, 83, 5, 6, false).fill(6, 1, 3, 76, 3, 5, false);
		AircTopology tc = AircSegmenter.run(hc.grid());
		int ca = onePool(tc, 1, 1, 1, 6, 5, 6), cb = onePool(tc, 76, 1, 1, 83, 5, 6);
		check(tc.pools() == 2 && ca >= 0 && cb >= 0 && ca != cb && between(tc)[0] == 1 && between(tc)[1] == 4 && pool(tc, 40, 1, 3) == cb, "4.4g a long passage between two rooms: two pools, the passage in the larger, an opening of its cross-section");
		expectInvariants("4.4g passage", hc, tc);
		// a slanted room (every row one cell further along x) is one room
		Hull hs = new Hull(22, 6, 12).fill(0, 0, 0, 22, 6, 12, true);
		for (int row = 0; row < 8; row++) hs.fill(1 + row, 1, 2 + row, 11 + row, 5, 3 + row, false);
		AircTopology ts = AircSegmenter.run(hs.grid());
		check(ts.pools() == 1 && ts.units.length >= 8 && between(ts)[0] == 0, "4.4 a slanted room (8 staggered rows): " + ts.units.length + " units, one pool, no opening");
		expectInvariants("4.4 slanted room", hs, ts);
		// the far room half full: the same stability whichever way the hull lies
		double[] gm = new double[2];
		for (int lie = 0; lie < 2; lie++) {
			Hull h = lie == 0 ? new Hull(26, 8, 12).shell(0, 0, 0, 26, 8, 12).fill(13, 1, 1, 14, 7, 11, true).fill(13, 1, 5, 14, 3, 6, false)
					: new Hull(12, 8, 26).shell(0, 0, 0, 12, 8, 26).fill(1, 1, 13, 11, 7, 14, true).fill(5, 1, 13, 6, 3, 14, false);
			AircTopology t = AircSegmenter.run(h.grid());
			int far = lie == 0 ? pool(t, 20, 2, 2) : pool(t, 2, 2, 20);
			double[] water = new double[t.pools()];
			water[far] = 0.5 * t.poolVolume[far];
			AircStability st = lie == 0 ? new AircStability(t, water, 1000.0 * 26 * 12 * 2, P + 13, P + 3, P + 6, 1000, 0)
					: new AircStability(t, water, 1000.0 * 26 * 12 * 2, P + 6, P + 3, P + 13, 1000, 2);
			AircEquilibrium e = st.solve(null);
			gm[lie] = e.converged ? st.gm(e) : Double.NaN;
		}
		System.out.println("INFO two-room barge, far room half full: GM lying along x " + gm[0] + ", along z " + gm[1]);
		check(Math.abs(gm[0] - gm[1]) <= 1.0e-6, "4.4g the same hull turned a quarter turn has the same GM (rooms do not depend on the scan direction)");
	}

	static void shipGroundTruth() {
		AircTestShips ship = AircTestShips.ship(300, 40, 50, 12);
		AircGrid g = ship.grid;
		AircTopology t = AircSegmenter.run(g);
		// the physical rooms: the interior without the doorway and hatch cells, by flood fill
		int n = g.cells();
		boolean[] open = new boolean[n];
		for (int[] o : ship.openings) open[g.index(o[0] + P, o[1] + P, o[2] + P)] = true;
		int[] roomOf = new int[n];
		Arrays.fill(roomOf, -1);
		int rooms = 0;
		int[] stack = new int[n];
		for (int s = 0; s < n; s++) {
			if (t.cellUnit[s] < 0 || open[s] || roomOf[s] >= 0) continue;
			int sp = 0;
			stack[sp++] = s;
			roomOf[s] = rooms;
			while (sp > 0) {
				int i = stack[--sp];
				int x = i % g.nx, tt = i / g.nx, z = tt % g.nz, y = tt / g.nz;
				int[] nb = {x > 0 ? i - 1 : -1, x < g.nx - 1 ? i + 1 : -1, z > 0 ? i - g.nx : -1, z < g.nz - 1 ? i + g.nx : -1, y > 0 ? i - g.nx * g.nz : -1, y < g.ny - 1 ? i + g.nx * g.nz : -1};
				for (int j : nb) if (j >= 0 && t.cellUnit[j] >= 0 && !open[j] && roomOf[j] < 0) {
					roomOf[j] = rooms;
					stack[sp++] = j;
				}
			}
			rooms++;
		}
		// every room in one pool, no pool in two rooms
		int[] poolOfRoom = new int[rooms], roomOfPool = new int[t.pools()];
		Arrays.fill(poolOfRoom, -1);
		Arrays.fill(roomOfPool, -1);
		int split = 0, merged = 0;
		for (int i = 0; i < n; i++) {
			if (roomOf[i] < 0) continue;
			int q = t.unitPool[t.cellUnit[i]], r = roomOf[i];
			if (poolOfRoom[r] < 0) poolOfRoom[r] = q;
			else if (poolOfRoom[r] != q && poolOfRoom[r] != -2) {
				poolOfRoom[r] = -2;
				split++;
			}
			if (roomOfPool[q] < 0) roomOfPool[q] = r;
			else if (roomOfPool[q] != r && roomOfPool[q] != -2) {
				roomOfPool[q] = -2;
				merged++;
			}
		}
		// the openings: groups of doorway / hatch cells; each leaves one orifice of its cross-section (2 cells)
		int groups = 0;
		boolean[] seen = new boolean[n];
		for (int[] o : ship.openings) {
			int s = g.index(o[0] + P, o[1] + P, o[2] + P);
			if (seen[s] || t.cellUnit[s] < 0) continue;
			groups++;
			int sp = 0;
			stack[sp++] = s;
			seen[s] = true;
			while (sp > 0) {
				int i = stack[--sp];
				for (int j : new int[]{i - 1, i + 1, i - g.nx, i + g.nx, i - g.nx * g.nz, i + g.nx * g.nz}) if (j >= 0 && j < n && open[j] && !seen[j]) {
					seen[j] = true;
					stack[sp++] = j;
				}
			}
		}
		int[] bt = between(t);
		System.out.println("INFO ship A: " + rooms + " physical rooms, " + t.pools() + " pools, " + t.units.length + " units; rooms split " + split + ", pools over two rooms " + merged
				+ "; " + groups + " doorways and hatches, openings between pools or to the sea " + bt[0] + " of area " + bt[1]);
		check(split == 0 && merged == 0 && t.pools() == rooms, "4.4 ship A (curved hull, 12 bulkheads, 2 decks): every physical room is exactly one pool");
		check(bt[1] == 2 * groups, "4.4 ship A: the openings between pools add up to the doorways' and hatches' cross-sections (" + bt[1] + " = 2 x " + groups + ")");
	}

	// ---------------------------------------------------------------- AIRC-3a / 4a: the sea's plane through a box; which pools the sea reaches

	static void dryCabins() {
		// the polygon a level plane cuts from a box of a ship lying anyhow, against the clip kernel's own cut area (another method)
		Random r = new Random(77);
		double worst = 0, off = 0;
		int cuts = 0;
		double[] poly = new double[18], corner = new double[24], angle = new double[6], out = new double[AircClip.SLOTS];
		for (int k = 0; k < 4000; k++) {
			double a = (r.nextDouble() - 0.5) * 2.4, b = (r.nextDouble() - 0.5) * 2.4, c = r.nextDouble() * 6.28;
			// rotation = turn about y, then heel about x, then trim about z
			double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b), cc = Math.cos(c), sc = Math.sin(c);
			double[][] ry = {{cc, 0, sc}, {0, 1, 0}, {-sc, 0, cc}}, rx = {{1, 0, 0}, {0, ca, -sa}, {0, sa, ca}}, rz = {{cb, -sb, 0}, {sb, cb, 0}, {0, 0, 1}};
			double[][] m3 = mul(rz, mul(rx, ry));
			double[] m = {m3[0][0], m3[0][1], m3[0][2], r.nextDouble() * 9, m3[1][0], m3[1][1], m3[1][2], r.nextDouble() * 9, m3[2][0], m3[2][1], m3[2][2], r.nextDouble() * 9};
			int ox = r.nextInt(50) - 25, oy = r.nextInt(50) - 25, oz = r.nextInt(50) - 25;
			AircBox box = new AircBox(r.nextInt(9), r.nextInt(9), r.nextInt(9), 9 + 1 + r.nextInt(8), 9 + 1 + r.nextInt(8), 9 + 1 + r.nextInt(8));
			// a height somewhere within the box's own span
			double px = ox + (box.x0 + box.x1) * 0.5, py = oy + (box.y0 + box.y1) * 0.5, pz = oz + (box.z0 + box.z1) * 0.5;
			double mid = m[4] * px + m[5] * py + m[6] * pz + m[7], span = AircClip.span(box.sx(), box.sy(), box.sz(), m[4], m[5], m[6]);
			double h = mid + (r.nextDouble() - 0.5) * span * 1.2;
			int n = AircWaterline.cut(m, ox, oy, oz, box, h, poly, corner, angle);
			double d = h - m[7] - (m[4] * (ox + box.x0) + m[5] * (oy + box.y0) + m[6] * (oz + box.z0));
			// (the kernel measures the plane from the box's lowest corner along the normal)
			d -= Math.min(0, m[4] * box.sx()) + Math.min(0, m[5] * box.sy()) + Math.min(0, m[6] * box.sz());
			AircClip.signed(box.sx(), box.sy(), box.sz(), m[4], m[5], m[6], d, out);
			double area = n == 0 ? 0 : AircWaterline.area(poly, n);
			worst = Math.max(worst, Math.abs(area - out[AircClip.AREA]) / (1 + out[AircClip.AREA]));
			if (n > 0) cuts++;
			// every corner where it belongs: on the plane, and (taken back into the ship: the map is a rotation and a shift) on
			// an edge of the box, that is on two of its faces and within the third pair
			for (int v = 0; v < n; v++) {
				double wx = poly[3 * v] - m[3], wy = poly[3 * v + 1] - m[7], wz = poly[3 * v + 2] - m[11];
				double lx = m[0] * wx + m[4] * wy + m[8] * wz - ox, ly = m[1] * wx + m[5] * wy + m[9] * wz - oy, lz = m[2] * wx + m[6] * wy + m[10] * wz - oz;
				double fx = Math.min(Math.abs(lx - box.x0), Math.abs(lx - box.x1)), fy = Math.min(Math.abs(ly - box.y0), Math.abs(ly - box.y1)), fz = Math.min(Math.abs(lz - box.z0), Math.abs(lz - box.z1));
				double outside = Math.max(Math.max(Math.max(box.x0 - lx, lx - box.x1), Math.max(box.y0 - ly, ly - box.y1)), Math.max(box.z0 - lz, lz - box.z1));
				// the two smallest of the three distances to a pair of faces
				double twoFaces = Math.max(Math.min(fx, fy), Math.min(Math.max(fx, fy), fz));
				off = Math.max(off, Math.max(Math.abs(poly[3 * v + 1] - h), Math.max(twoFaces, outside)));
			}
		}
		System.out.println("INFO a level plane through a box: " + cuts + " cuts of 4000, worst area error against the clip kernel " + worst + ", corners off the plane or off the box's edges by at most " + off);
		check(cuts > 2500 && worst < 1e-9 && off < 1e-9, "AIRC-4 the polygon a level plane cuts from a box of a ship lying anyhow has the area the clip kernel gives, and each corner of it lies on the plane and on an edge of the box (4000 poses, 1e-9)");
	}

	static double[][] mul(double[][] a, double[][] b) {
		double[][] c = new double[3][3];
		for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) c[i][j] += a[i][k] * b[k][j];
		return c;
	}

	// ---------------------------------------------------------------- kernel paths at their borders, the pose from a quaternion

	static void kernelPathsAndPose() {
		Random r = new Random(31);
		double[] out = new double[AircClip.SLOTS], lo = new double[4], hi = new double[4];
		// a corner cut (never a column) with one axis going nearly level: the Gauss path below the threshold, the eight-term form above
		double jump = 0, exactErr = 0, wedge = 0;
		for (int c = 0; c < 2000; c++) {
			double sx = 2 + r.nextInt(30), sy = 2 + r.nextInt(30), sz = 2 + r.nextInt(30);
			double az = 0.2 + 0.5 * r.nextDouble(), frac = 0.1 + 0.8 * r.nextDouble();
			for (int side = 0; side < 2; side++) {
				double tau = AircClip.DEGENERATE * (side == 0 ? 0.999 : 1.001);
				// hx = tau * span with span ~ hy + hz + hx
				double ay = 1, hyz = ay * sy + az * sz, hx = tau * hyz / (1 - tau), ax = hx / sx;
				double l = Math.sqrt(ax * ax + ay * ay + az * az), nx = ax / l, ny = ay / l, nz = az / l;
				double d = frac * (nx * sx + nz * sz);
				AircClip.low(sx, sy, sz, nx, ny, nz, d, out);
				double[] ref = exact(sx, sy, sz, nx, ny, nz, d);
				double[] keep = side == 0 ? lo : hi;
				System.arraycopy(out, 0, keep, 0, 4);
				for (int i = 0; i < 4; i++) exactErr = Math.max(exactErr, Math.abs(out[i] - ref[i]) / Math.max(1.0e-300, Math.abs(ref[i])));
			}
			for (int i = 0; i < 4; i++) jump = Math.max(jump, Math.abs(hi[i] - lo[i]) / Math.max(1.0e-300, Math.abs(hi[i])));
		}
		System.out.println("INFO corner cuts across the nearly-level threshold: jump " + jump + " and error against the exact form " + exactErr + " (relative to the cut itself)");
		check(jump <= 2.0e-3 && exactErr <= 1.0e-5, "4.2 a corner cut is continuous where the Gauss path hands over to the eight-term form, and both are right");
		// the wedge through the Gauss path: a corner cut with a slope of 1e-9 .. 1e-5 along x; the centroid's shift off mid-length
		for (double slope : new double[]{1.0e-9, 1.0e-8, 1.0e-7, 1.0e-6, 1.0e-5}) {
			double sx = 20, sy = 10, sz = 8, ax = slope, ay = 1, az = 0.4, l = Math.sqrt(ax * ax + ay * ay + az * az);
			double d = 0.6 * (az / l) * sz;
			AircClip.low(sx, sy, sz, ax / l, ay / l, az / l, d, out);
			double[] ref = exact(sx, sy, sz, ax / l, ay / l, az / l, d);
			double got = out[1] / out[0] - sx / 2, want = ref[1] / ref[0] - sx / 2;
			wedge = Math.max(wedge, Math.abs(got - want) / Math.abs(want));
		}
		System.out.println("INFO wedge through the Gauss path (slopes 1e-9 .. 1e-5): worst relative error of the centroid's shift " + wedge);
		check(wedge <= 1.0e-4, "4.7b the nearly-level path keeps the wedge: the centroid's shift along a slope of 1e-9 is right to 1e-4");
		// kinks of the lower-dimensional form inside the sliver of the nearly level axis
		double kinkV = 0, kinkM = 0;
		for (int c = 0; c < 3000; c++) {
			double sx = 1 + r.nextInt(40), sy = 1 + r.nextInt(40), sz = 1 + r.nextInt(40);
			double az = 0.05 + r.nextDouble(), ay = 1, ax = Math.pow(10, -9 + 5 * r.nextDouble());
			double l = Math.sqrt(ax * ax + ay * ay + az * az), nx = ax / l, ny = ay / l, nz = az / l;
			double hx = nx * sx, hy = ny * sy, hz = nz * sz;
			double[] kinks = {hy, hz, hy + hz, 0};
			double d = kinks[c % 3] + hx * r.nextDouble();
			if (!(d > 0) || d >= hx + hy + hz) continue;
			AircClip.low(sx, sy, sz, nx, ny, nz, d, out);
			double[] ref = exact(sx, sy, sz, nx, ny, nz, d);
			double full = sx * sy * sz;
			kinkV = Math.max(kinkV, Math.abs(out[0] - ref[0]) / full);
			kinkM = Math.max(kinkM, Math.max(Math.abs(out[1] - ref[1]) / (full * sx), Math.max(Math.abs(out[2] - ref[2]) / (full * sy), Math.abs(out[3] - ref[3]) / (full * sz))));
		}
		System.out.println("INFO a kink of the cut inside the nearly level sliver: volume " + kinkV + " moments " + kinkM + " of the box");
		check(kinkV <= 1.0e-5 && kinkM <= 1.0e-5, "4.1 with a kink of the cut inside the sliver of a nearly level axis: volume and moments to 1e-5 of the box");
		// AircPose.ofQuaternion against rotating the point
		double worst = 0;
		for (int c = 0; c < 2000; c++) {
			double qx = r.nextGaussian(), qy = r.nextGaussian(), qz = r.nextGaussian(), qw = r.nextGaussian(), l = Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
			qx /= l;
			qy /= l;
			qz /= l;
			qw /= l;
			double cx = r.nextDouble() * 50, cy = r.nextDouble() * 20, cz = r.nextDouble() * 30, worldY = 40 + r.nextDouble() * 40, seaY = 62.875;
			AircPose p = AircPose.ofQuaternion(qx, qy, qz, qw, cx, cy, cz, worldY, seaY);
			double px = r.nextDouble() * 50, py = r.nextDouble() * 20, pz = r.nextDouble() * 30;
			// v' = v + 2 q_v x (q_v x v + w v): the world y of the rotated offset
			double vx = px - cx, vy = py - cy, vz = pz - cz;
			double tx = qy * vz - qz * vy + qw * vx, ty = qz * vx - qx * vz + qw * vy, tz = qx * vy - qy * vx + qw * vz;
			double ry = vy + 2 * (qz * tx - qx * tz);
			worst = Math.max(worst, Math.abs(p.height(px, py, pz) - (ry + worldY - seaY)));
		}
		check(worst <= 1.0e-10, "4.x the pose from a ship-to-world quaternion gives the world height of every hull point (worst " + worst + ")");
	}

	// ---------------------------------------------------------------- stability beyond the upright cases

	static void capsizeAndLimits() {
		final double rho = 1000;
		// a tall narrow homogeneous box (relative density 0.25) cannot stay upright: it rests on its side, level fore and aft
		for (int[] dims : new int[][]{{26, 12, 10}, {26, 30, 10}}) {
			int L = dims[0], D = dims[1], B = dims[2];
			Hull h = new Hull(L, D, B).fill(0, 0, 0, L, D, B, true);
			AircTopology t = AircSegmenter.run(h.grid());
			AircStability st = new AircStability(t, new double[0], 0.25 * rho * L * D * B, P + L / 2.0, P + D / 2.0, P + B / 2.0, rho, 0);
			AircEquilibrium e = st.solve(null);
			double[] rr = new double[3];
			st.residual(e.height, e.heel, e.trim, rr);
			System.out.println("INFO box " + L + "x" + D + "x" + B + " at a quarter of water's density: " + e);
			check(e.converged && e.stable && !e.exhausted && Math.abs(Math.abs(e.heel) - Math.PI / 2) < 1.0e-6 && Math.abs(e.trim) < 1.0e-6 && e.capsized
					&& Math.abs(rr[0]) < 1.0e-8 && Math.abs(rr[1]) < 1.0e-8 && Math.abs(rr[2]) < 1.0e-8, "4.8 a tall narrow box " + D + " deep " + B + " wide rests on its side, level, with no torque left");
		}
		// a slab standing on its long edge, thin fore and aft (10 long, 30 deep, 26 wide): it falls over by trim, not by heel
		{
			Hull h = new Hull(10, 30, 26).fill(0, 0, 0, 10, 30, 26, true);
			AircTopology t = AircSegmenter.run(h.grid());
			AircStability st = new AircStability(t, new double[0], 0.25 * rho * 10 * 30 * 26, P + 5, P + 15, P + 13, rho, 0);
			AircEquilibrium e = st.solve(null);
			System.out.println("INFO slab 10x30x26 at a quarter of water's density: " + e);
			// at a trim of 90 degrees heel and trim are no longer two different turns: the search does not settle there and says so
			check(Math.abs(e.heel) < Math.toRadians(80) && Math.abs(e.trim) > Math.toRadians(80) && e.capsized,
					"4.8 a hull that falls on its end by trim (its heel under 80 degrees) is reported capsized");
		}
		// ship-like boxes with any centre of gravity: an answer every time (a stable attitude, or the limit reported), within the limit
		Random r = new Random(8);
		int cases = 300, answered = 0, exhausted = 0, wrong = 0, maxEvals = 0, capsized = 0;
		for (int c = 0; c < cases; c++) {
			int D = 6 + r.nextInt(8), B = (int) Math.ceil(D / 0.8) + r.nextInt(8), L = 3 * B;
			Hull h = new Hull(L, D, B).fill(0, 0, 0, L, D, B, true);
			AircTopology t = AircSegmenter.run(h.grid());
			double T = D * (0.2 + 0.6 * r.nextDouble()), KG = D * r.nextDouble();
			AircStability st = new AircStability(t, new double[0], rho * L * B * T, P + L / 2.0, P + KG, P + B / 2.0, rho, 0);
			AircEquilibrium e = st.solve(null);
			maxEvals = Math.max(maxEvals, e.evaluations);
			if (e.exhausted) exhausted++;
			else if (e.converged && e.stable) {
				answered++;
				if (e.capsized) capsized++;
				double[] rr = new double[3];
				st.residual(e.height, e.heel, e.trim, rr);
				if (Math.abs(rr[0]) > 1.0e-7 || Math.abs(rr[1]) > 1.0e-7 || Math.abs(rr[2]) > 1.0e-7) wrong++;
			} else wrong++;
		}
		System.out.println("INFO " + cases + " ship-like boxes with any centre of gravity: " + answered + " at rest (" + capsized + " of them past 80 degrees), " + exhausted
				+ " at the evaluation limit, " + wrong + " wrong; most evaluations " + maxEvals);
		check(wrong == 0 && exhausted == 0 && maxEvals <= AircStability.MAX_EVALUATIONS + 400, "4.8 every ship-like box gets a rest attitude with no force or torque left, within the evaluation limit");
		// the righting arm at a large heel against a hand-made balance (the height re-solved at constant displacement)
		int L = 24, D = 8, B = 10;
		Hull h = new Hull(L, D, B).fill(0, 0, 0, L, D, B, true);
		AircTopology t = AircSegmenter.run(h.grid());
		double mass = rho * L * B * 3.0, KG = 2.5, cx = P + L / 2.0, cy = P + KG, cz = P + B / 2.0;
		AircStability st = new AircStability(t, new double[0], mass, cx, cy, cz, rho, 0);
		AircEquilibrium e = st.solve(null);
		double worst = 0;
		AircForce f = new AircForce();
		for (double deg : new double[]{20, 35, 50, -35}) {
			double th = Math.toRadians(deg), a = -40, b = 40;
			for (int i = 0; i < 200; i++) {
				double m = 0.5 * (a + b);
				AircHydro.buoyancy(t, AircPose.ofAngles(th, 0, 0, cx, cy, cz, m), f);
				if (rho * f.dispVol > mass) a = m;
				else b = m;
			}
			AircPose p = AircPose.ofAngles(th, 0, 0, cx, cy, cz, 0.5 * (a + b));
			AircHydro.buoyancy(t, p, f);
			// the horizontal athwartships direction in ship axes: x cross up; the arm is the centre of buoyancy's offset along it
			double by = f.dispMy / f.dispVol - cy, bz = f.dispMz / f.dispVol - cz;
			double want = by * (-p.uz) + bz * p.uy;
			worst = Math.max(worst, Math.abs(st.gz(e, th) - want));
		}
		check(worst <= 1.0e-8, "4.8 the righting arm at 20, 35, 50 degrees (deck edge under, bottom out) equals the balance done by hand at the same displacement (worst " + worst + ")");
		// the reserve counts the water inside
		Hull hc = new Hull(L, D, B).shell(0, 0, 0, L, D, B);
		AircTopology tc = AircSegmenter.run(hc.grid());
		AircStability sw = new AircStability(tc, new double[]{100}, mass, cx, cy, cz, rho, 0);
		check(Math.abs(sw.reserve() - (rho * (L * D * B - 100) - mass)) < 1.0e-6, "4.8 the reserve of buoyancy is less by the water inside");
	}

	// ---------------------------------------------------------------- bad input never becomes NaN in the forces

	static void robustness() {
		// a bitmap without the free margin (a hollow box filling the whole grid) is refused, not read past its edge
		AircGrid tight = new AircGrid(8, 8, 8, 0, 0, 0);
		for (int y = 0; y < 8; y++) for (int z = 0; z < 8; z++) for (int x = 0; x < 8; x++) {
			tight.setBlock(x, y, z, x == 0 || y == 0 || z == 0 || x == 7 || y == 7 || z == 7);
		}
		boolean refused = false;
		try {
			AircSegmenter.run(tight);
		} catch (IllegalArgumentException e) {
			refused = true;
		}
		check(refused, "4.9 a bitmap with solid cells in its outer margin is refused");
		Hull h = new Hull(13, 6, 7).shell(0, 0, 0, 13, 6, 7).fill(6, 1, 1, 7, 5, 6, true);
		AircTopology t = AircSegmenter.run(h.grid());
		AircForce f = new AircForce();
		AircPose p = new AircPose(0.1, 1, 0.05, -4);
		boolean ok = t.pools() == 2;
		AircHydro.floodWeight(t, new double[]{Double.NaN, -5}, p, new double[2], f);
		ok &= f.waterVol == 0 && f.waterMx == 0;
		AircHydro.floodWeight(t, new double[]{1.0e9, Double.POSITIVE_INFINITY}, p, new double[2], f);
		ok &= Math.abs(f.waterVol - (t.poolVolume[0] + t.poolVolume[1])) < 1.0e-9 && Double.isFinite(f.waterMx + f.waterMy + f.waterMz);
		// a shorter or longer water array than the pools (a state of another topology) is not read past either end
		AircHydro.floodWeight(t, new double[]{3}, p, null, f);
		ok &= Math.abs(f.waterVol - 3) < 1.0e-12;
		AircHydro.floodWeight(t, new double[]{3, 4, 5, 6}, p, null, f);
		ok &= Math.abs(f.waterVol - 7) < 1.0e-12;
		// stale warm starts of any value
		double[] level = {Double.NaN, -1.0e30};
		AircHydro.floodWeight(t, new double[]{10, 20}, p, level, f);
		ok &= Math.abs(f.waterVol - 30) < 1.0e-12 && Double.isFinite(level[0]) && Double.isFinite(level[1]) && Double.isFinite(f.waterMx + f.waterMy + f.waterMz);
		// a warm-start array shorter than the pools (a state of an older topology), and no water at all
		for (int len = 0; len < 2; len++) {
			AircHydro.floodWeight(t, new double[]{10, 20}, p, new double[len], f);
			ok &= Math.abs(f.waterVol - 30) < 1.0e-12 && Double.isFinite(f.waterMx + f.waterMy + f.waterMz);
		}
		AircHydro.floodWeight(t, null, p, null, f);
		ok &= f.waterVol == 0 && f.waterMx == 0 && f.waterMy == 0 && f.waterMz == 0;
		check(ok, "4.x water volumes that are NaN, negative, infinite or over capacity, arrays of another length (water or warm starts), no array, stale warm starts: finite, clamped results");
		for (double far : new double[]{-1.0e12, 1.0e12}) {
			AircHydro.buoyancy(t, new AircPose(0.3, 1, -0.2, far), f);
			ok &= Double.isFinite(f.dispVol) && (far > 0 ? f.dispVol == 0 : Math.abs(f.dispVol - t.envelopeVolume()) < 1.0e-9);
		}
		check(ok, "4.x a hull far above or far below the sea displaces nothing or everything, finitely");
		int thrown = 0;
		for (double[] bad : new double[][]{{Double.NaN, 1, 0, 0}, {0, 0, 0, 0}, {0, 1, 0, Double.NaN}, {Double.POSITIVE_INFINITY, 1, 0, 0}}) {
			try {
				new AircPose(bad[0], bad[1], bad[2], bad[3]);
			} catch (IllegalArgumentException e) {
				thrown++;
			}
		}
		check(thrown == 4, "4.x a pose with a NaN, infinite or zero up vector is refused when it is made (never reaches the kernel)");
		AircPose scaled = new AircPose(0, 7, 0, -3);
		check(scaled.uy == 1 && scaled.h0 == -3, "4.x a pose's up vector is normalised");
	}

	// ---------------------------------------------------------------- 4.8 equilibrium and stability

	static void equilibriumAndStability() {
		final double rho = 1000;
		// a: a homogeneous solid box floats at draft = mass / (L B rho k)
		int L = 24, D = 8, B = 10;
		Hull h = new Hull(L, D, B).fill(0, 0, 0, L, D, B, true);
		AircTopology t = AircSegmenter.run(h.grid());
		double[] dry = new double[t.units.length];
		double cx = P + L / 2.0, cz = P + B / 2.0;
		boolean ok = true;
		for (double scale : new double[]{1, 2.5}) {
			for (double T = 1; T <= 6; T += 1.25) {
				double mass = rho * scale * L * B * T;
				AircStability st = new AircStability(t, dry, mass, cx, P + D / 2.0, cz, rho * scale, 0);
				AircEquilibrium e = st.solve(null);
				ok &= e.floats && e.converged && e.stable && Math.abs(e.height - (D / 2.0 - T)) < 1.0e-8 && Math.abs(e.heel) < 1.0e-8 && Math.abs(e.trim) < 1.0e-8
						&& Math.abs(e.displaced - L * B * T) < 1.0e-6 && Math.abs(e.reserve - rho * scale * L * B * (D - T)) < 1.0e-3;
			}
		}
		check(ok, "4.8a homogeneous box: draft = mass / (L B density), upright, reserve = the freeboard's volume (two buoyancy scales)");

		// b: box barge, GM = T/2 + B^2/(12T) - KG
		double worst = 0;
		for (double T = 2; T <= 5; T += 1) {
			for (double KG = 1; KG <= 5; KG += 2) {
				double gmWant = T / 2 + B * B / (12 * T) - KG;
				if (gmWant < 0.2) continue;
				AircStability st = new AircStability(t, dry, rho * L * B * T, cx, P + KG, cz, rho, 0);
				AircEquilibrium e = st.solve(null);
				ok &= e.converged && e.stable;
				worst = Math.max(worst, Math.abs(st.gm(e) - gmWant));
			}
		}
		System.out.println("INFO barge GM: worst error " + worst + " m");
		check(ok && worst <= 1.0e-3, "4.8b box barge: GM = T/2 + B^2/(12T) - KG within 1 mm");
		// the same hull lying along z
		Hull hz = new Hull(B, D, L).fill(0, 0, 0, B, D, L, true);
		AircTopology tz = AircSegmenter.run(hz.grid());
		AircStability sz = new AircStability(tz, new double[0], rho * L * B * 3, P + B / 2.0, P + 2, P + L / 2.0, rho, 2);
		AircEquilibrium ez = sz.solve(null);
		check(ez.converged && Math.abs(sz.gm(ez) - (1.5 + B * B / 36.0 - 2)) <= 1.0e-3, "4.8b the same barge lying along z (long axis 2)");

		// c: a tank with a free surface. Hull 24 x 8 x 10 with 1-cell plating all round, one tank inside 22 x 6 x 8.
		Hull hc = new Hull(L, D, B).shell(0, 0, 0, L, D, B);
		AircTopology tc = AircSegmenter.run(hc.grid());
		ok = tc.units.length == 1;
		double l = L - 2, b = B - 2, tankDepth = D - 2;
		double massShip = rho * L * B * 2.0, KGship = 3.0;
		double[] gmFs = new double[3];
		int idx = 0;
		for (double fill : new double[]{0.5, 0.25, 1.0}) {
			double w = l * b * tankDepth * fill, depth = tankDepth * fill;
			double[] water = {w};
			double V = massShip / rho + w, T = V / (L * B);
			double kgSys = (massShip * KGship + rho * w * (1 + depth / 2)) / (massShip + rho * w);
			double solid = T / 2 + B * B / (12 * T) - kgSys;
			double want = fill < 1 ? solid - l * b * b * b / (12 * V) : solid;
			AircStability st = new AircStability(tc, water, massShip, cx, P + KGship, cz, rho, 0);
			AircEquilibrium e = st.solve(null);
			double got = st.gm(e);
			gmFs[idx++] = got - want;
			System.out.println("INFO tank fill " + fill + ": draft " + T + " GM " + got + " want " + want + " (solid water would give " + solid + ")");
			ok &= e.converged && Math.abs(e.height - (KGship - T)) < 1.0e-7 && Math.abs(e.heel) < 1.0e-7;
			if (fill < 1) ok &= e.stable == (want > 0);
		}
		check(ok && Math.abs(gmFs[0]) <= 2.0e-3 && Math.abs(gmFs[1]) <= 2.0e-3, "4.8c half and quarter full tank: GM falls by l b^3 / (12 V), the free-surface correction, within 2 mm");
		check(Math.abs(gmFs[2]) <= 2.0e-3, "4.8c a full tank has no free-surface loss");
		double[] none = {0};
		AircStability stDry = new AircStability(tc, none, massShip, cx, P + KGship, cz, rho, 0);
		check(Math.abs(stDry.gm(stDry.solve(null)) - (1.0 + B * B / 24.0 - KGship)) <= 1.0e-3, "4.8c an empty tank has none either");

		// g: one tank the boxing cuts into several units (a pillar through it): the free surface is the whole tank's, not the pieces'
		Hull hp = new Hull(22, 8, 22).shell(0, 0, 0, 22, 8, 22).fill(10, 1, 10, 12, 7, 12, true);
		AircTopology tp = AircSegmenter.run(hp.grid());
		{
			double Lp = 22, Bp = 22, w = (400 - 4) * 3.0, massP = rho * Lp * Bp * 1.5, KGp = 2.0;
			double V = massP / rho + w, T = V / (Lp * Bp), kgSys = (massP * KGp + rho * w * (1 + 1.5)) / (massP + rho * w);
			double inertia = 20 * 20 * 20 * 20 / 12.0 - 2 * 2 * 2 * 2 / 12.0;
			double want = T / 2 + Bp * Bp / (12 * T) - kgSys - inertia / V;
			AircStability st = new AircStability(tp, new double[]{w}, massP, P + 11, P + KGp, P + 11, rho, 0);
			AircEquilibrium e = st.solve(null);
			double got = st.gm(e);
			System.out.println("INFO tank with a pillar: " + tp.units.length + " units in " + tp.pools() + " pool, GM " + got + " want " + want + " (frozen water " + (want + inertia / V) + ")");
			check(tp.units.length >= 4 && tp.pools() == 1, "4.8g a tank with a pillar through it: several units, one pool");
			check(e.converged && Math.abs(got - want) <= 2.0e-3, "4.8g ... and its free-surface loss is the whole tank's waterplane inertia / V, within 2 mm");
		}
		// h: a flared tank (6 wide at the bottom, 2 wider every layer, 20 long): strips one cell wide on both sides of a centre box
		Hull hf = new Hull(22, 10, 22).fill(0, 0, 0, 22, 10, 22, true);
		for (int layer = 0; layer < 8; layer++) hf.fill(1, 1 + layer, 8 - layer, 21, 2 + layer, 14 + layer, false);
		AircTopology tfl = AircSegmenter.run(hf.grid());
		{
			boolean okF = tfl.pools() == 1 && tfl.units.length == 15;
			double worstF = 0;
			for (int layer : new int[]{2, 5, 7}) {
				// water to the middle of this layer
				double w = 0, mom = 0;
				for (int j = 0; j <= layer; j++) {
					double width = 6 + 2 * j, depth = j < layer ? 1 : 0.5;
					w += 20 * width * depth;
					mom += 20 * width * depth * (1 + j + depth / 2);
				}
				double width = 6 + 2 * layer, Lf = 22, Bf = 22, massF = rho * Lf * Bf * 3.0, KGf = 3.0;
				double V = massF / rho + w, T = V / (Lf * Bf), kgSys = (massF * KGf + rho * mom) / (massF + rho * w);
				double want = T / 2 + Bf * Bf / (12 * T) - kgSys - 20 * width * width * width / (12 * V);
				AircStability st = new AircStability(tfl, new double[]{w}, massF, P + 11, P + KGf, P + 11, rho, 0);
				AircEquilibrium e = st.solve(null);
				okF &= e.converged && Math.abs(e.heel) < 1.0e-7;
				worstF = Math.max(worstF, Math.abs(st.gm(e) - want));
			}
			System.out.println("INFO flared tank: " + tfl.units.length + " units in " + tfl.pools() + " pool, worst GM error " + worstF + " m");
			check(okF && worstF <= 2.0e-3, "4.8h a flared tank (a centre box and 14 strips, one pool): the free-surface loss is l b^3 / (12 V) at the water's own width, within 2 mm");
		}

		// d: centre of mass off the centreline: tan(theta) (GM + BM tan^2/2) = offset (wall-sided)
		worst = 0;
		for (double off : new double[]{0.05, 0.2, -0.4}) {
			double T = 3, KG = 2.5, GM = T / 2 + B * B / (12 * T) - KG, BM = B * B / (12 * T);
			double tan = off / GM;
			for (int it = 0; it < 60; it++) tan -= (tan * GM + 0.5 * BM * tan * tan * tan - off) / (GM + 1.5 * BM * tan * tan);
			AircStability st = new AircStability(t, dry, rho * L * B * T, cx, P + KG, cz + off, rho, 0);
			AircEquilibrium e = st.solve(null);
			ok &= e.converged && e.stable;
			// the centre of mass to +z: the +z side goes down, a positive heel
			worst = Math.max(worst, Math.abs(e.heel - Math.atan(tan)));
		}
		System.out.println("INFO off-centre mass: worst heel error " + worst + " rad");
		check(ok && worst <= 1.0e-3, "4.8d off-centre mass: the heel solves tan (GM + BM tan^2 / 2) = offset within 1e-3 rad");
		check(worst <= 1.0e-7, "4.8d ... and in fact to 1e-7 rad");

		// e: too heavy to float
		AircStability heavy = new AircStability(t, dry, rho * L * B * D * 1.01, cx, P + 4, cz, rho, 0);
		AircEquilibrium eh = heavy.solve(null);
		check(!eh.floats && !eh.converged && eh.reserve < 0, "4.8e heavier than everything it can displace: reported as not floating, not as converged");

		// f: negative GM: the hull lolls at tan^2 = -2 GM / BM (wall-sided), and the upright crest is not reported as rest
		Hull hn = new Hull(L, 12, 6).fill(0, 0, 0, L, 12, 6, true);
		AircTopology tn = AircSegmenter.run(hn.grid());
		double Bn = 6, Tn = 6, BMn = Bn * Bn / (12 * Tn), KGn = Tn / 2 + BMn + 0.004, GMn = -0.004;
		AircStability sn = new AircStability(tn, new double[0], rho * L * Bn * Tn, cx, P + KGn, P + Bn / 2, rho, 0);
		AircEquilibrium en = sn.solve(null);
		double loll = Math.atan(Math.sqrt(-2 * GMn / BMn));
		System.out.println("INFO loll: heel " + Math.abs(en.heel) + " want " + loll + " " + en);
		check(en.converged && en.stable && Math.abs(Math.abs(en.heel) - loll) <= 1.0e-5, "4.8f negative GM: rests at the angle of loll, not on the unstable upright");
	}
}
