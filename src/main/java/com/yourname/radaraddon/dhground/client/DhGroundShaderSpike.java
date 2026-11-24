package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLDebugMessageCallback;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * FAR-MESH-SP-B0 spike (PL-025 §8 ②B, not for merging): with a shader pack (Oculus/Iris + BSL) on, can the mesh be put into the
 * sky's pixels after the pack's composite? Only with -Dradaraddon.b0=true and a pack in use. Answers, in the log ([B0] lines)
 * and on screen:
 * <ol>
 * <li>when the main render target holds the composited picture: a green block (left third, middle rows) is drawn at
 * AFTER_LEVEL straight into the main RT; a magenta/yellow one at the "post" hook (RenderGuiEvent.Pre, or the render tick's end
 * when the GUI is hidden). Whichever is seen on the shot was drawn after the composite;</li>
 * <li>the scene's depth: the depth attachment of the frame buffer bound at AFTER_WEATHER (a texture, kept by name), sampled at
 * the post hook: middle and right thirds are painted only where that depth is the far plane (sky);</li>
 * <li>Distant Horizons' depth: Iris keeps it apart (DHCompat.getDepthTex()). Middle third: magenta where both depths are sky,
 * yellow where the scene's is sky and DH's is not (DH terrain the scene depth does not know); right third: magenta wherever
 * the scene depth alone is sky;</li>
 * <li>GL errors: KHR_debug output on (synchronous), errors counted and the first ones logged; glGetError after each draw.</li>
 * </ol>
 * GL state (FBOs, program, VAO, textures of units 0-1, viewport, blend/depth/cull/scissor, masks) saved and put back around
 * every draw. Nothing drawn in the shadow pass (counted). No FBO 0 bound, no target resized.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundShaderSpike {
	static final boolean ON = Boolean.getBoolean("radaraddon.b0");

	private static int program, vao, uMode, uScene, uDh, uHasDh, uBox;
	private static boolean broken;
	private static int sceneDepth, sceneFbo, sceneW, sceneH, dhDepth;
	private static int frames, shadowSkips, afterLevelDraws, postDraws, guiPreFrames, tickEndDraws, glErrors, debugErrors, debugLogged;
	private static boolean postDoneThisFrame;
	private static long lastLog;
	private static GLDebugMessageCallback debugCb;

	private DhGroundShaderSpike() {
	}

	// ---- Iris by reflection (the bench jar has no ShaderPipelineCompat)
	private static Object api;
	private static java.lang.reflect.Method inUse, shadow;
	private static boolean apiTried;

	private static boolean pack() {
		api();
		try {
			return inUse != null && Boolean.TRUE.equals(inUse.invoke(api));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	private static boolean shadowPass() {
		api();
		try {
			return shadow != null && Boolean.TRUE.equals(shadow.invoke(api));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	private static void api() {
		if (apiTried) return;
		apiTried = true;
		try {
			Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			api = c.getMethod("getInstance").invoke(null);
			inUse = c.getMethod("isShaderPackInUse");
			shadow = c.getMethod("isRenderingShadowPass");
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.info("[B0] no IrisApi: {}", t.toString());
		}
	}

	/** Iris's own DH depth texture (Iris.getPipelineManager().getPipelineNullable().getDHCompat().getDepthTex()), or 0. */
	private static int irisDhDepth() {
		try {
			Object pm = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
			Object p = pm.getClass().getMethod("getPipelineNullable").invoke(pm);
			if (p == null) return 0;
			java.lang.reflect.Method gc;
			try {
				gc = p.getClass().getMethod("getDHCompat");
			} catch (NoSuchMethodException e) {
				return -1;
			}
			Object dh = gc.invoke(p);
			if (dh == null) return -2;
			Object t = dh.getClass().getMethod("getDepthTex").invoke(dh);
			return t instanceof Integer i ? i : -3;
		} catch (Throwable t) {
			return -4;
		}
	}

	// ---- events
	@SubscribeEvent
	public static void onStage(RenderLevelStageEvent e) {
		if (!ON || broken) return;
		RenderLevelStageEvent.Stage s = e.getStage();
		if (s != RenderLevelStageEvent.Stage.AFTER_WEATHER && s != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
		if (!pack()) return;
		if (shadowPass()) {
			shadowSkips++;
			return;
		}
		debugOutput();
		if (s == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
			int fbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
			int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
			int name = type == GL11.GL_NONE ? 0 : GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
			sceneFbo = fbo;
			sceneDepth = type == GL11.GL_TEXTURE ? name : 0;
			if (sceneDepth != 0) {
				int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneDepth);
				sceneW = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
				sceneH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
			}
			// round 4: at AFTER_LEVEL the depth texture already reads all far; take the copy here
			if (sceneDepth != 0) {
				int dr = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), at = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				int t0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
				copyDepth(fbo, sceneW, sceneH);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, t0);
				GL13.glActiveTexture(at);
				GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, dr);
				copiedAt = frames + 1; // AFTER_LEVEL of this frame counts it
			}
			if (frames % 600 == 0) RadarAddonMod.LOGGER.info("[B0] AFTER_WEATHER: draw fbo {} (main RT fbo {}), depth attachment type 0x{} name {} {}x{}", fbo, Minecraft.getInstance().getMainRenderTarget().frameBufferId, Integer.toHexString(type), name, sceneW, sceneH);
			return;
		}
		// AFTER_LEVEL: green block straight into the main RT (left third); middle and right thirds where the depth is sky,
		// read now: vanilla clears the depth buffer before the hand and the GUI, so the post hooks see it all far
		frames++;
		postDoneThisFrame = false;
		irisDepth = irisSceneDepth();
		if (draw(0)) afterLevelDraws++;
		long now = System.currentTimeMillis();
		if (now - lastLevelLog > 3000) {
			lastLevelLog = now;
			stats("AFTER_LEVEL");
		}
	}

	private static long lastLevelLog;
	private static int irisDepth;

	/** Iris's RenderTargets.getDepthTexture() (pipeline field renderTargets), or a negative code. */
	private static int irisSceneDepth() {
		try {
			Object pm = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
			Object p = pm.getClass().getMethod("getPipelineNullable").invoke(pm);
			if (p == null) return -1;
			java.lang.reflect.Field f = p.getClass().getDeclaredField("renderTargets");
			f.setAccessible(true);
			Object rt = f.get(p);
			Object t = rt.getClass().getMethod("getDepthTexture").invoke(rt);
			return t instanceof Integer i ? i : -2;
		} catch (Throwable t) {
			return -3;
		}
	}

	@SubscribeEvent
	public static void onGui(RenderGuiEvent.Pre e) {
		if (!ON || broken || !pack() || postDoneThisFrame) return;
		guiPreFrames++;
		if (draw(1)) postDraws++;
		postDoneThisFrame = true;
	}

	@SubscribeEvent
	public static void onTick(TickEvent.RenderTickEvent e) {
		if (!ON || broken || e.phase != TickEvent.Phase.END) return;
		if (pack() && !postDoneThisFrame && Minecraft.getInstance().level != null) {
			if (draw(1)) {
				postDraws++;
				tickEndDraws++;
			}
		}
		postDoneThisFrame = false;
		long now = System.currentTimeMillis();
		if (now - lastLog > 3000 && Minecraft.getInstance().level != null) {
			lastLog = now;
			stats("post");
		}
	}

	// ---- drawing
	private static final int[] VIEW = new int[4];
	/** -Dradaraddon.b0box=lo,hi: the block's rows (0 = bottom of the picture, 1 = top). */
	private static final float[] BOX = box();

	private static float[] box() {
		String[] v = System.getProperty("radaraddon.b0box", "0.35,0.65").split(",");
		return new float[] {Float.parseFloat(v[0]), Float.parseFloat(v[1])};
	}

	/** mode 0 (AFTER_LEVEL): green block (left third) unconditionally, middle and right thirds where depth is sky; mode 1 (post hooks): the two thirds only. */
	private static boolean draw(int mode) {
		if (!ready()) return false;
		// round 1 showed the post hooks read a cleared depth buffer (all far): they draw only with -Dradaraddon.b0post=true
		if (mode == 1 && !Boolean.getBoolean("radaraddon.b0post")) return false;
		var main = Minecraft.getInstance().getMainRenderTarget();
		if (sceneDepth == 0) return false;
		dhDepth = irisDhDepth();
		// save
		int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		int prog = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM), vaoWas = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
		int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		int tex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		GL13.glActiveTexture(GL13.GL_TEXTURE1);
		int tex1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEW);
		int v0 = VIEW[0], v1 = VIEW[1], v2 = VIEW[2], v3 = VIEW[3];
		boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
		boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		java.nio.ByteBuffer cm = BufferUtils.createByteBuffer(16);
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
		// a depth texture's compare mode would make sampler2D read 0/1: off while we read, put back after
		int[] cmp = new int[2];
		try {
			int src = copiedAt == frames && copyTex != 0 ? copyTex : copyDepth(main.frameBufferId, main.width, main.height);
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
			GL20.glUniform1i(uMode, mode);
			GL20.glUniform4f(uBox, 0f, BOX[0], 1f, BOX[1]);
			boolean hasDh = dhDepth > 0;
			GL20.glUniform1i(uHasDh, hasDh ? 1 : 0);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, src);
			cmp[0] = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
			if (cmp[0] != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
			GL20.glUniform1i(uScene, 0);
			GL13.glActiveTexture(GL13.GL_TEXTURE1);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, hasDh ? dhDepth : 0);
			if (hasDh) {
				cmp[1] = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
				if (cmp[1] != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
			}
			GL20.glUniform1i(uDh, 1);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			if (hasDh && cmp[1] != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, cmp[1]);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			if (cmp[0] != GL11.GL_NONE) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, cmp[0]);
		} finally {
			GL30.glBindVertexArray(vaoWas);
			GL20.glUseProgram(prog);
			GL13.glActiveTexture(GL13.GL_TEXTURE1);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex1);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex0);
			GL13.glActiveTexture(active);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
			GL11.glViewport(v0, v1, v2, v3);
			set(GL11.GL_BLEND, blend);
			set(GL11.GL_DEPTH_TEST, depth);
			set(GL11.GL_CULL_FACE, cull);
			set(GL11.GL_SCISSOR_TEST, scissor);
			GL11.glDepthMask(depthMask);
			GL11.glColorMask(cm.get(0) != 0, cm.get(1) != 0, cm.get(2) != 0, cm.get(3) != 0);
		}
		int err;
		while ((err = GL11.glGetError()) != GL11.GL_NO_ERROR) {
			if (glErrors++ < 10) RadarAddonMod.LOGGER.warn("[B0] glGetError 0x{} after draw mode {}", Integer.toHexString(err), mode);
		}
		return true;
	}

	private static int copyTex, copyW, copyH, copiedAt = -1;

	/**
	 * The scene's depth (the main RT's depth attachment, Iris's depth texture) copied into a texture of our own: sampling it while
	 * the FBO it is attached to is bound for drawing is a feedback loop (round 2: the right third read "sky" everywhere).
	 */
	private static int copyDepth(int fbo, int w, int h) {
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		if (copyTex == 0) copyTex = GL11.glGenTextures();
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, copyTex);
		if (w != copyW || h != copyH) {
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (FloatBuffer) null);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
			copyW = w;
			copyH = h;
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
		return copyTex;
	}

	private static void set(int cap, boolean on) {
		if (on) GL11.glEnable(cap);
		else GL11.glDisable(cap);
	}

	private static final String VSH = "#version 150\nout vec2 uv;\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);uv=p;gl_Position=vec4(p*2.0-1.0,0.0,1.0);}\n";
	private static final String FSH = "#version 150\nin vec2 uv;\nout vec4 o;\nuniform int Mode;uniform int HasDh;uniform vec4 Box;uniform sampler2D Scene;uniform sampler2D Dh;\n"
			+ "void main(){\n if(uv.y<Box.y||uv.y>Box.w) discard;\n"
			+ " if(uv.x<0.333){ if(Mode!=0) discard; o=vec4(0.0,1.0,0.0,1.0); return; }\n"
			+ " bool sky=texture(Scene,uv).r>=0.99999;\n"
			+ " if(!sky) discard;\n"
			+ " if(uv.x>0.667){ o=vec4(1.0,0.0,1.0,1.0); return; }\n"
			+ " bool dhSky=HasDh==0||texture(Dh,uv).r>=0.99999;\n"
			+ " o=dhSky?vec4(1.0,0.0,1.0,1.0):vec4(1.0,1.0,0.0,1.0);\n}\n";

	private static boolean ready() {
		if (program != 0) return true;
		if (broken) return false;
		try {
			int vs = shader(GL20.GL_VERTEX_SHADER, VSH), fs = shader(GL20.GL_FRAGMENT_SHADER, FSH);
			int p = GL20.glCreateProgram();
			GL20.glAttachShader(p, vs);
			GL20.glAttachShader(p, fs);
			GL20.glLinkProgram(p);
			if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("link: " + GL20.glGetProgramInfoLog(p));
			GL20.glDeleteShader(vs);
			GL20.glDeleteShader(fs);
			program = p;
			uMode = GL20.glGetUniformLocation(p, "Mode");
			uHasDh = GL20.glGetUniformLocation(p, "HasDh");
			uBox = GL20.glGetUniformLocation(p, "Box");
			uScene = GL20.glGetUniformLocation(p, "Scene");
			uDh = GL20.glGetUniformLocation(p, "Dh");
			int was = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
			vao = GL30.glGenVertexArrays();
			GL30.glBindVertexArray(was);
			RadarAddonMod.LOGGER.info("[B0] spike on: program {} vao {}", program, vao);
			return true;
		} catch (Throwable t) {
			broken = true;
			RadarAddonMod.LOGGER.error("[B0] spike shader failed", t);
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

	// ---- GL debug output
	private static boolean debugTried;

	private static void debugOutput() {
		if (debugTried) return;
		debugTried = true;
		var caps = GL.getCapabilities();
		if (!caps.OpenGL43 && !caps.GL_KHR_debug) {
			RadarAddonMod.LOGGER.info("[B0] no KHR_debug; glGetError only");
			return;
		}
		GL11.glEnable(GL43.GL_DEBUG_OUTPUT);
		GL11.glEnable(GL43.GL_DEBUG_OUTPUT_SYNCHRONOUS);
		debugCb = GLDebugMessageCallback.create((source, type, id, severity, length, message, user) -> {
			if (type != GL43.GL_DEBUG_TYPE_ERROR && severity != GL43.GL_DEBUG_SEVERITY_HIGH) return;
			debugErrors++;
			if (debugLogged++ < 30) RadarAddonMod.LOGGER.warn("[B0] GL debug type 0x{} severity 0x{} id {}: {}", Integer.toHexString(type), Integer.toHexString(severity), id, GLDebugMessageCallback.getMessage(length, message));
		});
		GL43.glDebugMessageCallback(debugCb, 0L);
		RadarAddonMod.LOGGER.info("[B0] GL debug output on (synchronous), {}", GL11.glGetString(GL11.GL_RENDERER));
	}

	// ---- depth statistics (every 3 s)
	private static void stats(String where) {
		if (!pack()) return;
		String scene = (sceneDepth == 0 ? "none" : skyShare(sceneDepth)) + " | copy " + (copyTex == 0 ? "none" : skyShare(copyTex));
		int dh = irisDhDepth();
		String dhs = dh > 0 ? skyShare(dh) : "none (" + dh + ")";
		RadarAddonMod.LOGGER.info("[B0] at {}: iris RenderTargets depth tex {} | frames {} shadow-pass skips {} | AFTER_LEVEL draws {} | post draws {} (gui pre {}, tick end {}) | scene fbo {} depth tex {} {}x{} sky {} | iris DH depth tex {} sky {} | glGetError {} debug errors {} | screen {}",
				where, irisDepth, frames, shadowSkips, afterLevelDraws, postDraws, guiPreFrames, tickEndDraws, sceneFbo, sceneDepth, sceneW, sceneH, scene, dh, dhs, glErrors, debugErrors,
				Minecraft.getInstance().screen == null ? "none" : Minecraft.getInstance().screen.getClass().getSimpleName());
	}

	/** Share of the depth texture's texels at the far plane: whole picture / top half / bottom half. */
	private static String skyShare(int tex) {
		int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		try {
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
			int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			int fmt = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
			if (w <= 0 || h <= 0) return "empty";
			int packAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT), packBuf = GL11.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING);
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
			GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, 0);
			FloatBuffer b = BufferUtils.createFloatBuffer(w * h);
			GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, b);
			GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, packBuf);
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, packAlign);
			int all = 0, top = 0, bottom = 0;
			for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
				if (b.get(y * w + x) < 0.99999f) continue;
				all++;
				if (y >= h / 2) top++;
				else bottom++;
			}
			int half = w * (h / 2);
			return String.format("%.1f%% (top %.1f%%, bottom %.1f%%) fmt 0x%s %dx%d", 100.0 * all / (w * h), 100.0 * top / half, 100.0 * bottom / half, Integer.toHexString(fmt), w, h);
		} catch (Throwable t) {
			return "read failed: " + t;
		} finally {
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
		}
	}
}
