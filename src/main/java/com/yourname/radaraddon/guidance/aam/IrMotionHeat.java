package com.yourname.radaraddon.guidance.aam;

/**
 * Engine heat inferred from motion, for ships whose propulsion we cannot read.
 * TAOV AI aircraft fly on the helm's own forces and carry no thruster block we recognise, so the block scan
 * reads 0 and every IR shot at them was refused as COLD. Anything holding horizontal speed is running an engine;
 * a parked hull or a falling wreck (mostly vertical speed) stays cold.
 * Pure: no Minecraft types, so the stub test compiles it directly.
 */
public final class IrMotionHeat {
    /** Below this horizontal speed (blocks/s) a hull is treated as parked or drifting. */
    public static final double MIN_SPEED = 5.0;
    /** Horizontal speed (blocks/s) that reads as one reference jet at full thrust. */
    public static final double JET_SPEED = 60.0;
    /** Floor and cap in reference jets. The cap stays below a flare (2.5 jets) so flares still decoy. */
    public static final double MIN_JETS = 0.25;
    public static final double MAX_JETS = 2.0;

    private IrMotionHeat() {}

    public static double of(double vx, double vz, double jetUnit) {
        double speed = Math.hypot(vx, vz);
        if (!Double.isFinite(speed) || speed < MIN_SPEED) return 0.0;
        double jets = Math.max(MIN_JETS, Math.min(MAX_JETS, speed / JET_SPEED));
        return jets * jetUnit;
    }
}
