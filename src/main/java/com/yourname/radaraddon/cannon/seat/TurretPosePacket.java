package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.network.SafeClientDispatch;
import java.util.function.Supplier;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkDirection;

/** Compact pose update. Never send the magazine for a change of angle. */
public record TurretPosePacket(ResourceLocation dimension, BlockPos mount, int pose, int dispersion) {
    static void encode(TurretPosePacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeBlockPos(p.mount);
        b.writeInt(p.pose).writeInt(p.dispersion);
    }
    static TurretPosePacket decode(FriendlyByteBuf b) {
        return new TurretPosePacket(b.readResourceLocation(),b.readBlockPos(),b.readInt(),b.readInt());
    }
    static void handle(TurretPosePacket p, Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.TurretSight",
                "receive",TurretPosePacket.class,p));
        ctx.setPacketHandled(true);
    }
    public void send(ServerLevel level) {
        // Shipyard chunks have a separate VS audience, including observers outside the vanilla view square.
        var chunk = new ChunkPos(mount);
        var audience = new HashSet<>(level.getChunkSource().chunkMap.getPlayers(chunk,false));
        Object ship = VsPhysics.shipAt(level,mount);
        if (ship != null) {
            audience.addAll(VsPhysics.playersWatchingShipChunk(level,chunk.x,chunk.z));
            var control = TurretControl.current(level,ship);
            if (control != null) audience.add(control.pilot());
        }
        for (var player : audience)
            SeatCannonNetwork.CHANNEL.sendTo(this,player.connection.connection,NetworkDirection.PLAY_TO_CLIENT);
    }
}
