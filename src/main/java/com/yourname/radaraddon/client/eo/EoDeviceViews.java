package com.yourname.radaraddon.client.eo;

import net.minecraft.client.Minecraft;
import com.yourname.radaraddon.eo.net.EoPosePacket;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;

/** Observer updates never create a camera session, send input or run visibility queries. */
public final class EoDeviceViews {
    private EoDeviceViews(){}
    public static void receive(EoPosePacket p){
        var level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().location().equals(p.dimension())||!level.hasChunkAt(p.pos()))return;
        if(level.getBlockEntity(p.pos()) instanceof LaserTargetingPodBlockEntity pod){
            pod.eoApplyClientPose(p);
            FlightPhotoBeam.observe(p, pod);
        }
    }
}
