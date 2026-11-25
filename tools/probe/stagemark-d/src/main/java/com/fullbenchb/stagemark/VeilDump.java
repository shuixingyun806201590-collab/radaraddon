package com.fullbenchb.stagemark;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 台架D, bench only (never deployed): one frame's full-picture dumps for the V7 veil. Raw little-endian files
 * (origin bottom-left, GL order) + meta.txt:
 * AFTER_WEATHER/last: main depth (f32) and colour (rgba8);
 * AFTER_LEVEL/first: main colour (before the mod's after-pack composite, which runs at normal priority);
 * AFTER_LEVEL/last: main colour (after), and by reflection the mod's DhGroundMeshAfterPack textures: colourTex (rgba8, the mesh
 * with its alpha), sceneCopy (f32), Iris' DH depth (f32), picCopy (rgba8); sizes of all; write masks and Iris' lock state.
 */
final class VeilDump {
	private VeilDump() {}

	static volatile int pending; // frames to dump
	static volatile String tag = "veil";
	private static Path dir;
	private static PrintWriter meta;
	private static final String AP = "com.yourname.radaraddon.dhground.client.DhGroundMeshAfterPack";

	static void at(String stage, String prio) {
		if (pending <= 0) return;
		try {
			if (stage.endsWith("after_weather") && "last".equals(prio)) {
				open();
				mainDump("w-last");
			} else if (stage.endsWith("after_level") && "first".equals(prio) && meta != null) {
				mainDump("l-first");
			} else if (stage.endsWith("after_level") && "last".equals(prio) && meta != null) {
				mainDump("l-last");
				modDump();
				meta.close();
				meta = null;
				pending--;
				Minecraft.getInstance().gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("[stagemark] veil dump -> " + dir));
			}
		} catch (Throwable t) {
			pending = 0;
			System.err.println("[stagemark] veil dump failed: " + t);
			t.printStackTrace();
			if (meta != null) { meta.println("error " + t); meta.close(); meta = null; }
		}
	}

	private static void open() throws IOException {
		dir = Minecraft.getInstance().gameDirectory.toPath().resolve("stagemark/" + tag + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()));
		Files.createDirectories(dir);
		meta = new PrintWriter(Files.newBufferedWriter(dir.resolve("meta.txt")));
		RenderTarget m = Minecraft.getInstance().getMainRenderTarget();
		meta.println("main fbo " + m.frameBufferId + " colourTex " + m.getColorTextureId() + " depthTex " + m.getDepthTextureId() + " size " + m.width + "x" + m.height
			+ " colourTexSize " + texSize(m.getColorTextureId()) + " depthTexSize " + texSize(m.getDepthTextureId()));
		var mc = Minecraft.getInstance();
		if (mc.player != null) meta.println(String.format(java.util.Locale.ROOT, "camera %.2f %.2f %.2f yaw %.2f pitch %.2f time %d", mc.gameRenderer.getMainCamera().getPosition().x, mc.gameRenderer.getMainCamera().getPosition().y, mc.gameRenderer.getMainCamera().getPosition().z, mc.player.getYRot(), mc.player.getXRot(), mc.level.getDayTime()));
	}

	private static String texSize(int tex) {
		if (tex <= 0 || !GL11.glIsTexture(tex)) return "-";
		int prev = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
		String s = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) + "x" + GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT)
			+ " fmt 0x" + Integer.toHexString(GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT));
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, prev);
		return s;
	}

	private static void state(String what) {
		ByteBuffer cm = BufferUtils.createByteBuffer(16);
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
		String lock = "-";
		try {
			Class<?> c = Class.forName("net.irisshaders.iris.gl.blending.DepthColorStorage");
			lock = String.valueOf(c.getMethod("isDepthColorLocked").invoke(null));
		} catch (Throwable t) { lock = "n/a " + t.getClass().getSimpleName(); }
		meta.println(what + " state: drawFb " + GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) + " readFb " + GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
			+ " colorMask " + cm.get(0) + cm.get(1) + cm.get(2) + cm.get(3) + " depthMask " + GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK) + " depthTest " + GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
			+ " blend " + GL11.glIsEnabled(GL11.GL_BLEND) + " irisDepthColorLocked " + lock + " glError 0x" + Integer.toHexString(GL11.glGetError()));
	}

	private static void mainDump(String what) throws IOException {
		state(what);
		RenderTarget m = Minecraft.getInstance().getMainRenderTarget();
		int w = m.width, h = m.height;
		int readFb = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), pack = GL11.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING), align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
		int rb = GL11.glGetInteger(GL11.GL_READ_BUFFER);
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, 0);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, m.frameBufferId);
		GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
		ByteBuffer c = BufferUtils.createByteBuffer(w * h * 4);
		GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, c);
		write(what + "-main-rgba8.bin", c);
		if (what.startsWith("w-")) {
			ByteBuffer d = BufferUtils.createByteBuffer(w * h * 4);
			GL11.glReadPixels(0, 0, w, h, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, d);
			write(what + "-main-depth-f32.bin", d);
		}
		GL11.glReadBuffer(rb);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFb);
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, pack);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
		meta.println(what + " main " + w + "x" + h);
	}

	private static int field(Class<?> c, String name) {
		try {
			var f = c.getDeclaredField(name);
			f.setAccessible(true);
			return f.getInt(null);
		} catch (Throwable t) { return -1; }
	}

	private static void modDump() throws IOException {
		Class<?> c;
		try { c = Class.forName(AP); } catch (Throwable t) { meta.println("mod class not found: " + t); return; }
		int colourTex = field(c, "colourTex"), sceneCopy = field(c, "sceneCopy"), picCopy = field(c, "picCopy"), fbo = field(c, "fbo");
		meta.println("mod fbo " + fbo + " colourTex " + colourTex + " (" + texSize(colourTex) + ") sceneCopy " + sceneCopy + " (" + texSize(sceneCopy) + ") picCopy " + picCopy + " (" + texSize(picCopy) + ")"
			+ " w " + field(c, "w") + " h " + field(c, "h") + " sceneW " + field(c, "sceneW") + " sceneH " + field(c, "sceneH") + " frames " + lfield(c, "frames") + " copies " + lfield(c, "copies"));
		try {
			var f = c.getDeclaredField("depthWay"); f.setAccessible(true); meta.println("depthWay " + f.get(null));
		} catch (Throwable t) {}
		int dh = irisDh();
		meta.println("irisDhDepth " + dh + " (" + texSize(dh) + ")");
		int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE), pack = GL11.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING), align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		int prev = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, 0);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
		tex(colourTex, "mod-mesh-rgba8.bin", false);
		tex(sceneCopy, "mod-scene-f32.bin", true);
		tex(picCopy, "mod-pic-rgba8.bin", false);
		tex(dh, "iris-dh-f32.bin", true);
		// (台架D, AIRC 11-25: our frame buffer's depth after the prime and the tiles: all near would mean the prime yielded everything)
		if (fbo > 0 && GL30.glIsFramebuffer(fbo)) {
			int rf = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
			int fw = field(c, "w"), fh = field(c, "h");
			if (fw > 0 && fh > 0) {
				ByteBuffer d = BufferUtils.createByteBuffer(fw * fh * 4);
				GL11.glReadPixels(0, 0, fw, fh, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, d);
				write("mod-fbo-depth-f32.bin", d);
				meta.println("mod-fbo-depth-f32.bin " + fw + "x" + fh + " glError 0x" + Integer.toHexString(GL11.glGetError()));
			}
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, rf);
		}
		for (String n : new String[] {"primes", "packPrimes", "primed"}) {
			long v = lfield(c, n);
			if (v >= 0) meta.println("field " + n + " " + v);
		}
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, prev);
		GL13.glActiveTexture(active);
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, pack);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
	}

	private static long lfield(Class<?> c, String name) {
		try { var f = c.getDeclaredField(name); f.setAccessible(true); return f.getLong(null); } catch (Throwable t) { return -1; }
	}

	private static void tex(int id, String name, boolean depth) throws IOException {
		if (id <= 0 || !GL11.glIsTexture(id)) return;
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
		int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
		ByteBuffer b = BufferUtils.createByteBuffer(w * h * 4);
		if (depth) GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, b);
		else GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
		write(name, b);
		meta.println(name + " " + w + "x" + h);
	}

	private static int irisDh() {
		try {
			Object pm = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
			Object p = pm.getClass().getMethod("getPipelineNullable").invoke(pm);
			if (p == null) return -2;
			Object dh = p.getClass().getMethod("getDHCompat").invoke(p);
			if (dh == null) return -3;
			Object t = dh.getClass().getMethod("getDepthTex").invoke(dh);
			return t instanceof Integer i ? i : -4;
		} catch (Throwable t) { return -1; }
	}

	private static void write(String name, ByteBuffer b) throws IOException {
		b.rewind();
		try (FileChannel ch = new FileOutputStream(dir.resolve(name).toFile()).getChannel()) { ch.write(b); }
	}
}
