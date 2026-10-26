package com.yourname.radaraddon.gps;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GpsAtlasResponsePacket(long session,String dimension,int x,int z,int step,byte status,long revision,int[] colors,short[] heights,byte[] quality){
    public GpsAtlasResponsePacket{
        int count=status==GpsMapRules.OK?GpsAtlasRules.SAMPLES:0;
        if(!GpsMapRules.dimension(dimension)||!GpsAtlasRules.tile(x,z,step)||status<0||status>GpsAtlasRules.UNCHANGED||colors==null||heights==null||quality==null||colors.length!=count||heights.length!=count||quality.length!=count)
            throw new IllegalArgumentException("Invalid atlas response");
        for(int i=0;i<count;i++)if((quality[i]!=0&&quality[i]!=GpsTileData.OBSERVED)||(quality[i]==0&&heights[i]!=GpsTileData.UNKNOWN_HEIGHT)||(quality[i]>0&&GpsTileData.blank(colors[i])))throw new IllegalArgumentException("Invalid observed atlas cell");
        colors=colors.clone();heights=heights.clone();quality=quality.clone();
    }
    public static void encode(GpsAtlasResponsePacket p,FriendlyByteBuf b){b.writeLong(p.session);b.writeUtf(p.dimension,128);b.writeInt(p.x);b.writeInt(p.z);b.writeInt(p.step);b.writeByte(p.status);b.writeLong(p.revision);for(int i=0;i<p.colors.length;i++){b.writeInt(p.colors[i]);b.writeShort(p.heights[i]);b.writeByte(p.quality[i]);}}
    public static GpsAtlasResponsePacket decode(FriendlyByteBuf b){
        if(b.readableBytes()>8192)throw new IllegalArgumentException("Atlas packet budget");
        long token=b.readLong();String dim=b.readUtf(128);int x=b.readInt(),z=b.readInt(),step=b.readInt();byte status=b.readByte();long revision=b.readLong();
        if(status<0||status>GpsAtlasRules.UNCHANGED||!GpsMapRules.dimension(dim)||!GpsAtlasRules.tile(x,z,step))throw new IllegalArgumentException("Invalid atlas response header");
        int n=status==GpsMapRules.OK?GpsAtlasRules.SAMPLES:0;if(b.readableBytes()!=n*7)throw new IllegalArgumentException("Invalid atlas response length");
        int[] colors=new int[n];short[] heights=new short[n];byte[] quality=new byte[n];for(int i=0;i<n;i++){colors[i]=b.readInt();heights[i]=b.readShort();quality[i]=b.readByte();}
        return new GpsAtlasResponsePacket(token,dim,x,z,step,status,revision,colors,heights,quality);
    }
    public static void handle(GpsAtlasResponsePacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.client.worldmap.WorldMapSharedAtlas","accept",GpsAtlasResponsePacket.class,p));ctx.setPacketHandled(true);}
}
