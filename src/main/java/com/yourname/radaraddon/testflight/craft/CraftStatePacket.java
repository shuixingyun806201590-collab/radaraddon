package com.yourname.radaraddon.testflight.craft;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import com.yourname.radaraddon.network.SafeClientDispatch;
public record CraftStatePacket(long token,int mode,double speed,double throttle) {
    public static void encode(CraftStatePacket p,FriendlyByteBuf b){b.writeLong(p.token);b.writeByte(p.mode);b.writeDouble(p.speed);b.writeDouble(p.throttle);}
    public static CraftStatePacket decode(FriendlyByteBuf b){return new CraftStatePacket(b.readLong(),b.readUnsignedByte(),b.readDouble(),b.readDouble());}
    public static void handle(CraftStatePacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.testflight.craft.client.CraftClient","receive",CraftStatePacket.class,p));ctx.setPacketHandled(true);}
}
