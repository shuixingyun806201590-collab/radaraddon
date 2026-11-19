package com.yourname.radaraddon.crew.backend;

/**
 * CREW-L1 v3 (user 11-18: "没有认真参照……穿模很多……抛壳动画不行"): where every part of the T-72 / T-90 style autoloader is,
 * pure (doubles only; tested in tools/ai/test_crew_rules.py on this class). Reference (GlobalSecurity "T-72 fire power",
 * Wikipedia "T-72" / "Autoloader", Steel Beasts wiki "T-72B"): the carousel lies on the HULL FLOOR under the turret and
 * turns with it; each cassette is two trays, PROJECTILE BELOW, CHARGE ABOVE, both horizontal and radial, tips toward the
 * centre; the selected cassette stops under the hoist at the TURRET REAR (behind the breech); the gun goes to the fixed
 * loading elevation; the hoist lifts the cassette behind the breech; the chain rammer rams the projectile, the hoist brings
 * the charge tray to the line, the chain rams the charge; the empty cassette goes back down. T-90: after the shot the stub is
 * caught and thrown out through a hatch in the turret's rear roof.
 * <p>
 * User 11-19 ("装弹机这些多余的突起杆子模型需要改掉": tall hoist rails and the ejection chute stood above the gun in the gunner's
 * view): nothing of it rises over the breech's top (+0.1) - the trays swapped (PROJECTILE IN THE UPPER TRAY, rammed first with
 * the cassette low; the hoist then steps it UP so the lower charge tray reaches the line, the emptied upper tray staying
 * under the breech's top), the cassette's frame ends at the upper tray's lips (no top rail), the rails end at the carriage's
 * highest place, no chute (the stub is thrown from the catcher; a hatch only in a roof). {@link CrewAutoloaderCheck#overBreech}
 * and {@link CrewAutoloaderCheck#sightBlockers} prove it. The tray order differs from the real T-72 (charge above) for this.
 * <p>
 * Frame: the turret's frame AS BUILT (the ship's block coordinates; v4, user 11-18: the whole autoloader stands ON the turret
 * structure and turns with it - the carousel round the turret's column, the hoist / rammer / catcher at the gun). Inputs: the ring's axis (x, z), the carousel's floor (y), the gun's anchor centre
 * (the cell above the trunnion), its firing direction F (horizontal, unit), the loading elevation. Lengths in blocks.
 * Top-level.
 */
public final class CrewAutoloaderGeom {
    private CrewAutoloaderGeom() {}

    // ---- the cassette (sized for real CBC rounds: 10 px across, 16 px long - user 11-18 "按真实大小")
    /** Tray floor thickness; one tray's pitch (floor + a 10 px round + clearance); the round's radius. */
    public static final double FLOOR = 1 / 16.0, TIER = 11 / 16.0, ROUND_R = 5 / 16.0;
    /**
     * Radial length (a 16 px round + its nose stop + the open end frame); the frame's height (user 11-19: two trays, the upper
     * tray's lips, no top rail - also the carriage's height); the height with a round in the upper tray (its top).
     */
    public static final double LEN = 17 / 16.0, FRAME_H = 14.5 / 16.0, FULL_H = 22 / 16.0;
    /** The tray holding the projectile (upper, rammed first) and the charge (lower) - user 11-19, see the class comment. */
    public static final int TRAY_SHOT = 1, TRAY_CHARGE = 0;
    /** Width of a big (2-unit) and a standard (1-unit) cassette. */
    public static final double BIG_W = 11 / 16.0, STD_W = 7 / 16.0;
    /** A real round's length (CBC shells are 16 px). */
    public static final double ROUND_LEN = 1.0;
    // ---- the hoist, rammer, catcher, chute, hatch
    /** Lifted cassette's nose end to the breech face; the hoist rails behind the cassette's end; their half spacing. */
    public static final double GAP = 1 / 16.0, RAIL_GAP = 0.10, RAIL_HALF = 0.30, RAIL_W = 0.09;
    /** The rammer housing: length (along the line), width, height; its front 0.08 behind the rails. */
    public static final double HOUSING_LEN = 0.80, HOUSING_W = 0.50, HOUSING_H = 0.56, HOUSING_GAP = 0.08;
    /** Stub catcher (beside and below the breech): size, its centre out to the side and back from the anchor. */
    public static final double CATCH_W = 0.56, CATCH_D = 0.68, CATCH_H = 0.42, CATCH_SIDE = 0.92, CATCH_BACK = 0.30;
    /**
     * The roof hatch (only in a roof: over the catcher, at the roof's underside height used before) - no chute any more (user
     * 11-19); the open-top kick: the stub pops this far over the catcher's top before it is thrown.
     */
    public static final double HATCH_UP = 1.10, HATCH_W = 0.62, KICK = 0.30;

