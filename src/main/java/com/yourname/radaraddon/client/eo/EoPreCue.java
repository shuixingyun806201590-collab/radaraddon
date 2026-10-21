package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * Pod pre-cue (user 10-21): outside the pod - HUD, first or third person - the pre-cue key marks the point under the
 * screen crosshair (a long ray from the camera, own aircraft skipped); the next time the pod is entered it opens
 * stabilised on that point (LaserPodClientController.enter). A point on a VS ship is kept in the ship's frame so it
 * moves with the ship. The mark is drawn on screen until it is used, replaced or expires.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class EoPreCue {
    private EoPreCue() {}

    /** An unused cue is dropped after this long. */
    static final long TTL_MS = 10L * 60L * 1000L;
    /** A hit this close to the player is the own airframe (third-person camera behind it); the ray goes on past it. */
    static final double OWN_AIRFRAME = 12.0;

    @Nullable
    private static Vec3 point;
    private static long shipId;
    private static long setAtMs;

    /** The cue for the pod being entered, in world space; consumed. */
    @Nullable
    public static Vec3 take() {
        Vec3 p = peek();
        point = null;
        shipId = 0L;
        return p;
    }

    @Nullable
    public static Vec3 peek() {
        if (point == null) {
            return null;
        }
        if (System.currentTimeMillis() - setAtMs > TTL_MS) {
            point = null;
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (shipId == 0L || mc.level == null) {
            return point;
        }
        Object ship = VsPhysics.shipById(mc.level, shipId);
        return ship == null ? null : VsPhysics.pointToWorld(ship, point, true);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            point = null;
            return;
        }
        while (EoKeys.PRECUE.consumeClick()) {
            if (mc.screen == null && !LaserPodClientController.isActive()) {
                cue(mc);
            }
        }
    }

    private static void cue(Minecraft mc) {
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 from = cam.getPosition();
        Vec3 dir = new Vec3(cam.getLookVector());
        if (dir.lengthSqr() < 1.0e-8) {
            return;
        }
        dir = dir.normalize();
        long own = ownShip(mc);
        Vec3 end = from.add(dir.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        Vec3 body = mc.player.getEyePosition();
        WorldShipRayHit hit = null;
        for (int i = 0; i < 4; i++) {
            hit = WorldShipRayClip.clip(mc.level, from, end, own);
            if (hit == null || hit.miss() || hit.location().distanceTo(body) > OWN_AIRFRAME) {
                break;
            }
            from = hit.location().add(dir.scale(0.6));
            hit = null;
        }
        if (hit == null || hit.miss()) {
            mc.player.displayClientMessage(Component.translatable("message.radaraddon.eo_precue.miss"), true);
            return;
        }
        shipId = hit.shipId();
        Object ship = shipId == 0L ? null : VsPhysics.shipById(mc.level, shipId);
        Vec3 local = ship == null ? null : VsPhysics.pointToLocal(ship, hit.location(), true);
        if (local == null) {
            shipId = 0L;
        }
        point = local != null ? local : hit.location();
        setAtMs = System.currentTimeMillis();
        mc.player.displayClientMessage(Component.translatable("message.radaraddon.eo_precue.set",
                Math.round(hit.location().distanceTo(body))), true);
    }

    /** The ship the player sits on or stands in (skipped by the ray). */
    private static long ownShip(Minecraft mc) {
        for (Entity e = mc.player; e != null; e = e.getVehicle()) {
            Object ship = VsPhysics.shipAt(mc.level, e.blockPosition());
            if (ship != null) {
                return VS2ReflectionHelper.getShipId(ship);
            }
        }
        return 0L;
    }

    /** The mark on screen while it waits (outside the pod). */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || LaserPodClientController.isActive()) {
            return;
        }
        Vec3 p = peek();
        if (p == null) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int[] s = HudWorldProjector.projectOnScreen(mc, p, g.guiWidth(), g.guiHeight());
        if (s == null) {
            return;
        }
        int x = s[0], y = s[1], r = 5, c = 0xFF66FFCC;
        g.fill(x - r, y - 1, x - 2, y + 1, c);
        g.fill(x + 2, y - 1, x + r, y + 1, c);
        g.fill(x - 1, y - r, x + 1, y - 2, c);
        g.fill(x - 1, y + 2, x + 1, y + r, c);
        g.drawString(mc.font, "EO", x + r + 2, y - 4, c, true);
    }
}
