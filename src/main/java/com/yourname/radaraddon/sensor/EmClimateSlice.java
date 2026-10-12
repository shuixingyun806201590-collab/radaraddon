package com.yourname.radaraddon.sensor;

/** Frozen EM climate for one dimension. Zero Minecraft types. */
public final class EmClimateSlice {
    public static final byte DUCT_NONE = 0;
    public static final byte DUCT_EVAP = 1;
    public static final byte DUCT_SURFACE = 2;
    public static final byte DUCT_ELEVATED = 3;
    public static final byte DUCT_VALLEY = 4;

    public static final byte BIOME_UNKNOWN = 0;
    public static final byte BIOME_OCEAN = 1;
    public static final byte BIOME_SHALLOW = 2;
    public static final byte BIOME_DEEP = 3;
    public static final byte BIOME_COAST = 4;
    public static final byte BIOME_DESERT = 5;
    public static final byte BIOME_FOREST = 6;
    public static final byte BIOME_MOUNTAIN = 7;
    public static final byte BIOME_SNOW = 8;
    public static final byte BIOME_SWAMP = 9;

    public static final EmClimateSlice EMPTY = new EmClimateSlice(
            0, 0, 0, 0.55f, 2, 1.333f, DUCT_NONE, 0, 0, 0,
            BIOME_UNKNOWN, 0, 0, 0, 0);

    public final float rain01;
    public final float thunder01;
    public final float fog01;
    public final float day01;
    public final int seaState;
    public final float kFactor;
    public final byte ductKind;
    public final float ductBaseY;
    public final float ductTopY;
    public final float ductStrength;
    public final byte biomeClass;
    public final float lightning01;
    public final float skipMinR;
    public final float skipMaxR;
    public final long climateVer;

    public EmClimateSlice(float rain01, float thunder01, float fog01, float day01, int seaState,
                          float kFactor, byte ductKind, float ductBaseY, float ductTopY, float ductStrength,
                          byte biomeClass, float lightning01, float skipMinR, float skipMaxR, long climateVer) {
        this.rain01 = (float) SensorMath.clamp(rain01, 0, 1);
        this.thunder01 = (float) SensorMath.clamp(thunder01, 0, 1);
        this.fog01 = (float) SensorMath.clamp(fog01, 0, 1);
        this.day01 = (float) SensorMath.clamp(day01, 0, 1);
        this.seaState = SensorMath.clampi(seaState, 0, 6);
        this.kFactor = (float) SensorMath.clamp(kFactor, 0.9, 2.4);
        this.ductKind = ductKind;
        this.ductBaseY = ductBaseY;
        this.ductTopY = ductTopY;
        this.ductStrength = (float) SensorMath.clamp(ductStrength, 0, 1);
        this.biomeClass = biomeClass;
        this.lightning01 = (float) SensorMath.clamp(lightning01, 0, 1);
        this.skipMinR = Math.max(0, skipMinR);
        this.skipMaxR = Math.max(this.skipMinR, skipMaxR);
        this.climateVer = climateVer;
    }

    public boolean raining() {
        return rain01 > 0.08f;
    }

    public boolean ducting() {
        return ductKind != DUCT_NONE && ductStrength > 0.08f;
    }

    public boolean thunderNoise() {
        return thunder01 > 0.15f || lightning01 > 0.25f;
    }
}