    /** The ring's drawn outer edge (3 x 3 drawn to ~3.5, 4 x 4 to 4.5; user 11-18): {@link CrewAutoloaderRules#ringEdge}. */
    public static double edge(int size) {
        return CrewAutoloaderRules.ringEdge(size);
    }

    /** The radius of a cassette's centre on the carousel (its outer end on the edge). */
    public static double pickRadius(int size) {
        return edge(size) - LEN / 2;
    }

    /** The bore's direction at elevation {@code deg} (up positive): {fx cos, sin, fz cos}. */
    public static double[] bore(double fx, double fz, double deg) {
        double a = Math.toRadians(deg);
        return new double[]{fx * Math.cos(a), Math.sin(a), fz * Math.cos(a)};
    }

    /** "Up" across the bore at elevation {@code deg}: {-fx sin, cos, -fz sin}. */
    public static double[] up(double fx, double fz, double deg) {
        double a = Math.toRadians(deg);
        return new double[]{-fx * Math.sin(a), Math.cos(a), -fz * Math.sin(a)};
    }

    /**
     * v4 (the gun sweeps over the carousel as it elevates): a point {@code q} (as built) seen from the gun elevated {@code deg}
     * about its anchor centre {@code a} - i.e. where that point sits in the gun's own frame at 0 deg (the gun's cells as built):
     * its parts along the bore / across it / sideways at {@code deg} put back on F / up / side.
     */
    public static double[] unpitch(double[] q, double[] a, double fx, double fz, double deg) {
        double[] d = bore(fx, fz, deg), u = up(fx, fz, deg), s = side(fx, fz);
        double[] r = {q[0] - a[0], q[1] - a[1], q[2] - a[2]};
        double along = r[0] * d[0] + r[1] * d[1] + r[2] * d[2], acrossUp = r[0] * u[0] + r[1] * u[1] + r[2] * u[2], sideways = r[0] * s[0] + r[1] * s[1] + r[2] * s[2];
        return new double[]{a[0] + fx * along + s[0] * sideways, a[1] + acrossUp, a[2] + fz * along + s[2] * sideways};
    }

    /** The side (the gunner's right of the gun as built, horizontal): F turned -90 deg about +Y. */
    public static double[] side(double fx, double fz) {
        return new double[]{-fz, 0, fx};
    }

    /** The breech face's centre: the anchor centre half a block back along the bore. */
    public static double[] breechFace(double[] anchor, double[] bore) {
        return add(anchor, bore, -0.5);
    }

    /**
     * Where the cassette sits on the carousel at the loading position, as {bottom-centre x, y, z}: behind the axis (-F) at
     * {@link #pickRadius}, its floor on the carousel's ({@code floorY}).
     */
    public static double[] pick(double axisX, double axisZ, double floorY, double fx, double fz, int size) {
        double r = pickRadius(size);
        return new double[]{axisX - fx * r, floorY, axisZ - fz * r};
    }

    /**
     * The lifted cassette's bottom centre with tray {@code tier} (0 the lower tray: the charge, 1 the upper: the projectile -
     * {@link #TRAY_CHARGE} / {@link #TRAY_SHOT}) on the bore line, its nose end
     * {@link #GAP} behind the breech face, tilted with the bore (its own "up" = {@link #up}).
     */
    public static double[] ram(double[] anchor, double fx, double fz, double deg, int tier) {
        double[] d = bore(fx, fz, deg), u = up(fx, fz, deg);
        double[] front = add(breechFace(anchor, d), d, -GAP);
        double[] c = add(front, d, -LEN / 2);
        return add(c, u, -(FLOOR + ROUND_R + tier * TIER));
    }

    /** Linear blend of two points. */
    public static double[] lerp(double[] a, double[] b, double f) {
        return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
    }

    /** Smooth start and stop (C1): 3f^2 - 2f^3, clamped. */
    public static double ease(double f) {
        f = Math.max(0, Math.min(1, f));
        return f * f * (3 - 2 * f);
    }

