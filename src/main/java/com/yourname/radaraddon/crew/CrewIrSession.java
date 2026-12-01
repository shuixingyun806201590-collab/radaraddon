package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.crew.backend.CrewRackTarget;
import com.yourname.radaraddon.guidance.aam.IrCaptureKey;
import com.yourname.radaraddon.guidance.ir.IrRackView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import java.util.UUID;

/** One physical head and one authorized crew operator. Never persisted as a target lock. */
final class CrewIrSession {
    final ServerLevel level;
    final long vehicle,epoch;
    final UUID operator;
    final CrewRackTarget mount;
    final Block physical;
    final byte kind;
    final IrCaptureKey key;
    long updated;
    int publishedCode=Integer.MIN_VALUE;
    IrRackView view;
    CrewOpticalFrame frame;
    CrewIrSession(ServerPlayer p,long vehicle,long epoch,CrewRackTarget mount) {
        level=p.serverLevel();operator=p.getUUID();this.vehicle=vehicle;this.epoch=epoch;this.mount=mount;
        physical=mount.state().getBlock();kind=mount.opticalSlot().kind();updated=level.getGameTime();
        // The native cache has no dimension field. A new lifetime must not revive another world's/old head's capture.
        UUID nonce=UUID.randomUUID();key=new IrCaptureKey(nonce.getMostSignificantBits()^nonce.getLeastSignificantBits(),mount.position().asLong());
    }
}
