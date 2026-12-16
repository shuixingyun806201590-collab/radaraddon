package com.yourname.radaraddon.dhground.client.cloud;

/** Plain Java test. Compile with CloudTerrainGrid.java, no game client or chunk I/O. */
public final class TerrainCheck extends CloudTerrainGrid {
    private int calls, profile;
    private boolean mesh = true;
    @Override boolean farEnabled() { return mesh; }
    @Override int surface(int x, int z, boolean far) {
        ++calls;
        return switch (profile) {
            case 0 -> UNKNOWN;
            case 1 -> column(63, true);
            case 2 -> column(x > 0 ? 104 : x < 0 ? 176 : 140, false);
            case 3 -> column(x == 0 && z == 0 ? 70 : 186, false);
            case 4 -> column(Math.floorMod(x * 31 + z * 13, 240) + 64, false);
            case 5 -> column(x == 0 && z == 0 ? 203 : 116, x != 0 || z != 0);
            default -> throw new AssertionError(profile);
        };
    }
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
    private int tick;
    private void frames(int count, double x, double z) {
        for (int i = 0; i < count; ++i) {
            calls = 0;
            boolean present = advance(x, z, ++tick);
            int measured = calls;
            check(measured <= (mesh ? 80 : 40), "probe budget");
            for (int pass = 0; pass < 3; ++pass)
                check(advance(x, z, tick) == present && calls == measured, "sampled more than once per tick");
            for (float v : packed) check(Float.isFinite(v), "non-finite uniform");
        }
    }
    private void setup(int type) {
        clear();
        profile = type;
        frames(16, 0, 0);
    }
    private void test() {
        int near = (3 * SIDE + 3) * 4, far = near + CELLS * 4;
        check(morning(23999, 1) == morning(0, 0), "day wrap");
        check(morning(-24000, 0) == 1 && morning(6000, 0) == 0, "dawn");
        setup(0);
        for (float f : packed) check(f == 0, "invented surface");
        setup(1);
        for (int k = 0; k < packed.length; k += 4)
            check(packed[k] == 63 && packed[k+1] == 1 && packed[k+2] == 0 && packed[k+3] == 1, "water");
        mesh = false;
        frames(1, 0, 0);
        check(packed[far+3] > 0 && packed[far+3] < 1, "missing tile hard cut");
        frames(7, 0, 0);
        check(packed[far+3] == 0 && packed[near+3] == 1, "native terrain only");
        mesh = true;
        setup(2);
        check(packed[near+2] > .9f && packed[far+2] > .55f, "windward rise");
        setup(3);
        check(packed[near+2] == -1 && packed[far+2] == -1, "valley");
        setup(5);
        check(packed[near+1] == .5f && packed[near+2] == 1, "island");
        setup(4);
        float[] old = packed.clone();
        frames(1, -1, -1);
        for (int i = 0; i < 7; ++i) for (int j = 0; j < 7; ++j) for (int ring : new int[]{0, CELLS}) {
            int from = (ring + j * SIDE + i) * 4;
            int to = from + (SIDE + 1) * 4;
            for (int k = 0; k < 4; ++k) check(old[from+k] == packed[to+k], "shifted in world space");
        }
        frames(1, 29999000.25, -29999000.125);
        for (int k = 3; k < packed.length; k += 4) check(packed[k] <= .125f, "teleport reused old data");
        check(Math.abs(shiftX(29999000.25, false) - 3.00625f) < .00001f, "large coordinate drift");
        check(Math.abs(shiftZ(-29999000.125, false) - 3.996875f) < .00001f, "negative coordinate drift");
        profile = 0;
        frames(16, 29999000.25, -29999000.125);
        for (float f : packed) check(f == 0, "stale site");
        System.out.println("TerrainCheck passed: " + tick + " ticks, world anchoring, relief, coastal water, missing data and bounded probes");
    }
    public static void main(String... args) { new TerrainCheck().test(); }
}
