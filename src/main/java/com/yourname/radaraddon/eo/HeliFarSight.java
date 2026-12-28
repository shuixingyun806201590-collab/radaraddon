package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.farshell.FarContact;
import com.yourname.radaraddon.farshell.FarTargets;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Only a live campaign contact may own this sensor reference. It is never a VS ship id. */
public final class HeliFarSight {
    private HeliFarSight() {}

    public static FarContact current(ServerLevel level,long id) {
        var far=FarTargets.get(level,id);
        if(id<=0 || far==null || far.id!=id || far.faction<0
                || !OpticalTargetRef.finite(far.center) || !OpticalTargetRef.finite(far.velocity))return null;
        var unit=CampaignRuntime.unit(level,id);
        return unit!=null && unit.contact==id && unit.alive() && !unit.awaitingLift && unit.shipId==0
                && unit.faction==far.faction && unit.kind.name().equals(far.kind) ? far : null;
    }

    /** The far directory stores blocks/tick. Both GaTarget and EO lead use blocks/second. */
    public static Vec3 velocity(FarContact far){return far.velocity.scale(20);}

    public static OpticalObservation acquire(ServerLevel level,Vec3 origin,FarContact far,OpticalChannel channel,long host) {
        var ref=new OpticalTargetRef(level.dimension().location(),OpticalTargetKind.WORLD_POINT,far.id,null,far.center);
        return OpticalVisibilityService.observe(level,origin,ref,channel,host);
    }

    static Vec3 firstSurface(ServerLevel level,Vec3 from,Vec3 stop,FarContact far) {
        if(!OpticalTargetRef.finite(stop) || FarTargets.pick(level,from,stop)!=far.id)return null;
        double t=far.entry(from,stop);
        // Strictly in front of the nearest terrain, hull, entity or unresolved boundary.
        if(!(t>0 && t<1))return null;
        return from.lerp(stop,t);
    }
}
