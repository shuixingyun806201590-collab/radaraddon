package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Oculus / Iris + BSL 管线适配。
 * <p>
 * 光影的主画不在 FBO 0。绑 0 号、按窗口 resize 主 RT、GUI 开着再 {@code renderLevel}，
 * 以及 GUI 里 {@code setShader} + {@code BufferUploader.drawWithShader}，
 * 都会把 deferred 缓冲弄空，进 GPS 地图 / 退出雷达后整屏黑。
 * <p>
 * 社区对照：Iris#46（地图 GUI 乱动纹理单元）、Iris#2529（绑默认 FBO 附件非法）、
 * JourneyMap/Xaero 的修法是「记下当前 FBO，动完写回去，GUI 走 {@code RenderType.gui()}」。
 * 范本：{@link ParticleWaterDepth}。离屏抓帧只许写 {@code getMainRenderTarget()}。
 * 独立顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ShaderPipelineCompat {

	private static final int STACK_STRIDE = 7;
	private static int[] pipeStack = new int[STACK_STRIDE * 8];
	private static final int[] VIEWPORT = new int[4];
	private static int pipeSp;

	private static volatile boolean irisKnown;
	private static boolean irisLoaded;
	private static volatile boolean apiKnown;
	private static MethodHandle isPackInUse;
	private static MethodHandle isShadowPass;
	private static boolean packNameKnown;
	private static MethodHandle packName;
	private static String emissiveName;
	private static boolean emissive;
	private static boolean packNameLogged;

	// One lazy sample per render thread frame. No world, pack or pipeline objects are retained.
	private static final int UNSAMPLED = -2, UNKNOWN = -1, OFF = 0, ON = 1;
	private static volatile Thread frameThread;
	private static int framePack = UNSAMPLED;
	private static int frameEmissive = UNSAMPLED;

	private ShaderPipelineCompat() {}

	public static boolean irisLoaded() {
		if (irisKnown) return irisLoaded;
		try {
			ModList mods = ModList.get();
			if (mods == null) return false;
			irisLoaded = mods.isLoaded("oculus") || mods.isLoaded("iris");
			irisKnown = true;
		} catch (Throwable t) {
			return false;
		}
		return irisLoaded;
	}

	/** Client ticks after END share this sample. Only the next render START invalidates it. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void renderTick(TickEvent.RenderTickEvent event) {
		if (event.phase != TickEvent.Phase.START) return;
		framePack = UNSAMPLED;
		frameEmissive = UNSAMPLED;
		frameThread = Thread.currentThread();
	}

	/** 光影包真正开着（装了 Oculus 但没选包时为 false）。 */
	public static boolean packInUse() {
		return packState() != OFF;
	}

	/** Far mesh requires a positive API result. GL restoration assumes shaders if detection fails. */
	public static boolean confirmedPackInUse() {
		return packState() == ON;
	}

	private static int packState() {
		if (Thread.currentThread() != frameThread) return queryPack();
		if (framePack == UNSAMPLED) framePack = queryPack();
		return framePack;
	}

	private static int queryPack() {
		if (!irisLoaded()) return OFF;
		if (!apiKnown) resolveApi();
		if (isPackInUse == null) return UNKNOWN;
		try {
			return (boolean) isPackInUse.invokeExact() ? ON : OFF;
		} catch (Throwable t) {
			return UNKNOWN;
		}
	}

	/** Oculus may render the world again for its shadow map. Camera-space effects do not belong there. */
	public static boolean shadowPass() {
		if (!irisLoaded()) return false;
		if (!apiKnown) resolveApi();
		if (isShadowPass == null) return false;
		try {
			// This can change multiple times within one frame.
			return (boolean) isShadowPass.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * 当前光影包的不受光程序和色调映射是 {@link PackEmissive} 反推过的那一种（BSL）。
	 * 其他光影包返回 false，自发光内容继续走受光通道。每帧首次使用时重查，换包后跟上。
	 */
	public static boolean emissivePack() {
		if (!packInUse()) return false;
		if (Thread.currentThread() != frameThread) return queryEmissive();
		if (frameEmissive == UNSAMPLED) frameEmissive = queryEmissive() ? ON : OFF;
		return frameEmissive == ON;
	}

	private static synchronized boolean queryEmissive() {
		String name = currentPackName();
		// Keep just the last name; only case-fold it when it changes.
		if (!Objects.equals(name, emissiveName)) {
			emissiveName = name;
			emissive = PackEmissive.supports(name);
		}
		return emissive;
	}

	private static String currentPackName() {
		try {
			if (!packNameKnown) {
				packNameKnown = true;
				Class<?> iris = Class.forName("net.irisshaders.iris.Iris", false, ShaderPipelineCompat.class.getClassLoader());
				packName = MethodHandles.publicLookup().findStatic(iris, "getCurrentPackName", MethodType.methodType(String.class));
			}
			return packName == null ? null : (String) packName.invokeExact();
		} catch (Throwable e) {
			if (!packNameLogged) {
				packNameLogged = true;
				com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Shaders] Cannot read the shader pack name; self-lit marks stay on the lit route", e);
			}
			return null;
		}
	}

	/**
	 * GUI 开着时禁止嵌套 {@code renderLevel}（有没有光影都禁）。
	 * BSL deferred 不是可重入的；点 GPS 地图装定会开 SAT 预览，旧代码会把主画面画黑。
	 */
	public static boolean skipNestedLevelRender() {
		try {
			if (Minecraft.getInstance().screen != null) return true;
		} catch (Throwable ignored) {}
		return false;
	}

	/** 关掉本模组 GUI、回到世界：GL；光影下仍 bind 主 RT（Iris 包装过），绝不绑 0。 */
	public static void restoreAfterGui() {
		restoreGl(true);
		if (packInUse()) {
			bindMain(false);
		} else {
			bindMain(true);
		}
	}

	/**
	 * GUI 还开着（点按钮 / 画 PPI）：只复位 blend/颜色/unpack。
	 * 光影下禁止 {@code setShader} / {@code bindWrite}，否则点一下按钮就把 BSL deferred 程序冲掉。
	 */
	public static void restoreWhileGuiOpen() {
		restoreGuiDrawState();
		try {
			RenderSystem.disableScissor();
		} catch (Throwable ignored) {}
	}

	/** 世界图画完一小块：无光影才改 shader；光影只保证颜色/混合/unpack。 */
	public static void restoreGuiDrawState() {
		try {
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.depthMask(true);
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.disableDepthTest();
			restoreUnpack();
			if (!packInUse()) {
				restoreGl(false);
			}
		} catch (Throwable ignored) {}
	}

	/** 离屏抓帧结束：光影下只 bindWrite 主 RT，绝不绑 FBO 0、不按窗口 resize。GUI 开着不碰 FBO。 */
	public static void restoreAfterOffscreen(Minecraft mc) {
		restoreGl(true);
		if (skipNestedLevelRender()) return;
		if (mc == null) return;
		RenderTarget main = mc.getMainRenderTarget();
		if (main == null) return;
		try {
			main.bindWrite(true);
		} catch (Throwable ignored) {}
	}

	/**
	 * 记下当前 DRAW/READ FBO 和程序。贴图上传、GUI 3D 预览前后成对调用。
	 * 恢复进入时的真实绑定和视口，包括窗口本身已绑定时的 FBO 0。
	 */
	public static void pushPipeline() {
		if (pipeSp + STACK_STRIDE > pipeStack.length) {
			pipeStack = java.util.Arrays.copyOf(pipeStack, pipeStack.length * 2);
		}
		pipeStack[pipeSp++] = currentDrawFbo();
		pipeStack[pipeSp++] = currentReadFbo();
		pipeStack[pipeSp++] = currentProgram();
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEWPORT);
		for (int v : VIEWPORT) pipeStack[pipeSp++] = v;
	}

	public static void popPipeline() {
		if (pipeSp < STACK_STRIDE) return;
		pipeSp -= STACK_STRIDE;
		int i = pipeSp;
		restoreGuiDrawState();
		restoreFramebuffer(pipeStack[i], pipeStack[i + 1]);
		RenderSystem.viewport(pipeStack[i + 3], pipeStack[i + 4], pipeStack[i + 5], pipeStack[i + 6]);
		if (packInUse()) GlStateManager._glUseProgram(pipeStack[i + 2]);
	}

	public static void aroundTextureUpload(Runnable upload) {
		if (upload == null) return;
		pushPipeline();
		try {
			upload.run();
		} finally {
			popPipeline();
		}
	}

	public static void restoreGl(boolean closeScissor) {
		try {
			RenderSystem.depthMask(true);
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.enableCull();
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			if (!packInUse()) {
				RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
			}
			RenderSystem.disableDepthTest();
			restoreUnpack();
			if (closeScissor) {
				RenderSystem.disableScissor();
			}
		} catch (Throwable ignored) {}
	}

	private static void restoreUnpack() {
		GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
		GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
		GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
		GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
	}

	private static void restoreFramebuffer(int draw, int read) {
		try {
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
		} catch (Throwable ignored) {}
	}

	private static void bindMain(boolean setViewport) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null) return;
			RenderTarget main = mc.getMainRenderTarget();
			if (main == null) return;
			main.bindWrite(setViewport);
		} catch (Throwable ignored) {}
	}

	private static synchronized void resolveApi() {
		if (apiKnown) return;
		try {
			bindApi(Class.forName("net.irisshaders.iris.api.v0.IrisApi", false, ShaderPipelineCompat.class.getClassLoader()));
		} catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
			// Installed but incompatible. Callers keep their original, distinct fallbacks.
		}
		apiKnown = true;
	}

	private static void bindApi(Class<?> api) throws ReflectiveOperationException {
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		MethodHandle instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api));
		MethodType flag = MethodType.methodType(boolean.class);
		// Compose () -> boolean once. The accessor still follows the live singleton after reload.
		isPackInUse = MethodHandles.filterReturnValue(instance, lookup.findVirtual(api, "isShaderPackInUse", flag));
		try {
			isShadowPass = MethodHandles.filterReturnValue(instance, lookup.findVirtual(api, "isRenderingShadowPass", flag));
		} catch (NoSuchMethodException | IllegalAccessException ignored) {
			// Older APIs still provide pack detection.
		}
	}

	/** 仅调试 / 抓帧备份用：当前 DRAW FBO。 */
	public static int currentDrawFbo() {
		try {
			return GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		} catch (Throwable t) {
			return 0;
		}
	}

	public static int currentReadFbo() {
		try {
			return GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		} catch (Throwable t) {
			return 0;
		}
	}

	private static int currentProgram() {
		try {
			return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		} catch (Throwable t) {
			return 0;
		}
	}
}
