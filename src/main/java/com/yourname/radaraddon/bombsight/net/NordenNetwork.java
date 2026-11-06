package com.yourname.radaraddon.bombsight.net;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * NB-1 Norden bombsight channel {@code radaraddon:bombsight} (the main channel stays at 374 and gets no packets).
 * Protocol 1: 0 C2S {@link NordenAimPacket}, 1 C2S {@link NordenCommandPacket}, 2 S2C {@link NordenOpenPacket},
 * 3 S2C {@link NordenSolutionPacket}. Protocol 2 (R11, the sight looks at the inertial impact point; zoom and release only):
 * same packets and fields; status READY = 9 and flag ESTIMATED_GROUND = 16 are new, the aim packet and ARM / SAFE / MODE
 * commands are ignored, the impact point lies on the real ground. Protocol 3 (CCIP-1, the airborne HUD's CCIP): 4 C2S
 * {@link NordenCcipWatchPacket}, 5 S2C {@link NordenCcipPacket}. Protocol 4 (NB-1 R13, KG racks and cluster canisters): same
 * packets and fields; new flags NordenSolutionPacket.BURST / BAY_CYCLING and NordenCcipPacket.CYCLING. Protocol 5 (R14,
 * cluster bomblets fall to the ground since 11-05): with BURST the impact point is the bomblet pattern centre on the ground, no
 * longer the burst point in the air. Protocol 6 (CLU-1, cluster height of burst set in the sight): command HOB_NEXT = 7;
 * NordenSolutionPacket gains hob and spread at its end. Changing a field, an id or a meaning bumps the protocol.
 * Top-level class.
 */
public final class NordenNetwork {
    private static final String PROTOCOL = "6";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "bombsight"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static boolean ready;

    private NordenNetwork() {}

    public static String protocol() { return PROTOCOL; }

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(0, NordenAimPacket.class, NordenAimPacket::encode, NordenAimPacket::decode, NordenAimPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, NordenCommandPacket.class, NordenCommandPacket::encode, NordenCommandPacket::decode,
                NordenCommandPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, NordenOpenPacket.class, NordenOpenPacket::encode, NordenOpenPacket::decode, NordenOpenPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, NordenSolutionPacket.class, NordenSolutionPacket::encode, NordenSolutionPacket::decode,
                NordenSolutionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, NordenCcipWatchPacket.class, NordenCcipWatchPacket::encode, NordenCcipWatchPacket::decode,
                NordenCcipWatchPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(5, NordenCcipPacket.class, NordenCcipPacket::encode, NordenCcipPacket::decode, NordenCcipPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object pkt) { CHANNEL.sendToServer(pkt); }

    public static void sendTo(ServerPlayer p, Object pkt) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt); }
}
