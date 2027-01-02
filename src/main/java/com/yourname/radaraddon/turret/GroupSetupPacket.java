package com.yourname.radaraddon.turret;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GroupSetupPacket(long pivot, boolean lower) {
    public static void encode(GroupSetupPacket p,FriendlyByteBuf b){b.writeLong(p.pivot).writeBoolean(p.lower);}
    public static GroupSetupPacket decode(FriendlyByteBuf b){return new GroupSetupPacket(b.readLong(),b.readBoolean());}
    public static void handle(GroupSetupPacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();
        ctx.enqueueWork(()->com.yourname.radaraddon.tank.client.GroupScreen.open(p));
        ctx.setPacketHandled(true);
    }
}
