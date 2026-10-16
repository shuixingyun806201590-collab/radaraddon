package com.yourname.radaraddon.sensor;

public final class RadarJamRules {
    private RadarJamRules() {}

    public static boolean anyJam(RadarJamVerdict v) {
        return v != null && (v.inBeam || v.dome || v.forcedBlind);
    }

    public static boolean suppressed(RadarJamVerdict v) {
        if (v == null) return false;
        if (v.forcedBlind) return true;
        return v.inBeam ? !v.hdn : v.dome;
    }

    public static JamLockState lockState(RadarJamVerdict v) {
        return lockState(v, false);
    }

    public static JamLockState lockState(RadarJamVerdict v, boolean targetBurn) {
        if (v == null) return JamLockState.CLEAR;
        if (v.forcedBlind) return JamLockState.BLIND;
        if (v.inBeam && !v.hdn) return JamLockState.BEAM;
        if (v.inBeam) return JamLockState.CLEAR;
        if (v.dome) return JamLockState.DOME;
        return JamLockState.CLEAR;
    }

    public static boolean burnLamp(RadarJamVerdict v, boolean targetBurn) {
        if (v == null) v = RadarJamVerdict.NONE;
        JamLockState state = lockState(v, targetBurn);
        return v.hdn || (targetBurn && state != JamLockState.BEAM && state != JamLockState.BLIND);
    }
}
