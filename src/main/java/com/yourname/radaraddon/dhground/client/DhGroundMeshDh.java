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

	private static boolean looked, broken;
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

	/** Draw into the frame's colour with our own depth (cleared); false: not to be had now. */
	static boolean begin() {
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int w = main.width, h = main.height, colour = main.getColorTextureId();
		if (w <= 0 || h <= 0 || colour <= 0) return false;
		if (fbo == 0 || w != fboW || h != fboH || colour != fboColour) {
			if (fbo == 0) fbo = GL30.glGenFramebuffers();
			if (depthRb == 0) depthRb = GL30.glGenRenderbuffers();
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
			GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT24, w, h);
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
			GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colour, 0);
			GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);
			int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
			main.bindWrite(true);
			if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
				broken = true;
				state = "frame buffer for the second pass incomplete: " + status;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {}", state);
				return false;
			}
			fboW = w;
			fboH = h;
			fboColour = colour;
		}
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
		GL11.glViewport(0, 0, w, h);
		GL11.glClearDepth(1.0);
		GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
		return true;
	}

	static void end() {
		Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
	}

	/** The vanilla frame's depth texture (vanilla's blocks there: never drawn over). */
	static int vanillaDepth() {
		return Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
	}

	static String status() {
		return state + " (" + passes + " passes)";
	}
}
