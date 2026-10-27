package com.yourname.radaraddon.compat.taov;

/**
 * Who holds a TAOV aircraft's stick through {@link TaovAirFlightBridge} (S0, TK-006). One owner per hull at a time
 * ({@link TaovPilotAuthority}); a release by anyone else is refused, so a later holder's flight is never undone.
 * {@code expires}: the lease ends by itself when the owner stops steering for {@link TaovPilotAuthority#LEASE_TICKS} (TAOV gets the
 * hull back as it was before the takeover). The old fighter / BVR brains do not expire: they let go when the brain block goes
 * (FighterAirPilot.onRemoved), so the pre-10-25 AI flies exactly as before while it lives. Top-level enum.
 */
public enum TaovPilotOwner {
	/** FighterAirPilot / BvrAirPilot (graph, ACM, BVR, bomber paths): the AI the user calls "basically working". */
	LEGACY("旧AI脑", false),
	/** Campaign hulls: CampaignBodies, CampaignHeliSteer, CampaignWreck. */
	CAMPAIGN("战役", true),
	/** AcePilot pursuit between figures. */
	ACE("王牌", true),
	/** BomberRaidOps bombing run. */
	BOMBER_RAID("轰炸突袭", true),
	/** Reserved for the new movement / attack logic (user 10-25 "崭新的制作并编辑ai移动攻击逻辑"): steer through this owner only. */
	PROGRAM("新移动攻击逻辑", true),
	/** SH-1 ship AI (ShipDriver) on a warship's ai_helm through TaovHelmBridge: its expiry gives the helm back to the naval navigator. */
	SHIP("舰船AI", true);

	public final String label;
	public final boolean expires;

	TaovPilotOwner(String label, boolean expires) {
		this.label = label;
		this.expires = expires;
	}
}
