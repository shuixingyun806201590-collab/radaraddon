package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** RS-1：旋翼方块（船坞坐标）+ 转速比 ×1000（0..1250）。服务端权威，客户端只用于转桨 / 扬尘 / 声音。顶层类。 */
public final class RotorSpinSyncPacket {
    public static final int MAX_MILLI = 1250;

    public final BlockPos pos;
    public final int spinMilli;

    public RotorSpinSyncPacket(BlockPos pos, int spinMilli) {
        this.pos = pos;
        this.spinMilli = Math.max(0, Math.min(MAX_MILLI, spinMilli));
    }

    public static void encode(RotorSpinSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeVarInt(pkt.spinMilli);
    }

    public static RotorSpinSyncPacket decode(FriendlyByteBuf buf) {
        return new RotorSpinSyncPacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(RotorSpinSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "com.yourname.radaraddon.client.HeliRotorClientHooks", "applySpin", RotorSpinSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
