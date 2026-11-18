package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * CREW-P3 (card 3.1, TK-018 #16): the gun sight keys, rebindable. View: a tap opens / closes the sight in a crew seat (default
 * left Shift, which held 0.6 s still gets off - the server side waits for the hold); ammo: AP / HE for the next round
 * (default R). Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrewGunKeys {
    private CrewGunKeys() {}

    public static final KeyMapping VIEW = new KeyMapping("key.radaraddon.crew_gun_view", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT,
            "key.categories.radaraddon");
    public static final KeyMapping AMMO = new KeyMapping("key.radaraddon.crew_gun_ammo", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R,
            "key.categories.radaraddon");

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent e) {
        e.register(VIEW);
        e.register(AMMO);
    }
}
