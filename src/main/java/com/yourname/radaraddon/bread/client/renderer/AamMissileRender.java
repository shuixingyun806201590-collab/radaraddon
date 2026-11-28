package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.client.MunitionSmoothing;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 空空弹模型朝向：与面包原版一致（Y-90 + Z(90+pitch)）。
 * 冷发射期间优先用出膛轴，避免 AbstractArrow 按「舰速主导的总速度」改朝向造成反转/抖动。
 */
public final class AamMissileRender {
    private AamMissileRender() {}

    /** RLV-4: nose sinks this much a tick while unpowered, up to {@link #FREEFALL_SINK_MAX} deg. */
    static final float FREEFALL_SINK_DEG = 0.5f;
    static final float FREEFALL_SINK_MAX = 5.0f;
    /** RLV-4: after the motor lights the model turns from the rack attitude to the flight path over this many ticks. */
    static final float IGNITE_BLEND_TICKS = 6.0f;

    static void applyFlightPose(PoseStack poseStack, Entity entity, float partialTicks) {
        poseStack.mulPose(Axis.YP.rotationDegrees(MunitionSmoothing.yaw(entity, partialTicks) - 90));
        poseStack.mulPose(Axis.ZP.rotationDegrees(90 + MunitionSmoothing.pitch(entity, partialTicks)));
    }

    public static void applyPose(PoseStack poseStack, Entity entity, float partialTicks) {
        float yRot;
        float xRot;
        Vec3 launch = launchDirIfPresent(entity);
        boolean dropTagged = launch != null && com.yourname.radaraddon.AamDropSafe.isDropTagged(entity);
        boolean lockLaunch = dropTagged && com.yourname.radaraddon.AamDropSafe.inFreefall(entity);
        float flightYaw = MunitionSmoothing.yaw(entity, partialTicks);
        float flightPitch = MunitionSmoothing.pitch(entity, partialTicks);
        if (lockLaunch) {
            double horiz = Math.sqrt(launch.x * launch.x + launch.z * launch.z);
            yRot = (float) (Math.toDegrees(Math.atan2(launch.x, launch.z)));
            xRot = (float) (Math.toDegrees(Math.atan2(launch.y, horiz))) - sink(entity.tickCount + partialTicks);
        } else if (dropTagged && entity.level().isClientSide()
                && com.yourname.radaraddon.AamDropSafe.clientLitTick(entity) >= 0) {
            // RLV-4: no one-frame snap at ignition: blend the rack attitude (with its sunk nose) into the flight path.
            int lit = com.yourname.radaraddon.AamDropSafe.clientLitTick(entity);
            float k = Mth.clamp((entity.tickCount + partialTicks - lit) / IGNITE_BLEND_TICKS, 0f, 1f);
            k = k * k * (3f - 2f * k);
            double horiz = Math.sqrt(launch.x * launch.x + launch.z * launch.z);
            float ly = (float) (Math.toDegrees(Math.atan2(launch.x, launch.z)));
            float lx = (float) (Math.toDegrees(Math.atan2(launch.y, horiz))) - sink(lit);
            yRot = ly + Mth.wrapDegrees(flightYaw - ly) * k;
            xRot = lx + (flightPitch - lx) * k;
        } else if (entity.tickCount < 3) {
            yRot = entity.getYRot();
            xRot = entity.getXRot();
        } else {
            yRot = flightYaw;
            xRot = flightPitch;
        }
        // RLV-5: a cold-ejected round is drawn in its aircraft's drawn frame until the motor lights.
        var glued = com.yourname.radaraddon.client.RackReleaseVisualClient.apply(poseStack, entity, partialTicks, yRot, xRot);
        if (glued != null) {
            yRot = glued.yRot();
            xRot = glued.xRot();
        }
        poseStack.mulPose(Axis.YP.rotationDegrees(yRot - 90f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(90f + xRot));
    }

    static float sink(float ticks) {
        return Math.min(FREEFALL_SINK_MAX, Math.max(0f, ticks) * FREEFALL_SINK_DEG);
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
