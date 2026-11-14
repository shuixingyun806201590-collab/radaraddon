package com.yourname.radaraddon.parachute;

/**
 * PC-2 (user 11-11 "这是滑翔伞": the square canopy is a paraglider, a parachute is round): the round canopy at any moment,
 * a paratrooper's (ParachuteEntity, kind ROUND) or an airdrop's (AirdropCrateEntity), as numbers - the renderer and the
 * web demo (tools/ai/build_parachute_demo.py) draw the same thing from it. Pure (offline tests through javac).
 * <p>
 * Built like the real canopy in Minecraft's terms: {@link #GORES} panels from the apex vent to the skirt, each bulging a
 * little between its radial seams (blocky facets from afar, cloth up close); the dome flatter than a half sphere; the
 * skirt scalloped between the lines. Every part moves continuously:
 * <ul>
 * <li>pull ({@code deploy} 0..{@link #BAG_TICKS}): the bag rises on the lines;</li>
 * <li>out of the bag ({@link #INFLATE_FROM}): a long streamer stretches up the lines;</li>
 * <li>inflation ({@link #FILL_FROM}..{@link #FULL_TICKS}): the apex fills first - a mushroom - the mouth spreads last,
 * a small overshoot;</li>
 * <li>descent: it breathes (the whole canopy pulses), a slow wave runs round the skirt, the load swings under it
 * ({@link #swing});</li>
 * <li>{@code collapse} 0..1: the air goes out, it shrinks and crumples and tips over downwind; landed, it settles flat
 * on the ground ahead ({@link #drape}, {@link #flat}); cut away it streams off crumpled.</li>
 * </ul>
 * Frame: origin at the risers' pivot (a jumper's shoulders, a crate's top), +y up, +z the heading, +x the left (as
 * ParachuteShape; {@link ParachuteShape#frame} turns it). A point is addressed by gore, {@code u} across it (seam 0 ..
 * seam 1) and {@code s} down it (0 the vent's edge .. 1 the skirt). Top-level class.
 */
public final class RoundShape {
	private RoundShape() {}

	public static final int GORES = 24;
	/**
	 * PC-6 (user 11-14: the 101st's T-5): the paratrooper's main canopy has the 1944 canopy's 28 gores (28 ft, 28
	 * panels); cargo canopies and the cluster keep {@link #GORES}. Every gore-indexed function has an overload taking the
	 * gore count.
	 */
	public static final int T5_GORES = 28;
	/**
	 * PC-6: from here down to the skirt ({@code s}) a combat canopy's light band round the skirt (reference photo 01); 7/8,
	 * the drawn grid's last row (one colour a quad).
	 */
	public static final double BAND_FROM = 0.875;
	/**
	 * Open (user 11-12 "感觉不太行", after the reference photos of G-11 / G-12 / T-10 canopies): a flat, lens-like dome -
	 * widest above the mouth, the skirt drawn back in under it by the lines; RADIUS is the widest, CROWN the rise from
	 * the skirt to the apex (about 0.38 of the width), LINE from the pivot to the skirt.
	 */
	public static final double RADIUS = 3.6, LINE = 6.0, CROWN = 2.75;
	/** The dome on its (squashed) sphere (rad): from the vent's edge, past the widest (pi / 2), to the skirt tucked under it. */
	public static final double VENT = 0.17, SKIRT = 2.0;
	/** Deploy timeline (ticks): the bag out by BAG_TICKS, the streamer from INFLATE_FROM, filling from FILL_FROM to FULL_TICKS. */
	public static final double BAG_TICKS = 6.0, INFLATE_FROM = 5.0, STREAM_TICKS = 4.0, FILL_FROM = 8.0, FULL_TICKS = 26.0;
	/** The skirt starts filling this much (of the inflation) after the apex. */
	public static final double APEX_FIRST = 0.45;
	/** A gore's bulge between its seams, the skirt's scallop between the lines, the gap between the two skins. */
	public static final double BULGE = 0.07, SCALLOP = 0.12, SKIN = 0.02;
	/** Lying on the ground, a crumpled heap downwind: half its width at the mouth, the mouth's distance ahead, the length to the apex. */
	public static final double FLAT_W = 1.8, FLAT_Z = 1.9, FLAT_LEN = 3.6;

