package com.yourname.radaraddon.gps;

import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;

/** Optional independent channel; legacy main channel registrations and devices remain unchanged. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class GpsMapNetwork {
    public static final String VERSION="3";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","gps_map"),()->VERSION,
            v->VERSION.equals(v)||NetworkRegistry.ABSENT.equals(v)||NetworkRegistry.ACCEPTVANILLA.equals(v),
            v->VERSION.equals(v)||NetworkRegistry.ABSENT.equals(v)||NetworkRegistry.ACCEPTVANILLA.equals(v));
    private static boolean registered;
    private GpsMapNetwork(){}
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e){e.enqueueWork(GpsMapNetwork::register);}
    public static void register(){
        if(registered)return;
        CHANNEL.registerMessage(0,GpsMapRequestPacket.class,GpsMapRequestPacket::encode,GpsMapRequestPacket::decode,GpsMapRequestPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,GpsMapResponsePacket.class,GpsMapResponsePacket::encode,GpsMapResponsePacket::decode,GpsMapResponsePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2,GpsAtlasRequestPacket.class,GpsAtlasRequestPacket::encode,GpsAtlasRequestPacket::decode,GpsAtlasRequestPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3,GpsAtlasResponsePacket.class,GpsAtlasResponsePacket::encode,GpsAtlasResponsePacket::decode,GpsAtlasResponsePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4,GpsWorldHelloPacket.class,GpsWorldHelloPacket::encode,GpsWorldHelloPacket::decode,GpsWorldHelloPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered=true;
    }
    public static boolean present(Connection connection){return registered&&connection!=null&&CHANNEL.isRemotePresent(connection);}
    public static void send(GpsMapRequestPacket packet){CHANNEL.sendToServer(packet);}
    public static void send(GpsAtlasRequestPacket packet){CHANNEL.sendToServer(packet);}
    static void send(ServerPlayer player,GpsMapResponsePacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);}
    static void send(ServerPlayer player,GpsAtlasResponsePacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);}
    static void send(ServerPlayer player,GpsWorldHelloPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);}
}
