package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** The particle-stage camera for drawing world-space effects after the terrain composite. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class FarEffectView {
    private static final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private static final Matrix4f previousProjection = new Matrix4f();
    private static VertexSorting previousSorting;
    private static Camera camera;
    private static ClientLevel world;

    private FarEffectView() {}

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            camera = null;
            world = null;
        }
    }

    @SubscribeEvent public static void capture(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        // Forge 47.3.32 passes the projection-building PoseStack to AFTER_LEVEL.
        // Capture the same camera transform vanilla used for particles, including camera roll.
        view.set(RenderSystem.getModelViewMatrix()).mul(event.getPoseStack().last().pose());
        projection.set(event.getProjectionMatrix());
        camera = event.getCamera();
        world = Minecraft.getInstance().level;
    }

    static boolean begin(RenderLevelStageEvent event) {
        if (camera == null || camera != event.getCamera() || world != Minecraft.getInstance().level
                || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return false;
        previousProjection.set(RenderSystem.getProjectionMatrix());
        previousSorting = RenderSystem.getVertexSorting();
        var stack = RenderSystem.getModelViewStack();
        stack.pushPose();
        stack.setIdentity();
        stack.mulPoseMatrix(view);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection, previousSorting);
        return true;
    }

    static void end() {
        RenderSystem.getModelViewStack().popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
    }
}
