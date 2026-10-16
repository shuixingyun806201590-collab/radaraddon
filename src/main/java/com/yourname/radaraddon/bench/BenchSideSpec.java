package com.yourname.radaraddon.bench;

import java.util.List;

public record BenchSideSpec(
        String team,
        int iff,
        double ox, double oy, double oz,
        double headingDeg,
        double sx, double sy, double sz,
        List<BenchUnitSpec> units,
        boolean unitsUnset,
        boolean stayStatic) {}
