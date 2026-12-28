package com.yourname.radaraddon.farshell;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** 31 bytes per record, one shared count per batch. Positions stay precise at the world border. */
public record FarProxyPosePacket(int token,Vec3 point,Quaternionf rotation,Vec3 velocity,int flags) {
    public static final int BYTES=31;
    static void encode(FarProxyPosePacket p,FriendlyByteBuf b){
        b.writeInt(p.token);
        b.writeInt((int)Math.round(p.point.x*64)); b.writeInt((int)Math.round(p.point.y*64)); b.writeInt((int)Math.round(p.point.z*64));
        b.writeShort(Math.round(p.rotation.x*32767));b.writeShort(Math.round(p.rotation.y*32767));
        b.writeShort(Math.round(p.rotation.z*32767));b.writeShort(Math.round(p.rotation.w*32767));
        b.writeShort(speed(p.velocity.x));b.writeShort(speed(p.velocity.y));b.writeShort(speed(p.velocity.z));b.writeByte(p.flags);
    }
    private static int speed(double v){return (int)Math.max(-32767,Math.min(32767,Math.round(v*512)));}
    static FarProxyPosePacket decode(FriendlyByteBuf b){
        int token=b.readInt();
        Vec3 pos=new Vec3(b.readInt()/64d,b.readInt()/64d,b.readInt()/64d);
        Quaternionf rot=new Quaternionf(b.readShort()/32767f,b.readShort()/32767f,b.readShort()/32767f,b.readShort()/32767f);
        if(rot.lengthSquared()<.5f)throw new IllegalArgumentException("empty rotation");
        Vec3 v=new Vec3(b.readShort()/512d,b.readShort()/512d,b.readShort()/512d);
        return new FarProxyPosePacket(token,pos,rot.normalize(),v,b.readUnsignedByte());
    }
}
