package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Locale;

/**
 * FAR-MESH-SP-B (PL-025 §8 ②B; card 2026-11-24-farmesh-shaderpack-b): with a shader pack in use (Oculus / Iris) and
 * meshWithShaders = after, the mesh is put into the sky's pixels after the pack's composite. B0 spike (plan card §7):
 * <ol>
 * <li>AFTER_WEATHER: the scene's depth (Iris's depthtex0 is the main target's depth texture) copied into a texture of ours: by
 * AFTER_LEVEL vanilla has cleared it for the hand, and sampling it while the main target is bound to draw into is a feedback
 * loop;</li>
 * <li>AFTER_LEVEL (after Iris's final pass, before the hand and the GUI): the mesh drawn as without a pack (far_mesh, own
 * projection) into a frame buffer of ours (colour + depth), cleared to nothing;</li>
 * <li>then one full-screen pass into the main target: the mesh's colour only where it covers the pixel and the scene's depth and
 * Distant Horizons' depth (Iris keeps it apart: pipeline.getDHCompat().getDepthTex(), by reflection; not there: the scene's
 * alone, said in /radar_farmesh status) are both the far plane.</li>
 * </ol>
 * Clouds (Fable 11-24, b+c, approximate): the pack's clouds are in its colour only, not in any depth. meshShaderClouds: cover (the
 * mesh over them), horizon (only below the geometric horizon, ⑨'s dip), blend (default: no cut; where the picture is white or
 * grey and bright like a cloud, not blue like the sky, the picture kept in proportion, told more readily over the horizon). meshShaderBrightness / meshShaderSaturation tint the mesh (the composite
 * is after the pack's tone mapping; left at 1 until the user has looked).
 * <p>
 * Rules (client/ShaderPipelineCompat): frame buffer 0 never bound, the main target never resized, every binding and switch
 * read back from GL and put back; nothing in the shadow pass. A reflection failing only drops to the plainer way, never throws.
 * Client render thread only.
 */
public final class DhGroundMeshAfterPack {
	private DhGroundMeshAfterPack() {
	}

	static long frames, shadowSkips, copies;
	private static int fbo, colourTex, depthRb, sceneCopy, picCopy, w, h, sceneW, sceneH, picW, picH;
	private static int uFogSky;
	private static int program, vao, uMesh, uScene, uDh, uPic, uHasDh, uClouds, uInv, uDip, uSky, uTint, uPrimed, uPackFog, uEdgeFar, uEdgeReach;
	/** This frame's mesh was drawn against the depth prime (the unified composite's per-pixel decision): no sky-only test after. */
	private static boolean primed;
	static long primes;
	private static boolean broken, sceneFresh;
	/** What the last frame used for "is it sky": "scene+DH", or "scene only (why)". */
	static String depthWay = "-";

	// ---- Iris by reflection
	private static Object api;
	private static java.lang.reflect.Method shadow;
	private static boolean apiTried;

	static boolean shadowPass() {
		if (!apiTried) {
			apiTried = true;
			try {
				Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				api = c.getMethod("getInstance").invoke(null);
				shadow = c.getMethod("isRenderingShadowPass");
			} catch (Throwable t) {
				shadow = null;
			}
		}
		try {
			return shadow != null && Boolean.TRUE.equals(shadow.invoke(api));
		} catch (Throwable t) {
			return false;
		}
	}

	/** Iris's DH depth texture, or 0 with depthWay saying why not. */
	private static int dhDepth() {
		if (!net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons")) {
			depthWay = "scene only (no Distant Horizons)";
			return 0;
		}
		try {
			Object pm = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
			Object p = pm.getClass().getMethod("getPipelineNullable").invoke(pm);
			if (p == null) {
				depthWay = "scene only (no pipeline)";
				return 0;
			}
			Object dh = p.getClass().getMethod("getDHCompat").invoke(p);
			if (dh == null) {
				depthWay = "scene only (the pack has no DH support)";
				return 0;
			}
			Object t = dh.getClass().getMethod("getDepthTex").invoke(dh);
			if (t instanceof Integer i && i > 0 && GL11.glIsTexture(i)) {
				depthWay = "scene+DH";
				return i;
			}
			depthWay = "scene only (no DH depth texture)";
			return 0;
		} catch (Throwable t) {
			depthWay = "scene only (Iris has no DH depth here: " + t.getClass().getSimpleName() + ")";
			return 0;
		}
	}

