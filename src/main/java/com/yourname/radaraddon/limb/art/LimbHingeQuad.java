package com.yourname.radaraddon.limb.art;

/**
 * LIMB-4: one quad of the hinge mesh (pure): four corners (blocks from the pivot, the preview's frame, the body's own),
 * their texel coordinates on the 16x16 tile (0..16, u right, v down), the face normal and the tile ({@code "plate"},
 * {@code "plate_flat"}, ...). Top-level class.
 */
public final class LimbHingeQuad {
	/** x, y, z of the corners 0..3 (counter-clockwise seen from outside). */
	public final double[] pos;
	/** u, v of the corners (texels). */
	public final double[] uv;
	public final double[] normal;
	public final String tile;

	public LimbHingeQuad(double[] pos, double[] uv, double[] normal, String tile) {
		this.pos = pos;
		this.uv = uv;
		this.normal = normal;
		this.tile = tile;
	}
}
