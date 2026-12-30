package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vessel.VesselPose;
import net.minecraft.network.FriendlyByteBuf;

public record VesselPosePacket(long ship,int part,VesselPose pose,int lights) {
    public VesselPosePacket(long ship,int part,VesselPose pose){this(ship,part,pose,0);}
    static void encode(VesselPosePacket p,FriendlyByteBuf b) {
        var q=p.pose;
        b.writeLong(p.ship);
        b.writeVarInt(p.part);
        b.writeInt(q.x()).writeInt(q.y()).writeInt(q.z())
                .writeShort(q.qx()).writeShort(q.qy()).writeShort(q.qz()).writeShort(q.qw());
        if (p.part==0) b.writeByte(p.lights);
    }
    static VesselPosePacket decode(FriendlyByteBuf b) {
        long id=b.readLong();
        int part=b.readVarInt();
        var p=new VesselPosePacket(id,part,new VesselPose(b.readInt(),b.readInt(),b.readInt(),
                b.readShort(),b.readShort(),b.readShort(),b.readShort()),part==0?b.readUnsignedByte():0);
        if (p.pose.dot(p.pose)<1) throw new io.netty.handler.codec.DecoderException("Empty vessel rotation");
        return p;
    }
}
