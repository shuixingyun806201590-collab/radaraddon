package com.yourname.radaraddon.limb;

/**
 * One transient controller per hull. Pure intent at 20 Hz, no entity queries or
 * physics writes. The actuator owns path clearance, allegiance checks and the arm.
 */
public final class StalkerBrain {
    public static final int STALK = 0, STARE = 1, FLANK = 2, ENGAGE = 3, CRIPPLED = 4;
    public static final int WARNING = 4, MEMORY = 12, RETRY = 16;
    public static final double WOUNDED = 0.35;
    public static final int SEEK = 0, KITE = 1, DIVE = 2, STOMP = 3;
    public int state = STALK, band;
    static int band(StalkerSense s) {
        if (!s.s50 || !s.visible || !Double.isFinite(s.combatRange) || s.combatRange<0) return SEEK;
        return s.combatRange < 6 ? STOMP : s.combatRange < 16 ? DIVE : s.combatRange <= 38 ? KITE : SEEK;
    }

    double pitch(StalkerSense s) {
        if (!s.s50 || s.supporting || state==CRIPPLED || band==STOMP) return 0;
        if (s.diving) return -16;
        if (band==DIVE) return -10-6*unit((16-s.combatRange)/10);
        return s.depression ? -12 : 0;
    }
    /** Positive speed in blocks/s. Side selects a bypass. high and climb are unit weights. */
    public double speed, side = 1, high, climb;
    public boolean look, feint, retreat, guard;
    /** One-tick edges. fling remains latched between requests so the grab may take many ticks. */
    public boolean alert, charge, grab, fling;

    private long last = Long.MIN_VALUE, seen, stareEnd, lookAt, strikeAt, retryAt, backUntil;
    private int target = -1, team, attempts;
    private boolean armed;

    static double strikeRange(StalkerSense s) {
        double fog = Math.max(unit(s.nukeHaze), 0.25 * unit(s.rain) + 0.75 * unit(s.storm));
        return Double.isFinite(s.reach) && s.reach>0 ? s.reach * (0.92 - 0.23 * fog) : 0;
    }

    boolean recovering(long now) { return now<retryAt; }

    /** Check the actual shafts, not the claw height or an elapsed timer. With the yaw
     * centred at launch, 9 degrees at the base and 22 cumulative raise the first
     * thin link by over four blocks. The channel walls still constrain both spars. */
    static boolean lifted(boolean wasLifted,double pitch,double elbow) {
        return wasLifted || Double.isFinite(pitch) && Double.isFinite(elbow)
                && pitch>=9 && pitch+elbow>=22;
    }

    /** Body-local goal measured from the S50 socket. No extension or spare reach needed to scan. */
    static void watch(double[] goal,double span,double wave,double pitch,double yaw) {
        goal[0]=.5-span*.22;
        goal[1]=.5+span*(.37+Math.sin(Math.toRadians(pitch))*Math.cos(wave));
        goal[2]=.5+span*Math.sin(Math.toRadians(yaw))*Math.sin(wave);
    }

