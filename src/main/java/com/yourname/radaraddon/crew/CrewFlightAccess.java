package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

/** Observation does not seize a gun or grant in-flight steering. Both physical seat and seat entity must agree. */
public final class CrewFlightAccess {
    private CrewFlightAccess() {}
    public static long ship(ServerPlayer p) {
        if(p==null || !p.isAlive() || p.isSpectator() || !VsPhysics.isLiveLevel(p.serverLevel())
            || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null)return -1;
        var level=p.serverLevel();var pos=seat.seatPos();
        if(!level.hasChunkAt(pos) || !(level.getBlockState(pos).getBlock() instanceof CrewSeatBlock block)
            || block.role()!=seat.seatRole() || (block.role()!=CrewSeatAssign.ROLE_GUNNER && block.role()!=CrewSeatAssign.ROLE_COMMANDER))return -1;
        var ship=VsPhysics.shipAt(level,pos);long id=ship==null?-1:VsPhysics.shipId(ship);
        return id>0&&!CrewCampaignUnits.campaignUnit(level,id)?id:-1;
    }
    public static boolean valid(ServerPlayer p,long ship,UUID generation) {
        return ship(p)==ship && generation!=null && generation.equals(CrewFlightOrigins.generation(p.serverLevel(),ship));
    }
}
