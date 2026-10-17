package com.yourname.radaraddon.vs2;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Krunch 体素地址生命周期。{@code close/deleteChunk} 与线程池
 * {@code copyVoxel16ChunkUnsafe} 并发时，原生 memcpy 会读已释放页。
 * <p>
 * 只认<strong>当前仍被 Java 块认领</strong>的地址。关闭窗口内拒绝拷贝/烘焙，
 * {@code close} 返回后立刻放行，让分配器复用同一地址。不再用 60 秒全局废址表
 * （会把新船烘焙跳过，并让 {@code skip-copy} 每拍 {@code createEmptyVoxelChunk16Native}）。
 */
public final class KrunchVoxelLifetime {

	private static final long WAIT_NS = 1_000_000_000L;
	private static final ConcurrentHashMap<Long, Boolean> CLAIMED = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Boolean> CLOSING = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, AtomicInteger> IN_FLIGHT = new ConcurrentHashMap<>();

	private KrunchVoxelLifetime() {
	}

	/** 构造完成：这块 Java 对象拥有该原生页。地址 0 是空壳，不认领。 */
	public static void claim(long addr) {
		if (addr == 0L) {
			return;
		}
		CLAIMED.put(addr, Boolean.TRUE);
	}

	public static boolean beginUse(long addr) {
		if (addr == 0L || CLOSING.containsKey(addr) || !CLAIMED.containsKey(addr)) {
			return false;
		}
		flight(addr).incrementAndGet();
		if (CLOSING.containsKey(addr) || !CLAIMED.containsKey(addr)) {
			endUse(addr);
			return false;
		}
		return true;
	}

	public static void endUse(long addr) {
		if (addr == 0L) {
			return;
		}
		AtomicInteger n = IN_FLIGHT.get(addr);
		if (n == null) {
			return;
		}
		if (n.decrementAndGet() <= 0) {
			IN_FLIGHT.remove(addr, n);
		}
	}

	public static boolean isClosed(long addr) {
		return addr == 0L || CLOSING.containsKey(addr) || !CLAIMED.containsKey(addr);
	}

	public static int inFlight(long addr) {
		AtomicInteger n = IN_FLIGHT.get(addr);
		return n == null ? 0 : Math.max(0, n.get());
	}

	public static int inFlight() {
		int sum = 0;
		for (AtomicInteger n : IN_FLIGHT.values()) {
			sum += Math.max(0, n.get());
		}
		return sum;
	}

	/**
	 * 摘掉认领并等到该地址在飞拷贝/烘焙结束（最多 1s），再让原 {@code deleteChunk} 跑。
	 * 调用方必须在 {@code close} 返回后再 {@link #released(long)}。
	 */
	public static int markClosingAndWait(long addr) {
		if (addr == 0L) {
			return 0;
		}
		CLOSING.put(addr, Boolean.TRUE);
		CLAIMED.remove(addr);
		int seen = inFlight(addr);
		long deadline = System.nanoTime() + WAIT_NS;
		while (inFlight(addr) > 0 && System.nanoTime() < deadline) {
			Thread.onSpinWait();
		}
		return seen;
	}

	/** {@code deleteChunk} 之后调用，允许分配器把同一地址给新块。 */
	public static void released(long addr) {
		if (addr == 0L) {
			return;
		}
		CLOSING.remove(addr);
	}

	private static AtomicInteger flight(long addr) {
		return IN_FLIGHT.computeIfAbsent(addr, ignored -> new AtomicInteger());
	}
}
