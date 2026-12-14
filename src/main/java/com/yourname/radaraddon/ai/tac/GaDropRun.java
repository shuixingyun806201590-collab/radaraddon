package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.radionet.AirdropCatalog;

/**
 * PA-4: the transport's track. Pure ({@link TacV} and {@code java.lang}, plus the picture types
 * {@link #command} needs). Heading 0 points +Z. The initial point is {@link AirdropCatalog#IP_DIST}
 * short of the zone and the exit is {@link AirdropCatalog#EXIT_DIST} past it, both on that line.
 * Top-level.
 */
public final class GaDropRun {
    public static final int INBOUND = 0, RUN = 1, EGRESS = 2, GONE = 3;
    /** Horizontal metres: inbound becomes the drop run inside this of the initial point. */
    public static final double CARGO_CRUISE = 100, CARGO_RUN = 75;
    public static final double IP_GATE = 300;

    private GaDropRun() {}

    public static TacV direction(double heading) {
        return new TacV(Math.sin(heading), 0, Math.cos(heading));
    }

    public static TacV ip(TacV zone, double heading) {
        return zone.flat().sub(direction(heading).scale(AirdropCatalog.IP_DIST));
    }

    public static TacV exitPoint(TacV zone, double heading) {
        return zone.flat().add(direction(heading).scale(AirdropCatalog.EXIT_DIST));
    }

    public static TacV waypoint(int phase, TacV zone, double heading) {
        if (phase == INBOUND) return ip(zone, heading);
        if (phase == RUN) return exitPoint(zone, heading);
        return zone.flat().add(direction(heading).scale(AirdropCatalog.GONE_DIST));
    }

    /**
     * Next phase. Inbound becomes the run inside {@link #IP_GATE} of the initial point. The run
     * becomes the egress once the aircraft is at or past the exit along the heading. The egress
     * comes back inbound while people are still aboard and {@code passes} is under
     * {@link AirdropCatalog#MAX_PASSES}; {@code passes} at the cap is gone; an empty aircraft
     * flies out to {@link AirdropCatalog#GONE_DIST} and is then gone.
     */
    public static int step(int phase, TacV pos, TacV zone, double heading, int passes, boolean anyAboard) {
        TacV flat = pos.flat();
        TacV dir = direction(heading);
        if (phase == INBOUND) return flat.sub(ip(zone, heading)).len() <= IP_GATE ? RUN : INBOUND;
        if (phase == RUN) return flat.sub(exitPoint(zone, heading)).dot(dir) >= 0 ? EGRESS : RUN;
        if (phase == EGRESS) {
            if (passes >= AirdropCatalog.MAX_PASSES) return GONE;
            if (anyAboard) return INBOUND;
            if (flat.sub(zone.flat()).dot(dir) >= AirdropCatalog.GONE_DIST) return GONE;
            return EGRESS;
        }
        return GONE;
    }

    /** Run speed is the drop speed; every other phase is cruise. */
    public static double speed(int phase, double cruise) {
        return phase == RUN ? AirdropCatalog.DROP_SPEED : cruise;
    }

    /** The whole track is flown at the drop height. */
    public static double agl(int phase) {
        return AirdropCatalog.DROP_AGL;
    }

    /*
     * PA-5 (user 11-23: "76运输机...机动很鬼畜 一直在上下飞 然后掉头的时候不是那种大型机回转而是战斗机的机动"): the transport is
     * flown as a heavy aircraft. TAOV's ai_flight turns toward the commanded direction at its own (fighter) rates, so the command
     * itself is limited here: the heading being flown turns at most TURN_RATE and never leads the nose by more than NOSE_LEAD (a
     * shallow bank, a wide turn, never a reversal of the direction that the flight control would fly as a loop or split-S); the
     * return to the run is a racetrack (out, a wide turn onto a downwind leg TURN_R x 2 to the side, a wide turn back onto the
     * line before the initial point). Height is held about an absolute height (the drop point's ground + DROP_AGL, raised
     * over higher ground below or ahead) with a slow first-order loop and small climb limits, slewed: the old loop chased the
     * height over the ground under the aircraft at 1/80 per metre and its descent tripped the floor guard's look-ahead into a
     * climb, a see-saw. Attack aircraft never come here (only p.drop != null).
     */
    /** Heading rate (rad/s, about standard rate) and how far the flown heading may lead the nose. */
    public static final double TURN_RATE = Math.toRadians(3), NOSE_LEAD = Math.toRadians(12);
    /** Climb / descent limits (dir.y), their slew per second, the height loop's time constant (s), clearance (m), carrot (m). */
    public static final double CLIMB_MAX = 0.08, DESCENT_MAX = 0.06, CLIMB_SLEW = 0.12, ALT_TAU = 10, CLEAR = 60, LOOK = 900;

    /** The turn radius at speed v flown at TURN_RATE. */
    public static double turnRadius(double v) {
        return Math.max(25, v) / TURN_RATE;
    }

    /** World yaw from the current nose (+Z at zero), used only while staging an empty transport. */
    public static double stagingYaw(double course, double noseX, double noseZ) {
        return wrap(course - Math.atan2(noseX,noseZ));
    }

    /** Missing terrain must not be treated as sea level on a cargo route. */
    public static double clearance(double ground, int ceiling) {
        return Double.isFinite(ground) ? ground + 90 : ceiling + 45.0;
    }

    /** Angle a - b wrapped to (-pi, pi]. */
    public static double wrap(double a) {
        a = a % (2 * Math.PI);
        if (a > Math.PI) a -= 2 * Math.PI;
        if (a <= -Math.PI) a += 2 * Math.PI;
        return a;
    }

