package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.flight.FlightAssemblyEngine;
import com.yourname.radaraddon.flight.FlightAssemblyInput;
import com.yourname.radaraddon.flight.FlightAssemblyModule;
import com.yourname.radaraddon.flight.FlightKernel;
import com.yourname.radaraddon.flight.MunitionProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Gameplay assembly map v1 for ordinary modular HE/AP. Not a measured weapon and not a retune
 * of warhead yield: explosions stay in {@link OrdinanceWarhead}.
 *
 * <p>Ordinals match {@link OrdinanceKind} (MOTOR 0 … FILLER 13). One saved segment is one block
 * ({@link OrdinanceScan#MAX_LEN}). Thrust acceleration matches the old per-tick adds
 * {@link OrdinanceBallisticFlight#BOOST_ACCEL} and {@link OrdinanceBallisticFlight#HIGH_THRUST}
 * converted with 20 ticks/second, then multiplied by the stamped engine factors
 * {@code ord_mid}/{@code ord_term} (default {@link OrdinanceBuild#DEFAULT_ACCEL}).
 * Diesel units use {@link OrdinanceBuild#TANK_CAP}; 1000 units = 1 kg so a full tank is 10 kg.
 * That scale cancels out of thrust/weight and is here for inertia review.
 */
public final class OrdinanceModuleMap {
    public static final int VERSION = 1;
    /** {@link OrdinanceKind#values()} length. Unknown ordinals are not CHARGE. */
    public static final int CODE_LIMIT = 14;
    public static final int MAX_SEGMENTS = 16;
    public static final int MOTOR = 0;
    public static final int CHARGE = 1;
    public static final int CORE = 2;
    public static final int NOSE = 3;
    public static final int NOSE_AP = 4;
    public static final int NOSE_GAS = 5;
    public static final int NOSE_NUKE = 6;
    public static final int NOSE_CLUSTER = 7;
    public static final int NOSE_NAPALM = 8;
    public static final int GUIDE_SARH = 9;
    public static final int GUIDE_ARH = 10;
    public static final int GUIDE_LASER = 11;
    public static final int ECM = 12;
    public static final int FILLER = 13;
    /** Cited from {@link OrdinanceBuild#TANK_CAP} via the 1000-units-per-kg map. */
    public static final double DIESEL_UNITS_PER_KG = 1000.0;
    public static final double SEGMENT_LENGTH = 1.0;
    public static final double SEGMENT_RADIUS = 0.5;
    /** {@link OrdinanceBallisticFlight#BOOST_TICKS} / 20. */
    public static final double BOOST_SECONDS = 2.4;
    /** Map v1 sustain. Not a second copy of the old cruise envelope. */
    public static final double SUSTAIN_SECONDS = 8.0;
    public static final double BOOST_FUEL_FRACTION = 0.35;
    /** blocks/tick^2 * 400 = blocks/s^2. */
    public static final double BOOST_ACCEL = 40.0;
    public static final double SUSTAIN_ACCEL = 48.0;

    private OrdinanceModuleMap() {}

    public static boolean legal(int code) {
        return code >= 0 && code < CODE_LIMIT;
    }

    /** Ordinary HE/AP body. Seekers, cores and special warheads stay on the old flight path. */
    public static boolean ordinarySegment(int code) {
        return code == MOTOR || code == CHARGE || code == NOSE || code == NOSE_AP || code == FILLER;
    }

    public static double dryKg(int code) {
        return switch (code) {
            case MOTOR -> 40.0;
            case CHARGE -> 15.0;
            case NOSE -> 30.0;
            case NOSE_AP -> 45.0;
            case FILLER -> 20.0;
            default -> throw new IllegalArgumentException("segment has no assembly mass");
        };
    }

    /**
     * @param fuelUnits actual diesel already aboard, never the tank quota
     * @param midAccel stamped {@code ord_mid}, or {@link OrdinanceBuild#DEFAULT_ACCEL} when absent
     * @param termAccel stamped {@code ord_term}, same default
     */
    public static MunitionProfile profile(int[] codes, int fuelUnits, double midAccel, double termAccel) {
        if (codes == null || codes.length < 1 || codes.length > MAX_SEGMENTS) {
            throw new IllegalArgumentException("ordinance layout length");
        }
        if (fuelUnits < 0 || !Double.isFinite(midAccel) || !Double.isFinite(termAccel) || midAccel <= 0 || termAccel <= 0) {
            throw new IllegalArgumentException("ordinance fuel or accel");
        }
        int nose = -1;
        int charges = 0;
        int motors = 0;
        for (int code : codes) {
            if (!ordinarySegment(code)) throw new IllegalArgumentException("ordinance segment is not ordinary HE/AP");
            if (code == NOSE || code == NOSE_AP) {
                if (nose >= 0) throw new IllegalArgumentException("ordinance has two noses");
                nose = code;
            } else if (code == CHARGE) charges++;
            else if (code == MOTOR) motors++;
        }
        if (nose < 0) throw new IllegalArgumentException("ordinance has no HE/AP nose");
        double fuelKg = fuelUnits / DIESEL_UNITS_PER_KG;
        if (fuelKg > 0 && charges == 0) throw new IllegalArgumentException("ordinance fuel has no tank");
        double eachFuel = charges == 0 ? 0.0 : fuelKg / charges;
        List<FlightAssemblyModule> modules = new ArrayList<>(codes.length);
        for (int i = 0; i < codes.length; i++) {
            double center = (i + 0.5) * SEGMENT_LENGTH;
            modules.add(new FlightAssemblyModule(center, SEGMENT_LENGTH, SEGMENT_RADIUS,
                    dryKg(codes[i]), codes[i] == CHARGE ? eachFuel : 0.0));
        }
        FlightAssemblyEngine engine = null;
        if (motors > 0 && fuelKg > 0) {
            engine = new FlightAssemblyEngine(BOOST_SECONDS, SUSTAIN_SECONDS,
                    BOOST_ACCEL * midAccel, SUSTAIN_ACCEL * termAccel, BOOST_FUEL_FRACTION);
        }
        return FlightKernel.assemble(MunitionProfile.prototypeOrdinance(), new FlightAssemblyInput(modules, engine));
    }
}
