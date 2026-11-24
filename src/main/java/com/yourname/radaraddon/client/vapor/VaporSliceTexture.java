package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * VAPOR-3D slice fallback: one aircraft's density field as three atlases, one per grid axis (slice i of axis a is a tile of the
 * other two axes, alpha = density). Rebuilt when a new field arrives; linear filtering. Render thread only.
 */
final class VaporSliceTexture {
	final DynamicTexture[] tex = new DynamicTexture[3];
	final int[] tilesX = new int[3], tileW = new int[3], tileH = new int[3], count = new int[3];
	private VaporField uploaded;

	void update(VaporField f) {
		if (f == uploaded) return;
		int[] n = {f.nx, f.ny, f.nz};
		for (int a = 0; a < 3; a++) {
			int b = a == 0 ? 2 : 0, c = a == 1 ? 2 : 1; // tile axes: x-slices (z, y), y-slices (x, z), z-slices (x, y)
			count[a] = n[a];
			tileW[a] = n[b];
			tileH[a] = n[c];
			tilesX[a] = (int) Math.ceil(Math.sqrt(n[a]));
			int rows = (n[a] + tilesX[a] - 1) / tilesX[a], w = tilesX[a] * n[b], h = rows * n[c];
			NativeImage img = tex[a] != null ? tex[a].getPixels() : null;
			if (img == null || img.getWidth() != w || img.getHeight() != h) {
				if (tex[a] != null) tex[a].close();
				tex[a] = new DynamicTexture(w, h, false);
				tex[a].setFilter(true, false);
				img = tex[a].getPixels();
			}
			img.fillRect(0, 0, w, h, 0);
			int[] g = new int[3];
			for (int s = 0; s < n[a]; s++) {
				int ox = (s % tilesX[a]) * n[b], oy = (s / tilesX[a]) * n[c];
				g[a] = s;
				for (int j = 0; j < n[c]; j++) for (int i = 0; i < n[b]; i++) {
					g[b] = i;
					g[c] = j;
					float d = f.density[f.index(g[0], g[1], g[2])];
					int al = (int) (Math.max(0, Math.min(1, d)) * 255);
					if (al > 0) img.setPixelRGBA(ox + i, oy + j, al << 24 | 0xFFFFFF);
				}
			}
			tex[a].upload();
		}
		uploaded = f;
	}

	void close() {
		for (int a = 0; a < 3; a++) if (tex[a] != null) { tex[a].close(); tex[a] = null; }
		uploaded = null;
	}
}
