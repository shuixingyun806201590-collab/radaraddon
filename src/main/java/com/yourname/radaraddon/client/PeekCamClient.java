package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.FcrBarrelFeedCapture;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.PeekCamImagePacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 视奸：只读被拍者已经画好的主画面，缩到 640 宽再编码。
 * 不改镜头、不藏 HUD、不嵌套 {@code renderLevel}、不在光影合成中途拆缓冲。
 * 顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PeekCamClient {

	private static final int WAIT_FRAMES = 90;

	private static boolean pending;
	private static boolean capturing;
	private static boolean hijack;
	private static int token;
	private static int waitLeft;
	private static TextureTarget grabRt;

	private PeekCamClient() {}

	public static boolean isCapturing() {
		return capturing || hijack;
	}

	public static void begin(int newToken) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			ExtNetwork.sendToServer(new PeekCamImagePacket(newToken, new byte[0]));
			return;
		}
		if (pending || capturing || hijack) {
			ExtNetwork.sendToServer(new PeekCamImagePacket(newToken, new byte[0]));
			return;
		}
		token = newToken;
		waitLeft = WAIT_FRAMES;
		pending = true;
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		try {
			boolean needFail = pending || capturing || hijack;
			int job = token;
			pending = false;
			capturing = false;
			hijack = false;
			destroyGrab();
			if (needFail) {
				ExtNetwork.sendToServer(new PeekCamImagePacket(job, new byte[0]));
			}
		} catch (Throwable ignored) {
		}
	}

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (hijack) {
				finishHijack(mc, false);
			}
			if (event.phase != TickEvent.Phase.END) return;
			if (!pending || capturing) return;
			tickWait(mc);
		} catch (Throwable ignored) {
			failPending();
		}
	}

	@SubscribeEvent
	public static void onStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
		if (!hijack) return;
		try {
			finishHijack(Minecraft.getInstance(), false);
		} catch (Throwable ignored) {
			hijack = false;
			capturing = false;
		}
	}

	private static void tickWait(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.getMainRenderTarget() == null
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			failPending();
			return;
		}
		waitLeft--;
		if (feedBusy()) {
			if (waitLeft <= 0) failPending();
			return;
		}
		pending = false;
		beginHijack(mc);
	}

	private static boolean feedBusy() {
		return MissileChaseFeedCapture.isCapturing()
				|| PeriscopeFeedCapture.isCapturing()
				|| DesignatorFeedCapture.isCapturing()
				|| FcrBarrelFeedCapture.isCapturing()
				|| WingmanEoFeedCapture.isCapturing();
	}

	/** 不切换玩家镜头。本帧世界已经画完，只把主 RT 读走。 */
	private static void beginHijack(Minecraft mc) {
		int job = token;
		capturing = true;
		hijack = true;
		NativeImage img = null;
		try {
			img = grabMain(mc);
		} catch (Throwable t) {
			if (img != null) {
				img.close();
				img = null;
			}
		} finally {
			hijack = false;
			capturing = false;
		}
		if (img == null) {
			failSend(job);
			return;
		}
		dispatchJpeg(job, img);
	}

	/** 泄漏的抓帧只清标志。blit 为 false 时不读缓冲、不改镜头。 */
	private static void finishHijack(Minecraft mc, boolean blit) {
		if (!hijack) return;
		int job = token;
		NativeImage img = null;
		try {
			if (blit) {
				img = grabMain(mc);
			}
		} catch (Throwable t) {
			if (img != null) {
				img.close();
				img = null;
			}
		} finally {
			hijack = false;
			capturing = false;
		}
		if (!blit) {
			failSend(job);
			return;
		}
		if (img == null) {
			failSend(job);
			return;
		}
		dispatchJpeg(job, img);
	}

	private static void dispatchJpeg(int job, NativeImage img) {
		NativeImage shot = img;
		Util.ioPool().execute(() -> {
			byte[] jpeg;
			try {
				jpeg = PeekCamJpeg.encode(shot);
			} catch (Exception e) {
				jpeg = new byte[0];
			} finally {
				shot.close();
			}
			byte[] payload = jpeg;
			Minecraft.getInstance().execute(() -> ExtNetwork.sendToServer(new PeekCamImagePacket(job, payload)));
		});
	}

	private static NativeImage grabMain(Minecraft mc) {
		RenderTarget main = mc.getMainRenderTarget();
		if (main == null || main.width < 2 || main.height < 2) return null;
		int dstW = Math.min(PeekCamJpeg.WIDTH, main.width);
		int dstH = Math.max(2, main.height * dstW / main.width);
		if (dstW < 2) return null;
		ShaderPipelineCompat.pushPipeline();
		NativeImage img = null;
		int packRow = 0;
		int packSkipX = 0;
		int packSkipY = 0;
		int packAlign = 4;
		try {
			packRow = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
			packSkipX = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
			packSkipY = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
			packAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
		} catch (Throwable ignored) {
		}
		try {
			ensureGrab(dstW, dstH);
			if (grabRt == null) return null;
			blitRaw(main, grabRt);
			GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
			GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
			GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
			GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 1);
			img = new NativeImage(grabRt.width, grabRt.height, false);
			RenderSystem.bindTexture(grabRt.getColorTextureId());
			img.downloadTexture(0, true);
			return img;
		} catch (Throwable t) {
			if (img != null) img.close();
			return null;
		} finally {
			try {
				GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, packRow);
				GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, packSkipX);
				GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, packSkipY);
				GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, packAlign);
			} catch (Throwable ignored) {
			}
			try {
				ShaderPipelineCompat.popPipeline();
			} catch (Throwable ignored) {
			}
		}
	}

	private static void ensureGrab(int w, int h) {
		if (grabRt != null && grabRt.width == w && grabRt.height == h) return;
		destroyGrab();
		grabRt = new TextureTarget(w, h, false, Minecraft.ON_OSX);
	}

	private static void failPending() {
		int job = token;
		pending = false;
		capturing = false;
		hijack = false;
		failSend(job);
	}

	private static void failSend(int job) {
		ExtNetwork.sendToServer(new PeekCamImagePacket(job, new byte[0]));
	}

	private static void blitRaw(RenderTarget src, RenderTarget dst) {
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
		GL30.glBlitFramebuffer(0, 0, src.width, src.height, 0, 0, dst.width, dst.height,
				GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
	}

	private static void destroyGrab() {
		if (grabRt == null) return;
		try {
			grabRt.destroyBuffers();
		} catch (Throwable ignored) {
		}
		grabRt = null;
	}
}
