package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 单兵防空瞄准：FOV 压到 35、全屏瞄准 UI、第一人称藏手。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ManpadsLauncherHud {

	private static final ResourceLocation SIGHT_UI =
			new ResourceLocation("radaraddon", "textures/screens/dan_bing_fang_kong_dao_dan_fa_she_qi_ui.png");
	private static final ResourceLocation SIGHT_LIVE =
			new ResourceLocation("radaraddon", "textures/screens/manpads_sight_live");
	private static final double AIM_FOV = 35.0;
	private static NativeImage sightBase;
	private static NativeImage sightLive;
	private static DynamicTexture sightTex;
	private static boolean[] greenPx;
	/** 脉冲只随 tickCount 变：同一 tick 不重写像素/不重复上传 */
	private static int lastPulseTick = Integer.MIN_VALUE;

	private ManpadsLauncherHud() {}

	private static ResourceLocation liveSight(Minecraft mc) {
		if (!prepareSight(mc) || sightTex == null || greenPx == null) {
			return SIGHT_UI;
		}
		int tick = mc.player.tickCount;
		if (tick == lastPulseTick) {
			return SIGHT_LIVE;
		}
		lastPulseTick = tick;
		float pulse = 0.42f + 0.58f * (0.5f + 0.5f * Mth.sin(tick * 0.28f));
		int rv = Mth.clamp((int) (255 * pulse), 90, 255);
		int w = sightBase.getWidth();
		int h = sightBase.getHeight();
		for (int i = 0; i < greenPx.length; i++) {
			if (!greenPx[i]) {
				continue;
			}
			int x = i % w;
			int y = i / w;
			int src = sightBase.getPixelRGBA(x, y);
			int a = (src >>> 24) & 255;
			sightLive.setPixelRGBA(x, y, (a << 24) | (24 << 16) | (28 << 8) | rv);
		}
		sightTex.upload();
		return SIGHT_LIVE;
	}

	private static boolean prepareSight(Minecraft mc) {
		if (sightBase != null) {
			return true;
		}
		try {
			var res = mc.getResourceManager().getResource(SIGHT_UI).orElse(null);
			if (res == null) {
				return false;
			}
			try (var in = res.open()) {
				sightBase = NativeImage.read(in);
			}
			int w = sightBase.getWidth();
			int h = sightBase.getHeight();
			sightLive = new NativeImage(w, h, false);
			sightLive.copyFrom(sightBase);
			greenPx = new boolean[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int px = sightBase.getPixelRGBA(x, y);
					int r = px & 255;
					int g = (px >> 8) & 255;
					int b = (px >> 16) & 255;
					if (g > 80 && g > r + 30 && g > b + 30) {
						greenPx[y * w + x] = true;
					}
				}
			}
			sightTex = new DynamicTexture(sightLive);
			mc.getTextureManager().register(SIGHT_LIVE, sightTex);
			return true;
		} catch (Throwable ignored) {
			sightBase = null;
			return false;
		}
	}

	private static boolean aimingFirstPerson() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options == null) {
			return false;
		}
		if (mc.options.getCameraType() != CameraType.FIRST_PERSON) {
			return false;
		}
		if (LaserPodClientController.isActive()) {
			return false;
		}
		ItemStack held = mc.player.getMainHandItem();
		if (!ManpadsLauncherOps.isLauncher(held)) {
			return false;
		}
		if (mc.player.isUsingItem() && ManpadsLauncherOps.isLauncher(mc.player.getUseItem())) {
			return true;
		}
		return held.getOrCreateTag().getBoolean(ManpadsLauncherOps.NBT_AIMMING);
	}

	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (!aimingFirstPerson()) {
			return;
		}
		event.setFOV(AIM_FOV);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onHud(RenderGuiEvent.Pre event) {
		if (!aimingFirstPerson()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		int w = event.getWindow().getGuiScaledWidth();
		int h = event.getWindow().getGuiScaledHeight();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.enableBlend();
		RenderSystem.setShader(GameRenderer::getPositionTexShader);
		RenderSystem.blendFuncSeparate(
				GlStateManager.SourceFactor.SRC_ALPHA,
				GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
				GlStateManager.SourceFactor.ONE,
				GlStateManager.DestFactor.ZERO);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		boolean locked = false;
		ItemStack held = mc.player.getMainHandItem();
		if (ManpadsLauncherOps.isLauncher(held)) {
			locked = held.getOrCreateTag().getBoolean(ManpadsLauncherOps.NBT_LOCKED_VIEW);
		}
		event.getGuiGraphics().blit(locked ? liveSight(mc) : SIGHT_UI, 0, 0, 0, 0, w, h, w, h);
		String status = locked ? "§aLOCKED" : "§eSEARCHING";
		event.getGuiGraphics().drawCenteredString(mc.font, status, w / 2, h / 2 + 28, 0xFFFFFF);
		RenderSystem.depthMask(true);
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
		RenderSystem.disableBlend();
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
	}

	@SubscribeEvent
	public static void onRenderHand(RenderHandEvent event) {
		if (aimingFirstPerson()) {
			event.setCanceled(true);
		}
	}
}
