package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundTacUnit;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * GV-5 runtime of one campaign T-72 under {@link CampaignGroundTanks} (not saved: the campaign unit carries the identity, the hull id,
 * {@code gvTel} and {@code gvBuild}; this is rebuilt from them after a reload). Top-level data class.
 */
public final class CampaignGroundTank {
	public final UUID unit;
	public final long contact;
	/** Hull this runtime drives (0 = virtual / not attached yet). */
	public long shipId;
    boolean stalker;
	/** Build in flight (GV-3 GroundTankSpawner) and when it was asked for (campaign clock). */
	public GroundTankBuild build;
	public long buildAt;
	/** GV-4 unit (null while virtual or before the hull's driver state exists). */
	public GroundTacUnit tac;
	ArmorApproach approach = new ArmorApproach();
	/** GV-2 pilot / reservation slot (−1 = none). */
	public int pilotId = -1;
	/** Platoon key (node·16 + index) and rank in it (0 = leader). */
	public long platoon;
	public int rank;
	/** Reload: when the unit was first seen LIVE without a runtime (campaign clock; −1 = attached or never). */
	public long attachSince = -1;
	/** Last world position / box of the hull (main thread). */
	public double x, y, z;
	public AABB box;
	/** Broken track (TR-4 hook) or a saved hold: fights where it stands. */
	public boolean immobile;
	/** Director time spent in this tank's tick: total ns, ticks, worst ns. */
	public long nanos, ticks, worst;
	public String why = "";
	/** PL-016 S5: the origin a defender's spot search starts from on its next try (CampaignGroundTanks.siegeSpot rotates through them). */
	public int siegeOrigin;

	public CampaignGroundTank(UUID unit, long contact) {
		this.unit = unit;
		this.contact = contact;
	}

	public double msPerTick() {
		return ticks == 0 ? 0.0 : nanos / 1.0e6 / ticks;
	}
}
