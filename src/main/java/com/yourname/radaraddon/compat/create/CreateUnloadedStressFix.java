package com.yourname.radaraddon.compat.create;

import com.simibubi.create.content.kinetics.KineticNetwork;

import java.lang.reflect.Method;

/**
 * Create {@link KineticNetwork} 把整网 SU 先记进 {@code unloadedStress}，
 * 成员 {@code addSilently} 时再扣回去。船上还会按存档 Id 把不相连的机器并成一张网。
 */
public final class CreateUnloadedStressFix {

	private CreateUnloadedStressFix() {}

	public static void periodic(KineticNetwork network, long gameTime) {
		if (network == null) {
			return;
		}
		try {
			Class<?> c = network.getClass();
			Method m;
			try {
				m = c.getMethod("radaraddon$scrubUnloadedVoid", long.class);
			} catch (NoSuchMethodException e) {
				m = c.getDeclaredMethod("radaraddon$scrubUnloadedVoid", long.class);
				m.setAccessible(true);
			}
			m.invoke(network, gameTime);
		} catch (Throwable ignored) {
		}
	}
}
