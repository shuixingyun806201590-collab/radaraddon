package com.yourname.radaraddon.ai.acm;

/**
 * PL-008 unit contract for every ACM shared type ({@link AcmSelf}, {@link AcmContact}, {@link AcmCommand}):
 * <b>speeds and velocities are blocks/TICK</b> (VS ship velocity m/s / 20), positions blocks, time ticks.
 * blocks/tick was chosen because the A1/A2 perception, threat, WEZ table, shot book and brain constants all
 * already work in it; only two places convert, both through this class:
 * <ul>
 *   <li>the maneuver layer ({@code acm.maneuver}, energy model in blocks/SECOND, the TAOV unit) converts at its
 *   single entry/exit {@code AcmManeuverBrain.maneuver / account};</li>
 *   <li>the actuator: FighterAirPilot hands {@link #toTaovSpeed} to {@code TaovAirFlightBridge.tickTakeover}.</li>
 * </ul>
 * Pure, top-level.
 */
public final class AcmUnits {
	public static final double TICKS_PER_SECOND = 20.0;

	private AcmUnits() {
	}

	/** blocks/tick (contract) to blocks/second (maneuver layer, TAOV). */
	public static double toPerSecond(double blocksPerTick) {
		return blocksPerTick * TICKS_PER_SECOND;
	}

	/** blocks/second (maneuver layer, TAOV) to blocks/tick (contract). */
	public static double toPerTick(double blocksPerSecond) {
		return blocksPerSecond / TICKS_PER_SECOND;
	}

	/** Contract command speed to the speed TaovAirFlightBridge.tickTakeover expects (blocks/second). */
	public static double toTaovSpeed(double commandSpeedBlocksPerTick) {
		return toPerSecond(commandSpeedBlocksPerTick);
	}
}
