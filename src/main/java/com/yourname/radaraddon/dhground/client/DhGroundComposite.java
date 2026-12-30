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
	private static int fbo, depthTexture, fboColour = -1, fboW, fboH;
	private static boolean fboBroken;

	/** Each AFTER_SKY first: no composite until {@link #decide} says so (the mesh off, another dimension, a shader pack). */
	static void frameStart() {
		way = OFF;
		FarWaterCloudCoverage.beginFrame();
	}

	/** At AFTER_SKY: how this frame goes. on: the mesh is drawn at all; shaderOk: its shader loaded. */
	static int decide(boolean on, boolean shaderOk) {
		way = decide0(on, shaderOk);
		WAY_FRAMES[way]++;
		if (way != NONE) lastLegacy = way;
		// (AIRC 11-25 b: every change of way between frames kept with the wall-clock time, to set beside the user's reports)
		if (way != lastDecided) {
			SWITCHES[switchN % SWITCHES.length] = new long[] {System.currentTimeMillis(), lastDecided, way};
			switchN++;
			lastDecided = way;
		}
		return way;
	}

	private static int lastDecided = -1;
	private static final long[][] SWITCHES = new long[16][];
	private static int switchN;
	/** AIRC 11-25 a: a pass failing after the frame was decided for the composite (the mesh missing that frame): a bug, 0 in normal play. */
	static long midframeFailures;

	/** Active DH ownership is only known after its pass, so it requires the deferred mesh path. */
	static boolean requested() {
		return com.yourname.radaraddon.dhground.DhGroundConfig.meshComposite() || DhGroundMeshDh.ownershipRequired();
	}

	private static int decide0(boolean on, boolean shaderOk) {
		if (forced > 0) return forced;
		if (!on || !requested()) return OFF;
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
		if (way == NONE) {
			midframeFailures++;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: {} failed mid-frame (the mesh missing this frame: a bug); the legacy way for {} frames", what, HOLD);
		}
		way = FAILED;
		holdLeft = HOLD;
	}

	private static boolean ensureFbo(RenderTarget main) {
		if (fboBroken) return false;
		int w = main.width, h = main.height, colour = main.getColorTextureId();
		if (w <= 0 || h <= 0 || colour <= 0) return false;
		if (fbo != 0 && w == fboW && h == fboH && colour == fboColour) return true;
		int wasDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), wasRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), wasTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		try {
			if (fbo == 0) fbo = GL30.glGenFramebuffers();
			if (depthTexture == 0) depthTexture = GL11.glGenTextures();
			if (fbo == 0 || depthTexture == 0) throw new IllegalStateException("composite framebuffer allocation failed");
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTexture);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
			int unpack = GL11.glGetInteger(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
			if (unpack != 0) GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER, 0);
			try {
				GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH24_STENCIL8, w, h, 0, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, 0L);
			} finally {
				if (unpack != 0) GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
			}
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
			GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colour, 0);
			GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, depthTexture, 0);
			int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
			if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
				fboBroken = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: frame buffer not complete ({}); the legacy way", status);
				return false;
			}
		} catch (RuntimeException ex) {
			fboBroken = true;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: framebuffer setup failed; the legacy way", ex);
			return false;
		} finally {
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, wasTexture);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, wasDraw);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, wasRead);
		}
		fboW = w;
		fboH = h;
		fboColour = colour;
		return true;
	}

	/** Bind ours for drawing (the caller has saved the GL state); clearDepth: pass G (W keeps G's depth: the mesh's hills over its water). */
	static int terrainDepth() { return depthTexture; }
	static int terrainFramebuffer() { return fbo; }

	static void bind(boolean clearDepth) {
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
		// A main-target rebuild may recycle the exact same GL texture name and dimensions.
		// Reattach the current object, not the previous object's still-live FBO reference.
		// No new storage or glGet on the steady path. G and W may straddle a target swap.
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int currentColour = main.getColorTextureId();
		if (currentColour <= 0 || main.width != fboW || main.height != fboH)
			throw new IllegalStateException("main target changed size during FarMesh pass");
		FarMeshColourTarget.attach(currentColour);
		fboColour = currentColour;
		GL11.glViewport(0, 0, fboW, fboH);
		if (clearDepth) {
			boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
			try {
				GL11.glDisable(GL11.GL_SCISSOR_TEST);
				GL11.glDepthMask(true);
				GL11.glClearDepth(1.0);
				GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
			} finally {
				if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
			}
		}
	}

	/** Snapshot between the opaque and translucent batches, only for this frame's far-water pass. */
	public static void captureCloudBackdrop(RenderTarget main, int opaqueDepth) {
		if (FarFxDepth.cloudGroundTexture() != 0 && main.width == fboW && main.height == fboH)
			FarWaterCloudCoverage.captureBackdrop(main.frameBufferId, main.getColorTextureId(), opaqueDepth);
	}

	static int width() {
		return fboW;
	}

	static int height() {
		return fboH;
	}

	// ---- the depth prime: the scene's depth, less the bias, into the mesh's own depth (far_cover.glsl farLimitZ)
	private static int program, vao, uMc, uDh, uScene, uBias, uProj, uUp, uYield, uGap, uDhYield;
	private static int uGuard, uBackdrop, uCurrentColor, uOpaqueDepth, uPackCover;
	private static boolean programBroken;
	private static String programError = "";
	static final String PRIME_VSH = "#version 150\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.0-1.0,0.0,1.0);}\n";
	private static final String PRIME_MAIN = """
			uniform sampler2D Mc; uniform sampler2D Dh;
			uniform sampler2D CloudBackdrop, CurrentSceneColor, OpaqueDepth;
			uniform int GuardForeground;
			uniform int PackCover;
			uniform vec4 FarScene; uniform vec4 FarBias; uniform vec4 FarProj; uniform vec4 FarUp; uniform vec4 FarYield; uniform float FarDhYield;
			void main() {
			    if (GuardForeground != 0) {
			        ivec2 p = ivec2(gl_FragCoord.xy);
			        // A visible tint with unchanged depth belongs to a colour-only foreground draw.
			        // Depth-writing water and geometry retain the existing distance and ownership tests.
			        if (any(notEqual(texelFetch(CloudBackdrop, p, 0).rgb, texelFetch(CurrentSceneColor, p, 0).rgb))
			                && abs(texelFetch(Mc, p, 0).r - texelFetch(OpaqueDepth, p, 0).r) <= 1.0 / 16777215.0) {
			            gl_FragDepth = 0.0;
			            return;
			        }
			    }
			    // In the private after-pack target, never replace the near field or a
			    // visible native top. A deeper section wall beyond a missing column
			    // still competes with the mesh in eye space (farLimitZ below).
			    if (PackCover != 0) {
			        ivec2 p = ivec2(gl_FragCoord.xy);
			        float vd = texelFetch(Mc, p, 0).r;
			        if (!(vd >= 0.0)) { gl_FragDepth = 0.0; return; }
			        if (vd < 1.0 - FarEmptyGap) {
			            float zv = farLinear(vd, FarScene.x, FarScene.y);
			            if (zv <= 32.0 || farTopFace(Mc, Dh, p, zv, FarScene, FarProj, FarUp.xyz)) {
			                gl_FragDepth = 0.0;
			                return;
			            }
			        }
			    }
			    // loaded yield (pass G, AIRC 11-25): where vanilla's own ground is inside the loaded square (half side FarYield.w,
			    // horizontally about the camera; FarYield.xyz the world's east in eye space) the mesh gives way whatever its height:
			    // a ray from the square's middle meets all of the square before anything outside it (convex), so no mesh tile out
			    // there can be nearer, and one in it only doubles vanilla's own. Outside the square (a ship's far end): by distance
			    if (FarYield.w > 0.0) {
			        ivec2 p = ivec2(gl_FragCoord.xy);
			        float vd = texelFetch(Mc, clamp(p, ivec2(0), textureSize(Mc, 0) - 1), 0).r;
			        if (vd < 1.0) {
			            vec3 e = farEyePos(p, vec2(textureSize(Mc, 0)), farLinear(vd, FarScene.x, FarScene.y), FarProj);
			            vec3 n = cross(FarUp.xyz, FarYield.xyz);
			            if (max(abs(dot(e, FarYield.xyz)), abs(dot(e, n))) <= FarYield.w) {
			                gl_FragDepth = 0.0;
			                return;
			            }
			        }
			    }
			    // DH yield (user 12-02 "如果DH已经画了这个区域的话就不要画我们的网格了"): where Distant Horizons' ground is what
			    // the pixel shows - DH nearer than vanilla there, on a level top face - the mesh gives way whatever its height
			    // (its heights are the generator's, DH's what was built: a levelled airfield). DH's section walls (not a top
			    // face) are left to the depth test, so the mesh still covers them (the same day's report: walls showed again).
			    if (FarDhYield > 0.5 && FarScene.z > 0.0) {
			        ivec2 p = ivec2(gl_FragCoord.xy);
			        ivec2 ms = textureSize(Mc, 0), ds = textureSize(Dh, 0);
			        vec2 uv = (vec2(clamp(p, ivec2(0), ms - 1)) + 0.5) / vec2(ms);
			        float dd = texelFetch(Dh, clamp(ivec2(uv * vec2(ds)), ivec2(0), ds - 1), 0).r;
			        float vd = texelFetch(Mc, clamp(p, ivec2(0), ms - 1), 0).r;
			        if (dd < 1.0 - FarEmptyGap) {
			            float zd = farLinear(dd, FarScene.z, FarScene.w);
			            bool dhOwns = vd >= 1.0 - FarEmptyGap || zd < farLinear(vd, FarScene.x, FarScene.y);
			            if (dhOwns && farTopFace(Mc, Dh, p, zd, FarScene, FarProj, FarUp.xyz)) {
			                gl_FragDepth = 0.0;
			                return;
			            }
			        }
			    }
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
		uGuard = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "GuardForeground");
		uBackdrop = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "CloudBackdrop");
		uCurrentColor = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "CurrentSceneColor");
		uOpaqueDepth = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "OpaqueDepth");
		uScene = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarScene");
		uBias = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarBias");
		uProj = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarProj");
		uUp = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarUp");
		uYield = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarYield");
		uGap = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarEmptyGap");
		uDhYield = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarDhYield");
		uPackCover = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "PackCover");
		return true;
	}

	private static boolean primeBroken(String why) {
		programBroken = true;
		programError = why;
		RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: the depth prime's shader not to be had ({}); the legacy way", why);
		return false;
	}

	static int shader(int type, String src) {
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
	static void primePack(int mcDepth, float mcNear, float mcFar, float p00, float p11, int dhDepth, float dhNear, float dhFar, float meshNear, float meshFar, float upX, float upY, float upZ) {
		prime(mcDepth, mcNear, mcFar, p00, p11, dhDepth, dhNear, dhFar, meshNear, meshFar, upX, upY, upZ, false, 0f, 0f, 0f, 0f, true);
	}

	/** As above; eastX/Y/Z the world's east in eye space and half the loaded square's side (blocks, 0: no loaded yield). */
	static void prime(int mcDepth, float mcNear, float mcFar, float p00, float p11, int dhDepth, float dhNear, float dhFar, float meshNear, float meshFar, float upX, float upY, float upZ, boolean water, float eastX, float eastY, float eastZ, float loadedHalf) {
		prime(mcDepth, mcNear, mcFar, p00, p11, dhDepth, dhNear, dhFar, meshNear, meshFar, upX, upY, upZ, water, eastX, eastY, eastZ, loadedHalf, false);
	}

	private static void prime(int mcDepth, float mcNear, float mcFar, float p00, float p11, int dhDepth, float dhNear, float dhFar, float meshNear, float meshFar, float upX, float upY, float upZ, boolean water, float eastX, float eastY, float eastZ, float loadedHalf, boolean pack) {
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
		// Cloud and shader pack passes bind textures through raw GL. A cached unit
		// or texture hit must not let the scene sampler read a previous colour
		// attachment as depth. Keep Minecraft's cache and GL in agreement.
		org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(mcDepth);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, mcDepth);
		int mcCompare = noCompare();
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(dhDepth > 0 ? dhDepth : mcDepth);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, dhDepth > 0 ? dhDepth : mcDepth);
		int dhCompare = dhDepth > 0 ? noCompare() : GL11.GL_NONE;
		org.lwjgl.opengl.GL20.glUniform1i(uMc, 0);
		org.lwjgl.opengl.GL20.glUniform1i(uDh, 1);
		org.lwjgl.opengl.GL20.glUniform4f(uScene, mcNear, mcFar, dhDepth > 0 ? dhNear : 0f, dhFar);
		org.lwjgl.opengl.GL20.glUniform4f(uBias, (float) biasFloor, (float) biasRel, topFace ? (float) topFloor : 0f, (float) topRel);
		org.lwjgl.opengl.GL20.glUniform4f(uProj, p00, p11, meshNear, meshFar);
		org.lwjgl.opengl.GL20.glUniform4f(uUp, upX, upY, upZ, water ? (float) waterClear : 0f);
		org.lwjgl.opengl.GL20.glUniform4f(uYield, eastX, eastY, eastZ, loadedHalf);
		org.lwjgl.opengl.GL20.glUniform1f(uGap, pack ? 1e-5f : 0f);
		org.lwjgl.opengl.GL20.glUniform1i(uPackCover, pack ? 1 : 0);
		org.lwjgl.opengl.GL20.glUniform1f(uDhYield, com.yourname.radaraddon.dhground.DhGroundConfig.meshYieldToDh() ? 1f : 0f);
		boolean guard = water && FarWaterCloudCoverage.bindForeground();
		try {
			org.lwjgl.opengl.GL20.glUniform1i(uGuard, guard ? 1 : 0);
			org.lwjgl.opengl.GL20.glUniform1i(uBackdrop, guard ? 2 : 0);
			org.lwjgl.opengl.GL20.glUniform1i(uCurrentColor, guard ? 3 : 0);
			org.lwjgl.opengl.GL20.glUniform1i(uOpaqueDepth, guard ? 4 : 0);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		} finally {
			if (guard) FarWaterCloudCoverage.unbindForeground();
		}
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

	// ---- water owner mask (debug, default off; for the water session's owner view): what the scene has in each pixel
	/** On: at G the main depth kept (R32F), at W the owner code written (R8, sampler FarOwner of far_mesh). */
	static boolean owner;
	private static int ownProgram, ownFbo, gTex, ownerTex, ownW, ownH, uOMc, uOG, uODh, uOOwn, uOMode, uOScene;
	private static final String OWN_MAIN = """
			uniform sampler2D Mc; uniform sampler2D G; uniform sampler2D Dh; uniform sampler2D Own; uniform int Mode; uniform vec4 FarScene;
			out vec4 o;
			void main() {
			    ivec2 p = ivec2(gl_FragCoord.xy);
			    if (Mode == 2) {
			        // the overlay (water session's colours, half over the picture): vanilla's water with no vanilla sea bed magenta,
			        // with one green; DH in front yellow; nothing: untouched (the mesh's own water / sea bed: far_water.glsl)
			        int k = int(texelFetch(Own, p, 0).r * 255.0 + 0.5);
			        if (k % 4 >= 2) { o = vec4(1.0, 1.0, 0.0, 0.5); return; }
			        if (k % 2 == 1) { o = k >= 4 ? vec4(1.0, 0.0, 1.0, 0.5) : vec4(0.0, 1.0, 0.0, 0.5); return; }
			        discard;
			    }
			    float d = texelFetch(Mc, p, 0).r;
			    if (Mode == 0) { o = vec4(d); return; }
			    float g = texelFetch(G, p, 0).r;
			    int c = 0;
			    // bit 0: vanilla drew something between G and W here (its water; also glass, ice: any translucent), nearer by 0.05 block
			    if (d < g && (g >= 1.0 || farLinear(g, FarScene.x, FarScene.y) - farLinear(d, FarScene.x, FarScene.y) > 0.05)) c += 1;
			    // bit 1: DH drew here nearer than vanilla's solid and cutout
			    if (FarScene.z > 0.0) {
			        ivec2 ms = textureSize(Mc, 0), ds = textureSize(Dh, 0);
			        float dd = texelFetch(Dh, clamp(p * ds / ms, ivec2(0), ds - 1), 0).r;
			        if (dd < 1.0 && (g >= 1.0 || farLinear(dd, FarScene.z, FarScene.w) < farLinear(g, FarScene.x, FarScene.y))) c += 2;
			    }
			    // bit 2: vanilla had nothing here at G (no sea bed of its own under its water)
			    if (g >= 1.0) c += 4;
			    o = vec4(float(c) / 255.0);
			}
			""";

	/** The owner mask's texture (0: none yet): R8, the code times 1/255: bit 0 vanilla's translucent (water), bit 1 DH, bit 2 vanilla empty at G. */
	static int ownerTexture() {
		return owner ? ownerTex : 0;
	}

	/** Mode 0 (at G, after its prime): the main depth kept; 1 (at W, before its prime): the owner code. Ours bound again after. */
	static void ownerPass(int mode, int mcDepth, float mcNear, float mcFar, int dhDepth, float dhNear, float dhFar) {
		if (!owner || !ownerReady()) return;
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ownFbo);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, mode == 0 ? gTex : ownerTex, 0);
		GL11.glViewport(0, 0, ownW, ownH);
		GL11.glDisable(GL11.GL_DEPTH_TEST);
		GL11.glDisable(GL11.GL_BLEND);
		GL11.glColorMask(true, true, true, true);
		org.lwjgl.opengl.GL20.glUseProgram(ownProgram);
		GL30.glBindVertexArray(vao);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(mcDepth);
		int mcCompare = noCompare();
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(gTex);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE2);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(dhDepth > 0 ? dhDepth : mcDepth);
		int dhCompare = dhDepth > 0 ? noCompare() : GL11.GL_NONE;
		org.lwjgl.opengl.GL20.glUniform1i(uOMc, 0);
		org.lwjgl.opengl.GL20.glUniform1i(uOG, 1);
		org.lwjgl.opengl.GL20.glUniform1i(uODh, 2);
		org.lwjgl.opengl.GL20.glUniform1i(uOMode, mode);
		org.lwjgl.opengl.GL20.glUniform4f(uOScene, mcNear, mcFar, dhDepth > 0 ? dhNear : 0f, dhFar);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		if (dhCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE, dhCompare);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		if (mcCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE, mcCompare);
		bind(false);
	}

	/**
	 * At the end of W (ours bound, the caller's state saved): the owner view over the picture, blended half, no depth. Vanilla's
	 * water is in the picture by then (not with Fabulous: composited later, over this).
	 */
	static void ownerOverlay() {
		if (!owner || ownProgram == 0 || ownerTex == 0) return;
		org.lwjgl.opengl.GL20.glUseProgram(ownProgram);
		GL30.glBindVertexArray(vao);
		GL11.glDisable(GL11.GL_DEPTH_TEST);
		GL11.glDepthMask(false);
		GL11.glEnable(GL11.GL_BLEND);
		org.lwjgl.opengl.GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
		GL11.glColorMask(true, true, true, true);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE3);
		com.mojang.blaze3d.platform.GlStateManager._bindTexture(ownerTex);
		org.lwjgl.opengl.GL20.glUniform1i(uOOwn, 3);
		org.lwjgl.opengl.GL20.glUniform1i(uOMode, 2);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
	}

	private static boolean ownerReady() {
		if (program == 0) return false;
		if (ownProgram == 0) {
			String cover;
			try (java.io.InputStream in = DhGroundComposite.class.getResourceAsStream("/assets/radaraddon/shaders/include/far_cover.glsl")) {
				if (in == null) return false;
				cover = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			} catch (java.io.IOException e) {
				return false;
			}
			int vs = shader(org.lwjgl.opengl.GL20.GL_VERTEX_SHADER, PRIME_VSH), fs = shader(org.lwjgl.opengl.GL20.GL_FRAGMENT_SHADER, "#version 150\n" + cover + "\n" + OWN_MAIN);
			if (vs == 0 || fs == 0) {
				owner = false;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: the owner mask's shader not to be had ({}); off", programError);
				return false;
			}
			int p = org.lwjgl.opengl.GL20.glCreateProgram();
			org.lwjgl.opengl.GL20.glAttachShader(p, vs);
			org.lwjgl.opengl.GL20.glAttachShader(p, fs);
			org.lwjgl.opengl.GL20.glLinkProgram(p);
			org.lwjgl.opengl.GL20.glDeleteShader(vs);
			org.lwjgl.opengl.GL20.glDeleteShader(fs);
			ownProgram = p;
			uOMc = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "Mc");
			uOG = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "G");
			uODh = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "Dh");
			uOMode = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "Mode");
			uOOwn = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "Own");
			uOScene = org.lwjgl.opengl.GL20.glGetUniformLocation(p, "FarScene");
		}
		if (ownFbo == 0 || ownW != fboW || ownH != fboH) {
			if (ownFbo == 0) {
				ownFbo = GL30.glGenFramebuffers();
				gTex = GL11.glGenTextures();
				ownerTex = GL11.glGenTextures();
			}
			ownW = fboW;
			ownH = fboH;
			com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
			com.mojang.blaze3d.platform.GlStateManager._bindTexture(gTex);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, ownW, ownH, 0, GL11.GL_RED, GL11.GL_FLOAT, (java.nio.FloatBuffer) null);
			nearest();
			com.mojang.blaze3d.platform.GlStateManager._bindTexture(ownerTex);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, ownW, ownH, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
			nearest();
		}
		return true;
	}

	private static void nearest() {
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
	}

	/** Bias (design v1 §5): max(floor, rel x distance); the top-face one switchable (AIRC 2: off by default until shown worth it). */
	static double biasFloor = 1.5, biasRel = 0.002, topFloor = 4, topRel = 0.002;
	static boolean topFace;
	/** The water pass: how far (blocks, vertically) the mesh's water must lie over what the scene has (vanilla's water 0.16 under it). */
	static double waterClear = 0.5;
	/** Pass G: the mesh gives way to vanilla's ground anywhere in the loaded square (no distance test there); off: by distance. */
	/** User 12-02 (mesh water and hills over a runway built on the sea, seen level from the ground): on by default. */
	static boolean loadedYield = true;
	/** The pack target owns its own depth. The diagnostic switch still permits a sky-only comparison. */
	static boolean packPrime = true;

	// ---- GPU time: GL_TIMESTAMP pairs per pass, a ring of frames, read when available
	static final int PASS_G = 0, PASS_W = 1, PASSES = 11, RING = 4;
	public static final int CLOUD_DEPTH = 2, CLOUD_MARCH = 3, CLOUD_COMPOSITE = 4;
	public static final int CLOUD_RESOLVE = 5, CLOUD_PREFIX = 6, PRECIPITATION = 7, LIGHTNING = 8;
	public static final int EFFECT_DEPTH = 9, CLOUD_WATER_REPAIR = 10;
	static boolean gpuTiming = Boolean.getBoolean("radar.farmesh.gpuTiming");
	private static final int[][] Q = new int[PASSES][RING * 2];
	private static final boolean[][] PENDING = new boolean[PASSES][RING];
	private static final int[] SLOT = new int[PASSES];
	private static final double[] GPU_LAST = new double[PASSES], GPU_MOST = new double[PASSES], GPU_SUM = new double[PASSES];
	private static final long[] GPU_N = new long[PASSES], CPU_N = new long[PASSES];
	private static final double[] CPU_MOST = new double[PASSES], CPU_SUM = new double[PASSES];

	public static void gpuBegin(int pass) {
		if (!gpuTiming) return;
		harvest(pass);
		int s = SLOT[pass];
		if (PENDING[pass][s]) return; // still not read back: this frame not timed (never waited for)
		if (Q[pass][0] == 0) GL15.glGenQueries(Q[pass]);
		GL33.glQueryCounter(Q[pass][s * 2], GL33.GL_TIMESTAMP);
	}

	public static void gpuEnd(int pass) {
		if (!gpuTiming) return;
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
		if (way == NONE && !com.yourname.radaraddon.dhground.DhGroundConfig.meshComposite()) b.append(" (required for current DH ownership)");
		if (forced > 0) b.append(" [forced ").append(FORCE_NAMES[forced]).append(']');
		if (way == NONE && fabulousWater) b.append("; Fabulous: the water pass against the translucent target's depth (").append(fabulousNoTarget).append(" frames without it)");
		if (way != NONE || lastLegacy != OFF) b.append("; last legacy reason: ").append(REASONS[lastLegacy]);
		b.append("; frames by way:");
		for (int i = 0; i < REASONS.length; i++) if (WAY_FRAMES[i] > 0) b.append(' ').append(i == 0 ? "composite" : i < FORCE_NAMES.length ? FORCE_NAMES[i] : "forced").append('=').append(WAY_FRAMES[i]);
		b.append("; composite midframe failures ").append(midframeFailures);
		b.append("; loaded yield ").append(loadedYield ? "on" : "off").append("; shader-pack prime ").append(packPrime ? "on" : "off");
		if (switchN > 0) {
			b.append("; way switches (last ").append(Math.min(switchN, SWITCHES.length)).append(" of ").append(switchN).append("):");
			java.time.format.DateTimeFormatter t = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(java.time.ZoneId.systemDefault());
			for (int i = Math.max(0, switchN - SWITCHES.length); i < switchN; i++) {
				long[] w = SWITCHES[i % SWITCHES.length];
				b.append(' ').append(t.format(java.time.Instant.ofEpochMilli(w[0]))).append(' ').append(w[1] < 0 ? "start" : w[1] == 0 ? "composite" : FORCE_NAMES[(int) Math.min(w[1], FORCE_NAMES.length - 1)]).append("->").append(w[2] == 0 ? "composite" : FORCE_NAMES[(int) Math.min(w[2], FORCE_NAMES.length - 1)]);
			}
		}
		b.append("; GPU timing ").append(gpuTiming ? "on" : "off (manual only; cached samples below)");
		String[] names = {"G", "W", "cloud depth", "cloud march", "cloud composite", "cloud resolve", "cloud effect prefix", "regional precipitation", "regional lightning", "effect depth", "cloud water repair"};
		for (int p = 0; p < PASSES; p++)
			b.append(String.format(Locale.ROOT, "; %s cpu avg %.3f max %.3f ms, gpu last %.3f avg %.3f max %.3f ms (%d)", names[p], CPU_N[p] == 0 ? 0 : CPU_SUM[p] / CPU_N[p], CPU_MOST[p], GPU_LAST[p], GPU_N[p] == 0 ? 0 : GPU_SUM[p] / GPU_N[p], GPU_MOST[p], GPU_N[p]));
		b.append("; ").append(releases).append(" releases");
		b.append("; with a shader pack the real sea bed under the pack's own water is not drawn (the composite is after the pack's water)");
		return b.toString();
	}

	/** Leaving the world, another dimension, the mesh off: GL objects freed (counted for the 20x enter/leave check). */
	static long releases;

	static void release() {
		boolean queries = false;
		for (int p = 0; p < PASSES; p++) queries |= Q[p][0] != 0;
		fboBroken = false;
		holdLeft = 0;
		if (fbo == 0 && depthTexture == 0 && program == 0 && !queries) return;
		FarWaterCloudCoverage.release();
		if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
		if (depthTexture != 0) GL11.glDeleteTextures(depthTexture);
		fbo = depthTexture = 0;
		if (ownProgram != 0) org.lwjgl.opengl.GL20.glDeleteProgram(ownProgram);
		if (ownFbo != 0) GL30.glDeleteFramebuffers(ownFbo);
		if (gTex != 0) GL11.glDeleteTextures(gTex);
		if (ownerTex != 0) GL11.glDeleteTextures(ownerTex);
		ownProgram = ownFbo = gTex = ownerTex = ownW = ownH = 0;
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

