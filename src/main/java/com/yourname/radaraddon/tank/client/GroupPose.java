package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public final class GroupPose {
    private GroupPose() {}
    public static void apply(PoseStack pose, double[] turn) {
        pose.translate(turn[0],turn[1]+turn[4],turn[2]);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float)-turn[3]));
        pose.translate(-turn[0],-turn[1],-turn[2]);
        if(turn[8]==0) return;
        pose.translate(turn[5],turn[6],turn[7]);
        pose.mulPose(new Quaternionf().rotationAxis((float)Math.toRadians(turn[8]),(float)turn[9],0,(float)turn[10]));
        pose.translate(-turn[5],-turn[6],-turn[7]);
    }
}
