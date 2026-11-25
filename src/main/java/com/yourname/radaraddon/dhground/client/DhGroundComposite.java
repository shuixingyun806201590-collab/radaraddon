package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.RadarAddonMod;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/**
 * FAR-MESH unified depth composite (feat/farmesh-unified-composite, AIRC design v1 approved 11-25). The mesh is no longer a
 * background drawn at AFTER_SKY with the depth cleared after it: its ground (with the sea bed) is drawn after vanilla's solid
 * and cutout layers and Distant Horizons (pass G), its water face after vanilla's translucent layer (pass W), each fragment
 * kept only where it lies nearer than both vanilla's and DH's depth by the bias (shaders/include/far_cover.glsl, the one
 * decision, shared with the shader-pack composite). Both passes draw into a frame buffer of ours: the main target's colour
 * texture with a depth of our own; the main depth is only sampled, never attached nor written (no feedback loop).
 * <p>
 * The way a frame goes is decided once, at AFTER_SKY ({@link #decide}): COMPOSITE (both passes) or LEGACY (the old single pass
 * at AFTER_SKY, the depth cleared after it), never one pass new and the other old (AIRC 6). A pass that cannot be drawn after
 * all leaves the rest of the frame without the mesh and the next {@link #HOLD} frames go the legacy way, said in status.
 * Every legacy reason can be forced ({@code /radar_farmesh composite force <reason>}) for its test.
 * <p>
 * Timing: CPU by the passes' own slots in DhGroundFrameClock; GPU by GL_TIMESTAMP pairs (glQueryCounter, no nesting with the
 * shader-pack path's TIME_ELAPSED query) in a ring of {@link #RING} frames, read only once available: no glFinish, no wait.
 * Top-level (project rule); client render thread only.
 */
public final class DhGroundComposite {
	private DhGroundComposite() {
	}

	/** Why a frame went the legacy way (index into {@link #REASONS}); NONE: the composite way. */
	static final int NONE = 0, OFF = 1, FABULOUS = 2, FBO = 3, DEPTH = 4, SHADER = 5, FAILED = 6, FORCED = 7;
	static final String[] REASONS = {"composite", "turned off (meshComposite)", "Fabulous graphics without a translucent target", "frame buffer not complete", "the main depth texture not to be had", "the mesh's or the depth prime's shader not loaded", "a pass failed this frame (held legacy)", "forced"};
	/** The forceable reasons by name, for the command. */
	static final String[] FORCE_NAMES = {"none", "off", "fabulous", "fbo", "depth", "shader", "failed"};
	static final int HOLD = 40;

	private static int forced = -1, holdLeft, way = OFF, lastLegacy = OFF;
	private static final long[] WAY_FRAMES = new long[REASONS.length];
	/** Fabulous: the water pass compares against the translucent target's depth when there is one (else vanilla's water not seen). */
	static boolean fabulousWater;
	/** Fabulous frames whose translucent target was not to be had at W (vanilla's water then not in the scene's depth). */
	static long fabulousNoTarget;

	// ---- frame buffer: the main colour texture + a depth renderbuffer of ours
	private static int fbo, depthRb, fboColour = -1, fboW, fboH;
	private static boolean fboBroken;

	/** Each AFTER_SKY first: no composite until {@link #decide} says so (the mesh off, another dimension, a shader pack). */
	static void frameStart() {
		way = OFF;
	}

	/** At AFTER_SKY: how this frame goes. on: the mesh is drawn at all; shaderOk: its shader loaded. */
	static int decide(boolean on, boolean shaderOk) {
		way = decide0(on, shaderOk);
		WAY_FRAMES[way]++;
		if (way != NONE) lastLegacy = way;
		return way;
	}

	private static int decide0(boolean on, boolean shaderOk) {
		if (forced > 0) return forced;
		if (!on || !com.yourname.radaraddon.dhground.DhGroundConfig.meshComposite()) return OFF;
		if (holdLeft > 0) {
			holdLeft--;
			return FAILED;
		}
		if (!shaderOk || !primeReady()) return SHADER;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		if (main.getDepthTextureId() <= 0) return DEPTH;
		if (!ensureFbo(main)) return FBO;
		fabulousWater = Minecraft.useShaderTransparency();
		return NONE;
	}

	/** This frame goes the composite way (after {@link #decide}). */
	static boolean composite() {
		return way == NONE;
	}

	/** A pass could not be drawn: the rest of this frame without the mesh, the next frames legacy. */
	static void failed(String what) {
		if (way == NONE) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: {} failed; the legacy way for {} frames", what, HOLD);
		way = FAILED;
		holdLeft = HOLD;
	}

