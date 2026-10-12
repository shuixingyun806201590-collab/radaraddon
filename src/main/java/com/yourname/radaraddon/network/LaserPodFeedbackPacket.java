package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：吊舱操作反馈（进镜时 actionbar 可能被遮） */
public class LaserPodFeedbackPacket {
    public final String message;

    public LaserPodFeedbackPacket(String message) {
        this.message = message == null ? "" : message;
    }

    public static void encode(LaserPodFeedbackPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.message, 256);
    }

    public static LaserPodFeedbackPacket decode(FriendlyByteBuf buf) {
        return new LaserPodFeedbackPacket(buf.readUtf(256));
    }

    public static void handle(LaserPodFeedbackPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("laserPodFeedback", LaserPodFeedbackPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
