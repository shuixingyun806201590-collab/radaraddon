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
 * mesh over them), horizon (only below the geometric horizon, ⑨'s dip), blend (horizon, and where the picture is white or grey
 * and bright like a cloud, not blue like the sky, the picture kept in proportion). meshShaderBrightness / meshShaderSaturation tint the mesh (the composite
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
	private static int program, vao, uMesh, uScene, uDh, uPic, uHasDh, uClouds, uInv, uDip, uSky, uTint;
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
	private static final int[] SAVED = new int[8];
	private static int savedDepthFunc;
	private static final ByteBuffer SAVED_MASK = BufferUtils.createByteBuffer(16);
	private static final float[] CLEAR = new float[4];

	/** Binds our frame buffer (made or resized to the main target's size), cleared. False: nothing to draw into (then end() is not called). */
	static boolean begin() {
		if (broken || !sceneFresh) return false;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		SAVED[0] = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		SAVED[1] = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		int[] vp = new int[4];
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
		System.arraycopy(vp, 0, SAVED, 2, 4);
		int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		int tex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		try {
			if (fbo == 0 || main.width != w || main.height != h) {
				w = main.width;
				h = main.height;
				if (fbo == 0) {
					fbo = GL30.glGenFramebuffers();
					colourTex = GL11.glGenTextures();
					depthRb = GL30.glGenRenderbuffers();
				}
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
					restoreTargets();
					return false;
				}
			}
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			GL11.glViewport(0, 0, w, h);
			GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, CLEAR);
			boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST), depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
			ByteBuffer cm = BufferUtils.createByteBuffer(16);
			GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glDepthMask(true);
			GL11.glColorMask(true, true, true, true);
			GL11.glClearColor(0, 0, 0, 0);
			GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
			GL11.glClearColor(CLEAR[0], CLEAR[1], CLEAR[2], CLEAR[3]);
			if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
			GL11.glDepthMask(depthMask);
			// (the mesh is drawn with the usual depth test and all colours written, whatever the pack left: put back in end())
			savedDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
			SAVED_MASK.clear();
			SAVED_MASK.put(cm.get(0)).put(cm.get(1)).put(cm.get(2)).put(cm.get(3)).flip();
			GL11.glDepthFunc(GL11.GL_LEQUAL);
			// (through RenderSystem, so its cached mask agrees: Iris's write lock puts back what is cached at apply())
			com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, true, true);
			queryBegin();
			if (frames % DIAG_EVERY == 0) RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH with the pack: at AFTER_LEVEL depth func 0x{}, colour mask {}{}{}{}, viewport {} {} {} {}", Integer.toHexString(savedDepthFunc), cm.get(0), cm.get(1), cm.get(2), cm.get(3), SAVED[2], SAVED[3], SAVED[4], SAVED[5]);
			return true;
		} finally {
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex0);
			GL13.glActiveTexture(active);
		}
	}

	private static void restoreTargets() {
		GL11.glDepthFunc(savedDepthFunc == 0 ? GL11.GL_LEQUAL : savedDepthFunc);
		if (SAVED_MASK.remaining() == 4) {
			com.mojang.blaze3d.systems.RenderSystem.colorMask(SAVED_MASK.get(0) != 0, SAVED_MASK.get(1) != 0, SAVED_MASK.get(2) != 0, SAVED_MASK.get(3) != 0);
			GL11.glColorMask(SAVED_MASK.get(0) != 0, SAVED_MASK.get(1) != 0, SAVED_MASK.get(2) != 0, SAVED_MASK.get(3) != 0);
		}
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, SAVED[0]);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, SAVED[1]);
		GL11.glViewport(SAVED[2], SAVED[3], SAVED[4], SAVED[5]);
	}

	// ---- 3. the mesh put into the main target's sky pixels
	/**
	 * After the mesh is drawn into our frame buffer: the full-screen pass into the main target, then every binding put back.
	 * `view`/`proj`: the camera's (rotation only) and the game's projection, for each pixel's way up or down; `dip`: radians the
	 * geometric horizon lies below level (⑨); `sky`: the sky's base colour (for blend).
	 */
	static void end(Matrix4f view, Matrix4f proj, double dip, float[] sky) {
		frames++;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int prog = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM), vaoWas = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING), active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		int[] tex = new int[4];
		for (int u = 0; u < 4; u++) {
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
			tex[u] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		}
		boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
		boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		ByteBuffer cm = BufferUtils.createByteBuffer(16);
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
		int dh = 0, dhCompare = GL11.GL_NONE;
		try {
			if (!ready()) return;
			String clouds = DhGroundConfig.meshShaderClouds();
			int mode = "cover".equals(clouds) ? 0 : "horizon".equals(clouds) ? 1 : 2;
			// (blend reads the picture: a copy of it, not the target drawn into)
			if (mode == 2) copyPicture(main);
			dh = dhDepth();
			long now = System.nanoTime();
			if (now - lastDiagAt > 4_000_000_000L) {
				lastDiagAt = now;
				diag(dh);
			}
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
			GL11.glViewport(0, 0, main.width, main.height);
			GL11.glDisable(GL11.GL_BLEND);
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glDepthMask(false);
			GL11.glColorMask(true, true, true, true);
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
			GL20.glUniform1i(uMesh, 0);
			GL20.glUniform1i(uScene, 1);
			GL20.glUniform1i(uDh, 2);
			GL20.glUniform1i(uPic, 3);
			GL20.glUniform1i(uHasDh, dh > 0 ? 1 : 0);
			GL20.glUniform1i(uClouds, mode);
			Matrix4f inv = new Matrix4f(proj).mul(view).invert();
			FloatBuffer m = BufferUtils.createFloatBuffer(16);
			inv.get(m);
			GL20.glUniformMatrix4fv(uInv, false, m);
			GL20.glUniform1f(uDip, (float) dip);
			GL20.glUniform3f(uSky, sky[0], sky[1], sky[2]);
			GL20.glUniform2f(uTint, (float) DhGroundConfig.meshShaderBrightness(), (float) DhGroundConfig.meshShaderSaturation());
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			if (dh > 0 && dhCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, dhCompare);
		} finally {
			sceneFresh = false;
			GL30.glBindVertexArray(vaoWas);
			GL20.glUseProgram(prog);
			for (int u = 3; u >= 0; u--) {
				GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex[u]);
			}
			GL13.glActiveTexture(active);
			set(GL11.GL_BLEND, blend);
			set(GL11.GL_DEPTH_TEST, depth);
			set(GL11.GL_CULL_FACE, cull);
			set(GL11.GL_SCISSOR_TEST, scissor);
			GL11.glDepthMask(depthMask);
			// (frame buffers, viewport, depth func and the pack's colour mask as found at begin())
			restoreTargets();
		}
	}

	private static final int DIAG_EVERY = 120;
	private static long lastDiagAt;
	private static int tilesDrawn, fboAfterTiles;

	/** Right after the tiles are drawn: how many parts, and the frame buffer bound then (ours, unless something rebound it). */
	static void afterTiles(int drawn) {
		tilesDrawn = drawn;
		fboAfterTiles = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		if (querying) {
			querying = false;
			GL15.glEndQuery(GL15.GL_SAMPLES_PASSED);
			samples = GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT);
		}
	}
	static String lastDiag = "-";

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
		lastDiag = String.format(Locale.ROOT, "samples passed %d, %s, parts drawn %d, frame buffer after them %d (ours %d), mesh covers %.1f%%, scene far %.1f%%, DH far %s, all three %.1f%%", samples, stateAtDraw, tilesDrawn, fboAfterTiles, fbo, 100.0 * mesh / n, 100.0 * far / n, dd == null ? "-" : String.format(Locale.ROOT, "%.1f%%", 100.0 * dhFar / n), 100.0 * all / n);
		RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH with the pack: {}", lastDiag);
	}

	// ---- the tiles: Iris locks colour and depth writes for every shader not its own while its pipeline runs
	// (MixinShaderInstance: DepthColorStorage.disableDepthColor() in apply(), unlocked in clear()); bench spb-diag 11-24:
	// drawWithShader drew 0 % into our frame buffer. So: apply(), the lock lifted (by reflection), draw, clear().
	private static java.lang.reflect.Method unlock;
	private static boolean unlockTried;
	static String lockWay = "-";

	/** One tile part into our frame buffer (bound): as VertexBuffer.drawWithShader, with Iris's write lock lifted. */
	static void draw(com.mojang.blaze3d.vertex.VertexBuffer buffer, Matrix4f mv, Matrix4f proj, net.minecraft.client.renderer.ShaderInstance shader) {
		for (int i = 0; i < 2; i++) shader.setSampler("Sampler" + i, com.mojang.blaze3d.systems.RenderSystem.getShaderTexture(i));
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
		// (whatever was cached or deferred: writes on, as set for the mesh; begin()'s values put back in end())
		GL11.glColorMask(true, true, true, true);
		GL11.glDepthMask(true);
		GL11.glEnable(GL11.GL_DEPTH_TEST);
		GL11.glDepthFunc(GL11.GL_LEQUAL);
		// (state another renderer may leave on: clip distances our vertex shader does not write, rasterizer discard, a narrowed
		// depth range; recorded, switched off for the draw, put back after)
		int clips = 0;
		for (int c = 0; c < 8; c++) if (GL11.glIsEnabled(GL30.GL_CLIP_DISTANCE0 + c)) {
			clips |= 1 << c;
			GL11.glDisable(GL30.GL_CLIP_DISTANCE0 + c);
		}
		boolean discard = GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD);
		if (discard) GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
		float[] range = new float[2];
		GL11.glGetFloatv(GL11.GL_DEPTH_RANGE, range);
		if (diagNow && !stateLogged) {
			stateLogged = true;
			ByteBuffer cm = BufferUtils.createByteBuffer(16);
			GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
			int[] vp = new int[4];
			GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
			FloatBuffer pm = BufferUtils.createFloatBuffer(16), vm = BufferUtils.createFloatBuffer(16);
			proj.get(pm);
			mv.get(vm);
			stateAtDraw = String.format(Locale.ROOT, "clip distances on 0x%x, rasterizer discard %b, depth range %.3f..%.3f, proj [%.3f %.3f %.3f %.3f | %.3f %.3f], mv row0 [%.3f %.3f %.3f %.3f] t [%.1f %.1f %.1f]; at draw: fbo %d, program %d, mask %d%d%d%d depth mask %b test %b func 0x%x blend %b cull %b viewport %d %d %d %d",
					clips, discard, range[0], range[1], pm.get(0), pm.get(5), pm.get(10), pm.get(11), pm.get(14), pm.get(15), vm.get(0), vm.get(4), vm.get(8), vm.get(12), vm.get(12), vm.get(13), vm.get(14),
					GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM), cm.get(0), cm.get(1), cm.get(2), cm.get(3), GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),
					GL11.glIsEnabled(GL11.GL_DEPTH_TEST), GL11.glGetInteger(GL11.GL_DEPTH_FUNC), GL11.glIsEnabled(GL11.GL_BLEND), GL11.glIsEnabled(GL11.GL_CULL_FACE), vp[0], vp[1], vp[2], vp[3]);
		}
		buffer.draw();
		for (int c = 0; c < 8; c++) if ((clips & 1 << c) != 0) GL11.glEnable(GL30.GL_CLIP_DISTANCE0 + c);
		if (discard) GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
		shader.clear();
	}

	// (evidence: an occlusion query over the tiles on the frames the diagnostics are taken)
	private static int query;
	private static boolean diagNow, stateLogged, querying;
	private static long samples = -1;
	private static String stateAtDraw = "-";

	private static void queryBegin() {
		diagNow = System.nanoTime() - lastDiagAt > 4_000_000_000L;
		stateLogged = false;
		if (!diagNow) return;
		if (query == 0) query = GL15.glGenQueries();
		GL15.glBeginQuery(GL15.GL_SAMPLES_PASSED, query);
		querying = true;
	}

	/** Nothing was drawn into our frame buffer after begin(): only the bindings put back. */
	static void abandon() {
		sceneFresh = false;
		restoreTargets();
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
			uniform sampler2D Mesh; uniform sampler2D Scene; uniform sampler2D Dh; uniform sampler2D Pic;
			uniform int HasDh; uniform int Clouds; uniform mat4 Inv; uniform float Dip; uniform vec3 Sky; uniform vec2 Tint;
			float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
			void main() {
			    vec4 m = texture(Mesh, uv);
			    if (m.a < 0.5) discard;
			    if (texture(Scene, uv).r < 0.99999) discard;
			    if (HasDh == 1 && texture(Dh, uv).r < 0.99999) discard;
			    vec3 c = mix(vec3(lum(m.rgb)), m.rgb, Tint.y) * Tint.x;
			    if (Clouds >= 1) {
			        vec4 p = Inv * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
			        vec3 d = normalize(p.xyz / p.w);
			        if (asin(clamp(d.y, -1.0, 1.0)) > -Dip) discard;
			    }
			    if (Clouds == 2) {
			        vec3 pic = texture(Pic, uv).rgb;
			        // (a cloud: white or grey, little colour, and not dark; the sky behind it is blue. Brighter than the sky's base
			        // colour alone did not tell them apart under BSL: its fog colour is about as bright as its clouds, bench spb7)
			        float hi = max(pic.r, max(pic.g, pic.b)), sat = hi <= 0.0 ? 0.0 : (hi - min(pic.r, min(pic.g, pic.b))) / hi;
			        float cloud = (1.0 - smoothstep(0.10, 0.28, sat)) * smoothstep(0.30, 0.55, lum(pic)) * step(lum(Sky) * 0.6, lum(pic));
			        c = mix(c, pic, cloud);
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
			uScene = GL20.glGetUniformLocation(p, "Scene");
			uDh = GL20.glGetUniformLocation(p, "Dh");
			uPic = GL20.glGetUniformLocation(p, "Pic");
			uHasDh = GL20.glGetUniformLocation(p, "HasDh");
			uClouds = GL20.glGetUniformLocation(p, "Clouds");
			uInv = GL20.glGetUniformLocation(p, "Inv");
			uDip = GL20.glGetUniformLocation(p, "Dip");
			uSky = GL20.glGetUniformLocation(p, "Sky");
			uTint = GL20.glGetUniformLocation(p, "Tint");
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
		return String.format(Locale.ROOT, "; with the shader pack: after its composite (clouds %s, depth %s, %s), %d frames, %d depth copies, %d shadow-pass skips; %s%s",
				DhGroundConfig.meshShaderClouds(), depthWay, lockWay, frames, copies, shadowSkips, lastDiag, broken ? ", BROKEN (see the log)" : "");
	}
}
