package com.yourname.radaraddon.munition;

/**
 * Bomb drag classes (user 10-23: "不用每个炸弹参数都不一样，只用分类 高阻 低阻 普通"). k0 is the sea-level ballistic
 * coefficient 0.5 * rho * Cd * A / m per block: deceleration (blocks/s^2) = k0 * density ratio * speed^2 (blocks/s). Per
 * tick that is the same number times the speed in blocks/tick squared. Game-scale terminal speeds at sea level with 9.81 gravity:
 * LOW 160 m/s, NORMAL 115 m/s, HIGH 35 m/s (Mach 1 = 100 m/s). These are gameplay targets, not measured weapon data. Top-level type, no game classes.
 */
public enum BombDrag {
    /** Low-drag tail kits, penetrators and gravity bombs; k0 = game gravity / terminal speed squared. */
    LOW(9.81 / (160.0 * 160.0), "低阻"),
    /** General-purpose bomb; shared 115 m/s target with the rigid-body normal-bomb profiles. */
    NORMAL(9.81 / (115.0 * 115.0), "普通"),
    /** Retarded bomb: brakes strongly and falls behind the releasing aircraft. */
    HIGH(9.81 / (35.0 * 35.0), "高阻");

    public final double k0;
    public final String label;

    BombDrag(double k0, String label) { this.k0 = k0; this.label = label; }
}

