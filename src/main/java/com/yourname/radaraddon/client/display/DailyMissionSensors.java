package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.company.MissionContact;
import com.yourname.radaraddon.network.FcrSaContact;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Private advisory contacts. Real observations win. Do not put these in lock or weapon queues. */
final class DailyMissionSensors {
    private DailyMissionSensors() {}

    private static int domain(MissionContact contact) {
        if (!Double.isFinite(contact.x()) || !Double.isFinite(contact.y()) || !Double.isFinite(contact.z())) return 0;
        return switch (contact.role()) {
            case "CAP_FIGHTER", "INTERCEPT_BOMBER", "INTERCEPT_ESCORT" -> 2;
            case "PAC_RADAR", "BASE_RADAR", "HVT_S50", "HVT_N1000", "CAS_TANK", "HVT_ESCORT" -> 1;
            default -> 0;
        };
    }

    private static long key(MissionContact contact) {
        return contact.shipId()>0 ? contact.shipId() : contact.id();
    }

    static void radar(List<MissionContact> contacts,Vec3 origin,List<AirborneRadarTarget> scope) {
        next:
        for (var c:contacts) {
            int type=domain(c);
            long id=key(c);
            if (type==0 || id==0) continue;
            for (var live:scope) if (live.shipId()==id) continue next;
            Vec3 pos=new Vec3(c.x(),c.y(),c.z());
            int size=c.role().equals("INTERCEPT_BOMBER") || c.role().equals("HVT_N1000") ? 3 : 2;
            scope.add(new AirborneRadarTarget(id,pos,Vec3.ZERO,pos.distanceTo(origin),false,false,
                    0,.72f,1).withClassification(type,size));
        }
    }

    static void link(List<MissionContact> contacts,Vec3 origin,List<FcrSaContact> picture) {
        next:
        for (var c:contacts) {
            long id=key(c);
            if (id==0 || domain(c)==0) continue;
            for (var live:picture) if (live.id==id) continue next;
            Vec3 relative=new Vec3(c.x()-origin.x,c.y()-origin.y,c.z()-origin.z);
            picture.add(new FcrSaContact(id,relative,Vec3.ZERO,c.radiating() ? FcrSaContact.SOURCE : (byte)0));
        }
    }
}
