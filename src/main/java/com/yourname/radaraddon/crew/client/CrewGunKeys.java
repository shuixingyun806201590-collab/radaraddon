package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * CREW-P3 (card 3.1, TK-018 #16; card review 8.4 L1): the gun sight keys, rebindable. In a crew seat a tap of vanilla's sneak
 * key (Shift) opens / closes the sight (held 0.6 s it still gets off: the server side waits for the hold) - read straight from
 * {@code options.keyShift}, no second Shift binding (that would show as a conflict); {@link #VIEW} is an extra sight key,
 * unbound by default, for players who rebind. Ammo: AP / HE for the next round (default R). CREW-P3S (card 3.0 S2): aim
 * mode, mouse aim / manual traverse (default V). Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrewGunKeys {
    private CrewGunKeys() {}

    public static final KeyMapping VIEW = new KeyMapping("key.radaraddon.crew_gun_view", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(),
            "key.categories.radaraddon");
    public static final KeyMapping AMMO = new KeyMapping("key.radaraddon.crew_gun_ammo", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R,
            "key.categories.radaraddon");
    public static final KeyMapping AIM_MODE = new KeyMapping("key.radaraddon.crew_gun_aim_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V,
            "key.categories.radaraddon");
    /**
     * SCOPE-M1 (card 3.5, user 11-18 Q2: GHPC keys): the M1 sight's rangefinder (E; LCtrl + it = lead dump), thermal channel
     * (T; LCtrl + it = white / black hot) and first / last return (unbound). E and T are vanilla's inventory / chat keys too: while
     * an M1 sight is open {@link ScopeKeySwallow} eats those vanilla clicks; these are read by their held edge ({@code isDown},
     * review M4: Forge gives a shared key's click to one mapping only). Used by the crew sight and the lone modern scope.
     */
    public static final KeyMapping LASE = new KeyMapping("key.radaraddon.scope_m1_lase", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_E,
            "key.categories.radaraddon");
    public static final KeyMapping THERMAL = new KeyMapping("key.radaraddon.scope_m1_thermal", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_T,
            "key.categories.radaraddon");
    public static final KeyMapping LAST_RETURN = new KeyMapping("key.radaraddon.scope_m1_last_return", InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(), "key.categories.radaraddon");

    /** CREW-DES-1 (card 3): the commander designates what he looks at for the gun (default G; commander's seat only). */
    public static final KeyMapping DESIGNATE = new KeyMapping("key.radaraddon.crew_designate", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G,
            "key.categories.radaraddon");

    public static final KeyMapping RADAR = new KeyMapping("key.radaraddon.crew_radar", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, "key.categories.radaraddon");
    public static final KeyMapping WEAPONS = new KeyMapping("key.radaraddon.crew_weapons",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_U,"key.categories.radaraddon");
    public static final KeyMapping NEXT_WEAPON = new KeyMapping("key.radaraddon.crew_next_weapon",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_N,"key.categories.radaraddon");
    public static final KeyMapping RADAR_NEXT = new KeyMapping("key.radaraddon.crew_radar_next",InputConstants.Type.KEYSYM,InputConstants.UNKNOWN.getValue(),"key.categories.radaraddon");
    public static final KeyMapping RADAR_LOCK = new KeyMapping("key.radaraddon.crew_radar_lock",InputConstants.Type.KEYSYM,InputConstants.UNKNOWN.getValue(),"key.categories.radaraddon");
    public static final KeyMapping IR_SEARCH = new KeyMapping("key.radaraddon.crew_ir_search",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_I,"key.categories.radaraddon");

    public static final KeyMapping ARM_NEXT = new KeyMapping("key.radaraddon.crew_arm_next",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_K,"key.categories.radaraddon");

    public static final KeyMapping CAR_MANAGE = new KeyMapping("key.radaraddon.car_manage",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_BACKSLASH,"key.categories.radaraddon");
    public static final KeyMapping CAR_TAKE = new KeyMapping("key.radaraddon.car_take",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_RIGHT_BRACKET,"key.categories.radaraddon");
    public static final KeyMapping CAR_SWITCH = new KeyMapping("key.radaraddon.car_switch",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_LEFT_BRACKET,"key.categories.radaraddon");
    public static final KeyMapping CAR_CONTROL = new KeyMapping("key.radaraddon.car_control",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_APOSTROPHE,"key.categories.radaraddon");
    public static final KeyMapping CAR_FULL = new KeyMapping("key.radaraddon.car_full",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_PERIOD,"key.categories.radaraddon");
    public static final KeyMapping CAR_PIN = new KeyMapping("key.radaraddon.car_pin",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_COMMA,"key.categories.radaraddon");

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent e) {
        e.register(CAR_MANAGE);
        e.register(CAR_TAKE);
        e.register(CAR_SWITCH);
        e.register(CAR_CONTROL);
        e.register(CAR_FULL);
        e.register(CAR_PIN);
        e.register(VIEW);
        e.register(AMMO);
        e.register(AIM_MODE);
        e.register(LASE);
        e.register(THERMAL);
        e.register(LAST_RETURN);
        e.register(DESIGNATE);
        e.register(RADAR);
        e.register(WEAPONS);
        e.register(NEXT_WEAPON);
        e.register(RADAR_NEXT);
        e.register(RADAR_LOCK);
        e.register(IR_SEARCH);
        e.register(ARM_NEXT);
    }
}
