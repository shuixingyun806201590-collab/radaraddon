package com.yourname.radaraddon.deadlystrike.v2;

/** World boundary. The runtime calls this only for a granted proposal. */
public interface DsActionActuator {
	DsExecutionReceipt execute(DsActionProposal proposal, DsSituationSnapshot snap);
}
