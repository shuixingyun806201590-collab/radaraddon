package com.yourname.radaraddon.weather;

/** Immutable server-time visual disturbance; never changes blocks, entities or explosion damage. */
public record WeatherImpulse(long id, long born, double x, double y, double z, float radius, float strength) {
    public static final int LIFE_TICKS = 1800;
    public WeatherImpulse {
        if (id <= 0 || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || Math.abs(x)>30000000 || Math.abs(z)>30000000 || Math.abs(y)>20000000
                || !Float.isFinite(radius) || radius<300 || radius>3200
                || !Float.isFinite(strength) || strength<0.25f || strength>1.5f)
            throw new IllegalArgumentException("Invalid weather impulse");
    }
    public double age(long tick, double partial) { return WeatherMotion.deltaSeconds(tick,partial,born,0); }
    public boolean alive(long tick) { double age=age(tick,0); return age>=0 && age<LIFE_TICKS/20.; }
}