	private static boolean ensureFbo(RenderTarget main) {
		if (fboBroken) return false;
		int w = main.width, h = main.height, colour = main.getColorTextureId();
		if (w <= 0 || h <= 0 || colour <= 0) return false;
		if (fbo != 0 && w == fboW && h == fboH && colour == fboColour) return true;
		int wasDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), wasRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), wasRb = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
		if (fbo == 0) fbo = GL30.glGenFramebuffers();
		if (depthRb == 0) depthRb = GL30.glGenRenderbuffers();
		GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
		GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT24, w, h);
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colour, 0);
		GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);
		int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
		GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, wasRb);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, wasDraw);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, wasRead);
		if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
			fboBroken = true;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: frame buffer not complete ({}); the legacy way", status);
			return false;
		}
		fboW = w;
		fboH = h;
		fboColour = colour;
		return true;
	}

	/** Bind ours for drawing (the caller has saved the GL state); clearDepth: pass G (W keeps G's depth: the mesh's hills over its water). */
	static void bind(boolean clearDepth) {
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
		GL11.glViewport(0, 0, fboW, fboH);
		if (clearDepth) {
			GL11.glDepthMask(true);
			GL11.glClearDepth(1.0);
			GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
		}
	}

	static int width() {
		return fboW;
	}

	static int height() {
		return fboH;
	}

	// ---- the depth prime: the scene's depth, less the bias, into the mesh's own depth (far_cover.glsl farLimitZ)
	private static int program, vao, uMc, uDh, uScene, uBias, uProj, uUp;
	private static boolean programBroken;
	private static String programError = "";
	private static final String PRIME_VSH = "#version 150\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.0-1.0,0.0,1.0);}\n";
	private static final String PRIME_MAIN = """
			uniform sampler2D Mc; uniform sampler2D Dh;
			uniform vec4 FarScene; uniform vec4 FarBias; uniform vec4 FarProj; uniform vec3 FarUp;
			void main() {
			    float z = farLimitZ(Mc, Dh, ivec2(gl_FragCoord.xy), FarScene, FarBias, FarProj, FarUp);
			    if (z >= 1e29) discard;
			    gl_FragDepth = farDepthFor(max(z, 1e-3), FarProj.z, FarProj.w);
			}
			""";

	/** The prime's program made (once); false: not to be had (said in status, the frame goes legacy). */
	static boolean primeReady() {
		if (program != 0) return true;
		if (programBroken) return false;
		String cover;
		try (java.io.InputStream in = DhGroundComposite.class.getResourceAsStream("/assets/radaraddon/shaders/include/far_cover.glsl")) {
			if (in == null) throw new java.io.IOException("far_cover.glsl not found");
			cover = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		} catch (java.io.IOException e) {
			return primeBroken(e.toString());
		}
		int vs = shader(org.lwjgl.opengl.GL20.GL_VERTEX_SHADER, PRIME_VSH), fs = shader(org.lwjgl.opengl.GL20.GL_FRAGMENT_SHADER, "#version 150\n" + cover + "\n" + PRIME_MAIN);
		if (vs == 0 || fs == 0) return primeBroken(programError);
		int p = org.lwjgl.opengl.GL20.glCreateProgram();
		org.lwjgl.opengl.GL20.glAttachShader(p, vs);
		org.lwjgl.opengl.GL20.glAttachShader(p, fs);
		org.lwjgl.opengl.GL20.glLinkProgram(p);
		org.lwjgl.opengl.GL20.glDeleteShader(vs);
		org.lwjgl.opengl.GL20.glDeleteShader(fs);
		if (org.lwjgl.opengl.GL20.glGetProgrami(p, org.lwjgl.opengl.GL20.GL_LINK_STATUS) == 0) {
			String log = org.lwjgl.opengl.GL20.glGetProgramInfoLog(p);
			org.lwjgl.opengl.GL20.glDeleteProgram(p);
			return primeBroken("link: " + log);
		}
		program = p;
		vao = GL30.glGenVertexArrays();
		uMc = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "Mc");
		uDh = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "Dh");
		uScene = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarScene");
		uBias = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarBias");
		uProj = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarProj");
		uUp = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarUp");
		return true;
	}

	private static boolean primeBroken(String why) {
		programBroken = true;
		programError = why;
		RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: the depth prime's shader not to be had ({}); the legacy way", why);
		return false;
	}

	private static int shader(int type, String src) {
		int s = org.lwjgl.opengl.GL20.glCreateShader(type);
		org.lwjgl.opengl.GL20.glShaderSource(s, src);
		org.lwjgl.opengl.GL20.glCompileShader(s);
		if (org.lwjgl.opengl.GL20.glGetShaderi(s, org.lwjgl.opengl.GL20.GL_COMPILE_STATUS) == 0) {
			programError = org.lwjgl.opengl.GL20.glGetShaderInfoLog(s);
			org.lwjgl.opengl.GL20.glDeleteShader(s);
			return 0;
		}
		return s;
	}

	/**
	 * With ours bound ({@link #bind}): the scene's depth (vanilla's texture mcDepth by its planes mcNear / mcFar and its projection's
	 * [0][0], [1][1]; DH's dhDepth by dhNear / dhFar, dhDepth 0: none) less the bias written into our depth where nearer than
	 * what is there (GL_LESS: pass W keeps pass G's mesh), in the mesh projection's planes meshNear / meshFar. Colour untouched.
	 * The caller has saved the GL state and puts it back.
	 */
	static void prime(int mcDepth, float mcNear, float mcFar, float p00, float p11, int dhDepth, float dhNear, float dhFar, float meshNear, float meshFar, float upX, float upY, float upZ) {
		org.lwjgl.opengl.GL20.glUseProgram(program);
		GL30.glBindVertexArray(vao);
		GL11.glDisable(GL11.GL_BLEND);
		GL11.glDisable(GL11.GL_CULL_FACE);
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
		GL11.glEnable(GL11.GL_DEPTH_TEST);
		GL11.glDepthFunc(GL11.GL_LESS);
		GL11.glDepthMask(true);
		GL11.glColorMask(false, false, false, false);
		// (bound through GlStateManager: its cache kept true for the mesh's own samplers bound after)
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(mcDepth);
		int mcCompare = noCompare();
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(dhDepth > 0 ? dhDepth : mcDepth);
		int dhCompare = dhDepth > 0 ? noCompare() : GL11.GL_NONE;
		org.lwjgl.opengl.GL20.glUniform1i(uMc, 0);
		org.lwjgl.opengl.GL20.glUniform1i(uDh, 1);
		org.lwjgl.opengl.GL20.glUniform4f(uScene, mcNear, mcFar, dhDepth > 0 ? dhNear : 0f, dhFar);
		org.lwjgl.opengl.GL20.glUniform4f(uBias, (float) biasFloor, (float) biasRel, topFace ? (float) topFloor : 0f, (float) topRel);
		org.lwjgl.opengl.GL20.glUniform4f(uProj, p00, p11, meshNear, meshFar);
		org.lwjgl.opengl.GL20.glUniform3f(uUp, upX, upY, upZ);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		if (dhCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE, dhCompare);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		if (mcCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE, mcCompare);
		GL11.glColorMask(true, true, true, true);
		com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, true, true);
		GL11.glDepthFunc(GL11.GL_LEQUAL);
	}

	/** The bound texture's compare mode turned off for sampling its values; what it was (to put back). */
	private static int noCompare() {
		int was = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE);
		if (was != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
		return was;
	}

	/** Bias (design v1 §5): max(floor, rel x distance); the top-face one switchable (AIRC 2: off by default until shown worth it). */
	static double biasFloor = 1.5, biasRel = 0.002, topFloor = 4, topRel = 0.005;
	static boolean topFace;

	// ---- GPU time: GL_TIMESTAMP pairs per pass, a ring of frames, read when available
	static final int PASS_G = 0, PASS_W = 1, PASSES = 2, RING = 4;
	private static final int[][] Q = new int[PASSES][RING * 2];
	private static final boolean[][] PENDING = new boolean[PASSES][RING];
	private static final int[] SLOT = new int[PASSES];
	private static final double[] GPU_LAST = new double[PASSES], GPU_MOST = new double[PASSES], GPU_SUM = new double[PASSES];
	private static final long[] GPU_N = new long[PASSES], CPU_N = new long[PASSES];
	private static final double[] CPU_MOST = new double[PASSES], CPU_SUM = new double[PASSES];

	static void gpuBegin(int pass) {
		harvest(pass);
		int s = SLOT[pass];
		if (PENDING[pass][s]) return; // still not read back: this frame not timed (never waited for)
		if (Q[pass][0] == 0) GL15.glGenQueries(Q[pass]);
		GL33.glQueryCounter(Q[pass][s * 2], GL33.GL_TIMESTAMP);
	}

	static void gpuEnd(int pass) {
		int s = SLOT[pass];
		if (PENDING[pass][s] || Q[pass][0] == 0) {
			SLOT[pass] = (s + 1) % RING;
			return;
		}
		GL33.glQueryCounter(Q[pass][s * 2 + 1], GL33.GL_TIMESTAMP);
		PENDING[pass][s] = true;
		SLOT[pass] = (s + 1) % RING;
	}

	private static void harvest(int pass) {
		for (int s = 0; s < RING; s++) {
			if (!PENDING[pass][s]) continue;
			if (GL15.glGetQueryObjecti(Q[pass][s * 2 + 1], GL15.GL_QUERY_RESULT_AVAILABLE) == 0) continue;
			long a = GL33.glGetQueryObjecti64(Q[pass][s * 2], GL15.GL_QUERY_RESULT), b = GL33.glGetQueryObjecti64(Q[pass][s * 2 + 1], GL15.GL_QUERY_RESULT);
			PENDING[pass][s] = false;
			double ms = (b - a) / 1e6;
			GPU_LAST[pass] = ms;
			GPU_MOST[pass] = Math.max(GPU_MOST[pass], ms);
			GPU_SUM[pass] += ms;
			GPU_N[pass]++;
		}
	}

	static void cpu(int pass, long nanos) {
		double ms = nanos / 1e6;
		CPU_MOST[pass] = Math.max(CPU_MOST[pass], ms);
		CPU_SUM[pass] += ms;
		CPU_N[pass]++;
	}

	// ---- command and status
	/** {@code /radar_farmesh composite force <name>}; "none" lifts it. False: no such name. */
	static boolean force(String name) {
		for (int i = 0; i < FORCE_NAMES.length; i++) {
			if (!FORCE_NAMES[i].equalsIgnoreCase(name)) continue;
			forced = i == 0 ? -1 : i;
			return true;
		}
		return false;
	}

	static String status() {
		StringBuilder b = new StringBuilder("composite: ").append(REASONS[way]);
		if (forced > 0) b.append(" [forced ").append(FORCE_NAMES[forced]).append(']');
		if (way == NONE && fabulousWater) b.append("; Fabulous: the water pass against the translucent target's depth (").append(fabulousNoTarget).append(" frames without it)");
		if (way != NONE || lastLegacy != OFF) b.append("; last legacy reason: ").append(REASONS[lastLegacy]);
		b.append("; frames by way:");
		for (int i = 0; i < REASONS.length; i++) if (WAY_FRAMES[i] > 0) b.append(' ').append(i == 0 ? "composite" : i < FORCE_NAMES.length ? FORCE_NAMES[i] : "forced").append('=').append(WAY_FRAMES[i]);
		String[] names = {"G", "W"};
		for (int p = 0; p < PASSES; p++)
			b.append(String.format(Locale.ROOT, "; %s cpu avg %.3f max %.3f ms, gpu last %.3f avg %.3f max %.3f ms (%d)", names[p], CPU_N[p] == 0 ? 0 : CPU_SUM[p] / CPU_N[p], CPU_MOST[p], GPU_LAST[p], GPU_N[p] == 0 ? 0 : GPU_SUM[p] / GPU_N[p], GPU_MOST[p], GPU_N[p]));
		b.append("; ").append(releases).append(" releases");
		b.append("; with a shader pack the real sea bed under the pack's own water is not drawn (the composite is after the pack's water)");
		return b.toString();
	}

	/** Leaving the world, another dimension, the mesh off: GL objects freed (counted for the 20x enter/leave check). */
	static long releases;

	static void release() {
		if (fbo == 0 && depthRb == 0 && program == 0 && Q[PASS_G][0] == 0 && Q[PASS_W][0] == 0) return;
		if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
		if (depthRb != 0) GL30.glDeleteRenderbuffers(depthRb);
		fbo = depthRb = 0;
		if (program != 0) org.lwjgl.opengl.GL20.glDeleteProgram(program);
		if (vao != 0) GL30.glDeleteVertexArrays(vao);
		program = vao = 0;
		fboColour = -1;
		fboBroken = false;
		for (int p = 0; p < PASSES; p++) {
			if (Q[p][0] != 0) GL15.glDeleteQueries(Q[p]);
			java.util.Arrays.fill(Q[p], 0);
			java.util.Arrays.fill(PENDING[p], false);
			SLOT[p] = 0;
		}
		holdLeft = 0;
		releases++;
	}
}
