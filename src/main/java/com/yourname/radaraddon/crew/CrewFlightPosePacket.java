package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.network.MissileChaseStatePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** A native camera pose with exact entry correlation; old views cannot move or close a newer camera. */
public record CrewFlightPosePacket(long ship,long request,UUID id,MissileChaseStatePacket pose) {
    public CrewFlightPosePacket { if(id==null||pose==null||pose.alive&&(!Double.isFinite(pose.x)||!Double.isFinite(pose.y)||!Double.isFinite(pose.z)||!Float.isFinite(pose.yaw)||!Float.isFinite(pose.pitch)||pose.entityId<0))throw new IllegalArgumentException("Invalid flight pose"); }
    public static void encode(CrewFlightPosePacket p,FriendlyByteBuf b){b.writeLong(p.ship);b.writeLong(p.request);b.writeUUID(p.id);MissileChaseStatePacket.encode(p.pose,b);}
    public static CrewFlightPosePacket decode(FriendlyByteBuf b){return new CrewFlightPosePacket(b.readLong(),b.readLong(),b.readUUID(),MissileChaseStatePacket.decode(b));}
    public static void handle(CrewFlightPosePacket p,Supplier<NetworkEvent.Context> ctx){var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewFlightClient.pose(p)));c.setPacketHandled(true);}
}
