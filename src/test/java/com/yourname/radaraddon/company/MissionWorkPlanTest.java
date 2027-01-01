package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailyTrenchSite;
import com.yourname.radaraddon.campaign.DailyWorksDesign;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

public class MissionWorkPlanTest {
    @BeforeClass public static void init() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final class Site implements DailyTrenchSite {
        final Map<BlockPos,BlockState> changes=new HashMap<>();
        boolean loaded=true, slope;
        int cuts, writes;
        BlockPos locked, busy;
        public int surface(int x,int z) {
            return !loaded ? Integer.MIN_VALUE : 70+(slope?Math.floorDiv(x,6):0);
        }
        private BlockState original(BlockPos p) {
            int dy=p.getY()-surface(p.getX(),p.getZ());
            return dy==0 ? Blocks.GRASS_BLOCK.defaultBlockState().setValue(BlockStateProperties.SNOWY,true)
                    : (dy<0?Blocks.DIRT:Blocks.AIR).defaultBlockState();
        }
        public BlockState read(BlockPos p) { return loaded?changes.getOrDefault(p,original(p)):null; }
        public boolean editable(BlockPos p,BlockState old) { return !protectedAt(p); }
        public boolean protectedAt(BlockPos p) { return p.equals(locked); }
        public boolean occupied(BlockPos p) { return p.equals(busy); }
        public boolean write(BlockPos p,BlockState state) {
            assertTrue(loaded);
            assertFalse(protectedAt(p));
            if (state.isAir() && !original(p).isAir()) cuts++;
            if (original(p)==state) changes.remove(p);
            else changes.put(p,state);
            writes++;
            return true;
        }
    }

    private static MissionSpawnLedger ledger(String role) {
        var b=new MissionSpawnLedger(UUID.randomUUID(),UUID.randomUUID(),0,0,0);
        b.add(role,0,0,0);
        return b;
    }

    private static int build(Site site,MissionSpawnLedger b) {
        for (int i=1;i<500;i++) {
            int before=site.writes;
            var budget=new MissionWorkBudget(Long.MAX_VALUE);
            boolean done=MissionWorks.build(site,b,b.records.get(0),budget);
            assertFalse(b.failed);
            assertTrue(site.writes-before<=256);
            assertEquals(site.writes-before,budget.writes);
            if (done) return i;
        }
        throw new AssertionError("unfinished "+b.records.get(0).role);
    }

    private static void clear(Site site,MissionEntityRecord r) {
        for (int i=0;i<500;i++) {
            int before=site.writes;
            boolean done=MissionWorks.rollback(site,r,new MissionWorkBudget(Long.MAX_VALUE));
            assertTrue(site.writes-before<=256);
            if (done) return;
        }
        fail("rollback blocked");
    }

    @Test public void originalDesignsOnSlopeAndExcavationRoundTripEveryState() {
        for (String role:new String[]{"CAS_TRENCH","PAC_COMMAND","BASE_FUEL","BASE_STORE","ASSEMBLY",
                "PAC_RADAR","PAC_LAUNCHER","PAC_INTERCEPTOR","PAC_FLAK","BASE_RADAR","BASE_FLAK"}) {
            Site site=new Site();
            site.slope=!role.equals("CAS_TRENCH");
            var b=ledger(role);
            int slices=build(site,b);
            var r=b.records.get(0);
            assertTrue(role,slices>1);
            assertEquals(0,r.memory.getInt("sample"));
            if (role.equals("CAS_TRENCH")) {
                assertTrue(site.cuts>100);
                long[] seats=r.memory.getLongArray(MissionTrench.SEATS);
                assertEquals(27,seats.length);
                for (long loc:seats) {
                    BlockPos pos=BlockPos.of(loc);
                    assertTrue(site.read(pos).isAir());
                    assertTrue(site.read(pos.above()).isAir());
                    assertTrue(site.read(pos.below()).is(Blocks.SPRUCE_PLANKS));
                }
            } else {
                DailyWorksDesign.visit(role,(x,y,z,state,core)->assertSame(role,state,site.read(r.root().offset(x,y,z))));
            }
            r.observe(MissionEntityState.SPAWNED,1);
            var loaded=MissionEntityRecord.load(r.save());
            site.loaded=false;
            assertFalse(MissionWorks.rollback(site,loaded,new MissionWorkBudget(Long.MAX_VALUE)));
            site.loaded=true;
            int count=site.changes.size();
            clear(site,loaded);
            System.out.println(role+" cells="+count+" slices="+slices+" remaining="+site.changes.size());
            assertTrue(role,site.changes.isEmpty());
            assertTrue(loaded.memory.getList("placed",Tag.TAG_COMPOUND).isEmpty());
        }
    }

    @Test public void interruptedWriteAndInterruptedUndoSurviveReload() {
        var site=new Site();
        var b=ledger("BASE_STORE");
        var r=b.records.get(0);
        site.loaded=false;
        assertFalse(MissionWorks.build(site,b,r,new MissionWorkBudget(Long.MAX_VALUE)));
        assertEquals(0,site.writes);
        site.loaded=true;
        for (int i=0;i<60 && site.writes<600;i++)
            assertFalse(MissionWorks.build(site,b,r,new MissionWorkBudget(Long.MAX_VALUE)));
        assertTrue(site.writes>=600);
        b=MissionSpawnLedger.load(b.save());
        assertFalse(MissionWorks.build(site,b,b.records.get(0),new MissionWorkBudget(Long.MAX_VALUE)));
        b=MissionSpawnLedger.load(b.save());
        build(site,b);
        clear(site,b.records.get(0));
        assertTrue(site.changes.isEmpty());
    }

    @Test public void destroyedFoundationRestoresButPlayerReplacementProtectionAndOccupantsWin() {
        var site=new Site();
        var b=ledger("PAC_COMMAND");
        var data=new CompanySavedData();
        data.ledgers.put(b.missionId,b);
        build(site,b);
        var r=b.records.get(0);
        r.observe(MissionEntityState.SPAWNED,1);
        var corner=r.root().offset(26,-1,12);
        var ruined=r.root().offset(-26,-1,12);
        var protectedCell=r.root().offset(-23,-1,15);
        var originalPart=site.read(corner);
        assertNotSame(site.original(corner),originalPart);
        MissionWorks.replaced(data,corner);
        site.write(ruined,Blocks.AIR.defaultBlockState());
        site.locked=protectedCell;
        site.busy=ruined;
        r=MissionEntityRecord.load(r.save());
        for (int i=0;i<100;i++) assertFalse(MissionWorks.rollback(site,r,new MissionWorkBudget(Long.MAX_VALUE)));
        assertTrue(site.read(ruined).isAir());
        site.busy=null;
        clear(site,r);
        assertSame(site.original(ruined),site.read(ruined));
        assertSame(originalPart,site.read(corner));
        assertEquals(2,site.changes.size());
    }
}
