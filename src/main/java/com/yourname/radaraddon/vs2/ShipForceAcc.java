package com.yourname.radaraddon.vs2;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 施力账本累加器。必须独立顶层类，禁止 {@code ShipForceLedger$Acc}。
 */
public final class ShipForceAcc {
	final AtomicInteger forceHits = new AtomicInteger();
	final AtomicInteger torqueHits = new AtomicInteger();
	final AtomicLong magSumBits = new AtomicLong();
	final AtomicLong javaNs = new AtomicLong();
}
