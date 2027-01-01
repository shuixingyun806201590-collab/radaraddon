package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailySites;
import com.yourname.radaraddon.campaign.DailyWorksDesign;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static com.yourname.radaraddon.company.DailyMissionKind.*;
import static org.junit.Assert.*;

public class DailyWorkSitesTest {
    private static MissionSpawnLedger ledger(int x, int z) {
        return new MissionSpawnLedger(UUID.randomUUID(), UUID.randomUUID(), x, z, 123);
    }

    @Test public void samplesAndSurveyMarginsStayInOneNineByNineRegion() {
        for (var kind : new DailyMissionKind[]{BASE_DESTROY, SEAD, CAS_FRONTLINE, HVT_CONVOY}) {
            for (int origin = -16; origin < 0; origin++) {
                var b = ledger(origin, 15 - (origin & 15));
                DailyScript.of(kind).plan(b);
                assertEquals(81, MissionTickets.total(b));
                assertEquals(64, MissionTickets.reach(b));
                for (var r : b.records) {
                    if (r.mobile()) continue;
                    boolean trench = r.role.equals("CAS_TRENCH");
                    int rx = 2 + (trench ? 16 : DailyWorksDesign.radius(r.role));
                    int rz = 2 + (trench ? 14 : DailyWorksDesign.radiusZ(r.role));
                    assertEquals(r.role, r.root(), DailySites.candidate(b,r,0));
                    assertNull(DailySites.candidate(b,r,-1));
                    assertNull(DailySites.candidate(b,r,DailySites.SITE_SAMPLES));
                    int count = 0;
                    for (int i = 0; i < DailySites.SITE_SAMPLES; i++) {
                        var p = DailySites.candidate(b,r,i);
                        if (p == null) continue;
                        count++;
                        assertTrue(Math.abs(p.getX() - r.targetPos.x) <= 32);
                        assertTrue(Math.abs(p.getZ() - r.targetPos.z) <= 32);
                        assertTrue(((p.getX()-rx)>>4) >= (b.x>>4)-4);
                        assertTrue(((p.getX()+rx)>>4) <= (b.x>>4)+4);
                        assertTrue(((p.getZ()-rz)>>4) >= (b.z>>4)-4);
                        assertTrue(((p.getZ()+rz)>>4) <= (b.z>>4)+4);
                        for (var other : b.records) {
                            if (other == r) continue;
                            if (other.mobile()) {
                                if (kind == HVT_CONVOY) assertTrue(Math.abs(other.targetPos.x-p.getX()) > 27+19
                                        || Math.abs(other.targetPos.z-p.getZ()) > 21+19);
                                continue;
                            }
                            int ox = 2 + (trench ? 16 : DailyWorksDesign.radius(other.role));
                            int oz = 2 + (trench ? 14 : DailyWorksDesign.radiusZ(other.role));
                            assertTrue(Math.abs(other.pos.x-p.getX()) > ox + rx
                                    || Math.abs(other.pos.z-p.getZ()) > oz + rz);
                        }
                    }
                    assertTrue(r.role + " lacks alternatives", count > 1);
                }
            }
        }
    }

    @Test public void rectangularClearanceIncludesTheSurveyBorder() {
        var b = ledger(0,0);
        b.add("BASE_STORE",0,0,0);
        var store = b.records.get(0);
        assertTrue(DailySites.fits(b,store,-35,41));
        assertFalse(DailySites.fits(b,store,-36,41));
        assertFalse(DailySites.fits(b,store,-35,42));
        b.add("BASE_FUEL",30,0,20);
        assertFalse(DailySites.fits(b,store,-28,-26));
        assertTrue(DailySites.fits(b,store,-29,-26));
        assertTrue(DailySites.fits(b,store,-28,-27));
    }

