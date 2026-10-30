package com.yourname.radaraddon.campaign;

import java.util.Comparator;

/** GV-5: campaign units by contact id (stable platoon split and ranks). Top-level class, no lambda (tick path). */
public final class CampaignGroundOrder implements Comparator<CampaignUnit> {
	public static final CampaignGroundOrder INSTANCE = new CampaignGroundOrder();

	private CampaignGroundOrder() {
	}

	@Override
	public int compare(CampaignUnit a, CampaignUnit b) {
		return Long.compare(a.contact, b.contact);
	}
}
