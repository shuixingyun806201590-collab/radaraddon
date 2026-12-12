package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.eo.EoKeys;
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
    private static final FlightPhotoMotion motion = new FlightPhotoMotion();
    private static int tenth = -1;
    private static String magnification = "";
    private FlightPhotoView() {}

    static void reset() { motion.reset(); }

    public static boolean routeKey() {
        boolean click = false;
        while (KeyBindings.HUD_EO.consumeClick()) click = true;
        if (!CraftClient.ownsView()) {
            reset();
            return click;
        }
        if (!Minecraft.getInstance().isWindowActive()) { reset(); return false; }
        return motion.input(click, EoKeys.down(KeyBindings.HUD_EO), System.nanoTime());
    }

    static boolean scroll(double delta) {
        if (!motion.selected || !CraftClient.ownsView()) return false;
        motion.scroll(delta, System.nanoTime());
        return true;
    }

    static boolean selected() { return motion.selected; }

    static Vec3 position(Minecraft mc, Object ship, Vec3 origin, float pitch, float yaw) {
        double mix = motion.blend(System.nanoTime());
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

    @SubscribeEvent
    public static void framing(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || !CraftClient.ownsView()) return;
        long now = System.nanoTime();
        double blend = motion.blend(now), hold = motion.hold(now);
        if (blend < .01 && hold < .10) return;
        GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        int side = (int)(Math.min(w,h) * (.84 - .08 * blend)) & ~1;
        if (side < 96) return;
        int l = (w-side)/2, t = (h-side)/2, r = l+side, b = t+side;
        if (blend >= .01) {
            int shade = tint(0x8208121B, blend), ivory = tint(0xF0E6F1EC, blend);
            int warm = tint(0xFFFFBB69, blend);
            g.fill(0,0,w,t,shade); g.fill(0,b,w,h,shade);
            g.fill(0,t,l,b,shade); g.fill(r,t,w,b,shade);
            int len = Math.max(9,side/16);
            for (int i=0; i<4; i++) {
                int x=(i&1)==0?l:r, y=i<2?t:b, dx=x==l?1:-1, dy=y==t?1:-1;
                int ink=i==0?warm:ivory;
                g.fill(x,y,x+dx*len,y+dy,ink);
                g.fill(x,y,x+dx,y+dy*len,ink);
            }
            int z=(int)Math.round(motion.zoom(now)*10);
            if (z!=tenth) { tenth=z; magnification=(z/10)+"."+(z%10)+"x"; }
            g.drawString(mc.font,"WING   /   R",l,t-11,ivory,true);
            g.drawString(mc.font,magnification,r-mc.font.width(magnification),t-11,warm,true);
            double mark=4*Math.log(z/10.)/Math.log(2);
            for(int i=0;i<=8;i++){
                int x=l+i*5;
                g.fill(x,b+4,x+3,b+(i%4==0?9:7),i<=mark?warm:tint(0x738C9FA8,blend));
            }
        }
        if (hold >= .10) {
            int y=Math.min(h-4,b+13);
            g.fill(w/2-32,y,w/2+32,y+2,0xCC13222C);
            g.fill(w/2-32,y,w/2-32+(int)(64*hold),y+2,0xFFFFBB69);
        }
    }
}
