package com.yourname.radaraddon.compat.taov;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * TAOV {@code ai_helm} visitor for {@link TaovHelmBridge}: the first helm's ship-local front ({@code frontLocal}, its block facing: TAOV
 * drives the hull along it; the pivot always turns about the ship's +Y, AIHelmForceInducer) and its smoothed thrust / pivot
 * ({@code actualDrive} / {@code actualPivot}). Null / NaN when a getter is missing. Top-level class (tick path, no lambdas).
 */
final class TaovHelmProbe implements Consumer<Object> {
	private final Method frontLocal, actualDrive, actualPivot, vx, vy, vz;
	double[] front;
	double drive = Double.NaN, pivot = Double.NaN;

	TaovHelmProbe(Method frontLocal, Method actualDrive, Method actualPivot, Method vx, Method vy, Method vz) {
		this.frontLocal = frontLocal;
		this.actualDrive = actualDrive;
		this.actualPivot = actualPivot;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
	}

	@Override
	public void accept(Object helm) {
		if (front != null) return;
		try {
			front = vec(frontLocal.invoke(helm));
			if (actualDrive != null) drive = ((Number) actualDrive.invoke(helm)).doubleValue();
			if (actualPivot != null) pivot = ((Number) actualPivot.invoke(helm)).doubleValue();
		} catch (Throwable ignored) {
		}
	}

	private double[] vec(Object v) throws Exception {
		return v == null ? null : new double[]{((Number) vx.invoke(v)).doubleValue(), ((Number) vy.invoke(v)).doubleValue(), ((Number) vz.invoke(v)).doubleValue()};
	}
}
