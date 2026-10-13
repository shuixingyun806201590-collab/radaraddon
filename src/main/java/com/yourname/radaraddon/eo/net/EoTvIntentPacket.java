package com.yourname.radaraddon.eo.net;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Exact logical UUID prevents entity-id reuse from steering another shot. */
public record EoTvIntentPacket(UUID missile, UUID session, long sequence, boolean begin, boolean clear, Vec3 direction) {
    public static void encode(EoTvIntentPacket p,FriendlyByteBuf b){b.writeUUID(p.missile);b.writeUUID(p.session);b.writeLong(p.sequence);
        b.writeBoolean(p.begin);b.writeBoolean(p.clear);b.writeDouble(p.direction.x);b.writeDouble(p.direction.y);b.writeDouble(p.direction.z);}
    public static EoTvIntentPacket decode(FriendlyByteBuf b){return new EoTvIntentPacket(b.readUUID(),b.readUUID(),b.readLong(),
            b.readBoolean(),b.readBoolean(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()));}
    public static void handle(EoTvIntentPacket p,Supplier<NetworkEvent.Context> ctx){ctx.get().enqueueWork(()->{
        var player=ctx.get().getSender();if(player!=null)com.yourname.radaraddon.eo.EoTvSessions.handle(player,p);
    });ctx.get().setPacketHandled(true);}
}
