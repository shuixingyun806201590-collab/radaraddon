package com.yourname.radaraddon.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** A complete replacement for one viewer. Positions are signed 1/32 blocks relative to a common origin. */
public record SoldierSnapshot(ResourceLocation world,int x,int y,int z,int[] ids,long[] samples) {
    public static final int LIMIT=256, INTERVAL=5;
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
        for(int i=0;i<p.ids.length;i++)b.writeVarInt(p.ids[i]).writeLong(p.samples[i]);
    }
    static SoldierSnapshot decode(FriendlyByteBuf b){
        var world=b.readResourceLocation();
        int x=b.readInt(),y=b.readInt(),z=b.readInt(),n=b.readVarInt();
        if(n<0 || n>LIMIT || b.readableBytes()<9*n || b.readableBytes()>13*n)
            throw new DecoderException("Invalid soldier snapshot size");
        int[] ids=new int[n];long[] data=new long[n];
        for(int i=0;i<n;i++){ids[i]=b.readVarInt();data[i]=b.readLong();}
        return new SoldierSnapshot(world,x,y,z,ids,data);
    }
}
