package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.campaign.CampaignBodies;
import net.minecraft.server.level.ServerLevel;

/**
 * Which weapons an AI vehicle fires (user 10-25: "分层升级 不影响之前的ai载具"; baseline chosen = before 10-18).
 * <ul>
 * <li>virtual (true): every non-campaign AI (noxes, /cai spawn, player-built AI ships). The AI keeps its own round counts
 * and spawns its missiles / gun rounds / decoys itself, as before Codex 8eb16ce7 / ce02f963 (10-18); its racks are
 * decoration.</li>
 * <li>physical (false): campaign units ({@link CampaignBodies#member}), built on the real mounts since 10-19.
 * ACM (/radar_acm) never asks this: FighterAirPilot keeps its guns physical while ACM flies.</li>
 * </ul>
 * Top-level class.
 */
public final class AiWeaponMode {
	private AiWeaponMode() {
	}

	public static boolean legacyVirtual(ServerLevel level, long shipId) {
		return level == null || shipId <= 0L || !CampaignBodies.member(level, shipId);
	}
}
