package com.yourname.radaraddon.crew.backend;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.fleet.FleetLaunchTicket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Tracks only the exact BE and receipt requested by this binding, never another launcher's ammo delta. */
public final class CrewFleetShot {
    private FleetLauncherBlockEntity source;
    private FleetLaunchTicket ticket;
    public boolean pending() { return ticket!=null; }
    public boolean start(ServerLevel level,FleetLauncherBlockEntity be,AbstractContraptionEntity ace,BlockPos local,BlockPos original) {
        if(ticket!=null || be==null || be.busy()) return false;
        source=be;
        ticket=be.requestCrew(ace,local,original,CrewGun.mountOperator(level,original));
        return poll(be);
    }
    public boolean poll(FleetLauncherBlockEntity current) {
        if(ticket==null) return false;
        // Ordinary single rails replace themselves with an empty rack on success, removing this BE.
        if(ticket.state()==FleetLaunchTicket.FIRED) { clear();return true; }
        if(current!=source || current==null || current.isRemoved() || !current.intact()) { clear();return false; }
        if(ticket.state()==FleetLaunchTicket.PENDING) return false;
        clear();return false;
    }
    /** A committed native lid sequence remains the launcher's own operation after a weapon switch. */
    public void clear() { source=null;ticket=null; }
}
