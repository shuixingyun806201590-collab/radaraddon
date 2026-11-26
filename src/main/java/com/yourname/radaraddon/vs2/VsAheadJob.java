package com.yourname.radaraddon.vs2;

/**
 * VSPEED-2: one column's ground to be worked out, and the tick by which its ship is there. The workers take the one that
 * is due first, then the one asked for first: a column a ship reaches in half a second is not kept waiting behind one that
 * another ship reaches in four (twelve ships starting together had a thousand columns waiting, and ran into the ones not
 * worked out yet).
 */
public final class VsAheadJob implements Runnable, Comparable<VsAheadJob> {
	private long due;
	private final long order;
	private java.util.concurrent.ThreadPoolExecutor owner;
	private final Runnable work;
	private long submittedNs;
	volatile long queueNs;

	public VsAheadJob(long due, long order, Runnable work) {
		this.due = due;
		this.order = order;
		this.work = work;
	}

	/** Bind before submission. Only the server thread changes a queued job's deadline. */
	void submit(java.util.concurrent.ThreadPoolExecutor pool) {
		owner=pool;
		submittedNs=System.nanoTime();
		pool.execute(this);
	}
	boolean shouldPromote(long earlier) {
		return earlier<due && due-earlier>=4 && owner!=null && !owner.isShutdown();
	}
	boolean promote(long earlier) {
		if (!shouldPromote(earlier)) return false;
		// Never mutate a key still in the heap, or a running job.
		if (!owner.getQueue().remove(this)) return false;
		due=earlier;
		owner.getQueue().offer(this);
		return true;
	}
	boolean cancelQueued() {
		return owner!=null && owner.getQueue().remove(this);
	}
	@Override
	public void run() {
		queueNs=Math.max(0L,System.nanoTime()-submittedNs);
		work.run();
	}

	@Override
	public int compareTo(VsAheadJob o) {
		return due != o.due ? Long.compare(due, o.due) : Long.compare(order, o.order);
	}
}
