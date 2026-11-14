package com.yourname.radaraddon.parachute;

/**
 * PC-1 (user 11-10: "建模动画又要好看流畅 又要建模风格符合mc 但是又不能过于像素"): the shape of the square canopy at any moment,
 * as numbers - the renderer (ParachuteRenderer) and the web demo (tools/ai/build_parachute_demo.py) draw the same
 * thing from it. Pure (offline tests through javac).
 * <p>
 * Blocky in build, smooth in motion: {@link #CELLS} cells side by side along an arc over the jumper, each a pillow - an
 * airfoil section (round nose, thin tail, cambered) bulging between its ribs - drawn as a few flat-shaded strips, so it
 * reads as a Minecraft model from afar and as cloth up close, never a pixel staircase. Every part moves continuously:
 * <ul>
 * <li>pull ({@code deploy} 0..{@link #BAG_TICKS}): the bag leaves the jumper's back and rises on the stretching lines;</li>
 * <li>inflation (to {@link #FULL_TICKS}): the cells fill from the middle out, the arc opening, a small overshoot;</li>
 * <li>flight: slow breathing, the trailing edge fluttering; bank and pitch from the controls (the renderer);</li>
 * <li>{@code collapse} 0..1 (landed or cut away): the canopy loses its pressure, flattens, crumples and tips forward;
 * landed, it then settles ({@link #drape}) flat on the ground in front of the jumper ({@link #flat}), a few soft folds
 * in it - a sheet lying there, not a wall of ribs.</li>
 * </ul>
 * Canopy frame: origin at the jumper's shoulders (the risers' pivot), +y up, +z forward (the leading edge), +x the
 * jumper's left (as in MC: facing +z, +x is on the left). Blocks. Top-level class.
 */
public final class ParachuteShape {
	private ParachuteShape() {}

	public static final int CELLS = 9;
	/** Lines: from the shoulders to the canopy's underside. */
	public static final double LINE = 4.6;
	/** Half the arc the cells span (deg), the chord, the largest thickness, the camber (of the chord). */
	public static final double ARC = 38.0, CHORD = 2.6, THICK = 0.44, CAMBER = 0.045;
	/** The canopy sits a little ahead of the jumper. */
	public static final double FORWARD = 0.35;
	/** The shoulders above the feet (the risers' pivot). */
	public static final double SHOULDER = 1.45;
	/** Deploy timeline (ticks): the bag out by BAG_TICKS, inflation from INFLATE_FROM to FULL_TICKS. */
	public static final double BAG_TICKS = 6.0, INFLATE_FROM = 4.0, FULL_TICKS = 22.0;
	/** Inflation runs from the middle cell outward: an outer cell starts this much (of the inflation) later. */
	public static final double OUTWARD = 0.35;
	/** Lying on the ground: half its width (middle to the outer cells' centres) and how far ahead of the jumper it lies. */
	public static final double FLAT_HALF = 1.9, FLAT_Z = 2.6;
	/** Cell fields. */
	public static final int CX = 0, CY = 1, CZ = 2, ANGLE = 3, WIDTH = 4, CHORD_LEN = 5, THICKNESS = 6, FILL = 7, PHASE = 8, ACROSS = 9, CELL_SIZE = 10;

	private static final double TP_NORM;
	static {
		double best = 0;
		for (int i = 1; i < 1000; i++) {
			best = Math.max(best, rawThickness(i / 1000.0));
		}
		TP_NORM = best;
	}

	/** Position of cell i across the span: -1 (left end) .. 1 (right end). */
	public static double across(int i) {
		return (i - (CELLS - 1) / 2.0) / ((CELLS - 1) / 2.0);
	}

	/** How far the inflation is (0..1) at {@code deploy} ticks since the pull. */
	public static double inflation(double deploy) {
		return clamp((deploy - INFLATE_FROM) / (FULL_TICKS - INFLATE_FROM), 0.0, 1.0);
	}

	/** Cell i's own fill (0..1.07: a little overshoot), the middle first. */
	public static double fill(int i, double deploy) {
		double q = clamp((inflation(deploy) - OUTWARD * Math.abs(across(i))) / (1.0 - OUTWARD), 0.0, 1.0);
		return backOut(q);
	}

