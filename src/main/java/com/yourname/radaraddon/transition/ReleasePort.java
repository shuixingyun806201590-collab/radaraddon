package com.yourname.radaraddon.transition;

/**
 * CVBG-RAIL-1 review H5: the actions a release (carriage back to a VS ship) needs, one step each; order, checks and
 * rollback live in {@link TransitionSteps}. Methods may throw a RuntimeException to signal failure. Top-level interface.
 */
public interface ReleasePort {
	/** Still settling onto the rail. */
	boolean settling();

	/** The ship this carriage was made from still exists (a crash left two copies, §3.10). */
	boolean fromShipStillExists();

	void guardBegin();

	void guardEnd();

	/** Ledger of the carriage (mounted storage as truth). */
	TransitionLedger ledgerCarriage();

	/** New empty ship at the carriage's anchor. False: nothing created. */
	boolean createShip();

	/** Copy every carriage cell (and glue) into the new ship's shipyard; the carriage keeps its contents. */
	void writeShip();

	/** Ledger of the new ship's cells. */
	TransitionLedger ledgerTarget();

	/** Pose and velocity of the new (not yet loaded) ship from the carriage's pose. False: not written. */
	boolean setShipPose();

	/** Clear the cells {@link #writeShip} wrote. */
	void clearShipCells();

	/** Delete the new ship once VS has loaded it (PendingShipDeletes). */
	void queueDeleteShip();

	/** Name, unclaimed timer, bay protection onto the new ship id. */
	void migrateToNewShip();

	/** Passengers off the carriage, standing where they are. */
	void dismountPassengers();

	/** Empty the carriage's block map and mounted storage. */
	void clearCarriage();

	/** Remove the carriage entity. Must not throw. */
	void discardCarriage();

	void log(String message, Throwable cause);
}
