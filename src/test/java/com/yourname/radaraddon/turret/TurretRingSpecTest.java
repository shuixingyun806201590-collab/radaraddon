package com.yourname.radaraddon.turret;

import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.junit.Test;

import static org.junit.Assert.*;

public class TurretRingSpecTest {
    @Test public void footprintsAndVerticalPlayerClearance() {
        BlockPos origin = new BlockPos(-11, 64, 29);
        for (int n : TurretRingSpec.SIZES) for (Direction d : Direction.Plane.HORIZONTAL) {
            var cells = TurretRingSpec.footprint(origin, n, d);
            assertEquals(n*n, new HashSet<>(cells).size());
            assertTrue(cells.contains(origin));
            var pivot = TurretRingSpec.pivotCenter(origin, n, d);
            assertEquals(pivot.x, cells.stream().mapToInt(BlockPos::getX).average().orElseThrow()+.5, 0);
            assertEquals(pivot.z, cells.stream().mapToInt(BlockPos::getZ).average().orElseThrow()+.5, 0);
            var player = new AABB(pivot.x-.301,62,pivot.z-.301,pivot.x+.301,67,pivot.z+.301);
            for (int layer = 0; layer < 3; layer++) {
                double max = 0;
                for (var cell : cells) {
                    int x = cell.getX()-origin.getX(), z = cell.getZ()-origin.getZ();
                    var shape = layer == 2 ? TurretRingSpec.cellRotorCollisionShape(n,d,x,z)
                            : TurretRingSpec.cellCollisionShape(n,layer == 0,d,x,z);
                    for (AABB box : shape.toAabbs()) {
                        assertFalse(box.move(cell).intersects(player));
                        max = Math.max(max,box.maxY);
                    }
                    if (layer < 2 && (x == cells.get(0).getX()-origin.getX() || z == cells.get(0).getZ()-origin.getZ()))
                        assertFalse(shape.isEmpty());
                }
                assertEquals(layer == 0 ? .5 : 1, max, 0);
            }
        }
    }
}
