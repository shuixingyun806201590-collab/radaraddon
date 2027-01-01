package com.yourname.radaraddon.client;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrackRigidLeafTest {
    private final TrackRigidLeaf leaf = new TrackRigidLeaf();
    private final Matrix4f pose = new Matrix4f(), view = new Matrix4f(), projection = new Matrix4f();
    private final Matrix3f normal = new Matrix3f();

    private boolean stable() {
        return leaf.stable(pose,normal,view,projection);
    }

    @Test public void changingPoseOrCameraBypassesMatrixAndVertexWrites() {
        int samples = 0;
        for (int i=0;i<120;i++) {
            if (i<60) pose.translation(i,0,0);
            else view.rotationY(i*.01f);
            leaf.visible=0;
            assertFalse(stable());
            if (leaf.visible<0) samples++;
        }
        assertTrue(samples>0 && samples<=20);
        assertNull(leaf.data);
    }

    @Test public void repeatedPassesDuringMovementDoNotFillTheCache() {
        for (int frame=0;frame<40;frame++) {
            view.rotationZ(frame*.02f);
            for (int pass=0;pass<3;pass++) assertFalse(stable());
        }
        for (int i=0;i<8;i++) stable();
        assertTrue(stable());
        leaf.visible=48;
        assertTrue(stable());
        assertEquals(48,leaf.visible);
    }

    @Test public void anyTransformChangePreventsStaleReplay() {
        for (int field=0;field<4;field++) {
            for (int pass=0;pass<4;pass++) stable();
            assertTrue(stable());
            leaf.visible=48;
            switch (field) {
                case 0 -> pose.translate(1e-6f,0,0);
                case 1 -> normal.rotateX(1e-5f);
                case 2 -> view.rotateY(1e-5f);
                case 3 -> projection.m00(1.001f);
            }
            assertFalse(stable());
            assertEquals(-1,leaf.visible);
        }
    }
}