	// ---- 1. AFTER_WEATHER: the scene's depth kept
	static void keepDepth() {
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		int tex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		try {
			if (sceneCopy == 0) sceneCopy = GL11.glGenTextures();
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
			if (main.width != sceneW || main.height != sceneH) {
				sceneW = main.width;
				sceneH = main.height;
				GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, sceneW, sceneH, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (FloatBuffer) null);
				nearest();
			}
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
			GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, sceneW, sceneH);
			sceneFresh = true;
			copies++;
		} finally {
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex0);
			GL13.glActiveTexture(active);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
		}
	}

	private static void nearest() {
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL13.GL_CLAMP_TO_EDGE);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL13.GL_CLAMP_TO_EDGE);
	}

	// ---- 2. AFTER_LEVEL: our frame buffer bound for the mesh
	private static final DhGroundGlState STATE = new DhGroundGlState();

	/**
	 * The GL state saved (one batch), our frame buffer (made, or remade at the main target's size) bound and cleared, the mesh's
	 * draw state set. False: nothing to draw into (end() is not called, the state is already put back).
	 */
	static boolean begin() {
		if (broken || !sceneFresh) return false;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		STATE.save();
		if (fbo == 0 || main.width != w || main.height != h) {
			w = main.width;
			h = main.height;
			if (fbo == 0) {
				fbo = GL30.glGenFramebuffers();
				colourTex = GL11.glGenTextures();
				depthRb = GL30.glGenRenderbuffers();
			}
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
			nearest();
			int rb = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
			GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT32F, w, h);
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, rb);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colourTex, 0);
			GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);
			int st = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
			if (st != GL30.GL_FRAMEBUFFER_COMPLETE) {
				broken = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH with a shader pack: our frame buffer is not complete (0x{}); the mesh is not drawn with the pack", Integer.toHexString(st));
				STATE.restore();
				return false;
			}
		}
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
		GL11.glViewport(0, 0, w, h);
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
		GL11.glDepthMask(true);
		GL11.glColorMask(true, true, true, true);
		GL11.glClearColor(0, 0, 0, 0);
		GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
		// (the mesh drawn with the usual depth test, all colours written (through RenderSystem, so its cache agrees: Iris's write
		// lock puts back what is cached at apply()), and none of what another renderer may leave on that would drop its
		// triangles: clip distances its vertex shader does not write, rasterizer discard; all put back in end())
		GL11.glDepthFunc(GL11.GL_LEQUAL);
		com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, true, true);
		for (int c = 0; c < 8; c++) if ((STATE.clipBits & 1 << c) != 0) GL11.glDisable(GL30.GL_CLIP_DISTANCE0 + c);
		if (STATE.rasterDiscard) GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
		queryBegin();
		return true;
	}

	// ---- 3. the mesh put into the main target's sky pixels
	/**
	 * After the mesh is drawn into our frame buffer: the full-screen pass into the main target, then the state saved in begin()
	 * put back. `view`/`proj`: the camera's as kept at AFTER_WEATHER, for each pixel's way up or down; `dip`: radians the
	 * geometric horizon lies below level (⑨); `sky`: the sky's base colour (for blend).
	 */
	/**
	 * Unified composite with a shader pack (0.1.6.9, user: the mesh under a pack): after begin(), before the tiles, the scene's
	 * depth kept at AFTER_WEATHER (the pack's gbuffer depth, its translucent water in it) and Iris's DH depth, less the bias, into
	 * our depth (DhGroundComposite.prime, far_cover.glsl): the tiles then kept only where nearer, as without a pack, and the
	 * full-screen pass no longer limited to the sky's pixels. Our frame buffer stays bound; false: not primed (the old way).
	 */
	static boolean prime(float meshNear, float meshFar, Matrix4f view, boolean dhReady, float dhNear, float dhFar) {
		if (broken || !sceneFresh || sceneCopy == 0 || !DhGroundComposite.primeReady()) return false;
		int dh = dhReady ? dhDepth() : 0;
		float m22 = KEPT_PROJ.m22(), m32 = KEPT_PROJ.m32();
		org.joml.Vector3f up = view.transformDirection(new org.joml.Vector3f(0, 1, 0));
		DhGroundComposite.emptyGap = 1e-5f;
		try {
			DhGroundComposite.prime(sceneCopy, m32 / (m22 - 1f), m32 / (m22 + 1f), KEPT_PROJ.m00(), KEPT_PROJ.m11(), dh, dhNear, dhFar, meshNear, meshFar, up.x, up.y, up.z, false);
		} finally {
			DhGroundComposite.emptyGap = 0f;
		}
		// (begin()'s draw state for the tiles back: depth test LEQUAL with writes, all colours)
		GL11.glEnable(GL11.GL_DEPTH_TEST);
		GL11.glDepthMask(true);
		GL11.glDepthFunc(GL11.GL_LEQUAL);
		com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, true, true);
		primed = true;
		primes++;
		return true;
	}

	static void end(Matrix4f view, Matrix4f proj, double dip, float[] sky) {
		frames++;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int dh = 0, dhCompare = GL11.GL_NONE;
		try {
			if (!ready()) return;
			String clouds = DhGroundConfig.meshShaderClouds();
			int mode = "cover".equals(clouds) ? 0 : "horizon".equals(clouds) ? 1 : 2;
			// (blend reads the picture: its copy, taken in light() before anything of ours was drawn)
			dh = dhDepth();
			if (diagNow) {
				lastDiagAt = System.nanoTime();
				diag(dh);
			}
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
			GL11.glViewport(0, 0, main.width, main.height);
			GL11.glDisable(GL11.GL_BLEND);
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDepthMask(false);
			GL20.glUseProgram(program);
			GL30.glBindVertexArray(vao);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
			GL13.glActiveTexture(GL13.GL_TEXTURE1);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
			GL13.glActiveTexture(GL13.GL_TEXTURE2);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, dh > 0 ? dh : sceneCopy);
			if (dh > 0) {
				dhCompare = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
				if (dhCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
			}
			GL13.glActiveTexture(GL13.GL_TEXTURE3);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, mode == 2 ? picCopy : colourTex);
			GL13.glActiveTexture(GL13.GL_TEXTURE4);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, fogTex != 0 ? fogTex : colourTex);
			GL20.glUniform1i(uMesh, 0);
			GL20.glUniform1i(uScene, 1);
			GL20.glUniform1i(uDh, 2);
			GL20.glUniform1i(uPic, 3);
			GL20.glUniform1i(uFogSky, 4);
			GL20.glUniform1i(uHasDh, dh > 0 ? 1 : 0);
			GL20.glUniform1i(uPrimed, primed ? 1 : 0);
			GL20.glUniform1i(uClouds, mode);
			INV.set(proj).mul(view).invert().get(MATRIX);
			GL20.glUniformMatrix4fv(uInv, false, MATRIX);
			GL20.glUniform1f(uDip, (float) dip);
			GL20.glUniform3f(uSky, sky[0], sky[1], sky[2]);
			// (0.1.6.9, bench D 11-25, BSL 8.4.02.2 against the pack's own terrain at the border: at noon the mesh matched (0.975 /
			// 0.974); at dusk its saturation was 0.456 of the pack's, at midnight and in rain its brightness 0.80, in rain its
			// saturation 1.23. Brought to the pack's by how much of each the frame has: the sunset's glow, the night, the rain)
			float toneB = 1f, toneS = 1f, hazeDensity = 1f, hazeExp = 1.6f, hazeHeight = 64f, hazeMost = 0f;
			net.minecraft.client.multiplayer.ClientLevel lv = Minecraft.getInstance().level;
			if (lv != null && DhGroundConfig.meshShaderWeatherTone()) {
				float pt = Minecraft.getInstance().getFrameTime(), rain = lv.getRainLevel(pt);
				double sunY = Math.cos(2 * Math.PI * lv.getTimeOfDay(pt));
				float night = (float) Math.max(0, Math.min(1, (-sunY - 0.05) / 0.25));
				toneB = 1f + 0.256f * Math.max(night, rain);
				// (the pack's haze: its "clear day" from the sun's height and the rain, as BSL has them)
				float sunVis = (float) Math.max(0, Math.min(0.1, sunY + 0.05)) * 10f, clear = sunVis * (1 - rain);
				hazeDensity = (1f + 0.5f * rain) / (0.25f + 0.75f * clear);
				hazeExp = 1.25f + 0.35f * clear;
				hazeHeight = (float) Math.max(8, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y - lv.getSeaLevel());
				hazeMost = (float) DhGroundConfig.meshShaderHaze();
				// (bench B 11-25, the same build in a game: with the saturation raised in the sunset's glow the far band came out a
				// bright yellow against the pack's orange haze: a hue apart, not too little colour; the dusk left as it was)
				toneS = 1f - 0.188f * rain;
			}
			// (the scene's depth at 96 blocks, by the projection kept with the depth: nearer things are not the border)
			GL20.glUniform1f(uEdgeFar, (-KEPT_PROJ.m22() + KEPT_PROJ.m32() / 96f) * 0.5f + 0.5f);
			GL20.glUniform1f(uEdgeReach, (float) DhGroundConfig.meshShaderEdgeBlur());
			GL20.glUniform4f(uPackFog, hazeDensity, hazeExp, hazeHeight, mode == 2 ? hazeMost : 0f);
			GL20.glUniform4f(uTint, (float) DhGroundConfig.meshShaderBrightness() * toneB, (float) DhGroundConfig.meshShaderSaturation() * toneS, (float) DhGroundConfig.meshShaderContrast(), (float) DhGroundConfig.meshShaderWarmth());
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			if (dh > 0 && dhCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, dhCompare);
		} finally {
			sceneFresh = false;
			primed = false;
			STATE.restore();
		}
	}

	private static final Matrix4f INV = new Matrix4f();
	private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

	// ---- the camera as it was for the level (Fable 11-24: not made up without the view bobbing): kept at AFTER_WEATHER, used at
	// AFTER_LEVEL, whose event's pose is not the camera's any more (bench spb6-diag: no fragment drawn with it)
	private static final Matrix4f KEPT_VIEW = new Matrix4f(), KEPT_PROJ = new Matrix4f();

	static void keepView(Matrix4f pose, Matrix4f projection) {
		KEPT_VIEW.set(pose);
		KEPT_PROJ.set(projection);
	}

	static Matrix4f view() {
		return KEPT_VIEW;
	}

	static Matrix4f projection() {
		return KEPT_PROJ;
	}

	/** The pack turned off, or meshWithShaders: our frame buffer, textures and program let go (made again when next wanted). */
	static void release() {
		if (fbo == 0 && sceneCopy == 0 && program == 0 && picCopy == 0 && query == 0) return;
		if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
		if (colourTex != 0) GL11.glDeleteTextures(colourTex);
		if (depthRb != 0) GL30.glDeleteRenderbuffers(depthRb);
		if (sceneCopy != 0) GL11.glDeleteTextures(sceneCopy);
		if (picCopy != 0) GL11.glDeleteTextures(picCopy);
		if (program != 0) GL20.glDeleteProgram(program);
		if (vao != 0) GL30.glDeleteVertexArrays(vao);
		if (query != 0) GL15.glDeleteQueries(query);
		if (fogFbo != 0) GL30.glDeleteFramebuffers(fogFbo);
		if (fogTex != 0) GL11.glDeleteTextures(fogTex);
		if (fogProgram != 0) GL20.glDeleteProgram(fogProgram);
		fogFbo = fogTex = fogProgram = 0;
		fogFresh = false;
		fbo = colourTex = depthRb = sceneCopy = picCopy = program = vao = query = 0;
		w = h = sceneW = sceneH = picW = picH = 0;
		sceneFresh = false;
		released++;
	}

	static long released;

	// ---- SP-B lighting (Fable 11-24: "lit like the pack", no jump in look next to what the pack draws)
	private static int fogFbo, fogTex, fogProgram, uFogPic, uFogPts, uFogCount, uFogFallback, uFogKeep;
	private static boolean fogFresh;
	private static final float[] PTS = new float[16];
	static String lightWay = "-";

	/**
	 * Before the tiles (our frame buffer bound): the picture copied; the sky's colour taken from it just over the horizon (8
	 * places across the screen, the two brightest left out: the sun's disc, a cloud), into a 1 x 1 texture blended with the last
	 * frames' (smooth in time, no read-back); the shader set to FarMode 1 with the sun's way (view space) and colour, and the
	 * sky's texture on Sampler2. Our frame buffer bound again after.
	 */
	static void light(net.minecraft.client.renderer.ShaderInstance sh, Matrix4f view, Matrix4f proj, double dip, net.minecraft.client.multiplayer.ClientLevel l, float partial, float[] fallback) {
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		copyPicture(main);
		int n = horizonPoints(view, proj, dip);
		if (fogReady()) {
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fogFbo);
			GL11.glViewport(0, 0, 1, 1);
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glEnable(GL11.GL_BLEND);
			org.lwjgl.opengl.GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
			GL20.glUseProgram(fogProgram);
			GL30.glBindVertexArray(vao);
			GL13.glActiveTexture(GL13.GL_TEXTURE3);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, picCopy);
			GL20.glUniform1i(uFogPic, 3);
			GL20.glUniform2fv(uFogPts, PTS);
			GL20.glUniform1i(uFogCount, n);
			GL20.glUniform3f(uFogFallback, fallback[0], fallback[1], fallback[2]);
			GL20.glUniform1f(uFogKeep, fogFresh ? 0.12f : 1f);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			fogFresh = true;
			GL11.glDisable(GL11.GL_BLEND);
			GL20.glUseProgram(0);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			GL11.glViewport(0, 0, w, h);
			GL11.glEnable(GL11.GL_DEPTH_TEST);
		}
		// the sun: vanilla's sky turns about x by the day's angle after a quarter turn about y: at noon straight up, rising in +x
		double th = 2 * Math.PI * l.getTimeOfDay(partial);
		org.joml.Vector3f sun = new org.joml.Vector3f((float) -Math.sin(th), (float) Math.cos(th), 0f);
		view.transformDirection(sun).normalize();
		// (Fable 11-24: sunset darker and warmer than noon, not overcast: the sun stays up to the horizon, warm, less dimmed)
		float up = (float) Math.cos(th), day = smooth(-0.12f, 0.12f, up), warm = 1f - smooth(0.0f, 0.4f, up);
		float rain = Math.max(l.getRainLevel(partial), l.getThunderLevel(partial));
		// (the sun fades with its height and the rain, down to a floor by day: overcast is still lit, just softly)
		float sunUp = day * Math.max(0.25f, 1f - 0.65f * rain);
		// (bench spb11: 0.85 sun + 0.62 sky blew sand out to white; about 1 together at noon)
		float k = (float) DhGroundConfig.meshShaderSun() * sunUp * (1f - 0.2f * warm);
		sh.safeGetUniform("FarMode").set(1f);
		sh.safeGetUniform("SunDir").set(sun.x, sun.y, sun.z);
		sh.safeGetUniform("SunColour").set(k, k * (0.97f - warm * 0.22f), k * (0.92f - warm * 0.40f));
		float a = (float) DhGroundConfig.meshShaderSky(), f = (float) DhGroundConfig.meshShaderFloor();
		sh.safeGetUniform("Ambient").set(a, a, a * 1.08f);
		sh.safeGetUniform("AmbientFloor").set(f, f * 0.95f, f * 0.88f);
		com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(2, fogTex != 0 ? fogTex : 0);
		lightWay = String.format(Locale.ROOT, "sun up %.2f, day %.2f, warm %.2f, sky from %d of 8 places", up, day, warm, n);
	}

	private static float smooth(float a, float b, float x) {
		float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	/** Up to 8 places (uv, in PTS) across the screen where the way is 1 degree over the horizon; how many there are. */
	private static int horizonPoints(Matrix4f view, Matrix4f proj, double dip) {
		INV.set(proj).mul(view).invert();
		double target = -dip + Math.toRadians(1);
		int n = 0;
		for (int i = 0; i < 8; i++) {
			float x = -0.875f + 0.25f * i;
			double lo = -1, hi = 1;
			if (elevation(x, (float) lo) > target || elevation(x, (float) hi) < target) continue;
			for (int it = 0; it < 12; it++) {
				double mid = (lo + hi) / 2;
				if (elevation(x, (float) mid) < target) lo = mid;
				else hi = mid;
			}
			PTS[2 * n] = x * 0.5f + 0.5f;
			PTS[2 * n + 1] = (float) ((lo + hi) / 2) * 0.5f + 0.5f;
			n++;
		}
		return n;
	}

	private static final org.joml.Vector4f RAY = new org.joml.Vector4f();

	private static double elevation(float x, float y) {
		INV.transform(RAY.set(x, y, 1f, 1f));
		double len = Math.sqrt(RAY.x * RAY.x + RAY.y * RAY.y + RAY.z * RAY.z);
		return Math.asin(Math.max(-1, Math.min(1, RAY.y / len)));
	}

	private static final String FOG_FSH = """
			#version 150
			out vec4 o;
			uniform sampler2D Pic; uniform vec2 Pts[8]; uniform int Count; uniform vec3 Fallback; uniform float Keep;
			float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
			void main() {
			    vec3 c[8]; float l[8];
			    int b1 = -1, b2 = -1;
			    for (int i = 0; i < Count; i++) {
			        c[i] = texture(Pic, Pts[i]).rgb; l[i] = lum(c[i]);
			        if (b1 < 0 || l[i] > l[b1]) { b2 = b1; b1 = i; } else if (b2 < 0 || l[i] > l[b2]) b2 = i;
			    }
			    vec3 sum = vec3(0.0); float k = 0.0;
			    for (int i = 0; i < Count; i++) if (Count < 5 || (i != b1 && i != b2)) { sum += c[i]; k += 1.0; }
			    o = vec4(k > 0.0 ? sum / k : Fallback, Keep);
			}
			""";

	private static boolean fogReady() {
		if (fogProgram != 0) return true;
		if (broken) return false;
		try {
			if (!ready()) return false;
			int vs = shader(GL20.GL_VERTEX_SHADER, VSH), fs = shader(GL20.GL_FRAGMENT_SHADER, FOG_FSH);
			int p = GL20.glCreateProgram();
			GL20.glAttachShader(p, vs);
			GL20.glAttachShader(p, fs);
			GL20.glLinkProgram(p);
			GL20.glDeleteShader(vs);
			GL20.glDeleteShader(fs);
			if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("link: " + GL20.glGetProgramInfoLog(p));
			uFogPic = GL20.glGetUniformLocation(p, "Pic");
			uFogPts = GL20.glGetUniformLocation(p, "Pts");
			uFogCount = GL20.glGetUniformLocation(p, "Count");
			uFogFallback = GL20.glGetUniformLocation(p, "Fallback");
			uFogKeep = GL20.glGetUniformLocation(p, "Keep");
			fogTex = GL11.glGenTextures();
			GL13.glActiveTexture(GL13.GL_TEXTURE3);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, fogTex);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, 1, 1, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (FloatBuffer) null);
			nearest();
			fogFbo = GL30.glGenFramebuffers();
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fogFbo);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, fogTex, 0);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			fogProgram = p;
			fogFresh = false;
			return true;
		} catch (Throwable t) {
			broken = true;
			RadarAddonMod.LOGGER.error("[DhGround] FAR-MESH with a shader pack: the sky colour shader failed; the mesh is not drawn with the pack", t);
			return false;
		}
	}

	private static final int DIAG_EVERY = 120;
	private static long lastDiagAt;
	private static int tilesDrawn, fboAfterTiles;

	/** Right after the tiles are drawn: how many parts, and (diagnostics on) the frame buffer bound then. */
	static void afterTiles(int drawn) {
		tilesDrawn = drawn;
		if (diagNow) fboAfterTiles = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		if (querying) {
			querying = false;
			GL15.glEndQuery(GL15.GL_SAMPLES_PASSED);
			samples = GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT);
		}
	}
	static String lastDiag = "-", lastBoundary = "-";
	private static final int NEAR = 8;

	/**
	 * Fable 11-24, the look matched by numbers: the mean colour of the pack's own far ground (Distant Horizons' terrain, as the
	 * picture has it before our pass) within NEAR pixels of the mesh, against the mean colour of the mesh within NEAR pixels of
	 * it (our frame buffer, before the tone), as luminance, saturation and hue: "target L S H | mesh L S H | dL% dH".
	 */
	private static String boundary(ByteBuffer col, FloatBuffer sc, FloatBuffer dd, ByteBuffer pic) {
		double[] tg = new double[4], ms = new double[4];
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int i = y * w + x;
			boolean isMesh = (col.get(i * 4 + 3) & 0xFF) >= 128 && sc.get(i) >= 0.99999f && dd.get(i) >= 0.99999f;
			boolean isDh = dd.get(i) < 0.99999f && sc.get(i) >= 0.99999f;
			if (!isMesh && !isDh) continue;
			boolean near = false;
			for (int k = 1; k <= NEAR && !near; k++) for (int[] o : DIRS) {
				int xx = x + o[0] * k, yy = y + o[1] * k;
				if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
				int j = yy * w + xx;
				boolean other = isMesh ? dd.get(j) < 0.99999f && sc.get(j) >= 0.99999f : (col.get(j * 4 + 3) & 0xFF) >= 128 && sc.get(j) >= 0.99999f && dd.get(j) >= 0.99999f;
				if (other) {
					near = true;
					break;
				}
			}
			if (!near) continue;
			ByteBuffer from = isMesh ? col : pic;
			double[] to = isMesh ? ms : tg;
			to[0] += (from.get(i * 4) & 0xFF) / 255.0;
			to[1] += (from.get(i * 4 + 1) & 0xFF) / 255.0;
			to[2] += (from.get(i * 4 + 2) & 0xFF) / 255.0;
			to[3]++;
		}
		if (tg[3] < 50 || ms[3] < 50) return String.format(Locale.ROOT, "too few (%d / %d)", (int) tg[3], (int) ms[3]);
		double[] a = lsh(tg[0] / tg[3], tg[1] / tg[3], tg[2] / tg[3]), b = lsh(ms[0] / ms[3], ms[1] / ms[3], ms[2] / ms[3]);
		double dHue = Math.abs(a[2] - b[2]);
		if (dHue > 180) dHue = 360 - dHue;
		return String.format(Locale.ROOT, "target L %.3f S %.2f H %.0f | mesh L %.3f S %.2f H %.0f | dL %+.0f%% dH %.0f (%d / %d px)", a[0], a[1], a[2], b[0], b[1], b[2], 100 * (b[0] - a[0]) / Math.max(1e-3, a[0]), dHue, (int) tg[3], (int) ms[3]);
	}

	private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	/** Luminance, saturation (HSV) and hue (degrees) of an sRGB colour (0..1). */
	private static double[] lsh(double r, double g, double b) {
		double hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b)), c = hi - lo, hue = 0;
		if (c > 1e-6) {
			if (hi == r) hue = 60 * (((g - b) / c) % 6);
			else if (hi == g) hue = 60 * ((b - r) / c + 2);
			else hue = 60 * ((r - g) / c + 4);
		}
		if (hue < 0) hue += 360;
		return new double[] {0.2126 * r + 0.7152 * g + 0.0722 * b, hi <= 0 ? 0 : c / hi, hue};
	}
	private static int dumped;

	/** Evidence (every DIAG_EVERY frames, in the log and status): shares of the picture the mesh covers, the scene's depth and DH's are far, and all three. */
	private static void diag(int dh) {
		int n = w * h;
		if (n <= 0 || sceneW != w || sceneH != h) return;
		ByteBuffer col = BufferUtils.createByteBuffer(n * 4);
		FloatBuffer sc = BufferUtils.createFloatBuffer(n), dd = dh > 0 ? BufferUtils.createFloatBuffer(n) : null;
		int pack = GL11.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING), align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, 0);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
		GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, col);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
		GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, sc);
		if (dd != null) {
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, dh);
			int dw = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), dht = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			if (dw == w && dht == h) GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, dd);
			else dd = null;
		}
		ByteBuffer picBuf = null;
		if (picCopy != 0 && picW == w && picH == h) {
			picBuf = BufferUtils.createByteBuffer(n * 4);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, picCopy);
			GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, picBuf);
		}
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, pack);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
		int mesh = 0, far = 0, dhFar = 0, all = 0;
		for (int i = 0; i < n; i++) {
			boolean m = (col.get(i * 4 + 3) & 0xFF) >= 128, s = sc.get(i) >= 0.99999f, d = dd == null || dd.get(i) >= 0.99999f;
			if (m) mesh++;
			if (s) far++;
			if (d) dhFar++;
			if (m && s && d) all++;
		}
		// (bench: our frame buffer as drawn, before the composite, up to 12, numbered (the log line says which): is a look in the picture ours or put on after)
		if (dumped < 12 && mesh > n / 4) {
			dumped++;
			try (com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(w, h, false)) {
				for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
					int i = (y * w + x) * 4;
					img.setPixelRGBA(x, h - 1 - y, (col.get(i) & 0xFF) | (col.get(i + 1) & 0xFF) << 8 | (col.get(i + 2) & 0xFF) << 16 | 0xFF << 24);
				}
				img.writeToFile(Minecraft.getInstance().gameDirectory.toPath().resolve("farmesh-diag-mesh-" + dumped + ".png"));
				if (picCopy != 0 && picW == w && picH == h) {
					ByteBuffer pic = BufferUtils.createByteBuffer(n * 4);
					GL13.glActiveTexture(GL13.GL_TEXTURE0);
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, picCopy);
					GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pic);
					for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
						int i = (y * w + x) * 4;
						img.setPixelRGBA(x, h - 1 - y, (pic.get(i) & 0xFF) | (pic.get(i + 1) & 0xFF) << 8 | (pic.get(i + 2) & 0xFF) << 16 | 0xFF << 24);
					}
					img.writeToFile(Minecraft.getInstance().gameDirectory.toPath().resolve("farmesh-diag-pic-" + dumped + ".png"));
				}
			} catch (Exception ex) {
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH with the pack: diagnostics picture not written", ex);
			}
		}
		lastBoundary = picBuf == null || dd == null ? "-" : boundary(col, sc, dd, picBuf);
		RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH with the pack: BOUNDARY {}", lastBoundary);
		lastDiag = String.format(Locale.ROOT, "samples passed %d, parts drawn %d, frame buffer after them %d (ours %d), mesh covers %.1f%%, scene far %.1f%%, DH far %s, all three %.1f%%", samples, tilesDrawn, fboAfterTiles, fbo, 100.0 * mesh / n, 100.0 * far / n, dd == null ? "-" : String.format(Locale.ROOT, "%.1f%%", 100.0 * dhFar / n), 100.0 * all / n);
		RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH with the pack: {} (picture {})", lastDiag, dumped);
	}

	// ---- the tiles: Iris locks colour and depth writes for every shader not its own while its pipeline runs
	// (MixinShaderInstance: DepthColorStorage.disableDepthColor() in apply(), unlocked in clear()); bench spb-diag 11-24:
	// drawWithShader drew 0 % into our frame buffer. So: apply(), the lock lifted (by reflection), draw, clear().
	private static java.lang.reflect.Method unlock;
	private static boolean unlockTried;
	static String lockWay = "-";

	/** One tile part into our frame buffer (bound): as VertexBuffer.drawWithShader, with Iris's write lock lifted. */
	static void draw(com.mojang.blaze3d.vertex.VertexBuffer buffer, Matrix4f mv, Matrix4f proj, net.minecraft.client.renderer.ShaderInstance shader) {
		for (int i = 0; i < 3; i++) shader.setSampler("Sampler" + i, com.mojang.blaze3d.systems.RenderSystem.getShaderTexture(i));
		if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(mv);
		if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(proj);
		shader.apply();
		if (!unlockTried) {
			unlockTried = true;
			try {
				unlock = Class.forName("net.irisshaders.iris.gl.blending.DepthColorStorage").getMethod("unlockDepthColor");
				lockWay = "Iris write lock lifted";
			} catch (Throwable t) {
				unlock = null;
				lockWay = "no Iris write lock found (" + t.getClass().getSimpleName() + ")";
			}
		}
		if (unlock != null) {
			try {
				unlock.invoke(null);
			} catch (Throwable t) {
				unlock = null;
				lockWay = "Iris write lock could not be lifted (" + t.getClass().getSimpleName() + ")";
			}
		}
		// (whatever the unlock put back from the cache: writes on as set for the mesh; begin()'s state put back in end())
		GL11.glColorMask(true, true, true, true);
		GL11.glDepthMask(true);
		GL11.glEnable(GL11.GL_DEPTH_TEST);
		GL11.glDepthFunc(GL11.GL_LEQUAL);
		buffer.draw();
		shader.clear();
	}

	// (evidence: an occlusion query over the tiles on the frames the diagnostics are taken)
	private static int query;
	private static boolean diagNow, querying;
	private static long samples = -1;

	private static void queryBegin() {
		// (evidence only with meshShaderDiag on (off by default, Fable 11-24): read-backs stall the GPU)
		diagNow = DhGroundConfig.meshShaderDiag() && System.nanoTime() - lastDiagAt > 4_000_000_000L;
		if (!diagNow) return;
		if (query == 0) query = GL15.glGenQueries();
		GL15.glBeginQuery(GL15.GL_SAMPLES_PASSED, query);
		querying = true;
	}


	private static void copyPicture(RenderTarget main) {
		GL13.glActiveTexture(GL13.GL_TEXTURE3);
		if (picCopy == 0) picCopy = GL11.glGenTextures();
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, picCopy);
		if (main.width != picW || main.height != picH) {
			picW = main.width;
			picH = main.height;
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, picW, picH, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
			nearest();
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, picW, picH);
	}

	private static void set(int cap, boolean on) {
		if (on) GL11.glEnable(cap);
		else GL11.glDisable(cap);
	}

	private static final String VSH = "#version 150\nout vec2 uv;\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);uv=p;gl_Position=vec4(p*2.0-1.0,0.0,1.0);}\n";
	// (Clouds 0 cover, 1 horizon, 2 blend; Inv: inverse of projection x camera rotation; Dip: the horizon's dip, radians)
	private static final String FSH = """
			#version 150
			in vec2 uv;
			out vec4 o;
			uniform sampler2D Mesh; uniform sampler2D Scene; uniform sampler2D Dh; uniform sampler2D Pic; uniform sampler2D FogSky;
			uniform int HasDh; uniform int Primed; uniform int Clouds; uniform mat4 Inv; uniform float Dip; uniform vec3 Sky; uniform vec4 Tint; uniform vec4 PackFog; uniform float EdgeFar; uniform float EdgeReach;
			float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
			// (the border's blur from the pack's side too, user 11-25: a mesh pixel elsewhere on the screen as this pass shows
			// it, without the clouds' part: its tone and the pack's haze by its own dip)
			vec3 meshShown(vec2 p) {
			    vec3 q = (texture(Mesh, p).rgb - 0.5) * Tint.z + 0.5;
			    q = mix(vec3(lum(q)), q, Tint.y);
			    q = max(q * vec3(1.0 + Tint.w, 1.0, 1.0 - Tint.w) * Tint.x, 0.0);
			    vec4 pp = Inv * vec4(p * 2.0 - 1.0, 1.0, 1.0);
			    float e = asin(clamp(normalize(pp.xyz / pp.w).y, -1.0, 1.0));
			    float hf = e < -0.0005 ? min(PackFog.z / tan(-e), 60000.0) : 60000.0;
			    float x = hf / 1024.0 * PackFog.x;
			    x = min(x, (x - 0.8) * 0.25 + 0.8);
			    return mix(q, texture(Pic, p).rgb, min(1.0 - exp(-2.0 * pow(max(x, 0.0), PackFog.y)), PackFog.w));
			}
			// (is the mesh shown at p: drawn there, and the pack and Distant Horizons drew nothing)
			bool meshAt(vec2 p) {
			    return p.x >= 0.0 && p.x <= 1.0 && p.y >= 0.0 && p.y <= 1.0 && texture(Mesh, p).a >= 0.5
			        && texture(Scene, p).r >= 0.99999 && !(HasDh == 1 && texture(Dh, p).r < 0.99999);
			}
			void main() {
			    vec4 m = texture(Mesh, uv);
			    // (unified composite: primed, the mesh is already only where it is nearer than the scene and DH, per pixel; not
			    // primed, as before: only where both are the far plane, the sky's pixels)
			    float sdHere = texture(Scene, uv).r;
			    bool dhHere = HasDh == 1 && texture(Dh, uv).r < 0.99999;
			    if (m.a < 0.5 || (Primed == 0 && (sdHere < 0.99999 || dhHere))) {
			        // (bench B 11-25: blurred on the mesh's side alone the border stayed half a step however wide the disc (4 % and
			        // 10 % of the height the same jump): the line itself keeps half. So the pack's far terrain by the border is
			        // blurred too: such a pixel (scene depth past EdgeFar, or Distant Horizons') with the mesh within the disc
			        // takes the Gaussian of the picture and the mesh as shown. Near things and the sky are never written)
			        bool farTerrain = Primed == 0 && Clouds == 2 && PackFog.w > 0.0 && EdgeReach > 0.0
			            && ((sdHere < 0.99999 && sdHere >= EdgeFar) || (sdHere >= 0.99999 && dhHere));
			        if (!farTerrain) discard;
			        vec2 px = 1.0 / vec2(textureSize(Scene, 0));
			        // (bench B 11-25: with the whole reach on the pack's side a mesa and a clump of trees Distant Horizons drew,
			        // smaller than the disc, went grey-green all over and the pack's water under the border pale: on this side a
			        // third of the reach, the line softened and the pack's shapes kept)
			        float reach = EdgeReach / px.y * 0.35;
			        bool nearMesh = false;
			        for (int k = 0; k < 12 && !nearMesh; k++) {
			            float a = float(k) * 1.0471976, r = k < 6 ? reach : reach * 0.5;
			            nearMesh = meshAt(uv + vec2(cos(a), sin(a)) * r * px);
			        }
			        if (!nearMesh) discard;
			        vec3 acc = vec3(0.0);
			        float sum = 0.0;
			        for (int k = 0; k < 64; k++) {
			            float t = (float(k) + 0.5) / 64.0, r = sqrt(t) * reach, a = float(k) * 2.39996323;
			            vec2 at = clamp(uv + vec2(cos(a), sin(a)) * r * px, vec2(0.0), vec2(1.0));
			            float wgt = exp(-3.0 * t);
			            acc += wgt * (meshAt(at) ? meshShown(at) : texture(Pic, at).rgb);
			            sum += wgt;
			        }
			        o = vec4(acc / sum, 1.0);
			        return;
			    }
			    // tone (SP-B): contrast about mid grey, saturation, warmth, brightness (meshShader*; defaults from the bench, not
			    // worked out while playing: that would flicker)
			    vec3 c = (m.rgb - 0.5) * Tint.z + 0.5;
			    c = mix(vec3(lum(c)), c, Tint.y);
			    c = max(c * vec3(1.0 + Tint.w, 1.0, 1.0 - Tint.w) * Tint.x, 0.0);
			    vec4 p = Inv * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
			    float elev = asin(clamp(normalize(p.xyz / p.w).y, -1.0, 1.0));
			    // horizon: a hard cut at the geometric horizon (it flattens far hills over it, bench spb7)
			    if (Clouds == 1 && elev > -Dip) discard;
			    if (Clouds == 2) {
			        vec3 pic = texture(Pic, uv).rgb;
			        // (a cloud: white or grey, little colour, and not dark; the sky behind it is blue. Brighter than the sky's base
			        // colour alone did not tell them apart under BSL: its fog colour is about as bright as its clouds, bench spb7.
			        // Fable 11-24: no hard cut; over the horizon a cloud is told more readily, under it less (the ground's haze))
			        float hi = max(pic.r, max(pic.g, pic.b)), sat = hi <= 0.0 ? 0.0 : (hi - min(pic.r, min(pic.g, pic.b))) / hi;
			        float over = smoothstep(-Dip - 0.02, -Dip + 0.02, elev);
			        // (Fable 11-24: against the sky as the picture has it near the horizon (the 1 x 1 sky texture): what is close to
			        // that colour is sky, the mesh drawn; only what is clearly brighter and whiter than it is kept. Bright and grey
			        // alone took the sunset's glow over the horizon for cloud, a whole round patch of the far view gone)
			        vec3 base = texture(FogSky, vec2(0.5)).rgb;
			        float cloud = (1.0 - smoothstep(mix(0.08, 0.18, over), mix(0.24, 0.40, over), sat))
			            * smoothstep(0.08, 0.22, length(pic - base)) * smoothstep(0.03, 0.12, lum(pic) - lum(base));
			        c = mix(c, pic, cloud);
			        // (0.1.6.9, user 11-25: "read how BSL does it". BSL's terrain goes into its haze by distance alone (its
			        // lib/atmospherics/fog.glsl, read 11-25: x = distance / 1024 times a density (1 by clear day, 4 at night, 1.5
			        // in rain), eased past 0.8, the haze 1 - exp(-2 x^e), e 1.6 by clear day to 1.25: 90 % at 2 km, 98 % at 4 km
			        // at noon), the same curve written here for the mesh. The mesh is put only where the pack drew its sky, so the
			        // picture's pixel there is the pack's haze in that direction: mixed toward it. The distance from the pixel's
			        // dip under level and the camera's height over the sea (the mesh's depth is not kept as a texture): right for
			        // the sea and low ground, a little far for mountains. PackFog: density, exponent, height, the most (the
			        // mesh's shapes kept past where BSL would have them all haze))
			        float hazeFar = elev < -0.0005 ? min(PackFog.z / tan(-elev), 60000.0) : 60000.0;
			        float fx = hazeFar / 1024.0 * PackFog.x;
			        fx = min(fx, (fx - 0.8) * 0.25 + 0.8);
			        c = mix(c, pic, (1.0 - cloud) * min(1.0 - exp(-2.0 * pow(max(fx, 0.0), PackFog.y)), PackFog.w));
			        // (user 11-25: the stepped border between the pack's terrain and the mesh softened; "not that blur, it looks
			        // like seeing double: a Gaussian one". A Gaussian over a disc about this mesh pixel (32 places on a spiral,
			        // weights by the distance, sigma a third of the reach): where a place is the pack's far terrain (scene depth
			        // past EdgeFar, about 96 blocks, or what Distant Horizons drew) the picture's colour there, anywhere else this
			        // pixel's own. So the mesh goes over into the pack's terrain by how much of the disc the terrain covers, the
			        // same in every direction: no copies of the outline. Near things (trees, the ground by the camera) count as
			        // this pixel's own. Only the mesh's side is changed. With the haze on)
			        if (PackFog.w > 0.0) {
			            vec2 px = 1.0 / vec2(textureSize(Scene, 0));
			            // (user 11-25: "still a clear trace of the border: a wider blur". The disc's reach from 4 % to PackFog-free
			            // EdgeReach of the screen's height (meshShaderEdgeBlur, 0.10), 64 places. A wide disc on every mesh pixel
			            // would cost: twelve places on two rings looked at first, and the disc only where one of them is terrain)
			            float reach = EdgeReach / px.y, sum = 0.0;
			            vec3 acc = vec3(0.0);
			            bool nearBorder = false;
			            for (int k = 0; k < 12 && !nearBorder; k++) {
			                float a = float(k) * 1.0471976, r = k < 6 ? reach : reach * 0.5;
			                vec2 at = uv + vec2(cos(a), sin(a)) * r * px;
			                float sd = texture(Scene, at).r;
			                nearBorder = at.x >= 0.0 && at.x <= 1.0 && at.y >= 0.0 && at.y <= 1.0
			                    && ((sd < 0.99999 && sd >= EdgeFar) || (sd >= 0.99999 && HasDh == 1 && texture(Dh, at).r < 0.99999));
			            }
			            if (nearBorder && reach > 0.5) {
			                for (int k = 0; k < 64; k++) {
			                    float t = (float(k) + 0.5) / 64.0, r = sqrt(t) * reach, a = float(k) * 2.39996323;
			                    vec2 at = uv + vec2(cos(a), sin(a)) * r * px;
			                    float wgt = exp(-3.0 * t);
			                    float sd = texture(Scene, at).r;
			                    bool terrain = at.x >= 0.0 && at.x <= 1.0 && at.y >= 0.0 && at.y <= 1.0
			                        && ((sd < 0.99999 && sd >= EdgeFar) || (sd >= 0.99999 && HasDh == 1 && texture(Dh, at).r < 0.99999));
			                    acc += wgt * (terrain ? texture(Pic, at).rgb : c);
			                    sum += wgt;
			                }
			                c = acc / sum;
			            }
			        }
			    }
			    o = vec4(c, 1.0);
			}
			""";

	private static boolean ready() {
		if (program != 0) return true;
		if (broken) return false;
		try {
			int vs = shader(GL20.GL_VERTEX_SHADER, VSH), fs = shader(GL20.GL_FRAGMENT_SHADER, FSH);
			int p = GL20.glCreateProgram();
			GL20.glAttachShader(p, vs);
			GL20.glAttachShader(p, fs);
			GL20.glLinkProgram(p);
			GL20.glDeleteShader(vs);
			GL20.glDeleteShader(fs);
			if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("link: " + GL20.glGetProgramInfoLog(p));
			uMesh = GL20.glGetUniformLocation(p, "Mesh");
			uFogSky = GL20.glGetUniformLocation(p, "FogSky");
			uScene = GL20.glGetUniformLocation(p, "Scene");
			uDh = GL20.glGetUniformLocation(p, "Dh");
			uPic = GL20.glGetUniformLocation(p, "Pic");
			uHasDh = GL20.glGetUniformLocation(p, "HasDh");
			uPrimed = GL20.glGetUniformLocation(p, "Primed");
			uClouds = GL20.glGetUniformLocation(p, "Clouds");
			uInv = GL20.glGetUniformLocation(p, "Inv");
			uDip = GL20.glGetUniformLocation(p, "Dip");
			uSky = GL20.glGetUniformLocation(p, "Sky");
			uTint = GL20.glGetUniformLocation(p, "Tint");
			uPackFog = GL20.glGetUniformLocation(p, "PackFog");
			uEdgeFar = GL20.glGetUniformLocation(p, "EdgeFar");
			uEdgeReach = GL20.glGetUniformLocation(p, "EdgeReach");
			int was = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
			vao = GL30.glGenVertexArrays();
			GL30.glBindVertexArray(was);
			program = p;
			return true;
		} catch (Throwable t) {
			broken = true;
			RadarAddonMod.LOGGER.error("[DhGround] FAR-MESH with a shader pack: the composite shader failed; the mesh is not drawn with the pack", t);
			return false;
		}
	}

	private static int shader(int type, String src) {
		int s = GL20.glCreateShader(type);
		GL20.glShaderSource(s, src);
		GL20.glCompileShader(s);
		if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException("compile: " + GL20.glGetShaderInfoLog(s));
		return s;
	}

	/** For /radar_farmesh status. */
	static String status() {
		return String.format(Locale.ROOT, "; with the shader pack: after its composite (clouds %s, depth %s, %s, light: %s), %d frames, %d depth copies, %d shadow-pass skips, %d releases%s%s",
				DhGroundConfig.meshShaderClouds(), depthWay, lockWay, lightWay, frames, copies, shadowSkips, released, DhGroundConfig.meshShaderDiag() ? "; " + lastDiag : "", broken ? ", BROKEN (see the log)" : "");
	}
}
