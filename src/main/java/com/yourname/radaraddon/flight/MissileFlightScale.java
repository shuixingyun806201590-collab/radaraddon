package com.yourname.radaraddon.flight;

/** Immutable operator tuning. Never scales an entity's current velocity or remaining fuel. */
public record MissileFlightScale(double speed, double acceleration) {
    public static final double MIN = 0.1, MAX = 16.0;
    /** Neutral scale for excluded entities and solver identity checks; not the world preset. */
    public static final MissileFlightScale DEFAULT = new MissileFlightScale(1, 1);
    /** New saves and /radarmissile reset use this balance preset. Explicit saved settings win. */
    public static final MissileFlightScale WORLD_DEFAULT = new MissileFlightScale(2.5, 2);
    public MissileFlightScale {
        if (!valid(speed) || !valid(acceleration)) throw new IllegalArgumentException("倍率须为 0.1–16 的有限数值");
    }
    public static boolean valid(double n) { return Double.isFinite(n) && n >= MIN && n <= MAX; }
    public boolean isDefault() { return speed == 1 && acceleration == 1; }
    public double quadraticDrag(double base) { return base * acceleration / (speed * speed); }
    public double linearDrag(double retention) {
        return isDefault() ? retention : Math.max(0, 1 - (1 - retention) * acceleration / speed);
    }
    /** Called exactly once on a newly captured sample, after authored speed overrides. */
    public FlightSample apply(FlightSample s) {
        if (isDefault()) return s;
        s.maxSpeed *= speed;
        s.minSpeed *= Math.min(1, speed);
        s.thrustPerTick *= acceleration;
        s.dragCoeff = quadraticDrag(s.dragCoeff);
        s.inducedCoeff = quadraticDrag(s.inducedCoeff);
        s.poweredDrag = linearDrag(s.poweredDrag);
        // Coast cap is a measured velocity, not a baseline parameter. Platform speed is also unscaled.
        return s;
    }
}
