package com.yourname.radaraddon.campaign;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.BitSet;
import java.util.HashMap;

import static org.junit.Assert.*;

public class DailyWorksDesignTest {
    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test public void nodesCarryEveryOriginalStateSupportAndDamageCore() {
        checkNode("PAC_COMMAND", 0);
        checkNode("BASE_FUEL", 1);
        checkNode("BASE_STORE", 2);
        checkNode("ASSEMBLY", 4);
    }

    private static void checkNode(String role, int index) {
        var shape = NodeSiteShape.get(index);
        assertEquals(shape.radius, DailyWorksDesign.radius(role));
        assertEquals(21, DailyWorksDesign.radiusZ(role));
        assertEquals(shape.height, DailyWorksDesign.height(role));
        var seen = new BitSet(shape.states.length);
        var cores = new BitSet(shape.states.length);
        DailyWorksDesign.visit(role, (x, dy, z, state, core) -> {
            assertTrue(Math.abs(x) <= shape.radius && Math.abs(z) <= DailyWorksDesign.radiusZ(role));
            int col = (z + shape.radius) * shape.width + x + shape.radius;
            int key = (dy + 2) * shape.plane + col;
            assertFalse(seen.get(key));
            assertSame(shape.states[key], state);
            seen.set(key);
            if (core) cores.set(key);
        });
        assertEquals(shape.body.length + 2 * shape.columns.length, seen.cardinality());
        assertTrue(shape.cores.length > 0);
        assertEquals(shape.cores.length, cores.cardinality());
        for (int key : shape.cores) assertTrue(cores.get(key));
    }

    @Test public void southFacingBatteriesUseCampaignBermsAndLeaveEquipmentToDefense() {
        for (String role : new String[]{"PAC_RADAR", "BASE_RADAR", "PAC_FLAK", "BASE_FLAK",
                "PAC_LAUNCHER", "PAC_INTERCEPTOR"}) {
            CampaignKind kind = DailyDefense.kind(role);
            boolean sensor = kind == CampaignKind.RADAR || kind == CampaignKind.CIWS;
            assertEquals(kind == CampaignKind.CIWS ? 10 : 12, DailyWorksDesign.radius(role));
            assertEquals(CampaignBases.padRadius(kind), DailyWorksDesign.padRadius(role));
            assertEquals(sensor ? 1 : 2, DailyWorksDesign.height(role));
            var cells = new HashMap<BlockPos, BlockState>();
            DailyWorksDesign.visit(role, (x, dy, z, state, core) -> {
                assertFalse(core);
                assertNull(cells.put(new BlockPos(x, dy, z), state));
            });
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
                assertSame(Blocks.STONE_BRICKS.defaultBlockState(), cells.remove(new BlockPos(x, -1, z)));
            var berm = CampaignBatteryLayout.fortificationCells(CampaignBases.extent(kind),
                    CampaignBases.padRadius(kind), sensor);
            for (int[] c : berm) {
                BlockState state = (c[3] == 0 ? Blocks.COARSE_DIRT : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState();
                assertSame(state, cells.remove(new BlockPos(-c[0], c[1] - 1, -c[2])));
            }
            assertTrue(cells.isEmpty());
        }
    }

    @Test public void unrelatedRolesDoNotAcquireAFootprint() {
        assertEquals(0, DailyWorksDesign.radius("CAS_TRENCH"));
        assertThrows(IllegalArgumentException.class, () ->
                DailyWorksDesign.visit("CAS_TRENCH", (x, dy, z, state, core) -> fail()));
    }
}
