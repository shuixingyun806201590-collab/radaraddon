package com.yourname.radaraddon.cannon;

/**
 * Reconstruct the barrel between existing block events. The server cycle alone can inhibit fire.
 * Models with no thermal limit use a cosmetic rise over about 90 ticks of sustained fire.
 */
final class CannonBarrelHeat {
    private final AircraftCannonProfile gun;
    private final int limit;
    private long tick = Long.MIN_VALUE, revision = Long.MIN_VALUE;
    private float previous, value;
    private int lock, hold, ramp = 1;

    CannonBarrelHeat(AircraftCannonProfile gun) {
        this.gun = gun;
        limit = gun.thermal() ? gun.threshold : 1;
    }

    // Initial chunk data may arrive before the block entity has a level.
    void bind(long now) { if (tick == Long.MIN_VALUE) tick = now; }

    private int elapsed(long now) {
        if (tick == Long.MIN_VALUE || now < tick) tick = now;
        return (int)Math.min(1000, now - tick);
    }

    int cooling(long now) { return Math.max(0, lock - elapsed(now)); }

    int heat(long now) {
        if (!gun.thermal()) return 0;
        if (lock > 0) return (cooling(now)*limit + gun.cooldown-1)/gun.cooldown;
        return (int)project(elapsed(now));
    }

    private float project(float t) {
        if (lock > 0) return Math.max(0, lock-t)*limit/gun.cooldown;
        float rate = gun.thermal() ? 2 : 1f/120;
        return Math.max(0, value - rate*Math.max(0, t-hold));
    }

    float normalized(long now, float partial) {
        float t = elapsed(now) + (Float.isFinite(partial) ? Math.max(0, Math.min(1, partial)) : 0);
        float current = project(Math.max(0, t-1));
        return (previous + (current-previous)*Math.min(1, t/ramp)) / limit;
    }

    void fire(long now, int rounds) {
        if (rounds < 0 || rounds > gun.volley) return;
        // A powered tick (including motor spin-up) adds no idle cooling.
        float before = project(Math.max(0, elapsed(now)-1));
        previous = normalized(now,0)*limit;
        float step = gun.thermal() ? 1 : Math.min(.25f,gun.interval/90f)/gun.volley;
        value = Math.min(limit, before + step*rounds);
        lock = gun.thermal() && value == limit ? gun.cooldown : 0;
        hold = rounds == 0 ? 0 : gun.interval-1;
        ramp = Math.min(5,hold+1);
        tick = now;
    }

    // A release ends the cosmetic hold between slow shots. No ticking or saved data is needed.
    void release(long now) { hold = Math.min(hold, Math.max(0,elapsed(now)-1)); }
    int hold(long now) { return Math.max(0, hold - elapsed(now)); }
    float amount(long now) { return project(elapsed(now)); }

    void snapshot(long now, long version, float amount, int cooling, int wait) {
        if (version <= revision) return;
        revision = version;
        float next = Float.isFinite(amount) ? Math.min(limit,Math.max(0,amount)) : 0;
        previous = tick == Long.MIN_VALUE ? next : normalized(now,0)*limit;
        value = next;
        lock = Math.min(gun.cooldown,Math.max(0,cooling));
        hold = Math.min(gun.interval-1,Math.max(0,wait));
        ramp = Math.abs(next-previous) > .05f*limit ? 4 : 1;
        tick = now;
    }

    void syncUnversioned(long now, float amount, int cooling) {
        float next = Float.isFinite(amount) ? Math.min(limit, Math.max(0, amount)) : 0;
        previous = tick == Long.MIN_VALUE ? next : normalized(now, 0) * limit;
        value = next;
        lock = Math.min(gun.cooldown, Math.max(0, cooling));
        hold = 0;
        ramp = Math.abs(next - previous) > .05f * limit ? 4 : 1;
        tick = now;
    }
}
