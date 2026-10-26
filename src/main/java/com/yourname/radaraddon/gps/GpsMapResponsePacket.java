package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GpsMapResponsePacket(long session,String dimension,int x,int z,int step,byte status,int[] colors,short[] heights) {
    public GpsMapResponsePacket {
        if(!GpsMapRules.dimension(dimension)||!GpsMapRules.tile(x,z,step)||status<0||status>GpsMapRules.FAILED
                ||colors==null||heights==null||colors.length!=(status==GpsMapRules.OK?GpsMapRules.SAMPLES:0)||heights.length!=colors.length)
            throw new IllegalArgumentException("Invalid GPS response");
        colors=colors.clone();heights=heights.clone();
    }
    public static void encode(GpsMapResponsePacket p,FriendlyByteBuf b){
        b.writeLong(p.session);b.writeUtf(p.dimension,128);b.writeInt(p.x);b.writeInt(p.z);b.writeInt(p.step);b.writeByte(p.status);
        for(int i=0;i<p.colors.length;i++){b.writeInt(p.colors[i]);b.writeShort(p.heights[i]);}
    }
    public static GpsMapResponsePacket decode(FriendlyByteBuf b){
        long session=b.readLong();String dim=b.readUtf(128);int x=b.readInt(),z=b.readInt(),step=b.readInt();byte status=b.readByte();
        if(!GpsMapRules.dimension(dim)||!GpsMapRules.tile(x,z,step)||status<0||status>GpsMapRules.FAILED)
            throw new IllegalArgumentException("Invalid GPS response header");
        int count=status==GpsMapRules.OK?GpsMapRules.SAMPLES:0;
        if(b.readableBytes()!=count*6)throw new IllegalArgumentException("Invalid GPS response length");
        int[] colors=new int[count];short[] heights=new short[count];
        for(int i=0;i<count;i++){colors[i]=b.readInt();heights[i]=b.readShort();}
        return new GpsMapResponsePacket(session,dim,x,z,step,status,colors,heights);
    }
    public static void handle(GpsMapResponsePacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.client.worldmap.WorldMapPreview","accept",GpsMapResponsePacket.class,p));ctx.setPacketHandled(true);
    }
    public GpsMapTileKey key(){return new GpsMapTileKey(x,z,step);}
}
