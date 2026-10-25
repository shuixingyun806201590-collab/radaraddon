package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ObserverKeys {
    public static final KeyMapping MENU = new KeyMapping("key.radaraddon.observer", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F8, "key.categories.radaraddon");
    private ObserverKeys() {}
    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) { event.register(MENU); }
}