	/**
	 * Cell i at {@code deploy} ticks since the pull, {@code time} ticks of flight (breathing), {@code collapse} 0..1.
	 * Returns {cx, cy, cz, angle (deg, from straight up, + toward +x: the left), width, chord, thickness, fill, phase, across}.
	 */
	public static double[] cell(int i, double deploy, double time, double collapse) {
		double u = across(i), inf = inflation(deploy), e = fill(i, deploy);
		double c = smooth(clamp(collapse, 0.0, 1.0));
		double spread = 0.18 + 0.82 * cubicOut(inf);
		spread *= 1.0 + 0.45 * c;                                          // lying flat, it spreads out
		double r = lerp(LINE * 0.86, LINE, cubicOut(inf)) * (1.0 - 0.5 * c);
		double angle = u * ARC * spread;
		double a = Math.toRadians(angle);
		double width = r * Math.toRadians(2.0 * ARC / (CELLS - 1)) * spread * (0.42 + 0.58 * Math.min(1.0, e)) * 1.03;
		double breathe = 1.0 + 0.012 * Math.sin(time * 0.31 + i * 0.55) * Math.min(1.0, e);
		width *= breathe * (1.0 - 0.3 * c * (0.6 + 0.4 * Math.sin(i * 2.7 + 1.0)));
		double chord = CHORD * (0.55 + 0.45 * Math.min(1.0, e)) * (1.0 - 0.12 * c);
		double thick = THICK * Math.max(0.08, e) * (1.0 - 0.88 * c);
		return new double[] {r * Math.sin(a), r * Math.cos(a), FORWARD, angle, width, chord, thick, e, i * 1.3, u};
	}

	/**
	 * A point on cell {@code cell}'s skin: {@code span} -1 (its left rib) .. 1 (right rib), {@code x} 0 (leading edge) ..
	 * 1 (trailing edge), the top or the bottom skin; {@code time}: flight ticks (the trailing edge flutters). Canopy frame.
	 */
	public static double[] point(double[] cell, double span, double x, boolean top, double time) {
		double chord = cell[CHORD_LEN], thick = cell[THICKNESS];
		double tp = rawThickness(x) / TP_NORM;
		double pillow = 1.0 - span * span;
		double ly = CAMBER * chord * 4.0 * x * (1.0 - x);
		if (top) {
			ly += thick * tp * (0.62 + 0.16 * pillow);
		} else {
			ly -= thick * tp * (0.22 + 0.06 * pillow);
		}
		ly += 0.035 * Math.sin(time * 0.9 + cell[PHASE]) * x * x * Math.min(1.0, cell[FILL]);
		double lz = chord * (0.5 - x);
		double lx = span * cell[WIDTH] * 0.5;
		double a = Math.toRadians(cell[ANGLE]), ca = Math.cos(a), sa = Math.sin(a);
		// span along the arc's tangent, thickness along its radius, chord forward
		return new double[] {cell[CX] + lx * ca + ly * sa, cell[CY] - lx * sa + ly * ca, cell[CZ] + lz};
	}

	/** The bag while it is pulled ({@code deploy} < BAG_TICKS): its centre and size; null once the canopy is out. */
	public static double[] bag(double deploy) {
		if (deploy >= BAG_TICKS) {
			return null;
		}
		double k = cubicOut(clamp(deploy / BAG_TICKS, 0.0, 1.0));
		return new double[] {0.0, lerp(-0.15, LINE * 0.86, k), lerp(-0.32, FORWARD, k), 0.42 * (1.0 - 0.3 * k)};
	}

	/** The left (-1) or right (+1) riser end at the shoulders. */
	public static double[] riser(int side) {
		return new double[] {0.22 * side, 0.0, -0.05};
	}

	/** The vanilla player model as PlayerRenderer draws it: scaled 0.9375, the model's origin 1.501 over the feet. */
	static final double MODEL_SCALE = 0.9375, MODEL_LIFT = 1.501;

	/**
	 * Where a jumper's hand is, in the canopy's frame (the shoulder line {@link #SHOULDER} over the feet; +x the jumper's
	 * left, +z ahead) - the end of the paraglider's steering line (user 11-14: the lines stopped short of the hands, in
	 * the air above them). The rider's feet are at the canopy's position and the body faces its heading (ParachuteEntity),
	 * so this is the vanilla arm - pivot at (-5 / +5, 2 or 2.5 when slim, 0) px, the fist's end 10 px down the arm - turned
	 * by the pose's own {@code xRot} / {@code zRot} (ParachutePose.arms; ModelPart turns Z, Y, X) and placed as
	 * LivingEntityRenderer does (scale -1, -1, 1 then the player's 0.9375, the model 1.501 up). {@code side} -1: the right
	 * arm (-x), +1: the left.
	 */
	public static double[] hand(int side, double xRot, double zRot, boolean slim) {
		double px = 5.0 * side / 16.0, py = (slim ? 2.5 : 2.0) / 16.0;
		double hx = (slim ? 0.5 : 1.0) * side / 16.0, hy = 10.0 / 16.0;            // the fist's end, mid-arm, down the arm
		double cx = Math.cos(xRot), sx = Math.sin(xRot), cz = Math.cos(zRot), sz = Math.sin(zRot);
		double y1 = hy * cx, z1 = hy * sx;                                           // about x
		double x2 = hx * cz - y1 * sz, y2 = hx * sz + y1 * cz;                       // then about z
		double mx = px + x2, my = py + y2, mz = z1;
		return new double[] {MODEL_SCALE * mx, MODEL_SCALE * (MODEL_LIFT - my) - SHOULDER, -MODEL_SCALE * mz};
	}

