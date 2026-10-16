package com.yourname.radaraddon.client.rcws;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Remote weapon station keys, listed in Options → Controls (PL-002 R4; same registration as EoKeys).
 * GUI context: they only act inside the station screen, so WASD does not clash with walking.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RcwsKeys {
    public static final KeyMapping SLEW_UP = key("武器站：炮口上抬（按住加速）", GLFW.GLFW_KEY_W);
    public static final KeyMapping SLEW_DOWN = key("武器站：炮口下压（按住加速）", GLFW.GLFW_KEY_S);
    public static final KeyMapping SLEW_LEFT = key("武器站：向左转（按住加速）", GLFW.GLFW_KEY_A);
    public static final KeyMapping SLEW_RIGHT = key("武器站：向右转（按住加速）", GLFW.GLFW_KEY_D);
    public static final KeyMapping LOCK = key("武器站：锁定／解锁准星下的船", GLFW.GLFW_KEY_F);
    public static final KeyMapping LASER = key("武器站：激光照射", GLFW.GLFW_KEY_L);
    public static final KeyMapping MISSILE = key("武器站：发射反坦克导弹", GLFW.GLFW_KEY_R);
    public static final KeyMapping PROX = key("武器站：近炸引信", GLFW.GLFW_KEY_G);
    public static final KeyMapping STAB = key("武器站：稳像", GLFW.GLFW_KEY_T);
    public static final KeyMapping THERMAL = key("武器站：电视→热像白热→热像黑热", GLFW.GLFW_KEY_N);
    public static final KeyMapping DISPLAY = key("武器站：精简／完整显示", GLFW.GLFW_KEY_H);

    private RcwsKeys() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, KeyConflictContext.GUI, InputConstants.Type.KEYSYM, code, "key.categories.radaraddon");
    }

    /** Polled hold state. Screens do not update KeyMapping.isDown, so read the physical key like EoKeys.down. */
    public static boolean down(KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        if (key.getValue() < 0) return false;
        long window = Minecraft.getInstance().getWindow().getWindow();
        return key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                : InputConstants.isKeyDown(window, key.getValue());
    }

    /** Current binding as shown on a keycap ("F", "左键"…). */
    public static String label(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().getString();
    }

    /** Action keys handled in the screen's keyPressed / mouseClicked, in priority order. */
    public static KeyMapping[] actions() {
        return new KeyMapping[]{LOCK, LASER, MISSILE, PROX, STAB, THERMAL, DISPLAY};
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        for (KeyMapping key : new KeyMapping[]{SLEW_UP, SLEW_DOWN, SLEW_LEFT, SLEW_RIGHT,
                LOCK, LASER, MISSILE, PROX, STAB, THERMAL, DISPLAY}) {
            event.register(key);
        }
    }
}
