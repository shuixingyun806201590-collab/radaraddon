package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.campaign.CampaignGepardGun;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The campaign's warships' targets (SH-1, unchanged by SH-3): CampaignAiPilots.legalShip / legalPlayer (non-exempt players and their
 * vehicles within the stronghold's reach), the campaign's own hulls protected in the line of fire, always free to fire. Top-level class.
 */
public final class ShipCampaignPolicy implements ShipTargetPolicy {
	public static final ShipCampaignPolicy INSTANCE = new ShipCampaignPolicy();

	private ShipCampaignPolicy() {
	}

	@Override
	public boolean legalShip(ServerLevel l, long sid, long target) {
		return CampaignAiPilots.legalShip(l, sid, target);
	}

	@Override
	public boolean legalPlayer(ServerLevel l, long sid, ServerPlayer p) {
		return CampaignAiPilots.legalPlayer(l, sid, p);
	}

	@Override
	public boolean friendInLine(ServerLevel l, long sid, Vec3 muzzle, Vec3 aim, long target) {
		return CampaignGepardGun.friendlyInLine(l, muzzle, aim, target);
	}

	@Override
	public boolean mayFire(ServerLevel l, long sid) {
		return true;
	}
}
