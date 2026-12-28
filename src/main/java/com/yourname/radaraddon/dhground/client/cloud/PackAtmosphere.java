package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.StormFlash;
import com.yourname.radaraddon.weather.StormFlashField;
import com.yourname.radaraddon.weather.WeatherSample;
import com.yourname.radaraddon.weather.client.WeatherClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40C;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Camera-only overlay on the final world colour. Neither Iris's gbuffer nor its
 * rain pass is an input. DhGroundMeshAfterPack owns the GL scope and depth copies.
 */
public final class PackAtmosphere {
    private static final Matrix4f CLIP = new Matrix4f(), INV = new Matrix4f(), BASIS = new Matrix4f();
    private static final int[] SAMPLERS = new int[3];
    private static final StormFlash[] EVENTS = new StormFlash[StormFlashField.LIMIT];
    private static final WeatherSample SAMPLE = new WeatherSample();
    private static final String[] ORIGIN = new String[EVENTS.length], SHAPE = new String[EVENTS.length];
    private static CloudProgram clouds, forks;
    private static int vao, nearest, count, cellX, cellZ;
    private static long lastTick = Long.MIN_VALUE;
    private static ClientLevel world;
    private static boolean failed;
    private static long draws, flashes;

    static {
        for (int i = 0; i < EVENTS.length; i++) {
            EVENTS[i] = new StormFlash();
            ORIGIN[i] = "StormOrigin[" + i + "]";
            SHAPE[i] = "StormShape[" + i + "]";
        }
    }
    private PackAtmosphere() {}

    public static boolean enabled() {
        Minecraft mc = Minecraft.getInstance();
        return !failed && DhGroundConfig.meshPackAtmosphere() && mc.level != null
                && mc.level.dimension() == Level.OVERWORLD && mc.screen == null && mc.getOverlay() == null
                && !ParticleWaterDepth.skipFrame() && mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.NONE
                && GL.getCapabilities().OpenGL33;
    }

