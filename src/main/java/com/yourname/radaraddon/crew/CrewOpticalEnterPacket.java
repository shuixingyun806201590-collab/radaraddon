package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Server-selected source; the client never supplies the weapon address to acquire crew control. */
public record CrewOpticalEnterPacket(long ship,long epoch,BlockPos position,int entity,BlockPos local) {
    public static void encode(CrewOpticalEnterPacket p,FriendlyByteBuf b) { b.writeLong(p.ship);b.writeLong(p.epoch);b.writeBlockPos(p.position);b.writeVarInt(p.entity);b.writeBlockPos(p.local); }
    public static CrewOpticalEnterPacket decode(FriendlyByteBuf b) { return new CrewOpticalEnterPacket(b.readLong(),b.readLong(),b.readBlockPos(),b.readVarInt(),b.readBlockPos()); }
    public static void handle(CrewOpticalEnterPacket p,Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(()->com.yourname.radaraddon.network.SafeClientDispatch.run("com.yourname.radaraddon.crew.client.CrewOpticalClient","enter",CrewOpticalEnterPacket.class,p));context.get().setPacketHandled(true);
    }
}
