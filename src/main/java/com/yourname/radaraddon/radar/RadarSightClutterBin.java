package com.yourname.radaraddon.radar;

import net.minecraft.network.FriendlyByteBuf;

/** Nearest search radar GIT clutter, 16 az × 8 range uint8. Top-level DTO. */
public final class RadarSightClutterBin {
    public static final int AZ = 16;
    public static final int RNG = 8;
    public static final int CELLS = AZ * RNG;

    public final float ox, oy, oz, range;
    public final float headingDeg, halfDeg;
    public final boolean lookDown;
    /** True = sea/GIT cyan, false = land orange. */
    public final boolean sea;
    public final byte[] power;

    public RadarSightClutterBin(float ox, float oy, float oz, float range,
                                float headingDeg, float halfDeg, boolean lookDown, boolean sea, byte[] power) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.range = range;
        this.headingDeg = headingDeg;
        this.halfDeg = halfDeg;
        this.lookDown = lookDown;
        this.sea = sea;
        this.power = power != null && power.length >= CELLS ? power : new byte[CELLS];
    }

    public int pwr(int az, int rng) {
        if (az < 0 || az >= AZ || rng < 0 || rng >= RNG) return 0;
        return power[az * RNG + rng] & 0xFF;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeFloat(ox);
        buf.writeFloat(oy);
        buf.writeFloat(oz);
        buf.writeFloat(range);
        buf.writeFloat(headingDeg);
        buf.writeFloat(halfDeg);
        buf.writeBoolean(lookDown);
        buf.writeBoolean(sea);
        for (int i = 0; i < CELLS; i++) {
            buf.writeByte(power[i]);
        }
    }

    public static RadarSightClutterBin decode(FriendlyByteBuf buf) {
        float ox = buf.readFloat();
        float oy = buf.readFloat();
        float oz = buf.readFloat();
        float range = buf.readFloat();
        float hdg = buf.readFloat();
        float half = buf.readFloat();
        boolean down = buf.readBoolean();
        boolean sea = buf.readBoolean();
        byte[] p = new byte[CELLS];
        for (int i = 0; i < CELLS; i++) {
            p[i] = buf.readByte();
        }
        return new RadarSightClutterBin(ox, oy, oz, range, hdg, half, down, sea, p);
    }
}
