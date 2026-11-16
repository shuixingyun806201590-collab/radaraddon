package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircCarry;
import com.yourname.radaraddon.airc.AircTopology;

/** AIRC-3: what the background thread hands back for a hull: its pools, and how they lie over the pools it had before (null: none). */
public final class AircCut {
	public final AircTopology topology;
	public final AircTopology before;
	public final AircCarry carry;

	public AircCut(AircTopology topology, AircTopology before, AircCarry carry) {
		this.topology = topology;
		this.before = before;
		this.carry = carry;
	}
}
