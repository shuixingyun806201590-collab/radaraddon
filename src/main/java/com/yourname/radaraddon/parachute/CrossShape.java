package com.yourname.radaraddon.parachute;

/**
 * PC-5 (user 11-12 "主要是看战斗机的"): a fighter's cruciform drag chute (十字形减速伞), after the reference photos in the
 * card - the Su-27 / Su-30 / J-11 pair, the MiG-29's single one. Flat it is a cross: a square crown ({@link #HALF} each
 * way from the middle) and four arms ({@link #ARM} long) off its edges, the lines from the arms' ends. Open, the crown is
 * the far end, domed a little; each arm a wall bellied out ({@link #FLARE}) and bowed across ({@link #BOW}) back to the
 * skirt, its free edges curling in, so the corners between the walls stand open (the slots the photos show); the lines
 * converge from the skirt to the confluence; in the wake a ripple rolls aft down the walls and the edges flap. Filling,
 * the same timeline as RoundShape: out of the bag a streamer, then the crown first.
 * <p>Frame (RoundShape's): origin at the confluence, +y down the stream to the crown. A point: {@code arm} 0..3,
 * {@code u} across it (0..1), {@code s} from the crown's middle (0) to the skirt (1) - the first {@link #CROWN_S} of it
 * the crown (a triangle per arm, meeting its neighbours' on the diagonals), the rest the wall. Pure; the web demo runs the
 * same numbers. Top-level class.
 */
public final class CrossShape {
	private CrossShape() {}

	public static final int ARMS = 4;
	/** Flat (m): the crown's half side, an arm's length. Open: the lines' length to the skirt's middle. */
	public static final double HALF = 1.05, ARM = 2.3, LINE = 6.4;
	/** Open (m): the crown over the skirt, its dome; the walls' belly out, their bow across, the edges spreading and curling. */
	public static final double DEPTH = 2.1, DOME = 0.35, FLARE = 1.2, BOW = 0.3, SPREAD = 0.55, CURL = 0.25, SKIN = 0.02;
	/** In the wake (r4): a ripple rolling aft down each wall, the free edges flapping (m, once full). */
	public static final double RIPPLE = 0.05, FLAP = 0.08;
	/** The crown's share of {@code s}: the flat cross's half side over the crown's middle to an arm's end. */
	public static final double CROWN_S = HALF / (HALF + ARM);
	/** The skirt's middle (its distance off the axis), and its height over the confluence with the lines taut. */
	public static final double SKIRT_R = HALF + FLARE * Math.sin(Math.PI * 0.8);
	public static final double SKIRT_Y = Math.sqrt(LINE * LINE - SKIRT_R * SKIRT_R);
	/** The pilot chute: its radius, depth, and the bridle from the crown's middle (m). */
	public static final double PILOT_R = 0.35, PILOT_DEPTH = 0.28, BRIDLE = 1.8;
	/** Lines per arm, evenly across its end. */
	public static final int LINES_PER_ARM = 4;

	/**
	 * A point on the canopy: {@code arm}, {@code u} across, {@code s} down from the crown's middle; the outer or the inner
	 * skin; {@code deploy} ticks since the pull, {@code time} ticks (it flutters in the wake).
	 */
	public static double[] point(int arm, double u, double s, boolean outer, double deploy, double time) {
		double th = 0.5 * Math.PI * arm, a = 2.0 * u - 1.0;
		double e = RoundShape.fill(s, deploy), fe = Math.min(1.0, e);
		boolean crown = s <= CROWN_S;
		double radial, across, y;
		if (crown) {
			double l = s / CROWN_S;
			radial = HALF * l;
			across = a * HALF * l;
			y = SKIRT_Y + DEPTH + DOME * (1.0 - l * l);
		} else {
			double g = (s - CROWN_S) / (1.0 - CROWN_S), belly = Math.sin(Math.PI * g), a4 = a * a * a * a;
			radial = HALF + FLARE * Math.sin(Math.PI * 0.8 * g) + BOW * (1.0 - a * a) * belly - CURL * a4 * belly;
			radial *= 1.0 + 0.02 * Math.sin(time * 0.45 + arm * 1.3) * fe;
			radial += RIPPLE * belly * Math.sin(2.0 * Math.PI * g - time * 0.9 + arm * 1.7) * fe;   // a ripple rolling aft
			radial += FLAP * a4 * Math.sin(time * 1.6 + arm * 2.1 + s * 4.0) * fe;               // the free edges flap
			across = a * HALF * (1.0 + SPREAD * g);
			y = SKIRT_Y + DEPTH * Math.cos(0.5 * Math.PI * g);
		}
		// out of the bag: a streamer stretching down the stream
		double q = smooth(clamp((deploy - RoundShape.INFLATE_FROM) / RoundShape.STREAM_TICKS, 0.0, 1.0));
		double rStream = 0.1 + 0.06 * (1.0 - s);
		double yStream = LINE * lerp(0.95, 0.98, q) + (1.0 - s) * (HALF + ARM) * 0.9 * q;
		radial = lerp(crown ? rStream * (s / CROWN_S) : rStream, radial, e);
		across = lerp(a * rStream * 0.5 * (crown ? s / CROWN_S : 1.0), across, e);
		y = lerp(yStream, y, fe);
		if (!outer) {
			if (crown) {
				y -= SKIN;
			} else {
				radial -= SKIN;
			}
		}
		double sin = Math.sin(th), cos = Math.cos(th);
		return new double[] {radial * sin + across * cos, y, radial * cos - across * sin};
	}

	/** The crown's middle (the pilot chute's bridle starts here). */
	public static double[] apex(double deploy, double time) {
		return point(0, 0.5, 0.0, true, deploy, time);
	}

	/** Where the pilot chute's mouth is: {@link #BRIDLE} beyond {@code from} (the apex, or the bag), dancing a little in the wake. */
	public static double[] pilot(double[] from, double time) {
		return new double[] {from[0] + 0.15 * Math.sin(time * 0.9), from[1] + BRIDLE, from[2] + 0.12 * Math.sin(time * 1.3 + 1.0)};
	}

	/** The bag while it is pulled ({@code deploy} < RoundShape.BAG_TICKS): its centre and size; null once the canopy is out. */
	public static double[] bag(double deploy) {
		if (deploy >= RoundShape.BAG_TICKS) {
			return null;
		}
		double k = 1.0 - Math.pow(1.0 - clamp(deploy / RoundShape.BAG_TICKS, 0.0, 1.0), 3.0);
		return new double[] {0.0, lerp(0.1, LINE * 0.95, k), 0.0, 0.36 * (1.0 - 0.3 * k)};
	}

	/** How {@code s} is sampled down an arm with {@code crownRows} rows on the crown and {@code wallRows} down the wall. */
	public static double rowS(int j, int crownRows, int wallRows) {
		return j <= crownRows ? CROWN_S * j / crownRows : CROWN_S + (1.0 - CROWN_S) * (j - crownRows) / wallRows;
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	static double lerp(double a, double b, double t) {
		return a + (b - a) * t;
	}

	static double smooth(double t) {
		return t * t * (3.0 - 2.0 * t);
	}
}
