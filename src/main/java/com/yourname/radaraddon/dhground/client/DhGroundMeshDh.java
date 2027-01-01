package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * FAR-MESH with Distant Horizons (Fable 11-24 (2), user 11-24: "DH's underground walls over our mesh"). DH draws its LODs
 * into the frame at the head of the solid chunk layer, after the mesh (AFTER_SKY), keeping its own depth: its sections'
 * walls under the ground then stand over the mesh's sea and ground. After the solid blocks (vanilla's depth there, DH's in
 * its own texture) the mesh is drawn once more, into the frame's colour with a depth of its own, its fragments kept only
 * where DH drew something farther off than the mesh's surface there and no vanilla block is (far_mesh.fsh, FarDh): DH's
 * walls under our ground are covered, DH's own terrain over it and nearer than it kept, vanilla's untouched. DH is reached
 * by reflection only. Projection planes come from the current opaque pass observed by DhGroundDhCoverage, not
 * version-specific RenderUtil methods. Without that observation no old texture is treated as this frame's terrain.
 */
public final class DhGroundMeshDh {
	private DhGroundMeshDh() {
	}

	private static boolean warned, framebufferBroken;
	private static String framebufferState = "";
	private static Object proxy;
	private static Method depthId;
	private static Field renderProxy, success, payload;
	private static Class<?> resultType;
	private static Field configs;
	private static Method graphicsConfig, renderingEnabled, configValue;
	private static boolean configWarned;
	private static Method geometryFar;
	private static boolean geometryWarned;
	private static int fbo, depthRb, fboColour = -1, fboW, fboH;
	/** This frame's DH depth texture and DH's planes (valid after {@link #ready}). */
	static int depthTex;
	static float near, far;
	public static long passes, skipped;
	static String state = "no DH";

	/** Missing frame ownership must fail closed, except when the user explicitly disabled DH rendering. */
	static boolean ownershipRequired() { return renderingEnabled(true); }

