package com.fullbenchb.stagemark;

import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 台架D, bench only: /stagemark glstate <tag> <frames> -- one line per stage (first and last listener) with the GL state the
 * composite session asked for (blend + funcs, masks, depth func, active unit and 2D bindings of units 0-7, program, VAO, clip
 * distances 0-7, rasterizer discard, draw/read FBO, viewport, scissor, cull) plus GlStateManager's cached depth-test flag.
 */
final class GlStateDump {
	private GlStateDump() {}

	static volatile int frames;
	static volatile String tag = "gl";
	private static PrintWriter out;
	private static long frame;

	static void at(String stage, String prio) {
		if (frames <= 0) return;
		try {
			if (out == null) {
				Path p = Minecraft.getInstance().gameDirectory.toPath().resolve("stagemark/glstate-" + tag + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".csv");
				Files.createDirectories(p.getParent());
				out = new PrintWriter(Files.newBufferedWriter(p));
				out.println("frame,stage,prio,state");
			}
			if (stage.endsWith("after_sky") && "first".equals(prio)) frame++;
			out.println(frame + "," + stage + "," + prio + "," + state());
			if (stage.endsWith("after_level") && "last".equals(prio)) {
				frames--;
				out.flush();
				if (frames <= 0) { out.close(); out = null; }
			}
		} catch (Throwable t) {
			frames = 0;
			System.err.println("[stagemark] glstate failed: " + t);
		}
	}

	private static String state() {
		StringBuilder b = new StringBuilder();
		ByteBuffer cm = BufferUtils.createByteBuffer(16);
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
		IntBuffer vp = BufferUtils.createIntBuffer(16);
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
		b.append("blend=").append(GL11.glIsEnabled(GL11.GL_BLEND))
			.append(" bfunc=").append(GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB)).append('/').append(GL11.glGetInteger(GL14.GL_BLEND_DST_RGB)).append('/')
			.append(GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA)).append('/').append(GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA))
			.append(" beq=").append(GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB))
			.append(" cmask=").append(cm.get(0)).append(cm.get(1)).append(cm.get(2)).append(cm.get(3))
			.append(" dmask=").append(GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK))
			.append(" dtest=").append(GL11.glIsEnabled(GL11.GL_DEPTH_TEST))
			.append(" dfunc=").append(GL11.glGetInteger(GL11.GL_DEPTH_FUNC))
			.append(" cull=").append(GL11.glIsEnabled(GL11.GL_CULL_FACE))
			.append(" scissor=").append(GL11.glIsEnabled(GL11.GL_SCISSOR_TEST))
			.append(" rdiscard=").append(GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD));
		int clip = 0;
		for (int c = 0; c < 8; c++) if (GL11.glIsEnabled(GL30.GL_CLIP_DISTANCE0 + c)) clip |= 1 << c;
		b.append(" clip=").append(clip)
			.append(" prog=").append(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM))
			.append(" vao=").append(GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING))
			.append(" drawFb=").append(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING))
			.append(" readFb=").append(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING))
			.append(" vp=").append(vp.get(0)).append(':').append(vp.get(1)).append(':').append(vp.get(2)).append(':').append(vp.get(3));
		int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		b.append(" unit=").append(active - GL13.GL_TEXTURE0).append(" tex=");
		for (int u = 0; u < 8; u++) {
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
			b.append(u == 0 ? "" : ":").append(GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
		}
		GL13.glActiveTexture(active);
		b.append(" err=0x").append(Integer.toHexString(GL11.glGetError()));
		try {
			var f = com.mojang.blaze3d.platform.GlStateManager.class.getDeclaredField("DEPTH");
			f.setAccessible(true);
			Object depth = f.get(null);
			var mode = depth.getClass().getDeclaredField("mode");
			mode.setAccessible(true);
			Object bs = mode.get(depth);
			var en = bs.getClass().getDeclaredField("enabled");
			en.setAccessible(true);
			b.append(" gsmDtest=").append(en.getBoolean(bs));
		} catch (Throwable t) { b.append(" gsmDtest=?"); }
		return b.toString();
	}
}
