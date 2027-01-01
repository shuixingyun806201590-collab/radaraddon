package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL20;
import static org.lwjgl.opengl.GL11.*;

/** One cable pass irrespective of the terrain owner, including native terrain and unloaded columns. */
@Mod.EventBusSubscriber(value=Dist.CLIENT, modid="radaraddon")
public final class DhGroundStays {
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static final DhGroundGlState STATE = new DhGroundGlState();
    private static final DhGroundPackChannels CHANNELS = new DhGroundPackChannels();
    private static ShaderInstance shader;
    private static DhGroundObjectQuadGpu page;
    private static TrunkBridgeSpan[] catalogue;
    private static int cx, cz, instances;
    private static Camera camera;
    private static float[] haze;
    private static float curve, from;
    private static Integer meshId, dhId;
    /** Submitted instances, before frustum and depth rejection. */
    public static int drawnStays;

    private DhGroundStays() {}

    static void install(ShaderInstance instance) {
        release();
        shader = instance;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { release(); }

    private static void release() {
        if (page != null) page.close();
        page = null;
        catalogue = null;
        camera = null;
        drawnStays = 0;
    }

    static void environment(float[] colour, float bend, float start) {
        haze = colour;
        curve = bend;
        from = start;
    }

    static void prepare(RenderLevelStageEvent event) {
        if (shader == null || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        camera = null;
        drawnStays = 0;
        environment(null,0,0);
        var spans = DhGroundLandmarks.bridges();
        var pos = event.getCamera().getPosition();
        double x = pos.x-cx, z = pos.z-cz;
        if (spans != catalogue || x*x+z*z >= DhGroundStayBatch.REBUILD*DhGroundStayBatch.REBUILD) {
            release();
            catalogue = spans;
            cx = (int)Math.floor(pos.x);
            cz = (int)Math.floor(pos.z);
            var data = DhGroundStayBatch.build(spans,cx,cz);
            if (data != null) {
                int slot = GL20.glGetAttribLocation(shader.getId(),"Position");
                try {
                    page = new DhGroundObjectQuadGpu(data,slot,!GL.getCapabilities().OpenGL33);
                } catch (RuntimeException failure) {
                    // The checked upload can encounter a GL error left by the previous pass.
                    // Retry once using the basic array path, then wait for the next cell or reload.
                    try {
                        page = new DhGroundObjectQuadGpu(data,slot,true);
                    } catch (RuntimeException retry) {
                        retry.addSuppressed(failure);
                        RadarAddonMod.LOGGER.warn("[DhGround] Cable page upload failed",retry);
                        return;
                    }
                }
                instances = data.words().length/(4*DhGroundStayBatch.PER_TOWER)*DhGroundStayBatch.CABLES;
            }
        }
        if (page != null) FarFxDepth.request();
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void draw(RenderLevelStageEvent event) {
        if (page == null) return;
        var stage = event.getStage();
        boolean capture = stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES
                       || stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
        if (!capture && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        if (capture) {
            // The AFTER_LEVEL pose is a projection stack. Keep the actual world view, including roll.
            VIEW.set(RenderSystem.getModelViewMatrix()).mul(event.getPoseStack().last().pose());
            PROJECTION.set(event.getProjectionMatrix());
            camera = event.getCamera();
            return;
        }
        if (camera != event.getCamera() || catalogue != DhGroundLandmarks.bridges()) return;
        camera = null;
        boolean pack = ShaderPipelineCompat.packInUse();
        if (pack && !DhGroundGlState.worldColourTarget()) return;
        if (pack) CHANNELS.save();
        STATE.save();
        try {
            uniforms(event);
            shader.apply();
            // The scene's own depth rejects loaded blocks. Never write the translucent AA fringe.
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(false);
            glColorMask(true,true,true,false);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);
            page.draw();
            drawnStays = instances;
        } finally {
            shader.clear();
            if (STATE.blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            STATE.restore();
            STATE.syncCaches();
            if (pack) CHANNELS.restore();
        }
    }

    private static void uniforms(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        var target = mc.getMainRenderTarget();
        var pos = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        float[] light = DhGroundWaterLight.now(mc,partial);
        float[] fog = haze != null ? haze : RenderSystem.getShaderFogColor();
        shader.MODEL_VIEW_MATRIX.set(VIEW);
        shader.PROJECTION_MATRIX.set(PROJECTION);
        shader.safeGetUniform("StayOrigin").set((float)(cx-pos.x),(float)-pos.y,(float)(cz-pos.z));
        shader.safeGetUniform("StayCurve").set(curve,from);
        shader.safeGetUniform("StayLight").set(light[0],light[1],light[2]);
        shader.safeGetUniform("StayHaze").set(fog[0],fog[1],fog[2],mc.level.getRainLevel(partial));
        shader.safeGetUniform("FxViewport").set((float)target.viewWidth,(float)target.viewHeight);
        int mesh = FarFxDepth.texture(), dh = FarFxDepth.currentDh(partial);
        if (meshId == null || meshId != mesh) meshId = mesh;
        if (dhId == null || dhId != dh) dhId = dh;
        shader.setSampler("Sampler1",meshId);
        shader.setSampler("DhDepth",dhId);
        shader.safeGetUniform("MeshPlanes").set(mesh == 0 ? 0f : FarFxDepth.nearPlane(),FarFxDepth.farPlane());
        shader.safeGetUniform("DhPlanes").set(dh == 0 ? 0f : FarFxDepth.dhNear(),FarFxDepth.dhFar());
    }
}
