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
    /**
     * 2: munition follow (FOLLOW_MUNITION/UNFOLLOW requests, follow ID and in-flight list in the state).
     * 3: OBS-05 replay feed (RECORD_ON/RECORD_OFF requests, ObserverFeedPacket id 2: hulls, rounds and decoys the client has not loaded).
     * 4: OBS-07 server recordings (ObserverArchiveRequestPacket id 3 C2S, ObserverArchiveListPacket id 4 and ObserverArchiveChunkPacket
     *    id 5 S2C). 5 adds S2C ID 6 for radar/damage events and an airframe group per hull in ID 2.
     */
    public static final String VERSION = "6";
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
        CHANNEL.registerMessage(2, ObserverFeedPacket.class, ObserverFeedPacket::encode,
                ObserverFeedPacket::decode, ObserverFeedPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, ObserverArchiveRequestPacket.class, ObserverArchiveRequestPacket::encode,
                ObserverArchiveRequestPacket::decode, ObserverArchiveRequestPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4, ObserverArchiveListPacket.class, ObserverArchiveListPacket::encode,
                ObserverArchiveListPacket::decode, ObserverArchiveListPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, ObserverArchiveChunkPacket.class, ObserverArchiveChunkPacket::encode,
                ObserverArchiveChunkPacket::decode, ObserverArchiveChunkPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, ObserverCombatPacket.class, ObserverCombatPacket::encode,
                ObserverCombatPacket::decode, ObserverCombatPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(7, ObserverAnchorPacket.class, ObserverAnchorPacket::encode,
                ObserverAnchorPacket::decode, ObserverAnchorPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered = true;
    }

    public static void send(ObserverRequestPacket packet) { CHANNEL.sendToServer(packet); }
    public static void send(ServerPlayer player, ObserverStatePacket packet) {
        if (registered) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
    public static void sendFeed(ServerPlayer player, ObserverFeedPacket packet) {
        if (registered) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
    public static void sendCombat(ServerPlayer player,ObserverCombatPacket packet){
        if(registered)CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
    }
    public static void sendAnchor(ServerPlayer player,ObserverAnchorPacket packet){
        if(registered)CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
    }
    public static void send(ObserverArchiveRequestPacket packet) { CHANNEL.sendToServer(packet); }
    public static void sendArchive(ServerPlayer player, ObserverArchiveListPacket packet) {
        if (registered) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
    public static void sendChunk(ServerPlayer player, ObserverArchiveChunkPacket packet) {
        if (registered) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
