package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.crew.CrewDriveIntent;
import com.yourname.radaraddon.crew.CrewDriveRules;

/**
 * CREW-P2 (user 11-17: "hook up all our mod's tracks and tyres"): a crew driver's intent → the override numbers, by what the
 * vehicle runs on. Pure (only the identified ground models), shared by {@link TrackDriveBackend} and the GV bench's crew runs
 * (tools/ai/ground/GroundBench, real wheel solver).
 * <ul>
 *   <li>{@link #TRACKS}: tracks only (light / heavy / giant) - side speeds, turns on the spot ({@link GroundModel#T72} limits);</li>
 *   <li>{@link #CAR}: road wheels only (CT-1 tyres of any size, standard wheels) - front-wheel steering + electronic differential
 *       ({@link GroundModel#IFV_W} limits);</li>
 *   <li>{@link #MIXED}: tracks and road wheels - the tracks keep the side speeds (on the spot too), the road wheels steer with
 *       the same key (T72 limits).</li>
 * </ul>
 * Landing gear never drives. Top-level.
 */
public final class CrewWheelMapping {
    private CrewWheelMapping() {}

    public static final int NONE = 0, TRACKS = 1, CAR = 2, MIXED = 3;

    public static int kindOf(boolean tracks, boolean roadWheels) {
        return tracks ? (roadWheels ? MIXED : TRACKS) : roadWheels ? CAR : NONE;
    }

    /** ({@code vNow}: the hull's current speed along its front, m/s.) {left, right, brake}: tracked side speeds (reverse in the low gears; full steer = the turn rate × half the track). */
    public static double[] tracks(CrewDriveIntent in, GroundModel m, double vNow) {
        double vRev = m.maxSpeed(2);
        double v = CrewDriveRules.speed(in.throttle(), m.maxSpeed(), vRev);
        double side = Math.min(m.maxSpeed(1), m.pivotRate(Double.isFinite(vNow) ? vNow : v) * m.effTrack / 2);
        return CrewDriveRules.tracks(in, m.maxSpeed(), vRev, side, vNow);
    }

    /** {left, right, brake, steer}: road wheels (car model). */
    public static double[] car(CrewDriveIntent in, GroundModel m) {
        double[] c = CrewDriveRules.car(in, m.maxSpeed(), m.maxReverse(), m.wheelbase, m.effTrack, m.steerMax);
        return new double[]{c[0], c[1], c[3], c[2]};
    }

    /** {left, right, brake, steer}: tracks drive by side speeds, the road wheels on the same hull steer. */
    public static double[] mixed(CrewDriveIntent in, GroundModel tracks, double vNow) {
        double[] t = tracks(in, tracks, vNow);
        return new double[]{t[0], t[1], t[2], in.steerRight()};
    }
}
