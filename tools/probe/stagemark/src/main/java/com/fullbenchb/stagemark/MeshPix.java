package com.fullbenchb.stagemark;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * Bench-only read-back of the far mesh's after-pack textures at given screen points (top-left origin, in the window's
 * pixels): sceneCopy depth, Iris's DH depth, the mesh frame buffer's colourTex RGBA, and depthWay. Read by reflection;
 * nothing of the mod is changed. Logged as "[stagemark] MESHPIX ...".
 */
public final class MeshPix {
	private MeshPix() {}

	static int[][] points;
	static int left;

	static void at(String stage) {
		if (left <= 0 || points == null) return;
		if (!stage.endsWith("after_level") && !stage.endsWith("after_sky")) return;
		left--;
		try {
			Class<?> c = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundMeshAfterPack");
			int colour = intField(c, "colourTex"), scene = intField(c, "sceneCopy"), w = intField(c, "w"), h = intField(c, "h");
			int sw = intField(c, "sceneW"), sh = intField(c, "sceneH");
			Method dm = c.getDeclaredMethod("dhDepth");
			dm.setAccessible(true);
			int dh = (Integer) dm.invoke(null);
			Field wf = c.getDeclaredField("depthWay");
			wf.setAccessible(true);
			String way = String.valueOf(wf.get(null));
			String meshDh = "?";
			try {
				Class<?> mc = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundMeshDh");
				Field df = mc.getDeclaredField("depthTex");
				df.setAccessible(true);
				meshDh = String.valueOf(df.getInt(null));
			} catch (Throwable t) {
				meshDh = "n/a (" + t.getClass().getSimpleName() + ")";
			}
			int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			int tex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			int pack = GL11.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING), align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
			GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, 0);
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
			ByteBuffer col = null;
			FloatBuffer sc = null, dd = null;
			if (colour != 0 && w > 0 && h > 0) {
				col = BufferUtils.createByteBuffer(w * h * 4);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, colour);
				GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, col);
			}
			if (scene != 0 && sw > 0 && sh > 0) {
				sc = BufferUtils.createFloatBuffer(sw * sh);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, scene);
				GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, sc);
			}
			int dw = 0, dhh = 0;
			if (dh > 0) {
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, dh);
				dw = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
				dhh = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
				dd = BufferUtils.createFloatBuffer(dw * dhh);
				GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, dd);
			}
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex0);
			GL13.glActiveTexture(active);
			GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, pack);
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
			int ww = net.minecraft.client.Minecraft.getInstance().getWindow().getWidth();
			int wh = net.minecraft.client.Minecraft.getInstance().getWindow().getHeight();
			StringBuilder s = new StringBuilder();
			s.append(String.format("stage %s window %dx%d mesh %dx%d scene %dx%d dh tex %d %dx%d DhGroundMeshDh.depthTex %s depthWay '%s'", stage, ww, wh, w, h, sw, sh, dh, dw, dhh, meshDh, way));
			for (int[] p : points) {
				s.append(String.format(" | pt %d,%d:", p[0], p[1]));
				if (col != null) {
					int x = p[0] * w / ww, y = h - 1 - p[1] * h / wh, i = (y * w + x) * 4;
					s.append(String.format(" colourTex rgba %d,%d,%d,%d", col.get(i) & 0xFF, col.get(i + 1) & 0xFF, col.get(i + 2) & 0xFF, col.get(i + 3) & 0xFF));
				}
				if (sc != null) {
					int x = p[0] * sw / ww, y = sh - 1 - p[1] * sh / wh;
					s.append(String.format(" sceneCopy %.7f", sc.get(y * sw + x)));
				}
				if (dd != null) {
					int x = p[0] * dw / ww, y = dhh - 1 - p[1] * dhh / wh;
					s.append(String.format(" irisDhDepth %.7f", dd.get(y * dw + x)));
				}
			}
			org.apache.logging.log4j.LogManager.getLogger("stagemark").info("[stagemark] MESHPIX {}", s);
		} catch (Throwable t) {
			org.apache.logging.log4j.LogManager.getLogger("stagemark").info("[stagemark] MESHPIX failed: {}", t.toString());
		}
	}

	private static int intField(Class<?> c, String n) throws ReflectiveOperationException {
		Field f = c.getDeclaredField(n);
		f.setAccessible(true);
		return f.getInt(null);
	}
}
