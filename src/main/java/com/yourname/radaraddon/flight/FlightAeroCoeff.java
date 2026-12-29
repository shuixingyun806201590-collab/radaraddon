package com.yourname.radaraddon.flight;

/**
 * 气动系数。二次阻力在标称极速附近与推力平衡：coeff = 推力（格/tick²） / 极速²。
 * 对地/对海的持续过载低于空空/地空，诱导阻力更高。
 */
public final class FlightAeroCoeff {

    private FlightAeroCoeff() {}

    public static final double AGM_G_MID = 150.0;
    public static final double AGM_G_TERM = 190.0;
    public static final double AGM_INDUCED = 0.0060;
    public static final double CRUISE_G_MID = 60.0;
    public static final double CRUISE_G_TERM = 78.0;
    public static final double CRUISE_INDUCED = 0.011;
    public static final double ARM_G_MID = 74.0;
    public static final double ARM_G_TERM = 98.0;
    public static final double ARM_INDUCED = 0.0085;
    public static final double GROUND_G_MID = 90.0;
    public static final double GROUND_G_TERM = 118.0;
    public static final double GROUND_INDUCED = 0.008;
    public static final double AAM_MED_G_MID = 260.0;
    public static final double AAM_MED_G_TERM = 330.0;
    public static final double AAM_MED_INDUCED = 0.0024;
    public static final double AAM_RADAR_A_G_MID = 250.0;
    public static final double AAM_RADAR_A_G_TERM = 315.0;
    public static final double AAM_RADAR_A_INDUCED = 0.0023;
    public static final double AAM_RADAR_D_G_MID = 300.0;
    public static final double AAM_RADAR_D_G_TERM = 380.0;
    public static final double AAM_RADAR_D_INDUCED = 0.0019;
    public static final double AAM_FAR_G_MID = 250.0;
    public static final double AAM_FAR_G_TERM = 320.0;
    public static final double AAM_FAR_INDUCED = 0.0015;
    public static final double MANPADS_G_MID = 160, MANPADS_G_TERM = 200, MANPADS_INDUCED = .0038;
    public static final double SHIP_AA_G_MID = 220, SHIP_AA_G_TERM = 270, SHIP_AA_INDUCED = .0030;
    public static final double IR_1_G_MID = 220, IR_1_G_TERM = 265, IR_1_INDUCED = .0032;
    public static final double IR_2_G_MID = 320, IR_2_G_TERM = 380, IR_2_INDUCED = .0026;
    public static final double IR_3_G_MID = 420, IR_3_G_TERM = 500, IR_3_INDUCED = .0042;
    public static final double DUAL_G_MID = 210, DUAL_G_TERM = 260, DUAL_INDUCED = .0022;
    // Generic fallback for uncatalogued short-range airframes.
    public static final double AAM_IR_G_MID = 340.0;
    public static final double AAM_IR_G_TERM = 400.0;
    public static final double AAM_IR_INDUCED = 0.0014;
    public static final double SAM_G_MID = 260.0;
    public static final double SAM_G_TERM = 330.0;
    public static final double SAM_INDUCED = 0.0017;

    /** 推力（格/tick 每 tick）与极速（格/tick）对齐的二次阻力系数。 */
    public static double balance(double thrustPerTick, double maxBlocksPerTick) {
        if (maxBlocksPerTick <= 1.0e-6) return 0.0;
        return Math.max(0.0, thrustPerTick) / (maxBlocksPerTick * maxBlocksPerTick);
    }
}
