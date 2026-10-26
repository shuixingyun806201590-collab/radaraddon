package com.yourname.radaraddon.observer.net;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;

/** Separate channel; does not change legacy main-channel packet IDs or schemas. */
public final class ObserverNetwork {
    /** 2: munition follow (FOLLOW_MUNITION/UNFOLLOW requests, follow ID and in-flight list in the state). */
    public static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "observer_v1"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static boolean registered;
    private ObserverNetwork() {}

    public static void register() {
        if (registered) return;
        CHANNEL.registerMessage(0, ObserverRequestPacket.class, ObserverRequestPacket::encode,
                ObserverRequestPacket::decode, ObserverRequestPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, ObserverStatePacket.class, ObserverStatePacket::encode,
                ObserverStatePacket::decode, ObserverStatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered = true;
    }

    public static void send(ObserverRequestPacket packet) { CHANNEL.sendToServer(packet); }
    public static void send(ServerPlayer player, ObserverStatePacket packet) {
        if (registered) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
