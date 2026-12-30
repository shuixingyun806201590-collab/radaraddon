package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.NukeFalloutClient;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.weather.client.WeatherAtmosphere;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static org.lwjgl.opengl.GL33C.*;

/** World colour only. The hand, crosshair, screen and overlays are drawn later. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class FalloutFilm {
    private static final CloudGlState STATE = new CloudGlState();
    private static final CloudPixelUnpack UNPACK = new CloudPixelUnpack();
    private static CloudProgram program;
    private static int scene, vao, width, height;
    private static boolean failed;
    private static long frames;

    private FalloutFilm() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        float strength = NukeFalloutClient.filmIntensity(event.getCamera(), event.getPartialTick());
        if (!(strength > 0.0f) || ParticleWaterDepth.skipFrame()) return;
        var main = mc.getMainRenderTarget();
        if (main.frameBufferId <= 0 || main.width < 2 || main.height < 2) return;
        STATE.save(1, 0, 1, false); // scene on unit 0
        try {
            if (program == null) {
                program = new CloudProgram("fallout_film.frag");
                vao = glGenVertexArrays();
                scene = glGenTextures();
            }
            // Snapshot the actual world target, which may be smaller than the
            // output window. Never bind the active colour attachment as a sampler.
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, scene);
            if (width != main.width || height != main.height) resize(main.width, main.height);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
            int oldRead = glGetInteger(GL_READ_BUFFER);
            try {
                if (oldRead != GL_COLOR_ATTACHMENT0) glReadBuffer(GL_COLOR_ATTACHMENT0);
                glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            } finally {
                if (oldRead != GL_COLOR_ATTACHMENT0) glReadBuffer(oldRead);
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            glViewport(0, 0, width, height);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glDisable(GL_CULL_FACE);
            glBindVertexArray(vao);
            program.use();
            program.integer("Scene", 0);
            program.scalar("Intensity", strength);
            program.scalar("LocalRain", WeatherAtmosphere.rain());
            program.integer("FilmTick", (int) (mc.level.getGameTime() & 0x7fffffffL));
            program.pair("Pixel", 1.0f / Math.max(width, mc.getWindow().getWidth()),
                                  1.0f / Math.max(height, mc.getWindow().getHeight()));
            glDrawArrays(GL_TRIANGLES, 0, 3);
            frames++;
        } catch (IOException | RuntimeException error) {
            failed = true;
            LogUtils.getLogger().error("[FalloutFilm] world colour pass failed", error);
        } finally {
            STATE.restore();
        }
    }

    private static void resize(int w, int h) {
        UNPACK.begin();
        try {
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            width = w;
            height = h;
        } finally {
            UNPACK.restore();
        }
    }

    public static long renderedFrames() { return frames; }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reload(); }

    static void reload() {
        RenderSystem.recordRenderCall(() -> {
            if (program != null) program.close();
            if (vao != 0) glDeleteVertexArrays(vao);
            if (scene != 0) glDeleteTextures(scene);
            program = null;
            vao = scene = width = height = 0;
            failed = false;
        });
    }
}
