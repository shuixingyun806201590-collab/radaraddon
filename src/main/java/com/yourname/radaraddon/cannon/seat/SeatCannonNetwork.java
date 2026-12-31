package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.cannon.CannonFxPacket;
import com.yourname.radaraddon.cannon.CannonHitPacket;
import com.yourname.radaraddon.cannon.CannonTracePacket;
import net.minecraft.server.level.ServerPlayer;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class SeatCannonNetwork {
    private static final String VERSION = "10";
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "seat_cannon"), () -> VERSION,
            VERSION::equals, VERSION::equals);

    private SeatCannonNetwork() {}

    public static void effects(ServerPlayer player, CannonFxPacket packet) {
        CHANNEL.sendTo(packet, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public static void traces(ServerPlayer player, CannonTracePacket packet) {
        CHANNEL.sendTo(packet, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public static void hit(ServerPlayer player, CannonHitPacket packet) {
        CHANNEL.sendTo(packet, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public static void register() {
        CHANNEL.registerMessage(5, TurretInputPacket.class, TurretInputPacket::encode, TurretInputPacket::decode,
                TurretInputPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(6, TurretPosePacket.class, TurretPosePacket::encode, TurretPosePacket::decode,
                TurretPosePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(0, SeatTriggerPacket.class, SeatTriggerPacket::encode, SeatTriggerPacket::decode,
                SeatTriggerPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, CannonAudioPacket.class, CannonAudioPacket::encode, CannonAudioPacket::decode,
                CannonAudioPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, CannonFxPacket.class, CannonFxPacket::encode, CannonFxPacket::decode,
                CannonFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, CannonTracePacket.class, CannonTracePacket::encode, CannonTracePacket::decode,
                CannonTracePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, CannonHitPacket.class, CannonHitPacket::encode, CannonHitPacket::decode,
                CannonHitPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
