package com.yourname.radaraddon.compat.taov;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * TAOV {@code ai_helm} visitor for {@link TaovHelmBridge} (AIBlockNetwork.forEachObject): writes thrust and pivot to every helm of the hull
 * and counts the ones written. Top-level class (tick path, no lambdas).
 */
final class TaovHelmWrite implements Consumer<Object> {
	private final Method setThrust, setPivot;
	private final double thrust, pivot;
	int written;

	TaovHelmWrite(Method setThrust, Method setPivot, double thrust, double pivot) {
		this.setThrust = setThrust;
		this.setPivot = setPivot;
		this.thrust = thrust;
		this.pivot = pivot;
	}

	@Override
	public void accept(Object helm) {
		try {
			setThrust.invoke(helm, thrust);
			setPivot.invoke(helm, pivot);
			written++;
		} catch (Throwable ignored) {
		}
	}
}