    @Test public void mobileOrdersKeepTheSmallerPrewarmAndLastWorkRetainsTheFullRegion() {
        for (var kind : new DailyMissionKind[]{CAP, INTERCEPT}) {
            var mobile = ledger(0,0);
            DailyScript.of(kind).plan(mobile);
            assertEquals(49,MissionTickets.total(mobile));
            assertEquals(48,MissionTickets.reach(mobile));
        }
        var b = ledger(-2000,2000);
        DailyScript.of(CAS_FRONTLINE).plan(b);
        b.retired = 125;
        b.records.remove(0);
        var last = b.records.get(0);
        last.observe(MissionEntityState.DESTROYED,0);
        var copy = MissionSpawnLedger.load(b.save());
        assertEquals(81,MissionTickets.total(copy));
        copy.records.remove(0);
        assertEquals(49,MissionTickets.total(copy));
    }

    @Test public void oldConvoyWorkshopClearsTheCenterAndBothEscortPads() {
        var b = ledger(-5020,-987);
        b.add("HVT_N1000",0,0,0);
        b.add("HVT_ESCORT",-34,0,24);
        b.add("HVT_ESCORT",34,0,-24);
        b.add("ASSEMBLY",20,0,25);
        var copy = MissionSpawnLedger.load(b.save());
        var shop = copy.records.get(3);
        var first = DailySites.candidate(copy,shop,0);
        assertNotNull(first);
        assertEquals(34,first.getX()-copy.x);
        assertEquals(41,first.getZ()-copy.z);
        assertFalse(DailySites.fits(copy,shop,copy.x+34,copy.z+40));
        assertFalse(DailySites.fits(copy,shop,copy.x+34,copy.z+42));
        assertFalse(DailySites.fits(copy,shop,copy.x-34,copy.z+41));
        assertEquals(81,MissionTickets.total(copy));
    }

    @Test public void oldPendingLayoutsCanSeatInOrderWithoutChangingSavedTargets() {
        var oldBase = ledger(-3072,1024);
        oldBase.add("BASE_STORE",-23,0,16);
        oldBase.add("BASE_RADAR",0,0,-18);
        oldBase.add("BASE_FUEL",23,0,16);
        oldBase.add("BASE_FLAK",-30,0,-22);
        var oldPac = ledger(128,-128);
        oldPac.add("PAC_RADAR",0,0,0);
        oldPac.add("PAC_LAUNCHER",-26,0,-18);
        oldPac.add("PAC_INTERCEPTOR",26,0,-18);
        oldPac.add("PAC_COMMAND",-24,0,18);
        oldPac.add("PAC_FLAK",24,0,18);
        var oldFront = ledger(0,0);
        oldFront.add("CAS_TRENCH",-17,0,0);
        oldFront.add("CAS_TRENCH",17,0,0);
        for (var b : new MissionSpawnLedger[]{oldBase, oldPac, oldFront}) {
            var copy = MissionSpawnLedger.load(b.save());
            for (int i=0; i<copy.records.size(); i++) {
                var r = copy.records.get(i);
                var p = DailySites.candidate(copy,r,0);
                assertNotNull(r.role,p);
                r.pos = new Vec3(p.getX(),74,p.getZ());
                r.observe(MissionEntityState.SPAWNED,1);
                assertNull(DailySites.candidate(copy,r,0));
                assertEquals(b.records.get(i).targetPos,r.targetPos);
                assertEquals(b.records.get(i).recordId,r.recordId);
            }
        }
    }

    @Test public void completedOldDepotKeepsItsSmallFootingAndRealLocation() {
        var b = ledger(0,0);
        b.add("BASE_STORE",-23,0,16);
        b.add("BASE_FUEL",23,0,16);
        var store = b.records.get(0);
        var fuel = b.records.get(1);
        store.pos = new Vec3(-23,68,16);
        store.observe(MissionEntityState.SPAWNED,1);
        var placed = new ListTag();
        placed.add(new CompoundTag());
        store.memory.put("placed",placed);
        assertNotNull(DailySites.candidate(b,fuel,0));
        assertFalse(DailySites.fits(b,fuel,16,16));
        assertEquals(new Vec3(-23,68,16),store.pos);
        store.memory.put("workPalette",new ListTag());
        assertNull(DailySites.candidate(b,fuel,0));
    }
}
