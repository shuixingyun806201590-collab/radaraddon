package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vessel.VesselPose;
import net.minecraft.network.FriendlyByteBuf;

public record VesselPosePacket(long ship,int part,VesselPose pose) {
    static void encode(VesselPosePacket p,FriendlyByteBuf b) {
        var q=p.pose;
        b.writeLong(p.ship);
        b.writeVarInt(p.part);
        b.writeInt(q.x()).writeInt(q.y()).writeInt(q.z())
                .writeShort(q.qx()).writeShort(q.qy()).writeShort(q.qz()).writeShort(q.qw());
    }
    static VesselPosePacket decode(FriendlyByteBuf b) {
        var p=new VesselPosePacket(b.readLong(),b.readVarInt(),new VesselPose(b.readInt(),b.readInt(),b.readInt(),
                b.readShort(),b.readShort(),b.readShort(),b.readShort()));
        if (p.pose.dot(p.pose)<1) throw new io.netty.handler.codec.DecoderException("Empty vessel rotation");
        return p;
    }
}
