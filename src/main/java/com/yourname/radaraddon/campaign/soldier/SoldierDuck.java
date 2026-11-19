package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierThreats.*;

/**
 * SOLDIER-4A: one squad's duck state (kept on SoldierSquad; rules in SoldierThreats). Pure Java, top-level (project rule).
 */
public final class SoldierDuck {
    public int kind = NONE;
    public long until = Long.MIN_VALUE / 2, first = Long.MIN_VALUE / 2, airCoolUntil = Long.MIN_VALUE / 2;
    public double x, y, z;
    /** Bumped on every fresh start (a soldier restarts its own prone / cover timers). */
    public int serial;

    public boolean active(long now) {
        return kind != NONE && now < until;
    }

    /** A blast at x, y, z. Returns true when this started a new duck (the squad calls ARTY). */
    public boolean blast(long now, double bx, double by, double bz) {
        boolean fresh = !active(now) || kind != BLAST;
        // a blast taking over an aircraft duck: the aircraft cool-down still starts from that duck (no fresh 400 after the blast)
        if (fresh && active(now) && kind == AIR) airCoolUntil = Math.max(airCoolUntil, Math.max(until, now + BLAST_HOLD) + AIR_COOLDOWN);
        if (fresh) { kind = BLAST; first = now; serial++; x = bx; y = by; z = bz; }
        until = Math.min(first + MAX, Math.max(until, now + BLAST_HOLD));
        return fresh;
    }

    /** An aircraft low overhead. Returns true when this started a new duck (the squad calls DRONE). */
    public boolean air(long now) {
        if (active(now)) {
            if (kind == AIR) until = Math.min(first + MAX, Math.max(until, now + AIR_HOLD));
            return false;   // a blast duck stays a blast duck
        }
        if (kind == AIR && until > Long.MIN_VALUE / 2) { airCoolUntil = Math.max(airCoolUntil, until + AIR_COOLDOWN); kind = NONE; }
        if (now < airCoolUntil) return false;
        kind = AIR;
        first = now;
        serial++;
        until = now + AIR_HOLD;
        return true;
    }

    /** Called each second: an aircraft duck that ran out starts the cool-down. */
    public void expire(long now) {
        if (kind != NONE && now >= until) {
            if (kind == AIR) airCoolUntil = Math.max(airCoolUntil, until + AIR_COOLDOWN);
            kind = NONE;
        }
    }
}
