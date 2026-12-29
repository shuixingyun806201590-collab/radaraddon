package com.yourname.radaraddon.cannon;

/** One call per server tick. Only successful launches advance the heat and cadence. */
public final class CannonCycle {
    private final AircraftCannonProfile gun;
    private int spin, delay, heat, cooling, burst, phase;
    public CannonCycle(AircraftCannonProfile gun) { this.gun = gun; }
    /** Integral of linearly decreasing angular speed after the last powered tick. */
    public static float coastDegrees(AircraftCannonProfile model, float elapsed) {
        int duration = model == AircraftCannonProfile.HEAVY ? 22 : 5;
        float t = Math.max(0, Math.min(duration, elapsed));
        return (model.rapid() ? 145 : 60) * t * (1 - .5f * t / duration);
    }
    public int heat() { return heat; }
    public int cooling() { return cooling; }
    public int burst() { return burst; }
    public int spin() { return spin; }

    public void restore(int heat, int cooling) {
        this.heat = Math.min(gun.threshold, Math.max(0, heat));
        this.cooling = Math.min(gun.cooldown, Math.max(0, cooling));
        if (gun.thermal() && this.heat == gun.threshold && this.cooling == 0) this.cooling = gun.cooldown;
        spin = burst = delay = phase = 0;
    }

    public int advance(boolean powered, int available) {
        if (delay > 0) delay--;
        if (cooling > 0) {
            cooling--;
            heat = (int)Math.ceil((double)cooling * gun.threshold / gun.cooldown);
            spin = burst = 0;
            return 0;
        }
        if (!powered || available == 0) {
            spin = burst = 0;
            heat = Math.max(0, heat - 2);
            return 0;
        }
        if (spin < gun.spinUp) {
            spin++;
            return 0;
        }
        if (delay > 0) return 0;
        int limit = gun.thermal() ? gun.threshold - heat : available;
        return Math.min(Math.min(limit, available), gun.volley);
    }

    public void fired(int n) {
        if (n <= 0) return;
        // At 20 Hz the 180 and 45 RPM intervals repeat as 7/7/6 and 27/27/26 ticks.
        delay = gun.interval;
        if ((gun == AircraftCannonProfile.SINGLE_40 || gun == AircraftCannonProfile.SINGLE_75) && ++phase == 3) {
            phase = 0;
            delay--;
        }
        burst = Math.min(20, burst + n);
        if (gun.thermal()) {
            heat += n;
            if (heat >= gun.threshold) {
                cooling = gun.cooldown;
                spin = burst = 0;
            }
        }
    }
}
