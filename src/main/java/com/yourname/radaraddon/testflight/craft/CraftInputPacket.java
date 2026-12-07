package com.yourname.radaraddon.testflight.craft;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
public record CraftInputPacket(long token,int keys,int wheel) {
    public CraftInputPacket(long token,int keys){this(token,keys,0);}
    public static void encode(CraftInputPacket p,FriendlyByteBuf b){b.writeLong(p.token);b.writeByte(p.keys);b.writeByte(p.wheel);}
    public static CraftInputPacket decode(FriendlyByteBuf b){return new CraftInputPacket(b.readLong(),b.readUnsignedByte(),b.readByte());}
    public static void handle(CraftInputPacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->CraftSessions.input(ctx.getSender(),p.token,p.keys,p.wheel));ctx.setPacketHandled(true);}
}