    /**
     * The hoist's path from the carousel to the line - no diagonal (a diagonal lift ran the cassette's top through the
     * breech from below: v3 self-check). Where the line's spot is farther from the axis than the carousel's loading position,
     * the cassette first slides out along its spoke at the carousel's level and then goes straight up; where it is nearer,
     * the cassette goes straight up first and slides in at the top. The vertical leg is behind the breech either way.
     * Waypoints {pick, corner, corner, top}.
     */
    public static double[][] liftPathFor(double[] axisXZ, double[] pick, double[] top) {
        double rp = Math.hypot(pick[0] - axisXZ[0], pick[2] - axisXZ[1]), rt = Math.hypot(top[0] - axisXZ[0], top[2] - axisXZ[1]);
        double[] c1, c2;
        if (rt > rp) {                                                        // slide out at the bottom, then up
            c1 = new double[]{top[0], pick[1], top[2]};
            c2 = new double[]{top[0], top[1], top[2]};
        } else {                                                              // up first, slide in at the top
            c1 = pick.clone();
            c2 = new double[]{pick[0], top[1], pick[2]};
        }
        return new double[][]{pick, c1, c2, top};
    }

    /**
     * A point along the waypoints at progress {@code f} (0..1): each leg gets time in proportion to its length and is eased
     * on its own (the hoist stops before it changes direction, as a real one does).
     */
    public static double[] alongPath(double[][] w, double f) {
        double[] len = new double[w.length - 1];
        double total = 0;
        for (int i = 0; i < len.length; i++) {
            len[i] = Math.sqrt(sq(w[i + 1][0] - w[i][0]) + sq(w[i + 1][1] - w[i][1]) + sq(w[i + 1][2] - w[i][2]));
            total += len[i];
        }
        if (total < 1e-9) return w[w.length - 1].clone();
        f = Math.max(0, Math.min(1, f));
        double at = f * total;
        for (int i = 0; i < len.length; i++) {
            if (len[i] < 1e-9) continue;
            if (at <= len[i] + 1e-12 || i == len.length - 1) return lerp(w[i], w[i + 1], ease(Math.min(1, at / len[i])));
            at -= len[i];
        }
        return w[w.length - 1].clone();
    }

    static double sq(double v) {
        return v * v;
    }

    /**
     * The hoist's carriage (= the lifted cassette's bottom centre) and its tilt (deg) in {@code phase} at {@code t} ticks:
     * LIFT from the carousel to the projectile's (upper) tray on the line ({@link #liftPathFor}; charge-only: the lower tray),
     * RAM_PROJECTILE there, STEP_TIER UP one tray (the charge's lower tray comes to the line; the emptied upper tray stays
     * under the breech's top - user 11-19), RAM_CHARGE, LOWER back along the same path. {x, y, z, tilt}. Anything else: on the carousel, flat. The tilt follows the bore only near the line.
     */
    public static double[] carriage(int phase, double t, double[] pick, double[] axisXZ, double[] anchor, double fx, double fz, double deg, boolean chargeOnly) {
        double[] rs = ram(anchor, fx, fz, deg, TRAY_SHOT), rc = ram(anchor, fx, fz, deg, TRAY_CHARGE);
        double[] top = chargeOnly ? rc : rs;
        double[] p;
        double tilt;
        switch (phase) {
            case CrewAutoloaderRules.LIFT_CASSETTE: {
                double f = t / CrewAutoloaderRules.LIFT_TICKS;
                p = alongPath(liftPathFor(axisXZ, pick, top), f);
                tilt = deg * ease((f - 0.75) * 4);
                break;
            }
            case CrewAutoloaderRules.RAM_PROJECTILE:
                p = rs;
                tilt = deg;
                break;
            case CrewAutoloaderRules.STEP_TIER:
                p = chargeOnly ? rc : lerp(rs, rc, ease(t / CrewAutoloaderRules.STEP_TICKS));
                tilt = deg;
                break;
            case CrewAutoloaderRules.RAM_CHARGE:
                p = rc;
                tilt = deg;
                break;
            case CrewAutoloaderRules.LOWER_CASSETTE: {
                double f = t / CrewAutoloaderRules.LOWER_TICKS;
                p = alongPath(liftPathFor(axisXZ, pick, rc), 1 - f);
                tilt = deg * ease((0.25 - f) * 4);
                break;
            }
            default:
                p = pick;
                tilt = 0;
        }
        return new double[]{p[0], p[1], p[2], tilt};
    }

