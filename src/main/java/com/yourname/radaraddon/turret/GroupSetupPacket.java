package com.yourname.radaraddon.turret;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GroupSetupPacket(long pivot, boolean lower,int yawRate,java.util.Map<String,Integer> rates) {
    public static void encode(GroupSetupPacket p,FriendlyByteBuf b){b.writeLong(p.pivot).writeBoolean(p.lower).writeByte(p.yawRate);b.writeMap(p.rates,(buf,s)->buf.writeUtf(s,20),(buf,n)->buf.writeByte(n));}
    public static GroupSetupPacket decode(FriendlyByteBuf b){return new GroupSetupPacket(b.readLong(),b.readBoolean(),b.readUnsignedByte(),b.readMap(buf->buf.readUtf(20),buf->(int)buf.readUnsignedByte()));}
    public static void handle(GroupSetupPacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();
        ctx.enqueueWork(()->com.yourname.radaraddon.tank.client.GroupScreen.open(p));
        ctx.setPacketHandled(true);
    }
}
