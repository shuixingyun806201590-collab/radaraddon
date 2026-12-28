package com.yourname.radaraddon.eo.net;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

public final class EoNetwork {
    /** 6 (EO-R1): EoTvIntentPacket is now the only MITL channel (also non-EO chase-camera rounds). */
    public static final String VERSION="10"; // 10: flight subview's physical designator, requested laser state and fixed point
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","optical"),
            ()->VERSION,VERSION::equals,VERSION::equals);
    private static boolean registered;
    private EoNetwork() {}
    public static void register() {
        if(registered)return; registered=true;
        LaserLockNetwork.register();
        CHANNEL.registerMessage(0,EoIntentPacket.class,EoIntentPacket::encode,EoIntentPacket::decode,EoIntentPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3,EoFlightPacket.class,EoFlightPacket::encode,EoFlightPacket::decode,EoFlightPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2,EoTvIntentPacket.class,EoTvIntentPacket::encode,EoTvIntentPacket::decode,EoTvIntentPacket::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,EoStatePacket.class,EoStatePacket::encode,EoStatePacket::decode,EoStatePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4,EoPosePacket.class,EoPosePacket::encode,EoPosePacket::decode,EoPosePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static void send(EoTvIntentPacket p){CHANNEL.sendToServer(p);}
    public static void send(EoIntentPacket p){CHANNEL.sendToServer(p);}
    public static void send(ServerPlayer player,EoFlightPacket p){CHANNEL.send(PacketDistributor.PLAYER.with(()->player),p);}
    public static void send(ServerPlayer player,EoStatePacket p){CHANNEL.send(PacketDistributor.PLAYER.with(()->player),p);}
    public static void observe(net.minecraft.server.level.ServerLevel level,EoPosePacket p){
        var chunk=level.getChunkSource().getChunkNow(p.pos().getX()>>4,p.pos().getZ()>>4);
        if(chunk!=null)CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(()->chunk),p);
    }
}
