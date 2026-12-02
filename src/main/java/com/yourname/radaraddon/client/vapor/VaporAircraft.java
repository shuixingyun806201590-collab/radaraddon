package com.yourname.radaraddon.client.vapor;

import java.util.ArrayList;
import java.util.List;

/**
 * VAPOR-1 / 1b: one judged aircraft: one VS ship, or several touching VS ships moving together plus the Create contraptions on
 * them (VAPOR-1b). Keyed by its main ship (most blocks). Holds the smoothed state, the aircraft's axes in world (tick), the
 * tips picked this tick and the two tip trails (0 = left, 1 = right of the main ship's span). Plain mutable data.
 */
public final class VaporAircraft {
	public final long id;
	final List<VaporPart> parts = new ArrayList<>();
	VaporPart main;
	final VaporState state = new VaporState();
	final VaporTrail[] trails = {new VaporTrail(), new VaporTrail()};
	/** +1: the nose is towards the aircraft's chord direction {@link #chord}, -1 the other way. */
	int nose = 1;
	boolean overworld = true, active;
	/** Not Long.MIN_VALUE: {@code now - altitudeTick} must not overflow. */
	long altitudeTick = -1_000_000L, seenTick;
	double wx, wy, wz;
	/** Unit up (wing normal), chord and span (up × chord... see VaporClient#arrange) in world, and the main ship's centre. */
	final double[] up = new double[3], chord = new double[3], span = new double[3], centre = new double[3];
	/** Ticks in a row the velocity ran more along the span than the chord (card §7: chord judged wrong). */
	int spanwiseTicks;
	/** Multi-part aircraft: chord and span of the main ship exchanged (card §7). */
	boolean swapped;
	/** VAPOR-3D: smoothed load factor fed to the aero model, smoothed visibility (speed gate x altitude x airborne). */
	double nSmooth = 1, vis, previousVis;
	/** Visual-only interpolation of worker results. Kept in this aircraft's local aero frame. */
	final VaporCloudState cloud = new VaporCloudState();
	/** VAPOR-P: offset of this aircraft's patch noise, so two aircraft do not leave identical streaks. */
	final double seed = Math.random() * 1000;
	/** The last finished aero job, the one in flight, and when it was asked for. */
	VaporAeroResult aero;
	java.util.concurrent.Future<VaporAeroResult> pending;
	long aeroTick = -1_000_000L;
	/** VAPOR-P: last tick's main-part frame, to lay puffs continuously along the path between ticks. */
	final double[] prevFrame = new double[12];
	/** VAPOR-P: this aircraft's slot in {@link VaporPuffs} for the puffs riding with it; -1 = none free. */
	int slot = -1;
	boolean prevFrameOk;
	final VaporPart[] tipPart = new VaporPart[2];
	final WingPanel[] tipPanel = new WingPanel[2];

	VaporAircraft(long id) {
		this.id = id;
	}

	boolean visible() {
		return state.sheet > .005 || trails[0].count > 0 || trails[1].count > 0 || aero != null && vis > .005;
	}

	int area() {
		int n = 0;
		for (VaporPart p : parts) if (p.geometry != null && !p.geometry.isEmpty()) n += p.geometry.totalArea();
		return n;
	}
}