    /** The flown heading after one step toward {@code want}: at most TURN_RATE x dt, and within NOSE_LEAD of the nose. */
    public static double turn(double cur, double want, double nose, double dt) {
        double step = TURN_RATE * Math.max(0, dt);
        double d = wrap(want - cur);
        double next = cur + Math.max(-step, Math.min(step, d));
        double lead = wrap(next - nose);
        if (lead > NOSE_LEAD) next = nose + NOSE_LEAD;
        else if (lead < -NOSE_LEAD) next = nose - NOSE_LEAD;
        return wrap(next);
    }

    /** Across the run line (m, + = to the side of {@code perp}: +X for heading 0). */
    public static double cross(TacV pos, TacV zone, double heading) {
        TacV d = direction(heading);
        return pos.flat().sub(zone.flat()).dot(new TacV(d.z, 0, -d.x));
    }

    /** Along the run line from the zone (m). */
    public static double along(TacV pos, TacV zone, double heading) {
        return pos.flat().sub(zone.flat()).dot(direction(heading));
    }

    /** The end of the downwind leg: TURN_R behind the initial point, 2 x TURN_R to {@code side} of the line. */
    public static TacV downwind(TacV zone, double heading, int side, double v) {
        TacV d = direction(heading);
        double r = turnRadius(v);
        return ip(zone, heading).sub(d.scale(r)).add(new TacV(d.z, 0, -d.x).scale(side * 2 * r));
    }

    /** Where to point: the downwind point on leg 1, else a carrot LOOK ahead on the run line (not short of the initial point inbound). */
    public static TacV aim(int phase, int leg, TacV pos, TacV zone, double heading, int side, double v) {
        if (phase == INBOUND && leg == 1) return downwind(zone, heading, side, v);
        double a = along(pos, zone, heading) + LOOK;
        if (phase == INBOUND) a = Math.max(a, -AirdropCatalog.IP_DIST);
        if (phase == RUN) a = Math.min(a, AirdropCatalog.EXIT_DIST + LOOK);
        return zone.flat().add(direction(heading).scale(a));
    }

    /** The height to hold (absolute y): the drop height over the zone's ground, raised to CLEAR over the ground below / ahead. */
    public static double targetY(TacV zone, double y, double agl, double aglAhead) {
        return Math.max(zone.y + AirdropCatalog.DROP_AGL, Math.max(y - agl, y - aglAhead) + CLEAR);
    }

    /** The commanded climb after one step: first order toward targetY at ALT_TAU, limited, slewed at CLIMB_SLEW per second. */
    public static double climb(double last, double y, double target, double speed, double dt) {
        double want = (target - y) / ALT_TAU / Math.max(20, speed);
        want = Math.max(-DESCENT_MAX, Math.min(CLIMB_MAX, want));
        double step = CLIMB_SLEW * Math.max(0, dt);
        return last + Math.max(-step, Math.min(step, want - last));
    }

    /** One tick. While {@code since} is 0 the aircraft holds (seats are still filling) and the phase does not advance. */
    public static GaCommand command(GaPicture p, GaMemory m) {
        GaDropOrder o = p.drop;
        if (o == null || o.zone == null) return new GaCommand(GaMode.PATROL, p.nose, p.cruise, "没有空投航线");
        if (o.since <= 0) {
            TacV hold = p.nose.flat().len() > 0.2 ? p.nose.flat().unit() : direction(o.heading);
            return new GaCommand(GaMode.PATROL, hold, 0, "等伞兵坐稳");
        }
        double cruise = p.cruise > 1 ? p.cruise : 55, dt = p.dt > 0 ? p.dt : 1 / 20.0;
        int prev = o.phase;
        int next = o.phase == INBOUND && o.leg == 1 ? INBOUND : step(o.phase, p.pos, o.zone, o.heading, o.passes, o.anyAboard);
        if (prev == EGRESS && next == INBOUND) {
            o.passes++;
            o.leg = 1;
            o.side = cross(p.pos, o.zone, o.heading) < 0 ? -1 : 1;
        }
        o.phase = next;
        if (o.leg == 1 && along(p.pos, o.zone, o.heading) <= along(downwind(o.zone, o.heading, o.side, cruise), o.zone, o.heading)) o.leg = 0;
        TacV h = aim(o.phase, o.leg, p.pos, o.zone, o.heading, o.side, cruise).sub(p.pos).flat();
        double want = h.len() < 1 ? o.heading : Math.atan2(h.x, h.z);
        TacV nf = p.nose.flat();
        double noseH = nf.len() > 0.2 ? Math.atan2(nf.x, nf.z) : want;
        if (!Double.isFinite(o.cmdHeading)) o.cmdHeading = noseH;
        o.cmdHeading = turn(o.cmdHeading, want, noseH, dt);
        double speed = o.heavyCargo && o.phase == RUN ? CARGO_RUN : speed(o.phase, cruise);
        o.climbCmd = climb(o.climbCmd, p.pos.y, Math.max(o.terrainFloor, targetY(o.zone, p.pos.y, p.agl, p.aglAhead)), p.vel.len() > 5 ? p.vel.len() : speed, dt);
        double flat = Math.sqrt(Math.max(0, 1 - o.climbCmd * o.climbCmd));
        String why = switch (o.phase) {
            case RUN -> "空投通场";
            case EGRESS -> "空投脱离";
            case GONE -> "空投离场";
            default -> o.leg == 1 ? "大半径回转，三边返场" : "飞向进入点";
        };
        return new GaCommand(GaMode.APPROACH, direction(o.cmdHeading).scale(flat).add(new TacV(0, o.climbCmd, 0)), speed, why);
    }
}
