package com.yourname.radaraddon.compat.taov;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * TAOV AI block visitor for {@link TaovHelmBridge}: with a setter, switches {@code shouldAITick} to {@code value} on every block of the type;
 * with a getter, records whether any of them ticks ({@link #seen} / {@link #ticking}). Top-level class (tick path, no lambdas).
 */
final class TaovTickSwitch implements Consumer<Object> {
	private final Method method;
	private final Boolean value;
	boolean seen, ticking;

	/** value null = read with the getter {@code method}; else write it with the setter. */
	TaovTickSwitch(Method method, Boolean value) {
		this.method = method;
		this.value = value;
	}

	@Override
	public void accept(Object be) {
		try {
			if (value != null) {
				method.invoke(be, value);
			} else {
				seen = true;
				ticking |= Boolean.TRUE.equals(method.invoke(be));
			}
		} catch (Throwable ignored) {
		}
	}
}
