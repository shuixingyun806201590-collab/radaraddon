package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 空空弹模型朝向：与面包原版一致（Y-90 + Z(90+pitch)）。
 * 冷发射期间优先用出膛轴，避免 AbstractArrow 按「舰速主导的总速度」改朝向造成反转/抖动。
 */
public final class AamMissileRender {
    private AamMissileRender() {}

    public static void applyPose(PoseStack poseStack, Entity entity, float partialTicks) {
        float yRot;
        float xRot;
        Vec3 launch = launchDirIfPresent(entity);
        boolean lockLaunch = launch != null && com.yourname.radaraddon.AamDropSafe.inFreefall(entity);
        if (lockLaunch) {
            double horiz = Math.sqrt(launch.x * launch.x + launch.z * launch.z);
            yRot = (float) (Math.toDegrees(Math.atan2(launch.x, launch.z)));
            xRot = (float) (Math.toDegrees(Math.atan2(launch.y, horiz)));
        } else if (entity.tickCount < 3) {
            yRot = entity.getYRot();
            xRot = entity.getXRot();
        } else {
            yRot = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
            xRot = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
        }
        poseStack.mulPose(Axis.YP.rotationDegrees(yRot - 90f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(90f + xRot));
    }

    private static Vec3 launchDirIfPresent(Entity entity) {
        var nbt = entity.getPersistentData();
        if (!nbt.contains(com.yourname.radaraddon.AamDropSafe.NBT_LAUNCH_DX)) return null;
        Vec3 d = new Vec3(
                nbt.getDouble(com.yourname.radaraddon.AamDropSafe.NBT_LAUNCH_DX),
                nbt.getDouble(com.yourname.radaraddon.AamDropSafe.NBT_LAUNCH_DY),
                nbt.getDouble(com.yourname.radaraddon.AamDropSafe.NBT_LAUNCH_DZ));
        return d.lengthSqr() > 1.0e-8 ? d.normalize() : null;
    }
}
