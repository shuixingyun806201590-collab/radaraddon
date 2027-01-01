package com.yourname.radaraddon.company;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

public class MissionTrenchTest {
    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final class Design {
        final Map<BlockPos,BlockState> cells=new HashMap<>();
        final ArrayList<BlockPos> seats=new ArrayList<>();

        Design() {
            MissionTrench.visit((x,y,z,state,board) -> {
                var p=new BlockPos(x,y,z);
                assertNull("overlapping front pieces at "+p,cells.put(p,state));
                if (board) {
                    assertTrue(state.is(Blocks.SPRUCE_PLANKS));
                    seats.add(p.above());
                }
            });
        }

        BlockState at(int x,int y,int z) { return cells.get(new BlockPos(x,y,z)); }
    }

    @Test public void actualStripHasTwoFiringStepsWireAndAnOpenCoveredPassage() {
        var d=new Design();
        assertEquals(1135,d.cells.size());
        assertEquals(388,d.cells.values().stream().filter(s -> s.is(Blocks.AIR)).count());
        assertEquals(14,d.cells.values().stream().filter(s -> s.is(Blocks.IRON_BARS)).count());
        assertEquals(370,d.cells.keySet().stream().map(p -> new BlockPos(p.getX(),0,p.getZ())).distinct().count());
        var xs=d.cells.keySet().stream().mapToInt(BlockPos::getX).summaryStatistics();
        var ys=d.cells.keySet().stream().mapToInt(BlockPos::getY).summaryStatistics();
        var zs=d.cells.keySet().stream().mapToInt(BlockPos::getZ).summaryStatistics();
        assertEquals(-16,xs.getMin()); assertEquals(15,xs.getMax());
        assertEquals(-3,ys.getMin()); assertEquals(4,ys.getMax());
        assertEquals(-14,zs.getMin()); assertEquals(13,zs.getMax());
        assertTrue(d.at(-4,-2,-5).is(Blocks.COARSE_DIRT));
        assertTrue(d.at(-4,-1,-5).is(Blocks.AIR));
        assertTrue(d.at(15,-2,-6).is(Blocks.ROOTED_DIRT));
        assertTrue(d.at(15,-1,-6).is(Blocks.AIR));
        assertTrue(d.at(-13,0,-13).getValue(BlockStateProperties.EAST));
        assertTrue(d.at(-13,0,-13).getValue(BlockStateProperties.WEST));
        assertTrue(d.at(5,0,-14).is(Blocks.DARK_OAK_FENCE));
        assertTrue(d.at(5,-3,0).is(Blocks.SPRUCE_PLANKS));
        assertTrue(d.at(5,-2,1).is(Blocks.PACKED_MUD));
        for (int z=1;z<=13;z++) {
            assertTrue(d.at(5,-1,z).is(Blocks.AIR));
            assertTrue(d.at(5,0,z).is(Blocks.AIR));
        }
        assertTrue(d.at(5,1,7).is(Blocks.DARK_OAK_LOG));
        assertEquals(Direction.Axis.X,d.at(5,1,7).getValue(BlockStateProperties.AXIS));
    }

    @Test public void allGuardBoardsAndTheRearSpurAreReachableThroughTheExcavatedLane() {
        var d=new Design();
        assertEquals(27,d.seats.size());
        assertEquals(5,d.seats.stream().mapToInt(BlockPos::getZ).distinct().count());
        var seen=new HashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(new BlockPos(0,-2,-3));
        while (!queue.isEmpty()) {
            var feet=queue.removeFirst();
            if (!Blocks.AIR.defaultBlockState().equals(d.cells.get(feet))
                    || !Blocks.AIR.defaultBlockState().equals(d.cells.get(feet.above())) || !seen.add(feet)) continue;
            for (var dir:Direction.Plane.HORIZONTAL) queue.add(feet.relative(dir));
        }
        assertTrue(seen.containsAll(d.seats));
        assertTrue(seen.contains(new BlockPos(-6,-2,7)));
        assertTrue(seen.contains(new BlockPos(5,-2,0)));
    }

    @Test public void fourteenInitialGuardsUseBothRelocatedWorksAfterReload() {
        var d=new Design();
        var ledger=new MissionSpawnLedger(UUID.randomUUID(),UUID.randomUUID(),120,-70,0);
        var valid=new HashSet<BlockPos>();
        for (int dx:new int[]{-19,19}) {
            var r=new MissionEntityRecord(UUID.randomUUID(),"CAS_TRENCH",Vec3.ZERO);
            r.pos=new Vec3(ledger.x+dx,73,ledger.z+3);
            r.observe(MissionEntityState.SPAWNED,1);
            r.memory.putLongArray(MissionTrench.SEATS,d.seats.stream().map(r.root()::offset)
                    .peek(valid::add).mapToLong(BlockPos::asLong).toArray());
            ledger.records.add(MissionEntityRecord.load(r.save()));
        }
        var assigned=new HashSet<BlockPos>();
        for (int i=0;i<14;i++) {
            BlockPos feet=MissionWorks.trenchSeat(ledger,i,0);
            assertTrue(valid.contains(feet));
            assertTrue(assigned.add(feet));
            assertEquals(71,feet.getY());
        }
        assertEquals(7,assigned.stream().filter(p -> p.getX()<ledger.x).count());
    }
}
