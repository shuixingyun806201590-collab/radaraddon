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
 * by reflection only (its API's depth texture, its own near and far planes, RenderUtil as 2.4.5 has it); anything not
 * found: no second pass, said once.
 */
public final class DhGroundMeshDh {
	private DhGroundMeshDh() {
	}

	private static boolean looked, broken, framebufferBroken;
	private static String framebufferState = "";
	private static Object proxy;
	private static Method depthId, nearOf, overrideOf, farOf;
	private static Field success, payload;
	private static int fbo, depthRb, fboColour = -1, fboW, fboH;
	/** This frame's DH depth texture and DH's planes (valid after {@link #ready}). */
	static int depthTex;
	static float near, far;
	public static long passes, skipped;
	static String state = "no DH";

	/** DH there and drawing with a depth texture of its own: the second pass is to be drawn this frame. */
	static boolean ready(float partial) {
		if (broken || !net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons")) return false;
		try {
			if (!looked) {
				looked = true;
				ClassLoader l = DhGroundMeshDh.class.getClassLoader();
				proxy = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed", true, l).getField("renderProxy").get(null);
				if (proxy == null) {
					looked = false;
					return false;
				}
				depthId = proxy.getClass().getMethod("getDhDepthTextureId");
				Class<?> util = Class.forName("com.seibel.distanthorizons.core.util.RenderUtil", true, l);
				nearOf = util.getMethod("getNearClipPlaneDistanceInBlocks", float.class);
				overrideOf = util.getMethod("getHeightBasedNearClipOverride");
				farOf = util.getMethod("getFarClipPlaneDistanceInBlocks");
			}
			Object r = depthId.invoke(proxy);
			int id;
			if (r instanceof Integer i) id = i;
			else {
				if (r == null) return false;
				if (success == null) {
					success = r.getClass().getField("success");
					payload = r.getClass().getField("payload");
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
			// (RenderUtil.createLodProjectionMatrix, DH 2.4.5: near, at most 7.5 where the height override is -1; far by its distance)
			float n = (Float) nearOf.invoke(null, partial);
			if ((Float) overrideOf.invoke(null) == -1f) n = Math.min(n, 7.5f);
			depthTex = id;
			near = Math.max(0.01f, n);
			far = Math.max(near + 1, ((Integer) farOf.invoke(null)).floatValue());
			state = "DH's walls under the mesh covered (second pass)";
			return true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			broken = true;
			state = "DH's depth not to be had: " + e;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: Distant Horizons' depth not to be had ({}); its sections are drawn over the mesh as they are", e.toString());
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
		return state + " (" + passes + " passes)" + (framebufferBroken ? "; " + framebufferState : "");
	}
}
