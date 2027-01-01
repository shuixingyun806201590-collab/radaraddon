package com.yourname.radaraddon.guidance.aam;

import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.guidance.aam.CountermeasureCloud.*;

public class DecoyBreakLockTest {
    private static final Vec3 TARGET = new Vec3(1200, 60, -80);
    private static final Vec3 SEEKER = TARGET.add(80, 0, 0);

    private static DecoySim cloud(Vec3 pos, String type) {
        return new DecoySim(UUID.randomUUID(), pos, Vec3.ZERO, type, 0);
    }

    @Test public void twoEndpointQueryCountsTheSharedBoundaryOnce() {
        var decoys = List.of(cloud(TARGET, TYPE_CHAFF), cloud(SEEKER, TYPE_CHAFF),
                cloud(TARGET.add(40, 0, 0), TYPE_BOTH));
        double radius = DecoyBreakLock.MISSILE_CHAFF_RADIUS;
        assertEquals(2, DecoyCloudIndex.countNearEither(decoys, TARGET, null, radius, TYPE_CHAFF));
        assertEquals(3, DecoyCloudIndex.countNearEither(decoys, TARGET, SEEKER, radius, TYPE_CHAFF));
        assertEquals(2, DecoyCloudIndex.countNearEither(decoys, TARGET, TARGET, radius, TYPE_CHAFF));
    }

    @Test public void flareDeadAndOutOfRangeContactsDoNotSpoofRadar() {
        var dead = cloud(TARGET, TYPE_CHAFF);
        dead.kill();
        var decoys = List.of(dead, cloud(SEEKER, TYPE_FLARE), cloud(TARGET.add(0, 40.01, 0), TYPE_BOTH),
                cloud(SEEKER.add(0, 0, -40.01), TYPE_CHAFF));
        assertEquals(0, DecoyCloudIndex.countNearEither(decoys, TARGET, SEEKER,
                DecoyBreakLock.MISSILE_CHAFF_RADIUS, TYPE_CHAFF));
    }
}
