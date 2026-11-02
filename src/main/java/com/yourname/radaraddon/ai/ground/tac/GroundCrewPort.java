package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-11: what the crew can do besides drive and shoot, and how hurt the hull is. The game adapter ({@code GroundTacCrew}) reads TAOV's
 * effective mass / the ship damage events and throws real smoke / fixes the TR-4 track rows; the bench keeps a damage model and a
 * {@link GroundSmokeField}. Read by {@link GroundTactician} into the picture each tick; {@link #smoke} and {@link #repaired} are called on
 * planning ticks when the order asks. Top-level interface.
 */
public interface GroundCrewPort {
	/** Health 0..1 (1 = full; 0 = TAOV's kill line). */
	double hp();

	/** Game tick of the last hit taken; {@code Long.MIN_VALUE} = never. */
	long lastHitTick();

	/** Nav bearing (atan2(dx, dz)) from the hull toward where the last hit came from; NaN = unknown. */
	double hitBearing();

	/** The crew can fix a broken track here (repair kit aboard, rows known). */
	boolean canRepair();

	/** Throw a smoke screen toward nav heading {@code heading}; true when one was thrown. */
	boolean smoke(double heading);

	/** The repair the planner timed is done: make the tracks whole. */
	void repaired();

	/** A crew that can do nothing (healthy forever, no smoke, no repair): the GV-4 behaviour. */
	GroundCrewPort NONE = new GroundCrewNone();
}
