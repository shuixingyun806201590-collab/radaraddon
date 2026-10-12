package com.yourname.radaraddon.flight;

/** Frozen for one server tick. World reads and weather decisions occur outside the kernel. */
public final class EnvironmentSnapshot {
    public double windX, windY, windZ;
    public double densityKgPerBlock3 = 1.225;
    public double gravityX, gravityY = -10, gravityZ;
    /** Optional inputs for sampleEnvironment; gusts default off. */
    public double meanWindX, meanWindY, meanWindZ, gustAmplitude;
    public double seaLevelDensity = 1.225;

    public void copyFrom(EnvironmentSnapshot e) {
        windX=e.windX; windY=e.windY; windZ=e.windZ; densityKgPerBlock3=e.densityKgPerBlock3;
        gravityX=e.gravityX; gravityY=e.gravityY; gravityZ=e.gravityZ;
        meanWindX=e.meanWindX; meanWindY=e.meanWindY; meanWindZ=e.meanWindZ;
        gustAmplitude=e.gustAmplitude; seaLevelDensity=e.seaLevelDensity;
    }

    public boolean isFinite() {
        return Double.isFinite(windX) && Double.isFinite(windY) && Double.isFinite(windZ)
                && Double.isFinite(densityKgPerBlock3) && densityKgPerBlock3 >= 0
                && Double.isFinite(gravityX) && Double.isFinite(gravityY) && Double.isFinite(gravityZ);
    }
}
