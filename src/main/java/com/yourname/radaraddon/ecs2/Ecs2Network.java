package com.yourname.radaraddon.ecs2;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * Own channel for ECS-2 (doctrine / plan / HUD): no main-channel slot (RadarAddonNetwork count unchanged).
 * Version history: 1 = command (C2S), frame and HUD (S2C), ECS-2 first release; 2 = frame tail carries the own hull
 * footprint (EcsHullPlan) for the weapon deployment plan (ECS-UI) and the guns' VS switches;
 * command op 12 SET_UNKNOWN_VS.
 */
public final class Ecs2Network {
    public static final String VERSION = "2";
    public static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.ecs2.Ecs2ClientHooks";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "ecs2"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static boolean ready;

    private Ecs2Network() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(0, Ecs2CommandPacket.class, Ecs2CommandPacket::encode, Ecs2CommandPacket::decode,
                Ecs2CommandPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, Ecs2FramePacket.class, Ecs2FramePacket::encode, Ecs2FramePacket::decode,
                Ecs2FramePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Ecs2HudPacket.class, Ecs2HudPacket::encode, Ecs2HudPacket::decode,
                Ecs2HudPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToClient(ServerPlayer player, Object packet) {
        if (player != null) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }
}
