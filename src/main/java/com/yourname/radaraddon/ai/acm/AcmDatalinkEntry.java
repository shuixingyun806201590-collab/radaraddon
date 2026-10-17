package com.yourname.radaraddon.ai.acm;

import java.util.List;

/** What one aircraft last shared on its team datalink. Top-level (crosses the tick path). */
public final class AcmDatalinkEntry {
	public final long publisher;
	public final long tick;
	public final List<AcmContact> contacts;

	public AcmDatalinkEntry(long publisher, long tick, List<AcmContact> contacts) {
		this.publisher = publisher;
		this.tick = tick;
		this.contacts = contacts == null ? List.of() : List.copyOf(contacts);
	}
}
