package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C（扩展通道，协议 3 起）：挂架红外导引头状态，约 10 Hz 只发给 HUD 操作者。
 * 光轴为世界方向；不带热源身份（导引头本来就不知道是什么），只有锁定与信号强度。
 */
public final class IrSeekerHudPacket {
    public final BlockPos rack;
    public final int requestSeq;
    public final int sessionEpoch;
    public final float ax, ay, az;
    public final boolean locked;
    /** 0..255 = 信号 0..1。 */
    public final int signal;
    public final int code;

    public IrSeekerHudPacket(BlockPos rack, int requestSeq, int sessionEpoch, float ax, float ay, float az,
                             boolean locked, int signal, int code) {
        this.rack = rack == null ? BlockPos.ZERO : rack;
        this.requestSeq = requestSeq;
        this.sessionEpoch = sessionEpoch;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
        this.locked = locked;
        this.signal = Math.max(0, Math.min(255, signal));
        this.code = code;
    }

    public static void encode(IrSeekerHudPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.rack);
        buf.writeVarInt(p.requestSeq);
        buf.writeVarInt(p.sessionEpoch);
        buf.writeFloat(p.ax);
        buf.writeFloat(p.ay);
        buf.writeFloat(p.az);
        buf.writeBoolean(p.locked);
        buf.writeByte(p.signal);
        buf.writeVarInt(p.code);
    }

    public static IrSeekerHudPacket decode(FriendlyByteBuf buf) {
        return new IrSeekerHudPacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readUnsignedByte(), buf.readVarInt());
    }

    public static void handle(IrSeekerHudPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("irSeekerHud", IrSeekerHudPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
