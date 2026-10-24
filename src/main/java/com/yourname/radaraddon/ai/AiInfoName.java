package com.yourname.radaraddon.ai;

import com.verr1.taov.util.TaovAISpawningUtils;

/**
 * The blueprint name TAOV's AI network carries on a hull right now (AI_INFO, rewritten on every spawn). Names keyed by ship id
 * (DsPolicyStore host / schematic, saved with the world) outlive the hull's blueprint: TAOV pools hulls and puts another blueprint
 * on the same id (user 10-25 log: noxes on old FV-80 hulls 315 / 344 / 156 were flown as the ace and given its flaps). Top-level class.
 */
public final class AiInfoName {
	private AiInfoName() {}

	/** "" when the hull has no TAOV AI network (or TAOV is absent). */
	public static String of(Object ship) {
		try {
			if (!(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs)) return "";
			var network = vs.getAttachment(com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.class);
			if (network == null) return "";
			var info = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
			return info == null || info.name == null ? "" : info.name;
		} catch (Throwable t) {
			return "";
		}
	}
}
