package com.yourname.radaraddon.gps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** session is an opaque request token echoed unchanged; rate limits never key on this token. */
public record GpsAtlasRequestPacket(long session,int x,int z,int step,long knownRevision){
    public GpsAtlasRequestPacket{if(!GpsAtlasRules.tile(x,z,step))throw new IllegalArgumentException("Invalid atlas request");}
    public static void encode(GpsAtlasRequestPacket p,FriendlyByteBuf b){b.writeLong(p.session);b.writeInt(p.x);b.writeInt(p.z);b.writeInt(p.step);b.writeLong(p.knownRevision);}
    public static GpsAtlasRequestPacket decode(FriendlyByteBuf b){if(b.readableBytes()!=28)throw new IllegalArgumentException("Invalid atlas request length");return new GpsAtlasRequestPacket(b.readLong(),b.readInt(),b.readInt(),b.readInt(),b.readLong());}
    public static void handle(GpsAtlasRequestPacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->{if(ctx.getSender()!=null)GpsAtlasService.request(ctx.getSender(),p);});ctx.setPacketHandled(true);}
}
