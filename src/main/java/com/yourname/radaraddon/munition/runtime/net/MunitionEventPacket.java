package com.yourname.radaraddon.munition.runtime.net;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** Cosmetic event only; no world or flight mutation on receipt. */
public record MunitionEventPacket(ResourceLocation dimension,long tick,UUID id,int kind,byte eventType,
                                  double x,double y,double z,float radius) {
    public boolean valid() {
        return dimension!=null && id!=null && tick>=0 && kind>=-1
                && eventType>=1 && eventType<=3 && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Math.abs(x)<=3.0e7 && Math.abs(z)<=3.0e7 && Float.isFinite(radius) && radius>=0 && radius<=4096;
    }
    public static void encode(MunitionEventPacket p,FriendlyByteBuf b) {
        if(!p.valid()) throw new IllegalArgumentException("invalid cosmetic event");
        b.writeResourceLocation(p.dimension); b.writeLong(p.tick); b.writeUUID(p.id);
        b.writeVarInt(p.kind); b.writeByte(p.eventType);
        b.writeDouble(p.x); b.writeDouble(p.y); b.writeDouble(p.z); b.writeFloat(p.radius);
    }
    public static MunitionEventPacket decode(FriendlyByteBuf b) {
        var p=new MunitionEventPacket(b.readResourceLocation(),b.readLong(),b.readUUID(),b.readVarInt(),
                (byte)b.readUnsignedByte(),b.readDouble(),b.readDouble(),b.readDouble(),b.readFloat());
        if(!p.valid()) throw new DecoderException("invalid cosmetic event");
        return p;
    }
    public static void handle(MunitionEventPacket p,Supplier<NetworkEvent.Context> context) {
        var c=context.get(); c.enqueueWork(()->MunitionClientBridge.acceptEvent(p)); c.setPacketHandled(true);
    }
}
