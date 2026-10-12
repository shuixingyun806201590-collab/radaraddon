package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.sensor.EmClimateSlice;
import net.minecraft.network.FriendlyByteBuf;

/** Compact EM climate for one radar origin. Top-level: not nested on EventBus. */
public final class RadarSightClimate {
    public final float ox, oy, oz, range, headingDeg;
    public final float rain01, fog01, lightning01, kFactor;
    public final byte ductKind;
    public final float ductBaseY, ductTopY, ductStrength;
    public final float skipMinR, skipMaxR;
    public final byte seaState, biomeClass;

    public RadarSightClimate(float ox, float oy, float oz, float range, float headingDeg,
                             float rain01, float fog01, float lightning01, float kFactor,
                             byte ductKind, float ductBaseY, float ductTopY, float ductStrength,
                             float skipMinR, float skipMaxR, byte seaState, byte biomeClass) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.range = range;
        this.headingDeg = headingDeg;
        this.rain01 = rain01;
        this.fog01 = fog01;
        this.lightning01 = lightning01;
        this.kFactor = kFactor;
        this.ductKind = ductKind;
        this.ductBaseY = ductBaseY;
        this.ductTopY = ductTopY;
        this.ductStrength = ductStrength;
        this.skipMinR = skipMinR;
        this.skipMaxR = skipMaxR;
        this.seaState = seaState;
        this.biomeClass = biomeClass;
    }

    public static RadarSightClimate of(EmClimateSlice c, float ox, float oy, float oz, float range, float headingDeg) {
        if (c == null) c = EmClimateSlice.EMPTY;
        return new RadarSightClimate(ox, oy, oz, range, headingDeg,
                c.rain01, c.fog01, c.lightning01, c.kFactor,
                c.ductKind, c.ductBaseY, c.ductTopY, c.ductStrength,
                c.skipMinR, c.skipMaxR, (byte) c.seaState, c.biomeClass);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeFloat(ox);
        buf.writeFloat(oy);
        buf.writeFloat(oz);
        buf.writeFloat(range);
        buf.writeFloat(headingDeg);
        buf.writeByte(u01(rain01));
        buf.writeByte(u01(fog01));
        buf.writeByte(u01(lightning01));
        buf.writeShort(clampi((int) Math.round(kFactor * 100.0), 90, 240));
        buf.writeByte(ductKind);
        buf.writeFloat(ductBaseY);
        buf.writeFloat(ductTopY);
        buf.writeByte(u01(ductStrength));
        buf.writeShort(clampi((int) skipMinR, 0, 65535));
        buf.writeShort(clampi((int) skipMaxR, 0, 65535));
        buf.writeByte(seaState);
        buf.writeByte(biomeClass);
    }

    public static RadarSightClimate decode(FriendlyByteBuf buf) {
        float ox = buf.readFloat();
        float oy = buf.readFloat();
        float oz = buf.readFloat();
        float range = buf.readFloat();
        float heading = buf.readFloat();
        float rain = buf.readUnsignedByte() / 255f;
        float fog = buf.readUnsignedByte() / 255f;
        float lightning = buf.readUnsignedByte() / 255f;
        float k = buf.readShort() / 100f;
        byte ductKind = buf.readByte();
        float base = buf.readFloat();
        float top = buf.readFloat();
        float ductS = buf.readUnsignedByte() / 255f;
        float skipMin = buf.readUnsignedShort();
        float skipMax = buf.readUnsignedShort();
        byte sea = buf.readByte();
        byte biome = buf.readByte();
        return new RadarSightClimate(ox, oy, oz, range, heading, rain, fog, lightning, k,
                ductKind, base, top, ductS, skipMin, skipMax, sea, biome);
    }

    private static int u01(float v) {
        if (v <= 0f) return 0;
        if (v >= 1f) return 255;
        return (int) (v * 255f + 0.5f);
    }

    private static int clampi(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
