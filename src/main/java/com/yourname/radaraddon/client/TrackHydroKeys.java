package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.TrackHydroControl;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * TR-3 液气悬挂按键（控制设置里可改）：4 个通道各一对升 / 降（默认小键盘 8/2、9/3、7/1、+/−）+ 复位（小键盘 5）。
 * 哪格跟哪个通道、升还是降在履带悬挂界面里设（{@code TrackConfigScreen}）；发包见 {@link TrackHydroClient}。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TrackHydroKeys {
	private static final String CATEGORY = "key.categories.radaraddon.track";
	public static final KeyMapping[] UP = new KeyMapping[TrackHydroControl.CHANNELS], DOWN = new KeyMapping[TrackHydroControl.CHANNELS];
	private static final int[] UP_KEYS = {GLFW.GLFW_KEY_KP_8, GLFW.GLFW_KEY_KP_9, GLFW.GLFW_KEY_KP_7, GLFW.GLFW_KEY_KP_ADD};
	private static final int[] DOWN_KEYS = {GLFW.GLFW_KEY_KP_2, GLFW.GLFW_KEY_KP_3, GLFW.GLFW_KEY_KP_1, GLFW.GLFW_KEY_KP_SUBTRACT};
	public static final KeyMapping RESET = new KeyMapping("key.radaraddon.track_hydro_reset", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_KP_5,
			CATEGORY);

	static {
		for (int c = 0; c < TrackHydroControl.CHANNELS; c++) {
			UP[c] = new KeyMapping("key.radaraddon.track_hydro_" + (c + 1) + "_up", InputConstants.Type.KEYSYM, UP_KEYS[c], CATEGORY);
			DOWN[c] = new KeyMapping("key.radaraddon.track_hydro_" + (c + 1) + "_down", InputConstants.Type.KEYSYM, DOWN_KEYS[c], CATEGORY);
		}
	}

	private TrackHydroKeys() {}

	@SubscribeEvent
	public static void register(RegisterKeyMappingsEvent event) {
		for (int c = 0; c < TrackHydroControl.CHANNELS; c++) {
			event.register(UP[c]);
			event.register(DOWN[c]);
		}
		event.register(RESET);
	}
}
