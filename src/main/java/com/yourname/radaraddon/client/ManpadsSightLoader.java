package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Decodes the MANPADS sight and splits it into the sight without its lock marks and the marks alone, off the render thread
 * (hitch 10-25: the first aim decoded the full-screen PNG and walked every pixel on the render thread, a 200 ms frame). The render
 * thread only uploads the two images once done (ManpadsLauncherHud.prepareSight). Top-level class, no lambdas.
 */
final class ManpadsSightLoader implements Runnable {
	private final ResourceManager resources;
	private final ResourceLocation sight;
	volatile NativeImage rest, marks;
	volatile boolean done, failed;

	ManpadsSightLoader(ResourceManager resources, ResourceLocation sight) {
		this.resources = resources;
		this.sight = sight;
	}

	@Override
	public void run() {
		NativeImage base = null;
		try {
			var res = resources.getResource(sight).orElse(null);
			if (res == null) {
				failed = true;
				return;
			}
			try (var in = res.open()) {
				base = NativeImage.read(in);
			}
			int w = base.getWidth();
			int h = base.getHeight();
			NativeImage r = new NativeImage(w, h, false);
			NativeImage m = new NativeImage(w, h, true);
			r.copyFrom(base);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int px = base.getPixelRGBA(x, y);
					int red = px & 255;
					int g = (px >> 8) & 255;
					int b = (px >> 16) & 255;
					if (g > 80 && g > red + 30 && g > b + 30) {
						r.setPixelRGBA(x, y, 0);
						m.setPixelRGBA(x, y, (px & 0xFF000000) | 0x00FFFFFF);
					} else {
						m.setPixelRGBA(x, y, 0);
					}
				}
			}
			rest = r;
			marks = m;
		} catch (Throwable t) {
			failed = true;
		} finally {
			if (base != null) base.close();
			done = true;
		}
	}
}
