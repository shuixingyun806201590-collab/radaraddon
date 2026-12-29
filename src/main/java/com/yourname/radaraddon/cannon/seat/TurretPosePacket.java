package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.network.SafeClientDispatch;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkDirection;

/** Compact pose update. Never send the magazine for a change of angle. */
public record TurretPosePacket(ResourceLocation dimension, BlockPos mount, int pose) {
    static void encode(TurretPosePacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeBlockPos(p.mount);
        b.writeInt(p.pose);
    }
    static TurretPosePacket decode(FriendlyByteBuf b) {
        return new TurretPosePacket(b.readResourceLocation(),b.readBlockPos(),b.readInt());
    }
    static void handle(TurretPosePacket p, Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.TurretSight",
                "receive",TurretPosePacket.class,p));
        ctx.setPacketHandled(true);
    }
    public void send(ServerLevel level) {
        for (var player : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(mount),false))
            SeatCannonNetwork.CHANNEL.sendTo(this,player.connection.connection,NetworkDirection.PLAY_TO_CLIENT);
    }
}
