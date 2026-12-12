package com.yourname.radaraddon.client.eo;

import java.util.HashSet;
import java.util.Set;
import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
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
    private EoKeyLatch() {}

    @SubscribeEvent public static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        // F is also vanilla's swap-hands key: remember it only while an EO view is actually in use.
        if (!com.yourname.radaraddon.client.LaserPodClientController.isActive() && !RackSeekerTile.controlling()) return;
        for (KeyMapping key : new KeyMapping[]{EoKeys.TRACK, EoKeys.UNTRACK, EoKeys.LASER, EoKeys.RACK_SEEKER}) {
            InputConstants.Key bound = key.getKey();
            if (bound.getType() == InputConstants.Type.KEYSYM && bound.getValue() == event.getKey()) PRESSED.add(key);
        }
    }
    /** True once per press since the last call. */
    public static boolean consume(KeyMapping key) { return PRESSED.remove(key); }
    public static void clear() { PRESSED.clear(); }
}
