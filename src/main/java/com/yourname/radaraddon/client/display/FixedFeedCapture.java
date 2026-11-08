package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.PeekCamClient;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.client.eo.EoSubviewBudget;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;

/** One main-world pass per frame. A sensor frame replaces the previous ordinary view only inside its panel. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID,value=Dist.CLIENT)
public final class FixedFeedCapture {
    private static FixedFeedPose prime, active;
    private static long epoch, backgroundEpoch = -2, retryAfter;
    private static TextureTarget background;
    private static RenderTarget backgroundSource;
    private static Screen backgroundScreen;
    private static Entity backgroundCamera;
    private static ClientLevel world;
    private static PeriscopeCameraEntity lens;
    private static Entity savedCamera, savedPicked;
    private static HitResult savedHit;
    private static CameraType savedType;
    private static boolean savedHide, pinned;
    private static float partial;

    private FixedFeedCapture() {}

    static boolean isCapturing(boolean barrel) { return active != null && active.barrel() == barrel; }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void onFrame(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.END) {
            // Menus, loading screens, render failures and skipped worlds may have no RETURN hook.
            if (active != null) restoreCamera(mc);
            return;
        }
        if (active != null) restoreCamera(mc);
        epoch++;
        prime = null;
        if (world != mc.level) reset(mc);
        if (mc.player == null || mc.level == null || mc.gameRenderer == null
                || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)
                || OptClientSettings.quality() == OptClientSettings.Quality.OFF
                || PeekCamClient.isCapturing() || CameraOwnership.feedCapturing() || CameraOwnership.observerBlocked()
                || ObserverController.active() || mc.getCameraEntity() != mc.player) return;
        long now = System.currentTimeMillis();
        if (now < retryAfter) return;
        FixedFeedPose request = FcrBarrelFeedCapture.due(now);
        if (request == null) request = DesignatorFeedCapture.due(now);
        if (request == null) return;
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null || main.viewWidth <= 0 || main.viewHeight <= 0) return;
        // Only use the immediately preceding genuine player view for this context and size.
        if (backgroundEpoch != epoch-1 || backgroundCamera != mc.getCameraEntity() || backgroundScreen != mc.screen
                || !sameTarget(main)) {
            prime = request;
            return;
        }
        if (!EoSubviewBudget.claim(request.barrel() ? "barrel" : "designator", request.barrel() ? 1 : 0)) {
            retryAfter = now + 100;
            return;
        }
        savedCamera = mc.getCameraEntity(); savedType = mc.options.getCameraType(); savedHide = mc.options.hideGui;
        savedHit = mc.hitResult; savedPicked = mc.crosshairPickEntity;
        active = request;
        partial = event.renderTickTime;
        pinned = false;
        try {
            if (lens == null) lens = new PeriscopeCameraEntity(world);
            lens.snapTo(request.eye(), request.yaw(), request.pitch());
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            // The public setter closes the player's camera PostChain, even for a one-frame lens.
            mc.cameraEntity = lens;
            mc.options.hideGui = true;
        } catch (RuntimeException | LinkageError failure) {
            failed("begin", failure);
            restoreCamera(mc);
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        if (active == null) return;
        try {
            CameraPositions.set(event.getCamera(), active.eye());
            event.setYaw(active.yaw()); event.setPitch(active.pitch()); event.setRoll(0);
            pinned = true;
        } catch (ReflectiveOperationException failure) {
            if (System.currentTimeMillis() >= retryAfter) failed("pin", failure);
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (active != null) event.setFOV(active.fov());
    }

    /** Called after the pack composites the outer world and before GUI/HUD drawing. */
    public static void finishWorldFrame() {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (active != null) {
            try (WorldRenderState ignored = new WorldRenderState(false)) {
                if (!sameTarget(main) || mc.level != world) return;
                try {
                    if (pinned && mc.getCameraEntity() == lens && mc.screen == backgroundScreen && active.stillWanted()) {
                        if (active.barrel()) FcrBarrelFeedCapture.receive(main);
                        else DesignatorFeedCapture.receive(main);
                    }
                } finally {
                    FixedFeedBuffer.blit(background, main, 0,0,background.viewWidth,background.viewHeight,GL11.GL_NEAREST);
                }
            } catch (RuntimeException | LinkageError failure) {
                failed("copy", failure);
            } finally {
                restoreCamera(mc);
            }
            return;
        }
        if (prime == null || !prime.stillWanted() || mc.level != world || mc.getCameraEntity() != mc.player
                || main == null || main.viewWidth <= 0 || main.viewHeight <= 0 || CameraOwnership.feedCapturing()
                || PeekCamClient.isCapturing()) return;
        try (WorldRenderState ignored = new WorldRenderState(false)) {
            if (background == null || background.width != main.viewWidth || background.height != main.viewHeight) {
                if (background != null) background.destroyBuffers();
                background = new TextureTarget(main.viewWidth,main.viewHeight,false,Minecraft.ON_OSX);
            }
            FixedFeedBuffer.blit(main,background,0,0,main.viewWidth,main.viewHeight,GL11.GL_NEAREST);
            backgroundEpoch = epoch;
            backgroundCamera = mc.getCameraEntity(); backgroundScreen = mc.screen; backgroundSource = main;
        } catch (RuntimeException | LinkageError failure) {
            backgroundEpoch = -2;
            failed("snapshot", failure);
        } finally {
            prime = null;
        }
    }

    private static boolean sameTarget(RenderTarget main) {
        return main != null && main == backgroundSource && background != null
                && main.viewWidth == background.width && main.viewHeight == background.height;
    }

    private static void restoreCamera(Minecraft mc) {
        if (active == null) return;
        active = null;
        try {
            mc.options.hideGui = savedHide;
            mc.options.setCameraType(savedType);
            if (mc.getCameraEntity() == lens) mc.cameraEntity = mc.level == world ? savedCamera : mc.player;
            if (mc.level == world && savedCamera != null && mc.getCameraEntity() == savedCamera) {
                // Picking and the camera object were temporarily updated by the real world render.
                mc.hitResult = savedHit; mc.crosshairPickEntity = savedPicked;
                mc.gameRenderer.getMainCamera().setup(world,savedCamera,!savedType.isFirstPerson(),savedType.isMirrored(),partial);
            }
        } catch (RuntimeException | LinkageError failure) {
            failed("restore", failure);
        } finally {
            savedCamera = null; savedHit = null; savedPicked = null; savedType = null;
            EoSubviewBudget.finish();
        }
    }

    private static void failed(String stage, Throwable failure) {
        retryAfter = System.currentTimeMillis()+5000;
        RadarAddonMod.LOGGER.warn("[FixedFeed] {} failed; delaying next capture",stage,failure);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientLevel leaving = world;
        if (RenderSystem.isOnRenderThread()) reset(Minecraft.getInstance());
        else RenderSystem.recordRenderCall(() -> {
            if (world == leaving) reset(Minecraft.getInstance());
        });
    }

    private static void reset(Minecraft mc) {
        if (active != null) restoreCamera(mc);
        prime = null; lens = null; retryAfter = 0;
        backgroundCamera = null; backgroundScreen = null; backgroundSource = null; backgroundEpoch = -2;
        try (WorldRenderState ignored = new WorldRenderState(false)) {
            FcrBarrelFeedCapture.reset(); DesignatorFeedCapture.reset();
            if (background != null) { background.destroyBuffers(); background = null; }
        }
        world = mc.level;
    }
}
