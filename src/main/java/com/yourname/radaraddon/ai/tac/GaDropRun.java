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

    /** One tick. While {@code since} is 0 the aircraft holds (seats are still filling) and the phase does not advance. */
    public static GaCommand command(GaPicture p, GaMemory m) {
        GaDropOrder o = p.drop;
        if (o == null || o.zone == null) return new GaCommand(GaMode.PATROL, p.nose, p.cruise, "没有空投航线");
        if (o.since <= 0) {
            TacV hold = p.nose.flat().len() > 0.2 ? p.nose.flat().unit() : direction(o.heading);
            return new GaCommand(GaMode.PATROL, hold, 0, "等伞兵坐稳");
        }
        int prev = o.phase;
        int next = step(o.phase, p.pos, o.zone, o.heading, o.passes, o.anyAboard);
        if (prev == EGRESS && next == INBOUND) o.passes++;
        o.phase = next;
        TacV aim = waypoint(o.phase, o.zone, o.heading);
        TacV h = aim.sub(p.pos).flat();
        h = h.len() < 1 ? direction(o.heading) : h.unit();
        double climb = Math.max(-0.25, Math.min(0.35, (agl(o.phase) - p.agl) / 80.0));
        double flat = Math.sqrt(Math.max(0, 1 - climb * climb));
        String why = switch (o.phase) {
            case RUN -> "空投通场";
            case EGRESS -> "空投脱离";
            case GONE -> "空投离场";
            default -> "飞向进入点";
        };
        return new GaCommand(GaMode.APPROACH, h.scale(flat).add(new TacV(0, climb, 0)), speed(o.phase, p.cruise > 1 ? p.cruise : 55), why);
    }
}
