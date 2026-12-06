package com.yourname.radaraddon.testflight.craft;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
public record CraftInputPacket(long token,int keys) {
    public static void encode(CraftInputPacket p,FriendlyByteBuf b){b.writeLong(p.token);b.writeByte(p.keys);}
    public static CraftInputPacket decode(FriendlyByteBuf b){return new CraftInputPacket(b.readLong(),b.readUnsignedByte());}
    public static void handle(CraftInputPacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->CraftSessions.input(ctx.getSender(),p.token,p.keys));ctx.setPacketHandled(true);}
}
