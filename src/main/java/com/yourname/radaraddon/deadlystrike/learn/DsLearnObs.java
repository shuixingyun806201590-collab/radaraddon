package com.yourname.radaraddon.deadlystrike.learn;

/** Actor observation shared by the gun gate and the training bridge. Schema 1. */
public final class DsLearnObs {

	public static final int SCHEMA = 1;

	public final boolean lost;
	public final boolean threatened;
	public final boolean closing;
	public final boolean aligned;
	public final boolean ammo;
	public final double range;
	public final double lead;

	public DsLearnObs(boolean lost, boolean threatened, boolean closing, boolean aligned, boolean ammo,
			double range, double lead) {
		this.lost = lost;
		this.threatened = threatened;
		this.closing = closing;
		this.aligned = aligned;
		this.ammo = ammo;
		this.range = range;
		this.lead = lead;
	}

	public boolean gun() {
		return DsLearnMask.gun(aligned, ammo, range);
	}

	/** Actor export. Hidden truth is not included. */
	public String actor() {
		return "schema=" + SCHEMA
				+ " lost=" + bit(lost)
				+ " threatened=" + bit(threatened)
				+ " closing=" + bit(closing)
				+ " aligned=" + bit(aligned)
				+ " ammo=" + bit(ammo)
				+ " mask=" + bit(gun())
				+ " range=" + DsLearnRange.encode(range)
				+ " lead=" + lead;
	}

	private static int bit(boolean value) {
		return value ? 1 : 0;
	}
}
