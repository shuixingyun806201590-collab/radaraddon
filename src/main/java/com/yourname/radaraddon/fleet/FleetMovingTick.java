package com.yourname.radaraddon.fleet;

import com.simibubi.create.content.contraptions.behaviour.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;

/** Native lid progress on ordinary Create parts (including turret/elevation), not only CBC mounted racks. */
public final class FleetMovingTick implements MovementBehaviour {
    @Override public boolean renderAsNormalBlockEntity() { return true; }
    @Override public boolean mustTickWhileDisabled() { return true; }
    @Override public void tick(MovementContext context) {
        var c=context.contraption;
        if(c==null || c.entity==null || c.entity.isRemoved() || !(c.entity.level() instanceof ServerLevel level)
            || !VsPhysics.isLiveLevel(level)) return;
        var local=context.localPos;var info=c.getBlocks().get(local);
        if(info==null || !(info.state().getBlock() instanceof FleetLauncherBlock)
            || !(c.presentBlockEntities.get(local) instanceof FleetLauncherBlockEntity fleet)) return;
        fleet.setLevel(level);fleet.setBlockState(info.state());
        if(!fleet.busy()) return;
        fleet.advance(c.entity,local,c.anchor.offset(local));
        // Preserve the native inventory/sequence when Create writes its actor snapshot.
        writeExtraData(context);
    }
    @Override public void writeExtraData(MovementContext context) {
        var c=context.contraption;
        if(c!=null && c.presentBlockEntities.get(context.localPos) instanceof FleetLauncherBlockEntity fleet)
            context.blockEntityData=fleet.saveWithFullMetadata();
    }
}
