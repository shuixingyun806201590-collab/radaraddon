package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.crew.CrewGunPacket;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewNetwork;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-P3 (card 3.1): the gun sight, client side. In one of our crew seats a tap of the view key ({@link CrewGunKeys#VIEW},
 * released within {@link CrewGunRules#SHIFT_HOLD_TICKS}) opens it when the last status says the vehicle's gun is ours to lay;
 * the camera then sits at the sight (ship-local point from the status, carried by the ship's render transform), looking where
 * the player looks; scroll = 3x / 8x; left click = trigger (vanilla attack cancelled); the ammo key = AP / HE. While open,
 * one {@link CrewGunPacket} per client tick (intent only); closed once with {@code view = false}. Closes by itself when the
 * player leaves the seat or the status turns away from GUN / IDLE (gunner dead, AI, ...). Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewGunView {
    private CrewGunView() {}

    private static volatile boolean active;
    @Nullable
    private static volatile CrewGunStatusPacket last;
    private static long lastAt = Long.MIN_VALUE;
    private static int held;
    private static int seq;
    private static short fireSeq, ammoSeq;
    private static int zoom;
    private static boolean broken;
    static final double[] ZOOMS = {3.0, 8.0};
    static final long STATUS_FRESH = 20;

    /** This frame the gun sight owns the camera. */
    public static boolean active() {
        return active && !broken;
    }

    @Nullable
    public static CrewGunStatusPacket status() {
        return last;
    }

    public static double zoom() {
        return ZOOMS[zoom];
    }

    /** From the status packet (main thread). */
    public static void onStatus(CrewGunStatusPacket p) {
        Minecraft mc = Minecraft.getInstance();
        last = p;
        lastAt = mc.level == null ? 0 : mc.level.getGameTime();
        if (active && p.state != CrewGunRules.GUN && p.state != CrewGunRules.IDLE) close(mc, "crew.radaraddon.gun_state." + p.state);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            active = false;
            return;
        }
        boolean seated = mc.player.getVehicle() instanceof CrewSeatEntity;
        if (!seated) {
            if (active) close(mc, null);
            held = 0;
            return;
        }
        boolean down = (mc.options.keyShift.isDown() || CrewGunKeys.VIEW.isDown()) && mc.screen == null;
        if (down) {
            held++;
        } else {
            if (CrewGunRules.shift(held, true) == CrewGunRules.SHIFT_TAP) toggle(mc);
            held = 0;
        }
        while (CrewGunKeys.AMMO.consumeClick()) if (active) ammoSeq++;
        if (active) send(mc, true);
    }

    static void toggle(Minecraft mc) {
        if (active) {
            close(mc, null);
            return;
        }
        CrewGunStatusPacket s = last;
        boolean fresh = s != null && mc.level != null && mc.level.getGameTime() - lastAt <= STATUS_FRESH;
        if (!fresh) {
            mc.player.displayClientMessage(Component.translatable("crew.radaraddon.gun_state." + CrewGunRules.NO_GUN), true);
            return;
        }
        if ((s.state != CrewGunRules.GUN && s.state != CrewGunRules.IDLE) || (s.flags & CrewGunStatusPacket.F_SIGHT) == 0) {
            mc.player.displayClientMessage(Component.translatable("crew.radaraddon.gun_state." + s.state), true);
            return;
        }
        active = true;
        RadarAddonMod.LOGGER.info("[CREW] gun sight open (ship {})", s.shipId);
    }

    static void close(Minecraft mc, @Nullable String key) {
        if (!active) return;
        active = false;
        send(mc, false);
        if (key != null && mc.player != null) mc.player.displayClientMessage(Component.translatable(key), true);
        RadarAddonMod.LOGGER.info("[CREW] gun sight closed{}", key == null ? "" : " (" + key + ")");
    }

    private static void send(Minecraft mc, boolean view) {
        if (mc.player == null) return;
        CrewNetwork.sendToServer(new CrewGunPacket(++seq, view, mc.player.getViewYRot(1.0F), mc.player.getViewXRot(1.0F), fireSeq, ammoSeq));
    }

    /** The sight's world point this frame: the status's ship-local point through the client ship's render transform. */
    @Nullable
    public static Vec3 sightWorld(Minecraft mc) {
        CrewGunStatusPacket s = last;
        if (s == null || mc.player == null || mc.level == null || !(mc.player.getVehicle() instanceof CrewSeatEntity se)) return null;
        Object ship = VsPhysics.shipAt(mc.level, se.blockPosition());
        if (ship == null) ship = VsPhysics.entityShip(se);
        if (ship == null || VsPhysics.shipId(ship) != s.shipId) return null;
        // the status carries the sight as an offset from this seat's block (card review 8.2 H4)
        return VsPhysics.pointToWorld(ship, Vec3.atLowerCornerOf(se.blockPosition()).add(s.sx, s.sy, s.sz), true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 at = sightWorld(mc);
        if (at == null || mc.player == null) return;
        float pt = (float) e.getPartialTick();
        try {
            CameraPositions.set(e.getCamera(), at);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            broken = true;
            active = false;
            RadarAddonMod.LOGGER.warn("[CREW] gun sight camera disabled", ex);
            return;
        }
        e.setYaw(mc.player.getViewYRot(pt));
        e.setPitch(mc.player.getViewXRot(pt));
        e.setRoll(0);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        if (active()) e.setFOV(e.getFOV() / zoom());
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (!active()) return;
        zoom = e.getScrollDelta() > 0 ? 1 : e.getScrollDelta() < 0 ? 0 : zoom;
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
        if (!active()) return;
        if (e.isAttack()) fireSeq++;
        e.setSwingHand(false);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        if (active()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        active = false;
        last = null;
        held = 0;
        seq = 0;                                                // the server forgets the old sequence too (8.3 M3)
    }
}
