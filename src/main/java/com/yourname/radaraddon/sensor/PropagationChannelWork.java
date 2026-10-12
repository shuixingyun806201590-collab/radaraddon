package com.yourname.radaraddon.sensor;

/**
 * Closed-form ITU-inspired EM channel. Gameplay-compressed; never a PE solver.
 * ITU-R P.838-3 rain, P.840 fog, P.526 knife-edge, 4/3-earth k, GIT-lite sea clutter.
 */
public final class PropagationChannelWork {
    private PropagationChannelWork() {}

    public static EmClimateSlice climate(SensorSnapshot snap) {
        return snap != null && snap.climate != null ? snap.climate : EmClimateSlice.EMPTY;
    }

    public static double kFactor(SensorSnapshot snap) {
        return climate(snap).kFactor;
    }

    /** Two-way rain linear SNR multiplier (ITU-R P.838-3 k,α at L/S/C/X). */
    public static double rainMul(SensorSnapshot snap, RadarQuery q, double rangeM) {
        EmClimateSlice c = climate(snap);
        double rMm = rainRate(c);
        if (rMm < 0.4) return 1.0;
        double[] ka = rainKa(q != null ? q.lambda : 0.10);
        double gamma = ka[0] * Math.pow(rMm, ka[1]);
        double km = Math.max(0.05, rangeM) / PropagationChannel.ATTEN_KM_COMP;
        double db = 2.0 * gamma * km;
        return SensorMath.clamp(Math.pow(10.0, -db / 10.0), 0.04, 1.0);
    }

    /** Two-way cloud/fog (P.840-ish Rayleigh). Weak vs rain. */
    public static double fogMul(SensorSnapshot snap, RadarQuery q, double rangeM) {
        EmClimateSlice c = climate(snap);
        if (c.fog01 < 0.04) return 1.0;
        double fGhz = lambdaToGhz(q != null ? q.lambda : 0.10);
        double kl = 0.0003 * fGhz * fGhz;
        double rho = 0.04 + 0.42 * c.fog01;
        double km = Math.max(0.05, rangeM) / PropagationChannel.ATTEN_KM_COMP;
        double db = 2.0 * kl * rho * km;
        return SensorMath.clamp(Math.pow(10.0, -db / 10.0), 0.35, 1.0);
    }

    public static double lightningThreshMul(SensorSnapshot snap, RadarQuery q) {
        EmClimateSlice c = climate(snap);
        if (c.thunder01 < 0.05 && c.lightning01 < 0.05) return 1.0;
        double xish = lambdaToGhz(q != null ? q.lambda : 0.10) / 10.0;
        xish = SensorMath.clamp(xish, 0.1, 1.2);
        double pulse = 0.35 * c.thunder01 + 0.85 * c.lightning01;
        return 1.0 + pulse * (0.25 + 0.55 * xish);
    }

    public static double ductSnrMul(SensorSnapshot snap, RadarQuery q, double ty, double rangeM) {
        EmClimateSlice c = climate(snap);
        if (!c.ducting() || q == null) return 1.0;
        double fGhz = lambdaToGhz(q.lambda);
        if (c.ductKind == EmClimateSlice.DUCT_EVAP && fGhz < 2.2) {
            return 1.0 + 0.08 * c.ductStrength;
        }
        boolean antIn = inDuct(c, q.oy);
        boolean tgtIn = inDuct(c, ty);
        if (c.ductKind == EmClimateSlice.DUCT_ELEVATED) {
            if (tgtIn && antIn) return 1.0 + 0.85 * c.ductStrength;
            if (!tgtIn && ty < c.ductBaseY) return 0.22 + 0.15 * (1.0 - c.ductStrength);
            return 0.70;
        }
        if (antIn && tgtIn) {
            double extra = c.ductKind == EmClimateSlice.DUCT_VALLEY ? 0.55 : 0.70;
            return 1.0 + extra * c.ductStrength * SensorMath.clamp(rangeM / 1800.0, 0.2, 1.0);
        }
        if (c.ductKind == EmClimateSlice.DUCT_VALLEY && !tgtIn) return 0.45;
        return 1.0;
    }

    public static double skipMul(SensorSnapshot snap, double rangeM) {
        EmClimateSlice c = climate(snap);
        if (c.skipMaxR <= c.skipMinR + 8) return 1.0;
        if (rangeM >= c.skipMinR && rangeM <= c.skipMaxR) return 0.12;
        return 1.0;
    }

    public static float fresnel(SensorSnapshot snap, RadarQuery q, float excess, double tx, double tz) {
        if (excess <= 0f) return 1f;
        double lam = q != null && q.lambda > 1e-4 ? q.lambda : 0.10;
        double d = 80.0;
        if (q != null) d = Math.max(24.0, Math.hypot(tx - q.ox, tz - q.oz));
        double d1 = d * 0.45, d2 = d * 0.55;
        double nu = excess * Math.sqrt(2.0 * (d1 + d2) / (lam * d1 * d2)) / PropagationChannel.FRESNEL_COMP;
        if (nu <= -0.7) return 1f;
        double a = Math.sqrt((nu - 0.1) * (nu - 0.1) + 1.0) + nu - 0.1;
        double jDb = 6.9 + 20.0 * Math.log10(Math.max(1e-3, a));
        double lin = Math.pow(10.0, -jDb / 20.0);
        double leak = SensorMath.clamp(lam / 0.10, 0.45, 1.35);
        return (float) SensorMath.clamp(lin * leak, 0.02, 0.98);
    }

