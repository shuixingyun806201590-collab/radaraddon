package com.yourname.radaraddon.client.vapor;

import net.minecraft.world.entity.Entity;

/**
 * VAPOR-1b: one part of an aircraft: a VS ship, or a Create contraption entity riding a VS ship (a flap). Its local frame is its
 * scan's block-minimum corner and block axes; {@link #frame} (origin, then the three local unit axes, all world) maps it to the
 * world. {@code geometry} is the extraction used for drawing: the scan's own for a one-part aircraft, else re-extracted with the
 * aircraft's axes ({@link WingExtract#extractPart}). Plain mutable data.
 */
public final class VaporPart {
	/** Ship id, or {@code -(entity id + 1)} for a contraption. */
	public final long key;
	/** The VS ship (for a contraption: the ship it rides). */
	Object ship;
	/** Null for a ship part. */
	Entity contraption;
	WingScanEntry scan;
	WingGeometry geometry;
	/** What {@link #geometry} was made from: scan version and forced axes (-1 = the scan's own extraction). */
	int madeVersion = -1, madeNormal = -2, madeChord = -2, madeTipward = -2;
	boolean madeSwap;
	/** Tick frame: origin x y z, then local x, y, z axes in world (render frames are computed in the render pass). */
	final double[] frame = new double[12];
	boolean frameOk;
	/** This part's nose sign on its own chord axis. */
	int nose = 1;
	long seenTick;

	VaporPart(long key) {
		this.key = key;
	}

	boolean isContraption() { return contraption != null; }

	/** World point of local (x, y, z) through {@code f}. */
	static void apply(double[] f, double x, double y, double z, double[] out) {
		out[0] = f[0] + f[3] * x + f[6] * y + f[9] * z;
		out[1] = f[1] + f[4] * x + f[7] * y + f[10] * z;
		out[2] = f[2] + f[5] * x + f[8] * y + f[11] * z;
	}

	/** World direction of local axis {@code a} through {@code f}. */
	static double axis(double[] f, int a, int c) { return f[3 + a * 3 + c]; }
}
