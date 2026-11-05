package com.yourname.radaraddon.eventveh.net;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * PL-010 活动载具独立通道 {@code radaraddon:event}（主通道 374 不加包）。
 * 协议 1：0 C2S {@link EventVehActionPacket}，1 S2C {@link EventVehStatePacket}。改字段、编号或语义须升协议。
 * 顶层类。
 */
public final class EventVehNetwork {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "event"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static boolean ready;

    private EventVehNetwork() {}

    public static String protocol() { return PROTOCOL; }

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(0, EventVehActionPacket.class, EventVehActionPacket::encode, EventVehActionPacket::decode,
                EventVehActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, EventVehStatePacket.class, EventVehStatePacket::encode, EventVehStatePacket::decode,
                EventVehStatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object pkt) { CHANNEL.sendToServer(pkt); }

    public static void sendTo(ServerPlayer p, Object pkt) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt); }
}
