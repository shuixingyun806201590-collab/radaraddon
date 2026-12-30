package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.yourname.radaraddon.dhground.client.DhGroundGlState;
import com.yourname.radaraddon.dhground.client.DhGroundPackChannels;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/** The particle-stage camera for drawing world-space effects after the terrain composite. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class FarEffectView {
    private static final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private static final Matrix4f previousProjection = new Matrix4f();
    private static VertexSorting previousSorting;
    private static Camera camera;
    private static ClientLevel world;
    private static final DhGroundPackChannels channels = new DhGroundPackChannels();
    private static int packTexture;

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

    public static boolean begin(RenderLevelStageEvent event) {
        if (camera == null || camera != event.getCamera() || world != Minecraft.getInstance().level
                || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return false;
        if (!beginEffects()) return false;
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

    public static void end() {
        try {
            RenderSystem.getModelViewStack().popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
        } finally {
            endEffects();
        }
    }

    // Late sprite, trail and munition passes share the resolved colour target.
    // Never enter a pack G-buffer or GUI, and reject re-entry while restoring it.
    static boolean beginEffects() {
        if (packTexture != 0) return false;
        if (!ShaderPipelineCompat.packInUse()) return true;
        if (!DhGroundGlState.worldColourTarget()) return false;
        channels.save();
        packTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        return true;
    }

    // Call last: restoring the engine's non-indexed blend cache broadcasts to every slot.
    static void endEffects() {
        if (packTexture == 0) return;
        try {
            RenderSystem.activeTexture(packTexture);
            GL13.glActiveTexture(packTexture);
            channels.restore();
        } finally {
            packTexture = 0;
        }
    }
}
