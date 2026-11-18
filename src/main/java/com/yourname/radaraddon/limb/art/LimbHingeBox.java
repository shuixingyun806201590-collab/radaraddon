package com.yourname.radaraddon.limb.art;

/**
 * LIMB-4: one box of the approved hinge (art/limb/preview/hinge.html, assets/radaraddon/limb/hinge_art.json): from / to in
 * px of the preview's cell frame (pivot at 8, 8, 8), turned {@link #angle} degrees about {@link #axis} through {@link #origin}
 * when the axis is not {@code 0}; material {@code m}; {@link #flat} = a round part (plain faces). Pure. Top-level class.
 */
public final class LimbHingeBox {
	public final double[] from, to, origin;
	public final char axis;
	public final double angle;
	public final String material;
	public final boolean flat;
	public final String name;

	public LimbHingeBox(double[] from, double[] to, char axis, double angle, double[] origin, String material, boolean flat, String name) {
		this.from = from;
		this.to = to;
		this.axis = axis;
		this.angle = angle;
		this.origin = origin;
		this.material = material;
		this.flat = flat;
		this.name = name;
	}
}
