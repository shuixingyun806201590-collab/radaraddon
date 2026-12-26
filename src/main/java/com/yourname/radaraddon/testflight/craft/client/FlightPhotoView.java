package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.eo.FlightPhotoFrame;
import com.yourname.radaraddon.client.eo.FlightPhotoOptics;
import com.yourname.radaraddon.client.eo.RackSeekerTile;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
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
        motion.reset();
        mount.reset();
        seekerFraming = false;
        CraftClient.resetPhoto();
        FlightPhotoOptics.stop();
    }

    public static boolean routeKey() {
        boolean click = false;
        while (KeyBindings.HUD_EO.consumeClick()) click = true;
        if (!CraftClient.ownsView()) {
            reset();
            RackSeekerTile.stopFlightFollow();
            if (click) FlightPhotoOptics.fullScreen();
            return click;
        }
        if (Minecraft.getInstance().screen != null || !Minecraft.getInstance().isWindowActive()) {
            suspendInput(); return false;
        }
        boolean selectedBefore = motion.selected;
        boolean enterPod = motion.input(click, EoKeys.down(KeyBindings.HUD_EO), System.nanoTime(),
                CINEMATIC && FlightPhotoOptics.resumeLens());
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

    static boolean visible() { return motion.selected || motion.blend(System.nanoTime()) > .001; }

    static Vec3 position(Minecraft mc, Object ship, Vec3 origin, float pitch, float yaw, double dt) {
        double mix = motion.blend(System.nanoTime());
        if (CINEMATIC) return mount.position(mc, ship, origin, pitch, mix, dt, motion.selected);
        if (mix <= 0 || ship == null) return origin;
        var bounds = VsPhysics.localBounds(ship);
        if (bounds == null) return origin;
        Vec3 pivot = VsPhysics.pointToWorld(ship, bounds.getCenter(), true);
        if (pivot == null || !Double.isFinite(pivot.lengthSqr())) return origin;
        double size = Math.max(9, Math.min(54, Math.max(bounds.getXsize(), bounds.getZsize())));
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        Vec3 side = Vec3.directionFromRotation(0, yaw + 90);
        Vec3 up = Vec3.directionFromRotation(pitch - 90, yaw);
        Vec3 shoulder = pivot.subtract(forward.scale(.68 * size)).add(side.scale(.47 * size))
                .add(up.scale(.19 * size + 1));
        Vec3 at = origin.lerp(shoulder, mix);
        var hit = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                new ClipContext(pivot, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player),
                true, VsPhysics.shipId(ship));
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            double length = pivot.distanceTo(at);
            if (length > 1e-5) return pivot.lerp(at, Math.min(1, Math.max(0, pivot.distanceTo(hit.getLocation()) - .3) / length));
        }
        return at;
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
        if (mc.options.hideGui || mc.screen != null || !CraftClient.ownsView()) return;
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
        if (mc.options.hideGui || mc.screen != null || !CraftClient.ownsView()) return;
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