	/** The sphere the dome is cut from, and how much it is squashed to rise CROWN over the skirt. */
	static final double RS = SKIRT > Math.PI / 2 ? RADIUS : RADIUS / Math.sin(SKIRT);
	static final double SQUASH = CROWN / (RS * (Math.cos(VENT) - Math.cos(SKIRT)));
	/** The mouth's radius (narrower than the widest). */
	public static final double SKIRT_R = RS * Math.sin(SKIRT);
	/** The skirt over the pivot, lines taut. */
	public static final double SKIRT_Y = Math.sqrt(LINE * LINE - SKIRT_R * SKIRT_R);
	/** The canopy's length along the fabric, vent to skirt (the streamer's length). */
	public static final double SLANT;
	static {
		double len = 0, px = 0, py = 0;
		for (int k = 0; k <= 64; k++) {
			double phi = VENT + (SKIRT - VENT) * k / 64.0, x = RS * Math.sin(phi), y = RS * Math.cos(phi) * SQUASH;
			if (k > 0) {
				len += Math.hypot(x - px, y - py);
			}
			px = x;
			py = y;
		}
		SLANT = len;
	}

	/** How far the filling is (0..1) at {@code deploy} ticks since the pull. */
	public static double inflation(double deploy) {
		return clamp((deploy - FILL_FROM) / (FULL_TICKS - FILL_FROM), 0.0, 1.0);
	}

	/** How full the canopy is at {@code s} (0 the vent .. 1 the skirt): the apex first, a small overshoot (0..~1.06). */
	public static double fill(double s, double deploy) {
		return backOut(clamp((inflation(deploy) - APEX_FIRST * s) / (1.0 - APEX_FIRST), 0.0, 1.0));
	}

	/**
	 * A point on the canopy: {@code gore}, {@code u} across it, {@code s} down it; the outer or the inner skin;
	 * {@code deploy} ticks since the pull, {@code time} ticks (breathing), {@code collapse} 0..1. Canopy frame.
	 */
	public static double[] point(int gore, double u, double s, boolean outer, double deploy, double time, double collapse) {
		return point(GORES, gore, u, s, outer, deploy, time, collapse);
	}

	/** {@link #point} on a canopy of {@code gores} gores. */
	public static double[] point(int gores, int gore, double u, double s, boolean outer, double deploy, double time, double collapse) {
		double th = 2.0 * Math.PI * (gore + u) / gores;
		double e = fill(s, deploy), fe = Math.min(1.0, e), c = smooth(clamp(collapse, 0.0, 1.0));
		// open: the dome, each gore bulging between its seams, the skirt rising between the lines
		double phi = VENT + (SKIRT - VENT) * s, across = Math.sin(Math.PI * u);
		double rOpen = RS * Math.sin(phi) * (1.0 + BULGE * across * Math.sqrt(s));
		double yOpen = SKIRT_Y + RS * (Math.cos(phi) - Math.cos(SKIRT)) * SQUASH + SCALLOP * across * smooth(clamp((s - 0.8) / 0.2, 0.0, 1.0));
		// breathing: the canopy pulses, the crown dipping as the mouth widens; a slow wave round the skirt
		double breathe = Math.sin(time * 0.21);
		rOpen *= 1.0 + 0.025 * breathe * fe;
		rOpen += 0.04 * s * s * Math.sin(3.0 * th + time * 0.37) * fe;
		yOpen -= 0.06 * breathe * fe;
		// out of the bag: a streamer stretching up the lines
		double q = smooth(clamp((deploy - INFLATE_FROM) / STREAM_TICKS, 0.0, 1.0));
		double skirtStream = lerp(LINE * 0.95, LINE * 0.98, q);
		double rStream = 0.12 + 0.08 * (1.0 - s), yStream = skirtStream + (1.0 - s) * SLANT * 0.9 * q;
		double r = lerp(rStream, rOpen, e), y = lerp(yStream, yOpen, fe);
		// collapse: the air goes out - it shrinks unevenly, the crown sinks onto the mouth, the slack lines let it down
		r *= (1.0 - 0.45 * c) * (1.0 - 0.25 * c * (0.5 + 0.5 * Math.sin(gore * 2.3 + s * 3.0)));
		y = SKIRT_Y + (y - SKIRT_Y) * (1.0 - 0.6 * c) - 1.2 * c;
		if (!outer) {
			r -= SKIN;
			y -= SKIN * 0.5;
		}
		return new double[] {r * Math.sin(th), y, r * Math.cos(th)};
	}

