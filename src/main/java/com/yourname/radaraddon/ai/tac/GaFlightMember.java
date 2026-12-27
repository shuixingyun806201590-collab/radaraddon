package com.yourname.radaraddon.ai.tac;

/**
 * One ground-attack aircraft as GaFlightBook sees it on an update (GF-1): ship id, GaFlight family (0 = never in a formation), the zone it
 * fights for (a campaign stronghold, or the free world: only the same zone teams up), where it is, and whether it may join or form a
 * flight now (not in the middle of a pass, GaFlight.busy). Top-level data class.
 */
public final class GaFlightMember {
	public final long id;
	public final int family;
	public final String zone;
	public final TacV pos;
	public final boolean free;
	/** Only known friendlies may form a mixed strike pair. Empty preserves the original family-only rule. */
	public final String strikeTeam;

	public GaFlightMember(long id, int family, String zone, TacV pos, boolean free) {
		this(id, family, zone, pos, free, "");
	}

	public GaFlightMember(long id, int family, String zone, TacV pos, boolean free, String strikeTeam) {
		this.id = id;
		this.family = family;
		this.zone = zone == null ? "" : zone;
		this.pos = pos;
		this.free = free;
		this.strikeTeam = strikeTeam == null ? "" : strikeTeam;
	}
}
