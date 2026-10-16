package com.yourname.radaraddon.deadlystrike.v2;

/** The only way a ship turns a granted request into motion or a shot. */
public interface DsUnitAdapter {
	DsExecutionReceipt apply(DsActionProposal proposal, DsSituationSnapshot snap);
}
