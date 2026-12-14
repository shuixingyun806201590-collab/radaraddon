package com.yourname.radaraddon.testflight.craft;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
public record CraftInputPacket(long token,int keys,int wheel,float aimYaw,float aimPitch) {
    public static void encode(CraftInputPacket p,FriendlyByteBuf b){b.writeLong(p.token);b.writeShort(p.keys);b.writeByte(p.wheel);b.writeFloat(p.aimYaw);b.writeFloat(p.aimPitch);}
    public static CraftInputPacket decode(FriendlyByteBuf b){return new CraftInputPacket(b.readLong(),b.readUnsignedShort(),b.readByte(),b.readFloat(),b.readFloat());}
    public static void handle(CraftInputPacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->CraftSessions.inputAim(ctx.getSender(),p));ctx.setPacketHandled(true);}
}
