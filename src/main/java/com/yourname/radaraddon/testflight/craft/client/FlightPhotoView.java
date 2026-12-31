package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.CannonSoftTrack;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.cannon.seat.SeatCannonClient;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.eo.FlightPhotoFrame;
import com.yourname.radaraddon.client.eo.FlightPhotoOptics;
import com.yourname.radaraddon.client.eo.RackSeekerTile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A forward-looking flight photography camera. Never changes the player's look or flight input. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class FlightPhotoView {
    private static final boolean CINEMATIC = !Boolean.getBoolean("radaraddon.legacyFlightPhoto");
    private static final FlightPhotoMotion motion = new FlightPhotoMotion(CINEMATIC);
    private static final FlightPhotoMount mount = new FlightPhotoMount();
    private static boolean seekerFraming;
    private FlightPhotoView() {}

    public static boolean cinematic() { return CINEMATIC; }
    public static String mountLabel() { return mount.label(); }
    /** Unfiltered pointer and physical nose, both in the current main camera's world frame. */
    public static Vec3 inputDirection() {
        return CINEMATIC && selected() && CraftClient.ownsView() ? CraftClient.photoInput() : null;
    }
    public static Vec3 noseDirection() {
        return CINEMATIC && visible() && CraftClient.ownsView() ? mount.forward() : null;
    }
    static void compose(FlightPhotoGimbal gimbal, boolean tracking) { mount.compose(gimbal, tracking); }
    static boolean sliding() { return mount.sliding(); }
    public static boolean highPower() { return CINEMATIC && motion.highPower(); }
    public static double zoom() { return motion.zoom(System.nanoTime()); }
    public static double blend() { return motion.blend(System.nanoTime()); }
    public static float hmdOpacity() {
        if (!CINEMATIC || !CraftClient.ownsView()) return 1;
        double u = Math.max(0, Math.min(1, (blend() - .2) / .8));
        return (float) (1 - .85 * u * u * (3 - 2 * u));
    }
    static Vec3 trackPoint() { return FlightPhotoOptics.trackPoint(); }
    static void breakTrack() { FlightPhotoOptics.breakTrack(); }
    static void suspendInput() { motion.suspendInput(); }
    static void reset() {
        CannonSoftTrack.clear();
        if (motion.selected) SeatCannonClient.cancel();
        RackSeekerTile.resetShortView();
        motion.reset();
        mount.reset();
        seekerFraming = false;
        CraftClient.resetPhoto();
        FlightPhotoOptics.stop();
    }

    public static boolean routeKey() {
        boolean click = false;
        while (KeyBindings.HUD_EO.consumeClick()) click = true;
        if (!CraftClient.canPhoto()) {
            reset();
            RackSeekerTile.stopFlightFollow();
            if (click) {
                SeatCannonClient.cancel();
                FlightPhotoOptics.fullScreen();
            }
            return click;
        }
        if (Minecraft.getInstance().screen != null || !Minecraft.getInstance().isWindowActive()) {
            suspendInput(); return false;
        }
        boolean selectedBefore = motion.selected;
        boolean enterPod = motion.input(click, EoKeys.down(KeyBindings.HUD_EO), System.nanoTime(),
                CINEMATIC && FlightPhotoOptics.resumeLens());
        if (enterPod || selectedBefore != motion.selected) SeatCannonClient.cancel();
        if (enterPod || selectedBefore && !motion.selected) {
            CannonSoftTrack.clear();
            RackSeekerTile.resetShortView();
        }
        else if (!selectedBefore && motion.selected) {
            CraftClient.beginManualLens();
            RackSeekerTile.enterShortView();
        }
        if (selectedBefore && !motion.selected && CraftClient.turretMode()==2) CraftClient.resetPhoto();
        if (CINEMATIC) {
            if (enterPod) {
                mount.reset();
                FlightPhotoOptics.fullScreen();
                RackSeekerTile.stopFlightFollow();
            } else if (selectedBefore && !motion.selected) FlightPhotoOptics.hide();
            else if (!selectedBefore && motion.selected) FlightPhotoOptics.show();
            return enterPod;
        }
        if (enterPod || selectedBefore && !motion.selected) {
            RackSeekerTile.stopFlightFollow();
        } else if (!selectedBefore && motion.selected) {
            // T owns the reversible wing-camera transition. Video joins it; it never replaces that camera.
            seekerFraming = RackSeekerTile.startFlightFollow();
        }
        return enterPod;
    }

    static boolean scroll(double delta) {
        if (!motion.selected || !CraftClient.ownsView()) return false;
        motion.scroll(delta, System.nanoTime());
        return true;
    }

    public static boolean selected() { return motion.selected; }

    @SubscribeEvent public static void sideKey(InputEvent.Key event) {
        if (CraftKeys.PHOTO_SIDE.matches(event.getKey(), event.getScanCode())
                && CraftKeys.photoSideEvent(event.getAction())) mount.switchSide();
    }

    @SubscribeEvent public static void sideMouse(InputEvent.MouseButton.Post event) {
        if (CraftKeys.PHOTO_SIDE.matchesMouse(event.getButton())
                && CraftKeys.photoSideEvent(event.getAction())) mount.switchSide();
    }

    /** Also accept injected KeyMapping clicks before the arena and flight handlers run at END. */
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void sideClick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START && CraftKeys.photoSideClick()) mount.switchSide();
    }

    static boolean visible() { return motion.selected || motion.blend(System.nanoTime()) > .001; }

    static Vec3 position(Minecraft mc, Object ship, Vec3 origin, float pitch, double dt) {
        return mount.position(mc, ship, origin, pitch, blend(), dt, motion.selected);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void lens(ViewportEvent.ComputeFov event) {
        var mc = Minecraft.getInstance();
        if (!event.usedConfiguredFov() || event.getCamera() != mc.gameRenderer.getMainCamera()
                || !CraftClient.ownsView()) return;
        long now = System.nanoTime();
        if (motion.blend(now) > 0) event.setFOV(motion.fov(event.getFOV(), now));
    }

    private static int tint(int color, double opacity) {
        return (color & 0xffffff) | (int)((color >>> 24) * opacity) << 24;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void frame(RenderGuiEvent.Post event) {
        if (!CINEMATIC) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || !CraftClient.canPhoto()) return;
        long now = System.nanoTime();
        double blend = motion.blend(now), hold = motion.hold(now);
        GuiGraphics g = event.getGuiGraphics();
        if (blend > .001 || hold > 0)
            FlightPhotoFrame.cinematic(g, mc, blend, hold, motion.zoom(now),
                    FlightPhotoOptics.displayPoint(), FlightPhotoOptics.code(), FlightPhotoOptics.snap());
        if (!selected() && blend < .2 && FlightPhotoOptics.badge())
            FlightPhotoFrame.background(g, mc, FlightPhotoOptics.displayPoint(), FlightPhotoOptics.code());
    }

    @SubscribeEvent
    public static void framing(RenderGuiEvent.Pre event) {
        if (CINEMATIC) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || !CraftClient.canPhoto()) return;
        long now = System.nanoTime();
        double blend = motion.blend(now), hold = motion.hold(now);
        if (RackSeekerTile.flightFollowing()) seekerFraming = true;
        if (blend < .01 && hold < .10) return;
        GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        int side = (int)(Math.min(w,h) * (.84 - .08 * blend)) & ~1;
        if (side < 96) return;
        int l = (w-side)/2, t = (h-side)/2, r = l+side, b = t+side;
        if (blend >= .01 && !seekerFraming) {
            int shade = tint(0x8208121B, blend), ivory = tint(0xF0E6F1EC, blend);
            int warm = tint(0xFFFFBB69, blend);
            g.fill(0,0,w,t,shade); g.fill(0,b,w,h,shade);
            g.fill(0,t,l,b,shade); g.fill(r,t,w,b,shade);
            if (blend >= .10) com.yourname.radaraddon.client.eo.FlightPhotoFrame.draw(
                    g, mc.font, l, t, side, motion.zoom(now), ivory, warm);
        }
        if (hold >= .10) {
            int y=Math.min(h-4,b+13);
            g.fill(w/2-32,y,w/2+32,y+2,0xCC13222C);
            g.fill(w/2-32,y,w/2-32+(int)(64*hold),y+2,0xFFFFBB69);
        }
    }
}
