package com.yourname.radaraddon.vehicle.wheel;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrackCrushServiceTest {
    private final Map<BlockPos, VoxelShape> hull = new HashMap<>();

    private boolean sheltered(double x, double y, double z) {
        return TrackCrushService.sheltered(hull::get, new Vec3(x, y, z), 0, .6, 1.8);
    }

    @Test public void ownDeckSupportsFeetAcrossSeamsAndSteps() {
        hull.put(new BlockPos(-1, 0, 0), Shapes.block());
        assertTrue(sheltered(-.5, 1, .5));
        assertTrue(sheltered(.12, 1.28, .5));
        assertFalse(sheltered(.4, 1, .5));
        assertFalse(sheltered(-.5, 1.52, .5));
        hull.put(new BlockPos(0, 0, 0), Shapes.box(0, 0, 0, .3, .5, 1));
        assertTrue(sheltered(.5, .5, .5));
        assertFalse(sheltered(.8, .5, .5));
    }

    @Test public void walkingInCabinIsSafeButAnExteriorFaceAloneIsNot() {
        hull.put(new BlockPos(-1, 2, 0), Shapes.block());
        assertFalse(sheltered(.5, 1, .5));
        hull.put(new BlockPos(0, 3, 0), Shapes.block());
        assertTrue(sheltered(.5, 1, .5));
        hull.clear();
        hull.put(new BlockPos(0, 2, -1), Shapes.block());
        hull.put(new BlockPos(0, 2, 2), Shapes.block());
        assertTrue(sheltered(.5, 1, .5));
        hull.put(new BlockPos(0, 2, 0), Shapes.block());
        assertFalse(sheltered(.5, 1, .5));
    }

    @Test public void groundTargetsInFrontBehindAndUnderTracksRemainExposed() {
        for (int z = -2; z <= 2; z++) {
            hull.put(new BlockPos(0, 0, z), Shapes.block());
            hull.put(new BlockPos(0, 2, z), Shapes.block());
            hull.put(new BlockPos(1, 1, z), Shapes.block());
        }
        for (double z : new double[]{-1.95, .5, 2.95}) {
            assertFalse(sheltered(.5, -.12, z));
            assertFalse(sheltered(.5, .2, z));
        }
        assertFalse(TrackCrushService.follows(Vec3.ZERO, new Vec3(.5, 0, 0)));
        assertTrue(TrackCrushService.damage(true, .5) > 0);
        assertTrue(TrackCrushService.damage(false, 1.2) > 0);
    }

    @Test public void pointVelocityUsesHorizontalMetresPerSecond() {
        var motion = new Vec3(.15, -.35, -.2);
        assertTrue(TrackCrushService.follows(motion, new Vec3(3.1, 1, -4)));
        assertFalse(TrackCrushService.follows(motion, new Vec3(3, 0, -3.5)));
        assertFalse(TrackCrushService.follows(motion, motion));
        assertFalse(TrackCrushService.follows(motion, null));
    }
}