    static boolean renderingEnabled(boolean unknown) {
		if (!net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons")) return false;
		try {
			if (configs == null) {
				ClassLoader l = DhGroundMeshDh.class.getClassLoader();
				// Invoke public API interfaces, not a possibly non-public adapter class.
				Method graphics = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig", false, l).getMethod("graphics");
				Method enabled = Class.forName("com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig", false, l).getMethod("renderingEnabled");
				Method value = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue", false, l).getMethod("getValue");
				Field delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed", true, l).getField("configs");
				graphicsConfig = graphics; renderingEnabled = enabled; configValue = value; configs = delayed;
			}
			Object config = configs.get(null);
			if (config == null) return unknown;
			Object graphics = graphicsConfig.invoke(config);
			if (graphics == null) return unknown;
			Object setting = renderingEnabled.invoke(graphics);
			if (setting == null) return unknown;
			Object enabled = configValue.invoke(setting);
			configWarned = false;
			// Null, an unknown value, or incomplete setup is not explicit permission
			// for approximate terrain to fill the actual DH-owned world footprint.
			return enabled instanceof Boolean value ? value : unknown;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			if (!configWarned) {
				configWarned = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: cannot read DH rendering setting ({}); keeping section ownership guard", e.toString());
			}
			return unknown;
		}
	}

	/**
	 * Geometric curve boundary, needed at AFTER_SKY before DH draws this frame.
	 * This estimate is never authority to sample a depth texture or claim world ownership.
	 */
	static float geometryReach() {
		if (!ownershipRequired()) return 0f;
		if (DhGroundDhCoverage.hasFrame()) {
			float captured = DhGroundDhCoverage.farPlane();
			if (Float.isFinite(captured) && captured > 0f) return captured;
		}
		try {
			if (geometryFar == null) {
				ClassLoader l = DhGroundMeshDh.class.getClassLoader();
				geometryFar = Class.forName("com.seibel.distanthorizons.core.util.RenderUtil", true, l)
						.getMethod("getFarClipPlaneDistanceInBlocks");
			}
			// This unchanged method name returns int in 2.4.5 and float in 3.2.
			Object value = geometryFar.invoke(null);
			float reach = value instanceof Number number ? number.floatValue() : 0f;
			if (!Float.isFinite(reach) || reach <= 0f) throw new IllegalStateException("invalid DH geometric reach: " + value);
			geometryWarned = false;
			return reach;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			if (!geometryWarned) {
				geometryWarned = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: DH geometric reach unavailable ({}); curve starts beyond vanilla reach, depth readiness is unchanged", e.toString());
			}
			return 0f;
		}
	}

	/** DH there and drawing with a depth texture of its own: the second pass is to be drawn this frame. */
	static boolean ready(float partial) {
		// The API can retain a valid texture name while DH is disabled, before its
		// current pass, or after a world switch. Never leave those old values public.
		depthTex = 0;
		near = far = 0f;
		if (!net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons")) {
			state = "no DH";
			return false;
		}
		if (!ownershipRequired()) {
			state = "DH rendering explicitly disabled";
			return false;
		}
		if (!DhGroundDhCoverage.hasFrame()) {
			state = "awaiting this camera's opaque DH pass";
			return false;
		}
		float n = DhGroundDhCoverage.nearPlane(), f = DhGroundDhCoverage.farPlane();
		if (!(Float.isFinite(n) && Float.isFinite(f) && n > 0f && f > n)) {
			state = "DH pass has no valid projection planes";
			return false;
		}
		try {
			if (renderProxy == null) {
				ClassLoader l = DhGroundMeshDh.class.getClassLoader();
				renderProxy = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed", true, l).getField("renderProxy");
			}
			Object current = renderProxy.get(null);
			if (current == null) {
				state = "DH render proxy not initialized yet";
				return false;
			}
			if (proxy != current || depthId == null) {
				Method method = current.getClass().getMethod("getDhDepthTextureId");
				proxy = current;
				depthId = method;
			}
			Object r = depthId.invoke(proxy);
			int id;
			if (r instanceof Integer i) id = i;
			else {
				if (r == null) {
					state = "DH there, no depth texture now";
					return false;
				}
				if (resultType != r.getClass()) {
					success = r.getClass().getField("success");
					payload = r.getClass().getField("payload");
					resultType = r.getClass();
				}
				if (!success.getBoolean(r) || !(payload.get(r) instanceof Integer i)) {
					state = "DH there, no depth texture now";
					return false;
				}
				id = i;
			}
			if (id <= 0) {
				state = "DH there, no depth texture now";
				return false;
			}
			depthTex = id;
			near = n;
			far = f;
			warned = false;
			state = "current opaque DH depth and projection available";
			return true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// Late initialization and renderer replacement must be recoverable.
			// In particular, missing old RenderUtil methods cannot disable all later frames.
			proxy = null;
			depthId = null;
			resultType = null;
			success = payload = null;
			state = "DH's depth not to be had: " + e;
			if (!warned) {
				warned = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: Distant Horizons' current depth unavailable ({}); depth comparison skipped until it is available", e.toString());
			}
			return false;
		}
	}

	// Render-thread transaction. Restore the caller's target, not an assumed main framebuffer.
	private static final int[] previousViewport = new int[4];
	private static int previousDraw, previousRead;
	private static boolean inPass;

	/** Draw into the frame's colour with our own depth (cleared); false: not to be had now. */
	static boolean begin() {
		// DH API availability and our vanilla-compatible framebuffer are independent.
		if (framebufferBroken || inPass) return false;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int w = main.width, h = main.height, colour = main.getColorTextureId();
		if (w <= 0 || h <= 0 || colour <= 0) return false;
		previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);
		inPass = true;
		boolean started = false;
		try {
			if (fbo == 0 || w != fboW || h != fboH || colour != fboColour) {
				if (fbo == 0) fbo = GL30.glGenFramebuffers();
				if (depthRb == 0) depthRb = GL30.glGenRenderbuffers();
				if (fbo == 0 || depthRb == 0) throw new IllegalStateException("DH framebuffer allocation failed");
				int previousRb = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
				try {
					GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
					GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT24, w, h);
				} finally {
					GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, previousRb);
				}
				GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
				GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colour, 0);
				GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);
				int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
				if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
					framebufferBroken = true;
					framebufferState = "frame buffer for the second pass incomplete: " + status;
					RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {}", framebufferState);
					return false;
				}
				fboW = w;
				fboH = h;
				fboColour = colour;
			}
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
			// Main colour names can be reused after a world switch or resource reload.
			FarMeshColourTarget.attach(colour);
			GL11.glViewport(0, 0, w, h);
			// glClear obeys the depth write mask and scissor. Restore both and
			// the clear value before returning; do not change RenderSystem caches.
			boolean mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
			boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
			double clear = GL11.glGetDouble(GL11.GL_DEPTH_CLEAR_VALUE);
			try {
				GL11.glDepthMask(true);
				GL11.glDisable(GL11.GL_SCISSOR_TEST);
				GL11.glClearDepth(1.0);
				GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
			} finally {
				GL11.glClearDepth(clear);
				GL11.glDepthMask(mask);
				if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
				else GL11.glDisable(GL11.GL_SCISSOR_TEST);
			}
			started = true;
			return true;
		} catch (RuntimeException ex) {
			framebufferBroken = true;
			framebufferState = "second pass setup failed: " + ex;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {}", framebufferState);
			return false;
		} finally {
			if (!started) end();
		}
	}

	static void releaseWorld() {
		if (inPass) end();
		if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
		if (depthRb != 0) GL30.glDeleteRenderbuffers(depthRb);
		fbo = depthRb = fboW = fboH = depthTex = 0;
		fboColour = -1;
		framebufferBroken = false;
		framebufferState = "";
		proxy = null;
		depthId = null;
	}

	static void end() {
		if (!inPass) return;
		try {
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
			GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
		} finally {
			inPass = false;
		}
	}

	/** The vanilla frame's depth texture (vanilla's blocks there: never drawn over). */
	static int vanillaDepth() {
		return Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
	}

	static String status() {
		return state + " (" + passes + " passes)" + (framebufferBroken ? "; " + framebufferState : "")
			+ "; ownership " + DhGroundDhCoverage.status() + "; atlas " + DhGroundDhCoverageTexture.status();
	}
}

