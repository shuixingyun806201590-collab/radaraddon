package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.firecontrol.BombReleaseOwnState;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 精确制导：地面半透明标记、投放/射程虚线圈、弹药轨迹。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AirbornePgWorldRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("pg_world", 16384);

    private AirbornePgWorldRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (!hudCrewCanSee()) return;
        boolean gps = CrewBusClient.fresh() && CrewBusClient.hasGps
                && CrewBusClient.gps != null && CrewBusClient.gps.lengthSqr() > 1;
        if (!gps && !AirborneMissionClient.anyMarkers()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!MESH.tryEnter()) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
        pose.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = pose.last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Vec3 own = mc.player.position();
        if (gps) {
            markerQuad(buf, mat, CrewBusClient.gps, 1.6, 1f, 0.85f, 0.25f, 0.38f);
        }
        for (AirbornePgMission m : AirborneMissionClient.missions) {
            for (AirbornePgMission.Leg l : m.legs) {
                if (l.aim == null || l.aim.lengthSqr() < 1) continue;
                if (own.distanceToSqr(l.aim) > 4500 * 4500) continue;
                float a = l.state == AirbornePgMission.LEG_HIT ? 0.18f : 0.38f;
                markerQuad(buf, mat, l.aim, 1.6, 1f, 1f, 1f, a);
            }
        }
        MESH.drawIfBuilding();

        RenderSystem.lineWidth(2.2f);
        buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
        BombReleaseOwnState ownSt = BombReleaseSolver.captureOwn(
                ship, own, mc.player.getDeltaMovement(), mc.player.getYRot());
        if (gps) {
            float ring = BombReleaseSolver.maxReleaseRange(ownSt, CrewBusClient.gps);
            if (ring < 8f) ring = BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
            boolean in = BombReleaseSolver.inReleaseRing(ownSt, CrewBusClient.gps, ring);
            dashCircle(buf, mat, CrewBusClient.gps, ring, 1f, 1f, 1f, in ? 0.85f : 0.45f);
        }
        for (AirbornePgMission m : AirborneMissionClient.missions) {
            boolean live = m.status == AirbornePgMission.ACTIVE || m.status == AirbornePgMission.PAUSED
                    || m.status == AirbornePgMission.EDIT;
            if (!live) continue;
            for (AirbornePgMission.Leg l : m.legs) {
                if (l.aim == null || l.aim.lengthSqr() < 1) continue;
                if (own.distanceToSqr(l.aim) > 4500 * 4500) continue;
                float ring = l.ringR > 8f ? l.ringR : AirborneMissionClient.maxRange;
                if (ring < 8f) ring = BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
                dashCircle(buf, mat, l.aim, ring, 1f, 1f, 1f, l.inRing ? 0.85f : 0.45f);
                Vec3 from;
                if (l.state == AirbornePgMission.LEG_AIR && l.munPos != null && l.munPos.lengthSqr() > 1) {
                    from = l.munPos;
                } else if (l.state == AirbornePgMission.LEG_PLAN) {
                    from = own;
                } else {
                    continue;
                }
                arc(buf, mat, from, l.aim, 1f, 0.95f, 0.55f, 0.7f);
            }
        }
        MESH.drawIfBuilding();

        RenderSystem.lineWidth(1.0f);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                pose.popPose();
            } catch (Throwable ignored) {
            }
            MESH.exit();
        }
    }

    /** 仅本机已开 HUD 的机组能看见世界投弹圈，避免 TRACKING_CHUNK 泄漏给附近路人。 */
    private static boolean hudCrewCanSee() {
        BlockPos hudFcr = HeadTrackRenderer.activeFcrPos;
        BlockPos hudRadar = HeadTrackRenderer.activeRadarPos;
        if (hudFcr == null && hudRadar == null) return false;
        BlockPos missionFcr = AirborneMissionClient.fcrPos;
        if (hudFcr != null) {
            if (missionFcr != null && hudFcr.equals(missionFcr)) return true;
            if (CrewBusClient.fresh() && CrewBusClient.hasGps && hudFcr.equals(CrewBusClient.fcrPos)) return true;
        }
        if (hudRadar != null && CrewBusClient.fresh() && CrewBusClient.radarPos != null
                && hudRadar.equals(CrewBusClient.radarPos)) {
            return missionFcr == null || CrewBusClient.fcrPos == null || missionFcr.equals(CrewBusClient.fcrPos);
        }
        return false;
    }

    private static void markerQuad(BufferBuilder buf, Matrix4f mat, Vec3 p, double s,
                                   float r, float g, float b, float a) {
        double y = p.y + 0.08;
        buf.vertex(mat, (float) (p.x - s), (float) y, (float) (p.z - s)).color(r, g, b, a).endVertex();
        buf.vertex(mat, (float) (p.x - s), (float) y, (float) (p.z + s)).color(r, g, b, a).endVertex();
        buf.vertex(mat, (float) (p.x + s), (float) y, (float) (p.z + s)).color(r, g, b, a).endVertex();
        buf.vertex(mat, (float) (p.x + s), (float) y, (float) (p.z - s)).color(r, g, b, a).endVertex();
    }

    private static void dashCircle(BufferBuilder buf, Matrix4f mat, Vec3 c, float radius,
                                   float r, float g, float b, float a) {
        int segs = 64;
        double y = c.y + 0.12;
        for (int i = 0; i < segs; i += 2) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            buf.vertex(mat, (float) (c.x + Math.cos(a0) * radius), (float) y, (float) (c.z + Math.sin(a0) * radius))
                    .color(r, g, b, a).endVertex();
            buf.vertex(mat, (float) (c.x + Math.cos(a1) * radius), (float) y, (float) (c.z + Math.sin(a1) * radius))
                    .color(r, g, b, a).endVertex();
        }
    }

    private static void arc(BufferBuilder buf, Matrix4f mat, Vec3 from, Vec3 to,
                            float r, float g, float b, float a) {
        int n = 10;
        double peak = Math.max(8.0, Math.hypot(to.x - from.x, to.z - from.z) * 0.12);
        double midY = Math.max(from.y, to.y) + peak;
        double px = from.x, py = from.y, pz = from.z;
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n;
            double omt = 1.0 - t;
            double x = omt * omt * from.x + 2 * omt * t * ((from.x + to.x) * 0.5) + t * t * to.x;
            double y = omt * omt * from.y + 2 * omt * t * midY + t * t * to.y;
            double z = omt * omt * from.z + 2 * omt * t * ((from.z + to.z) * 0.5) + t * t * to.z;
            buf.vertex(mat, (float) px, (float) py, (float) pz).color(r, g, b, a).endVertex();
            buf.vertex(mat, (float) x, (float) y, (float) z).color(r, g, b, a).endVertex();
            px = x;
            py = y;
            pz = z;
        }
    }
}
