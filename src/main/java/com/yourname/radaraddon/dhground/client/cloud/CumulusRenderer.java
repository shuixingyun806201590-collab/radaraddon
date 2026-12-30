package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.campaign.soldier.client.SoldierSmokeRenderer;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.dhground.client.DhGroundComposite;
import java.nio.ByteBuffer;
import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.WeatherNoise;
import com.yourname.radaraddon.weather.WeatherMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** Frame-rate cumulus. No world scanning, chunk requests or server simulation. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CumulusRenderer {
 private static final CloudPixelUnpack UNPACK=new CloudPixelUnpack();
    private static final CloudGlState STATE = new CloudGlState();
    private static final int DEPTH_2D = 1 << 0 | 1 << 1 | 1 << 6; // scene, far terrain, DH
    private static final int VOLUME_3D = 1 << 4 | 1 << 5; // noise and shape
    // Resolved color/metadata, wet map or water coverage, ground shadow and eye state.
    private static final int CLOUD_2D = DEPTH_2D | 1 << 2 | 1 << 3 | 1 << 7 | 1 << 8 | 1 << 9;
    private static final Matrix4f INVERSE_PROJECTION = new Matrix4f(), INVERSE_VIEW = new Matrix4f();
    private static final Matrix4f PREVIOUS = new Matrix4f(), CURRENT = new Matrix4f();
    private static final Matrix4f PREVIOUS_INVERSE = new Matrix4f();
    private static final int[] PHASES = {0, 3, 1, 2};
    private static int quality = 1;
    private static final CloudFrameBudget FRAME_BUDGET = new CloudFrameBudget();
    private static final boolean ADAPT = !Boolean.getBoolean("radar.clouds.fixedGrid")
            && net.minecraftforge.fml.ModList.get().isLoaded("haihou_frame_continuity");
    private static final boolean waterGrid = !Boolean.getBoolean("radar.clouds.disableWaterGrid");
    private static final int[] TARGETS = new int[2], COLORS = new int[2], META = new int[2];
    private static final int[] EYE_TARGET = new int[2], EYE_STATE = new int[2];
    private static CloudProgram march, resolve, composite;
    private static ClientLevel world;
    private static int noise, shape, vao, depthTarget, sceneDepth, width, height, halfWidth, halfHeight, frame, write;
    private static final CloudDepthBlit DEPTH_BLIT = new CloudDepthBlit();
    private static int traceTarget, traceColor, traceMeta;
    private static boolean validHistory, failed, frameActive, cloudReady, effectsDepthReady, previousPrecipitation;
    private static double previousX, previousY, previousZ, previousPartialTick;
    private static long previousGameTime;
    private static long drawn;
    private static float skyR, skyG, skyB;

    private CumulusRenderer() {}
    public static boolean active() { return frameActive && march != null && !failed; }
    public static long renderedFrames() { return drawn; }
    public static final int LIGHT_TRACE_WIDTH = 11;
    public static final String LIGHT_TRACE_CSV = "cloud_active,shadow_ready,shadow_layer,shadow_started_tick,shadow_completed_tick,shadow_fade_permille,shadow_sun_angle_micro,sky_flash_ticks,storm_event_count,weather_game_tick,weather_partial_milli";

    /** Read only when /radar_farmesh trace is recording. Separates sky flashes from shadow cache resets. */
    public static void traceLighting(long[] row, int offset) {
        var mc = Minecraft.getInstance();
        long tick = mc.level == null ? 0 : mc.level.getGameTime();
        double partial = mc.getFrameTime();
        row[offset] = active() ? 1 : 0;
        CloudGroundShadow.trace(row, offset + 1, tick, partial);
        row[offset + 7] = mc.level == null ? 0 : mc.level.getSkyFlashTime();
        row[offset + 8] = StormWeatherVisual.traceCount();
        row[offset + 9] = tick;
        row[offset + 10] = Math.round(partial * 1000);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || ParticleWaterDepth.skipFrame()
                || ShaderPipelineCompat.shadowPass()) return;
        cloudReady = effectsDepthReady = false;
        RegionalPrecipitationRenderer.begin();
        CloudPrefixVolume.beginFrame();
        com.yourname.radaraddon.client.WeatherParticlePass.beginFrame();
        SoldierSmokeRenderer.beginFrame();
        float[] sky = RenderSystem.getShaderFogColor();
        skyR = sky[0]; skyG = sky[1]; skyB = sky[2];
        var level = Minecraft.getInstance().level;
        frameActive = level != null && level.dimension() == Level.OVERWORLD
                && DhGroundConfig.volumeClouds() && !ShaderPipelineCompat.packInUse() && !failed;
        if (!frameActive) {
            validHistory = false;
            world = null;
            CloudGroundShadow.invalidate(); CloudTerrain.reset();
            RegionalPrecipitationRenderer.suspend();
            StormWeatherVisual.suspend();
            return;
        }
        if (world != level) { FRAME_BUDGET.reset(); world = level; validHistory = false; CloudGroundShadow.invalidate(); CloudTerrain.reset(); }
        if (march != null) { FarFxDepth.request(); RegionalPrecipitationRenderer.prepare(event); StormWeatherVisual.prepare(event); return; }
        STATE.saveTextures(0, 1 << 2 | 1 << 5, false); // createNoise only uploads
        try {
            if (march == null) {
                march = new CloudProgram("cumulus.frag");
                resolve = new CloudProgram("resolve.frag");
                composite = new CloudProgram("composite.frag");
                vao = glGenVertexArrays();
                createNoise();
                LogUtils.getLogger().info("[Cumulus] GPU clouds initialized");
            }
            FarFxDepth.request();
        } catch (Exception error) {
            failed = true; frameActive = false;
            LogUtils.getLogger().error("[Cumulus] initialization failed", error);
        } finally { STATE.restoreTextures(); }
        RegionalPrecipitationRenderer.prepare(event); StormWeatherVisual.prepare(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if (!active() || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        var mc = Minecraft.getInstance();
        if (world != mc.level || mc.level == null) { validHistory = false; return; }
        var main = mc.getMainRenderTarget();
        // Clear-weather rays can still contribute fog, shade and water
        // coverage. Only skip a non-visible framebuffer, never guess from rain.
        if (main.width < 2 || main.height < 2 || main.viewWidth < 1 || main.viewHeight < 1) {
            validHistory = cloudReady = effectsDepthReady = false;
            return;
        }
        var stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && !cloudReady) {
            // Ground, cutouts and opaque entity batches have depth here. Glass sheets and
            // translucent chunk geometry are still to come, including Fabulous composition.
            STATE.save(CLOUD_2D, VOLUME_3D, 2, true);
            try {
                int requested = DhGroundConfig.cloudQuality();
                int grid = ADAPT ? FRAME_BUDGET.sample(System.nanoTime(), main.width, main.height, requested,
                        mc.screen == null && mc.isWindowActive() && mc.getWindow().getFramerateLimit() >= 70) : requested;
                if (width != main.width || height != main.height || quality != grid) {
                    if (width == main.width && height == main.height && grid != quality)
                        LogUtils.getLogger().info("[Cumulus] Volume grid {} -> {} (setting {})", quality, grid, requested);
                    quality = grid;
                    resize(main.width, main.height);
                }
                captureDepth(main.frameBufferId);
                INVERSE_PROJECTION.set(event.getProjectionMatrix()).invert();
                INVERSE_VIEW.set(event.getPoseStack().last().pose()).invert();
                CURRENT.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
                FarFxDepth.captureCloudFallback(event.getPartialTick());
                FarFxDepth.captureDh(event.getPartialTick());
                drawClouds(event);
                DhGroundComposite.captureCloudBackdrop(main, sceneDepth);
                cloudReady = true;
            } catch (Exception error) {
                failFrame(error);
            } finally { STATE.restore(); }
            // Fabulous composites its own translucent target later. Keep smoke on the main target.
            if (!cloudReady || Minecraft.useShaderTransparency()) SoldierSmokeRenderer.drawAfterFog();
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            // Water must already be in the colour buffer behind depth-read-only smoke.
            // The second event drains only if a chunk backend omitted the first one.
            SoldierSmokeRenderer.drawAfterFog();
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_WEATHER && cloudReady) {
            // Deferred particles and lightning still need the final world depth.
            if (width != main.width || height != main.height
                    || (!CloudPrefixVolume.needsDispatch() && !StormWeatherVisual.needsDraw()
                        && !RegionalPrecipitationRenderer.needsDraw())) return;
            try {
                captureDepth(main.frameBufferId, DhGroundComposite.EFFECT_DEPTH);
                effectsDepthReady = true;
            } catch (RuntimeException error) { failFrame(error); }
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            if (effectsDepthReady) {
                boolean prefix = CloudPrefixVolume.needsDispatch();
                boolean rain = RegionalPrecipitationRenderer.needsDraw();
                boolean draw = rain || StormWeatherVisual.needsDraw();
                int units = DEPTH_2D | (prefix ? 1 << 8 | 1 << 9 : 0) | (draw ? 1 << 3 : 0);
                // Rain's buffer texture on unit 2 has its own scope in RainColumnStream.
                if (rain && ShipRainRoof.INSTANCE.active()) units |= 1 << 7;
                STATE.save(units, prefix ? VOLUME_3D : 0, draw ? 1 : 0, draw);
                try { drawEffects(event, draw); }
                catch (Exception error) { failFrame(error); }
                finally { STATE.restore(); }
            }
            com.yourname.radaraddon.client.WeatherParticlePass.draw(event);
            com.yourname.radaraddon.client.FarTerrainSpriteDraw.drawAfterClouds(event);
        }
    }

    private static void captureDepth(int framebuffer) {
        captureDepth(framebuffer, DhGroundComposite.CLOUD_DEPTH);
    }

    private static void captureDepth(int framebuffer, int timer) {
        DhGroundComposite.gpuBegin(timer);
        try { copySceneDepth(framebuffer); }
        finally { DhGroundComposite.gpuEnd(timer); }
    }

    private static void failFrame(Exception error) {
        failed = true; frameActive = cloudReady = effectsDepthReady = validHistory = false;
        LogUtils.getLogger().error("[Cumulus] render failed", error);
    }

    private static void setupDraw() {
        glDisable(GL_SCISSOR_TEST); glDisable(GL_DEPTH_TEST); glDepthMask(false);
        glDisable(GL_CULL_FACE);
        glBindVertexArray(vao);
    }

    private static void drawClouds(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        setupDraw();
        Vec3 camera = event.getCamera().getPosition();
        long gameTime = mc.level.getGameTime();
        double partialTick = event.getPartialTick();
        double dt = CloudMotion.deltaSeconds(gameTime, partialTick, previousGameTime, previousPartialTick);
        double movement = Math.sqrt(square(camera.x - previousX) + square(camera.y - previousY)
                + square(camera.z - previousZ));
        if (!Double.isFinite(movement) || !Double.isFinite(dt) || dt < 0 || dt > 0.5 || movement > 128) validHistory = false;
        boolean precipitationActive = RegionalPrecipitationRenderer.active();
        if (previousPrecipitation != precipitationActive) validHistory = false;
        boolean fullRefresh = !validHistory;
        if (!fullRefresh) STATE.saveHistory();
        double sunAngle = mc.level.getSunAngle(event.getPartialTick());
        Vec3 light = mc.level.getCloudColor(event.getPartialTick());
        float seaLevel = mc.level.getSeaLevel();
        updateGroundShadow(camera, gameTime, partialTick, seaLevel, sunAngle, light);
        // A cut has no complete image to reproject. Refill the existing capped
        // history target once; subsequent frames return to quarter-size traces.
        int phase = PHASES[frame & 3];
        int traceFrame = frame++ & 1023;
        march.use();
        groundDepthInputs(march);
        volumeInputs(march, camera, gameTime, partialTick, seaLevel, sunAngle, light);
        CloudGroundShadow.bind(march, camera, gameTime, partialTick);
        march.pair("SampleOffset", phase & 1, phase >> 1);
        march.integer("WaterRepair", 0);
        // Avoid sampling an attachment of the active history FBO, even on a driver
        // which conservatively tracks inactive branches of the fragment program.
        march.integer("BaseCloud", 0); march.integer("BaseMeta", 0); march.integer("WaterMask", 0);
        march.integer("FullResolution", fullRefresh ? 1 : 0);
        march.scalar("Frame", fullRefresh ? 0 : traceFrame);
        // One pixel per camera frame, same noise, terrain and weather uniforms
        // as the trace. No CPU readback or density estimate from world height.
        glBindFramebuffer(GL_FRAMEBUFFER, EYE_TARGET[write]);
        glViewport(0, 0, 1, 1);
        bindTexture(9, GL_TEXTURE_2D, EYE_STATE[1-write]);
        march.integer("EyeState", 9);
        march.integer("EyeValid", 1);
        march.integer("EyePass", fullRefresh ? 2 : 1);
        march.scalar("EyeSeconds", fullRefresh ? 0f : (float)Math.min(.1,dt));
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindFramebuffer(GL_FRAMEBUFFER, fullRefresh ? TARGETS[write] : traceTarget);
        glViewport(0, 0, fullRefresh ? halfWidth : halfWidth / 2,
                fullRefresh ? halfHeight : halfHeight / 2);
        bindTexture(9, GL_TEXTURE_2D, EYE_STATE[write]);
        march.integer("EyePass", 0);
        DhGroundComposite.gpuBegin(DhGroundComposite.CLOUD_MARCH);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        DhGroundComposite.gpuEnd(DhGroundComposite.CLOUD_MARCH);

        // Compact 2x2 interleaving keeps the expensive marcher in fully active GPU quads.
        // A separate inexpensive pass reprojects history and fills disocclusions from fresh samples.
        if (!fullRefresh) {
            glBindFramebuffer(GL_FRAMEBUFFER, TARGETS[write]);
            glViewport(0, 0, halfWidth, halfHeight);
            resolve.use(); groundDepthInputs(resolve);
            bindTexture(2, GL_TEXTURE_2D, traceColor); bindTexture(3, GL_TEXTURE_2D, traceMeta);
            bindTexture(4, GL_TEXTURE_2D, COLORS[1 - write]); bindTexture(5, GL_TEXTURE_2D, META[1 - write]);
            resolve.integer("Fresh", 2); resolve.integer("FreshMeta", 3);
            resolve.integer("History", 4); resolve.integer("HistoryMeta", 5);
            resolve.integer("HistoryValid", validHistory ? 1 : 0);
            resolve.scalar("WeatherHistoryRetain", CloudWeatherUniforms.historyRetain(gameTime,partialTick));
            resolve.pair("SampleOffset", phase & 1, phase >> 1);
            resolve.matrix("InverseView", INVERSE_VIEW);
            resolve.matrix("PreviousViewProjection", PREVIOUS);
            resolve.matrix("PreviousInverseViewProjection", PREVIOUS_INVERSE);
            resolve.matrix("CurrentViewProjection", CURRENT);
            resolve.vector("CameraDelta", (float)(camera.x - previousX), (float)(camera.y - previousY),
                    (float)(camera.z - previousZ));
            resolve.scalar("WindDelta", (float)dt);
            resolve.scalar("EyeAltitude", (float)camera.y);
            resolve.quartet("ShearDelta",
                    CloudShear.lowX(gameTime, partialTick) - CloudShear.lowX(previousGameTime, previousPartialTick),
                    CloudShear.lowZ(gameTime, partialTick) - CloudShear.lowZ(previousGameTime, previousPartialTick),
                    CloudShear.highX(gameTime, partialTick) - CloudShear.highX(previousGameTime, previousPartialTick),
                    CloudShear.highZ(gameTime, partialTick) - CloudShear.highZ(previousGameTime, previousPartialTick));
            DhGroundComposite.gpuBegin(DhGroundComposite.CLOUD_RESOLVE);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            DhGroundComposite.gpuEnd(DhGroundComposite.CLOUD_RESOLVE);
        }

        composite.use();
        groundDepthInputs(composite);
        volumeInputs(composite, camera, gameTime, partialTick, seaLevel, sunAngle, light);
        CloudGroundShadow.bind(composite, camera, gameTime, partialTick);
        compositeCloud(mc.getMainRenderTarget().frameBufferId, write, 0);
        previousX = camera.x; previousY = camera.y; previousZ = camera.z;
        previousGameTime = gameTime; previousPartialTick = partialTick;
        PREVIOUS.set(CURRENT); PREVIOUS_INVERSE.set(CURRENT).invert();
        previousPrecipitation = precipitationActive;
        validHistory = true; write = 1 - write; drawn++;
    }

    private static void updateGroundShadow(Vec3 camera, long gameTime, double partialTick,
                                           float seaLevel, double sunAngle, Vec3 light) {
        // One frozen light-field layer per frame; old complete generations remain
        // available until all new layers exist. No synchronous readback or world scan.
        CloudProgram groundShadow = CloudGroundShadow.prepare(camera, gameTime, partialTick, seaLevel, sunAngle);
        if (groundShadow != null) {
            if (CloudGroundShadow.firstLayer()) {
                // Also freeze the impulse uniforms: a late network event must not
                // enter only the later slices of this generation.
                volumeInputs(groundShadow, CloudGroundShadow.camera(), CloudGroundShadow.tick(),
                        CloudGroundShadow.partial(), CloudGroundShadow.sea(), CloudGroundShadow.sunAngle(), light);
            } else {
                bindTexture(4, GL_TEXTURE_3D, noise);
                bindTexture(5, GL_TEXTURE_3D, shape);
            }
            CloudGroundShadow.drawLayer();
        }
    }

    /** Far water draws later for vanilla/Fabulous water ownership. Reuse this frame's
     * resolved clouds only where a successful water fragment replaced the backdrop. */
    public static void repairFarWater(RenderLevelStageEvent event, int coverageTexture, int farDepthTexture) {
        if (!active() || !cloudReady || effectsDepthReady || coverageTexture == 0 || farDepthTexture == 0) return;
        STATE.save(CLOUD_2D, VOLUME_3D, waterGrid ? 2 : 1, true);
        try {
            setupDraw();
            // Resolve already consumed the previous history. Its target is now scratch
            // until the NEXT resolve overwrites it. Keep this frame's temporal input
            // immutable. No additional render target or copy of a full-size depth map.
            DhGroundComposite.gpuBegin(DhGroundComposite.CLOUD_WATER_REPAIR);
            try {
                bindTexture(9, GL_TEXTURE_2D, EYE_STATE[1-write]);
                bindTexture(4, GL_TEXTURE_3D, noise);
                bindTexture(5, GL_TEXTURE_3D, shape);
                if (waterGrid) {
                    glBindFramebuffer(GL_FRAMEBUFFER, TARGETS[write]);
                    glViewport(0, 0, halfWidth, halfHeight);
                    march.use();
                    depthInputs(march, farDepthTexture, FarFxDepth.cloudGroundNear(), FarFxDepth.cloudGroundFar());
                    bindTexture(2, GL_TEXTURE_2D, COLORS[1 - write]);
                    bindTexture(3, GL_TEXTURE_2D, META[1 - write]);
                    bindTexture(7, GL_TEXTURE_2D, coverageTexture);
                    CloudGroundShadow.bindTexture(march);
                    march.integer("BaseCloud", 2); march.integer("BaseMeta", 3); march.integer("WaterMask", 7);
                    march.integer("FullResolution", 1); march.integer("WaterRepair", 1);
                    march.scalar("Frame", 0);
                    glDrawArrays(GL_TRIANGLES, 0, 3);
                }
                composite.use();
                depthInputs(composite, farDepthTexture, FarFxDepth.cloudGroundNear(), FarFxDepth.cloudGroundFar());
                compositeCloud(Minecraft.getInstance().getMainRenderTarget().frameBufferId, waterGrid ? write : 1 - write, coverageTexture);
            } finally {
                DhGroundComposite.gpuEnd(DhGroundComposite.CLOUD_WATER_REPAIR);
            }
        } catch (RuntimeException error) { failFrame(error); }
        finally { STATE.restore(); }
    }

    private static void compositeCloud(int framebuffer, int historyIndex, int coverageTexture) {
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, width, height);
        bindTexture(2, GL_TEXTURE_2D, COLORS[historyIndex]); bindTexture(3, GL_TEXTURE_2D, META[historyIndex]);
        composite.integer("Cloud", 2); composite.integer("Metadata", 3);
        CloudGroundShadow.bindTexture(composite);
        // Mutually exclusive 2D inputs. Water repair must not shade the wet surface twice.
        if (coverageTexture != 0) bindTexture(7, GL_TEXTURE_2D, coverageTexture);
        else WetGroundMap.bind(composite, 7, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(),
                com.yourname.radaraddon.weather.client.WeatherClientState.localWetness());
        composite.integer("WetGround", 7);
        composite.integer("WaterCoverage", 7); composite.integer("RepairWaterOnly", coverageTexture == 0 ? 0 : 1);
        CloudGlState.composite();
        if (coverageTexture == 0) DhGroundComposite.gpuBegin(DhGroundComposite.CLOUD_COMPOSITE);
        try { glDrawArrays(GL_TRIANGLES, 0, 3); }
        finally { if (coverageTexture == 0) DhGroundComposite.gpuEnd(DhGroundComposite.CLOUD_COMPOSITE); }
    }

    private static void drawEffects(RenderLevelStageEvent event, boolean draw) throws java.io.IOException {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        float partialTick = event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        long gameTime = level.getGameTime();
        // prepare() allocates its texture on the active unit. Use a saved depth slot.
        glActiveTexture(GL_TEXTURE0);
        CloudProgram prefix = CloudPrefixVolume.prepare(width, height);
        if (prefix != null) {
            prefix.use(); effectDepthInputs(prefix);
            volumeInputs(prefix, camera, gameTime, partialTick, level.getSeaLevel(), level.getSunAngle(partialTick), level.getCloudColor(partialTick));
            CloudGroundShadow.bind(prefix, camera, gameTime, partialTick);
            DhGroundComposite.gpuBegin(DhGroundComposite.CLOUD_PREFIX);
            try { CloudPrefixVolume.dispatch(INVERSE_PROJECTION, sceneDepth); }
            finally { DhGroundComposite.gpuEnd(DhGroundComposite.CLOUD_PREFIX); }
        }
        if (!draw) return;
        setupDraw();
        glBindFramebuffer(GL_FRAMEBUFFER, mc.getMainRenderTarget().frameBufferId);
        glViewport(0, 0, width, height);
        CloudGlState.composite();
        CloudProgram lightning=StormWeatherVisual.program();
        if(lightning!=null){lightning.use();effectDepthInputs(lightning);StormWeatherVisual.draw(CURRENT,INVERSE_VIEW,camera,gameTime,partialTick,width,height);}
        CloudProgram precipitation=RegionalPrecipitationRenderer.drawProgram();
        if(precipitation!=null){precipitation.use();effectDepthInputs(precipitation);
            RegionalPrecipitationRenderer.draw(CURRENT,INVERSE_VIEW,camera,gameTime,partialTick,width,height);}
    }

    @SubscribeEvent
    public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        com.yourname.radaraddon.client.WeatherParticlePass.clear();
        reload();
    }
    private static double square(double value) { return value * value; }
    private static void groundDepthInputs(CloudProgram shader) {
        int ground = FarFxDepth.cloudGroundTexture();
        if (ground == 0) effectDepthInputs(shader); // legacy terrain or DH-only rendering
        else depthInputs(shader, ground, FarFxDepth.cloudGroundNear(), FarFxDepth.cloudGroundFar());
    }
    private static void effectDepthInputs(CloudProgram shader) {
        depthInputs(shader, FarFxDepth.texture(), FarFxDepth.nearPlane(), FarFxDepth.farPlane());
    }
    private static void depthInputs(CloudProgram shader, int far, float nearPlane, float farPlane) {
        bindTexture(0, GL_TEXTURE_2D, sceneDepth);
        bindTexture(1, GL_TEXTURE_2D, far != 0 ? far : sceneDepth);
        shader.integer("SceneDepth", 0); shader.integer("FarDepth", 1);
        shader.integer("HasFar", far != 0 ? 1 : 0);
        shader.pair("FarPlanes", nearPlane, farPlane);
        int dh = FarFxDepth.dhTexture();                                    // user 12-02: DH's terrain hides clouds too
        bindTexture(6, GL_TEXTURE_2D, dh != 0 ? dh : sceneDepth);
        shader.integer("DhDepth", 6); shader.integer("HasDh", dh != 0 ? 1 : 0);
        shader.pair("DhPlanes", FarFxDepth.dhNear(), FarFxDepth.dhFar());
        shader.pair("Resolution", halfWidth, halfHeight);
        shader.matrix("InverseProjection", INVERSE_PROJECTION);
    }
    private static void volumeInputs(CloudProgram shader, Vec3 camera, long gameTime, double partialTick,
                                     float seaLevel, double sunAngle, Vec3 light) {
        if (shader != march) {
            shader.integer("EyeState", 9);
            shader.integer("EyeValid", validHistory || shader == composite ? 1 : 0);
            bindTexture(9, GL_TEXTURE_2D, EYE_STATE[shader == composite ? write : 1-write]);
        }
        // Units 2/3 belong to the compositor's resolved colour/metadata. Units 4/5
        // are no longer reading history once resolve has finished.
        bindTexture(4, GL_TEXTURE_3D, noise);
        bindTexture(5, GL_TEXTURE_3D, shape);
        shader.integer("Noise", 4); shader.integer("Shape", 5);
        shader.integer("SunSamples", quality == 0 ? 4 : 5);
        CloudWeatherUniforms.bind(shader,camera,gameTime,partialTick);
        shader.matrix("InverseView", INVERSE_VIEW);
        // Horizontal density coordinates are camera-relative. Each periodic field
        // receives its world/wind phase in double precision before the float upload;
        // absolute world age and distant coordinates never enter the GPU advection sum.
        shader.vector("Camera", 0.0f, (float)camera.y, 0.0f);
        int stormScale = RegionalWeatherField.STORM_HORIZONTAL_SCALE;
        windPhase(shader, "WeatherPhase", camera, gameTime, partialTick, RegionalWeatherField.WEATHER_PERIOD);
        windPhase(shader, "StormWeatherPhase", camera, gameTime, partialTick, RegionalWeatherField.STORM_PERIOD);
        windPhase(shader, "PatchLargePhase", camera, gameTime, partialTick, 48000);
        windPhase(shader, "PatchSmallPhase", camera, gameTime, partialTick, 20000);
        windPhase(shader, "StormPatchLargePhase", camera, gameTime, partialTick, 48000 * stormScale);
        windPhase(shader, "StormPatchSmallPhase", camera, gameTime, partialTick, 20000 * stormScale);
        windPhase(shader, "StratusPhase", camera, gameTime, partialTick, 24000);
        shader.pair("CirrusPhase",CloudMotion.phaseX(gameTime,partialTick,camera.x,28000),CloudMotion.phaseZ(gameTime,partialTick,camera.z,6000));
        windPhase(shader, "BodyPhase", camera, gameTime, partialTick, 8000);
        windPhase(shader, "StormBodyPhase", camera, gameTime, partialTick, 10000 * stormScale);
        windPhase(shader, "DetailPhase", camera, gameTime, partialTick, 900);
        windPhase(shader, "StormDetailPhase", camera, gameTime, partialTick, 1800 * stormScale);
        shader.pair("RainSlant",CloudShear.rainX(gameTime,partialTick),CloudShear.rainZ(gameTime,partialTick));
        shader.quartet("LayerDrift", CloudShear.lowX(gameTime,partialTick), CloudShear.lowZ(gameTime,partialTick),
                CloudShear.highX(gameTime,partialTick), CloudShear.highZ(gameTime,partialTick));
        CloudTerrain.bind(shader, camera, gameTime, partialTick);
        shader.scalar("WeatherEvolution", WeatherMotion.evolution(gameTime, partialTick));
        shader.scalar("SeaLevel", seaLevel);
        shader.vector("Sun", (float)(-Math.sin(sunAngle) / Math.sqrt(1.04)),
                (float)(Math.cos(sunAngle) / Math.sqrt(1.04)), (float)(0.2 / Math.sqrt(1.04)));
        shader.vector("CloudLight", (float)light.x, (float)light.y, (float)light.z);
        shader.vector("SkyLight", skyR, skyG, skyB);
    }
    private static void windPhase(CloudProgram shader, String name, Vec3 camera,
                                  long gameTime, double partialTick, int period) {
        shader.pair(name, CloudMotion.phaseX(gameTime, partialTick, camera.x, period),
                CloudMotion.phaseZ(gameTime, partialTick, camera.z, period));
    }
    private static void bindTexture(int unit, int type, int texture) {
        glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(type, texture);
    }
    // This snapshot must outlive opaque draws for water repair. Sampling the
    // main depth while compositing back to its FBO would be a feedback loop.
    private static void copySceneDepth(int framebuffer) {
        DEPTH_BLIT.copy(framebuffer, depthTarget, sceneDepth, width, height, UNPACK);
    }
    private static void createNoise() throws java.io.IOException {
        java.nio.FloatBuffer bytes = BufferUtils.createFloatBuffer(WeatherNoise.BYTE_COUNT);
        WeatherNoise.upload(bytes);
        bytes.flip(); noise = glGenTextures();
        bindTexture(2, GL_TEXTURE_3D, noise);
        UNPACK.begin();try{glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, 32, 32, 32, 0, GL_RGBA, GL_FLOAT, bytes);}finally{UNPACK.restore();}
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_REPEAT);
        byte[] data;
        try (var stream = Minecraft.getInstance().getResourceManager().open(
                new net.minecraft.resources.ResourceLocation("radaraddon", "clouds/shape128.rgba8"))) {
            data = stream.readAllBytes();
        }
        if (data.length != 128 * 128 * 128 * 4) throw new java.io.IOException("Invalid cloud shape volume");
        ByteBuffer field = BufferUtils.createByteBuffer(data.length).put(data);
        field.flip(); shape = glGenTextures(); bindTexture(5, GL_TEXTURE_3D, shape);
        UNPACK.begin();try{glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, 128, 128, 128, 0, GL_RGBA, GL_UNSIGNED_BYTE, field);}finally{UNPACK.restore();}
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_REPEAT);
        glGenerateMipmap(GL_TEXTURE_3D);
        StormCloudFootprint.install(data);
    }
    private static int texture(int format, int components, int w, int h, int filter) {
        int id = glGenTextures();
        try {
            bindTexture(0, GL_TEXTURE_2D, id);
            UNPACK.begin();
            try { glTexImage2D(GL_TEXTURE_2D, 0, format, w, h, 0, components, GL_FLOAT, (ByteBuffer) null); }
            finally { UNPACK.restore(); }
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            return id;
        } catch (RuntimeException | Error error) {
            // The caller has not received this handle yet; releaseTargets cannot
            // see it if allocation/upload fails before the assignment completes.
            glDeleteTextures(id);
            throw error;
        }
    }
    private static void resize(int w, int h) {
        releaseTargets();
        try {
            width = w; height = h;
            int cap = quality == 0 ? 640 : quality == 2 ? 1280 : 960;
            double scale = Math.min(quality == 2 ? .667 : quality == 0 ? 1.0/3 : .5,
                    Math.min(cap / (double)w, cap * .625 / h));
            // Even sizes give every history texel exactly one fresh sample in four frames.
            halfWidth = Math.max(2, (int)(w * scale) / 2 * 2);
            halfHeight = Math.max(2, (int)(h * scale) / 2 * 2);
            depthTarget = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, depthTarget);
            sceneDepth = texture(GL_DEPTH_COMPONENT24, GL_DEPTH_COMPONENT, w, h, GL_NEAREST);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, sceneDepth, 0);
            glDrawBuffer(GL_NONE); glReadBuffer(GL_NONE); checkFramebuffer();
            for (int i = 0; i < 2; i++) {
                TARGETS[i] = glGenFramebuffers();
                glBindFramebuffer(GL_FRAMEBUFFER, TARGETS[i]);
                COLORS[i] = texture(GL_RGBA16F, GL_RGBA, halfWidth, halfHeight, GL_LINEAR);
                META[i] = texture(GL_RGBA32F, GL_RGBA, halfWidth, halfHeight, GL_NEAREST);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, COLORS[i], 0);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, META[i], 0);
                glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1}); checkFramebuffer();
                EYE_TARGET[i] = glGenFramebuffers();
                glBindFramebuffer(GL_FRAMEBUFFER, EYE_TARGET[i]);
                EYE_STATE[i] = texture(GL_RG16F, GL_RG, 1, 1, GL_NEAREST);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, EYE_STATE[i], 0);
                glDrawBuffer(GL_COLOR_ATTACHMENT0);
                checkFramebuffer();
            }
            traceTarget = glGenFramebuffers(); glBindFramebuffer(GL_FRAMEBUFFER, traceTarget);
            traceColor = texture(GL_RGBA16F, GL_RGBA, halfWidth / 2, halfHeight / 2, GL_NEAREST);
            traceMeta = texture(GL_RG32F, GL_RG, halfWidth / 2, halfHeight / 2, GL_NEAREST);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, traceColor, 0);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, traceMeta, 0);
            glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1}); checkFramebuffer();
        } catch (RuntimeException | Error error) {
            // Resize is transactional: an incomplete target set is not retained
            // until a later resource reload, and the next attempt starts cleanly.
            releaseTargets();
            throw error;
        }
    }
    private static void checkFramebuffer() {
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Cloud framebuffer " + status);
    }
    private static void releaseTargets() {
        validHistory = false;
        cloudReady = effectsDepthReady = false;
        CloudGroundShadow.invalidate(); CloudTerrain.reset();
        for (int i = 0; i < 2; i++) {
            if (TARGETS[i] != 0) glDeleteFramebuffers(TARGETS[i]);
            if (COLORS[i] != 0) glDeleteTextures(COLORS[i]);
            if (META[i] != 0) glDeleteTextures(META[i]);
            TARGETS[i] = COLORS[i] = META[i] = 0;
            if (EYE_TARGET[i] != 0) glDeleteFramebuffers(EYE_TARGET[i]);
            if (EYE_STATE[i] != 0) glDeleteTextures(EYE_STATE[i]);
            EYE_TARGET[i] = EYE_STATE[i] = 0;
        }
        if (depthTarget != 0) glDeleteFramebuffers(depthTarget);
        if (sceneDepth != 0) glDeleteTextures(sceneDepth);
        if (traceTarget != 0) glDeleteFramebuffers(traceTarget);
        if (traceColor != 0) glDeleteTextures(traceColor);
        if (traceMeta != 0) glDeleteTextures(traceMeta);
        traceTarget = traceColor = traceMeta = 0;
        DEPTH_BLIT.reset();
        depthTarget = sceneDepth = width = height = halfWidth = halfHeight = 0;
    }
    public static void reload() {
        RenderSystem.recordRenderCall(() -> {
            releaseTargets();
            CloudPrefixVolume.release();
            CloudGroundShadow.release();
            WetGroundMap.release();
            RegionalPrecipitationRenderer.release();
            StormWeatherVisual.release();
            StormCloudFootprint.clear();
            com.yourname.radaraddon.client.WeatherParticlePass.beginFrame();
            if (march != null) march.close();
            if (resolve != null) resolve.close();
            if (composite != null) composite.close();
            if (noise != 0) glDeleteTextures(noise);
            if (shape != 0) glDeleteTextures(shape);
            if (vao != 0) glDeleteVertexArrays(vao);
            march = resolve = composite = null; noise = shape = vao = 0;
            failed = false; frameActive = false; world = null;
        });
    }
}

