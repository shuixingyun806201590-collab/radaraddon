package com.yourname.radaraddon.client.eo;

import java.util.HashSet;
import java.util.Set;
import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.rcws.RcwsKeys;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Remembers EO key presses between client ticks. The EO keys share F/I with vanilla bindings, so Minecraft's own
 * click counter is not theirs; polling the key once per tick lost taps shorter than a tick. Keyboard keys only.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class EoKeyLatch {
    private static final Set<KeyMapping> PRESSED = new HashSet<>();
    private static KeyMapping[] bindings, conflicts;
    private EoKeyLatch() {}

    /** START precedes vanilla key handling. Drain only competing clicks for this view's actual bindings. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void reserve(net.minecraftforge.event.TickEvent.ClientTickEvent e) {
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.START) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.screen != null || !mc.isWindowActive()
                || !com.yourname.radaraddon.testflight.craft.client.CraftClient.canPhoto()) return;
        var eo = com.yourname.radaraddon.client.KeyBindings.HUD_EO;
        var chute = com.yourname.radaraddon.client.KeyBindings.HUD_CHUTE;
        if (!eo.isUnbound() && eo.getKey().equals(chute.getKey())) drain(chute);
        if (!eo.isUnbound() && eo.getKey().equals(mc.options.keyChat.getKey())) drain(mc.options.keyChat);
        if (!FlightPhotoOptics.ownsLaser()) return;
        reserveLaser(RcwsKeys.LASER);
        reserveLaser(KeyBindings.TEL_HOIST_DOWN);
        if (!FlightPhotoOptics.active()) return;
        // Cache mapping references only. Live Key values still follow user remaps immediately.
        if (bindings != mc.options.keyMappings) {
            bindings = mc.options.keyMappings;
            conflicts = java.util.Arrays.stream(bindings).filter(other -> other == mc.options.keySwapOffhand || other == mc.options.keyAdvancements
                    || other == com.yourname.radaraddon.client.KeyBindings.HUD_RADAR_MODE
                    || other == com.yourname.radaraddon.client.KeyBindings.HEADTRACK_LOCK
                    || other == com.yourname.radaraddon.client.KeyBindings.HUD_CUE_LOCK
                    || "key.curios.open.desc".equals(other.getName())
                    || "key.controlcraft.open_control_chair_bindings".equals(other.getName())).toArray(KeyMapping[]::new);
        }
        for (KeyMapping other : conflicts)
            if (!other.isUnbound() && FlightPhotoOptics.ownsBinding(other)) drain(other);
    }

    private static void reserveLaser(KeyMapping other) {
        if (other.isUnbound() || !other.getKey().equals(EoKeys.LASER.getKey())) return;
        drain(other);
        other.setDown(false);
    }

    private static void drain(KeyMapping mapping) {
        while (mapping.consumeClick()) { /* Only the owner acts on this press. */ }
    }

    @SubscribeEvent public static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        // F is also vanilla's swap-hands key: remember it only while an EO view is actually in use.
        if (!com.yourname.radaraddon.client.LaserPodClientController.isActive() && !RackSeekerTile.controlling()
                && !FlightPhotoOptics.active()) return;
        for (KeyMapping key : new KeyMapping[]{EoKeys.TRACK, EoKeys.UNTRACK, EoKeys.LASER, EoKeys.RACK_SEEKER}) {
            InputConstants.Key bound = key.getKey();
            if (bound.getType() == InputConstants.Type.KEYSYM && bound.getValue() == event.getKey()) PRESSED.add(key);
        }
    }
    /** True once per press since the last call. */
    public static boolean consume(KeyMapping key) { return PRESSED.remove(key); }
    public static void clear() { PRESSED.clear(); }
}
