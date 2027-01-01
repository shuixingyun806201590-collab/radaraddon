package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.DailyMissionKind;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;
import static org.junit.Assert.*;

public class DailyStrikeTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static DailyMission mission() {
        var t = new StrikeTarget(2, "港区", "仓储区", "A-6", 0, 0, 180, new int[]{-20,20,20,-20},
                new int[]{-20,-20,20,20}, -80,-80,160,192,123);
        var m = new DailyMission(UUID.randomUUID(), DailyMissionKind.CITY_BOMBING, 0, 0);
        m.strike = StrikeContractData.start(t, 100, OWNER);
        m.acceptedBy = OWNER;
        m.deadline = 400;
        return m;
    }

    @Test public void emptySitesAndSparseColumnsFailBeforeOffer() {
        var t = mission().strike.target;
        assertFalse(StrikeFootprint.sufficient(t, (x,z) -> 0));
        assertFalse(StrikeFootprint.sufficient(t, (x,z) -> x >= 20 || x == 0 && z < 8 ? 1 : 0));
        assertTrue(StrikeFootprint.sufficient(t, (x,z) -> x == 0 && z < 12 ? 1 : 0));
    }

    @Test public void onlyAcceptedPilotCanEarnAndSameBombCannotBeCountedTwice() {
        var m = mission();
        var other = UUID.randomUUID();
        assertEquals(other, StrikeRules.attribute(other, OWNER, 1));
        assertEquals(OWNER, StrikeRules.attribute(null, OWNER, 512));
        assertNull(StrikeRules.attribute(null, OWNER, 513));
        assertFalse(DailyStrike.record(m, 101, other, 0, 0, 40));
        assertFalse(DailyStrike.record(m, 101, null, 0, 0, 40));
        assertFalse(DailyStrike.record(m, 101, OWNER, 198, 0, 40));
        var tag = new CompoundTag();
        assertTrue(StrikeHooks.firstBlast(tag));
        assertFalse(StrikeHooks.firstBlast(tag));
        assertTrue(StrikeHooks.firstBlast(new CompoundTag()));
        assertEquals(0, m.strike.hitCount);
    }

    @Test public void yieldAndAccuracyAreRequiredAndCompletionStopsCredit() {
        var m = mission();
        for (int i = 0; i < 6; i++) assertTrue(DailyStrike.record(m, 102, OWNER, 0, 0, 32));
        assertFalse(m.complete);
        assertTrue(DailyStrike.record(m, 103, OWNER, 0, 0, 32));
        assertTrue(m.complete);
        assertTrue(m.progress.contains("100%"));
        assertFalse(DailyStrike.record(m, 104, OWNER, 0, 0, 40));
        var miss = mission();
        assertTrue(DailyStrike.record(miss, 103, OWNER, 100, 0, 224));
        assertFalse(miss.complete);
        assertFalse(DailyStrike.record(miss, 400, OWNER, 0, 0, 224));
    }

    @Test public void penaltiesNeverChargeAndOldDebtCannotBlock() {
        var d = mission().strike;
        d.record(1, 1, 30, 101);
        assertEquals(0, d.settle(d.deadlineTick, false).payout);
        assertEquals(-1, d.result.rep);
        var old = d.save();
        old.putInt("debt", 1500);
        var restored = StrikeContractData.load(old);
        assertEquals(0, restored.debt);
        var claim = restored.claim(5000, 2000);
        assertTrue(claim.finished);
        assertEquals(0, claim.take);
        var legacy = new CompanyContract(UUID.randomUUID(), CompanyContract.Kind.BOMB,0,0,2,0,"",0,0,256,
                1,2,"","","",true,true,false,true,0,0);
        legacy.strike = restored;
        legacy.strike.debt = 1500;
        assertNull(StrikeRules.acceptCheck(List.of(legacy), null));
        assertEquals(0, StrikeRules.debt(List.of(legacy)));
    }
}
