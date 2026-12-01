package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.guidance.ir.IrRackView;
import net.minecraft.world.entity.Entity;

/** Synchronous native launch transaction; admission is not a request or a nearby-entity search. */
final class CrewIrLaunchScope {
    final CrewIrSession session;
    final IrRackView capture;
    final long shot;
    boolean admitting;
    Entity prepared,admitted;
    CrewIrLaunchScope(CrewIrSession session,long shot) { this.session=session;capture=session.view;this.shot=shot; }
}
