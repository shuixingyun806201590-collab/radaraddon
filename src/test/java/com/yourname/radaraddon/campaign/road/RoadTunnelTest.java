package com.yourname.radaraddon.campaign.road;

import com.yourname.radaraddon.campaign.CampaignRoadStyle;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import org.junit.Test;

import static com.yourname.radaraddon.campaign.road.RoadKind.*;
import static org.junit.Assert.*;

public class RoadTunnelTest {
    private static final int Y = 65; // first free block above the pavement

    private static RoadLine line() {
        RoadLine line = new RoadLine();
        int n = line.n = 64;
        line.x = new int[n]; line.z = new int[n]; line.y = new int[n];
        line.kind = new byte[n]; line.dx = new float[n]; line.dz = new float[n];
        line.first = 0; line.last = n - 1;
        for (int i = 0; i < n; i++) {
            line.x[i] = i;
            line.y[i] = Y;
            line.dx[i] = 1;
        }
        return line;
    }

    private static class Ridge implements RoadGroundProbe {
        public int floor(int x, int z) { return Y + (x >= 15 && x <= 48 ? 22 : 21); }
        public int classify(int x, int y, int z) { return y < floor(x, z) ? NATURAL : AIR; }
        public int minY() { return -64; }
        public int maxY() { return 319; }
    }

    @Test public void portalsAndRibsKeepTheFullApertureAcrossSectionBoundaries() {
        RoadLine line = line();
        RoadParams p = new RoadParams();
        Ridge ridge = new Ridge();
        int[][][] ops = new int[64][15][22];
        for (int section : new int[]{2, 0, 3, 1}) {
            int[] count = {0};
            assertTrue(RoadSection.ops(line, section, p, ridge, 0, (x,y,z,kind,lateral) -> {
                count[0]++;
                if (x >= 14 && x <= 49 && Math.abs(z) <= 7 && y >= Y && y < Y + 22)
                    ops[x][z + 7][y - Y] = kind;
            }));
            assertTrue("Section operations: " + count[0], count[0] <= 4200);
        }
        for (int x = 16; x <= 47; x++) {
            boolean portal = x == 16 || x == 47;
            for (int z = -4; z <= 4; z++) {
                int h = new int[]{15, 15, 14, 13, 11}[Math.abs(z)];
                int[] column = ops[x][z + 7];
                for (int i = 0; i < h; i++) assertEquals(OP_CLEAR, column[i]);
                int arch = z == 0 && x % 12 == 6 ? OP_LIGHT : portal ? OP_PORTAL_TRIM
                        : x % 12 == 0 ? OP_GIRDER : OP_LINING;
                assertEquals(arch, column[h]);
                assertEquals(!portal ? OP_LINING : z == 0 ? OP_POST : OP_PORTAL, column[h + 1]);
            }
            for (int z : new int[]{-5, 5}) {
                int[] wall = ops[x][z + 7];
                assertEquals(OP_GIRDER, wall[0]);
                assertEquals(OP_GIRDER, wall[1]);
                for (int i = 2; i <= 11; i++)
                    assertEquals(i == 3 && x % 12 == 6 ? OP_BEACON
                            : portal ? OP_PORTAL_TRIM : x % 12 == 0 ? OP_GIRDER : OP_LINING, wall[i]);
            }
            if (portal) for (int z = -7; z <= 7; z++) assertEquals(OP_PORTAL_TRIM, ops[x][z + 7][18]);
        }
        for (int x : new int[]{14, 15, 48, 49}) {
            for (int z = -4; z <= 4; z++)
                for (int i = 0; i < ridge.floor(x,z) - Y; i++) assertEquals(OP_CLEAR, ops[x][z + 7][i]);
            for (int z : new int[]{-5, 5}) {
                assertEquals(OP_GIRDER, ops[x][z + 7][0]);
                assertEquals(OP_PORTAL_TRIM, ops[x][z + 7][18]);
            }
        }
    }

    @Test public void shallowCentreCannotBorrowCoverFromNeighbouringBores() {
        RoadLine line = line();
        RoadParams p = new RoadParams();
        Ridge ridge = new Ridge() {
            public int floor(int x, int z) { return Y + (x == 31 ? 21 : 22); }
        };
        assertFalse(RoadSection.tunnel(line, 31, p, ridge));
        assertTrue(RoadSection.tunnel(line, 30, p, ridge));
        assertTrue(RoadSection.tunnel(line, 32, p, ridge));
        p.openCutMax = 16;
        assertTrue(p.openCutHeight() >= p.tunnelCover);
    }

    @Test public void protectedCrownOrCopingStopsTheWholeSection() {
        for (int[] keep : new int[][]{{16,18,7}, {18,15,0}, {24,16,0}}) {
            Ridge ridge = new Ridge() {
                public int classify(int x, int y, int z) {
                    return x == keep[0] && y == Y + keep[1] && z == keep[2] ? KEEP : super.classify(x,y,z);
                }
            };
            assertFalse(RoadSection.ops(line(), 1, new RoadParams(), ridge, 0,
                    (x,y,z,kind,lateral) -> fail("Partial tunnel emitted")));
        }
    }

    @Test public void onlyCentrelineFixturesReplaceTheLining() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var roof = CampaignRoadStyle.block(CampaignRoadStyle.DIRT, OP_LIGHT, 18, Y + 15, 0, 0, 63);
        var booth = CampaignRoadStyle.block(CampaignRoadStyle.DIRT, OP_LIGHT, 18, Y + 2, 7, 7, 63);
        assertTrue(roof.is(Blocks.SEA_LANTERN));
        assertTrue(booth.is(Blocks.LANTERN));
        assertTrue(booth.getValue(LanternBlock.HANGING));
    }
}
