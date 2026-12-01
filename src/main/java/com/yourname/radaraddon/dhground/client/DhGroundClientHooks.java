package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTilesPacket;

/** PL-024 B: where packets of the rough-ground channel reach client code (by name, see SafeClientDispatch). */
public final class DhGroundClientHooks {
	private DhGroundClientHooks() {
	}

	public static void tiles(DhGroundTilesPacket m) {
		DhGroundClient.tiles(m);
	}

	/** FM2-1b: true columns, for the mesh to lay in (DhGroundTruthClient). */
	public static void truth(com.yourname.radaraddon.dhground.DhGroundTruthPacket m) {
		DhGroundTruthClient.received(m);
	}
    public static void radius(com.yourname.radaraddon.dhground.DhGroundRadiusPacket m) {
        DhGroundFlightRadius.received(m);
    }
}