    /** The cassette's outer (rear) end at its bottom: where the hoist's carriage grips it. */
    public static double[] gripPoint(double[] bottomCentre, double fx, double fz, double tiltDeg) {
        return add(bottomCentre, bore(fx, fz, tiltDeg), -LEN / 2 - RAIL_GAP);
    }

    /**
     * The rails' foot (at the carousel) and head: vertical, at the grip point of the path's vertical leg (behind the breech,
     * outside the turning carousel), ending at the carriage's top in its highest place - the charge tray on the line (user
     * 11-19: no rail above the breech's top).
     */
    public static double[][] rails(double[] pick, double[] axisXZ, double[] anchor, double fx, double fz, double deg) {
        double[] rc = ram(anchor, fx, fz, deg, TRAY_CHARGE);
        double[][] w = liftPathFor(axisXZ, pick, rc);
        double[] foot = gripPoint(w[1], fx, fz, 0);
        double[] head = gripPoint(w[2], fx, fz, 0);
        return new double[][]{foot, new double[]{head[0], head[1] + FRAME_H, head[2]}};
    }

    /** Where the carriage is: on the rails (the vertical leg's grip line), at the cassette's height (clamped to the rails). */
    public static double[] carriageOnRails(double[] cassetteBottom, double[][] rails) {
        double y = Math.max(rails[0][1], Math.min(rails[1][1] - FRAME_H, cassetteBottom[1]));
        return new double[]{rails[0][0], y, rails[0][2]};
    }

    /** The rammer housing's centre (on the bore line, behind the rails). */
    public static double[] housing(double[] anchor, double fx, double fz, double deg) {
        double[] d = bore(fx, fz, deg);
        return add(breechFace(anchor, d), d, -(GAP + LEN + RAIL_GAP + HOUSING_GAP + HOUSING_LEN / 2));
    }

    /** The chain's mouth (the housing's front face centre). */
    public static double[] mouth(double[] anchor, double fx, double fz, double deg) {
        return add(housing(anchor, fx, fz, deg), bore(fx, fz, deg), HOUSING_LEN / 2);
    }

    /**
     * The chain tip's distance from the mouth along the bore in a ram phase, {@code age} ticks after the breech took the
     * round (-1: still refused: the chain rests on the round's base). Out with ease to the breech face (the round's base goes
     * in flush), a short dwell, back with ease. {@code stroke} = mouth to breech face.
     */
    public static double chainReach(double age, double stroke, double baseStart) {
        if (age < 0) return baseStart;                                          // pressing the round the breech still refuses
        double out = CrewAutoloaderRules.RAM_TICKS * 0.45, dwell = CrewAutoloaderRules.RAM_TICKS * 0.1;
        if (age <= out) return stroke * ease(age / out);
        if (age <= out + dwell) return stroke;
        double back = CrewAutoloaderRules.RAM_TICKS - out - dwell;
        return stroke * (1 - ease((age - out - dwell) / back));
    }

    /** Mouth to breech face along the bore. */
    public static double stroke() {
        return HOUSING_GAP + RAIL_GAP + LEN + GAP;
    }

    /** Mouth to the round's base where it lies in the lifted tray. */
    public static double baseStart() {
        return HOUSING_GAP + RAIL_GAP + (LEN - ROUND_LEN) + 0.0;
    }

    /** How far the round has moved toward the breech when the chain tip is at {@code reach} (0 until the tip meets its base). */
    public static double roundTravel(double reach) {
        return Math.max(0, reach - baseStart());
    }

    /**
     * How far the round has moved toward the breech {@code age} ticks after the breech took it (-1: not yet): it goes in with
     * the chain tip and stays in the bore while the chain goes back (frame sheets 11-18: it came back out with the chain).
     */
    public static double roundTravelAt(double age) {
        if (age < 0) return 0;
        return roundTravel(chainReach(Math.min(age, CrewAutoloaderRules.RAM_TICKS * 0.45), stroke(), baseStart()));
    }

    /** The round is still (partly) outside the breech: its base has not reached the breech face. */
    public static boolean roundVisible(double travel) {
        return travel < ROUND_LEN + GAP - 1e-3;
    }

    // ---- stub: catch, chute, hatch, throw (T-90)