    public void tick(StalkerSense s) {
        long now = s.now;
        alert = charge = grab = false;
        if (last == now) return;
        if (last > now || last < now - MEMORY || team != s.team) {
            team = s.team;
            target = -1;
            armed = false;
            retryAt = backUntil = now;
            state = STALK;
        }
        if (last != now - 1) armed = false;
        last = now;
        look = feint = retreat = guard = false;
        band = band(s);
        int lost = Math.min(4, Math.max(0, s.lostLegs));
        double fog = Math.max(unit(s.nukeHaze), 0.25 * unit(s.rain) + 0.75 * unit(s.storm));
        high = 0.22 + 0.48 * fog;
        climb = high;

        // Damage always preempts the warning and grab, even on the release tick.
        if (lost > 0 || s.tailLost || !Double.isFinite(s.health) || s.health < WOUNDED) {
            state = CRIPPLED;
            target = -1;
            armed = false;
            retreat = true;
            guard = !s.tailLost;
            high = climb = 0;
            double limp = 0.74 + 0.26 * Math.sin(now * Math.PI / 6);
            speed = lost == 0 ? 2.5 : (4 - lost) * 0.52 * limp;
            if (s.health <= 0) speed = 0;
            return;
        }
        if (s.s50 && s.stomping) {
            armed=false;
            state=ENGAGE;
            speed=0;
            return;
        }
        if (s.missed) evade(now);
        if (s.busy && !s.missed) {
            armed = false;
            state = ENGAGE;
            speed = 0;
            retryAt = Math.max(retryAt, now + 6);
            return;
        }

        boolean visible = s.visible && s.targetId != -1 && Double.isFinite(s.range) && s.range >= 0;
        if (!visible) {
            if (armed) evade(now);
            if (target != -1 && now - seen <= MEMORY) {
                bypass(now, false);
            } else {
                target = -1;
                state = STALK;
                speed = 1.55 - 0.6 * fog;
            }
            return;
        }
        // The mounted scorpion keeps watching while its legs circle a firing lane.
        look = s.s50 && !s.supporting;
        if (target != s.targetId) {
            target = s.targetId;
            armed = false;
            alert = true;
            int seed = target * 31 + team * 17 + (int) now;
            side = (seed & 1) == 0 ? 1 : -1;
            int pause = s.priority ? 4 : 8 + Math.floorMod(seed, 5);
            stareEnd = now + pause;
            lookAt = now + Math.min(pause - 2, 4 + Math.floorMod(seed, 7));
        }
        seen = now;
        // The blind zone takes precedence over the warning pause, even on first acquisition.
        if (band==STOMP && !s.heavy && !s.supporting) {
            armed=false;
            state=ENGAGE;
            retreat=true;
            speed=s.stomping ? 0 : 2.6;
            return;
        }
        if (now < stareEnd) {
            state = STARE;
            look |= now >= lookAt;
            speed = 0;
            return;
        }

        double reach = Double.isFinite(s.reach) && s.reach > 0 ? s.reach : 0;
        if (s.s50 && !s.heavy && band==SEEK && Double.isFinite(s.combatRange) && !s.supporting) {
            armed=false;
            state=STALK;
            speed=3.9;
            return;
        }
        if (s.s50 && !s.heavy && band==KITE && !s.supporting) {
            armed=false;
            state=FLANK;
            speed=2.45;
            return;
        }
        // A tank is approached until the tail can reach its skin. The arm owns the actual contact.
        if (s.s50 && s.heavy && !s.supporting && reach>0) {
            armed=false;
            state=ENGAGE;
            speed=s.range>strikeRange(s) ? 3.5 : 0;
            return;
        }
        boolean exposed = s.heavy || s.frontFire && band!=DIVE || s.covered;
        boolean close = reach > 0 && s.range <= strikeRange(s);
        boolean canPick = s.isolated || s.player || s.priority || s.s50 && s.infantry && close;
        // Hard safety gates win over utility and interrupt a pending lunge.
        if (armed && (exposed || !canPick || !close || s.supporting)) evade(now);
        if (exposed || now < retryAt || reach == 0 || s.supporting) {
            bypass(now, (s.heavy || s.frontFire) && s.range < Math.max(4, 0.55 * reach));
            return;
        }

        // Rank cover, a quiet approach and a short rush. Small hysteresis avoids
        // alternating aim and movement near the boundary between two choices.
        double proximity = 1 - unit(s.range / (2 * reach));
        double stalk = 0.50 - 0.22 * proximity + (state == STALK ? 0.06 : 0);
        double flank = 0.18 + 0.45 * fog + (canPick ? 0 : 0.60) + (state == FLANK ? 0.06 : 0);
        double engage = 0.11 + 0.64 * proximity + (canPick ? 0.12 : 0)
                + (close ? 0.33 : 0) + (state == ENGAGE ? 0.06 : 0);
        if (flank >= Math.max(stalk, engage) || !canPick) {
            bypass(now, false);
        } else if (stalk > engage) {
            state = STALK;
            speed = 1.85 - 0.55 * fog;
            look = true;
        } else {
            state = ENGAGE;
            look = true;
            speed = 3.9;
            if (!close) return;
            if (!armed) {
                charge = armed = true;
                strikeAt = now + WARNING;
            }
            speed = 0;
            if (now < strikeAt) {
                feint = s.player;
            } else {
                armed = false;
                grab = true;
                fling = ((attempts++ + target) & 1) == 0;
                retryAt = now + RETRY;
            }
        }
    }

    private void evade(long now) {
        armed = false;
        side = -side;
        backUntil = now + 5;
        retryAt = now + RETRY;
    }

    private void bypass(long now, boolean tooClose) {
        state = FLANK;
        retreat = tooClose || now < backUntil;
        speed = retreat ? 2.65 : 3.35;
        high = climb = Math.min(1, high + 0.28);
    }

    private static double unit(double d) {
        return Double.isFinite(d) ? Math.min(1, Math.max(0, d)) : 0;
    }
}
