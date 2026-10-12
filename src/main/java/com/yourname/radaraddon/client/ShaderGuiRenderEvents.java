package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code @Mixin(Screen.render)} 只打在父类；GPS 地图在子类 {@code render} 里先画完才 {@code super.render}。
 * Forge Pre/Post 包住真正的 {@code screen.render}，才能在船体网格之前记下光影 FBO。
 * 独立顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ShaderGuiRenderEvents {

	private ShaderGuiRenderEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void beforeScreen(ScreenEvent.Render.Pre event) {
		if (!ours(event.getScreen())) return;
		ShaderPipelineCompat.pushPipeline();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void afterScreen(ScreenEvent.Render.Post event) {
		if (!ours(event.getScreen())) return;
		ShaderPipelineCompat.popPipeline();
		ShaderPipelineCompat.restoreWhileGuiOpen();
	}

	private static boolean ours(Screen screen) {
		return screen != null && screen.getClass().getName().startsWith("com.yourname.radaraddon.");
	}
}