    /** The catcher's bottom centre: beside the breech on {@code sideSign} (+1 right / -1 left as built), below the line. */
    public static double[] catcher(double[] anchor, double fx, double fz, int sideSign) {
        double[] s = side(fx, fz);
        double[] p = add(anchor, new double[]{fx, 0, fz}, -CATCH_BACK);
        p = add(p, s, CATCH_SIDE * sideSign);
        return new double[]{p[0], anchor[1] - 0.62, p[2]};
    }

    /**
     * The catcher's stay (frame sheets 11-18: catcher, chute and hatch hung in the air beside the breech): back from the
     * catcher's rear face to the hoist rails' plane, then across to the near rail - behind the lifted cassette and outside
     * the breech. Two segments {from, to} as built.
     */
    public static double[][][] stay(double[] pick, double[] axisXZ, double[] anchor, double fx, double fz, double deg, int sideSign) {
        double[] c = catcher(anchor, fx, fz, sideSign);
        double y = c[1] + CATCH_H / 2;
        double[] s = side(fx, fz);
        double[][] rl = rails(pick, axisXZ, anchor, fx, fz, deg);
        double[] post = add(new double[]{rl[0][0], y, rl[0][2]}, s, RAIL_HALF * sideSign);
        double[] p1 = add(new double[]{c[0], y, c[2]}, new double[]{fx, 0, fz}, -CATCH_D / 2);
        double off = (c[0] - post[0]) * s[0] + (c[2] - post[2]) * s[2];
        double[] p2 = add(post, s, off);
        return new double[][][]{{p1, p2}, {p2, post}};
    }

    /** The roof hatch's centre, above the catcher (drawn only in a roof). */
    public static double[] hatch(double[] anchor, double fx, double fz, int sideSign) {
        double[] c = catcher(anchor, fx, fz, sideSign);
        return new double[]{c[0], anchor[1] + HATCH_UP, c[2]};
    }

    /** Stub timeline (ticks after the shot): out of the breech into the catcher, up the chute, the throw, the hatch. */
    public static final int EJ_CATCH = 8, EJ_LIFT = 10, EJ_FLY = 22, EJ_HATCH_OPEN = 5, EJ_HATCH_HOLD = 18;

    /** The hatch lid's opening (deg, 0 closed .. 105 open) {@code t} ticks after the shot. */
    public static double hatchDeg(double t) {
        double o0 = EJ_CATCH + EJ_LIFT - EJ_HATCH_OPEN;                       // opens just before the stub reaches it
        double c0 = o0 + EJ_HATCH_OPEN + EJ_HATCH_HOLD;
        if (t < o0) return 0;
        if (t < o0 + EJ_HATCH_OPEN) return 105 * ease((t - o0) / EJ_HATCH_OPEN);
        if (t < c0) return 105;
        if (t < c0 + EJ_HATCH_OPEN) return 105 * (1 - ease((t - c0) / EJ_HATCH_OPEN));
        return 0;
    }

    /** Half the stub's length: it comes to rest standing, its centre this high over the surface it lands on. */
    public static final double STUB_HALF = 0.3;

    /** Throw speed (blocks / tick) back along -F and up, and gravity (blocks / tick^2). */
    public static final double THROW_BACK = 0.15, THROW_UP = 0.30, THROW_SIDE = 0.03, G = 0.04;

    /**
     * Where the thrown stub leaves from: under a roof the hatch (it is pushed straight up to it), with an open top just over
     * the catcher (user 11-19: no chute standing over the gun - it is kicked out of the catcher).
     */
    public static double[] launch(double[] anchor, double fx, double fz, int sideSign, boolean roof) {
        if (roof) {
            double[] h = hatch(anchor, fx, fz, sideSign);
            return new double[]{h[0], h[1] + 0.05, h[2]};
        }
        double[] c = catcher(anchor, fx, fz, sideSign);
        return new double[]{c[0], c[1] + CATCH_H + KICK, c[2]};
    }

