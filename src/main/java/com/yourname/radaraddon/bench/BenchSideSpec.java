package com.yourname.radaraddon.bench;

import java.util.List;

/**
 * 场景一侧。前 12 项是 EW-11 原样；W3 加 ships / shipsUnset / requirePiloted / requireRadiating。
 * 12 参数构造器给 EW-11 旧调用用，新项取默认值（无舰船、要求 piloted、不要求辐射）。
 */
public record BenchSideSpec(
        String team,
        int iff,
        double ox, double oy, double oz,
        double headingDeg,
        double sx, double sy, double sz,
        List<BenchUnitSpec> units,
        boolean unitsUnset,
        boolean stayStatic,
        List<BenchShipSpec> ships,
        boolean shipsUnset,
        boolean requirePiloted,
        boolean requireRadiating) {

    public BenchSideSpec(String team, int iff,
                         double ox, double oy, double oz,
                         double headingDeg,
                         double sx, double sy, double sz,
                         List<BenchUnitSpec> units, boolean unitsUnset, boolean stayStatic) {
        this(team, iff, ox, oy, oz, headingDeg, sx, sy, sz, units, unitsUnset, stayStatic,
                List.of(), false, true, false);
    }

    public boolean hasShips() {
        return ships != null && !ships.isEmpty();
    }
}
