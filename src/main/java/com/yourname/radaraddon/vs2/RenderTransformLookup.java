package com.yourname.radaraddon.vs2;

import java.lang.reflect.Method;

/** {@code getRenderTransform()} per ship class (null when the class has none). Top-level. */
public final class RenderTransformLookup extends ClassValue<Method> {
	@Override
	protected Method computeValue(Class<?> type) {
		try {
			Method m = type.getMethod("getRenderTransform");
			m.setAccessible(true);
			return m;
		} catch (Throwable e) {
			return null;
		}
	}
}
