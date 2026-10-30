package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.campaign.CampaignTerrain;
import net.minecraft.server.level.ServerLevel;

/** ShipDepthGen of one world: the live generator on the server thread, ShipDepthWorker for probes ahead. Top-level class. */
final class ShipDepthLevelGen implements ShipDepthGen {
	final ServerLevel level;
	final int capture;
	private boolean off;

	ShipDepthLevelGen(ServerLevel level, int capture) {
		this.level = level;
		this.capture = capture;
	}

	@Override
	public double probe(int x, int z) {
		return CampaignTerrain.seaFloorGen(level, x, z);
	}

	@Override
	public boolean offer(int x, int z) {
		return !off && ShipDepthWorker.offer(capture, x, z);
	}

	@Override
	public void charge() {
		CampaignTerrain.chargeProbe(level);
	}

	@Override
	public void mismatch(int x, int z, double worker, double sync) {
		off = true;
		ShipDepth.mismatch(x, z, worker, sync);
	}
}
