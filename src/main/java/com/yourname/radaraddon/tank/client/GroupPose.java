package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public final class GroupPose {
    private GroupPose() {}
    public static void apply(PoseStack pose, BlockEntity block) {
        var pos = block.getBlockPos();
        var ring = TurretFrames.ringAt(block.getLevel(),pos);
        if (ring == null) return;
        var group = ring.groupAt(pos);
        if (group == null) return;
        Vec3 pivot = Vec3.atCenterOf(ring.getBlockPos().above().subtract(pos)).add(group.pivot);
        pose.translate(pivot.x,pivot.y,pivot.z);
        pose.mulPose(new Quaternionf().rotationAxis((float)Math.toRadians(group.angle),
                -group.facing.getStepZ(),0,group.facing.getStepX()));
        pose.translate(-pivot.x,-pivot.y,-pivot.z);
    }
}