    public static double raySag(SensorSnapshot snap, double horiz) {
        double k = kFactor(snap);
        if (horiz < 16) return 0;
        return (horiz * horiz) / (2.0 * k * PropagationChannel.EARTH_R);
    }

    public static double seaGamma(SensorSnapshot snap) {
        EmClimateSlice c = climate(snap);
        double g = SensorMath.clamp(1.0 - 0.12 * c.seaState, 0.22, 1.0);
        if (c.biomeClass == EmClimateSlice.BIOME_SNOW) g = SensorMath.clamp(g * 1.15, 0.22, 1.0);
        return g;
    }

    public static float clutterPower(SensorSnapshot snap, RadarQuery q, double hitR, double elDeg, boolean lookDown) {
        EmClimateSlice c = climate(snap);
        double graze = Math.max(0.15, Math.abs(elDeg));
        double fGhz = lambdaToGhz(q != null ? q.lambda : 0.10);
        boolean sea = c.biomeClass == EmClimateSlice.BIOME_OCEAN
                || c.biomeClass == EmClimateSlice.BIOME_SHALLOW
                || c.biomeClass == EmClimateSlice.BIOME_DEEP
                || c.biomeClass == EmClimateSlice.BIOME_UNKNOWN;
        float p;
        if (sea) {
            double git = 0.10 + 0.07 * c.seaState + 0.035 * Math.log(1.0 + fGhz)
                    + 0.22 * SensorMath.clamp(1.0 - graze / 10.0, 0, 1);
            if (lookDown) git += 0.18;
            p = (float) git;
        } else {
            double land = switch (c.biomeClass) {
                case EmClimateSlice.BIOME_FOREST, EmClimateSlice.BIOME_SWAMP -> 0.42;
                case EmClimateSlice.BIOME_MOUNTAIN -> 0.34;
                case EmClimateSlice.BIOME_DESERT -> 0.16;
                case EmClimateSlice.BIOME_SNOW -> 0.14;
                case EmClimateSlice.BIOME_COAST -> 0.24;
                default -> 0.22;
            };
            p = (float) (land + (lookDown ? 0.10 : 0.04));
        }
        if (c.rain01 > 0.2 && fGhz > 4.0) {
            p += (float) (0.08 * c.rain01 * (fGhz / 10.0));
        }
        if (c.ducting() && sea) p += 0.12f * c.ductStrength;
        double near = SensorMath.clamp(1.0 - hitR / Math.max(80.0, q != null ? q.maxRange * 0.35 : 400), 0, 0.5);
        if (lookDown) p += (float) near;
        return (float) SensorMath.clamp(p, 0.04, 1.6);
    }

    /** MTI: slow radial targets sit in sea-clutter spectrum. Returns SNR scale. */
    public static double mtiMul(SensorSnapshot snap, RadarQuery q, double vx, double vy, double vz,
                               double dx, double dy, double dz, boolean lookDownCell) {
        double R = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (R < 4) return 1.0;
        double inv = 1.0 / R;
        double radial = Math.abs(vx * dx * inv + vy * dy * inv + vz * dz * inv);
        EmClimateSlice c = climate(snap);
        double width = 0.55 + 0.40 * c.seaState;
        if (q != null) width += 0.15 * SensorMath.clamp(q.minSpeedGate, 0.4, 4.0);
        boolean sea = c.biomeClass <= EmClimateSlice.BIOME_DEEP || c.biomeClass == EmClimateSlice.BIOME_UNKNOWN
                || c.biomeClass == EmClimateSlice.BIOME_COAST;
        if (q != null && q.lambda > 0.0 && q.prfHz > 0.0
                && Double.isFinite(q.lambda) && Double.isFinite(q.prfHz)) {
            double v = q.lambda * q.prfHz * 0.5;
            if (v >= 0.1) {
                double ratio = radial / v;
                long n = Math.round(ratio);
                double frac = ratio - Math.floor(ratio);
                double dist = Math.min(frac, 1.0 - frac);
                if (n != 0L && dist < 0.05) {
                    if (lookDownCell || sea) return 0.18;
                    return 0.55;
                }
            }
        }
        if (radial >= width) return 1.0;
        double notch = SensorMath.clamp(radial / Math.max(0.2, width), 0, 1);
        double kill = 0.18 + 0.55 * notch;
        if (lookDownCell || sea) return kill;
        return 0.55 + 0.45 * notch;
    }

    public static double bandGhz(double lambda) {
        return lambdaToGhz(lambda);
    }

    private static boolean inDuct(EmClimateSlice c, double y) {
        if (c.ductTopY <= c.ductBaseY) return false;
        return y >= c.ductBaseY - 1.0 && y <= c.ductTopY + 1.0;
    }

    private static double rainRate(EmClimateSlice c) {
        if (c.thunder01 > 0.4) return 12.0 + 28.0 * c.thunder01;
        if (c.rain01 > 0.08) return 4.0 + 8.0 * c.rain01;
        return 0;
    }

    /** k, α horizontal, L=1 / S=3 / C=6 / X=10 GHz from P.838-3 table 5. */
    private static double[] rainKa(double lambda) {
        double f = lambdaToGhz(lambda);
        if (f < 2.0) return new double[]{0.0000259, 0.9691};
        if (f < 4.5) return new double[]{0.0001390, 1.2322};
        if (f < 8.0) return new double[]{0.0007056, 1.5900};
        return new double[]{0.01217, 1.2571};
    }

    private static double lambdaToGhz(double lambda) {
        if (lambda < 1e-4) return 3.0;
        return SensorMath.clamp(0.30 / lambda, 0.8, 12.0);
    }
}
