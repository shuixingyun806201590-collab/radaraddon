package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.campaign.CampaignTerrain;
import net.minecraft.server.level.ServerLevel;

import java.util.function.IntBinaryOperator;

/** The live generator surface of the world AirHeightAhead is answering for (set only for the duration of one answer). Top-level class. */
final class AirHeightLive implements IntBinaryOperator {
	ServerLevel level;

	int at(ServerLevel l, int x, int z) {
		return CampaignTerrain.surfaceGen(l, x, z);
	}

	@Override
	public int applyAsInt(int x, int z) {
		return CampaignTerrain.surfaceGen(level, x, z);
	}
}
