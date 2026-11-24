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
 * mesh over them), horizon (only below the geometric horizon, ⑨'s dip), blend (horizon, and where the picture is brighter than
 * the sky's base colour the picture kept in proportion). meshShaderBrightness / meshShaderSaturation tint the mesh (the composite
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
			GL11.glColorMask(cm.get(0) != 0, cm.get(1) != 0, cm.get(2) != 0, cm.get(3) != 0);
			return true;
		} finally {
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex0);
			GL13.glActiveTexture(active);
		}
	}

	private static void restoreTargets() {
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
			restoreTargets();
			set(GL11.GL_BLEND, blend);
			set(GL11.GL_DEPTH_TEST, depth);
			set(GL11.GL_CULL_FACE, cull);
			set(GL11.GL_SCISSOR_TEST, scissor);
			GL11.glDepthMask(depthMask);
			GL11.glColorMask(cm.get(0) != 0, cm.get(1) != 0, cm.get(2) != 0, cm.get(3) != 0);
		}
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
			        float cloud = smoothstep(0.06, 0.25, lum(pic) - lum(Sky));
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
		return String.format(Locale.ROOT, "; with the shader pack: after its composite (clouds %s, depth %s), %d frames, %d depth copies, %d shadow-pass skips%s",
				DhGroundConfig.meshShaderClouds(), depthWay, frames, copies, shadowSkips, broken ? ", BROKEN (see the log)" : "");
	}
}
