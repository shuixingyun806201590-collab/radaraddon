package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class DailyDefenseTest {
    @Test public void stationsDoNotReplaceSupplyOrCommand() {
        assertSame(CampaignKind.RADAR, DailyDefense.kind("BASE_RADAR"));
        assertSame(CampaignKind.RADAR, DailyDefense.kind("PAC_RADAR"));
        assertSame(CampaignKind.PAC2, DailyDefense.kind("PAC_LAUNCHER"));
        assertSame(CampaignKind.PAC3, DailyDefense.kind("PAC_INTERCEPTOR"));
        assertSame(CampaignKind.CIWS, DailyDefense.kind("PAC_FLAK"));
        assertSame(CampaignKind.CIWS, DailyDefense.kind("BASE_FLAK"));
        assertNull(DailyDefense.kind("PAC_COMMAND"));
        assertNull(DailyDefense.kind("BASE_FUEL"));
    }

    @Test public void delayedReleaseRequiresMatchingLiveRackAndTarget() {
        CompoundTag rack = new CompoundTag(), shot = new CompoundTag();
        UUID id = UUID.randomUUID();
        rack.putUUID("DailyUnit", id);
        rack.putLong("DailyShip", 42);
        rack.putLong("DailyUntil", 30);
        shot.putUUID("DailyBank", id);
        shot.putLong("target_ship", 42);
        assertTrue(DailyDefense.valid(rack, shot, 25));
        assertFalse(DailyDefense.valid(rack, shot, 31));
        assertFalse(DailyDefense.valid(rack, shot, 10));
        rack.putLong("DailyShip", 43);
        assertFalse(DailyDefense.valid(rack, shot, 25));
        shot.putUUID("DailyIntercept", UUID.randomUUID());
        assertTrue(DailyDefense.valid(rack, shot, 25));
        shot.putUUID("DailyBank", UUID.randomUUID());
        assertFalse(DailyDefense.valid(rack, shot, 25));
    }

    @Test public void excessThreatTurnsOffOnlyThisEmitterAndRearms() {
        CompoundTag a = new CompoundTag(), b = new CompoundTag();
        assertTrue(DailyIntercept.online(a, 500, 1, 1, 600));
        assertFalse(DailyIntercept.online(a, 500, 2, 1, 600));
        assertTrue(DailyIntercept.online(b, 501, 0, 0, 501));
        assertFalse(DailyIntercept.online(a, 699, 0, 1, 699));
        assertTrue(DailyIntercept.online(a, 700, 2, 1, 760));
        assertTrue(DailyIntercept.online(a, 899, 2, 1, 965));
        assertFalse(DailyIntercept.online(a, 900, 2, 1, 965));
    }

    @Test public void crossingInterceptAndStopDoNotLeaveIndependentFlights() {
        Vec3 from = new Vec3(-4, 0, 0), to = new Vec3(4, 0, 0);
        assertTrue(DailyIntercept.meets(from, to, to, from));
        assertFalse(DailyIntercept.meets(from, to, from.add(0, 4, 0), to.add(0, 4, 0)));
        CompoundTag data = new CompoundTag();
        data.put("DailyFlight", new CompoundTag());
        DailyIntercept.abort(data);
        assertFalse(data.contains("DailyFlight"));
    }
}
