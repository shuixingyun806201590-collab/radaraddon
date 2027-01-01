package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.company.MissionContact;
import com.yourname.radaraddon.network.FcrSaContact;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class DailyMissionSensorsTest {
    private final List<MissionContact> contacts=List.of(
            new MissionContact(-15L,"CAP_FIGHTER",1412,280,33,51L,false),
            new MissionContact(-16L,"BASE_RADAR",1123,80,192,0L,true),
            new MissionContact(-17L,"HVT_N1000",1592,80,3,82L,false),
            new MissionContact(-18L,"BASE_FUEL",1610,80,0,0L,false));

    @Test public void mergePreservesPhysicalTargetsAndClassifiesDistantContacts() {
        var scope=new ArrayList<AirborneRadarTarget>();
        var tracked=new AirborneRadarTarget(82L,new Vec3(1594,83,3),Vec3.ZERO,1594,false,false);
        scope.add(tracked);
        DailyMissionSensors.radar(contacts,Vec3.ZERO,scope);
        assertEquals(3,scope.size());
        assertSame(tracked,scope.get(0));
        assertEquals(51L,scope.get(1).shipId());
        assertEquals(2,scope.get(1).targetDomain);
        assertEquals(1,scope.get(2).targetDomain);
        DailyMissionSensors.radar(contacts,Vec3.ZERO,scope);
        assertEquals(3,scope.size());
    }

    @Test public void receiverUsesRelativeContactsNotLocks() {
        var picture=new ArrayList<FcrSaContact>();
        DailyMissionSensors.link(List.of(),Vec3.ZERO,picture);
        assertTrue(picture.isEmpty());
        DailyMissionSensors.link(contacts,new Vec3(100,70,20),picture);
        assertEquals(3,picture.size());
        assertEquals(1023,picture.get(1).relX,0);
        assertEquals(172,picture.get(1).relZ,0);
        assertTrue(picture.get(1).source());
        assertFalse(picture.get(1).locked());
        assertFalse(picture.get(0).source());
    }
}
