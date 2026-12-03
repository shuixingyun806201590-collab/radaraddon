package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.particle.ParticleRenderType;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.ArrayList;

/** Reuse the native particle's current sprite and billboard after terrain depth is ready. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class FarTerrainSpriteDraw {
    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("terrainExplosion", 32768);
    private static final ArrayList<TerrainSpriteParticle> OPAQUE = new ArrayList<>(), TRANSLUCENT = new ArrayList<>();
    private static long frame;
    private FarTerrainSpriteDraw() {}

    public static long frame() { return frame; }
    public static void add(TerrainSpriteParticle p) {
        var mc=Minecraft.getInstance();
        double range=FarParticleCull.trueRange(p,mc.gameRenderer.getMainCamera().getPosition());
        com.yourname.radaraddon.dhground.client.cloud.CloudPrefixVolume.request(range+Math.abs(p.getQuadSize(mc.getFrameTime()))*1.5+64);
        (p.getRenderType() == ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT ? TRANSLUCENT : OPAQUE).add(p);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void stage(RenderLevelStageEvent e) {
        var stage = e.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_SKY && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (com.yourname.radaraddon.client.ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            OPAQUE.clear(); TRANSLUCENT.clear();
            frame++;
            return;
        }
        if (com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()) return;
        drawAfterClouds(e);
    }
    public static void drawAfterClouds(RenderLevelStageEvent e) {
        if ((OPAQUE.isEmpty() && TRANSLUCENT.isEmpty()) || !MESH.tryEnter()) return;
        if (!FarEffectView.begin(e)) { MESH.exit(); return; }
        var oldShader = RenderSystem.getShader();
        int atlas = RenderSystem.getShaderTexture(0), depth = RenderSystem.getShaderTexture(1), light = RenderSystem.getShaderTexture(2);
        boolean oldMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean oldBlend = GL11.glIsEnabled(GL11.GL_BLEND), oldCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean oldDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int oldFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        int srcRgb=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false); RenderSystem.disableBlend(); RenderSystem.disableCull();
            boolean masked = FarFxDepth.available() || (com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active() && FarFxDepth.particleReady());
            Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            draw(OPAQUE, false, masked, e);
            draw(TRANSLUCENT, true, masked, e);
        } finally {
            MESH.discardQuiet(); MESH.exit(); OPAQUE.clear(); TRANSLUCENT.clear();
            FarEffectView.end();
            RenderSystem.setShaderTexture(0,atlas); RenderSystem.setShaderTexture(1,depth); RenderSystem.setShaderTexture(2,light);
            RenderSystem.setShader(()->oldShader); RenderSystem.depthMask(oldMask); RenderSystem.depthFunc(oldFunc);
            GlStateManager._blendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
            if (oldBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (oldCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (oldDepth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        }
    }
    private static void draw(ArrayList<TerrainSpriteParticle> batch, boolean translucent, boolean masked, RenderLevelStageEvent e) {
        if (batch.isEmpty()) return;
        if (translucent) { RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); }
        else RenderSystem.disableBlend();
        if (masked) FarFxDepth.particleShader(translucent);
        else RenderSystem.setShader(GameRenderer::getParticleShader);
        var buffer = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        for (int i = 0; i < batch.size(); i++) {
            var particle = batch.get(i);
            if (particle.isAlive()) particle.renderForTerrain(buffer, e.getCamera(), e.getPartialTick(), masked);
        }
        MESH.drawIfBuilding();
    }

}
