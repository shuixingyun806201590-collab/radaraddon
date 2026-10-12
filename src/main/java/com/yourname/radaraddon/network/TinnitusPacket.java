package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 耳鸣包 —— 服务器 -> 客户端，通知玩家播放耳鸣音效。
 */
public class TinnitusPacket {
    public int duration;

    public TinnitusPacket(int duration) {
        this.duration = duration;
    }

    public static void encode(TinnitusPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.duration);
    }

    public static TinnitusPacket decode(FriendlyByteBuf buf) {
        return new TinnitusPacket(buf.readInt());
    }

    public static void handle(TinnitusPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("tinnitus", TinnitusPacket.class, msg));
        ctx.get().setPacketHandled(true);
    }
}
