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
	/** The sight without its lock marks, and the lock marks alone in white: both uploaded once, the pulse is a draw colour. */
	private static final ResourceLocation SIGHT_REST =
			new ResourceLocation("radaraddon", "textures/screens/manpads_sight_rest");
	private static final ResourceLocation SIGHT_MARKS =
			new ResourceLocation("radaraddon", "textures/screens/manpads_sight_marks");
	private static final double AIM_FOV = 35.0;
	/** 0 = not tried, 2 = loading, 1 = ready, -1 = failed (plain sight). */
	private static int sightState;

	private ManpadsLauncherHud() {}

	/**
	 * Locked sight: the lock marks pulse red. It used to rewrite every mark pixel of the full-screen image and re-upload it each tick
	 * (10-24 hitch: liveSight 11 % of this mod's client time plus the texture upload); now two textures are made once and the marks are
	 * drawn with a pulsing colour. The two images are made off the render thread (ManpadsSightLoader; 10-25 hitch: 200 ms on the first
	 * aim), started as soon as a launcher is held; until they are ready the plain sight is drawn. State 2 = loading.
	 */
	private static ManpadsSightLoader loader;

	private static void warmSight(Minecraft mc) {
		if (sightState != 0) return;
		loader = new ManpadsSightLoader(mc.getResourceManager(), SIGHT_UI);
		sightState = 2;
		net.minecraft.Util.backgroundExecutor().execute(loader);
	}

	private static boolean prepareSight(Minecraft mc) {
		if (sightState == 1) return true;
		if (sightState < 0) return false;
		warmSight(mc);
		ManpadsSightLoader l = loader;
		if (l == null || !l.done) return false;
		loader = null;
		if (l.failed || l.rest == null || l.marks == null) {
			sightState = -1;
			return false;
		}
		try {
			mc.getTextureManager().register(SIGHT_REST, new DynamicTexture(l.rest));
			mc.getTextureManager().register(SIGHT_MARKS, new DynamicTexture(l.marks));
			sightState = 1;
			return true;
		} catch (Throwable t) {
			sightState = -1;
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
		if (sightState == 0) {
			Minecraft warm = Minecraft.getInstance();
			if (warm.player != null && ManpadsLauncherOps.isLauncher(warm.player.getMainHandItem())) warmSight(warm); // ready before the first aim
		}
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
		if (locked && prepareSight(mc)) {
			event.getGuiGraphics().blit(SIGHT_REST, 0, 0, 0, 0, w, h, w, h);
			float t = mc.player.tickCount + event.getPartialTick();
			float pulse = Mth.clamp(0.42f + 0.58f * (0.5f + 0.5f * Mth.sin(t * 0.28f)), 90 / 255f, 1f);
			event.getGuiGraphics().flush(); // HUD batching (ImmediatelyFast) must not carry the tint over to other quads
			RenderSystem.setShaderColor(pulse, 28 / 255f, 24 / 255f, 1f);
			event.getGuiGraphics().blit(SIGHT_MARKS, 0, 0, 0, 0, w, h, w, h);
			event.getGuiGraphics().flush();
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		} else {
			event.getGuiGraphics().blit(SIGHT_UI, 0, 0, 0, 0, w, h, w, h);
		}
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
