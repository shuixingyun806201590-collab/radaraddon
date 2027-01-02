package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.yourname.radaraddon.tank.client.TankKeyContext.TANK_SEAT;
import static org.lwjgl.glfw.GLFW.*;

/** The keyboard hook and the mouse pre-event both arrive before vanilla dispatch.
 * Shift is dedicated to smooth hold/tap gunner sight; X dismounts cleanly without conflicting with Shift hold. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public enum TankKeys {
    FORWARD(GLFW_KEY_W), BACK(GLFW_KEY_S), LEFT(GLFW_KEY_A), RIGHT(GLFW_KEY_D),
    UP(GLFW_KEY_E), DOWN(GLFW_KEY_Q), BRAKE(GLFW_KEY_SPACE), FREE(GLFW_KEY_C),
    SIGHT(GLFW_KEY_LEFT_SHIFT), OPTIC(GLFW_KEY_T), EXIT(GLFW_KEY_X), ZOOM(GLFW_KEY_Z), CHANNEL(GLFW_KEY_N),
    PANORAMA(GLFW_KEY_V), DESIGNATE(GLFW_KEY_B), LASE(GLFW_KEY_F),
    NEXT_TURRET(GLFW_KEY_R), ROOF_OFFSET(GLFW_KEY_H), CURSOR_ALT(GLFW_KEY_LEFT_ALT),
    FIRE(GLFW_MOUSE_BUTTON_LEFT, true), SECONDARY(GLFW_MOUSE_BUTTON_RIGHT, true),
    AMMO_1(GLFW_KEY_1), AMMO_2(GLFW_KEY_2), AMMO_3(GLFW_KEY_3), AMMO_4(GLFW_KEY_4), SMOKE(GLFW_KEY_G);

    private static final TankKeys[] ALL = values();
    private static final long EXIT_NS = 350_000_000L;
    private final KeyMapping binding;
    private long since, lastHoldNs;
    private boolean held, exitSent, justReleased;
    private int pulses;

    TankKeys(int code) { this(code, false); }
    TankKeys(int code, boolean mouse) {
        binding = new KeyMapping("key.radaraddon.tank." + name().toLowerCase(java.util.Locale.ROOT), TANK_SEAT,
                mouse ? InputConstants.Type.MOUSE : InputConstants.Type.KEYSYM, code, "key.categories.radaraddon.tank");
    }

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        for (TankKeys key : ALL) event.register(key.binding);
    }

    public static boolean onKey(long window, int code, int scan, int action) {
        if (!TANK_SEAT.isActive() || Minecraft.getInstance().getWindow().getWindow() != window) return false;
        return dispatch(InputConstants.getKey(code, scan), action);
    }

    static boolean onButton(int button, int action) {
        return TANK_SEAT.isActive() && dispatch(InputConstants.Type.MOUSE.getOrCreate(button), action);
    }

    private static boolean dispatch(InputConstants.Key input, int action) {
        if (!Minecraft.getInstance().isWindowActive()) return false;
        for (TankKeys key : ALL) {
            if (key.binding.isUnbound() || !key.binding.getKey().equals(input)) continue;
            if (action == GLFW_RELEASE) {
                if (!key.held) continue;
                key.held = false;
                key.lastHoldNs = System.nanoTime() - key.since;
                key.justReleased = true;
                if (key == SIGHT) TankSeatClient.sightEdge(false, System.nanoTime());
                if (key == OPTIC || (key == EXIT && !key.exitSent && System.nanoTime() - key.since >= EXIT_NS))
                    key.pulses = 1;
                return true;
            }
            if (key.binding.getKeyModifier() != KeyModifier.NONE && !key.binding.isConflictContextAndModifierActive()) continue;
            if (action == GLFW_PRESS && !key.held) {
                key.held = true;
                key.exitSent = false;
                key.justReleased = false;
                key.since = System.nanoTime();
                if (key == SIGHT) TankSeatClient.sightEdge(true, key.since);
                if (key != SIGHT && key != OPTIC && key != EXIT && key != CURSOR_ALT && (key != SECONDARY || TankSeatClient.secondarySelected())) key.pulses = Math.min(2, key.pulses + 1);
            }
            return true;
        }
        return false;
    }

    static boolean exit() {
        if (EXIT.pressed()) return true;
        if (EXIT.held && !EXIT.exitSent && System.nanoTime() - EXIT.since >= EXIT_NS) {
            EXIT.exitSent = true;
            return true;
        }
        return false;
    }

    static float exitProgress() {
        return EXIT.held ? Math.min(1, (float)(System.nanoTime() - EXIT.since) / EXIT_NS) : 0;
    }

    boolean pressed() {
        if (pulses <= 0) return false;
        --pulses;
        return true;
    }

    boolean held() { return held; }
    boolean down() { return pressed() || held; }
    long heldNanos() { return held ? (System.nanoTime() - since) : 0L; }

    boolean consumeShortRelease(long maxNs) {
        if (!justReleased) return false;
        justReleased = false;
        return lastHoldNs < maxNs;
    }

    void clearRelease() { justReleased = false; }

    String label() { return binding.getTranslatedKeyMessage().getString(); }

    static void clear() {
        for (TankKeys key : ALL) {
            key.held = key.exitSent = key.justReleased = false;
            key.pulses = 0;
        }
    }

    /** KeyMapping.setAll replays physical states when focus or a menu returns, without issuing a key event. */
    static void releaseVanilla(Minecraft mc) {
        for (TankKeys key : ALL) {
            if (!key.binding.isUnbound()) KeyMapping.set(key.binding.getKey(), false);
        }
        mc.options.keyShift.setDown(false);
    }
}
