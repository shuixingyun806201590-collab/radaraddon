package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import java.util.List;

/** Vehicle radar power is independent of weapon choice, and only applies to occupied automatic crew turrets. */
public final class CrewRadar {
    private CrewRadar() {}
    private static List<RadarAntennaBlockEntity> antennas(ServerLevel level,Object ship) {
        return TurretGunPort.all(level,ship).stream().filter(TurretRingBlockEntity::crewAutomatic)
            .flatMap(r->TurretBearings.bearings(r).stream()).filter(b->b instanceof RadarAntennaBlockEntity)
            .map(b->(RadarAntennaBlockEntity)b).toList();
    }
    public static int flags(ServerLevel level,Object ship) {
        var antennas=antennas(level,ship);
        return antennas.isEmpty()?0:CrewGunStatusPacket.C_RADAR | (antennas.stream().anyMatch(RadarAntennaBlockEntity::crewRadarOn)?CrewGunStatusPacket.C_RADAR_ON:0);
    }
    public static void toggle(ServerPlayer p,long expectedShip) {
        if(!p.isAlive() || p.isSpectator() || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        Object ship=VsPhysics.shipAt(p.serverLevel(),seat.seatPos());
        if(ship==null || VsPhysics.shipId(ship)!=expectedShip || CrewCampaignUnits.campaignUnit(p.serverLevel(),expectedShip)) return;
        var antennas=antennas(p.serverLevel(),ship);
        if(antennas.isEmpty()) return;
        long now=p.serverLevel().getGameTime();
        if(antennas.stream().anyMatch(a->now-a.crewSwitchAt()<5)) return;
        boolean on=antennas.stream().noneMatch(RadarAntennaBlockEntity::crewRadarOn);
        for(var ant:antennas) ant.setCrewRadarOn(on);
        p.displayClientMessage(Component.translatable(on?"crew.radaraddon.radar_on":"crew.radaraddon.radar_off"),true);
    }
}
