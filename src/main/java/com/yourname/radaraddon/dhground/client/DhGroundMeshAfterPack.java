package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.client.cloud.PackAtmosphere;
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
	private static int fbo, colourTex, meshDepthTex, sceneCopy, picCopy, w, h, sceneW, sceneH, picW, picH;
	private static int uFogSky;
	// Experimental low-frequency correction, not a blur of the final scene.
	private static int edgeFbo, edgeTex, edgePackTex, edgeW, edgeH, uEdgePass, uEdgeField, uEdgePackField, uEdgeReady;
	private static long edgeRetryAt;
	static long edgeRetries;
	private static int uMeshDepth, uDepthPlanes, uMeshPlanes, uProjScale, uDhOpaque, uHasDhOpaque, uV4Debug, uV4Transport, uV4Geometry, uSceneOpaque, uHasSceneOpaque, uV4Hybrid;
	private static int uV4Region, uV4Seam, uHorizonPts, uHorizonCount, uRegionalStrength, uV5Reconstruct;
	private static final boolean V5_RECONSTRUCT = !Boolean.getBoolean("radar.farmesh.v4e.noReconstruct");
	private static final boolean V4_REGION = !Boolean.getBoolean("radar.farmesh.v4d.noRegion");
	private static final boolean V4_SEAM = !Boolean.getBoolean("radar.farmesh.v4d.noSeam");
	private static int horizonCount, uHorizonUp;
	private static final boolean ROLLED_HORIZON=!Boolean.getBoolean("radar.farmesh.opt.noRolledHorizon");
	private static final float[] HORIZON_UP={0,1};
	// Startup-only experimental controls; normal rendering is mode 0.
	private static final int V4_DEBUG = Math.max(0, Math.min(15, Integer.getInteger("radar.farmesh.v4e.debug", Integer.getInteger("radar.farmesh.v4d.debug", Integer.getInteger("radar.farmesh.v4c.debug", 0)))));
	private static final boolean V4_TRANSPORT = !Boolean.getBoolean("radar.farmesh.v4c.noTransport");
	private static final boolean V4_GEOMETRY = Boolean.getBoolean("radar.farmesh.v4c.geometryFallback");
	private static final boolean V4_HYBRID = !Boolean.getBoolean("radar.farmesh.v4c.noHybrid");
	private static String sceneWaterWay = "unavailable";
	private static Class<?> sceneTargetsClass;
	private static java.lang.reflect.Field sceneTargetsField;
	private static Object packDhCompat;
	private static String packWaterWay = "geometric fallback (not sampled)";
	private static float meshNear, meshFar, meshReach;
	private static int uHighAir, uPlanetCurve, uMeshReach, uPackSun, uPackSunKnown, uPackSkyGrade, uHdrSky, uPlanetGeo, uMacroMap, uMacroMapParams, uMacroSea, uPackCloud, uPackCloudLight, uCloudMacroOffset, uLowWaterHaze;
	private static final boolean LOW_WATER_HAZE = !Boolean.getBoolean("radar.farmesh.opt.noLowWaterHaze");
	private static final boolean PACK_SKY_GRADE = !Boolean.getBoolean("radar.farmesh.opt.noPackSkyGrade");
	private static int program, vao, uMesh, uScene, uDh, uPic, uHasDh, uClouds, uInv, uDip, uSky, uTint, uPrimed, uPackFog, uEdgeFar, uEdgeReach;
	/** This frame's mesh was drawn against the depth prime (the unified composite's per-pixel decision): no sky-only test after. */
	private static boolean primed;
	static long primes;
	private static boolean broken, sceneFresh, passActive;
	private static long fboRetryAt;
	static long fboRetries;
	private static final boolean FRAME_GUARD=!Boolean.getBoolean("radar.farmesh.opt.noFrameGuard");
	private static int capturedFbo=-1;
	private static Object capturedLevel;
	static long staleSceneSkips;
	static void frameStart() {
		DhGroundPackHdr.frameStart();
		hdrViewFresh=false;
		hdrDepthFresh=false;
		fogThisFrame=false;
		if(FRAME_GUARD) { sceneFresh=false; capturedFbo=-1; capturedLevel=null; }
	}
	/** What the last frame used for "is it sky": "scene+DH", or "scene only (why)". */
	static String depthWay = "-";
	// These planes belong to the pack's DH depth returned by getDepthTex(),
	// not necessarily to DH's native renderProxy texture. Never retain old
	// planes after the texture or pipeline stops being available.
	private static float packDhNear, packDhFar;
	private static Class<?> packDhClass;
	private static java.lang.reflect.Method packNearMethod, packFarMethod;
	private static String packDhGuide = "unavailable";
	private static boolean validPlanes(float n, float f) {
		return Float.isFinite(n) && Float.isFinite(f) && n > 0f && f > n;
	}

	private static void packDhPlanes(Object compat, int texture) {
		try {
			Class<?> cls = compat.getClass();
			if (packDhClass != cls || packNearMethod == null || packFarMethod == null) {
				packNearMethod = cls.getMethod("getNearPlane");
				packFarMethod = cls.getMethod("getFarPlane");
				packDhClass = cls;
			}
			// Oculus 1.20.1-new DHCompat.getProjection() uses precisely these
			// two values for the dhProjection uniform. The methods are static
			// in that implementation; Method.invoke also supports instance methods.
			Object n = packNearMethod.invoke(compat), f = packFarMethod.invoke(compat);
			if (n instanceof Number nn && f instanceof Number ff) {
				float near = nn.floatValue(), far = ff.floatValue();
				if (validPlanes(near, far)) {
					packDhNear = near;
					packDhFar = far;
					packDhGuide = "pack DH planes";
					return;
				}
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// Optional compatibility: no guessed projection on failure.
		}
		// For a different pack version, native planes are only a fallback when
		// the actual sampled texture is the native texture.
		if (DhGroundMeshDh.ready(Minecraft.getInstance().getFrameTime())
				&& DhGroundMeshDh.depthTex == texture
				&& validPlanes(DhGroundMeshDh.near, DhGroundMeshDh.far)) {
			packDhNear = DhGroundMeshDh.near;
			packDhFar = DhGroundMeshDh.far;
			packDhGuide = "native matching texture";
		} else {
			packDhGuide = "unavailable (DH depth present, no matching planes)";
		}
	}

	static boolean shadowPass() {
		return com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass();
	}

	/** Iris's DH depth texture, or 0 with depthWay saying why not. */
	static int dhDepth() {
		packDhNear = packDhFar = 0f;
		packDhCompat = null;
		packDhGuide = "unavailable (no pack DH depth)";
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
				packDhPlanes(dh, i);
				packDhCompat = dh;
				return i;
			}
			depthWay = "scene only (no DH depth texture)";
			return 0;
		} catch (Throwable t) {
			depthWay = "scene only (Iris has no DH depth here: " + t.getClass().getSimpleName() + ")";
			return 0;
		}
	}

	// Oculus 1.20.1-new exposes the depth copy made immediately before its DH
	// transparent pass. It is borrowed, not owned by FAR-MESH. A depth change
	// is evidence of a nearer translucent surface, NOT a water material ID.
	// Require the separate water framebuffer: without it Oculus does not copy
	// the opaque depth. Never use the texture from a previous pipeline lookup.
	static int dhOpaqueDepth(int fullDepth) {
		packWaterWay = "geometric fallback (no compatible DH depth pair)";
		Object compat = packDhCompat;
		if (compat == null || fullDepth <= 0 || !validPlanes(packDhNear, packDhFar)) return 0;
		try {
			if (!Boolean.TRUE.equals(compat.getClass().getMethod("hasRenderingEnabled").invoke(compat))) return 0;
			Object internal = compat.getClass().getMethod("getInstance").invoke(compat);
			if (internal == null || internal.getClass().getMethod("getTranslucentFB").invoke(internal) == null) return 0;
			Object value = compat.getClass().getMethod("getDepthTexNoTranslucent").invoke(compat);
			if (value instanceof Integer id && id > 0 && id != fullDepth && GL11.glIsTexture(id)) return id;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// Optional API; do not break the base compositor if unavailable.
		}
		return 0;
	}

	// Oculus 1.20.1-new IrisRenderingPipeline copies depthtex1 in
	// beginTranslucents(). Its RenderTargets field is private. Borrow the
	// texture only for this frame; any incompatible implementation fails closed.
	static int sceneOpaqueDepth(RenderTarget main) {
		if (!sceneFresh || sceneW != main.width || sceneH != main.height) return 0;
		try {
			Object pm = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
			Object pipeline = pm.getClass().getMethod("getPipelineNullable").invoke(pm);
			if (pipeline == null) return 0;
			Class<?> cls = pipeline.getClass();
			if (sceneTargetsClass != cls) {
				sceneTargetsClass = cls;
				sceneTargetsField = null;
				try {
					java.lang.reflect.Field field = cls.getDeclaredField("renderTargets");
					if (field.trySetAccessible()) sceneTargetsField = field;
				} catch (ReflectiveOperationException | RuntimeException ignored) { }
			}
			if (sceneTargetsField == null) return 0;
			Object targets = sceneTargetsField.get(pipeline);
			if (targets == null) return 0;
			Object full = targets.getClass().getMethod("getDepthTexture").invoke(targets);
			if (!(full instanceof Integer fullId) || fullId != main.getDepthTextureId()) return 0;
			Object depth = targets.getClass().getMethod("getDepthTextureNoTranslucents").invoke(targets);
			if (depth == null) return 0;
			Object value = depth.getClass().getMethod("getTextureId").invoke(depth);
			if (value instanceof Integer id && id > 0 && id != fullId && id != sceneCopy && GL11.glIsTexture(id)) return id;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
		return 0;
	}

	// ---- 1. AFTER_WEATHER: the scene's depth kept
	static void keepDepth() {
		hdrDepthFresh=false;
		if (System.nanoTime() < fboRetryAt) { sceneFresh = false; return; }
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		sceneFresh=false;
		if(main.width<=0 || main.height<=0 || main.frameBufferId<=0 || main.getDepthTextureId()<=0) return;
		int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		int tex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		try {
			if (sceneCopy == 0) sceneCopy = GL11.glGenTextures();
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
			if (main.width != sceneW || main.height != sceneH) {
				sceneW = main.width;
				sceneH = main.height;
				allocate2D(GL30.GL_DEPTH_COMPONENT32F, sceneW, sceneH, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT);
				nearest();
				if (!boundSize(sceneW, sceneH)) { sceneW = sceneH = 0; sceneFresh = false; fboRetryAt = System.nanoTime() + 2_000_000_000L; fboRetries++; return; }
			}
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
			if(GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER)!=GL30.GL_FRAMEBUFFER_COMPLETE) return;
			GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, sceneW, sceneH);
			hdrDepthFresh=true; hdrLiveDepth=main.getDepthTextureId();
			capturedFbo=main.frameBufferId;
			capturedLevel=Minecraft.getInstance().level;
			sceneFresh = true;
			copies++;
		} finally {
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex0);
			GL13.glActiveTexture(active);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
		}
	}

	// A null pointer is a PBO offset when PIXEL_UNPACK_BUFFER is bound.
	// Isolate allocations without changing the pack's upload state.
	private static void allocate2D(int internal, int width, int height, int format, int type) {
		int unpack = GL11.glGetInteger(GL30.GL_PIXEL_UNPACK_BUFFER_BINDING);
		if (unpack != 0) GL30.glBindBuffer(GL30.GL_PIXEL_UNPACK_BUFFER, 0);
		try {
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, width, height, 0, format, type, (ByteBuffer) null);
		} finally {
			if (unpack != 0) GL30.glBindBuffer(GL30.GL_PIXEL_UNPACK_BUFFER, unpack);
		}
	}

	private static boolean boundSize(int w, int h) {
		return w > 0 && h > 0 && GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) == w
			&& GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) == h;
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
		if (!DhGroundGlState.worldColourTarget()) {
			clearCapture();
			return false;
		}
		if (broken) return false;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		if (main.width <= 0 || main.height <= 0 || System.nanoTime() < fboRetryAt) return false;
		if (!sceneFresh || FRAME_GUARD && (capturedFbo!=main.frameBufferId || capturedLevel!=Minecraft.getInstance().level || sceneW!=main.width || sceneH!=main.height)) {
			if(FRAME_GUARD) { staleSceneSkips++; sceneFresh=false; }
			return false;
		}
		STATE.save();
		passActive = true;
		boolean started = false;
		try {
		if (fbo == 0 || main.width != w || main.height != h) {
			w = main.width;
			h = main.height;
			if (fbo == 0) {
				fbo = GL30.glGenFramebuffers();
				colourTex = GL11.glGenTextures();
				meshDepthTex = GL11.glGenTextures();
			}
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
			allocate2D(GL11.GL_RGBA8, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE);
			nearest();
			boolean colourSizeOk = boundSize(w, h);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, meshDepthTex);
			allocate2D(GL30.GL_DEPTH_COMPONENT32F, w, h, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT);
			nearest();
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colourTex, 0);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, meshDepthTex, 0);
			boolean depthSizeOk = boundSize(w, h);
			int st = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
			if (st != GL30.GL_FRAMEBUFFER_COMPLETE || !colourSizeOk || !depthSizeOk) {
				// Allocation/resize failures need not disable the pack forever.
				fboRetryAt = System.nanoTime() + 2_000_000_000L;
				fboRetries++;
				w = h = 0; // Force a new allocation even at the same dimensions.
				if (fboRetries == 1 || fboRetries % 30 == 0)
					RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH pack framebuffer incomplete (0x{}); retry scheduled", Integer.toHexString(st));
				return false;
			}
		}
		meshNear = meshFar = meshReach = 0f;
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
		GL11.glViewport(0, 0, w, h);
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
		GL11.glDepthMask(true);
		GL11.glColorMask(true, true, true, true);
		GL11.glClearColor(0, 0, 0, 0);
		GL11.glClearDepth(1.0);
		GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
		// (the mesh drawn with the usual depth test, all colours written (through RenderSystem, so its cache agrees: Iris's write
		// lock puts back what is cached at apply()), and none of what another renderer may leave on that would drop its
		// triangles: clip distances its vertex shader does not write, rasterizer discard; all put back in end())
		GL11.glDepthFunc(GL11.GL_LEQUAL);
		com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, true, true);
		for (int c = 0; c < 8; c++) if ((STATE.clipBits & 1 << c) != 0) GL11.glDisable(GL30.GL_CLIP_DISTANCE0 + c);
		if (STATE.rasterDiscard) GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
		started = true;
		return true;
		} finally {
			if (!started) finishPass();
		}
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
	// Use the intended planes, not the rounded float matrix inversion.
	// The mesh reach remains independent of clipping-plane safety padding.
	static void meshProjection(float near, float far, float reach) {
		meshNear = near;
		meshFar = far;
		meshReach = reach;
	}

	private static final org.joml.Vector3f PRIME_UP = new org.joml.Vector3f();

	static boolean prime(float meshNear, float meshFar, Matrix4f view, boolean dhReady) {
		if (broken || !sceneFresh || sceneCopy == 0 || !DhGroundComposite.primeReady()) return false;
		int dh = dhDepth();
		// The prime compares depths numerically too; feeding it native DH
		// planes for an unrelated pack texture would be just as unsafe.
		// If DH is expected but its pack depth/planes are unavailable, keep
		// the existing sky-only composite instead of covering unknown geometry.
		if ((dh > 0 && !validPlanes(packDhNear, packDhFar)) || (dhReady && dh == 0)) return false;
		float m22 = KEPT_PROJ.m22(), m32 = KEPT_PROJ.m32();
		if (!validPlanes(m32 / (m22 - 1f), m32 / (m22 + 1f)) || !validPlanes(meshNear, meshFar)
				|| !(Math.abs(KEPT_PROJ.m00()) > 1e-5f && Math.abs(KEPT_PROJ.m11()) > 1e-5f)) return false;
		org.joml.Vector3f up = view.transformDirection(PRIME_UP.set(0, 1, 0));
		if (!up.isFinite()) return false;
		// Shadow samplers override the texture's own compare mode. Detach them
		// only for the two raw depth inputs and restore even on a failed draw.
		boolean samplers = org.lwjgl.opengl.GL.getCapabilities().OpenGL33;
		int mcSampler = samplers ? GL30.glGetIntegeri(org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING, 0) : 0;
		int dhSampler = samplers ? GL30.glGetIntegeri(org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING, 1) : 0;
		try {
			if (mcSampler != 0) org.lwjgl.opengl.GL33.glBindSampler(0, 0);
			if (dhSampler != 0) org.lwjgl.opengl.GL33.glBindSampler(1, 0);
			DhGroundComposite.primePack(sceneCopy, m32 / (m22 - 1f), m32 / (m22 + 1f), KEPT_PROJ.m00(), KEPT_PROJ.m11(), dh, packDhNear, packDhFar, meshNear, meshFar, up.x, up.y, up.z);
		} finally {
			if (mcSampler != 0) org.lwjgl.opengl.GL33.glBindSampler(0, mcSampler);
			if (dhSampler != 0) org.lwjgl.opengl.GL33.glBindSampler(1, dhSampler);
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

	/**
	 * V3: one MRT pass at quarter dimensions. Two premultiplied local colour
	 * estimates share the same spatial confidence. No per-frame FBO attachment
	 * changes, synchronous readback, or wait for GPU completion.
	 */
	private static boolean edgeField(RenderTarget main) {
		if (System.nanoTime() < edgeRetryAt || main.width <= 0 || main.height <= 0) return false;
		int ew = Math.max(1, (main.width + 3) / 4), eh = Math.max(1, (main.height + 3) / 4);
		GL13.glActiveTexture(GL13.GL_TEXTURE0 + 5);
		if (edgeFbo == 0) {
			edgeFbo = GL30.glGenFramebuffers();
			edgeTex = GL11.glGenTextures();
			edgePackTex = GL11.glGenTextures();
		}
		if (ew != edgeW || eh != edgeH) {
			boolean sizesOk = true;
			for (int side = 0; side < 2; side++) {
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, side == 0 ? edgeTex : edgePackTex);
				allocate2D(GL30.GL_RGBA16F, ew, eh, GL11.GL_RGBA, GL11.GL_FLOAT);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
				sizesOk &= boundSize(ew, eh);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL13.GL_CLAMP_TO_EDGE);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL13.GL_CLAMP_TO_EDGE);
			}
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, edgeFbo);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, edgeTex, 0);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D, edgePackTex, 0);
			GL20.glDrawBuffers(new int[]{GL30.GL_COLOR_ATTACHMENT0, GL30.GL_COLOR_ATTACHMENT1});
			if (!sizesOk || GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
				edgeRetryAt = System.nanoTime() + 2_000_000_000L;
				edgeRetries++;
				edgeW = edgeH = 0;
				GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
				if (edgeRetries == 1 || edgeRetries % 30 == 0)
					RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH V3 edge MRT unavailable; using unfiltered composite and retrying");
				return false;
			}
			edgeW = ew;
			edgeH = eh;
		}
		// Neither colour output is sampled while attached to the draw FBO.
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
		GL13.glActiveTexture(GL13.GL_TEXTURE0 + 6);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, edgeFbo);
		GL11.glViewport(0, 0, ew, eh);
		GL20.glUniform1i(uEdgePass, 1);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		GL20.glUniform1i(uEdgePass, 0);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
		GL11.glViewport(0, 0, main.width, main.height);
		GL13.glActiveTexture(GL13.GL_TEXTURE0 + 5);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, edgeTex);
		GL13.glActiveTexture(GL13.GL_TEXTURE0 + 6);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, edgePackTex);
		return true;
	}

	static void end(Matrix4f view, Matrix4f proj, double dip, float[] sky, double curve, double curveFrom) {
		frames++;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int dh = 0, dhCompare = GL11.GL_NONE, oldEdgeBinding = -1, oldPackEdgeBinding = -1, oldDepthBinding = -1;
		int opaque = 0, opaqueCompare = GL11.GL_NONE, oldOpaqueBinding = -1;
		int sceneOpaque = 0, sceneOpaqueCompare = GL11.GL_NONE, oldSceneOpaqueBinding = -1;
		int oldMacroBinding=-1, oldMacroSampler=0;
		boolean macroSamplerSaved=false;
		sceneWaterWay = "unavailable";
		packWaterWay = "geometric fallback (not sampled)";
		try {
			if (!ready()) return;
			// Reject a singular projection before any depth-derived colour or
			// ownership work. The existing finally restores the active pass.
			INV.set(proj).mul(view);
			float determinant = INV.determinant();
			if (!Float.isFinite(determinant) || Math.abs(determinant) < 1e-12f || !Double.isFinite(dip)) return;
			INV.invert().get(MATRIX);
			for (int i = 0; i < 16; i++) if (!Float.isFinite(MATRIX.get(i))) return;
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
			GL20.glUniform1i(uEdgeField, 5);
			GL20.glUniform1i(uEdgePackField, 6);
			GL20.glUniform1i(uMeshDepth, 7);
			GL20.glUniform1i(uDhOpaque, 8);
			GL20.glUniform1i(uHasDhOpaque, 0);
			GL20.glUniform1i(uV4Debug, mode == 2 ? V4_DEBUG : 0);
			GL20.glUniform1i(uV4Transport, V4_TRANSPORT ? 1 : 0);
			GL20.glUniform1i(uV4Geometry, V4_GEOMETRY ? 1 : 0);
			GL20.glUniform1i(uV4Hybrid, V4_HYBRID ? 1 : 0);
			GL20.glUniform1i(uV4Region, V4_REGION ? 1 : 0);
			GL20.glUniform1i(uV4Seam, V4_SEAM ? 1 : 0);
			GL20.glUniform1i(uV5Reconstruct, V5_RECONSTRUCT ? 1 : 0);
			GL20.glUniform1i(uHorizonCount, horizonCount);
			GL20.glUniform2fv(uHorizonPts, PTS);
			GL20.glUniform2f(uHorizonUp,HORIZON_UP[0],HORIZON_UP[1]);
			GL20.glUniform1i(uSceneOpaque, 9);
			GL20.glUniform1i(uHasSceneOpaque, 0);
			float mn = KEPT_PROJ.m32() / (KEPT_PROJ.m22() - 1f);
			float mf = KEPT_PROJ.m32() / (KEPT_PROJ.m22() + 1f);
			// dhDepth() resolved the projection of the actual sampled pack texture.
			GL20.glUniform4f(uDepthPlanes, mn, mf, packDhNear, packDhFar);
			GL20.glUniform2f(uMeshPlanes, meshNear, meshFar);
			GL20.glUniform1f(uMeshReach,DhGroundMesh.radialReach(meshReach));
			GL20.glUniform2f(uProjScale, KEPT_PROJ.m00(), KEPT_PROJ.m11());
			GL20.glUniform1i(uEdgePass, 0);
			GL20.glUniform1i(uEdgeReady, 0);
			GL20.glUniform1i(uHasDh, dh > 0 ? 1 : 0);
			GL20.glUniform1i(uPrimed, primed ? 1 : 0);
			GL20.glUniform1i(uClouds, mode);
			GL20.glUniformMatrix4fv(uInv, false, MATRIX);
			GL20.glUniform1f(uDip, (float) dip);
			GL20.glUniform3f(uSky, sky[0], sky[1], sky[2]);
			// (0.1.6.9, bench D 11-25, BSL 8.4.02.2 against the pack's own terrain at the border: at noon the mesh matched (0.975 /
			// 0.974); at dusk its saturation was 0.456 of the pack's, at midnight and in rain its brightness 0.80, in rain its
			// saturation 1.23. Brought to the pack's by how much of each the frame has: the sunset's glow, the night, the rain)
			float toneB = 1f, toneS = 1f, hazeDensity = 1f, hazeExp = 1.6f, hazeHeight = 64f, hazeMost = 0f, regionalStrength = 0f;
			net.minecraft.client.multiplayer.ClientLevel lv = Minecraft.getInstance().level;
			// Geometry confidence must use real camera height even if weather toning is disabled.
			if (lv != null) hazeHeight = (float) Math.max(8, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y - lv.getSeaLevel());
			if (lv != null && DhGroundConfig.meshShaderWeatherTone()) {
				float pt = Minecraft.getInstance().getFrameTime(), rain = lv.getRainLevel(pt);
				double sunY = Math.cos(2 * Math.PI * lv.getTimeOfDay(pt));
				// Preserve the verified noon look; fade the experimental regional sky in at twilight.
				regionalStrength = (1f - smooth(0.12f, 0.40f, (float) Math.abs(sunY))) * (1f - 0.65f * rain);
				float night = (float) Math.max(0, Math.min(1, (-sunY - 0.05) / 0.25));
				toneB = 1f + 0.256f * Math.max(night, rain);
				// (the pack's haze: its "clear day" from the sun's height and the rain, as BSL has them)
				float sunVis = (float) Math.max(0, Math.min(0.1, sunY + 0.05)) * 10f, clear = sunVis * (1 - rain);
				hazeDensity = (1f + 0.5f * rain) / (0.25f + 0.75f * clear);
				hazeExp = 1.25f + 0.35f * clear;
				hazeMost = (float) DhGroundConfig.meshShaderHaze();
				// (bench B 11-25, the same build in a game: with the saturation raised in the sunset's glow the far band came out a
				// bright yellow against the pack's orange haze: a hue apart, not too little colour; the dusk left as it was)
				toneS = 1f - 0.188f * rain;
			}
			// (the scene's depth at 96 blocks, by the projection kept with the depth: nearer things are not the border)
			GL20.glUniform1f(uEdgeFar, (-KEPT_PROJ.m22() + KEPT_PROJ.m32() / 96f) * 0.5f + 0.5f);
			GL20.glUniform1f(uEdgeReach, (float) DhGroundConfig.meshShaderEdgeBlur());
			boolean overworld = lv != null && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD;
			float highHeight = overworld ? (float) (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y - lv.getSeaLevel()) : 0f;
			float highAir = DhGroundHighAir.weight(highHeight);
			// Pic is only bound to the copied pack image in blend mode.
			// Do not sample the mesh FBO as if it were sky in cover/horizon.
			boolean highSkyReady = mode == 2 && sceneFresh && picCopy != 0
				&& sceneW == main.width && sceneH == main.height
				&& picW == main.width && picH == main.height
				&& Float.isFinite(proj.m00()) && Float.isFinite(proj.m11())
				&& Math.abs(proj.m00()) > 0.00001f && Math.abs(proj.m11()) > 0.00001f
				&& Double.isFinite(dip);
			float highSky = overworld && highSkyReady && fogThisFrame && fogTex != 0 && DhGroundConfig.meshSky() ? DhGroundHighAir.skyWeight(highHeight) : 0f;
			float dry = 0f, sunX = 0f, sunYHigh = 1f;
			if (overworld) {
				float pt = Minecraft.getInstance().getFrameTime();
				double angle = 2 * Math.PI * lv.getTimeOfDay(pt);
				sunX = (float)-Math.sin(angle);
				sunYHigh = (float)Math.cos(angle);
				dry = 1f - Math.max(lv.getRainLevel(pt), lv.getThunderLevel(pt));
			}
			var packSun=overworld?DhGroundPackSun.direction(lv):null;
			GL20.glUniform3f(uPackSun,packSun==null?sunX:packSun.x,packSun==null?sunYHigh:packSun.y,packSun==null?0f:packSun.z);
			GL20.glUniform1i(uPackSunKnown,packSun==null?0:1);
			GL20.glUniform1i(uPackSkyGrade, PACK_SKY_GRADE ? 1 : 0);
			GL20.glUniform1f(uLowWaterHaze, LOW_WATER_HAZE && fogThisFrame && fogTex != 0 && overworld ? (float)(smooth(200f,600f,hazeHeight)*(1f-smooth(2000f,4000f,hazeHeight))) : 0f);
			GL20.glUniform1i(uHdrSky, DhGroundPackHdr.applied() ? 1 : 0);
			// Physical altitude must not depend on the optional weather-tone path.
			// Do not substitute a sampled fog colour on a frame without a completed sample.
			GL20.glUniform4f(uHighAir, fogThisFrame ? highAir : 0f, highAir > 0f || highSky > 0f ? highHeight : 0f, highSky, dry);
			GL20.glUniform2f(uPlanetCurve, (float)curve, (float)curveFrom);
			var geoCam=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
			GL20.glUniform3f(uPlanetGeo,(float)(geoCam.x*0.000001),(float)(geoCam.z*0.000001),
			    overworld && !Boolean.getBoolean("radar.farmesh.opt.noProceduralPlanet") && Double.isFinite(geoCam.x) && Double.isFinite(geoCam.z)?1f:0f);
			// Restore a coherent cloud sheet over the synthetic ground.
			float ptCloud=Minecraft.getInstance().getFrameTime();
			boolean packCloud=overworld && highSky>0f && curve>0 && DhGroundConfig.meshClouds()
			    && PACK_SKY_GRADE && !Boolean.getBoolean("radar.farmesh.opt.noOuterClouds");
			GL20.glUniform4f(uPackCloud,DhGroundMesh.CLOUD_X,DhGroundMesh.CLOUD_Z,
			    packCloud?(float)Math.max(0,geoCam.y-DhGroundConfig.meshCloudY()):0f,packCloud?highSky:0f);
			GL20.glUniform2f(uCloudMacroOffset,DhGroundMesh.CLOUD_MACRO_X,DhGroundMesh.CLOUD_MACRO_Z);
			if(packCloud){
			    var cl=lv.getCloudColor(ptCloud);
			    GL20.glUniform3f(uPackCloudLight,(float)cl.x,(float)cl.y,(float)cl.z);
			}
			// A separate unit, never alias the pack's colour or depth attachments.
			GL20.glUniform1i(uMacroMap,10);
			GL20.glUniform4f(uMacroMapParams,0f,0f,0f,0f);
			GL13.glActiveTexture(GL13.GL_TEXTURE0+10);
			oldMacroBinding=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			boolean macroSamplerSupported=org.lwjgl.opengl.GL.getCapabilities().OpenGL33;
			if(macroSamplerSupported){
			    oldMacroSampler=GL30.glGetIntegeri(org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING,10);
			    macroSamplerSaved=true;
			    org.lwjgl.opengl.GL33.glBindSampler(10,0);
			}
			boolean macroActive=macroSamplerSupported && overworld && highSky>0f && curve>0 && highHeight>8000
			    && DhGroundConfig.meshTruthHeights() && DhGroundL1Feed.macroNow()
			    && net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons");
			var macroSnapshot=macroActive?DhGroundMacroLod.snapshot():null;
			int macroId=DhGroundMacroLod.prepare(macroSnapshot,geoCam.x,geoCam.z,meshReach,overworld?lv.getSeaLevel():0,macroActive);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D,macroId!=0?macroId:colourTex);
			if(macroId!=0){
			    GL20.glUniform1f(uMacroSea,lv.getSeaLevel());
			    GL20.glUniform4f(uMacroMapParams,DhGroundMacroLod.offsetX(macroSnapshot,geoCam.x),DhGroundMacroLod.offsetZ(macroSnapshot,geoCam.z),
			        DhGroundMacroLod.invExtent(),DhGroundMacroLod.inner(meshReach));
			}
			GL20.glUniform4f(uPackFog, hazeDensity, hazeExp, hazeHeight, mode == 2 ? hazeMost : 0f);
			GL20.glUniform1f(uRegionalStrength, mode == 2 && fogFresh ? regionalStrength : 0f);
			GL20.glUniform4f(uTint, (float) DhGroundConfig.meshShaderBrightness() * toneB, (float) DhGroundConfig.meshShaderSaturation() * toneS, (float) DhGroundConfig.meshShaderContrast(), (float) DhGroundConfig.meshShaderWarmth());
			// EdgeReach=0 is a true off switch for the extra pass.
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + 5);
			oldEdgeBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + 6);
			oldPackEdgeBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, colourTex);
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + 7);
			oldDepthBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, meshDepthTex);
			// Unit 8 borrows the pre-translucent DH depth only while the existing
			// edge pass is enabled. No new framebuffer, texture allocation or copy.
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + 8);
			oldOpaqueBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + 9);
			oldSceneOpaqueBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
			if (mode == 2 && hazeMost > 0f && DhGroundConfig.meshShaderEdgeBlur() > 0.0) {
				int candidate = dhOpaqueDepth(dh);
				if (candidate > 0) {
					GL13.glActiveTexture(GL13.GL_TEXTURE2);
					int dw = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
					int dhh = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
					GL13.glActiveTexture(GL13.GL_TEXTURE0 + 8);
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, candidate);
					int ow = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
					int oh = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
					if (dw == ow && dhh == oh && dw == main.width && dhh == main.height && dw > 0 && dhh > 0) {
						opaque = candidate;
						opaqueCompare = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
						if (opaqueCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
						GL20.glUniform1i(uHasDhOpaque, 1);
						packWaterWay = "DH dual-depth candidate (scene geometric; not material ID)";
					} else {
						GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
						packWaterWay = "geometric fallback (DH depth size mismatch)";
					}
				}
				if (V4_HYBRID || V4_DEBUG == 2) {
					int sceneCandidate = sceneOpaqueDepth(main);
					if (sceneCandidate > 0 && sceneCandidate != dh && sceneCandidate != opaque) {
						GL13.glActiveTexture(GL13.GL_TEXTURE0 + 9);
						GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCandidate);
						int sw = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
						int sh = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
						if (sw == main.width && sh == main.height && sw > 0 && sh > 0) {
							sceneOpaque = sceneCandidate;
							sceneOpaqueCompare = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
							if (sceneOpaqueCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
							GL20.glUniform1i(uHasSceneOpaque, 1);
							sceneWaterWay = "depthtex1 candidate";
						} else {
							GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
							sceneWaterWay = "size mismatch";
						}
					}
				}
				// High above the deck use the same quarter-size field for the
				// footprint of *resident* tiles, including holes after a teleport.
				if (edgeField(main)) GL20.glUniform1i(uEdgeReady, highHeight > 2500f && highAir > 0f ? 2 : 1);
			}
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			FarFxDepth.publish(meshDepthTex, meshNear, meshFar);
			if (V4_DEBUG == 0 && hdrFrameReady(main)) {
				// After the pack's final pass and our terrain. No draw into its gbuffer or weather programmes.
				PackAtmosphere.draw(main, KEPT_VIEW, KEPT_PROJ, sceneCopy, dh, packDhNear, packDhFar,
					meshDepthTex, meshNear, meshFar, packCloud ? highSky * smooth(8000f, 18000f, (float)geoCam.y - DhGroundConfig.meshCloudY()) : 0f);
			}
		} finally {
			if(oldMacroBinding>=0){
				GL13.glActiveTexture(GL13.GL_TEXTURE0+10);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D,oldMacroBinding);
				if(macroSamplerSaved) org.lwjgl.opengl.GL33.glBindSampler(10,oldMacroSampler);
			}
			if (oldSceneOpaqueBinding >= 0) {
				GL13.glActiveTexture(GL13.GL_TEXTURE0 + 9);
				if (sceneOpaque > 0 && sceneOpaqueCompare != GL11.GL_NONE) {
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneOpaque);
					GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, sceneOpaqueCompare);
				}
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldSceneOpaqueBinding);
			}
			if (oldOpaqueBinding >= 0) {
				GL13.glActiveTexture(GL13.GL_TEXTURE0 + 8);
				if (opaque > 0 && opaqueCompare != GL11.GL_NONE) {
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, opaque);
					GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, opaqueCompare);
				}
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldOpaqueBinding);
			}
			if (oldDepthBinding >= 0) {
				GL13.glActiveTexture(GL13.GL_TEXTURE0 + 7);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldDepthBinding);
			}
			if (oldPackEdgeBinding >= 0) {
				GL13.glActiveTexture(GL13.GL_TEXTURE0 + 6);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldPackEdgeBinding);
			}
			if (oldEdgeBinding >= 0) {
				GL13.glActiveTexture(GL13.GL_TEXTURE0 + 5);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldEdgeBinding);
			}
			// Restore the compare mode on DH's actual binding, not the active sampler.
			if (dh > 0 && dhCompare != GL11.GL_NONE) {
				GL13.glActiveTexture(GL13.GL_TEXTURE2);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, dh);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, dhCompare);
			}
			sceneFresh = false;
			primed = false;
			finishPass();
		}
	}

	// Called on exceptional exits before end(), too. Never leave the private FBO bound.
	static void abort() { if (passActive) finishPass(); }

	private static void clearCapture() {
		sceneFresh = hdrViewFresh = hdrDepthFresh = primed = false;
		capturedLevel = null;
		capturedFbo = -1;
	}

	/** The sky needn't wait for the first terrain plan. Only the current world/depth pair is usable. */
	static void skyOnly() {
		if (!DhGroundGlState.worldColourTarget() || V4_DEBUG != 0 || !PackAtmosphere.enabled()) {
			clearCapture();
			return;
		}
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		if (!hdrFrameReady(main)) {
			clearCapture();
			return;
		}
		STATE.save();
		try {
			for (int c = 0; c < 8; c++) if ((STATE.clipBits & 1 << c) != 0) GL11.glDisable(GL30.GL_CLIP_DISTANCE0 + c);
			if (STATE.rasterDiscard) GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
			int dh = dhDepth();
			PackAtmosphere.draw(main, KEPT_VIEW, KEPT_PROJ, sceneCopy, dh, packDhNear, packDhFar,
				0, 0f, 0f, 0f);
		} finally {
			clearCapture();
			STATE.restore(org.lwjgl.opengl.GL.getCapabilities().OpenGL40);
		}
	}
	private static void finishPass() {
		if (!passActive) return;
		passActive = false;
		try {
			if (querying) { querying = false; GL15.glEndQuery(GL15.GL_SAMPLES_PASSED); }
		} finally {
			sceneFresh = false;
			primed = false;
			STATE.restore();
			STATE.syncCaches();
		}
	}

	private static final Matrix4f INV = new Matrix4f();
	private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

	// ---- the camera as it was for the level (Fable 11-24: not made up without the view bobbing): kept at AFTER_WEATHER, used at
	// AFTER_LEVEL, whose event's pose is not the camera's any more (bench spb6-diag: no fragment drawn with it)
	private static final Matrix4f KEPT_VIEW = new Matrix4f(), KEPT_PROJ = new Matrix4f();

	private static boolean hdrViewFresh, hdrDepthFresh;
	private static int hdrLiveDepth;
	static void keepView(Matrix4f pose, Matrix4f projection) {
		hdrViewFresh=sceneFresh && hdrDepthFresh;
		KEPT_VIEW.set(pose);
		KEPT_PROJ.set(projection);
	}

	static boolean hdrFrameReady(RenderTarget main) {
		return hdrViewFresh && hdrDepthFresh && sceneFresh && hdrLiveDepth==main.getDepthTextureId() && capturedLevel == Minecraft.getInstance().level && capturedFbo == main.frameBufferId
			&& sceneW == main.width && sceneH == main.height && sceneCopy != 0;
	}
	static int hdrSceneDepth() { return sceneCopy; }

	static Matrix4f view() {
		return KEPT_VIEW;
	}

	static Matrix4f projection() {
		return KEPT_PROJ;
	}

	/** The pack turned off, or meshWithShaders: our frame buffer, textures and program let go (made again when next wanted). */
	static void release() {
		PackAtmosphere.release();
		DhGroundPackHdr.release();
		abort();
		broken = false;
		fboRetryAt = 0;
		if (fbo == 0 && sceneCopy == 0 && program == 0 && picCopy == 0 && query == 0 && edgeFbo == 0) return;
		if (edgeFbo != 0) GL30.glDeleteFramebuffers(edgeFbo);
		if (edgeTex != 0) GL11.glDeleteTextures(edgeTex);
		if (edgePackTex != 0) GL11.glDeleteTextures(edgePackTex);
		edgeFbo = edgeTex = edgePackTex = edgeW = edgeH = 0;
		edgeRetryAt = 0;
		if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
		if (colourTex != 0) GL11.glDeleteTextures(colourTex);
		if (meshDepthTex != 0) GL11.glDeleteTextures(meshDepthTex);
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
		horizonCount = 0;
		fbo = colourTex = meshDepthTex = sceneCopy = picCopy = program = vao = query = 0;
		w = h = sceneW = sceneH = picW = picH = 0;
		sceneFresh = false;
		capturedFbo=-1; capturedLevel=null;
		released++;
	}

	static long released;

	// ---- SP-B lighting (Fable 11-24: "lit like the pack", no jump in look next to what the pack draws)
	private static int fogFbo, fogTex, fogProgram, uFogPic, uFogPts, uFogCount, uFogFallback, uFogKeep, uFogWeights, uFogSolarFilter, uFogScene, uFogDh, uFogHasDh;
	private static boolean fogFresh, fogThisFrame;
	private static final float[] PTS = new float[16], FOG_WEIGHTS = new float[8];
	static String lightWay = "-";

	/**
	 * Before the tiles (our frame buffer bound): the picture copied; the sky's colour taken from it just over the horizon (8
	 * places across the screen, the two brightest left out: the sun's disc, a cloud), into a 1 x 1 texture blended with the last
	 * frames' (smooth in time, no read-back); the shader set to FarMode 1 with the sun's way (view space) and colour, and the
	 * sky's texture on Sampler2. Our frame buffer bound again after.
	 */
	static boolean light(net.minecraft.client.renderer.ShaderInstance sh, Matrix4f view, Matrix4f proj, double dip, net.minecraft.client.multiplayer.ClientLevel l, float partial, float[] fallback) {
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		if (!DhGroundMeshSky.validProjection(view, proj) || !Double.isFinite(dip)) return false;
		if (!copyPicture(main)) { fboRetryAt = System.nanoTime() + 2_000_000_000L; fboRetries++; return false; }
		int n = horizonPoints(view, proj, dip);
		horizonCount = n;
		double th = 2 * Math.PI * l.getTimeOfDay(partial);
		float solarFilter = l.dimension() == net.minecraft.world.level.Level.OVERWORLD
			? DhGroundHighAir.skyWeight(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y - l.getSeaLevel()) : 0f;
		fogSolarWeights(n, DhGroundPackSun.direction(l), solarFilter);
		if (fogReady()) {
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fogFbo);
			GL11.glViewport(0, 0, 1, 1);
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glEnable(GL11.GL_BLEND);
			GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
			org.lwjgl.opengl.GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
			GL20.glUseProgram(fogProgram);
			GL30.glBindVertexArray(vao);
			GL13.glActiveTexture(GL13.GL_TEXTURE3);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, picCopy);
			GL20.glUniform1i(uFogPic, 3);
			// Never estimate the common haze colour from an occupied horizon
			// pixel (mountain, ship, or DH island). No CPU readback.
			GL13.glActiveTexture(GL13.GL_TEXTURE1);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneCopy);
			GL20.glUniform1i(uFogScene, 1);
			int fogDh = dhDepth(), oldCompare = GL11.GL_NONE;
			GL13.glActiveTexture(GL13.GL_TEXTURE2);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, fogDh > 0 ? fogDh : sceneCopy);
			if (fogDh > 0) {
				oldCompare = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
				if (oldCompare != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
			}
			GL20.glUniform1i(uFogDh, 2);
			GL20.glUniform1i(uFogHasDh, fogDh > 0 ? 1 : 0);
			GL20.glUniform2fv(uFogPts, PTS);
			GL20.glUniform1i(uFogCount, n);
			GL20.glUniform1fv(uFogWeights, FOG_WEIGHTS);
			GL20.glUniform1f(uFogSolarFilter, solarFilter);
			GL20.glUniform3f(uFogFallback, fallback[0], fallback[1], fallback[2]);
			GL20.glUniform1f(uFogKeep, fogFresh ? 0.12f : 1f);
			try {
				GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			} finally {
				if (fogDh > 0 && oldCompare != GL11.GL_NONE) {
					GL13.glActiveTexture(GL13.GL_TEXTURE2);
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, fogDh);
					GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, oldCompare);
				}
			}
			fogFresh = true;
			fogThisFrame = true;
			GL11.glDisable(GL11.GL_BLEND);
			GL20.glUseProgram(0);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			GL11.glViewport(0, 0, w, h);
			GL11.glEnable(GL11.GL_DEPTH_TEST);
		}
		// the sun: vanilla's sky turns about x by the day's angle after a quarter turn about y: at noon straight up, rising in +x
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
		if (fogThisFrame) queryBegin(); // exclude the 1x1 sky sampling pass
		return fogThisFrame;
	}

	private static float smooth(float a, float b, float x) {
		float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	/** Up to 8 places (uv, in PTS) across the screen where the way is 1 degree over the horizon; how many there are. */
	private static int horizonPoints(Matrix4f view, Matrix4f proj, double dip) {
		INV.set(proj).mul(view).invert();
		double target = -dip + Math.toRadians(1);
		if(ROLLED_HORIZON) return DhGroundHorizonSampler.sample((x,y)->elevation((float)x,(float)y),target,PTS,HORIZON_UP);
		HORIZON_UP[0]=0; HORIZON_UP[1]=1;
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

	// Use the same inverse clip ray as packRay. Only eight CPU probes;
	// no new GPU pass or readback. Preserve the old low-altitude estimator.
	private static void fogSolarWeights(int n, org.joml.Vector3f sun, float filter) {
		for (int i = 0; i < n; i++) {
			float weight = 1f;
			if (filter > 0f && sun != null) {
				INV.transform(RAY.set(2f*PTS[2*i]-1f, 2f*PTS[2*i+1]-1f, 0f, 1f));
				double len = Math.sqrt((double)RAY.x*RAY.x + (double)RAY.y*RAY.y + (double)RAY.z*RAY.z);
				if (!(len > 1e-12) || !Double.isFinite(len)) weight = 0f;
				else {
					float d = (float)((RAY.x*sun.x + RAY.y*sun.y + RAY.z*sun.z)/len) * (RAY.w < 0f ? -1f : 1f);
					weight = 1f - smooth(0.8660254f, 0.9902681f, d);
				}
			}
			FOG_WEIGHTS[i] = 1f - filter*(1f-weight);
		}
	}

	private static final String FOG_FSH = """
			#version 150
			out vec4 o;
			uniform sampler2D Pic; uniform vec2 Pts[8]; uniform int Count; uniform vec3 Fallback; uniform float Keep;
			uniform float Weights[8]; uniform float SolarFilter;
			uniform sampler2D Scene, Dh; uniform int HasDh;
			float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
			bool clearDepth(sampler2D tex, vec2 p) {
			    ivec2 sz = textureSize(tex,0);
			    if (any(lessThanEqual(sz,ivec2(0)))) return false;
			    return texelFetch(tex,clamp(ivec2(p*vec2(sz)),ivec2(0),sz-ivec2(1)),0).r >= 0.99999;
			}
			void main() {
			    vec3 c[8]; float l[8]; bool valid[8];
			    int b1 = -1, b2 = -1, count = 0;
			    for (int i = 0; i < Count; i++) {
			        valid[i] = clearDepth(Scene, Pts[i]) && (HasDh == 0 || clearDepth(Dh, Pts[i]));
			        if (!valid[i]) continue;
			        count++;
			        c[i] = texture(Pic, Pts[i]).rgb; l[i] = lum(c[i]);
			        if (b1 < 0 || l[i] > l[b1]) { b2 = b1; b1 = i; } else if (b2 < 0 || l[i] > l[b2]) b2 = i;
			    }
			    vec3 sum = vec3(0.0); float k = 0.0;
			    for (int i = 0; i < Count; i++) if (valid[i] && (count < 5 || (i != b1 && i != b2))) {
			        float w = clamp(Weights[i],0.0,1.0);
			        sum += c[i]*w; k += w;
			    }
			    // A nearly empty set must not let the last tiny sun-contaminated
			    // sample define the whole fog colour. Fall back continuously.
			    vec3 estimate = k > 0.0001 ? sum/k : Fallback;
			    float confidence = mix(1.0,smoothstep(0.0,1.5,k),SolarFilter);
			    o = vec4(mix(Fallback,estimate,confidence), Keep);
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
			uFogScene = GL20.glGetUniformLocation(p, "Scene");
			uFogDh = GL20.glGetUniformLocation(p, "Dh");
			uFogHasDh = GL20.glGetUniformLocation(p, "HasDh");
			uFogPts = GL20.glGetUniformLocation(p, "Pts");
			uFogCount = GL20.glGetUniformLocation(p, "Count");
			uFogFallback = GL20.glGetUniformLocation(p, "Fallback");
			uFogKeep = GL20.glGetUniformLocation(p, "Keep");
			uFogWeights = GL20.glGetUniformLocation(p, "Weights[0]");
			uFogSolarFilter = GL20.glGetUniformLocation(p, "SolarFilter");
			fogProgram = p; // owned now, released on target allocation failure
			fogTex = GL11.glGenTextures();
			GL13.glActiveTexture(GL13.GL_TEXTURE3);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, fogTex);
			allocate2D(GL30.GL_RGBA16F, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT);
			nearest();
			fogFbo = GL30.glGenFramebuffers();
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fogFbo);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, fogTex, 0);
			boolean complete = boundSize(1, 1) && GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
			if (!complete) {
				GL30.glDeleteFramebuffers(fogFbo);
				GL11.glDeleteTextures(fogTex);
				GL20.glDeleteProgram(fogProgram);
				fogFbo = fogTex = fogProgram = 0;
				fogFresh = false;
				fboRetryAt = System.nanoTime() + 2_000_000_000L;
				fboRetries++;
				return false;
			}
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
		beginTier(mv,proj,shader);
		try { buffer.draw(); } finally { shader.clear(); }
	}

	/** Set the tier-constant shader inputs and lift Iris's write lock once. */
	static void beginTier(Matrix4f mv,Matrix4f proj,net.minecraft.client.renderer.ShaderInstance shader) {
		// The mesh uses its own perspective near/far planes, not the pack's.
		if (meshFar == 0f) {
			meshNear = proj.m32() / (proj.m22() - 1f);
			meshFar = proj.m32() / (proj.m22() + 1f);
		}
		DhGroundObjectQuadGpu.samplers(shader);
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
		// Apply/unlock can restore a shadow pass's cull state or write masks.
		// Both windings of the skirts must reach the same private depth target.
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
		GL11.glDisable(GL11.GL_CULL_FACE);
		GL11.glDisable(GL11.GL_BLEND);
		GL11.glColorMask(true, true, true, true);
		GL11.glDepthMask(true);
		GL11.glEnable(GL11.GL_DEPTH_TEST);
		GL11.glDepthFunc(GL11.GL_LEQUAL);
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


	private static boolean copyPicture(RenderTarget main) {
		GL13.glActiveTexture(GL13.GL_TEXTURE3);
		if (picCopy == 0) picCopy = GL11.glGenTextures();
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, picCopy);
		if (main.width != picW || main.height != picH) {
			picW = main.width;
			picH = main.height;
			allocate2D(GL11.GL_RGBA8, picW, picH, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE);
			nearest();
			if (!boundSize(picW, picH)) { picW = picH = 0; return false; }
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, picW, picH);
		return true;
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
			out vec4 o; out vec4 oPack;
			uniform sampler2D Mesh; uniform sampler2D Scene; uniform sampler2D Dh; uniform sampler2D Pic; uniform sampler2D FogSky;
			uniform sampler2D EdgeField; uniform sampler2D EdgePackField; uniform sampler2D MeshDepth;
			uniform sampler2D DhOpaque; uniform int HasDhOpaque;
			uniform int V4Debug; uniform int V4Transport; uniform int V4Geometry;
			uniform int V4Region; uniform int V4Seam; uniform int V5Reconstruct;
			uniform vec2 HorizonPts[8]; uniform int HorizonCount; uniform float RegionalStrength;
			uniform vec2 HorizonUp;
			uniform sampler2D SceneOpaque; uniform int HasSceneOpaque; uniform int V4Hybrid;
			uniform vec4 DepthPlanes; uniform vec2 MeshPlanes; uniform vec2 ProjScale;
			uniform int HasDh; uniform int Primed; uniform int Clouds; uniform mat4 Inv; uniform float Dip; uniform vec3 Sky; uniform vec4 Tint; uniform vec4 PackFog; uniform float EdgeFar; uniform float EdgeReach;
			uniform int EdgePass; uniform int EdgeReady;
			// x terrain transition, y altitude, z sky transition, w dry weather.
			uniform vec4 HighAir;
			uniform vec2 PlanetCurve;
			uniform vec3 PlanetGeo;
			uniform vec4 PackCloud;
			uniform vec3 PackCloudLight;
			uniform sampler2D MacroMap;
			uniform vec4 MacroMapParams;
			uniform float MacroSea;
			uniform vec3 PackSun;
			uniform int PackSunKnown;
			uniform int PackSkyGrade, HdrSky;
			uniform float MeshReach;
			uniform float LowWaterHaze;
			float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
			bool inside(vec2 p) { return all(greaterThanEqual(p, vec2(0.0))) && all(lessThanEqual(p, vec2(1.0))); }
			// Depth and material ownership must never interpolate across a silhouette.
			// Each attachment may have a different resolution (DH / shader packs).
			float skyDepthAt(sampler2D depthTex, vec2 p) {
			    ivec2 ss = textureSize(depthTex, 0);
			    if (any(lessThanEqual(ss,ivec2(0)))) return -1.0;
			    ivec2 at = clamp(ivec2(p * vec2(ss)), ivec2(0), ss - ivec2(1));
			    return texelFetch(depthTex, at, 0).r;
			}
			bool dhAt(vec2 p) {
			    if (HasDh != 1) return false;
			    float d = skyDepthAt(Dh,p);
			    return d >= 0.0 && d < 0.99999;
			}
			float meshTag(vec2 p) {
			    ivec2 ss = textureSize(Mesh,0);
			    if (any(lessThanEqual(ss,ivec2(0)))) return 0.0;
			    return texelFetch(Mesh,clamp(ivec2(p*vec2(ss)),ivec2(0),ss-ivec2(1)),0).a;
			}
			// One owner classification for the correction field and final composite.
			// 0: protected near geometry or sky, 1: mesh, 2: pack/DH far terrain.
			int owner(vec2 p) {
			    if (!inside(p)) return 0;
			    float tag = meshTag(p);
			    if (Primed == 1 && tag >= 0.5) return 1;
			    float sd = skyDepthAt(Scene,p);
			    if (!(sd >= 0.0)) return 0;
			    bool dh = dhAt(p);
			    if (tag >= 0.5 && sd >= 0.99999 && !dh) return 1;
			    if ((sd < 0.99999 && sd >= EdgeFar) || (sd >= 0.99999 && dh)) return 2;
			    return 0;
			}
			// The private mesh FBO retains the actual generated water-face tag.
			// It is NOT a claim that predicted water exists in the real world.
			bool meshWater(vec2 p) {
			    float tag = meshTag(p);
			    return tag > 0.60 && tag < 0.90;
			}
			vec3 packRay(vec2 p) {
			    vec4 q = Inv * vec4(p * 2.0 - 1.0, 0.0, 1.0);
			    float len2 = dot(q.xyz,q.xyz);
			    if (!(len2 > 1e-12)) return vec3(0.0,1.0,0.0);
			    return q.xyz*inversesqrt(len2)*(q.w < 0.0 ? -1.0 : 1.0);
			}
			float elevation(vec2 p) { return asin(clamp(packRay(p).y,-1.0,1.0)); }
			// Perspective depth in block units. Return 0 when the projection is not known.
			float axialDepth(float d, vec2 planes) {
			    if (!(planes.x > 0.0 && planes.y > planes.x && d >= 0.0 && d < 1.0)) return 0.0;
			    return planes.x * planes.y / max(planes.y * (1.0 - d) + planes.x * d, 0.00001);
			}
			float terrainDepth(vec2 p, int kind) {
			    if (kind == 1) return axialDepth(skyDepthAt(MeshDepth,p), MeshPlanes);
			    float sd = skyDepthAt(Scene,p);
			    if (sd < 0.99999) return axialDepth(sd, DepthPlanes.xy);
			    if (dhAt(p)) return axialDepth(skyDepthAt(Dh,p), DepthPlanes.zw);
			    return 0.0;
			}
			float rayLength(vec2 p) {
			    vec2 q = (p * 2.0 - 1.0) / max(abs(ProjScale), vec2(0.00001));
			    return length(vec3(q, 1.0));
			}
			vec3 applyMeshTone(vec3 inputColor) {
			    vec3 c = (inputColor - 0.5) * Tint.z + 0.5;
			    c = mix(vec3(lum(c)), c, Tint.y);
			    return max(c * vec3(1.0 + Tint.w, 1.0, 1.0 - Tint.w) * Tint.x, 0.0);
			}
			vec3 meshTone(vec2 p) { return applyMeshTone(texture(Mesh,p).rgb); }
			// Effective display-space transmittance: preserve V4b's weather-calibrated
			// optical depth and haze cap. This is NOT BSL's physical scattering LUT.
			float atmosphereT(float distance, float elev) {
			    float fx = clamp(distance, 0.0, 60000.0) / 1024.0 * PackFog.x;
			    fx = min(fx, (fx - 0.8) * 0.25 + 0.8);
			    float oldT = 1.0 - min(1.0 - exp(-2.0 * pow(max(fx, 0.0), PackFog.y)), PackFog.w);
			    if (HighAir.x <= 0.0) return oldT;
			    // Geometry is deliberately bent on a small artistic planet.
			    // Its downward component is not the physical air column.
			    // Use horizontal distance and sea-relative height instead.
			    float horizontal = max(0.0, distance * cos(elev));
			    float h = max(HighAir.y, 1.0);
			    float slant = max(0.055, h / length(vec2(horizontal, h)));
			    float columnT = 1.0 - min(1.0 - exp(-0.20 * mix(1.0,1.55,1.0-HighAir.w) / slant), PackFog.w);
			    return mix(oldT, max(oldT, columnT), HighAir.x);
			}
			float meshDistance(vec2 p, float elev) {
			    float z = terrainDepth(p, 1);
			    // An unmeasured mountain has no sea-plane intersection. Use the
			    // far limit even above the horizon, independent of eye bob.
			    if (!(z > 0.0) && !meshWater(p))
			        return MeshPlanes.y > 0.0 ? min(MeshPlanes.y, 4000000.0) : 0.0;
			    if (HighAir.x > 0.0) {
			        // The legacy 60 km cap is for its old fog formula only. A high
			        // view can reach much farther, and needs the actual slant length.
			        if (z > 0.0) return clamp(z * rayLength(p), 0.0, 4000000.0);
			        // No measured depth: ease away from the legacy fallback.
			        // Never jump from a 60 km estimate to a 4M estimate at 2500m.
			        float oldD = elev < -0.0005 ? min(PackFog.z / tan(-elev), 60000.0) : 60000.0;
			        float estimated = clamp(HighAir.y / max(-sin(elev), 0.0005), 0.0, 4000000.0);
			        return mix(oldD, estimated, HighAir.x);
			    }
			    return z > 0.0 ? min(z * rayLength(p), 60000.0)
			        : (elev < -0.0005 ? min(PackFog.z / tan(-elev), 60000.0) : 60000.0);
			}
			// Sample the nearby azimuth along the pre-existing horizon probes.
			// Accept only depth-clear sky, not an island or DH/scene water surface.
			// Smooth spatial weights and the temporal global sky limit flicker.
			vec3 regionalAir(vec2 p) {
			    vec3 base = clamp(texture(FogSky, vec2(0.5)).rgb, 0.0, 1.0);
			    vec3 sum = base * 0.45;
			    float count = 0.45;
			    for (int k = 0; k < 8; k++) {
			        if (k >= HorizonCount) break;
			        vec2 up = dot(HorizonUp,HorizonUp)>0.5 ? normalize(HorizonUp) : vec2(0.0,1.0);
			        vec2 at = HorizonPts[k] + up * 0.025;
			        if (!inside(at) || skyDepthAt(Scene,at) < 0.99999 || dhAt(at)) continue;
			        float w = 1.0 - smoothstep(0.0, 0.32, abs(dot(at-p,vec2(up.y,-up.x))));
			        if (w <= 0.0) continue;
			        vec3 c = texture(Pic, at).rgb;
			        // Bound each probe against the temporally smoothed sky
			        // to avoid a sun disc or cloud defining a whole region.
			        c = base + clamp(c - base, vec3(-0.18), vec3(0.18));
			        sum += c * w;
			        count += w;
			    }
			    return clamp(sum / count, 0.0, 1.0);
			}
			vec3 fogFreshForHighAir() {
			    vec3 c = clamp(texture(FogSky, vec2(0.5)).rgb, 0.0, 1.0);
			    return dot(c,c)>0.00001 ? c : clamp(Sky,0.0,1.0);
			}
			vec3 oldAir(vec2 p) {
			    bool behindTerrain = Primed == 1 && (skyDepthAt(Scene,p) < 0.99999 || dhAt(p));
			    return behindTerrain ? texture(FogSky, vec2(0.5)).rgb : texture(Pic, p).rgb;
			}
			vec3 waterAir(vec2 p, vec3 old) {
			    if (V4Region == 0 || RegionalStrength <= 0.0 || !meshWater(p)) return old;
			    vec3 air = regionalAir(p);
			    // Only change the haze source; leave base water shading and
			    // atmosphereT's weather/distance curve untouched. A broad,
			    // bounded twilight correction applies before seam matching.
			    float w = 0.75 * RegionalStrength * smoothstep(0.025, 0.22, length(air - old));
			    return clamp(old + w * clamp(air - old, vec3(-0.20), vec3(0.20)), 0.0, 1.0);
			}
			// Use the drawn mesh's depth; retain the old sea-plane estimate only as fallback.
			// In the primed path a terrain pixel behind mesh is not a sky reference.
			vec3 packAirTarget(vec2 p,float elev);
			vec3 highAirSun();
			float packSolarKeep(float d);
			vec3 meshShown(vec2 p, float elev) {
			    vec3 c = meshTone(p);
			    if (Clouds != 2) return c;
			    vec3 base = texture(FogSky, vec2(0.5)).rgb;
			    if (!meshWater(p)) {
			        // Pic contains the finished sky *behind* this opaque surface.
			        // Luminance cannot establish cloud depth. Even a small change
			        // in camera height can slide a bright cloud across a ridge.
			        vec3 air = clamp(base, 0.0, 1.0);
			        if (HighAir.z > 0.0) air = mix(air, packAirTarget(p,elev), HighAir.x * HighAir.z);
			        float haze = 1.0 - atmosphereT(meshDistance(p,elev), elev);
			        // Keep relief through display-space haze at low altitude.
			        // Restore the full slant column smoothly for orbital views.
			        float strength = mix(mix(0.82, 0.60, HighAir.w), 1.0, HighAir.x);
			        return mix(c, air, haze * strength);
			    }
			    vec3 pic = texture(Pic, p).rgb;
			    bool behindTerrain = Primed == 1 && (skyDepthAt(Scene,p) < 0.99999 || dhAt(p));
			    if (behindTerrain) pic = base;
			    float hi = max(pic.r, max(pic.g, pic.b));
			    float sat = hi <= 0.0 ? 0.0 : (hi - min(pic.r, min(pic.g, pic.b))) / hi;
			    float over = smoothstep(-Dip - 0.02, -Dip + 0.02, elev);
			    float cloud = behindTerrain ? 0.0 : (1.0 - smoothstep(mix(0.08, 0.18, over), mix(0.24, 0.40, over), sat))
			        * smoothstep(0.08, 0.22, length(pic - base)) * smoothstep(0.03, 0.12, lum(pic) - lum(base));
			    cloud *= 1.0 - HighAir.x * mix(0.80,1.0,smoothstep(-0.04,0.025,elev+Dip));
			    if(PackCloud.w>0.0) cloud*=1.0-PackCloud.w;
			    // Do not classify a pack solar highlight as a translucent cloud
			    // laid over a real mesh surface. Keep the existing low-air path.
			    if (HighAir.x > 0.0 && cloud > 0.0)
			        cloud *= 1.0-HighAir.x*packSolarKeep(dot(packRay(p),highAirSun()));
			    c = mix(c, pic, cloud);
			    float hazeFar = meshDistance(p, elev);
			    // Preserve the water cloud detection and haze used by seam matching.
			    // At full high-air weight the regional estimate is unused.
			    vec3 air = pic;
			    // Use one stable haze input before the regional estimate so the
			    // directional probe is not run twice. Cloud overlay stays above.
			    if (LowWaterHaze > 0.0)
			        air = mix(air, clamp(base,0.0,1.0), LowWaterHaze);
			    if (HighAir.x < 1.0) air = waterAir(p, air);
			    if (HighAir.x > 0.0) {
			        // A picture pixel may be a white cloud or solar bloom. Do not
			        // use that as the optical column's source at high altitude.
			        vec3 terminal = clamp(base,0.0,1.0);
			        if (HighAir.z > 0.0) terminal = mix(terminal,packAirTarget(p,elev),HighAir.z);
			        air = mix(air, terminal, HighAir.x);
			    }
			    return mix(c, air, (1.0 - cloud) * (1.0 - atmosphereT(hazeFar, elev)));
			}
			// Depth guide is deliberately soft: a mismatch can be an actual cliff,
			// or a prediction error. No claim of true land/water material IDs.
			float depthGuide(float a, float b) {
			    // Unknown depth cannot justify mixing potentially unrelated surfaces.
			    // Fail closed; report the missing projection in status().
			    if (a <= 0.0 || b <= 0.0) return 0.0;
			    return 1.0 - smoothstep(0.28, 1.25, abs(log(a / b)));
			}
			// Approximate sea-relative height from the actual depth and view ray.
			// This is a geometric confidence, not a water/material ID. The existing
			// haze height is clamped to >= 8, so low/underwater cameras fail closed.
			float surfaceHeight(vec2 p, float z) {
			    return PackFog.z + z * rayLength(p) * sin(elevation(p));
			}
			float seaConfidence(vec2 p, float z) {
			    if (!(z > 0.0 && PackFog.z > 8.0)) return 0.0;
			    float h = abs(surfaceHeight(p, z));
			    // Allow depth quantization and moderate projection error, but
			    // do not classify high plateaus as open water.
			    float tolerance = clamp(z * 0.003, 4.0, 18.0);
			    return 1.0 - smoothstep(tolerance, tolerance * 2.0, h);
			}
			// Depth differences are translucent-surface evidence, never a true
			// material ID. Scene uses depthtex1; DH uses its own opaque snapshot.
			bool dualWaterCandidate(vec2 p) {
			    float front = skyDepthAt(Scene,p);
			    float back;
			    vec2 planes;
			    if (front < 0.99999) {
			        if (HasSceneOpaque == 0) return false;
			        ivec2 sz = textureSize(Scene, 0);
			        ivec2 at = clamp(ivec2(p * vec2(sz)), ivec2(0), sz - ivec2(1));
			        front = texelFetch(Scene, at, 0).r;
			        back = texelFetch(SceneOpaque, at, 0).r;
			        planes = DepthPlanes.xy;
			    } else {
			        if (HasDhOpaque == 0 || HasDh == 0) return false;
			        ivec2 sz = textureSize(Dh, 0);
			        ivec2 at = clamp(ivec2(p * vec2(sz)), ivec2(0), sz - ivec2(1));
			        front = texelFetch(Dh, at, 0).r;
			        back = texelFetch(DhOpaque, at, 0).r;
			        planes = DepthPlanes.zw;
			    }
			    if (!(front >= 0.0 && front < 0.99999 && back <= 1.0 && back - front > 0.0000002)) return false;
			    float z = axialDepth(front, planes);
			    if (z <= 0.0 || seaConfidence(p, z) <= 0.0) return false;
			    if (back == 1.0) return true;
			    float zb = axialDepth(back, planes);
			    return zb > z + max(0.5, z * 0.001);
			}
			bool packWaterCandidate(vec2 p) {
			    // Keep V4b's one-way reference fallback on scene-owned pixels.
			    // The reverse correction below NEVER uses this weaker fallback.
			    if (skyDepthAt(Scene,p) < 0.99999 || HasDhOpaque == 0) return true;
			    return dualWaterCandidate(p);
			}
			// Apply the same filter to anchor, ring search, refinement and mean.
			int waterPairOwner(vec2 p) {
			    int kind = owner(p);
			    if (kind == 1 && !meshWater(p)) return 0;
			    if (kind == 2 && !packWaterCandidate(p)) {
			        // Opt-in A/B only: V4b geometry with reduced weight, never a material ID.
			        if (V4Geometry == 0 || seaConfidence(p, terrainDepth(p, 2)) <= 0.0) return 0;
			    }
			    return kind;
			}
			// Test local relief in world height, not raw screen depth: even flat
			// sea has a steep depth gradient near the horizon. Only same-owner
			// samples participate, so the owner transition itself is not a cliff.
			float smoothSurface(vec2 p, int kind, float z) {
			    if (z <= 0.0) return 0.0;
			    float h = surfaceHeight(p, z);
			    vec2 px = 4.0 / vec2(textureSize(Scene, 0));
			    float relief = 0.0;
			    for (int k = 0; k < 4; k++) {
			        vec2 dir = k == 0 ? vec2(1,0) : k == 1 ? vec2(-1,0)
			                 : k == 2 ? vec2(0,1) : vec2(0,-1);
			        vec2 at = p + dir * px;
			        if (owner(at) != kind) continue;
			        float zd = terrainDepth(at, kind);
			        if (zd <= 0.0) continue;
			        relief = max(relief, abs(surfaceHeight(at, zd) - h));
			    }
			    float tolerance = clamp(z * 0.002, 2.0, 12.0);
			    return 1.0 - smoothstep(tolerance, tolerance * 3.0, relief);
			}
			// Full-resolution pack-write guard. Require a strong dual-depth
			// candidate at the receiver and coherent same-source water neighbours.
			// A nearby pack land/foliage sample vetoes the write, not just its weight.
			float packWriteConfidence(vec2 p) {
			    if (V4Hybrid == 0 || owner(p) != 2 || !dualWaterCandidate(p)) return 0.0;
			    float z = terrainDepth(p, 2);
			    float sea = seaConfidence(p, z);
			    if (sea < 0.85) return 0.0;
			    float h = surfaceHeight(p, z);
			    bool scene = skyDepthAt(Scene,p) < 0.99999;
			    vec2 px = 2.0 / vec2(textureSize(Scene, 0));
			    int support = 0;
			    for (int k = 0; k < 4; k++) {
			        vec2 dir = k == 0 ? vec2(1,0) : k == 1 ? vec2(-1,0) : k == 2 ? vec2(0,1) : vec2(0,-1);
			        vec2 at = p + dir * px;
			        int kind = owner(at);
			        if (V4Seam != 0 && (kind == 0 || (kind == 1 && !meshWater(at)))) return 0.0;
			        if (kind != 2) continue;
			        if ((skyDepthAt(Scene,at) < 0.99999) != scene || !dualWaterCandidate(at)) return 0.0;
			        float zd = terrainDepth(at, 2);
			        if (zd <= 0.0 || seaConfidence(at, zd) < 0.85 || abs(surfaceHeight(at, zd) - h) > clamp(z * 0.001, 1.5, 6.0)) return 0.0;
			        support++;
			    }
			    if (support < 2) return 0.0;
			    if (V4Seam != 0) {
			        // Diagonal neighbours catch thin treetops missed by the
			        // cardinal cross. Mesh land and protected geometry veto
			        // reverse writes near silhouettes. No new write authority.
			        for (int k = 0; k < 4; k++) {
			            vec2 dir = vec2(k % 2 == 0 ? -1.0 : 1.0, k < 2 ? -1.0 : 1.0);
			            vec2 at = p + dir * px * 1.5;
			            int kind = owner(at);
			            if (kind == 0 || (kind == 1 && !meshWater(at))) return 0.0;
			            if (kind != 2) continue;
			            if ((skyDepthAt(Scene,at) < 0.99999) != scene || !dualWaterCandidate(at)) return 0.0;
			            float zd = terrainDepth(at, 2);
			            if (zd <= 0.0 || seaConfidence(at, zd) < 0.85 || abs(surfaceHeight(at, zd) - h) > clamp(z * 0.001, 1.5, 6.0)) return 0.0;
			        }
			    }
			    return sea * smoothSurface(p, 2, z);
			}
			vec3 sourceColour(vec2 p, int kind) {
			    return clamp(kind == 1 ? meshShown(p, elevation(p)) : texture(Pic, p).rgb, 0.0, 1.0);
			}
			// Directional, inward half-disc avoids sampling across the seam.
			// Mesh samples require their generated water-face tag; pack samples
			// require the depth candidate (or explicitly enabled geometric A/B).
			vec3 localMean(vec2 p, int kind, vec2 radius, vec2 inward) {
			    vec3 anchor = sourceColour(p, kind);
			    float z = terrainDepth(p, kind);
			    float h = kind == 2 ? surfaceHeight(p, z) : 0.0;
			    vec3 sum = anchor * 2.0;
			    float count = 2.0;
			    for (int k = 0; k < 8; k++) {
			        float angle = float(k) * 0.7853981634;
			        vec2 dir = vec2(cos(angle), sin(angle));
			        if (dot(dir, inward) < -0.05) continue;
			        vec2 at = p + dir * radius;
			        if (waterPairOwner(at) != kind) continue;
			        float zd = terrainDepth(at, kind);
			        float guide = depthGuide(z, zd);
			        if (kind == 2 && z > 0.0 && zd > 0.0) {
			            float tol = clamp(z * 0.004, 5.0, 24.0);
			            guide *= seaConfidence(at, zd);
			            if (!packWaterCandidate(at)) guide *= 0.35;
			            guide *= 1.0 - smoothstep(tol, tol * 3.0, abs(surfaceHeight(at, zd) - h));
			        }
			        if (guide <= 0.0) continue;
			        vec3 c = sourceColour(at, kind);
			        float w = guide * (1.0 - 0.85 * smoothstep(0.08, 0.35, length(c - anchor)));
			        sum += c * w;
			        count += w;
			    }
			    return sum / count;
			}
			// Reproject the observed pack tone over the SMALL difference in path
			// length. C = T*surface + (1-T)*air; transport only a bounded local
			// residual in display RGB, because Pic is already tone-mapped by BSL.
			vec3 transportReference(vec3 b, vec2 pm, vec2 pb, float zm, float zb) {
			    if (V4Transport == 0 || zm <= 0.0 || zb <= 0.0) return b;
			    float tm = atmosphereT(zm * rayLength(pm), elevation(pm));
			    float tb = atmosphereT(zb * rayLength(pb), elevation(pb));
			    if (tb < 0.12) return b; // inversion ill-conditioned in dense fog
			    float ratio = clamp(tm / tb, 0.80, 1.25);
			    vec3 air = V4Region != 0 && RegionalStrength > 0.0
			        ? mix(clamp(texture(FogSky, vec2(0.5)).rgb, 0.0, 1.0), regionalAir(pm), RegionalStrength)
			        : clamp(texture(FogSky, vec2(0.5)).rgb, 0.0, 1.0);
			    vec3 transported = air + (b - air) * ratio;
			    return clamp(b + 0.5 * clamp(transported - b, vec3(-0.06), vec3(0.06)), 0.0, 1.0);
			}
			// Refine the actual owner transition, not the material-candidate edge.
			// Called only for hits on the first successful ring.
			float refineOwner(vec2 p, vec2 hit, int here) {
			    float lo = 0.0, hi = 1.0;
			    for (int k = 0; k < 5; k++) {
			        float t = (lo + hi) * 0.5;
			        if (owner(mix(p, hit, t)) == here) lo = t;
			        else hi = t;
			    }
			    return (lo + hi) * 0.5;
			}
			// Seek an inset water reference, away from the mixed silhouette pixel.
			// If thin or discontinuous water prevents an inset, keep the verified hit.
			vec2 insetReference(vec2 boundary, vec2 inward, vec2 pixel, int kind, vec2 fallback) {
			    for (int k = 0; k < 3; k++) {
			        vec2 at = boundary + inward * pixel * (2.0 + 3.0 * float(k));
			        if (waterPairOwner(at) == kind) return at;
			    }
			    return fallback;
			}
			// V4c hybrid: directional asymmetric matching with a shared effective atmosphere.
			// Reuses both quarter-size MRT targets; no depth writes.
			// Independent ownership hint: populate even when colour pairing fails.
			// This avoids starving the full-resolution search precisely where the
			// legacy field cannot find a suitable reference. Hint-only texels
			// carry zero mesh alpha and are ignored by colour reconstruction.
			float coarseSearchHint(vec2 p) {
			    int kind = owner(p);
			    if (kind == 0 || (kind == 1 && !meshWater(p))) return 0.0;
			    if (kind == 2 && V4Hybrid == 0) return 0.0;
			    vec2 px = 1.0 / vec2(textureSize(Scene, 0));
			    float reach = min(24.0, EdgeReach * float(textureSize(Scene,0).y) + 4.0);
			    if (reach < 2.0) return 0.0;
			    for (int k = 0; k < 8; k++) {
			        float angle = float(k) * 0.7853981634;
			        vec2 dir = vec2(cos(angle), sin(angle));
			        if (owner(p + dir * px * min(6.0, reach)) == 3-kind ||
			            owner(p + dir * px * reach) == 3-kind) return 0.25;
			    }
			    return 0.0;
			}
			// The nominal circular limit alone cannot catch an incomplete ring.
			// Trace the actual coverage tag outwards at quarter resolution. Clamp
			// screen edges rather than inventing a gap at the camera border.
			float coverageInset(vec2 p) {
			    if (meshTag(p) < .5) return 0.0;
			    vec2 size = vec2(textureSize(Mesh,0));
			    float span = max(12.0,size.y*.16), best = span;
			    for (int d=0; d<8; ++d) {
			        vec2 stepUV = vec2(cos(.78539816*float(d)),sin(.78539816*float(d))) / size;
			        float lo = 0.0;
			        for (int i=0; i<6; ++i) {
			            float hi = min(best, span*exp2(float(i)-5.0));
			            if (meshTag(clamp(p+stepUV*hi,vec2(0),vec2(1))) < .5) {
			                for (int j=0; j<5; ++j) {
			                    float mid = .5*(lo+hi);
			                    if (meshTag(clamp(p+stepUV*mid,vec2(0),vec2(1))) < .5) hi=mid;
			                    else lo=mid;
			                }
			                best=lo;
			                break;
			            }
			            if (hi>=best) break;
			            lo=hi;
			        }
			    }
			    return smoothstep(.03,1.0,best/span);
			}
			void buildEdge(vec2 p) {
			    o = vec4(0.0); oPack = vec4(0.0);
			    if (HighAir.y > 2500.0) {
			        o.r = coverageInset(p);
			        return;
			    }
			    float geometryHint = V5Reconstruct != 0 ? coarseSearchHint(p) : 0.0;
			    oPack.a = geometryHint;
			    int here = waterPairOwner(p);
			    if (here == 0) return;
			    if (here == 2 && seaConfidence(p, terrainDepth(p, 2)) <= 0.0) return;
			    vec2 size = vec2(textureSize(Scene, 0));
			    vec2 radius = EdgeReach * vec2(size.y / size.x, 1.0);
			    vec2 hit = p;
			    float best = 2.0, boundaryT = 0.0;
			    int wanted = here == 1 ? 2 : 1;
			    float inner = clamp(4.0 / max(EdgeReach * size.y, 1.0), 0.035, 0.25);
			    for (int ring = 0; ring < 4; ring++) {
			        float r = ring == 0 ? inner : (ring == 1 ? max(inner, 0.22) : (ring == 2 ? 0.55 : 1.0));
			        for (int k = 0; k < 8; k++) {
			            float angle = (float(k) + float(ring % 2) * 0.5) * 0.7853981634;
			            vec2 at = p + vec2(cos(angle), sin(angle)) * radius * r;
			            if (waterPairOwner(at) != wanted) continue;
			            float t = refineOwner(p, at, here);
			            if (r * t < best) { best = r * t; hit = at; boundaryT = t; }
			        }
			        if (best <= 1.0) break;
			    }
			    if (best > 1.0) return;
			    // The ray may leave one owner and cross sky/land before the hit.
			    // Refuse a discontinuous crossing rather than mixing distant islands.
			    bool crossed = false;
			    for (int k = 1; k <= 5; k++) {
			        int along = owner(mix(p, hit, float(k) / 6.0));
			        if (along == 0 || (crossed && along == here)) return;
			        if (along == wanted) crossed = true;
			    }
			    vec2 dir = normalize((hit - p) * size);
			    vec2 boundary = mix(p, hit, boundaryT);
			    vec2 meshIn = here == 1 ? -dir : dir;
			    vec2 pm = insetReference(boundary, meshIn, 1.0 / size, 1, here == 1 ? p : hit);
			    vec2 pb = insetReference(boundary, -meshIn, 1.0 / size, 2, here == 2 ? p : hit);
			    // Reject paths crossing a protected gap: the endpoints must remain near
			    // the same interface, rather than jumping across an island/sky pixel.
			    if (length((pm - pb) * size) > max(24.0, EdgeReach * size.y * 0.35)) return;
			    float zm = terrainDepth(pm, 1), zb = terrainDepth(pb, 2);
			    float open = seaConfidence(pb, zb);
			    if (open <= 0.0) return;
			    open *= smoothSurface(pb, 2, zb);
			    float compatibility = depthGuide(zm, zb);
			    if (!packWaterCandidate(pb)) compatibility *= 0.35;
			    // Narrow the correction on uncertain references, not on valid open sea.
			    float reach = mix(0.45, 1.0, clamp(compatibility * open, 0.0, 1.0));
			    float fade = 1.0 - smoothstep(0.04, reach, best);
			    float weight = fade * compatibility * open;
			    if (weight <= 0.00001) return;
			    vec2 localRadius = min(radius * 0.12, 12.0 / size);
			    vec3 m = localMean(pm, 1, localRadius, meshIn);
			    vec3 b = localMean(pb, 2, localRadius, -meshIn);
			    // Fade transport out exactly at the seam: the observed reference is
			    // authoritative there, even when the fitted atmosphere is imperfect.
			    // Keep the shared seam reference in observed display RGB in V4d.
			    // Transport used to vary with ring distance and could form a second
			    // contour. Regional air now acts upstream on the mesh instead.
			    if (V4Seam == 0) b = mix(b, transportReference(b, pm, pb, zm, zb), smoothstep(0.04, 0.45, best));
			    // Asymmetric shared target: the pack contributes at most 30%
			    // of the adjustment, only within a narrow, verified water strip.
			    // Encode the share in the ratio of the two existing MRT alphas.
			    float seamPixels = best * EdgeReach * size.y;
			    float share = 0.0;
			    if (V5Reconstruct == 0 && V4Hybrid != 0 && seamPixels < 14.0) {
			        float budget = 0.30;
			        // Use the same luminance budget on both sides of the
			        // shared target; do not demand a dark pack-side strip.
			        if (V4Seam != 0) budget = min(budget, 0.012 / max(lum(b - m), 0.00001));
			        share = budget * packWriteConfidence(pb) * (1.0 - smoothstep(2.0, 14.0, seamPixels));
			    }
			    // V4e uses the spare alpha ratio for a padded spatial search hint,
			    // not a reverse-write share. The full-res owner test is authoritative.
			    float nearHint = 0.5 * (1.0 - smoothstep(18.0, 28.0, seamPixels));
			    float packAlpha = V5Reconstruct != 0
			        ? weight + max(geometryHint, weight * nearHint)
			        : weight * (1.0 + share);
			    o = vec4(m * weight, weight);
			    oPack = vec4(b * packAlpha, packAlpha);
			}
			// Explicit four-tap reconstruction. Reject unrelated local mesh tones
			// before combining corrections; do not amplify sparse field coverage.
			void sampleEdge(vec2 p, vec3 original, int kind, out vec3 mm, out vec3 bb, out float w, out float share) {
			    ivec2 sz = textureSize(EdgeField, 0);
			    vec2 q = p * vec2(sz) - 0.5;
			    ivec2 base = ivec2(floor(q));
			    vec2 f = fract(q);
			    mm = vec3(0.0); bb = vec3(0.0); w = 0.0; share = 0.0;
			    for (int k = 0; k < 4; k++) {
			        ivec2 off = ivec2(k % 2, k / 2);
			        ivec2 at = clamp(base + off, ivec2(0), sz - ivec2(1));
			        float bilinear = (off.x == 0 ? 1.0-f.x : f.x) * (off.y == 0 ? 1.0-f.y : f.y);
			        vec4 m = texelFetch(EdgeField, at, 0), b = texelFetch(EdgePackField, at, 0);
			        float a = m.a;
			        if (a <= 0.00001 || b.a <= 0.00001 || bilinear <= 0.0) continue;
			        vec3 mc = m.rgb / m.a, bc = b.rgb / b.a;
			        float similar = mix(0.25, 1.0, 1.0 - smoothstep(0.10, 0.40, length((kind == 1 ? mc : bc) - original)));
			        if (V4Seam != 0) {
			            // A pack texel from a different material cannot drive
			            // a strong correction through quarter-size interpolation.
			            float error = length((kind == 1 ? mc : bc) - original);
			            similar = mix(0.10, 1.0, 1.0 - smoothstep(0.12, 0.38, error));
			        }
			        float kWeight = bilinear * a * similar;
			        mm += mc * kWeight; bb += bc * kWeight; w += kWeight;
			        if (V5Reconstruct == 0) share += clamp(b.a / m.a - 1.0, 0.0, 0.30) * kWeight;
			    }
			    if (w > 0.00001) { mm /= w; bb /= w; share /= w; }
			}
			// Limit luminance after the actual per-channel target-envelope clamp.
			// Scale the entire correction toward zero, rather than clipping
			// channels independently again (which could add colour fringes).
			vec3 luminanceBudget(vec3 original, vec3 corrected, float dark, float light) {
			    float dy = lum(corrected - original);
			    float factor = dy < 0.0 ? min(1.0, dark / max(-dy, 0.000001)) : min(1.0, light / max(dy, 0.000001));
			    return mix(original, corrected, factor);
			}
			vec3 harmonizeWater(vec2 p, vec3 original, int kind) {
			    vec3 mm, bb; float w, share;
			    sampleEdge(p, original, kind, mm, bb, w, share);
			    if (w <= 0.00001) return original;
			    vec3 target = mix(bb, mm, share);
			    if (kind == 2) {
			        if (share <= 0.00001) return original;
			        float guard = packWriteConfidence(p);
			        if (guard <= 0.0) return original;
			        // Only the water receiver is changed; preserve its residual,
			        // with a hard cap of 0.06 (about 15/255) in display RGB.
			        vec3 delta = clamp(w * guard * (target - bb), vec3(-0.06), vec3(0.06));
			        vec3 corrected = clamp(clamp(original + delta, min(original, target), max(original, target)), 0.0, 1.0);
			        return V4Seam == 0 ? corrected : luminanceBudget(original, corrected, 0.012, 0.025);
			    }
			    vec3 delta = clamp(target - mm, vec3(-0.35), vec3(0.35));
			    vec3 corrected = original + w * delta;
			    // Recover V3.2's gentle shared-tone convergence only on the mesh.
			    // The receiver's original/target interval prevents added overshoot.
			    float damping = V4Hybrid == 0 ? 0.0 : 0.20 * smoothstep(0.65, 0.98, w);
			    if (V4Seam != 0) {
			        // Avoid a second narrow damping contour; use a continuous
			        // weight from zero, with less suppression of water detail.
			        damping = V4Hybrid == 0 ? 0.0 : 0.12 * w * w;
			    }
			    corrected = mix(corrected, target, damping);
			    corrected = clamp(clamp(corrected, min(original, target), max(original, target)), 0.0, 1.0);
			    // Mesh may still need a genuine broad negative correction.
			    // Cap only excessive darkening; scale with the field support.
			    return V4Seam == 0 ? corrected : luminanceBudget(original, corrected, 0.09 * w, 0.24 * w);
			}
			// V4e: coarse MRT provides broad mesh-only matching and an optional
			// search hint. The inner seam is evaluated at actual screen pixels.
			// This is a bounded directional distance estimate, not a global SDF.
			bool nearOwnerEdge(vec2 p, int kind, vec2 px) {
			    for (int k = 0; k < 8; k++) {
			        float angle = float(k) * 0.7853981634;
			        vec2 dir = vec2(cos(angle), sin(angle));
			        if (owner(p + px * dir) == 3-kind || owner(p + 4.0 * px * dir) == 3-kind) return true;
			    }
			    return false;
			}
			// Use the same water predicates on both sides. The pack geometry
			// fallback is a reference only; it cannot authorize a reverse write.
			bool seamWater(vec2 p, int kind) {
			    if (owner(p) != kind) return false;
			    if (kind == 1) return meshWater(p);
			    // When a scene depth pair is present, demand its evidence here
			    // just as for DH. Geometry-only references remain available
			    // through the broad fallback, not the fine seam search.
			    if (skyDepthAt(Scene,p) < 0.99999 && HasSceneOpaque != 0 && !dualWaterCandidate(p)) return false;
			    if (!packWaterCandidate(p)) return false;
			    return seaConfidence(p, terrainDepth(p, 2)) > 0.35;
			}
			bool seamAnchor(vec2 boundary, vec2 inward, vec2 px, int kind, out vec2 at) {
			    for (int k = 0; k < 3; k++) {
			        at = boundary + inward * px * (1.5 + 2.0 * float(k));
			        if (seamWater(at, kind)) return true;
			        // Never skip across an unrelated silhouette.
			        if (owner(at) == kind || owner(at) == 0) return false;
			    }
			    return false;
			}
			// A symmetric tangent filter, measured at the screen resolution.
			// The central sample remains authoritative; reject dissimilar
			// world heights and colors rather than importing an island's tone.
			vec3 seamTone(vec2 at, vec2 tangent, vec2 px, int kind) {
			    vec3 center = sourceColour(at, kind);
			    float z = terrainDepth(at, kind);
			    float h = surfaceHeight(at, z);
			    vec3 sum = center * 2.0;
			    float total = 2.0;
			    for (int k = 0; k < 2; k++) {
			        float t = k == 0 ? -2.5 : 2.5;
			        vec2 q = at + tangent * px * t;
			        if (!seamWater(q, kind)) continue;
			        float zd = terrainDepth(q, kind);
			        if (zd <= 0.0 || z <= 0.0) continue;
			        if (abs(surfaceHeight(q, zd) - h) > clamp(z * 0.002, 2.0, 10.0)) continue;
			        vec3 c = sourceColour(q, kind);
			        float w = depthGuide(z, zd) * (1.0 - smoothstep(0.09, 0.27, length(c-center)));
			        sum += c * w;
			        total += w;
			    }
			    return sum / total;
			}
			// Locate a nearby actual owner transition, refine it on the ray,
			// then use inset water samples on its two sides. At most four
			// eight-direction rings; only run near an existing coarse field
			// or a real nearby transition (fills small coarse-field holes).
			bool localSeam(vec2 p, int kind, out float signedDistance, out vec3 m, out vec3 b, out float confidence, out float share) {
			    signedDistance = kind == 1 ? 18.0 : -18.0;
			    m = vec3(0.0); b = vec3(0.0); confidence = 0.0; share = 0.0;
			    if (kind == 2 && V4Hybrid == 0) return false;
			    vec2 size = vec2(textureSize(Scene, 0));
			    vec2 px = 1.0 / size;
			    float reach = min(18.0, EdgeReach * size.y);
			    if (reach < 1.0) return false;
			    // The only caller, reconstructWater, has already checked the same spatial gate.
			    // Only after the cheap spatial gate do material/depth tests.
			    if (!seamWater(p, kind)) return false;
			    if (kind == 2 && !dualWaterCandidate(p)) return false;
			    int wanted = 3-kind;
			    float best = reach + 1.0;
			    vec2 bestHit = p;
			    float bestT = 0.0;
			    for (int ring = 0; ring < 4; ring++) {
			        float radius = min(reach, ring == 0 ? 2.0 : ring == 1 ? 5.0 : ring == 2 ? 10.0 : 18.0);
			        for (int k = 0; k < 8; k++) {
			            float angle = float(k) * 0.7853981634;
			            vec2 dir = vec2(cos(angle), sin(angle));
			            vec2 hit = p + dir * px * radius;
			            if (owner(hit) != wanted || !seamWater(hit, wanted)) continue;
			            float t = refineOwner(p, hit, kind);
			            float d = radius * t;
			            if (d >= best) continue;
			            // Check material continuity along the search segment.
			            // A rejected island/sky/land crossing is not a seam.
			            bool valid = true, crossed = false;
			            for (int j = 1; j <= 4; j++) {
			                vec2 q = mix(p, hit, float(j)/5.0);
			                int own = owner(q);
			                if (own == 0 || (crossed && own == kind) || !seamWater(q, own)) { valid = false; break; }
			                if (own == wanted) crossed = true;
			            }
			            if (!valid) continue;
			            best = d; bestHit = hit; bestT = t;
			        }
			        // A grazing hit at the edge of a ring can be farther than a
			        // hit on the next ring at another direction. Check one more
			        // ring in that case; never go beyond configured reach.
			        if (best <= radius * 0.85 || radius >= reach) break;
			    }
			    if (best > reach) return false;
			    vec2 dir = normalize((bestHit-p)*size);
			    vec2 boundary = mix(p, bestHit, bestT);
			    vec2 rayIn = kind == 1 ? -dir : dir;
			    vec2 meshIn = rayIn;
			    // Estimate the normal from a symmetric full-resolution owner
			    // stencil. It is stable across oblique seams; fall back to ray.
			    vec2 grad = vec2(0.0);
			    for (int k = 0; k < 8; k++) {
			        float angle = float(k) * 0.7853981634;
			        vec2 d = vec2(cos(angle), sin(angle));
			        int own = owner(boundary + d * px * 2.0);
			        if (own == 1) grad += d;
			        else if (own == 2) grad -= d;
			    }
			    if (length(grad) > 0.5 && dot(normalize(grad), rayIn) > 0.70) meshIn = normalize(grad);
			    vec2 pm, pb;
			    bool meshOK = seamAnchor(boundary, meshIn, px, 1, pm);
			    bool packOK = seamAnchor(boundary, -meshIn, px, 2, pb);
			    if (!meshOK || !packOK) {
			        // At a stair corner the stencil normal may point into land.
			        // Retry the verified search ray before giving up.
			        meshIn = rayIn;
			        meshOK = seamAnchor(boundary, meshIn, px, 1, pm);
			        packOK = seamAnchor(boundary, -meshIn, px, 2, pb);
			        if (!meshOK || !packOK) return false;
			    }
			    float zm = terrainDepth(pm, 1), zb = terrainDepth(pb, 2);
			    float compat = depthGuide(zm, zb);
			    float sea = seaConfidence(pb, zb);
			    float relief = smoothSurface(pb, 2, zb);
			    confidence = compat * sea * relief;
			    if (confidence <= 0.00001) return false;
			    vec2 tangent = vec2(-meshIn.y, meshIn.x);
			    m = seamTone(pm, tangent, px, 1);
			    b = seamTone(pb, tangent, px, 2);
			    // Distance along the estimated normal, in actual screen pixels.
			    // Clamp to the ray distance and retain its sign for diagnostics.
			    float normalDistance = clamp(abs(dot((p-boundary)*size, meshIn)), 0.70 * best, best);
			    signedDistance = kind == 1 ? normalDistance : -normalDistance;
			    // Keep V4d's pack luminance protection. Make the target reachable
			    // by the pack before sharing it with the mesh.
			    if (V4Hybrid != 0)
			        share = 0.30 * packWriteConfidence(pb);
			    return true;
			}
			// Shared seam target with no added luma extrema relative to the
			// paired reference colors; actual receiver correction is bounded too.
			vec3 seamTarget(vec3 m, vec3 b, float share) {
			    vec3 t = b + clamp(share * (m-b), vec3(-0.035), vec3(0.035));
			    return luminanceBudget(b, t, 0.012, 0.025);
			}
			vec3 reconstructWater(vec2 p, vec3 original, int kind, out float distance, out float blend) {
			    distance = kind == 1 ? 18.0 : -18.0;
			    blend = 0.0;
			    // The old broad field is a mesh-only colour prior. In V4e
			    // buildEdge no longer encodes a reverse share in that field.
			    vec3 broad = kind == 1 ? harmonizeWater(p, original, 1) : original;
			    // Guard receiver before the expensive local search; do not
			    // allow a valid remote anchor to authorize a pack receiver.
			    float hint = texture(EdgePackField,p).a - texture(EdgeField,p).a;
			    bool close = hint > 0.0001 || nearOwnerEdge(p, kind, 1.0 / vec2(textureSize(Scene,0)));
			    if (!close) return broad;
			    float receiverGuard = kind == 2 ? packWriteConfidence(p) : 1.0;
			    if (receiverGuard <= 0.0) return original;
			    vec3 m, b; float conf, share;
			    if (!localSeam(p, kind, distance, m, b, conf, share)) return broad;
			    float reach = min(18.0, EdgeReach * float(textureSize(Scene,0).y));
			    float d = abs(distance);
			    // One distance-based smooth falloff instead of multiplying
			    // a narrow share band by an independent low-res field fade.
			    blend = (1.0 - smoothstep(0.5, reach, d)) * smoothstep(0.05, 0.75, conf);
			    vec3 target = seamTarget(m, b, share);
			    if (kind == 2) {
			        if (share <= 0.00001) { blend = 0.0; return original; }
			        blend *= receiverGuard;
			        // Preserve local water texture, but converge its mean at
			        // the seam. Never exceed V4d's receiver luminance budget.
			        vec3 c = original + blend * clamp(target - b, vec3(-0.035), vec3(0.035));
			        c = clamp(c, min(original,target), max(original,target));
			        return luminanceBudget(original, c, 0.012, 0.025);
			    }
			    // At the innermost seam converge toward the shared tone,
			    // preserving more of the local residual away from the edge.
			    float detail = smoothstep(0.5, 6.0, d);
			    vec3 local = target + clamp(original - m, vec3(-0.12), vec3(0.12)) * detail;
			    local = clamp(local, min(original,target), max(original,target));
			    return clamp(mix(broad, local, blend), 0.0, 1.0);
			}
			// Debug modes may overwrite pack pixels, but only when explicitly enabled.
			vec3 diagnostic(vec2 p) {
			    int kind = owner(p);
			    if (V4Debug == 1) return kind == 0 ? vec3(0.06) : (kind == 1 ? (meshWater(p) ? vec3(0.1,0.6,1.0) : vec3(0.6,0.4,0.1)) : vec3(0.7,0.25,0.7));
			    if (V4Debug == 2) {
			        if (kind != 2) return vec3(0.06);
			        bool available = skyDepthAt(Scene,p) < 0.99999 ? HasSceneOpaque != 0 : HasDhOpaque != 0;
			        if (!available) return vec3(0.8,0.6,0.1);
			        return dualWaterCandidate(p) ? vec3(0.1,0.9,0.3) : vec3(0.8,0.1,0.1);
			    }
			    if (V4Debug >= 5 && V4Debug <= 9) {
			        if (kind != 1 || !meshWater(p)) return texture(Pic, p).rgb * 0.25;
			        float elev = elevation(p);
			        if (V4Debug == 5) return clamp(meshTone(p), 0.0, 1.0);
			        if (V4Debug == 6) return vec3(min(1.0, log(1.0 + meshDistance(p, elev)) / log(60001.0)));
			        if (V4Debug == 7) return vec3(1.0 - atmosphereT(meshDistance(p, elev), elev));
			        if (V4Debug == 8) return waterAir(p, oldAir(p));
			        return clamp(meshShown(p, elev), 0.0, 1.0);
			    }
			    if (kind == 0 || (kind == 1 && !meshWater(p)) || EdgeReady == 0) return vec3(0.06);
			    vec3 c = kind == 1 ? clamp(meshShown(p, elevation(p)), 0.0, 1.0) : texture(Pic,p).rgb;
			    if (V5Reconstruct != 0 && (V4Debug == 4 || V4Debug == 10 || V4Debug == 11 || V4Debug >= 13)) {
			        if (V4Debug == 11) {
			            float a = texture(EdgeField,p).a, b = texture(EdgePackField,p).a;
			            return vec3(clamp(4.0*(b-a),0.0,1.0));
			        }
			        float sd, blend;
			        vec3 result = reconstructWater(p, c, kind, sd, blend);
			        if (V4Debug == 13) {
			            float d = 1.0 - clamp(abs(sd)/18.0, 0.0, 1.0);
			            return kind == 1 ? vec3(0.0, d, d) : vec3(d, 0.0, d);
			        }
			        if (V4Debug == 14) return vec3(blend);
			        if (V4Debug == 10 || V4Debug == 15) {
			            float dy = lum(result-c);
			            return vec3(clamp(-dy*12.0,0.0,1.0), clamp(dy*12.0,0.0,1.0),0.0);
			        }
			        return min(abs(result-c)*4.0, vec3(1.0));
			    }
			    if (V4Debug >= 13) return vec3(0.06);
			    vec3 mm, bb; float w, share;
			    sampleEdge(p, c, kind, mm, bb, w, share);
			    if (V4Debug == 3) return kind == 1 ? vec3(w) : vec3(w * share * packWriteConfidence(p), 0.0, 0.0);
			    bool packBand = kind != 2 || (V4Hybrid != 0 && texture(EdgePackField, p).a - texture(EdgeField, p).a > 0.0001);
			    vec3 delta = packBand ? harmonizeWater(p, c, kind) - c : vec3(0.0);
			    if (V4Debug == 10) {
			        float dy = lum(delta);
			        return vec3(clamp(-dy * 12.0, 0.0, 1.0), clamp(dy * 12.0, 0.0, 1.0), 0.0);
			    }
			    if (V4Debug == 11) return vec3(share / 0.30);
			    if (V4Debug == 12) return kind == 2 ? vec3(packWriteConfidence(p)) : vec3(0.06);
			    return min(abs(delta) * 4.0, vec3(1.0));
			}
			// Match the no-pack curved optical column; BSL owns the solar layer.
			float airColumn(float h, float dip, float elev) {
			    const float H = 8000.0;
			    float cd = cos(clamp(dip, 0.0, 1.4));
			    float R = clamp(h * cd / max(1.0 - cd, 0.000001), 100000.0, 6371000.0);
			    float y = sin(clamp(max(elev, -dip), -1.5707963, 1.5707963));
			    float curvature = sqrt(H / R);
			    float local = exp(-h / H) / (abs(y) + curvature);
			    float tangent = sqrt(max(0.0, 1.0 - y*y));
			    // Stable form of (R+h)*sqrt(1-y*y)-R, avoiding large subtraction.
			    float low = max(0.0, h - (R+h)*y*y / (1.0+tangent));
			    float chord = max(-y, 0.0) / curvature;
			    float inward = 2.0 * exp(-low/H) * (1.0-exp(-chord)) / curvature;
			    return local + inward;
			}
			float atmosphereOpacity(float elev, float dip, float sunY) {
			    // At twilight the analytic sky owns the whole sky. At deep night keep
			    // vanilla stars/moon overhead; mask the vanilla flat lower sky smoothly.
			    float twilight = smoothstep(-0.30,-0.12,sunY + sin(dip)*0.45);
			    float lower = 1.0-smoothstep(0.015,0.16,elev);
			    return mix(lower,1.0,twilight);
			}
			vec3 atmosphereColour(float h, float dip, float elev, vec3 fog, vec3 ray, vec3 sun, float dry) {
			    float day = smoothstep(0.12,0.50,sun.y);
			    float scatter = 1.0-exp(-0.14*airColumn(h,dip,elev));
			    float density = exp(-max(h-6000.0,0.0)/6500.0);
			    float space = smoothstep(35000.0,80000.0,h);
			    vec3 top = vec3(0.006,0.012,0.028)*mix(1.0,0.25,space)+vec3(0.13,0.30,0.58)*density;
			    vec3 rim = mix(fog,min(vec3(1.0),fog*vec3(0.76,0.94,1.08)),0.7);
			    float joinWidth = mix(0.035,0.007,smoothstep(8000.0,50000.0,h));
			    vec3 noon = mix(fog,mix(top,rim,scatter),smoothstep(-joinWidth,0.0,elev+dip));
			    // Sun elevation is frame-uniform: skip the twilight lobes at noon.
			    // Match the old weather desaturation exactly.
			    if (day >= 1.0) {
			        float grey = dot(noon,vec3(0.2126,0.7152,0.0722));
			        return mix(vec3(grey)*vec3(0.85,0.92,1.0),noon,mix(0.28,1.0,dry));
			    }
			    // Layered twilight, a bounded display-space approximation rather than a LUT.
			    // Tilt the local solar elevation toward the viewed limb, with less
			    // displacement overhead. The antisolar limb enters shadow earlier.
			    float sunAlt = asin(clamp(sun.y,-1.0,1.0));
			    float mu = clamp(dot(ray,sun),-1.0,1.0);
			    float hz = length(ray.xz)*length(sun.xz);
			    // Azimuth is undefined at either pole. Fade the directional term
			    // over a small angular neighbourhood instead of amplifying noise.
			    float azimuth = clamp(dot(ray.xz,sun.xz)/max(hz,0.0001),-1.0,1.0)
			        * smoothstep(0.0,0.035,hz);
			    float above = max(elev+dip,0.0);
			    float limb = exp(-above/0.075);
			    float localSun = sunAlt+dip*azimuth*limb;
			    float nightGate = smoothstep(-0.50,-0.35,sunAlt);
			    float lit = smoothstep(-0.25,0.10,localSun)*nightGate;
			    float dusk = 1.0-smoothstep(0.03,0.43,sunAlt);
			    // Broad Rayleigh-like lobe, narrower aerosol forward lobe, and weak
			    // antisolar rose band (an artistic absorption-inspired tint).
			    float rayleigh = 0.75*(1.0+mu*mu);
			    float forward = pow(0.5+0.5*mu,5.0);
			    float aerosol = exp(-above/0.038);
			    float aerosolLit = smoothstep(-0.12,0.04,localSun)*nightGate;
			    float upperLit = smoothstep(-0.30,-0.04,localSun+0.06)*nightGate;
			    float roseHeight = (above-0.055)/0.05;
			    float rose = exp(-roseHeight*roseHeight);
			    float anti = 0.5-0.5*azimuth;
			    float twilightWindow = smoothstep(-0.28,-0.12,sunAlt)*(1.0-smoothstep(-0.04,0.14,sunAlt));
			    vec3 dark = vec3(0.004,0.007,0.016)+vec3(0.025,0.051,0.12)*lit;
			    vec3 cool = vec3(0.12,0.24,0.43)*upperLit*scatter*rayleigh;
			    vec3 warm = vec3(0.81,0.30,0.085)*aerosolLit*dusk*aerosol*(0.08+0.92*forward);
			    vec3 roseLight = vec3(0.18,0.075,0.14)*rose*anti*twilightWindow*upperLit*scatter;
			    vec3 twilightColour = clamp(dark+cool+warm+roseLight,0.0,1.0);
			    vec3 under = mix(vec3(0.009,0.013,0.027),vec3(0.19,0.23,0.30),lit)
			        + vec3(0.19,0.065,0.02)*aerosolLit*dusk*forward;
			    twilightColour = mix(under,twilightColour,smoothstep(-joinWidth,0.0,elev+dip));
			    vec3 c = mix(twilightColour,noon,day);
			    // Rain desaturates rather than exposing the original flat sky boundary.
			    float grey = dot(c,vec3(0.2126,0.7152,0.0722));
			    return mix(vec3(grey)*vec3(0.85,0.92,1.0),c,mix(0.28,1.0,dry));
			}
			// Analytic, unclassified far surface behind the real terrain. Intersect
			// the same shifted parabola as far_mesh.vsh; no world generation or fake
			// biome/coastline data. The normalized root avoids large squared distances.
			float outerSurfaceWeight(float h, float dip, float elev, float curve, float start) {
			    if (curve <= 0.0 || h <= 8000.0 || elev >= -dip) return 0.0;
			    float slope = -sin(elev) / max(cos(elev), 0.0001);
			    if (slope <= 0.0) return 0.0;
			    float invR = 2.0 * curve;
			    float local = h * invR;
			    float offset = max(start, 0.0) * invR;
			    float incidence;
			    if (local <= slope * offset) {
			        incidence = slope / sqrt(1.0 + slope*slope);
			    } else {
			        float c = 2.0 * (local - slope * offset);
			        float disc = slope*slope - c;
			        if (disc < 0.0) return 0.0;
			        float root = sqrt(max(0.0, disc));
			        float hit = c / max(slope + root, 1e-8);
			        incidence = root / (sqrt(1.0+slope*slope)*sqrt(1.0+hit*hit));
			    }
			    return smoothstep(8000.0, 18000.0, h)
			        * smoothstep(0.0, 0.028, -elev-dip)
			        * smoothstep(0.0, 0.22, incidence);
			}
			vec3 outerSurfaceColour(vec3 base, vec3 fog, float h, float dip, float elev, float curve, float start) {
			    float w = outerSurfaceWeight(h, dip, elev, curve, start);
			    // Deliberately low-information, weather-relative neutral blue-grey.
			    // Actual land/water is only supplied by the real mesh and DH.
			    return mix(base, fog * vec3(0.52, 0.63, 0.72), w);
			}
			float cloudHash(vec2 c) {
			    c = mod(c, 64.0);
			    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
			}
			float cloudValueQ(vec2 p) {
			    vec2 i = floor(p), f = fract(p);
			    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
			    return mix(mix(cloudHash(i), cloudHash(i + vec2(1.0, 0.0)), f.x), mix(cloudHash(i + vec2(0.0, 1.0)), cloudHash(i + vec2(1.0, 1.0)), f.x), f.y);
			}
			uniform vec2 CloudMacroOffset;
			float cloudPeriodicHash(vec2 cell, float period) {
			    uvec2 c = uvec2(mod(cell, period));
			    uint v = c.x * 1664525u + c.y * 1013904223u + 2246822519u;
			    v ^= v >> 16u;
			    v *= 2246822519u;
			    v ^= v >> 13u;
			    v *= 3266489917u;
			    v ^= v >> 16u;
			    return float(v & 16777215u) / 16777216.0;
			}
			float cloudPeriodic(vec2 p, float period) {
			    vec2 i = floor(p), f = fract(p);
			    f = f*f*f*(f*(f*6.0-15.0)+10.0);
			    return mix(mix(cloudPeriodicHash(i,period),cloudPeriodicHash(i+vec2(1,0),period),f.x),
			        mix(cloudPeriodicHash(i+vec2(0,1),period),cloudPeriodicHash(i+vec2(1,1),period),f.x),f.y);
			}
			float cloudCover(vec2 w, float highAir) {
			    float oldCover = 0.0;
			    if (highAir < 1.0) {
			        float n = 0.62 * cloudValueQ(w / 3000.0) + 0.30 * cloudValueQ(w / 1300.0 + vec2(17.0, 5.0)) + 0.08 * cloudValueQ(w / 420.0 + vec2(3.0, 11.0));
			        oldCover = smoothstep(0.44, 0.60, n);
			    }
			    if (highAir <= 0.0) return oldCover;
			    // 24 km weather systems, 8 km groups, 3 km cloud banks, 1.5 km details.
			    vec2 highW = w + CloudMacroOffset;
			    float macro = cloudPeriodic(highW / 24000.0 + vec2(9.0,23.0), 128.0);
			    float group = cloudPeriodic(highW / 8000.0 + vec2(31.0,7.0), 384.0);
			    float bank = cloudPeriodic(highW / 3000.0, 1024.0);
			    float detail = cloudPeriodic(highW / 1500.0 + vec2(17.0,5.0), 2048.0);
			    float density = 0.42*macro + 0.32*group + 0.19*bank + 0.07*detail;
			    float cluster = smoothstep(0.48,0.66,density) * smoothstep(0.30,0.55,macro);
			    return mix(oldCover, cluster, highAir);
			}
			float outerCloudHit(vec3 ray, float h, float curve, float start) {
			    float horizontal = length(ray.xz);
			    if (h <= 0.0 || curve <= 0.0 || ray.y >= -0.000001) return -1.0;
			    // At nadir the valid surface distance is zero, not a missing hit.
			    if(horizontal<=0.000001) return h*horizontal/max(-ray.y,0.000001);
			    float slope = -ray.y / horizontal;
			    float offset = max(start, 0.0);
			    if (h <= slope * offset) return h / slope;
			    float invR = 2.0 * curve;
			    float c = 2.0 * (h - slope * offset) * invR;
			    float disc = slope*slope - c;
			    if (disc < 0.0) return -1.0;
			    return offset + (c / max(slope + sqrt(max(0.0, disc)), 1e-8)) / invR;
			}
			// Visual-only, world-anchored macro continents. Never loaded chunks,
			// never collision, no terrain requests. Million-block coordinates keep
			// the hash stable near and beyond the vanilla world border.
			float planetHash(vec2 cell) {
			    uvec2 k=uvec2(mod(cell,128.0));
			    uint v=k.x*1664525u+k.y*1013904223u+2246822519u;
			    v^=v>>16u; v*=2246822519u; v^=v>>13u;
			    v*=3266489917u; v^=v>>16u;
			    return float(v&16777215u)/16777216.0;
			}
			float planetNoise(vec2 p) {
			    vec2 i=floor(p),f=fract(p);
			    f=f*f*(3.0-2.0*f);
			    return mix(mix(planetHash(i),planetHash(i+vec2(1,0)),f.x),
			        mix(planetHash(i+vec2(0,1)),planetHash(i+vec2(1,1)),f.x),f.y);
			}
			float planetIllumination(float sunY) {
			    return mix(0.14,1.0,smoothstep(-0.22,0.25,sunY));
			}
			vec3 planetSurface(vec3 base,vec3 fog,vec3 ray,vec3 sun,float h,float dip,float elev,float curve,float start) {
			    if(PlanetGeo.z<=0.0) return outerSurfaceColour(base,fog,h,dip,elev,curve,start);
			    if(h<=8000.0||curve<=0.0||elev>=-dip) return base;
			    float distance=outerCloudHit(ray,h,curve,start);
			    if(!(distance>=0.0)) return base;
			    float horizontal=length(ray.xz);
			    vec2 p=PlanetGeo.xy+ray.xz/max(horizontal,0.000001)*(distance*0.000001);
			    // Local, world-anchored coastal adjustment: move the nearby
			    // continent away from the origin without moving distant continents
			    // or making terrain follow the camera. No effect on real data.
			    p*=mix(0.80,1.0,smoothstep(0.42,0.95,length(p)));
			    // Supercontinents remain, but regional land/sea can appear much closer.
			    float broad=planetNoise(p*0.625+vec2(17.3,8.1));
			    float region=planetNoise(p*4.1667+vec2(5.2,19.6));
			    float coast=planetNoise(p*15.3846+vec2(41.1,11.7));
			    float detail=planetNoise(p*80.0+vec2(12.6,53.7));
			    float field=0.48*broad+0.42*region+0.10*coast;
			    float land=smoothstep(0.49,0.53,field);
			    float shelf=smoothstep(0.37,0.49,field)*(1.0-land);
			    // Match the blue/teal family of the observed far-mesh ocean.
			    float waterDetail=smoothstep(0.28,0.73,detail*0.65+coast*0.35);
			    vec3 ocean=mix(vec3(0.12,0.20,0.40),vec3(0.15,0.36,0.43),clamp(0.68*shelf+0.45*waterDetail,0.0,1.0));
			    float dryland=smoothstep(0.52,0.78,region);
			    vec3 ground=mix(vec3(0.17,0.28,0.18),vec3(0.32,0.29,0.20),dryland);
			    ground*=mix(0.82,1.15,detail);
			    vec3 material=mix(ocean,ground,land)*planetIllumination(sun.y);
			    // Slope of the same shifted parabola at the near ray intersection.
			    // Grazing rays lose surface contrast continuously into the sky itself,
			    // rather than to a separate opaque blue/grey ring.
			    float slope=-ray.y/max(horizontal,0.000001);
			    float groundSlope=2.0*curve*max(distance-max(start,0.0),0.0);
			    float incidence=max(0.0,slope-groundSlope)/(sqrt(1.0+slope*slope)*sqrt(1.0+groundSlope*groundSlope));
			    float transmission=exp(-0.045/max(0.005,incidence));
			    float w=smoothstep(8000.0,18000.0,h)*smoothstep(0.0,0.012,-elev-dip);
			    return mix(base,mix(base,material,transmission),w);
			}
			vec4 macroAt(vec2 direction,float distance) {
			    vec2 at=(MacroMapParams.xy+direction*distance)*MacroMapParams.z;
			    if(any(lessThanEqual(at,vec2(0.0)))||any(greaterThanEqual(at,vec2(1.0)))) return vec4(0.0);
			    return textureLod(MacroMap,at,0.0);
			}
			float macroHeight(vec4 p) {
			    return 166.0*(p.r+167.0*p.g)/max(p.a,0.001)-4096.0;
			}
			vec3 macroSurface(vec3 base,vec3 fog,vec3 ray,vec3 sun,float h,float dip,float curve,float start) {
			    if (MacroMapParams.z<=0.0 || curve<=0.0 || h<=8000.0) return base;
			    float elev=asin(clamp(ray.y,-1.0,1.0));
			    if (elev>=-dip) return base;
			    float distance=outerCloudHit(ray,h,curve,start);
			    if (distance<=MacroMapParams.w || distance>=800000.0) return base;
			    vec2 direction=ray.xz/max(length(ray.xz),0.000001);
			    vec4 macroSample=macroAt(direction,distance);
			    if(macroSample.a<=0.05) return base;
			    // One bounded height-aware correction. Require the refined point to
			    // have coverage and compatible class/height, not invented silhouettes.
			    float ground=macroHeight(macroSample)-MacroSea;
			    float corrected=outerCloudHit(ray,h-ground,curve,start);
			    if(corrected<=MacroMapParams.w || corrected>=800000.0 || abs(corrected-distance)>32000.0) return base;
			    vec4 refined=macroAt(direction,corrected);
			    if(refined.a<=0.05) return base;
			    float water=clamp(macroSample.b/macroSample.a,0.0,1.0);
			    float refinedWater=clamp(refined.b/refined.a,0.0,1.0);
			    float agreement=(1.0-smoothstep(0.15,0.45,abs(water-refinedWater)))
			        *(1.0-smoothstep(128.0,512.0,abs(macroHeight(macroSample)-macroHeight(refined))));
			    float fade=smoothstep(MacroMapParams.w,MacroMapParams.w+32000.0,min(distance,corrected))
			        *(1.0-smoothstep(720000.0,800000.0,max(distance,corrected)))
			        *outerSurfaceWeight(h,dip,elev,curve,start)*agreement;
			    float day=planetIllumination(sun.y);
			    float relief=smoothstep(200.0,1800.0,ground);
			    vec3 land=mix(vec3(0.32,0.40,0.26),vec3(0.49,0.46,0.40),relief);
			    vec3 material=mix(land,vec3(0.14,0.33,0.49),refinedWater)*day;
			    float trans=exp(-0.22*corrected/max(h,1.0));
			    vec3 target=mix(fog*vec3(0.52,0.63,0.72),material,trans);
			    return mix(base,target,clamp(min(macroSample.a,refined.a)*fade,0.0,1.0));
			}
			bool clearPackSky(vec2 p) {
			    if (!(skyDepthAt(Scene,p) >= 0.999999)) return false;
			    if (HasDh == 1 && !(skyDepthAt(Dh,p) >= 0.99999)) return false;
			    if (HasDhOpaque == 1 && !(skyDepthAt(DhOpaque,p) >= 0.99999)) return false;
			    if (HasSceneOpaque == 1 && !(skyDepthAt(SceneOpaque,p) >= 0.99999)) return false;
			    return true;
			}
			vec3 highAirSun() {
			    float len2 = dot(PackSun,PackSun);
			    return len2 > 1e-12 ? PackSun*inversesqrt(len2) : vec3(0.0,-1.0,0.0);
			}
			vec3 packAirTarget(vec2 p,float elev) {
			    vec3 ray = packRay(p), sun = highAirSun();
			    // The pack owns its directional solar aureole, flare and sunset
			    // extinction. Grade only an azimuth-neutral atmospheric background.
			    vec3 neutralRay=vec3(0.0,sin(elev),cos(elev));
			    vec3 neutralSun=vec3(sqrt(max(0.0,1.0-sun.y*sun.y)),sun.y,0.0);
			    vec3 c = atmosphereColour(HighAir.y,Dip,elev,Sky,neutralRay,neutralSun,HighAir.w);
			    vec3 surfaceFog = mix(c,Sky,smoothstep(0.12,0.50,sun.y));
			    c=planetSurface(c,surfaceFog,ray,sun,HighAir.y,Dip,elev,PlanetCurve.x,PlanetCurve.y);
			    return macroSurface(c,surfaceFog,ray,sun,HighAir.y,Dip,PlanetCurve.x,PlanetCurve.y);
			}
			// Preserve the pack's already-tonemapped optics. Vanilla's nominal
			// solar vector is only a proxy (some packs rotate it); do not use
			// the curved horizon, weather or a reconstructed disc to clip it.
			float packSolarKeep(float d) {
			    // No directional protection for an unknown pack orbit.
			    return PackSunKnown == 1 ? smoothstep(0.8660254,0.9902681,clamp(d,-1.0,1.0)) : 0.0;
			}
			// Call only after clearPackSky has succeeded for this fragment.
			vec3 highSkyGradeClear(vec2 p, vec3 pic, float elev) {
			    if (PackSkyGrade == 0) return pic;
			    vec3 sun = highAirSun();
			    float above = elev+Dip;
			    // A directional hole in dark pack sky looks like a second solar disc.
			    float skySide=smoothstep(-0.006,0.0,above);
			    float peak=max(pic.r,max(pic.g,pic.b));
			    float highlights=smoothstep(0.40,0.88,max(lum(pic),0.92*peak))*skySide;
			    float night=atmosphereOpacity(elev,Dip,sun.y);
			    float below=1.0-smoothstep(-0.045,0.015,above);
			    // Below the curved limb the planet must own the background.
			    // Above it keep existing BSL optics, including warm dim highlights.
			    float strength=HighAir.z*mix(night,1.0,below)*mix(0.42,1.0,below)
			        *(1.0-highlights);
			    // The opt-in HDR stage owns the upper sky on this frame only.
			    if (HdrSky == 1) strength *= 1.0-smoothstep(0.0,0.035,above);
			    if (!(strength > 0.0)) return pic;
			    vec3 target = packAirTarget(p,elev);
			    return mix(pic,clamp(target,0.0,1.0),strength);
			}
			// Draw once, after terrain/background blending. No cloud above the limb.
			vec3 packCloudLayer(vec3 base,vec2 p,float elev,float coverage) {
			    if(PackCloud.w<=0.0 || PackCloud.z<=8000.0 || elev+Dip>=0.0) return base;
			    vec3 ray=packRay(p);
			    float distance=outerCloudHit(ray,PackCloud.z,PlanetCurve.x,PlanetCurve.y);
			    if(!(distance>=0.0)) return base;
			    float visibility=1.0;
			    if(coverage>0.0){
			        float z=terrainDepth(p,1);
			        float horizontal=z*rayLength(p)*max(0.0,cos(elev));
			        float front=z>0.0?smoothstep(0.0,2000.0,horizontal-distance):0.0;
			        visibility=mix(1.0,front,coverage);
			    }
			    float w=PackCloud.w*smoothstep(8000.0,18000.0,PackCloud.z)
			        *smoothstep(0.0,0.014,-elev-Dip)*visibility;
			    if(!(w>0.0)) return base;
			    float cover=cloudCover(PackCloud.xy+ray.xz/max(length(ray.xz),0.000001)*distance,1.0);
			    float slant=max(0.06,PackCloud.z/length(vec2(distance,PackCloud.z)));
			    float trans=exp(-0.12/slant);
			    vec3 top=PackCloudLight*mix(0.78,1.07,smoothstep(0.12,0.88,cover));
			    vec3 cloudFog=mix(base,Sky,0.35);
			    return mix(base,mix(cloudFog,top,trans),clamp(0.765*cover*w,0.0,1.0));
			}
			// Keep material tags in Mesh.a untouched. Coverage is a separate, final
			// compositor weight; use the measured mesh depth, not a colour heuristic.
			float highCoverage(vec2 p, float elev) {
			    // A missing fog sample changes the sky grade, never the outline of the mesh.
			    if (Clouds != 2 || HighAir.y <= 2500.0 || MeshPlanes.y <= 0.0 || !clearPackSky(p)) return 1.0;
			    float z = terrainDepth(p, 1);
			    if (z <= 0.0) return 1.0;
			    float reach = MeshReach > 0.0 ? MeshReach : MeshPlanes.y / 1.5;
			    float horizontal = z * rayLength(p) * max(0.0, cos(elev));
			    float edge = smoothstep(0.48, 0.98, horizontal / max(1.0, reach));
			    if (EdgeReady == 2) edge = max(edge,1.0-texture(EdgeField,p).r);
			    return 1.0 - smoothstep(2500.0, 4900.0, HighAir.y) * edge;
			}
			void main() {
			    if (EdgePass != 0) {
			        buildEdge(uv);
			        return;
			    }
			    oPack = vec4(0.0);
			    if (V4Debug != 0) { o = vec4(diagnostic(uv), 1.0); return; }
			    // Near geometry is protected. Only the opt-in high-air blend path
			    // may grade positively identified depth-clear daytime sky.
			    int kind = owner(uv);
			    if (kind == 0) {
			        if (Clouds != 2 || HighAir.z <= 0.0 || !clearPackSky(uv)) discard;
			        vec3 pic = texture(Pic, uv).rgb;
			        float elev=elevation(uv);
			        vec3 graded = packCloudLayer(highSkyGradeClear(uv, pic, elev),uv,elev,0.0);
			        if (all(equal(graded, pic))) discard;
			        o = vec4(graded, 1.0);
			        return;
			    }
			    if (kind == 2) {
			        if (V4Hybrid == 0 || Clouds != 2 || EdgeReady != 1) discard;
			        // The alpha difference encodes the narrow reverse band. Outside
			        // it, avoid four-tap reconstruction and all receiver depth checks.
			        if (V5Reconstruct == 0 && texture(EdgePackField, uv).a - texture(EdgeField, uv).a <= 0.0001) discard;
			        vec3 pic = texture(Pic, uv).rgb;
			        float sd, blend;
			        vec3 corrected;
			        if (V5Reconstruct != 0) corrected = reconstructWater(uv, pic, 2, sd, blend);
			        else corrected = harmonizeWater(uv, pic, 2);
			        if (all(equal(corrected, pic))) discard;
			        o = vec4(corrected, 1.0);
			        return;
			    }
			    float elev = elevation(uv);
			    if (Clouds == 1 && elev > -Dip) discard;
			    vec3 c = clamp(meshShown(uv, elev), 0.0, 1.0);
			    if (Clouds == 2 && EdgeReady == 1 && meshWater(uv)) {
			        float sd, blend;
			        if (V5Reconstruct != 0) c = reconstructWater(uv, c, 1, sd, blend);
			        else c = harmonizeWater(uv, c, 1);
			    }
			    float coverageFade = highCoverage(uv, elev);
			    if (coverageFade < 1.0) {
			        // A fractional highCoverage already proves clearPackSky.
			        vec3 background = highSkyGradeClear(uv, texture(Pic, uv).rgb, elev);
			        c = mix(background, c, coverageFade);
			    }
			    c=packCloudLayer(c,uv,elev,coverageFade);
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
			GL30.glBindFragDataLocation(p, 0, "o");
			GL30.glBindFragDataLocation(p, 1, "oPack");
			GL20.glLinkProgram(p);
			GL20.glDeleteShader(vs);
			GL20.glDeleteShader(fs);
			if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("link: " + GL20.glGetProgramInfoLog(p));
			uMesh = GL20.glGetUniformLocation(p, "Mesh");
			uHighAir = GL20.glGetUniformLocation(p, "HighAir");
			uPlanetCurve = GL20.glGetUniformLocation(p, "PlanetCurve");
			uPlanetGeo = GL20.glGetUniformLocation(p, "PlanetGeo");
			uMacroMap = GL20.glGetUniformLocation(p,"MacroMap");
			uMacroMapParams = GL20.glGetUniformLocation(p,"MacroMapParams");
			uMacroSea = GL20.glGetUniformLocation(p,"MacroSea");
			uPackCloud = GL20.glGetUniformLocation(p,"PackCloud");
			uPackCloudLight = GL20.glGetUniformLocation(p,"PackCloudLight");
			uCloudMacroOffset = GL20.glGetUniformLocation(p,"CloudMacroOffset");
			uPackSun = GL20.glGetUniformLocation(p, "PackSun");
			uPackSunKnown = GL20.glGetUniformLocation(p, "PackSunKnown");
			uPackSkyGrade = GL20.glGetUniformLocation(p, "PackSkyGrade");
			uLowWaterHaze = GL20.glGetUniformLocation(p, "LowWaterHaze");
			uHdrSky = GL20.glGetUniformLocation(p, "HdrSky");
			uMeshReach = GL20.glGetUniformLocation(p, "MeshReach");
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
			uEdgePass = GL20.glGetUniformLocation(p, "EdgePass");
			uEdgeReady = GL20.glGetUniformLocation(p, "EdgeReady");
			uEdgeField = GL20.glGetUniformLocation(p, "EdgeField");
			uEdgePackField = GL20.glGetUniformLocation(p, "EdgePackField");
			uMeshDepth = GL20.glGetUniformLocation(p, "MeshDepth");
			uDhOpaque = GL20.glGetUniformLocation(p, "DhOpaque");
			uHasDhOpaque = GL20.glGetUniformLocation(p, "HasDhOpaque");
			uV4Debug = GL20.glGetUniformLocation(p, "V4Debug");
			uV4Transport = GL20.glGetUniformLocation(p, "V4Transport");
			uV4Geometry = GL20.glGetUniformLocation(p, "V4Geometry");
			uV4Hybrid = GL20.glGetUniformLocation(p, "V4Hybrid");
			uV4Region = GL20.glGetUniformLocation(p, "V4Region");
			uV4Seam = GL20.glGetUniformLocation(p, "V4Seam");
			uV5Reconstruct = GL20.glGetUniformLocation(p, "V5Reconstruct");
			uHorizonPts = GL20.glGetUniformLocation(p, "HorizonPts[0]");
			uHorizonCount = GL20.glGetUniformLocation(p, "HorizonCount");
			uHorizonUp = GL20.glGetUniformLocation(p, "HorizonUp");
			uRegionalStrength = GL20.glGetUniformLocation(p, "RegionalStrength");
			uSceneOpaque = GL20.glGetUniformLocation(p, "SceneOpaque");
			uHasSceneOpaque = GL20.glGetUniformLocation(p, "HasSceneOpaque");
			uDepthPlanes = GL20.glGetUniformLocation(p, "DepthPlanes");
			uMeshPlanes = GL20.glGetUniformLocation(p, "MeshPlanes");
			uProjScale = GL20.glGetUniformLocation(p, "ProjScale");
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

	static int shader(int type, String src) {
		int s = GL20.glCreateShader(type);
		if(s==0) throw new IllegalStateException("shader allocation failed");
		boolean success=false;
		try {
			GL20.glShaderSource(s, src);
			GL20.glCompileShader(s);
			if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException("compile: " + GL20.glGetShaderInfoLog(s));
			success=true;
			return s;
		} finally {
			if(!success) GL20.glDeleteShader(s);
		}
	}

	/** For /radar_farmesh status. */
	static String status() {
		return String.format(Locale.ROOT, "; with the shader pack: after its composite (clouds %s, depth %s, %s, light: %s), %d frames, %d depth copies, %d shadow-pass skips, %d releases%s%s",
				DhGroundConfig.meshShaderClouds(), depthWay + ", guide " + packDhGuide + " [" + packDhNear + ", " + packDhFar +  "], V4e.1 mesh-water tag / " + packWaterWay + " / scene " + sceneWaterWay + " / hybrid " + V4_HYBRID + " / atmosphere " + (V4_TRANSPORT ? "on" : "off") + " / regional " + V4_REGION + " / seam guard " + V4_SEAM + " / full-res seam " + V5_RECONSTRUCT + " / geometry AB " + V4_GEOMETRY + " / debug " + V4_DEBUG, lockWay, lightWay, frames, copies, shadowSkips, released, DhGroundConfig.meshShaderDiag() ? "; " + lastDiag : "", (broken ? ", BROKEN (see the log)" : "") + ", target retries " + fboRetries + ", edge retries " + edgeRetries + "; " + DhGroundPackHdr.status());
	}
}
