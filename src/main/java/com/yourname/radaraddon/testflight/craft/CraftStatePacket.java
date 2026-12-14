package com.yourname.radaraddon.testflight.craft;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import com.yourname.radaraddon.network.SafeClientDispatch;
public record CraftStatePacket(long token,int mode,double speed,double throttle,boolean automatic,int nose,int live,float yaw,float pitch,net.minecraft.nbt.CompoundTag layout) {
    public CraftStatePacket(long token,int mode,double speed,double throttle){this(token,mode,speed,throttle,false,0,0,0,0,null);}
    public static void encode(CraftStatePacket p,FriendlyByteBuf b){b.writeLong(p.token);b.writeByte(p.mode);b.writeDouble(p.speed);b.writeDouble(p.throttle);b.writeBoolean(p.automatic);b.writeByte(p.nose);b.writeShort(p.live);b.writeFloat(p.yaw);b.writeFloat(p.pitch);b.writeNbt(p.layout);}
    public static CraftStatePacket decode(FriendlyByteBuf b){return new CraftStatePacket(b.readLong(),b.readUnsignedByte(),b.readDouble(),b.readDouble(),b.readBoolean(),b.readUnsignedByte(),b.readUnsignedShort(),b.readFloat(),b.readFloat(),b.readNbt());}
    public static void handle(CraftStatePacket p,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.testflight.craft.client.CraftClient","receive",CraftStatePacket.class,p));ctx.setPacketHandled(true);}
}
