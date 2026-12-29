package com.yourname.radaraddon.cannon;

/** A supply case holds up to 250 rounds, independently of the receiving magazine. */
public final class AircraftCannonRules {
    public static final int CAPACITY = 250;
    private AircraftCannonRules() {}
    public static boolean armoredCore(String namespace, String path) {
        return path.endsWith("_core") || (("taov_core".equals(namespace) || "vscontrolcraft".equals(namespace))
                && ("ai_manager".equals(path) || "ai_schematic".equals(path)));
    }
    public static int remaining(int n) { return Math.max(0, Math.min(CAPACITY, n)); }
}
