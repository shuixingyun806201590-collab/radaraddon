package com.yourname.radaraddon.testflight.craft;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
public final class CraftNetwork {
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","craft_input"),()->"11",CraftNetwork::accept,CraftNetwork::accept);
    private static boolean accept(String v){return v.equals("11") || v.equals(NetworkRegistry.ABSENT);}
    public static void init(){
        CHANNEL.registerMessage(3,FlightEffect.class,FlightEffect::encode,FlightEffect::decode,FlightEffect::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(0,CraftInputPacket.class,CraftInputPacket::encode,CraftInputPacket::decode,CraftInputPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2,CraftSetting.class,CraftSetting::encode,CraftSetting::decode,CraftSetting::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,CraftStatePacket.class,CraftStatePacket::encode,CraftStatePacket::decode,CraftStatePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(ServerPlayer p,CraftStatePacket state){if(CHANNEL.isRemotePresent(p.connection.connection))CHANNEL.send(PacketDistributor.PLAYER.with(()->p),state);}
}
