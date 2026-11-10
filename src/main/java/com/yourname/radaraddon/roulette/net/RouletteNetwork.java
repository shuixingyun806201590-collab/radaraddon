package com.yourname.radaraddon.roulette.net;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * ROULETTE-1 独立通道 {@code radaraddon:roulette}（主通道不加包）。
 * 协议 1：0 C2S {@link RouletteActionPacket}，1 S2C {@link RouletteStatePacket}。改字段、编号或语义须升协议。顶层类。
 */
public final class RouletteNetwork {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "roulette"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static boolean ready;

    private RouletteNetwork() {}

    public static String protocol() { return PROTOCOL; }

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(0, RouletteActionPacket.class, RouletteActionPacket::encode, RouletteActionPacket::decode,
                RouletteActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, RouletteStatePacket.class, RouletteStatePacket::encode, RouletteStatePacket::decode,
                RouletteStatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object pkt) { CHANNEL.sendToServer(pkt); }

    public static void sendTo(ServerPlayer p, Object pkt) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt); }
}