    public static void draw(RenderTarget main, Matrix4f view, Matrix4f projection, int scene, int dh,
                            float dhNear, float dhFar, int mesh, float meshNear, float meshFar, float outer) {
        if (!enabled() || scene <= 0 || main.frameBufferId <= 0 || main.width <= 0 || main.height <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        boolean showClouds = DhGroundConfig.meshClouds();
        if (!Double.isFinite(eye.x) || !Double.isFinite(eye.y) || !Double.isFinite(eye.z)
                || (!showClouds && eye.y - level.getSeaLevel() < 1200)) return;
        float n = projection.m32() / (projection.m22() - 1f), f = projection.m32() / (projection.m22() + 1f);
        if (!(n > 0 && f > n && Float.isFinite(f)
                && Math.abs(projection.m00()) > 1e-5f && Math.abs(projection.m11()) > 1e-5f)) return;
        CLIP.set(projection).mul(view);
        float det = CLIP.determinant();
        if (!Float.isFinite(det) || Math.abs(det) < 1e-12f || !INV.set(CLIP).invert().isFinite()) return;
        long tick = level.getGameTime();
        float partial = mc.getFrameTime();
        float rain = level.getRainLevel(partial), sun = (float)Math.cos(2 * Math.PI * level.getTimeOfDay(partial));
        if (!Float.isFinite(sun) || !Float.isFinite(rain) || !Float.isFinite(partial)) return;
        int saved = 0;
        try {
            if (clouds == null) {
                clouds = new CloudProgram("pack_atmosphere.frag");
                forks = new CloudProgram("lightning.vert", "pack_lightning.frag");
                vao = glGenVertexArrays();
                nearest = glGenSamplers();
                glSamplerParameteri(nearest, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glSamplerParameteri(nearest, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glSamplerParameteri(nearest, GL_TEXTURE_COMPARE_MODE, GL_NONE);
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            if (glGetInteger(GL_DRAW_BUFFER0) != GL_COLOR_ATTACHMENT0 || glGetInteger(GL_DRAW_BUFFER1) != GL_NONE) return;
            glViewport(0, 0, main.width, main.height);
            glBindVertexArray(vao);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_CULL_FACE);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glColorMaski(0, true, true, true, false);
            glEnablei(GL_BLEND, 0);
            if (GL.getCapabilities().OpenGL40) {
                GL40C.glBlendEquationSeparatei(0, GL_FUNC_ADD, GL_FUNC_ADD);
                GL40C.glBlendFuncSeparatei(0, GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            } else {
                glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
                glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            }
            // A pack may leave a comparison sampler on any texture unit.
            // Override it with a private depth reader; restore every borrowed binding.
            for (int i = 0; i < SAMPLERS.length; i++) {
                SAMPLERS[i] = glGetIntegeri(GL_SAMPLER_BINDING, i);
                saved++;
                glBindSampler(i, nearest);
                glActiveTexture(GL_TEXTURE0 + i);
                int depth = i == 1 ? dh : i == 2 ? mesh : scene;
                glBindTexture(GL_TEXTURE_2D, depth > 0 ? depth : scene);
            }
            prepareEvents(level, tick, eye, showClouds);
            double time = (tick + (double)partial) / 20.0;
            double wx = eye.x + 6 * time, wz = eye.z + 3.6 * time;
            clouds.use();
            int visible = bind(clouds, eye, tick, partial, n, f, dh > 0, dhNear, dhFar, mesh > 0, meshNear, meshFar);
            clouds.matrix("InvClip", INV);
            clouds.pair("InvScale", 1f / projection.m00(), 1f / projection.m11());
            // A single 192 km wrap jumps at zero for octaves that do not divide it.
            clouds.quartet("Wind", phase(wx, 3000), phase(wz, 3000), phase(wx, 1300), phase(wz, 1300));
            clouds.quartet("DetailWind", phase(wx, 420), phase(wz, 420), phase(wx, 187.5), phase(wz, 187.5));
            clouds.scalar("CurtainPhase", (float)((time % 3000.0) * (2.0 * Math.PI / 3000.0)));
            clouds.quartet("Climate", (float)(eye.y - level.getSeaLevel()), sun, rain, DhGroundConfig.meshCloudY());
            clouds.pair("Layers", showClouds ? 1f : 0f, outer);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            draws++;
            if (visible > 0 && BASIS.set(view).invert().isFinite()) {
                forks.use();
                bind(forks, eye, tick, partial, n, f, dh > 0, dhNear, dhFar, mesh > 0, meshNear, meshFar);
                forks.matrix("ViewProjection", CLIP);
                forks.matrix("InverseView", BASIS);
                forks.pair("Viewport", main.width, main.height);
                glDrawArraysInstanced(GL_TRIANGLES, 0, 6, 24 * visible);
                flashes++;
            }
        } catch (Exception failure) {
            failed = true;
            LogUtils.getLogger().warn("[FarMesh] Pack sky overlay unavailable; preserving pack output", failure);
        } finally {
            while (saved > 0) { --saved; glBindSampler(saved, SAMPLERS[saved]); }
        }
    }

    // far_cloud.fsh uses a periodic 64-cell field for each noise frequency.
    private static float phase(double x, double scale) { return (float)((x / scale) % 64); }

    private static void prepareEvents(ClientLevel level, long tick, Vec3 eye, boolean show) {
        if (!show || !WeatherClientState.ready() || !RegionalWeatherAccess.enabled(level)) {
            count = 0;
            world = null;
            return;
        }
        int x = (int)Math.floor(eye.x / StormFlashField.CELL), z = (int)Math.floor(eye.z / StormFlashField.CELL);
        if (world == level && lastTick == tick && cellX == x && cellZ == z) return;
        world = level;
        lastTick = tick;
        cellX = x;
        cellZ = z;
        count = StormFlashField.fill(tick, eye.x, eye.z, EVENTS, SAMPLE);
    }

    private static int bind(CloudProgram p, Vec3 eye, long tick, float partial, float n, float f,
                            boolean dh, float dn, float df, boolean mesh, float mn, float mf) {
        p.integer("Scene", 0);
        p.integer("Distant", 1);
        p.integer("Terrain", 2);
        p.intPair("DepthSources", dh ? 1 : 0, mesh ? 1 : 0);
        p.quartet("Planes", n, f, dn, df);
        p.pair("TerrainPlanes", mn, mf);
        p.scalar("CameraHeight", (float)eye.y);
        int visible = 0;
        for (int i = 0; i < count; i++) {
            StormFlash e = EVENTS[i];
            float strength = e.intensity(tick, partial);
            if (!(strength >= .001f && Float.isFinite(strength))) continue;
            p.quartet(ORIGIN[visible], (float)(e.x-eye.x), (float)e.y, (float)(e.z-eye.z), strength);
            p.pair(SHAPE[visible], e.span, e.seed);
            visible++;
        }
        p.integer("StormCount", visible);
        return visible;
    }

    public static void release() {
        if (clouds != null) clouds.close();
        if (forks != null) forks.close();
        if (nearest != 0) glDeleteSamplers(nearest);
        if (vao != 0) glDeleteVertexArrays(vao);
        clouds = forks = null;
        vao = nearest = count = 0;
        world = null;
        failed = false;
    }
}
