package com.yourname.radaraddon.gps;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GpsMapRequestPacket(long session,int x,int z,int step) {
    public GpsMapRequestPacket {if(!GpsMapRules.tile(x,z,step))throw new IllegalArgumentException("Invalid GPS tile");}
    public static void encode(GpsMapRequestPacket p,FriendlyByteBuf b){b.writeLong(p.session);b.writeInt(p.x);b.writeInt(p.z);b.writeInt(p.step);}
    public static GpsMapRequestPacket decode(FriendlyByteBuf b){
        if(b.readableBytes()!=20)throw new IllegalArgumentException("Invalid GPS request length");
        return new GpsMapRequestPacket(b.readLong(),b.readInt(),b.readInt(),b.readInt());
    }
    public static void handle(GpsMapRequestPacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();ctx.enqueueWork(()->{if(ctx.getSender()!=null)GpsSeedService.request(ctx.getSender(),p);});ctx.setPacketHandled(true);
    }
    public GpsMapTileKey key(){return new GpsMapTileKey(x,z,step);}
}
