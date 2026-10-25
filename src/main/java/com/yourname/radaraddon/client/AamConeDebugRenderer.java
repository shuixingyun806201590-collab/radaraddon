package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.guidance.ArmSeeker;
import com.yourname.radaraddon.guidance.aam.AamConeDebugPacket;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.IrUncage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** 红色线框：空空 / 反辐射导引头半锥（调试显示；/aamcone 指令已在 10-25 清理中删除）。 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AamConeDebugRenderer {

    private static boolean enabled;

    private AamConeDebugRenderer() {}

    public static void onPacket(AamConeDebugPacket pkt) {
        enabled = pkt != null && pkt.enabled;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (!enabled || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        var buf = mc.renderBuffers().bufferSource().getBuffer(RenderType.lines());
        Matrix4f mat = pose.last().pose();

        for (Entity e : mc.level.entitiesForRendering()) {
            double range;
            double halfDeg;
            if (AntiRadiationHelper.isArmCapable(e)) {
                range = ArmSeeker.AUTO_RANGE;
                halfDeg = ArmSeeker.AUTO_HALF_CONE_DEG;
            } else {
                AamKind kind = AamKind.fromEntity(e);
                if (!kind.isAam()) continue;
                AamProfile prof = AamProfile.of(kind);
                range = prof.seekerRange();
                halfDeg = IrUncage.liveHalfCone(e, prof);
            }

            Vec3 pos = e.position();
            Vec3 fwd = seekForward(e);
            if (fwd == null) continue;
            // 锥长取射程的 1/4，但反辐射至少画 50 格便于肉眼看到
            double len = Math.min(80.0, Math.max(50.0, range * 0.25));
            if (!AntiRadiationHelper.isArmCapable(e)) {
                len = Math.min(40.0, range * 0.25);
            }
            double half = Math.toRadians(halfDeg);

            Vec3 tip = pos.add(fwd.scale(len));
            Vec3 up = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            Vec3 right = fwd.cross(up).normalize();
            Vec3 realUp = right.cross(fwd).normalize();
            double r = Math.tan(half) * len;

            int segs = 16;
            float a = 1f, cr = 1f, cg = 0.13f, cb = 0.13f;

            line(buf, mat, cam, pos, tip, cr, cg, cb, a);
            Vec3 prev = null;
            for (int i = 0; i <= segs; i++) {
                double ang = (Math.PI * 2.0 * i) / segs;
                Vec3 rim = tip.add(right.scale(Math.cos(ang) * r)).add(realUp.scale(Math.sin(ang) * r));
                line(buf, mat, cam, pos, rim, cr, cg, cb, a * 0.7f);
                if (prev != null) line(buf, mat, cam, prev, rim, cr, cg, cb, a);
                prev = rim;
            }
        }
        mc.renderBuffers().bufferSource().endBatch(RenderType.lines());
    }

    @Nullable
    private static Vec3 seekForward(Entity e) {
        var nbt = e.getPersistentData();
        if (nbt.contains(ArmSeeker.NBT_SEEK_DX)) {
            Vec3 d = new Vec3(
                    nbt.getDouble(ArmSeeker.NBT_SEEK_DX),
                    nbt.getDouble(ArmSeeker.NBT_SEEK_DY),
                    nbt.getDouble(ArmSeeker.NBT_SEEK_DZ));
            if (d.lengthSqr() > 1e-8) return d.normalize();
        }
        Vec3 vel = e.getDeltaMovement();
        if (vel.lengthSqr() > 1e-6) return vel.normalize();
        Vec3 look = e.getLookAngle();
        return look.lengthSqr() > 1e-8 ? look.normalize() : null;
    }

    private static void line(com.mojang.blaze3d.vertex.VertexConsumer buf, Matrix4f mat, Vec3 cam,
                             Vec3 a, Vec3 b, float r, float g, float bl, float alpha) {
        float ax = (float) (a.x - cam.x), ay = (float) (a.y - cam.y), az = (float) (a.z - cam.z);
        float bx = (float) (b.x - cam.x), by = (float) (b.y - cam.y), bz = (float) (b.z - cam.z);
        buf.vertex(mat, ax, ay, az).color(r, g, bl, alpha).normal(0, 1, 0).endVertex();
        buf.vertex(mat, bx, by, bz).color(r, g, bl, alpha).normal(0, 1, 0).endVertex();
    }
}