	/** Pitch (nose down +) then bank (+: the canopy leans to +x, the jumper's left - into a left turn) about the pivot, deg. */
	public static double[] frame(double[] p, double pitch, double bank) {
		double a = Math.toRadians(pitch), ca = Math.cos(a), sa = Math.sin(a);
		double y = p[1] * ca - p[2] * sa, z = p[1] * sa + p[2] * ca;   // + : the top forward, the nose down
		double b = Math.toRadians(bank), cb = Math.cos(b), sb = Math.sin(b);
		return new double[] {p[0] * cb + y * sb, -p[0] * sb + y * cb, z};
	}

	/** The pitch a collapse adds: the canopy tips forward (deg), done by 0.7 of the collapse. */
	public static double collapsePitch(double collapse) {
		return 75.0 * smooth(clamp(collapse / 0.7, 0.0, 1.0));
	}

	/** How far a landed canopy has settled onto the ground (0..1): from a quarter of the collapse, once it tips. */
	public static double drape(double collapse) {
		return smooth(clamp((collapse - 0.25) / 0.75, 0.0, 1.0));
	}

	/**
	 * Where a point of a cell lies once the canopy is flat on the ground (the feet's level, {@code -SHOULDER}) ahead of
	 * the jumper: the cells side by side, the trailing edges away from the jumper, the top skin up, soft folds.
	 */
	public static double[] flat(double[] cell, double span, double x, boolean top) {
		double u = cell[ACROSS];
		double fold = 0.10 * (0.5 + 0.5 * Math.sin(u * 5.3 + x * 6.1 + cell[PHASE])) * (1.0 - 0.5 * span * span);
		return new double[] {u * FLAT_HALF + span * cell[WIDTH] * 0.5, -SHOULDER + (top ? 0.07 : 0.03) + fold,
				FLAT_Z + (x - 0.5) * cell[CHORD_LEN] * 0.9};
	}

	/**
	 * A point of a cell where it is drawn: on its skin ({@link #point}), framed by the pitch and bank plus the
	 * collapse's tip forward ({@link #frame}), then settled toward {@link #flat} by {@code drape} (0 in the air: a cut
	 * canopy streams away crumpled; {@link #drape} of the collapse when landed).
	 */
	public static double[] place(double[] cell, double span, double x, boolean top, double time, double pitch, double bank, double collapse, double drape) {
		double[] p = frame(point(cell, span, x, top, time), pitch + collapsePitch(collapse), bank);
		if (drape <= 0.0) {
			return p;
		}
		double[] f = flat(cell, span, x, top);
		return new double[] {lerp(p[0], f[0], drape), lerp(p[1], f[1], drape), lerp(p[2], f[2], drape)};
	}

	// ---- curves ---------------------------------------------------------------------------------------------------------

	static double rawThickness(double x) {
		x = clamp(x, 0.0, 1.0);
		return Math.sqrt(x) * Math.pow(1.0 - x, 1.15);
	}

	static double backOut(double q) {
		double c1 = 0.9, c3 = c1 + 1.0, t = q - 1.0;
		return q <= 0 ? 0.0 : 1.0 + c3 * t * t * t + c1 * t * t;
	}

	static double cubicOut(double q) {
		double t = 1.0 - q;
		return 1.0 - t * t * t;
	}

	static double smooth(double q) {
		return q * q * (3.0 - 2.0 * q);
	}

	static double lerp(double a, double b, double t) {
		return a + (b - a) * t;
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	// ---- PC-6: a paratrooper's landing fall (the 1943 training film: feet and knees together, then over on the side) ----

	/** Ticks the landing roll takes; the hip it turns about (blocks over the feet). */
	public static final double ROLL_TICKS = 22.0, ROLL_PIVOT = 0.75;

	/**
	 * The landing roll {@code t} ticks after touchdown, for the third-person model only: {roll (deg, over onto the right
	 * side, about the hip {@link #ROLL_PIVOT} over the feet), lift (blocks), pivot}. 0-3 the knees give (down 0.15); 3-12
	 * over onto the side, eased, 80 deg at 12 (let down so the side rests on the ground, not in it); 12-22 back up. Zero
	 * outside, continuous.
	 */
	public static double[] landingRoll(double t) {
		if (!(t > 0.0) || t >= ROLL_TICKS) {
			return new double[] {0.0, 0.0, ROLL_PIVOT};
		}
		double roll = t <= 3.0 ? 0.0 : t <= 12.0 ? 80.0 * smooth((t - 3.0) / 9.0) : 80.0 * (1.0 - smooth((t - 12.0) / 10.0));
		double give = t <= 3.0 ? smooth(t / 3.0) : 1.0 - smooth(clamp((t - 3.0) / 4.0, 0.0, 1.0));
		return new double[] {roll, -0.15 * give - 0.45 * Math.sin(Math.toRadians(roll)), ROLL_PIVOT};
	}
}
