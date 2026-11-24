package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * VAPOR-3D: one aircraft's density atlas for volume mode: grid y slices (each nx × nz texels, alpha = density) tiled
 * {@code tilesX} across; re-uploaded when a new field arrives. Linear filtering. Render thread only.
 */
final class VaporVolumeTexture {
	DynamicTexture texture;
	int tilesX = 1, tilesY = 1;
	private VaporField uploaded;

	void update(VaporField f) {
		if (f == uploaded && texture != null) return;
		tilesX = (int) Math.ceil(Math.sqrt(f.ny));
		tilesY = (f.ny + tilesX - 1) / tilesX;
		int w = tilesX * f.nx, h = tilesY * f.nz;
		NativeImage img = texture != null ? texture.getPixels() : null;
		if (img == null || img.getWidth() != w || img.getHeight() != h) {
			close();
			texture = new DynamicTexture(w, h, false);
			texture.setFilter(true, false);
			img = texture.getPixels();
		}
		img.fillRect(0, 0, w, h, 0);
		for (int j = 0; j < f.ny; j++) {
			int tx = (j % tilesX) * f.nx, ty = (j / tilesX) * f.nz;
			for (int k = 0; k < f.nz; k++) for (int i = 0; i < f.nx; i++) {
				int a = (int) (Math.max(0, Math.min(1, f.density[f.index(i, j, k)])) * 255);
				if (a > 0) img.setPixelRGBA(tx + i, ty + k, a << 24 | 0xFFFFFF);
			}
		}
		texture.upload();
		uploaded = f;
	}

	void close() {
		if (texture != null) texture.close();
		texture = null;
		uploaded = null;
	}
}
