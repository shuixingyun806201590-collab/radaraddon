package com.yourname.radaraddon.compat.taov;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * TAOV {@code ai_helm} visitor for {@link TaovHelmBridge}: the first helm's ship-local front ({@code frontLocal}, its block facing: TAOV
 * drives the hull along it) and pivot axis (up = front x left, OnShipBlockEntity.upLocal), and its smoothed thrust / pivot
 * ({@code actualDrive} / {@code actualPivot}). Null fields when a getter is missing. Top-level class (tick path, no lambdas).
 */
final class TaovHelmProbe implements Consumer<Object> {
	private final Method frontLocal, leftLocal, actualDrive, actualPivot, vx, vy, vz;
	double[] front, up;
	double drive = Double.NaN, pivot = Double.NaN;

	TaovHelmProbe(Method frontLocal, Method leftLocal, Method actualDrive, Method actualPivot, Method vx, Method vy, Method vz) {
		this.frontLocal = frontLocal;
		this.leftLocal = leftLocal;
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
			double[] f = vec(frontLocal.invoke(helm));
			double[] l = leftLocal == null ? null : vec(leftLocal.invoke(helm));
			front = f;
			if (f != null && l != null) up = new double[]{f[1] * l[2] - f[2] * l[1], f[2] * l[0] - f[0] * l[2], f[0] * l[1] - f[1] * l[0]};
			if (actualDrive != null) drive = ((Number) actualDrive.invoke(helm)).doubleValue();
			if (actualPivot != null) pivot = ((Number) actualPivot.invoke(helm)).doubleValue();
		} catch (Throwable ignored) {
		}
	}

	private double[] vec(Object v) throws Exception {
		return v == null ? null : new double[]{((Number) vx.invoke(v)).doubleValue(), ((Number) vy.invoke(v)).doubleValue(), ((Number) vz.invoke(v)).doubleValue()};
	}
}
