package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 战术电台自己的通道（PL-014 R2 / D5）。增量态势图不再挤 {@code radaraddon:main}（主通道 251 包，不再追加）。
 * 旧的全量同步与操作包仍在主通道，字段与编号不变。
 */
public final class RadioNetChannel {

    /** 1: RadioNetDeltaPacket (S2C, per-net incremental marks/stations for subscribed players). */
    private static final String PROTOCOL = "1";
    public static String protocol() { return PROTOCOL; }
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "radionet"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals);
    private static int id = 0;
    private static boolean ready;

    private RadioNetChannel() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(id++, RadioNetDeltaPacket.class,
                RadioNetDeltaPacket::encode, RadioNetDeltaPacket::decode, RadioNetDeltaPacket::handle);
    }

    public static void sendTo(ServerPlayer player, Object packet) {
        if (player == null || packet == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
