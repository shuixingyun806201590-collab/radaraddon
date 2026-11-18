package com.yourname.radaraddon.dhground;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** PL-024 B: one player that asks the server for rough ground: what is ready to be sent to it, what is still being worked out for it, and its allowance. */
public final class DhGroundAsker {
	public final DhGroundBudget budget = new DhGroundBudget();
	/** Filled by the threads that work tiles out, emptied by the server's tick. */
	public final ConcurrentLinkedQueue<DhGroundTile> ready = new ConcurrentLinkedQueue<>();
	public final AtomicInteger waiting = new AtomicInteger();
	/** The world (its name, hashed) the tiles in `ready` are of; another world, and they are dropped. */
	public volatile int world;
}
