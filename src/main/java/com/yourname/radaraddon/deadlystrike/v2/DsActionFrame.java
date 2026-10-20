package com.yourname.radaraddon.deadlystrike.v2;

import java.util.List;

public final class DsActionFrame {
	public final List<DsActionProposal> granted;
	public final List<DsActionProposal> denied;

	public DsActionFrame(List<DsActionProposal> granted, List<DsActionProposal> denied) {
		this.granted = List.copyOf(granted);
		this.denied = List.copyOf(denied);
	}

	public boolean grants(String instanceId, DsActionKind kind) {
		for (DsActionProposal p : granted) {
			if (p.instanceId.equals(instanceId) && p.kind == kind) {
				return true;
			}
		}
		return false;
	}
}