	/**
	 * Where a point lies once the canopy is down ({@code ground}: its height in the frame): a deflated heap stretched
	 * downwind - the mouth nearest, by the lines, the apex farthest, narrowing to it; the two halves one over the other,
	 * a few soft folds; the outer skin up.
	 */
	public static double[] flat(int gore, double u, double s, boolean outer, double ground) {
		return flat(GORES, gore, u, s, outer, ground);
	}

	/** {@link #flat} on a canopy of {@code gores} gores. */
	public static double[] flat(int gores, int gore, double u, double s, boolean outer, double ground) {
		double th = 2.0 * Math.PI * (gore + u) / gores, w = FLAT_W * (0.35 + 0.65 * s);
		double fold = 0.10 * (0.5 + 0.5 * Math.sin(th * 4.0 + s * 6.0)) * (0.3 + 0.7 * s);
		double layer = 0.10 * (0.5 + 0.5 * Math.cos(th));
		return new double[] {w * Math.sin(th), ground + (outer ? 0.04 : 0.02) + layer + fold, FLAT_Z + (1.0 - s) * FLAT_LEN + 0.25 * Math.cos(th) * s};
	}

	/** The pitch a collapse adds: it tips over downwind (deg), done by 0.6 of the collapse. */
	public static double collapsePitch(double collapse) {
		return 80.0 * smooth(clamp(collapse / 0.6, 0.0, 1.0));
	}

	/** How far a landed canopy has settled onto the ground (0..1): from a fifth of the collapse. */
	public static double drape(double collapse) {
		return smooth(clamp((collapse - 0.2) / 0.8, 0.0, 1.0));
	}

	/**
	 * A point where it is drawn: on the canopy ({@link #point}), framed by the pitch and bank plus the collapse's tip
	 * ({@link ParachuteShape#frame}), then settled toward {@link #flat} by {@code drape} (0 in the air).
	 */
	public static double[] place(int gore, double u, double s, boolean outer, double deploy, double time, double pitch, double bank,
			double collapse, double drape, double ground) {
		return place(GORES, gore, u, s, outer, deploy, time, pitch, bank, collapse, drape, ground);
	}

	/** {@link #place} on a canopy of {@code gores} gores. */
	public static double[] place(int gores, int gore, double u, double s, boolean outer, double deploy, double time, double pitch, double bank,
			double collapse, double drape, double ground) {
		double[] p = ParachuteShape.frame(point(gores, gore, u, s, outer, deploy, time, collapse), pitch + collapsePitch(collapse), bank);
		if (drape <= 0.0) {
			return p;
		}
		double[] f = flat(gores, gore, u, s, outer, ground);
		return new double[] {lerp(p[0], f[0], drape), lerp(p[1], f[1], drape), lerp(p[2], f[2], drape)};
	}

