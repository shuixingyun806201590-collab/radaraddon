package com.yourname.radaraddon.crew;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Crew channel {@code radaraddon:crew} (TK-018 #14: the main channel is full; crew packets live here).
 * Protocol 1 (CREW-UI1): 0 = {@link CrewOrderPacket} (C2S, a command from the crew wheel).
 * Protocol 2 (CREW-P3): 1 = {@link CrewGunPacket} (C2S, the gun sight's intent), 2 = {@link CrewGunStatusPacket} (S2C, the
 * gun's state for the seated players).
 * Changing a packet's fields / ids / meaning on either side raises the protocol. Top-level.
 */
public final class CrewNetwork {
    private static final String PROTOCOL = "2";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "crew"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static boolean ready;

    private CrewNetwork() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(0, CrewOrderPacket.class, CrewOrderPacket::encode, CrewOrderPacket::decode,
                CrewOrderPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, CrewGunPacket.class, CrewGunPacket::encode, CrewGunPacket::decode,
                CrewGunPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, CrewGunStatusPacket.class, CrewGunStatusPacket::encode, CrewGunStatusPacket::decode,
                CrewGunStatusPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object pkt) {
        CHANNEL.sendToServer(pkt);
    }
}
