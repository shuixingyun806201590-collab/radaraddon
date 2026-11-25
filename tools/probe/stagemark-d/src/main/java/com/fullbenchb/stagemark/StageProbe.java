package com.fullbenchb.stagemark;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.KHRDebug;
import org.lwjgl.system.MemoryStack;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.FloatBuffer;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;

/** The work behind the markers and the samples. Render thread only. */
public final class StageProbe {
	private StageProbe() {}

	static volatile int frames;          // frames left to sample (0: markers only)
	static volatile boolean markers = true;
	static volatile int extraX = -1, extraY = -1;
	private static long frame;
	private static PrintWriter out;
	private static String fileName;
	private static int ownFbo;
	private static Object dhProxy;
	private static java.lang.reflect.Method dhDepthId;
	private static boolean dhTried;

	static String file() {
		if (fileName == null) fileName = "stagemark/samples-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".csv";
		return fileName;
	}

	static void at(String stage, String prio) {
		if (stage.endsWith("after_sky") && "first".equals(prio)) frame++;
		GLCapabilities caps = GL.getCapabilities();
		if (markers && caps.GL_KHR_debug) {
			String m = "SM>" + stage + "/" + prio + " f" + frame;
			KHRDebug.glDebugMessageInsert(KHRDebug.GL_DEBUG_SOURCE_APPLICATION, KHRDebug.GL_DEBUG_TYPE_MARKER, 0x5300, KHRDebug.GL_DEBUG_SEVERITY_NOTIFICATION, m);
		}
		VeilDump.at(stage, prio);
		GlStateDump.at(stage, prio);
		if (frames <= 0) return;
		try {
			sample(stage, prio);
		} catch (Throwable t) {
			frames = 0;
			System.err.println("[stagemark] sample failed: " + t);
		}
		if (stage.endsWith("after_level") && "last".equals(prio)) {
			frames--;
			if (out != null) out.flush();
			if (frames <= 0 && out != null) { out.close(); out = null; fileName = null; }
		}
	}

	private static void open() throws IOException {
		if (out != null) return;
		Path p = Minecraft.getInstance().gameDirectory.toPath().resolve(file());
		Files.createDirectories(p.getParent());
		out = new PrintWriter(new FileWriter(p.toFile()));
		out.println("frame,stage,prio,drawFb,readFb,depthTest,depthMask,depthFunc,blend,drawDepthAtt,drawDepthType,drawDepthBits,mainFb,mainDepthTex,dhDepthTex,pt,x,y,mainDepth,mainR,mainG,mainB,mainA,dhDepth,dhTexFormat,dhClip");
	}

	private static java.lang.reflect.Field okF, payF;
	private static java.lang.reflect.Method nearOf, farOf, overrideOf;
	static String dhClip = "";

	private static int dhTex() {
		if (!dhTried) {
			dhTried = true;
			try {
				ClassLoader l = StageProbe.class.getClassLoader();
				dhProxy = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed", true, l).getField("renderProxy").get(null);
				if (dhProxy != null) {
					dhDepthId = Class.forName("com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderProxy", true, l).getMethod("getDhDepthTextureId");
					try {
						Class<?> util = Class.forName("com.seibel.distanthorizons.core.util.RenderUtil", true, l);
						nearOf = util.getMethod("getNearClipPlaneDistanceInBlocks", float.class);
						overrideOf = util.getMethod("getHeightBasedNearClipOverride");
						farOf = util.getMethod("getFarClipPlaneDistanceInBlocks");
					} catch (Throwable t) { nearOf = null; }
				}
			} catch (Throwable t) { dhProxy = null; System.err.println("[stagemark] DH proxy: " + t); }
		}
		if (dhProxy == null) {
			dhTried = false; // DH's Delayed fields fill in late: try again next time
			return -1;
		}
		try {
			if (nearOf != null) dhClip = "near " + nearOf.invoke(null, 1f) + " override " + overrideOf.invoke(null) + " far " + farOf.invoke(null);
			Object r = dhDepthId.invoke(dhProxy);
			if (r instanceof Number n) return n.intValue();
			if (r == null) return -4;
			if (okF == null) { okF = r.getClass().getField("success"); payF = r.getClass().getField("payload"); }
			if (!okF.getBoolean(r)) return -5;
			Object v = payF.get(r);
			return v instanceof Number n2 ? n2.intValue() : -2;
		} catch (Throwable t) { System.err.println("[stagemark] DH depth id: " + t); return -3; }
	}

	private static void sample(String stage, String prio) throws IOException {
		open();
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = mc.getMainRenderTarget();
		int w = main.width, h = main.height;
		int drawFb = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int readFb = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		boolean dt = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		boolean dm = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		int df = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
		boolean bl = GL11.glIsEnabled(GL11.GL_BLEND);
		int attName = -1, attType = -1, attBits = -1;
		if (drawFb != 0) {
			int objType = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
			if (objType != GL11.GL_NONE) {
				attName = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
				attType = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE);
				attBits = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE);
			}
		}
		int dhTex = dhTex();
		int[][] pts = {{w / 2, h / 2}, {w / 4, h / 4}, {3 * w / 4, h / 4}, {w / 4, 3 * h / 4}, {3 * w / 4, 3 * h / 4}, {w / 2, h / 2 - h / 10}, {w / 2, h / 2 + h / 10}, {extraX, extraY}};
		String[] names = {"c", "tl", "tr", "bl", "br", "cUp", "cDown", "extra"};
		// DH's depth texture through a frame buffer of our own
		int dhW = -1, dhH = -1, dhFmt = -1;
		if (dhTex > 0) {
			if (ownFbo == 0) ownFbo = GL30.glGenFramebuffers();
			int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, dhTex);
			dhW = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
			dhH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			dhFmt = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
		}
		try (MemoryStack st = MemoryStack.stackPush()) {
			FloatBuffer f = st.mallocFloat(1);
			ByteBuffer c = st.malloc(4);
			for (int i = 0; i < pts.length; i++) {
				int x = pts[i][0], y = pts[i][1];
				if (x < 0 || y < 0 || x >= w || y >= h) continue;
				int gy = h - 1 - y;
				GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
				GL11.glReadPixels(x, gy, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, f);
				float md = f.get(0);
				GL11.glReadPixels(x, gy, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, c);
				int r = c.get(0) & 255, g = c.get(1) & 255, b = c.get(2) & 255, a = c.get(3) & 255;
				String dd = "";
				if (dhTex > 0 && dhW > 0) {
					GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, ownFbo);
					GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, dhTex, 0);
					GL11.glReadBuffer(GL11.GL_NONE);
					if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE) {
						int dx = x * dhW / w, dy = gy * dhH / h;
						GL11.glReadPixels(dx, dy, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, f);
						dd = Float.toString(f.get(0));
					} else dd = "incomplete";
					GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, 0, 0);
				}
				GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFb);
				out.println(frame + "," + stage + "," + prio + "," + drawFb + "," + readFb + "," + dt + "," + dm + "," + df + "," + bl + ","
					+ attName + "," + attType + "," + attBits + "," + main.frameBufferId + "," + main.getDepthTextureId() + "," + dhTex + ","
					+ names[i] + "," + x + "," + y + "," + md + "," + r + "," + g + "," + b + "," + a + "," + dd + "," + Integer.toHexString(dhFmt) + "," + dhClip.replace(',', ';'));
			}
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFb);
	}
}
