package com.yourname.radaraddon.ai.acm;

import java.util.List;

/** One tick of fair inputs for {@link AcmBrain}. Immutable top-level class. */
public final class AcmBrainInput {
	public final AcmSelf self;
	public final List<AcmContact> contacts;
	public final AcmThreatView threat;
	public final boolean dragDefeats;
	/** AcmKinds of the most urgent threat when seen; NONE when only the RWR warned. */
	public final int threatKind;
	public final boolean spiked;
	public final AcmRwr rwr;
	public final AcmLoadout loadout;
	/** Ship id my own radar currently holds locked (0 = none). */
	public final long lockedTarget;
	public final AcmWez wez;
	public final AcmMissileSpec[] specs;

	public AcmBrainInput(AcmSelf self, List<AcmContact> contacts, AcmThreatView threat, boolean dragDefeats,
			int threatKind, boolean spiked, AcmRwr rwr, AcmLoadout loadout, long lockedTarget, AcmWez wez,
			AcmMissileSpec[] specs) {
		this.self = self;
		this.contacts = contacts == null ? List.of() : contacts;
		this.threat = threat == null ? AcmThreatView.NONE : threat;
		this.dragDefeats = dragDefeats;
		this.threatKind = threatKind;
		this.spiked = spiked;
		this.rwr = rwr == null ? AcmRwr.NONE : rwr;
		this.loadout = loadout == null ? AcmLoadout.EMPTY : loadout;
		this.lockedTarget = lockedTarget;
		this.wez = wez == null ? AcmWez.fallback() : wez;
		this.specs = specs;
	}
}
