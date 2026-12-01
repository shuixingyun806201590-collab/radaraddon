package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.eo.net.EoFlightPacket;
import com.yourname.radaraddon.eo.net.EoNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

final class OpticalFlightNotifications {
    private OpticalFlightNotifications() {}
    static void launched(ServerLevel level,Entity entity,WeaponLaunchContext context) {
        if(com.yourname.radaraddon.crew.CrewOpticalStations.launched(level,context.station(),entity))return;
        if(context.operator()==null)return;
        var player=level.getServer().getPlayerList().getPlayer(context.operator());
        if(player!=null)EoNetwork.send(player,new EoFlightPacket(entity.getUUID(),context.mode().ordinal()));
    }
}
