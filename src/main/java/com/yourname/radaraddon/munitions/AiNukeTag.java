package com.yourname.radaraddon.munitions;

import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Marks on a nuclear bomb the ground-attack AI dropped (GA-7, ai/tac/GaWeapons.nuke). User 10-25 "只算爆炸，不记到玩家头上": such a bomb
 * blasts as any other (Nuke_dynamite_explodeProcedure) but is not announced, credits no player (TaovNukeStrike would take the nearest one
 * as the bomber) and settles no TAOV battle / island and sinks no AI ships; only one aimed at a campaign node ({@link #NODE},
 * GaDriver.nukeAt) strikes the campaign (CampaignNuke). No TAOV types here, so the blast procedure can ask without loading them.
 * Top-level class.
 */
public final class AiNukeTag {
	public static final String AI = "radaraddon_ai_nuke", NODE = "radaraddon_ai_nuke_node";

	private AiNukeTag() {
	}

	public static boolean ai(@Nullable Entity bomb) {
		return bomb != null && bomb.getPersistentData().getBoolean(AI);
	}

	public static boolean node(@Nullable Entity bomb) {
		return ai(bomb) && bomb.getPersistentData().getBoolean(NODE);
	}
}