	/** The load's swing under the canopy, as the canopy's (pitch, bank) about the pivot (deg): slow, a few degrees, once open. */
	public static double[] swing(double time, double deploy) {
		double k = Math.min(1.0, inflation(deploy));
		return new double[] {5.0 * Math.sin(time * 0.16) * k, 3.5 * Math.sin(time * 0.11 + 1.0) * k};
	}

	/** The bag while it is pulled ({@code deploy} < BAG_TICKS): its centre and size; null once the canopy is out. */
	public static double[] bag(double deploy) {
		if (deploy >= BAG_TICKS) {
			return null;
		}
		double k = cubicOut(clamp(deploy / BAG_TICKS, 0.0, 1.0));
		return new double[] {0.0, lerp(-0.15, LINE * 0.95, k), lerp(-0.32, 0.0, k), 0.42 * (1.0 - 0.3 * k)};
	}

	/** A jumper's riser on side {@code sx} (+1 left) and {@code sz} (+1 front): just over the shoulders. */
	public static double[] riser(int sx, int sz) {
		return new double[] {0.2 * sx, 0.3, 0.08 * sz};
	}

	/** Which riser a gore's seam line runs to: {sx, sz} by the seam's quarter. */
	public static int[] riserOf(int gore) {
		return riserOf(GORES, gore);
	}

	/** {@link #riserOf} on a canopy of {@code gores} gores. */
	public static int[] riserOf(int gores, int gore) {
		double th = 2.0 * Math.PI * gore / gores;
		return new int[] {Math.sin(th) >= -1e-9 ? 1 : -1, Math.cos(th) >= -1e-9 ? 1 : -1};
	}

	// ---- PC-6: the T-5's opening, as the 1943 training film shows it --------------------------------------------------------

	/**
	 * The T-5 opening on the shape's own timeline: {@code t} ticks since the static line opened the pack (or the pull) ->
	 * the {@code deploy} ticks {@link #point} / {@link #bag} / {@link #inflation} take. The film (T.F. 31-1231): pack open
	 * at 0.6 s after the exit, a white streamer by 0.75 s, the mouth filling from 0.9 s, mostly open by 1.1-1.5 s - so
	 * from the pack opening: the canopy out of the pack in 3 ticks (the bag stretch, 0..6), the streamer drawn out by 6
	 * (6..9, all the way), full by 18 (9..26), then the same pace. Continuous and increasing; negative stays negative.
	 */
	public static double t5Clock(double t) {
		if (t < 0.0) {
			return t;
		}
		if (t < 3.0) {
			return t * 2.0;
		}
		if (t < 6.0) {
			return 6.0 + (t - 3.0);
		}
		if (t < 18.0) {
			return 9.0 + (t - 6.0) * (17.0 / 12.0);
		}
		return t + 8.0;
	}

	/**
	 * The opening shock: once full, the jumper swings fore and aft under the canopy and settles - the canopy's extra
	 * pitch (deg) {@code t} ticks after it filled: a first swing of about 10 deg, a 5 s period, gone in about 15 s.
	 */
	public static double shock(double t) {
		return t <= 0.0 ? 0.0 : 13.5 * Math.exp(-t / 90.0) * Math.sin(0.0625 * t);
	}

	/**
	 * The canopy streams behind the jumper while he still moves through the air (the film: it opens behind and above him
	 * and swings him under it): {pitch, bank} (deg, as {@link ParachuteShape#frame} takes them) that lay the canopy's axis
	 * along the relative wind, from the jumper's {@code fwd} / {@code side} (+ left) speed and {@code sink} (+ down),
	 * blocks a tick in the canopy's frame; each within +-{@link #TRAIL_MAX}; moving left (+side) leans the crown right
	 * (bank < 0). Once full it rights itself over {@link #TRAIL_FADE} ticks ({@code sinceFull}: ticks since it filled,
	 * negative before) - steady drift and steering stay ParachuteEntity's own pitch. Hanging still: {0, 0}.
	 */
	public static double[] trail(double fwd, double side, double sink, double sinceFull) {
		if (!Double.isFinite(fwd) || !Double.isFinite(side) || !Double.isFinite(sink) || !Double.isFinite(sinceFull)) {
			return new double[] {0.0, 0.0};
		}
		double down = Math.max(sink, TRAIL_SINK), k = 1.0 - smooth(clamp(sinceFull / TRAIL_FADE, 0.0, 1.0));
		double pitch = -Math.toDegrees(Math.atan2(fwd, down)), bank = -Math.toDegrees(Math.atan2(side, down));
		return new double[] {clamp(pitch, -TRAIL_MAX, TRAIL_MAX) * k, clamp(bank, -TRAIL_MAX, TRAIL_MAX) * k};
	}

