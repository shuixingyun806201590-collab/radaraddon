package com.yourname.radaraddon.tank;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import com.yourname.radaraddon.turret.GroupSetupPacket;
import com.yourname.radaraddon.turret.GroupSavePacket;

public final class TankNetwork {
    private static final String VERSION = "6";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","tank"), () -> VERSION, VERSION::equals, VERSION::equals);
    static void register() {
        CHANNEL.registerMessage(5,TankBlueprintPacket.class,TankBlueprintPacket::encode,TankBlueprintPacket::decode,
            TankBlueprintPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, GroupSetupPacket.class,GroupSetupPacket::encode,GroupSetupPacket::decode,
            GroupSetupPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, GroupSavePacket.class,GroupSavePacket::encode,GroupSavePacket::decode,
            GroupSavePacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(0,TankInputPacket.class,TankInputPacket::encode,TankInputPacket::decode,
                TankInputPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,TankStatePacket.class,TankStatePacket::encode,TankStatePacket::decode,
                TankStatePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2,TankEffects.class,TankEffects::encode,TankEffects::decode,
                TankEffects::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static void send(ServerPlayer player, Object packet) {
        CHANNEL.sendTo(packet,player.connection.connection,NetworkDirection.PLAY_TO_CLIENT);
    }
    public static void sendToServer(Object packet) { CHANNEL.sendToServer(packet); }
    private TankNetwork() {}
}
