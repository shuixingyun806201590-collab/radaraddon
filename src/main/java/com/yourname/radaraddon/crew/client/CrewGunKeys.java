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

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent e) {
        e.register(VIEW);
        e.register(AMMO);
        e.register(AIM_MODE);
    }
}
