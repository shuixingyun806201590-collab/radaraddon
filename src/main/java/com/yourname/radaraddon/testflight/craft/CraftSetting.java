package com.yourname.radaraddon.testflight.craft;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record CraftSetting(long token,int action,int index) {
    static void encode(CraftSetting p,FriendlyByteBuf b){b.writeLong(p.token);b.writeByte(p.action);b.writeInt(p.index);}
    static CraftSetting decode(FriendlyByteBuf b){return new CraftSetting(b.readLong(),b.readUnsignedByte(),b.readInt());}
    static void handle(CraftSetting p,Supplier<NetworkEvent.Context> c){
        var ctx=c.get();
        ctx.enqueueWork(()->CraftSessions.configure(ctx.getSender(),p));
        ctx.setPacketHandled(true);
    }
}