	/** The most the canopy streams over (deg) and the least sink {@link #trail} counts (blocks a tick). */
	public static final double TRAIL_MAX = 80.0, TRAIL_SINK = 0.05, TRAIL_FADE = 10.0;
	/** Ticks from the pack opening to the T-5 canopy full ({@link #t5Clock}(T5_FULL) = FULL_TICKS). */
	public static final double T5_FULL = 18.0;

	// ---- a cluster (a heavy airdrop: user 11-12 "多做一个物资的伞 大概就是三个伞的") ----------------------------------------

	/**
	 * A cluster, as in the reference photos of G-11 clusters: {@link #CLUSTER} full-size canopies, each on its own riser
	 * ({@link #CLUSTER_EXT}) from the clevis ({@link #CONFLUENCE} over the load's top), splayed only a little
	 * ({@link #CLUSTER_TILT} deg) and turned 120 deg apart - so close they press on each other: where a canopy would cross
	 * into a neighbour's third round the axis it is flattened against it ({@link #keepToThird}, a {@link #CONTACT_GAP}
	 * apart), the pressed faces the photos show, and they never cut into each other. They open {@link #CLUSTER_STAGGER}
	 * ticks apart and breathe and sway out of step; collapsing, each falls outward its own way and lies in a heap there.
	 */
	public static final int CLUSTER = 3;
	public static final double CLUSTER_SCALE = 1.0, CLUSTER_TILT = 18.0, CLUSTER_EXT = 4.5, CONFLUENCE = 1.6, CLUSTER_STAGGER = 3.0, CONTACT_GAP = 0.08;

	/** Canopy k's own deploy ticks (they open a little apart). */
	public static double clusterDeploy(int k, double deploy) {
		return deploy - k * CLUSTER_STAGGER;
	}

	/** Canopy k's own time (out of step with the others). */
	static double clusterTime(int k, double time) {
		return time + k * 7.3;
	}

	/** Canopy k's splay (deg): CLUSTER_TILT with a slight sway, and, as it collapses, falling outward. */
	static double clusterTilt(int k, double time, double collapse) {
		return CLUSTER_TILT + 2.0 * Math.sin(clusterTime(k, time) * 0.13 + k * 2.1) + collapsePitch(collapse);
	}

	/** From canopy k's own frame (scaled, its pivot at its link) to the load's frame: lifted EXT, splayed, turned, up to the confluence. */
	static double[] clusterFrame(int k, double[] p, double tiltDeg) {
		double x = p[0] * CLUSTER_SCALE, y = p[1] * CLUSTER_SCALE + CLUSTER_EXT, z = p[2] * CLUSTER_SCALE;
		double a = Math.toRadians(tiltDeg), ca = Math.cos(a), sa = Math.sin(a);
		double y1 = y * ca - z * sa, z1 = y * sa + z * ca;                  // splayed: its top leans out (+z)
		double f = 2.0 * Math.PI * k / CLUSTER, cf = Math.cos(f), sf = Math.sin(f);
		return new double[] {x * cf + z1 * sf, y1 + CONFLUENCE, -x * sf + z1 * cf};
	}

