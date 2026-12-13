package com.yourname.radaraddon.campaign.soldier;

/** Finite grenade inventory and one authoritative throw. Pure Java; transient actions never survive a load. */
public final class SoldierGrenadeState {
    public static final int LOADOUT = 2, PERSONAL_GAP = 240, RETRY_GAP = 40;
    private int ammo = -1;
    private long readyAt, started = -1;
    private boolean released;

    /** Legacy kit carriers are provisioned exactly once. An empty inventory never refills from its prop. */
    public boolean provision(boolean hasKit) {
        if (ammo >= 0 || !hasKit) return false;
        ammo = LOADOUT;
        return true;
    }

    public int ammo() { return ammo; }
    public boolean active() { return started >= 0; }
    public long started() { return started; }
    public boolean released() { return released; }
    public boolean ready(long now) { return ammo > 0 && !active() && now >= readyAt; }

    public boolean begin(long now) {
        if (now < 0 || !ready(now)) return false;
        started = now;
        released = false;
        return true;
    }

    public boolean due(long now) {
        return active() && !released && now - started >= SoldierGrenadePose.RELEASE
                && now - started < SoldierGrenadePose.LENGTH;
    }

    /** Called only after addFreshEntity returned true. A second callback cannot spend another grenade. */
    public boolean commitRelease(long now) {
        if (!due(now) || ammo <= 0) return false;
        ammo--;
        released = true;
        readyAt = now + PERSONAL_GAP;
        return true;
    }

    /** Expired or time-rewound actions end without a belated projectile. */
    public boolean finish(long now) {
        if (!active() || now >= started && now - started < SoldierGrenadePose.LENGTH) return false;
        cancel(now);
        return true;
    }

    public void cancel(long now) {
        if (active() && !released) readyAt = Math.max(readyAt, now + RETRY_GAP);
        started = -1;
        released = false;
    }

    public void retry(long now) { readyAt = Math.max(readyAt, now + RETRY_GAP); }

    public int remainingCooldown(long now) {
        return (int) Math.max(0, Math.min(PERSONAL_GAP, readyAt - now));
    }

    /** Inventory and bounded remaining cooldown only; no target, pose or pending release is restored. */
    public void restore(int storedAmmo, int remaining, long now) {
        ammo = Math.max(-1, Math.min(LOADOUT, storedAmmo));
        readyAt = now + Math.max(0, Math.min(PERSONAL_GAP, remaining));
        started = -1;
        released = false;
    }
}
