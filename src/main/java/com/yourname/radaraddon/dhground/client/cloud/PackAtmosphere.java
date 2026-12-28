package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.StormFlash;
import com.yourname.radaraddon.weather.StormFlashField;
import com.yourname.radaraddon.weather.WeatherConfig;
import com.yourname.radaraddon.weather.WeatherMotion;
import com.yourname.radaraddon.weather.WeatherNoise;
import com.yourname.radaraddon.weather.WeatherSample;
import com.yourname.radaraddon.weather.client.WeatherClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40C;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Camera-only overlay on the final world colour. Neither Iris's gbuffer nor its
 * rain pass is an input. DhGroundMeshAfterPack owns the GL scope and depth copies.
 */
public final class PackAtmosphere {
    private static final Matrix4f CLIP = new Matrix4f(), INV = new Matrix4f(), BASIS = new Matrix4f();
    private static final int[] SAMPLERS = new int[5];
    private static final CloudPixelUnpack UNPACK = new CloudPixelUnpack();
    private static final StormFlash[] EVENTS = new StormFlash[StormFlashField.LIMIT];
    private static final WeatherSample SAMPLE = new WeatherSample();
    private static final String[] ORIGIN = new String[EVENTS.length], SHAPE = new String[EVENTS.length];
    private static CloudProgram clouds, forks, march;
    private static int shape, noise, volume, trace, traceWidth, traceHeight;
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
        int saved = 0, savedShape = -1, savedNoise = -1;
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
            // A pack may leave a comparison sampler on any texture unit.
            // Override it with a private depth reader; restore every borrowed binding.
            for (int i = 0; i < SAMPLERS.length; i++) {
                SAMPLERS[i] = glGetIntegeri(GL_SAMPLER_BINDING, i);
                saved++;
                glBindSampler(i, i >= 3 ? 0 : nearest);
                if (i == 4) continue; // only borrowing a 3D binding
                glActiveTexture(GL_TEXTURE0 + i);
                int depth = i == 1 ? dh : i == 2 ? mesh : scene;
                glBindTexture(GL_TEXTURE_2D, depth > 0 ? depth : scene);
            }
            prepareEvents(level, tick, eye, showClouds);
            double time = (tick + (double)partial) / 20.0;
            // Only the private cloud target receives the ray march. The final
            // pass checks the full resolution depths even at half-grid edges.
            boolean traceClouds = showClouds && outer < 1;
            // A dry eye is not a dry horizon. Match the server's regional weather switch.
            boolean rainField = traceClouds && WeatherClientState.ready()
                    && RegionalWeatherAccess.enabled(level) && WeatherConfig.precipitation();
            if (traceClouds) {
                glActiveTexture(GL_TEXTURE4);
                savedNoise = glGetInteger(GL_TEXTURE_BINDING_3D);
                bindNoise();
                glActiveTexture(GL_TEXTURE3);
                savedShape = glGetInteger(GL_TEXTURE_BINDING_3D); // unit 3
                prepareVolume(main);
                glColorMaski(0, true, true, true, true);
                glDisablei(GL_BLEND, 0);
                march.use();
                bind(march, eye, tick, partial, n, f, dh > 0, dhNear, dhFar, mesh > 0, meshNear, meshFar);
                skyInputs(march, projection, eye, level, sun, rain);
                march.integer("Noise", 4);
                march.integer("RainEnabled", rainField ? 1 : 0);
                march.scalar("SeaLevel", level.getSeaLevel());
                if (rainField) {
                    double angle = 2 * Math.PI * level.getTimeOfDay(partial);
                    march.vector("Sun", (float)(-Math.sin(angle) / Math.sqrt(1.04)),
                            (float)(sun / Math.sqrt(1.04)), (float)(.2 / Math.sqrt(1.04)));
                    march.scalar("WeatherEvolution", WeatherMotion.evolution(tick, partial));
                    march.pair("WeatherPhase", CloudMotion.phaseX(tick, partial, eye.x, RegionalWeatherField.WEATHER_PERIOD),
                            CloudMotion.phaseZ(tick, partial, eye.z, RegionalWeatherField.WEATHER_PERIOD));
                    march.pair("StormWeatherPhase", CloudMotion.phaseX(tick, partial, eye.x, RegionalWeatherField.STORM_PERIOD),
                            CloudMotion.phaseZ(tick, partial, eye.z, RegionalWeatherField.STORM_PERIOD));
                    march.pair("RainSlant", CloudShear.rainX(tick, partial), CloudShear.rainZ(tick, partial));
                    CloudWeatherUniforms.bindImpulses(march, eye, tick, partial);
                }
                march.integer("Shape", 3);
                march.quartet("Wind", CloudMotion.phaseX(tick, partial, eye.x, 8000),
                        CloudMotion.phaseZ(tick, partial, eye.z, 8000),
                        CloudMotion.phaseX(tick, partial, eye.x, 1800), CloudMotion.phaseZ(tick, partial, eye.z, 1800));
                march.pair("MacroWind", CloudMotion.phaseX(tick, partial, eye.x, 24000),
                        CloudMotion.phaseZ(tick, partial, eye.z, 24000));
                march.quartet("LayerDrift", CloudShear.lowX(tick, partial), CloudShear.lowZ(tick, partial),
                        CloudShear.highX(tick, partial), CloudShear.highZ(tick, partial));
                glDrawArrays(GL_TRIANGLES, 0, 3);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, main.frameBufferId);
                glViewport(0, 0, main.width, main.height);
                glBindTexture(GL_TEXTURE_2D, volume);
            }
            glColorMaski(0, true, true, true, false);
            glEnablei(GL_BLEND, 0);
            if (GL.getCapabilities().OpenGL40) {
                GL40C.glBlendEquationSeparatei(0, GL_FUNC_ADD, GL_FUNC_ADD);
                GL40C.glBlendFuncSeparatei(0, GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            } else {
                glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
                glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            }
            clouds.use();
            int visible = bind(clouds, eye, tick, partial, n, f, dh > 0, dhNear, dhFar, mesh > 0, meshNear, meshFar);
            skyInputs(clouds, projection, eye, level, sun, rain);
            clouds.integer("Volume", 3);
            clouds.integer("RainEnabled", rainField ? 1 : 0);
            clouds.scalar("CurtainPhase", (float)((time % 3000.0) * (2.0 * Math.PI / 3000.0)));
            clouds.pair("Layers", traceClouds ? 1f : 0f, outer);
            int oldSampler = glGetIntegeri(GL_SAMPLER_BINDING, 7);
            try {
                glBindSampler(7, nearest);
                WetGroundMap.bind(clouds, 7, eye,
                        com.yourname.radaraddon.weather.client.WeatherClientState.localWetness());
                glDrawArrays(GL_TRIANGLES, 0, 3);
            } finally {
                glBindSampler(7, oldSampler);
            }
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
            if (BASIS.set(view).invert().isFinite())
                RegionalPrecipitationRenderer.drawPack(CLIP, BASIS, projection, eye, tick, partial,
                        main.width, main.height, dh > 0, dhNear, dhFar, mesh > 0, meshNear, meshFar);
        } catch (Exception failure) {
            failed = true;
            LogUtils.getLogger().warn("[FarMesh] Pack sky overlay unavailable; preserving pack output", failure);
        } finally {
            if (savedNoise >= 0) {
                glActiveTexture(GL_TEXTURE4);
                glBindTexture(GL_TEXTURE_3D, savedNoise);
            }
            if (savedShape >= 0) {
                glActiveTexture(GL_TEXTURE3);
                glBindTexture(GL_TEXTURE_3D, savedShape);
            }
            while (saved > 0) { --saved; glBindSampler(saved, SAMPLERS[saved]); }
        }
    }

    private static void skyInputs(CloudProgram p, Matrix4f projection, Vec3 eye, ClientLevel level, float sun, float rain) {
        p.matrix("InvClip", INV);
        p.pair("InvScale", 1f / projection.m00(), 1f / projection.m11());
        p.quartet("Climate", (float)(eye.y - level.getSeaLevel()), sun, rain, DhGroundConfig.meshCloudY());
    }

    // A pack can start without Cumulus ever having run. Keep an independent
    // 256 KiB copy of the same 32^3 field, never regenerate it during a flight.
    private static void bindNoise() throws IOException {
        if (noise != 0) {
            glBindTexture(GL_TEXTURE_3D, noise);
            return;
        }
        var data = BufferUtils.createFloatBuffer(WeatherNoise.BYTE_COUNT);
        WeatherNoise.upload(data);
        data.flip();
        noise = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, noise);
        UNPACK.begin();
        try {
            glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, 32, 32, 32, 0, GL_RGBA, GL_FLOAT, data);
        } finally { UNPACK.restore(); }
        if (glGetTexLevelParameteri(GL_TEXTURE_3D, 0, GL_TEXTURE_WIDTH) != 32)
            throw new IOException("Weather field allocation");
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        // GL_REPEAT is the default on a new texture, as needed by WeatherMotion.
    }

    // Cumulus' actual 128^3 cellular volume. Neither its rain renderer nor
    // its main-world history is active under a pack. Stream one copy on load.
    private static void prepareVolume(RenderTarget main) throws IOException {
        if (march == null) {
            march = new CloudProgram("pack_volume.frag");
            ByteBuffer data = BufferUtils.createByteBuffer(128 * 128 * 128 * 4);
            var resource = new ResourceLocation("radaraddon", "clouds/shape128.rgba8");
            try (var in = Channels.newChannel(Minecraft.getInstance().getResourceManager().open(resource))) {
                while (data.hasRemaining()) if (in.read(data) < 0) throw new IOException("Short cloud shape volume");
            }
            data.flip();
            shape = glGenTextures();
            glBindTexture(GL_TEXTURE_3D, shape);
            UNPACK.begin();
            try {
                glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, 128, 128, 128, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
            } finally { UNPACK.restore(); }
            if (glGetTexLevelParameteri(GL_TEXTURE_3D, 0, GL_TEXTURE_WIDTH) != 128) throw new IOException("Cloud volume allocation");
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glGenerateMipmap(GL_TEXTURE_3D);
            volume = glGenTextures();
            trace = glGenFramebuffers();
        }
        glBindTexture(GL_TEXTURE_3D, shape);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, trace);
        float scale = Math.min(.5f, Math.min(640f / main.width, 400f / main.height));
        int w = Math.max(1, Math.round(main.width * scale)), h = Math.max(1, Math.round(main.height * scale));
        if (w != traceWidth || h != traceHeight) {
            glBindTexture(GL_TEXTURE_2D, volume);
            UNPACK.begin();
            try {
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, w, h, 0, GL_RGBA, GL_FLOAT, (ByteBuffer)null);
            } finally { UNPACK.restore(); }
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, volume, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE
                    || glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != w
                    || glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) != h)
                throw new IOException("Cloud trace target unavailable");
            traceWidth = w;
            traceHeight = h;
        }
        // Do not leave the draw attachment bound to a potential reader.
        glBindTexture(GL_TEXTURE_2D, 0);
        glViewport(0, 0, w, h);
    }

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
        WetGroundMap.release();
        if (march != null) march.close();
        if (shape != 0) glDeleteTextures(shape);
        if (noise != 0) glDeleteTextures(noise);
        if (volume != 0) glDeleteTextures(volume);
        if (trace != 0) glDeleteFramebuffers(trace);
        march = null;
        traceWidth = traceHeight = shape = noise = volume = trace = 0;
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
