package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-3D: one finished aero job: the condensation field and its iso-shells, and the aero frame it is expressed in (unit
 * vectors of the aero x / y / z axes in the main part's local block coordinates; origin = local origin). Immutable; built on
 * the worker thread from pure inputs.
 */
public final class VaporAeroResult {
	public final VaporField field;
	/** Continuous F-15-style visual envelope; separate from the physical cooling field. Read-only after publication. */
	public final VaporCloudField cloudField;
	public final VaporMesh[] shells;
	public final double[] ex, ey, ez;
	public final double millis;
	/** Main part key and its scan version the frame belongs to (a re-scan moves the local origin). */
	public final long mainKey;
	public final int mainVersion;
	/** VAPOR-P: condensation cells to release puffs from (aero x y z triples) and their running density sum (weighted pick). */
	public float[] emitPoints = new float[0], emitCumulative = new float[0];
	/** VAPOR-P: emission point over the wing (at or ahead of the trailing edge): its puffs ride with the aircraft. */
	public boolean[] emitOver = new boolean[0];
	/** VAPOR-P: emission lattice spacing (blocks) and condensation strength 0..1. */
	public float emitSpacing = .5f, strength;
	/** VAPOR-P: height range of the emission points (aero y), for the cloud's self-shading (top bright, bottom darker). */
	public float emitYMin, emitYMax;

	public VaporAeroResult(VaporField field, VaporMesh[] shells, double[] ex, double[] ey, double[] ez, double millis, long mainKey, int mainVersion) {
		this(field, shells, ex, ey, ez, millis, mainKey, mainVersion, VaporCloudField.empty());
	}

	public VaporAeroResult(VaporField field, VaporMesh[] shells, double[] ex, double[] ey, double[] ez, double millis,
			long mainKey, int mainVersion, VaporCloudField cloudField) {
		this.field = field;
		this.cloudField = cloudField == null ? VaporCloudField.empty() : cloudField;
		this.shells = shells;
		this.ex = ex;
		this.ey = ey;
		this.ez = ez;
		this.millis = millis;
		this.mainKey = mainKey;
		this.mainVersion = mainVersion;
	}

	/** Worker-only completion: preserve the legacy emission arrays, then publish the visual field and complete job timing. */
	VaporAeroResult completed(VaporCloudField visual, double totalMillis) {
		VaporAeroResult out = new VaporAeroResult(field, shells, ex, ey, ez, totalMillis, mainKey, mainVersion, visual);
		out.emitPoints = emitPoints;
		out.emitCumulative = emitCumulative;
		out.emitOver = emitOver;
		out.emitSpacing = emitSpacing;
		out.strength = strength;
		out.emitYMin = emitYMin;
		out.emitYMax = emitYMax;
		return out;
	}
}
