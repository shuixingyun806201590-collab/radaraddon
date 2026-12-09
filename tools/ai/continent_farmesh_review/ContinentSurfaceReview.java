package com.yourname.radaraddon.worldgen.continent;

/** Boundary fixtures use the real guide and surface helper; no Minecraft or replacement guide implementation. */
public final class ContinentSurfaceReview {
    private static int checks;
    private static void require(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static ContinentGuide guide(float water) {
        float[] field = new float[64];
        return new ContinentGuide(12345, new double[]{-40,40,40,-40}, new double[]{-40,-40,40,40},
                -64, -64, 8, 8, 16, field, field, field, field, field, field,
                new float[]{0}, new float[]{0}, new float[]{20}, new float[]{water}, new int[]{0,1});
    }

    public static void main(String[] args) {
        ContinentGuide high = guide(100.75f);
        require(ContinentSurface.riverWater(null, 0, 0) == ContinentSurface.NO_WATER, "absent guide gained water");
        require(ContinentSurface.height(null, 0, 0, 52) == 52, "absent guide changed native surface");
        require(ContinentSurface.riverWater(high, 0, 0) == 100, "fractional water level not floored");
        require(ContinentSurface.height(high, 0, 0, 95) == 101, "heightmap +1 convention lost");
        require(ContinentSurface.height(high, 0, 0, 180) == 180, "higher native terrain was lowered to water");
        require(ContinentSurface.riverWater(high, 9, 0) == 100, "inner channel edge should be wet");
        require(ContinentSurface.riverWater(high, 10, 0) == ContinentSurface.NO_WATER, "exact half-width edge should be dry");
        require(ContinentSurface.riverWater(high, -10, 0) == ContinentSurface.NO_WATER, "negative half-width edge should be dry");
        require(ContinentSurface.height(high, 11, 0, 99) == 99, "bank acquired river water");
        require(ContinentSurface.riverWater(guide(20.75f), 0, 0) == 63, "river water fell below feature minimum 63");
        require(ContinentSurface.height(guide(20.75f), 0, 0, 60) == 64, "sea-level water surface is off by one");
        require(ContinentSurface.riverWater(high, 5000, -5000) == ContinentSurface.NO_WATER, "far away column gained water");
        System.out.println("CONTINENT_SURFACE_RESULT checks=" + checks + " failed=0");
    }
}
