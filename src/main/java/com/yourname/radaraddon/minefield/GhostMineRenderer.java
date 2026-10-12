package com.yourname.radaraddon.minefield;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.network.GhostMineSyncPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * 幽灵雷只画面包地雷方块模型，不往世界里放方块。
 * 自有世界 buffer，不碰全局 Tesselator / FAR_MESH。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class GhostMineRenderer {
    private static final List<GhostMine> VISIBLE = new ArrayList<>();
    private static final double VIEW = 96.0;

    private GhostMineRenderer() {}

    public static void apply(GhostMineSyncPacket pkt) {
        VISIBLE.clear();
        if (pkt == null || pkt.mines == null) {
            return;
        }
        VISIBLE.addAll(pkt.mines);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        VISIBLE.clear();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        if (VISIBLE.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int drawn = 0;
        for (int i = 0; i < VISIBLE.size() && drawn < GhostMineSyncPacket.MAX; i++) {
            GhostMine m = VISIBLE.get(i);
            if (m == null) {
                continue;
            }
            double dx = m.x - cam.x;
            double dy = m.y - cam.y;
            double dz = m.z - cam.z;
            if (dx * dx + dy * dy + dz * dz > VIEW * VIEW) {
                continue;
            }
            BlockState st = m.kind.plantState();
            if (st.hasProperty(BreadMineBlock.ARMED)) {
                st = st.setValue(BreadMineBlock.ARMED, true);
            }
            if (st.isAir()) {
                continue;
            }
            int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(
                    level, BlockPos.containing(m.x, m.y, m.z));
            pose.pushPose();
            pose.translate(dx, dy, dz);
            pose.translate(-0.5, 0.0, -0.5);
            pose.translate(0.5, 0.0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(m.yaw));
            pose.translate(-0.5, 0.0, -0.5);
            try {
                mc.getBlockRenderer().renderSingleBlock(
                        st, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            } catch (Throwable ignored) {
            }
            pose.popPose();
            drawn++;
        }
        buffers.endBatch();
    }
}
