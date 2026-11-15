package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.camp.GroundVirtualMarch;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;

import java.util.ArrayList;
import java.util.List;

/**
 * GV-5 runtime of one platoon of a node's T-72 group (CampaignGroundTanks; not saved — rebuilt from the node's units, sorted by contact,
 * every second). Holds the GV-2 formation and GV-4 share while real, and the coarse march while virtual. Top-level data class.
 */
public final class CampaignGroundPlatoon {
	public final long key;
	public final int node;
	/** Members in rank order (rank 0 = leader). */
	public final List<CampaignGroundTank> members = new ArrayList<>();
	/** The platoon wants to be real (a materialisation was decided and not yet undone). */
	public boolean real;
	/** GV-2 formation over the members' pilots (null when alone / not all attached) and the GV-4 platoon share. */
	public GroundPlatoon formation;
	public String formationSig = "";
	/** Follower positions handed to {@code GroundPlatoon.update} (sized with the formation). */
	public double[] fx = new double[0], fz = new double[0];
	public final GroundPlatoonNet net = new GroundPlatoonNet();
	public final GroundVirtualMarch march = new GroundVirtualMarch();
	public long farSince = -1, retryAt, lastHit = -100000;
	/** GV-11: an OP materialised this platoon (/radar_ai ground spawn): not sent back to virtual before this campaign clock (runtime only). */
	public long holdUntil = -1;
	public int fails;
	public int zone;
	/** PL-016 S5: a defenders' platoon's last goal reason (logged when it changes). */
	public String siegeWhy = "";
	/** CZ-G: a stronghold's counterattack platoon (it marches on its site zone's road net; its goal is CampaignContestGround's). */
	public boolean contest;
	/** GV-21 shared vision: soldier sightings that cued this platoon, and its own sightings passed to the soldiers (diagnostics). */
	public int cued, shared;
	public double homeX, homeZ;
	/** Live march goal (node under attack) or NaN = patrol round home. */
	public double goalX = Double.NaN, goalZ = Double.NaN;
	public final GroundObs[] obs = new GroundObs[16];
	public int nObs;
	public String why = "";

	public CampaignGroundPlatoon(long key, int node) {
		this.key = key;
		this.node = node;
		for (int i = 0; i < obs.length; i++) obs[i] = new GroundObs();
	}
}
