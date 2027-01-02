package com.yourname.radaraddon.turret;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GroupSavePacket(long pivot,String name,boolean lower,int min,int max,int dx,int dy,int dz,boolean delete,int yawRate,int pitchRate) {
    public static void encode(GroupSavePacket p,FriendlyByteBuf b){b.writeLong(p.pivot);b.writeUtf(p.name,20).writeBoolean(p.lower).writeByte(p.min).writeByte(p.max).writeByte(p.dx).writeByte(p.dy).writeByte(p.dz).writeBoolean(p.delete).writeByte(p.yawRate).writeByte(p.pitchRate);}
    public static GroupSavePacket decode(FriendlyByteBuf b){return new GroupSavePacket(b.readLong(),b.readUtf(20),b.readBoolean(),b.readByte(),b.readByte(),b.readByte(),b.readByte(),b.readByte(),b.readBoolean(),b.readUnsignedByte(),b.readUnsignedByte());}
    public static void handle(GroupSavePacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();
        ctx.enqueueWork(()->TurretGroupTool.commit(ctx.getSender(),p));
        ctx.setPacketHandled(true);
    }
}
