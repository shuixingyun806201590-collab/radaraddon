package com.yourname.radaraddon.compat.taov;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;

import java.lang.reflect.Method;

/**
 * Does the hull carry TAOV's own buoyancy (SH-4)? A {@code FloaterAttachment} with floaters, or an {@code AIManagerForceInducer}
 * (ai_manager), both of which write VS's buoyantFactor every physics step; then the ship AI core leaves the factor to them (no double
 * control). Reflection only: no hard reference to TAOV, false when TAOV is absent. Server thread. Top-level class.
 */
public final class TaovBuoyancyProbe {
	private static volatile Class<?> floater, manager;
	private static volatile Method floaterCount;
	private static volatile boolean resolved, present;

	private TaovBuoyancyProbe() {
	}

	public static boolean taovBuoyant(Object ship) {
		if (!ensure()) return false;
		Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
		if (loaded == null) return false;
		try {
			Method get = loaded.getClass().getMethod("getAttachment", Class.class);
			Object f = floater == null ? null : get.invoke(loaded, floater);
			if (f != null && floaterCount != null) {
				Object n = floaterCount.invoke(f);
				if (n instanceof Number c && c.intValue() > 0) return true;
			}
			return manager != null && get.invoke(loaded, manager) != null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static boolean ensure() {
		if (resolved) return present;
		resolved = true;
		try {
			floater = Class.forName("com.verr1.taov.foundation.vs.attachments.FloaterAttachment");
			floaterCount = floater.getMethod("getFloaterCount");
		} catch (Throwable t) {
			floater = null;
		}
		try {
			manager = Class.forName("com.verr1.taov.foundation.vs.attachments.AIManagerForceInducer");
		} catch (Throwable t) {
			manager = null;
		}
		present = floater != null || manager != null;
		return present;
	}
}
