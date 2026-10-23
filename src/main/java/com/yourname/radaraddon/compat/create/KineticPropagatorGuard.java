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

	private KineticPropagatorGuard() {}

	public static boolean skipDuringCapture() {
		return ShipYardCaptureGuard.isActive();
	}

	/**
	 * @return false 时 mixin 应取消本次 {@code propagateNewSource}。
	 * 取消的那次只在 HEAD 返回，RETURN 注入不会跑、{@link #exitNewSource} 不会来，所以取消时栈里什么都不记。
	 * 上一版取消时也压一个"没压"标记：这个标记永远没人弹，之后同一 tick 里每次退出都错位一格，
	 * 已退出的块留在栈里，Create 合法的"同一块再进"被当成环拦掉，那段传动停在旧转速（用户 10-23 复查）。
	 */
	public static boolean enterNewSource(Object be) {
		if (ShipYardCaptureGuard.isActive() || be == null) {
			return false;
		}
		ArrayDeque<Object> walk = WALK.get();
		if (walk.size() >= MAX_DEPTH) {
			return false;
		}
		if (identityContains(walk, be) && walk.peekLast() != be) {
			return false;
		}
		walk.addLast(be);
		return true;
	}

	/** RETURN of a {@code propagateNewSource} that {@link #enterNewSource} let through: it is the top of the walk. */
	public static void exitNewSource(Object be) {
		ArrayDeque<Object> walk = WALK.get();
		if (!walk.isEmpty() && walk.peekLast() == be) {
			walk.removeLast();
		}
		if (walk.isEmpty()) {
			WALK.remove();
		}
	}

	/** 传播抛异常时栈可能残留；每 tick 末清掉，避免整服传动被钉死。 */
	public static void endTick() {
		WALK.remove();
	}

	/** Test hook: entries still on this thread's walk. */
	static int depth() {
		return WALK.get().size();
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
