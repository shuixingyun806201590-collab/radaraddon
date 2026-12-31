package com.yourname.radaraddon.network;

import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** A complete replacement for one viewer. Positions are signed 1/32 blocks relative to a common origin. */
public record SoldierSnapshot(ResourceLocation world,int x,int y,int z,int[] ids,long[] samples,byte[] kinds) {
    public static final int LIMIT=512, INTERVAL=5, RANGE=512, OPTICAL_RANGE=640;
    public SoldierSnapshot {
        if(ids.length>LIMIT || ids.length!=samples.length || ids.length!=kinds.length)
            throw new IllegalArgumentException("Mismatched soldier snapshot arrays");
    }
    /** A sleeping member keeps the same signed key across roster edits and wake cycles. */
    public static int virtualId(java.util.UUID uuid){
        long hash=uuid.getMostSignificantBits()^Long.rotateLeft(uuid.getLeastSignificantBits(),29);
        hash=(hash^(hash>>>33))*0xff51afd7ed558ccdL;
        return (int)(hash^(hash>>>32))|Integer.MIN_VALUE;
    }
    public static long pack(double x,double y,double z,float yaw,int flags){
        return (Math.round(x*32)&65535L) | (Math.round(y*32)&65535L)<<16 | (Math.round(z*32)&65535L)<<32
                | (Math.round(yaw*256/360)&255L)<<48 | (long)(flags&255)<<56;
    }
    public static double offset(long sample,int axis){return (short)(sample>>>(axis*16))/32.;}
    public static float yaw(long sample){return (byte)(sample>>>48)*(360f/256);}
    static void encode(SoldierSnapshot p,FriendlyByteBuf b){
        b.writeResourceLocation(p.world);
        b.writeInt(p.x).writeInt(p.y).writeInt(p.z);
        b.writeVarInt(p.ids.length);
        for(int i=0;i<p.ids.length;i++)b.writeVarInt(p.ids[i]).writeLong(p.samples[i]).writeByte(p.kinds[i]);
    }
    static SoldierSnapshot decode(FriendlyByteBuf b){
        var world=b.readResourceLocation();
        int x=b.readInt(),y=b.readInt(),z=b.readInt(),n=b.readVarInt();
        // One to five bytes for the entity id, eight for the sample, one for the kind.
        if(n<0 || n>LIMIT || b.readableBytes()<10*n || b.readableBytes()>14*n)
            throw new DecoderException("Invalid soldier snapshot size");
        int[] ids=new int[n];long[] data=new long[n];byte[] kinds=new byte[n];
        for(int i=0;i<n;i++){
            ids[i]=b.readVarInt();
            if(b.readableBytes()<9+10*(n-i-1))throw new DecoderException("Truncated soldier snapshot");
            data[i]=b.readLong();
            kinds[i]=b.readByte();
            if(!SoldierKind.valid(kinds[i]))throw new DecoderException("Invalid soldier kind");
        }
        if(b.isReadable())throw new DecoderException("Trailing soldier snapshot data");
        return new SoldierSnapshot(world,x,y,z,ids,data,kinds);
    }
}