	/**
	 * A point of canopy {@code k} of a cluster where it is drawn, in the load's frame (origin at the middle of the load's
	 * top): the canopy splayed into its place, then the whole cluster's sway ({@code pitch}, {@code bank}), then, landed,
	 * settled by {@code drape} toward its heap ({@link #clusterFlat}).
	 */
	public static double[] clusterPlace(int k, int gore, double u, double s, boolean outer, double deploy, double time, double pitch,
			double bank, double collapse, double drape, double ground) {
		double[] p = point(gore, u, s, outer, clusterDeploy(k, deploy), clusterTime(k, time), collapse);
		double[] q = ParachuteShape.frame(keepToThird(k, clusterFrame(k, p, clusterTilt(k, time, collapse))), pitch, bank);
		if (drape <= 0.0) {
			return q;
		}
		double[] f = clusterFlat(k, gore, u, s, outer, ground);
		return new double[] {lerp(q[0], f[0], drape), lerp(q[1], f[1], drape), lerp(q[2], f[2], drape)};
	}

	/**
	 * Canopy k pressed against its neighbours: a point that would cross out of its third round the axis (60 deg either
	 * side of its own direction) lies on that boundary instead, CONTACT_GAP short of it - continuous, so the pressed face
	 * moves smoothly as the canopies breathe into each other.
	 */
	static double[] keepToThird(int k, double[] p) {
		double h = 2.0 * Math.PI * k / CLUSTER, sh = Math.sin(h), ch = Math.cos(h);
		double q = Math.max(CONTACT_GAP, p[0] * sh + p[2] * ch), w = p[0] * ch - p[2] * sh;   // along / across its own direction
		double lim = Math.max(0.0, Math.sqrt(3.0) * q - 2.0 * CONTACT_GAP);
		if (Math.abs(w) > lim) {
			w = Math.signum(w) * lim;
		}
		return new double[] {q * sh + w * ch, p[1], q * ch - w * sh};
	}

	/** Canopy k's heap on the ground: a single's heap, scaled, lying outward in canopy k's own direction. */
	public static double[] clusterFlat(int k, int gore, double u, double s, boolean outer, double ground) {
		double[] f = flat(gore, u, s, outer, 0.0);
		double x = f[0] * CLUSTER_SCALE, z = f[2] * CLUSTER_SCALE + 0.6;
		double a = 2.0 * Math.PI * k / CLUSTER, ca = Math.cos(a), sa = Math.sin(a);
		return new double[] {x * ca + z * sa, ground + f[1], -x * sa + z * ca};
	}

	/** Where canopy k's lines meet (its link), in the load's frame: on the way down it is lowered toward {@code ground}. */
	public static double[] clusterLink(int k, double time, double pitch, double bank, double collapse, double ground) {
		double[] p = ParachuteShape.frame(clusterFrame(k, new double[] {0.0, 0.0, 0.0}, clusterTilt(k, time, collapse)), pitch, bank);
		if (ground > -1.0E9) {
			p[1] = lerp(p[1], ground, smooth(clamp(collapse, 0.0, 1.0)));
		}
		return p;
	}

	/** Canopy k's bag while it is pulled: rising from the load's top to where its streamer starts; null once out. */
	public static double[] clusterBag(int k, double deploy, double time, double pitch, double bank) {
		double d = clusterDeploy(k, deploy);
		if (d >= BAG_TICKS) {
			return null;
		}
		double q = cubicOut(clamp(d / BAG_TICKS, 0.0, 1.0));
		double[] end = ParachuteShape.frame(clusterFrame(k, new double[] {0.0, LINE * 0.95, 0.0}, clusterTilt(k, time, 0.0)), pitch, bank);
		return new double[] {lerp(0.0, end[0], q), lerp(0.4, end[1], q), lerp(0.0, end[2], q), 0.42 * CLUSTER_SCALE * (1.0 - 0.3 * q)};
	}

	// ---- curves ---------------------------------------------------------------------------------------------------------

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
}
