package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 挂架视觉平移：服务端权威像素 → 客户端缓存并重建网格。顶层类。 */
public final class RackVisualShiftSyncPacket {
    public final BlockPos pos;
    public final int packed;

    public RackVisualShiftSyncPacket(BlockPos pos, int packed) {
        this.pos = pos;
        this.packed = packed;
    }

    public static void encode(RackVisualShiftSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeInt(pkt.packed);
    }

    public static RackVisualShiftSyncPacket decode(FriendlyByteBuf buf) {
        return new RackVisualShiftSyncPacket(buf.readBlockPos(), buf.readInt());
    }

    public static void handle(RackVisualShiftSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "rackVisualShift", RackVisualShiftSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
