package com.yourname.radaraddon.campaign.soldier;

import java.util.UUID;

/** Per-squad reservation, owned by a live squad rather than a static map. Stale owners expire. */
public final class SoldierGrenadeGate {
    public static final int SQUAD_GAP = 120;
    private UUID owner;
    private long from, until, next;

    private void expire(long now) {
        if (owner != null && (now < from || now >= until)) owner = null;
    }

    public boolean busy(long now) { expire(now); return owner != null; }

    public boolean owns(UUID who, long now) {
        expire(now);
        return who != null && who.equals(owner);
    }

    public boolean reserve(UUID who, long now) {
        expire(now);
        if (who == null || owner != null || now < next) return false;
        owner = who;
        from = now;
        until = now + SoldierGrenadePose.LENGTH + 8;
        return true;
    }

    public void cancel(UUID who) {
        if (who != null && who.equals(owner)) owner = null;
    }

    public boolean released(UUID who, long now) {
        if (!owns(who, now)) return false;
        next = now + SQUAD_GAP;
        // Keep the owner through the follow-through too, so another member cannot start smoke over this action.
        return true;
    }
}
