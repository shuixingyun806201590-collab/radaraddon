package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.cannon.BellyTurretCannonBlockEntity;

/** The yaw ring carries the belt, the cradle pitches and only the barrel recoils. */
final class BellyTurretRenderer {
    static void draw(BellyTurretCannonBlockEntity gun, CannonWorldMesh mesh, float partial,
                     PoseStack stack, int light) {
        stack.translate(.5,12.5/16,.5);
        stack.mulPose(Axis.YN.rotationDegrees(gun.yawDegrees(partial)));
        stack.translate(-.5,-12.5/16,-.5);
        mesh.draw(1,stack,light);
        stack.pushPose();
        stack.translate(.5,5.2/16,8.2/16);
        stack.mulPose(Axis.XN.rotationDegrees(gun.pitchDegrees(partial)));
        stack.translate(-.5,-5.2/16,-8.2/16);
        mesh.draw(2,stack,light);
        stack.translate(0,0,gun.recoil(partial)/16);
        mesh.draw(3,stack,light);
        stack.popPose();
    }
}
