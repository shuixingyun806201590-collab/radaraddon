package com.yourname.radaraddon.munition;

/**
 * Bomb drag classes (user 10-23: "不用每个炸弹参数都不一样，只用分类 高阻 低阻 普通"). k0 is the sea-level ballistic
 * coefficient 0.5 * rho * Cd * A / m per block: deceleration (blocks/s^2) = k0 * density ratio * speed^2 (blocks/s). Per
 * tick that is the same number times the speed in blocks/tick squared. Terminal speeds at sea level with 9.81 gravity:
 * LOW ~550 m/s, NORMAL ~395 m/s, HIGH ~120 m/s. Top-level type, no game classes.
 */
public enum BombDrag {
    /** Slim low-drag body (Mk-82 class: 227 kg, 0.27 m, Cd 0.2): JDAM kits, penetrators, nuclear gravity bombs. */
    LOW(3.2e-5, "低阻"),
    /** General-purpose blunt bomb (FAB-250 class: 250 kg, 0.33 m, Cd 0.3). */
    NORMAL(6.3e-5, "普通"),
    /** Retarded bomb (Snakeye fins / ballute open after release, Cd ~1.1 on ~0.25 m^2): falls steeply behind the aircraft. */
    HIGH(7.0e-4, "高阻");

    public final double k0;
    public final String label;

    BombDrag(double k0, String label) { this.k0 = k0; this.label = label; }
}