    /**
     * The stub {@code t} ticks after the shot: {x, y, z, spinDeg, phase} - phase 0 sliding out of the breech's rear and down
     * into the catcher, 1 pushed up out of it ({@link #launch}), 2 flying (spinning end over end), 3 landed (at {@code landY}).
     */
    public static double[] stub(double t, double[] anchor, double fx, double fz, int sideSign, double landY, boolean roof) {
        double[] f = {fx, 0, fz};
        double[] face = add(anchor, f, -0.5);
        double[] c = catcher(anchor, fx, fz, sideSign);
        double[] inC = {c[0], c[1] + 0.12, c[2]};
        double[] h = launch(anchor, fx, fz, sideSign, roof);
        if (t < EJ_CATCH) {
            double k = ease(t / EJ_CATCH);
            double[] back = add(face, f, -0.45);
            double[] p = k < 0.5 ? lerp(face, back, k * 2) : lerp(back, inC, (k - 0.5) * 2);
            return new double[]{p[0], p[1], p[2], 0, 0};
        }
        if (t < EJ_CATCH + EJ_LIFT) {
            double k = ease((t - EJ_CATCH) / EJ_LIFT);
            double[] p = lerp(inC, h, k);
            return new double[]{p[0], p[1], p[2], 90 * k, 1};
        }
        double ft = t - EJ_CATCH - EJ_LIFT;
        double[] s = side(fx, fz);
        double vx = -fx * THROW_BACK + s[0] * THROW_SIDE * sideSign, vz = -fz * THROW_BACK + s[2] * THROW_SIDE * sideSign;
        double y0 = h[1];
        double tl = landTime(y0, landY);
        if (ft < tl) {
            return new double[]{h[0] + vx * ft, y0 + THROW_UP * ft - G / 2 * ft * ft, h[2] + vz * ft, 90 + 28 * ft, 2};
        }
        return new double[]{h[0] + vx * tl, landY, h[2] + vz * tl, 90, 3};
    }

    /** Ticks of the throw until it comes down to {@code landY} from {@code y0}. */
    public static double landTime(double y0, double landY) {
        double a = G / 2, b = -THROW_UP, c = landY - y0;                     // y0 + up t - g/2 t^2 = landY
        double disc = b * b - 4 * a * c;
        return disc < 0 ? EJ_FLY : (-b + Math.sqrt(disc)) / (2 * a);
    }

    /** Where the real spent cartridge is put down (the same throw's landing point). */
    public static double[] landing(double[] anchor, double fx, double fz, int sideSign, double landY, boolean roof) {
        double[] s = stub(1e6, anchor, fx, fz, sideSign, landY, roof);
        return new double[]{s[0], s[1], s[2]};
    }

    // ---- the carousel's turn (shortest way; time grows with the angle: ~6 s a load next door, ~15 s half round)

    /** Signed shortest turn (deg) from {@code from} to {@code to}: (-180, 180]. */
    public static double shortest(double from, double to) {
        double d = ((to - from) % 360 + 360) % 360;
        return d > 180 ? d - 360 : d;
    }

    /** A cassette's angle on the carousel (deg) when the carousel is at 0: its units' middle. */
    public static double cassetteDeg(int start, int units) {
        return (start + (units - 1) / 2.0) * 360.0 / CrewAutoloaderRules.SLOTS;
    }

    // ---- vectors

    public static double[] add(double[] a, double[] b, double k) {
        return new double[]{a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k};
    }

    /**
     * Points on an oriented box (centre {@code c}, half sizes {@code hx} across (side), {@code hy} up, {@code hz} along
     * (forward)) for the clipping self-check: a grid every {@code step} including the faces. Axes: fwd (unit), up (unit),
     * side = fwd x up.
     */
    public static java.util.List<double[]> boxPoints(double[] c, double[] fwd, double[] up, double hx, double hy, double hz, double step) {
        double[] s = {fwd[1] * up[2] - fwd[2] * up[1], fwd[2] * up[0] - fwd[0] * up[2], fwd[0] * up[1] - fwd[1] * up[0]};
        java.util.List<double[]> out = new java.util.ArrayList<>();
        int nx = Math.max(1, (int) Math.ceil(2 * hx / step)), ny = Math.max(1, (int) Math.ceil(2 * hy / step)), nz = Math.max(1, (int) Math.ceil(2 * hz / step));
        for (int i = 0; i <= nx; i++) for (int j = 0; j <= ny; j++) for (int k = 0; k <= nz; k++) {
            double a = -hx + 2 * hx * i / nx, b = -hy + 2 * hy * j / ny, d = -hz + 2 * hz * k / nz;
            out.add(new double[]{c[0] + s[0] * a + up[0] * b + fwd[0] * d, c[1] + s[1] * a + up[1] * b + fwd[1] * d, c[2] + s[2] * a + up[2] * b + fwd[2] * d});
        }
        return out;
    }
}
