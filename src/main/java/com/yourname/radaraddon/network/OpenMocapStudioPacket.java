package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 打开 mocap 工作室（客户端 GUI） */
public final class OpenMocapStudioPacket {
    public final String kind;

    public OpenMocapStudioPacket(String kind) {
        this.kind = kind == null ? "attack" : kind;
    }

    public static void encode(OpenMocapStudioPacket pkt, FriendlyByteBuf buf) {
        buf.writeUtf(pkt.kind, 32);
    }

    public static OpenMocapStudioPacket decode(FriendlyByteBuf buf) {
        return new OpenMocapStudioPacket(buf.readUtf(32));
    }

    public static void handle(OpenMocapStudioPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("mocapStudioOpen", OpenMocapStudioPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
