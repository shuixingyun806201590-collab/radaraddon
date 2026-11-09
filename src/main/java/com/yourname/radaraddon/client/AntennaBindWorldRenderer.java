package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.radar.AntennaIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 仅当前打开 ANT/雷达 GUI 的操作者能看到控制台-碟磷光线（≤96m）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AntennaBindWorldRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("ant_bind", 2048);

    private AntennaBindWorldRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        Player player = mc.player;
        if (level == null || player == null) return;
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse() && mc.screen != null) return;
        BlockPos open = AntennaBindClient.openConsole();
        if (open == null) return;
        BlockPos dish = AntennaIndex.boundOf(level, open);
        if (dish == null) {
            var ant = AntennaIndex.findForConsole(level, open);
            if (ant != null) dish = ant.getBlockPos();
        }
        if (dish == null) return;
        Vec3 con = AntennaIndex.worldPos(level, open);
        Vec3 d = AntennaIndex.worldPos(level, dish);
        if (con.distanceToSqr(d) > AntennaIndex.WORLD_RANGE * AntennaIndex.WORLD_RANGE) return;

        RadarAntennaBlockEntity ant = AntennaIndex.get(level, dish);
        float r = ant != null && ant.isExclusive() ? 0.91f : 0.24f;
        float g = ant != null && ant.isExclusive() ? 0.66f : 1.0f;
        float b = ant != null && ant.isExclusive() ? 0.19f : 0.42f;

        if (!MESH.tryEnter()) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(2.0f);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            line(buf, pose, con.x, con.y + 0.6, con.z, d.x, d.y + 0.9, d.z, r, g, b, 0.72f);
            MESH.drawIfBuilding();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                RenderSystem.lineWidth(1.0f);
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            } catch (Throwable ignored) {
            }
            MESH.exit();
        }
    }

    private static void line(BufferBuilder buf, PoseStack pose,
                             double x0, double y0, double z0,
                             double x1, double y1, double z1,
                             float r, float g, float b, float a) {
        var mat = pose.last().pose();
        buf.vertex(mat, (float) x0, (float) y0, (float) z0).color(r, g, b, a).endVertex();
        buf.vertex(mat, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
    }
}
