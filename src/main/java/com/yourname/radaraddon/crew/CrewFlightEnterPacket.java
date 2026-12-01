package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record CrewFlightEnterPacket(long ship,long request,UUID id,int entity,Component name,Vec3 point,float yaw,float pitch) {
    public CrewFlightEnterPacket { if(id==null||name==null||point==null||!Double.isFinite(point.lengthSqr())||!Float.isFinite(yaw)||!Float.isFinite(pitch)||entity<0)throw new IllegalArgumentException("Invalid flight entry"); }
    public static void encode(CrewFlightEnterPacket p,FriendlyByteBuf b){b.writeLong(p.ship);b.writeLong(p.request);b.writeUUID(p.id);b.writeVarInt(p.entity);b.writeComponent(p.name);b.writeDouble(p.point.x);b.writeDouble(p.point.y);b.writeDouble(p.point.z);b.writeFloat(p.yaw);b.writeFloat(p.pitch);}
    public static CrewFlightEnterPacket decode(FriendlyByteBuf b){return new CrewFlightEnterPacket(b.readLong(),b.readLong(),b.readUUID(),b.readVarInt(),b.readComponent(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readFloat(),b.readFloat());}
    public static void handle(CrewFlightEnterPacket p,Supplier<NetworkEvent.Context> ctx){var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewFlightClient.enter(p)));c.setPacketHandled(true);}
}
