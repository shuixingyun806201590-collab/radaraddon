package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.FcrBarrelFeedCapture;
import com.yourname.radaraddon.client.display.FeedCaptureGlState;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 水面写入深度后，大块爆炸公告板的下半截会被裁掉（看起来像贴图泡在水里）。
 * 半透明地形之前拷一份「只有实心/实体」的深度，粒子绘制前写回去：水不再挡烟，船体仍挡。
 * 独立顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ParticleWaterDepth {

	private static RenderTarget depthSave;
	private static boolean captured;
	private static boolean blitBroken;
	private static boolean extraPipe;
	private static boolean extraPipeKnown;
	private static boolean quadTouched;
	/** 大块爆炸烟出现后多保几帧，避免第一帧还没分类就漏拷深度。 */
	private static int bulkyGrace;

	private ParticleWaterDepth() {}

	/** 近处大块烟 / 远距真粒子才需要水面深度拷贝。 */
	public static void noteBulky() {
		bulkyGrace = 4;
	}

	public static boolean needWaterFx() {
		if (bulkyGrace > 0) return true;
		try {
			return FarParticleCull.needDeepFar();
		} catch (Throwable t) {
			return false;
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onStage(RenderLevelStageEvent event) {
		try {
			if (event == null) return;
			// Oculus owns both the opaque and translucent depth attachments. Use its
			// ordinary particle phases and occlusion without touching either buffer.
			if (ShaderPipelineCompat.packInUse()) {
				captured = false;
				return;
			}
			RenderLevelStageEvent.Stage stage = event.getStage();
			if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
				captured = false;
				if (bulkyGrace > 0) bulkyGrace--;
			} else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
				if (needWaterFx()) capture();
			} else if (stage == RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS) {
				if (captured) restore();
			} else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
				if (needWaterFx()) ParticleWaterLate.draw(event);
			}
		} catch (Throwable t) {
			blitBroken = true;
			captured = false;
		}
	}

	/** ParticleEngine.render 开头再恢复一次，免得 Embeddium 改了 stage 顺序。 */
	public static void restoreForParticles() {
		try {
			restore();
		} catch (Throwable t) {
			blitBroken = true;
			captured = false;
		}
	}

	/**
	 * Oculus / AsyncParticles 粒子通道用的不是主 FBO 深度。
	 * 粒子通道仍按原深度画（山能挡住）；水面问题改到 {@link ParticleWaterLate} 用实心深度补画。
	 */
	public static boolean untrustedDepth() {
		return blitBroken || ShaderPipelineCompat.packInUse() || extraParticles();
	}

	/** AFTER_LEVEL 把「不含半透明水」的深度写到主 FBO，再开 LEQUAL 画烟。 */
	public static boolean applySolidDepthForLate() {
		if (!captured || blitBroken || depthSave == null || ShaderPipelineCompat.packInUse()) return false;
		try {
			Minecraft mc = Minecraft.getInstance();
			RenderTarget main = mc.getMainRenderTarget();
			if (main == null || !main.useDepth) return false;
			if (depthSave.width != main.width || depthSave.height != main.height) return false;
			main.copyDepthFrom(depthSave);
			main.bindWrite(false);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	public static ParticleRenderType remap(Particle particle) {
		ParticleRenderType type = particle == null ? ParticleRenderType.PARTICLE_SHEET_OPAQUE : particle.getRenderType();
		if (ShaderPipelineCompat.packInUse()) {
			return type == ParticleWaterSheet.BULKY_OPAQUE ? ParticleRenderType.PARTICLE_SHEET_OPAQUE : type;
		}
		if (type == ParticleWaterSheet.BULKY_OPAQUE) {
			noteBulky();
			return type;
		}
		if (type == ParticleRenderType.PARTICLE_SHEET_OPAQUE && bulkyOpaque(particle)) {
			noteBulky();
			return ParticleWaterSheet.BULKY_OPAQUE;
		}
		return type;
	}

	public static ParticleRenderType sheetOpaque(Particle particle) {
		if (!ShaderPipelineCompat.packInUse() && bulkyOpaque(particle)) {
			noteBulky();
			return ParticleWaterSheet.BULKY_OPAQUE;
		}
		return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
	}

	public static void beginQuad(Particle particle) {
		quadTouched = false;
		if (particle == null || !FarParticleCull.skip(particle) || ShaderPipelineCompat.packInUse()) return;
		quadTouched = true;
		RenderSystem.depthMask(false);
	}

	public static void endQuad() {
		if (!quadTouched) return;
		quadTouched = false;
		RenderSystem.depthMask(true);
	}

	private static void capture() {
		if (blitBroken || skipFrame()) return;
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = mc.getMainRenderTarget();
		if (main == null || !main.useDepth) return;
		int prevDraw = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int prevRead = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		int[] vp = new int[4];
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
		try {
			if (!ensureSave(mc, main)) return;
			int srcW = vp[2] > 0 ? vp[2] : main.width;
			int srcH = vp[3] > 0 ? vp[3] : main.height;
			if (prevDraw == main.frameBufferId) {
				depthSave.copyDepthFrom(main);
			} else {
				blitDepth(prevDraw, srcW, srcH, depthSave);
			}
			captured = true;
		} catch (Throwable t) {
			blitBroken = true;
			captured = false;
		} finally {
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
			GlStateManager._viewport(vp[0], vp[1], Math.max(1, vp[2]), Math.max(1, vp[3]));
		}
	}

	private static void blitDepth(int srcFbo, int srcW, int srcH, RenderTarget dest) {
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, srcFbo);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dest.frameBufferId);
		GL30.glBlitFramebuffer(
				0, 0, Math.max(1, srcW), Math.max(1, srcH),
				0, 0, dest.width, dest.height,
				GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
	}

	private static void restore() {
		if (untrustedDepth()) return;
		if (!captured || blitBroken || depthSave == null) return;
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = mc.getMainRenderTarget();
		if (main == null || !main.useDepth) {
			captured = false;
			return;
		}
		if (depthSave.width != main.width || depthSave.height != main.height) {
			captured = false;
			return;
		}
		main.copyDepthFrom(depthSave);
		main.bindWrite(false);
	}

	private static boolean ensureSave(Minecraft mc, RenderTarget main) {
		try {
			if (depthSave == null || depthSave.width != main.width || depthSave.height != main.height) {
				if (depthSave != null) {
					depthSave.destroyBuffers();
					depthSave = null;
				}
				depthSave = new TextureTarget(Math.max(1, main.width), Math.max(1, main.height), true, Minecraft.ON_OSX);
				FeedCaptureGlState.afterAuxTargetTouch(mc);
			}
			return depthSave != null && depthSave.useDepth;
		} catch (Throwable t) {
			blitBroken = true;
			return false;
		}
	}

	public static boolean skipFrame() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.level == null || mc.player == null) return true;
		if (!"net.minecraft.client.multiplayer.ClientLevel".equals(mc.level.getClass().getName())) return true;
		try {
			return MissileChaseFeedCapture.isCapturing()
					|| PeriscopeFeedCapture.isCapturing()
					|| DesignatorFeedCapture.isCapturing()
					|| FcrBarrelFeedCapture.isCapturing()
					|| WingmanEoFeedCapture.isCapturing();
		} catch (Throwable t) {
			return false;
		}
	}

	public static boolean isBulkyOpaque(Particle particle) {
		return bulkyOpaque(particle);
	}

	private static boolean bulkyOpaque(Particle particle) {
		if (!(particle instanceof SingleQuadParticle quad)) return false;
		if (!ours(particle)) return false;
		if (classLooksLikeSmoke(particle)) return true;
		return quad.getQuadSize(0.0f) >= 0.85f;
	}

	private static boolean ours(Particle particle) {
		String n = particle.getClass().getName();
		return n.contains("com.yourname.radaraddon") || n.contains("mianbaos");
	}

	private static boolean classLooksLikeSmoke(Particle particle) {
		String n = particle.getClass().getSimpleName().toLowerCase();
		return n.contains("ssmok") || n.contains("newsmoke") || n.contains("nukesmoke")
				|| n.contains("nukeexplosion") || n.contains("explosion")
				|| n.contains("gassmoke") || n.contains("grenadesmoke")
				|| n.contains("smokeparticle") || n.contains("firesurpportsmoke")
				|| n.contains("scorchedstone");
	}

	private static boolean extraParticles() {
		if (extraPipeKnown) return extraPipe;
		extraPipeKnown = true;
		try {
			extraPipe = ModList.get().isLoaded("asyncparticles");
		} catch (Throwable t) {
			extraPipe = false;
		}
		return extraPipe;
	}
}
