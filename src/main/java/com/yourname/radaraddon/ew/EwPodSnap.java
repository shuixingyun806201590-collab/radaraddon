package com.yourname.radaraddon.ew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** 机载 HUD / ESM 电子战条。必须顶层类，禁止塞进 Packet/Screen。 */
public final class EwPodSnap {
    public static final EwPodSnap EMPTY = new EwPodSnap(false, EwMode.OFF, 0, 0, false, 0, 0, 0,
            false, 0f, 0, 0, (byte) 0);

    public final boolean hasEw;
    public final EwMode mode;
    public final int fePct;
    public final int effectPct;
    public final boolean hasDesignate;
    public final double desX;
    public final double desY;
    public final double desZ;
    public final boolean hasCue;
    public final float cueDeg;
    public final int dfPct;
    public final int jamRemainSec;
    public final byte flags;

    public EwPodSnap(boolean hasEw, EwMode mode, int fePct, int effectPct,
                     boolean hasDesignate, double desX, double desY, double desZ) {
        this(hasEw, mode, fePct, effectPct, hasDesignate, desX, desY, desZ,
                false, 0f, 0, 0, (byte) 0);
    }

    public EwPodSnap(boolean hasEw, EwMode mode, int fePct, int effectPct,
                     boolean hasDesignate, double desX, double desY, double desZ,
                     boolean hasCue, float cueDeg, int dfPct, int jamRemainSec, byte flags) {
        this.hasEw = hasEw;
        this.mode = mode != null ? mode : EwMode.OFF;
        this.fePct = Math.max(0, Math.min(100, fePct));
        this.effectPct = Math.max(0, Math.min(100, effectPct));
        this.hasDesignate = hasDesignate;
        this.desX = desX;
        this.desY = desY;
        this.desZ = desZ;
        this.hasCue = hasCue;
        this.cueDeg = cueDeg;
        this.dfPct = Math.max(0, Math.min(100, dfPct));
        this.jamRemainSec = Math.max(0, jamRemainSec);
        this.flags = flags;
    }

    public static void write(FriendlyByteBuf buf, EwPodSnap s) {
        if (s == null) s = EMPTY;
        buf.writeBoolean(s.hasEw);
        buf.writeByte(s.mode.ordinal());
        buf.writeByte(s.fePct);
        buf.writeByte(s.effectPct);
        buf.writeBoolean(s.hasDesignate);
        if (s.hasDesignate) {
            buf.writeDouble(s.desX);
            buf.writeDouble(s.desY);
            buf.writeDouble(s.desZ);
        }
        buf.writeBoolean(s.hasCue);
        if (s.hasCue) buf.writeFloat(s.cueDeg);
        buf.writeByte(s.dfPct);
        buf.writeShort(s.jamRemainSec);
        buf.writeByte(s.flags);
    }

    public static EwPodSnap read(FriendlyByteBuf buf) {
        boolean has = buf.readBoolean();
        EwMode mode = EwMode.byOrd(buf.readUnsignedByte());
        int fe = buf.readUnsignedByte();
        int ef = buf.readUnsignedByte();
        boolean des = buf.readBoolean();
        double x = 0, y = 0, z = 0;
        if (des) {
            x = buf.readDouble();
            y = buf.readDouble();
            z = buf.readDouble();
        }
        boolean cue = buf.readBoolean();
        float cueDeg = 0f;
        if (cue) cueDeg = buf.readFloat();
        int df = buf.readUnsignedByte();
        int remain = buf.readUnsignedShort();
        byte flags = buf.readByte();
        return new EwPodSnap(has, mode, fe, ef, des, x, y, z, cue, cueDeg, df, remain, flags);
    }

    public Vec3 designate() {
        return hasDesignate ? new Vec3(desX, desY, desZ) : Vec3.ZERO;
    }

    public boolean dfLive() {
        return (flags & EwShipState.FLAG_DF) != 0;
    }

    public boolean beamLive() {
        return (flags & EwShipState.FLAG_BEAM) != 0;
    }

    public boolean spoofLive() {
        return (flags & EwShipState.FLAG_SPOOF) != 0;
    }

    public boolean hdn() {
        return (flags & EwShipState.FLAG_HDN) != 0;
    }
}
