package com.yourname.radaraddon.vs2;

/**
 * VSPEED-2: one column's ground to be worked out, and the tick by which its ship is there. The workers take the one that
 * is due first, then the one asked for first: a column a ship reaches in half a second is not kept waiting behind one that
 * another ship reaches in four (twelve ships starting together had a thousand columns waiting, and ran into the ones not
 * worked out yet).
 */
public final class VsAheadJob implements Runnable, Comparable<VsAheadJob> {
	private final long due, order;
	private final Runnable work;

	public VsAheadJob(long due, long order, Runnable work) {
		this.due = due;
		this.order = order;
		this.work = work;
	}

	@Override
	public void run() {
		work.run();
	}

	@Override
	public int compareTo(VsAheadJob o) {
		return due != o.due ? Long.compare(due, o.due) : Long.compare(order, o.order);
	}
}
