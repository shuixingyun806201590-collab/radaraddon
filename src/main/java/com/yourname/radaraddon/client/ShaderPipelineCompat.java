package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.fml.ModList;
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
public final class ShaderPipelineCompat {

	private static final int STACK_STRIDE = 7;
	private static int[] pipeStack = new int[STACK_STRIDE * 8];
	private static final int[] VIEWPORT = new int[4];
	private static int pipeSp;

	private static boolean irisKnown;
	private static boolean irisLoaded;
	private static boolean apiKnown;
	private static Object irisApi;
	private static java.lang.reflect.Method isPackInUse;
	private static java.lang.reflect.Method isShadowPass;
	private static boolean packNameKnown;
	private static java.lang.reflect.Method packName;
	private static long emissiveChecked;
	private static boolean emissive;
	private static boolean packNameLogged;

	private ShaderPipelineCompat() {}

	public static boolean irisLoaded() {
		if (irisKnown) return irisLoaded;
		irisKnown = true;
		try {
			irisLoaded = ModList.get().isLoaded("oculus") || ModList.get().isLoaded("iris");
		} catch (Throwable t) {
			irisLoaded = false;
		}
		return irisLoaded;
	}

	/** 光影包真正开着（装了 Oculus 但没选包时为 false）。 */
	public static boolean packInUse() {
		if (!irisLoaded()) return false;
		try {
			Object api = irisApi();
			if (api == null || isPackInUse == null) return true;
			Object v = isPackInUse.invoke(api, (Object[]) null);
			return v instanceof Boolean b && b;
		} catch (Throwable t) {
			return true;
		}
	}

	/** Oculus may render the world again for its shadow map. Camera-space effects do not belong there. */
	public static boolean shadowPass() {
		if (!irisLoaded()) return false;
		Object api = irisApi();
		if (api == null || isShadowPass == null) return false;
		try {
			return Boolean.TRUE.equals(isShadowPass.invoke(api, (Object[]) null));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	/**
	 * 当前光影包的不受光程序和色调映射是 {@link PackEmissive} 反推过的那一种（BSL）。
	 * 其他光影包返回 false，自发光内容继续走受光通道。每秒重查一次，换包后跟上。
	 */
	public static boolean emissivePack() {
		if (!packInUse()) return false;
		long now = System.nanoTime();
		if (emissiveChecked != 0L && now - emissiveChecked < 1_000_000_000L) return emissive;
		emissiveChecked = now == 0L ? 1L : now;
		emissive = PackEmissive.supports(currentPackName());
		return emissive;
	}

	private static String currentPackName() {
		try {
			if (!packNameKnown) {
				packNameKnown = true;
				packName = Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPackName");
			}
			return packName == null ? null : (String) packName.invoke(null);
		} catch (ReflectiveOperationException | LinkageError e) {
			if (packName != null || !packNameLogged) {
				packNameLogged = true;
				com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Shaders] Cannot read the shader pack name; self-lit marks stay on the lit route", e);
			}
			packName = null;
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

	private static Object irisApi() {
		if (apiKnown) return irisApi;
		apiKnown = true;
		try {
			Class<?> cls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			irisApi = cls.getMethod("getInstance").invoke(null);
			isPackInUse = cls.getMethod("isShaderPackInUse");
			try {
				isShadowPass = cls.getMethod("isRenderingShadowPass");
			} catch (NoSuchMethodException ignored) {
				// Older APIs still provide pack detection.
			}
		} catch (Throwable t) {
			irisApi = null;
			isPackInUse = null;
		}
		return irisApi;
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
