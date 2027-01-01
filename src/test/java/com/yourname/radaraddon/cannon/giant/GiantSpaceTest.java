package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.HashSet;

import static org.junit.Assert.*;

public class GiantSpaceTest {
    @Test public void rotatingAndScalingTheLoaderMovesTheMuzzleButPreservesUnitSpeed() {
        Vec3 muzzle = new Vec3(-20_000_003.5, 81, 20_000_012.5);
        GiantSpace ship = p -> new Vec3(12 + 2 * (p.z - 20_000_000), p.y + 5, 43 - 2 * (p.x + 20_000_000));
        Vec3 world = ship.point(muzzle);
        assertEquals(new Vec3(37, 86, 50), world);
        assertEquals(new Vec3(-1, 0, 0), ship.direction(world, muzzle.add(0, 0, -1)));
        assertSame(world, GiantSpace.WORLD.point(world));
        assertEquals(new Vec3(0, 1, 0), GiantSpace.WORLD.direction(world, world.add(0, 1, 0)));
    }

    @Test public void missingOrInvalidTransformsCannotFire() {
        GiantSpace missing = p -> null;
        assertNull(missing.direction(Vec3.ZERO, new Vec3(1, 0, 0)));
        assertNull(GiantSpace.WORLD.direction(null, Vec3.ZERO));
        assertNull(GiantSpace.WORLD.direction(Vec3.ZERO, Vec3.ZERO));
        assertNull(GiantSpace.WORLD.direction(Vec3.ZERO, new Vec3(Double.NaN, 0, 0)));
    }

    @Test public void allLoaderFacesReadTheirOwnLocalNeighborIncludingRearDriveCorners() {
        for (Direction face : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            GiantFrame f = new GiantFrame(new BlockPos(-20_000_000, 77, 20_000_015), face);
            var seen = new HashSet<BlockPos>();
            assertFalse(f.powered((source, side) -> {
                GiantCell cell = f.cell(source.relative(side.getOpposite()));
                assertTrue(Math.abs(cell.cx()) <= 1 && Math.abs(cell.cy()) <= 1 && cell.z() >= 0 && cell.z() < GiantRules.RL);
                assertTrue(seen.add(source));
                return false;
            }));
            assertEquals(66, seen.size());
            assertTrue(f.powered((p, d) -> p.equals(f.pos(1, -1, GiantRules.RL)) && d == f.back()));
            assertTrue(f.powered((p, d) -> p.equals(f.pos(-2, 0, 1)) && d == f.right().getOpposite()));
        }
    }
}
