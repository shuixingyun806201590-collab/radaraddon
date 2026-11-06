package com.yourname.radaraddon.ai;

import java.lang.reflect.Method;

/**
 * No-arg reflective call that tries a Minecraft method's development name and then its SRG name (PERF-PHYS 11-06).
 * Forge 1.20.1 runs Minecraft under SRG names: a bare {@code getMethod("getLevel")} on a block entity finds nothing in the
 * shipped jar (reobf does not touch strings), so the caller silently got null. Pure Java, no Minecraft types (offline test).
 */
public final class SrgInvoke {
	private SrgInvoke() {}

	/** First of {@code names} that resolves to a public no-arg method on target and returns non-null; null when none does. */
	public static Object first(Object target, String... names) {
		if (target == null || names == null) return null;
		for (String name : names) {
			if (name == null) continue;
			try {
				Method m = target.getClass().getMethod(name);
				Object v = m.invoke(target);
				if (v != null) return v;
			} catch (ReflectiveOperationException | RuntimeException ignored) {
				// next name
			}
		}
		return null;
	}
}
