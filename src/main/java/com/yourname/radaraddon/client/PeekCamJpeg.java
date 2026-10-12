package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.NativeImage;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;

/** NativeImage → 640p JPEG。顶层类，禁止塞进 EventBus。 */
public final class PeekCamJpeg {

	public static final int MAX_BYTES = 96 * 1024;
	public static final int WIDTH = 640;

	private PeekCamJpeg() {}

	public static byte[] encode(NativeImage src) {
		if (src == null) return new byte[0];
		int srcW = src.getWidth();
		int srcH = src.getHeight();
		if (srcW < 2 || srcH < 2) return new byte[0];
		int dstW = Math.min(WIDTH, srcW);
		int dstH = Math.max(1, srcH * dstW / srcW);
		BufferedImage dst = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < dstH; y++) {
			int sy = Math.min(srcH - 1, y * srcH / dstH);
			for (int x = 0; x < dstW; x++) {
				int sx = Math.min(srcW - 1, x * srcW / dstW);
				int abgr = src.getPixelRGBA(sx, sy);
				int r = abgr & 0xFF;
				int g = (abgr >>> 8) & 0xFF;
				int b = (abgr >>> 16) & 0xFF;
				dst.setRGB(x, y, (r << 16) | (g << 8) | b);
			}
		}
		float[] qualities = {0.52f, 0.38f, 0.26f};
		for (float q : qualities) {
			byte[] jpg = jpeg(dst, q);
			if (jpg.length > 0 && jpg.length <= MAX_BYTES) return jpg;
		}
		int w2 = 480;
		int h2 = Math.max(1, dstH * w2 / dstW);
		BufferedImage small = new BufferedImage(w2, h2, BufferedImage.TYPE_INT_RGB);
		Graphics2D g2 = small.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g2.drawImage(dst, 0, 0, w2, h2, null);
		g2.dispose();
		byte[] shrunk = jpeg(small, 0.32f);
		if (shrunk.length > 0 && shrunk.length <= MAX_BYTES) return shrunk;
		int w3 = 320;
		int h3 = Math.max(1, dstH * w3 / dstW);
		BufferedImage tiny = new BufferedImage(w3, h3, BufferedImage.TYPE_INT_RGB);
		Graphics2D g3 = tiny.createGraphics();
		g3.drawImage(dst, 0, 0, w3, h3, null);
		g3.dispose();
		byte[] last = jpeg(tiny, 0.22f);
		if (last.length > MAX_BYTES) return new byte[0];
		return last;
	}

	private static byte[] jpeg(BufferedImage img, float quality) {
		ImageWriter writer = null;
		try {
			Iterator<ImageWriter> it = ImageIO.getImageWritersByFormatName("jpeg");
			if (!it.hasNext()) return new byte[0];
			writer = it.next();
			ByteArrayOutputStream bos = new ByteArrayOutputStream(32 * 1024);
			try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bos)) {
				writer.setOutput(ios);
				ImageWriteParam p = writer.getDefaultWriteParam();
				if (p.canWriteCompressed()) {
					p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
					p.setCompressionQuality(quality);
				}
				writer.write(null, new IIOImage(img, null, null), p);
			}
			return bos.toByteArray();
		} catch (Exception e) {
			return new byte[0];
		} finally {
			if (writer != null) {
				try {
					writer.dispose();
				} catch (Exception ignored) {
				}
			}
		}
	}
}
