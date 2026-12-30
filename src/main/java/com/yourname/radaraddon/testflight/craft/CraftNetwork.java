package com.yourname.radaraddon.testflight.craft;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
public final class CraftNetwork {
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","craft_input"),()->"15",CraftNetwork::accept,CraftNetwork::accept);
    private static boolean accept(String v){return v.equals("15") || v.equals(NetworkRegistry.ABSENT);}
    public static void init(){
        CHANNEL.registerMessage(4,SeatWireFrame.class,SeatWireFrame::encode,SeatWireFrame::decode,SeatWireFrame::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5,SeatWireInput.class,SeatWireInput::encode,SeatWireInput::decode,SeatWireInput::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3,FlightEffect.class,FlightEffect::encode,FlightEffect::decode,FlightEffect::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(0,CraftInputPacket.class,CraftInputPacket::encode,CraftInputPacket::decode,CraftInputPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2,CraftSetting.class,CraftSetting::encode,CraftSetting::decode,CraftSetting::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,CraftStatePacket.class,CraftStatePacket::encode,CraftStatePacket::decode,CraftStatePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static boolean canReceive(ServerPlayer player){
        // Forge probes channel attributes even for a local game. Synthetic players can lack a channel.
        if(player==null || player instanceof FakePlayer || player.connection==null)return false;
        var connection=player.connection.connection;
        return connection!=null && connection.channel()!=null && connection.isConnected()
                && CHANNEL.isRemotePresent(connection);
    }
    static void send(ServerPlayer p,CraftStatePacket state){
        if(canReceive(p))CHANNEL.send(PacketDistributor.PLAYER.with(()->p),state);
    }
}
