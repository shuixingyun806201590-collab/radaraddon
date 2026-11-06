package com.yourname.radaraddon.cannon.lance;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * 光矛状态广播（通道 radaraddon:light_lance，编号 0，S→C）。
 * v1 字段：id(varint，服务端炮体实体 id，仅作键) phase(byte) stage(byte) heat(ubyte 0..255) flags(byte: 1=命中方块/实体 2=船上)
 * radiators(ubyte) guides(ubyte) charge(ubyte 0..255 前摇进度) from xyz / to xyz（double，世界坐标；to 在非开火时 = from）。
 * v2（船上光束跟手）：flags 含 2（船上）时其后再跟 shipId(varlong) 船坞炮口 xyz(double) 船坞炮轴 xyz(float，单位向量)
 * freeLen(float，未命中时的射程)；客户端每帧用该船渲染变换算炮口/方向（{@link LanceShipBeam}）。不在船上不多发。
 * 解码做有限值与范围检查，坏包丢弃。
 */
public final class LanceBeamPacket {
    public static final int FLAG_HIT = 1;
    public static final int FLAG_SHIP = 2;

    public final int id;
    public final byte phase;
    public final byte stage;
    public final int heat;
    public final int flags;
    public final int radiators;
    public final int guides;
    public final int charge;
    public final double fx, fy, fz, tx, ty, tz;
    /** v2 船上字段（FLAG_SHIP 时有效）。 */
    public long shipId;
    public double ymx, ymy, ymz;
    public float ydx, ydy, ydz;
    public float freeLen;

    /** v2：标上船坞炮口/炮轴（服务端填，客户端每帧按船渲染变换用）。 */
    public LanceBeamPacket ship(long shipId, double mx, double my, double mz, double dx, double dy, double dz, double freeLen) {
        this.shipId = shipId;
        this.ymx = mx;
        this.ymy = my;
        this.ymz = mz;
        this.ydx = (float) dx;
        this.ydy = (float) dy;
        this.ydz = (float) dz;
        this.freeLen = (float) freeLen;
        return this;
    }

    public boolean onShip() {
        return (flags & FLAG_SHIP) != 0 && shipId != 0;
    }

    public LanceBeamPacket(int id, LancePhase phase, LanceStage stage, double heat, int flags, int radiators, int guides,
                           double charge, double fx, double fy, double fz, double tx, double ty, double tz) {
        this(id, (byte) phase.ordinal(), (byte) stage.index, (int) Math.round(clamp01(heat) * 255), flags,
                Math.max(0, Math.min(255, radiators)), Math.max(0, Math.min(255, guides)),
                (int) Math.round(clamp01(charge) * 255), fx, fy, fz, tx, ty, tz);
    }

    private LanceBeamPacket(int id, byte phase, byte stage, int heat, int flags, int radiators, int guides, int charge,
                            double fx, double fy, double fz, double tx, double ty, double tz) {
        this.id = id;
        this.phase = phase;
        this.stage = stage;
        this.heat = heat;
        this.flags = flags;
        this.radiators = radiators;
        this.guides = guides;
        this.charge = charge;
        this.fx = fx;
        this.fy = fy;
        this.fz = fz;
        this.tx = tx;
        this.ty = ty;
        this.tz = tz;
    }

    static double clamp01(double v) {
        return Double.isFinite(v) ? Math.max(0.0, Math.min(1.0, v)) : 0.0;
    }

    public LancePhase phase() { return LancePhase.of(phase); }
    public LanceStage stage() { return LanceStage.of(stage); }
    public double heat01() { return heat / 255.0; }
    public double charge01() { return charge / 255.0; }

    public boolean sane() {
        return Double.isFinite(fx) && Double.isFinite(fy) && Double.isFinite(fz)
                && Double.isFinite(tx) && Double.isFinite(ty) && Double.isFinite(tz)
                && Math.abs(fx) < 3.2e7 && Math.abs(fz) < 3.2e7 && Math.abs(tx) < 3.2e7 && Math.abs(tz) < 3.2e7
                && Math.abs(fy) < 1.0e5 && Math.abs(ty) < 1.0e5
                && phase >= 0 && phase < LancePhase.values().length && stage >= 0 && stage < LanceStage.values().length
                && (!onShip() || (Double.isFinite(ymx) && Double.isFinite(ymy) && Double.isFinite(ymz)
                    && Math.abs(ymx) < 1.0e8 && Math.abs(ymz) < 1.0e8 && Math.abs(ymy) < 1.0e5
                    && Float.isFinite(ydx) && Float.isFinite(ydy) && Float.isFinite(ydz)
                    && Math.abs(ydx * ydx + ydy * ydy + ydz * ydz - 1f) < 0.05f
                    && Float.isFinite(freeLen) && freeLen >= 0f && freeLen <= 4096f));
    }

    public static void encode(LanceBeamPacket m, FriendlyByteBuf b) {
        b.writeVarInt(m.id);
        b.writeByte(m.phase);
        b.writeByte(m.stage);
        b.writeByte(m.heat);
        b.writeByte(m.flags);
        b.writeByte(m.radiators);
        b.writeByte(m.guides);
        b.writeByte(m.charge);
        b.writeDouble(m.fx);
        b.writeDouble(m.fy);
        b.writeDouble(m.fz);
        b.writeDouble(m.tx);
        b.writeDouble(m.ty);
        b.writeDouble(m.tz);
        if ((m.flags & FLAG_SHIP) != 0) {
            b.writeVarLong(m.shipId);
            b.writeDouble(m.ymx);
            b.writeDouble(m.ymy);
            b.writeDouble(m.ymz);
            b.writeFloat(m.ydx);
            b.writeFloat(m.ydy);
            b.writeFloat(m.ydz);
            b.writeFloat(m.freeLen);
        }
    }

    public static LanceBeamPacket decode(FriendlyByteBuf b) {
        int id = b.readVarInt();
        byte phase = b.readByte();
        byte stage = b.readByte();
        int heat = b.readUnsignedByte();
        int flags = b.readUnsignedByte();
        int radiators = b.readUnsignedByte();
        int guides = b.readUnsignedByte();
        int charge = b.readUnsignedByte();
        LanceBeamPacket m = new LanceBeamPacket(id, phase, stage, heat, flags, radiators, guides, charge,
                b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble());
        if ((flags & FLAG_SHIP) != 0) {
            m.ship(b.readVarLong(), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(),
                    b.readFloat());
        }
        return m;
    }

    public static void handle(LanceBeamPacket m, Supplier<NetworkEvent.Context> ctx) {
        if (m.sane()) {
            ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(
                    LanceNetwork.CLIENT_HOOKS, "beam", LanceBeamPacket.class, m));
        }
        ctx.get().setPacketHandled(true);
    }
}
