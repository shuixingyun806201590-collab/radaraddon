package com.yourname.radaraddon.compat.create;

import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;

import java.util.ArrayDeque;

/**
 * Create {@code propagateNewSource} 环路防护。织进 Create 的 mixin 只能反射调用本类。
 * <p>
 * Create 会在邻居转速更高时<strong>再次进入同一块</strong>（栈顶==当前）。那是合法传播，
 * 不能当环取消，否则整服齿轮/轴都不再互传。真正的 Clockwork 自环是 A→B→C→A
 * （当前块已在栈中、但不是栈顶）。
 */
public final class KineticPropagatorGuard {

	private static final int MAX_DEPTH = 768;

	private static final ThreadLocal<ArrayDeque<Object>> WALK = ThreadLocal.withInitial(ArrayDeque::new);
	private static final ThreadLocal<ArrayDeque<Boolean>> PUSHED = ThreadLocal.withInitial(ArrayDeque::new);

	private KineticPropagatorGuard() {}

	public static boolean skipDuringCapture() {
		return ShipYardCaptureGuard.isActive();
	}

	/** @return false 时 mixin 应取消本次 {@code propagateNewSource} */
	public static boolean enterNewSource(Object be) {
		if (ShipYardCaptureGuard.isActive() || be == null) {
			PUSHED.get().addLast(Boolean.FALSE);
			return false;
		}
		ArrayDeque<Object> walk = WALK.get();
		if (walk.size() >= MAX_DEPTH) {
			PUSHED.get().addLast(Boolean.FALSE);
			return false;
		}
		if (identityContains(walk, be) && walk.peekLast() != be) {
			PUSHED.get().addLast(Boolean.FALSE);
			return false;
		}
		walk.addLast(be);
		PUSHED.get().addLast(Boolean.TRUE);
		return true;
	}

	public static void exitNewSource(Object be) {
		ArrayDeque<Boolean> flags = PUSHED.get();
		boolean did = !flags.isEmpty() && Boolean.TRUE.equals(flags.pollLast());
		if (did) {
			ArrayDeque<Object> walk = WALK.get();
			if (!walk.isEmpty() && walk.peekLast() == be) {
				walk.removeLast();
			}
		}
		if (WALK.get().isEmpty()) {
			WALK.remove();
		}
		if (flags.isEmpty()) {
			PUSHED.remove();
		}
	}

	/** 传播抛异常时栈可能残留；每 tick 末清掉，避免整服传动被钉死。 */
	public static void endTick() {
		WALK.remove();
		PUSHED.remove();
	}

	private static boolean identityContains(ArrayDeque<Object> walk, Object be) {
		for (Object o : walk) {
			if (o == be) {
				return true;
			}
		}
		return false;
	}
}
