package com.yourname.radaraddon.transition;

/**
 * CVBG-RAIL-1 review H5: the world / ship / entity actions an install needs, one step each. {@link TransitionSteps}
 * owns the order, the checks and every rollback; the game implementation only performs single steps, so the offline
 * test drives the real {@link TransitionSteps} through a fake port with failures injected at any step. Methods may
 * throw a RuntimeException to signal failure. Top-level interface.
 */
public interface InstallPort {
	/** Everything {@link ShipEligibility#check} judges; read only. */
	ShipFacts facts();

	/** The landing volume (every cell of the structure in its rail pose, except the ship's own) is free. Read only. */
	boolean targetVolumeClear();

	/** Capture-drop guards on (Create propagation drops, item entities) - always paired with {@link #guardEnd}. */
	void guardBegin();

	void guardEnd();

	/** Ledger of the ship's cells as they are now (BE items through each BE's own truth source). */
	TransitionLedger ledgerSource();

	/** Fill the carriage structure from the ship's cells; the world is not changed. False: nothing captured. */
	boolean captureIntoCarriage();

	/** Bytes of the captured structure's spawn data. */
	long packetBytes();

	/** Forget an in-memory capture that was never spawned and whose source was never removed. */
	void dropCapture();

	/** Remove the ship's cells (items move into the carriage's mounted storage). */
	void removeSource();

	/** Ledger of the carriage (mounted storage as truth). */
	TransitionLedger ledgerCarriage();

	/** Add the carriage entity to the level. False or a throwable: the entity is not in the level. */
	boolean spawnCarriage();

	/** Seated passengers off their seats, put at their world position (pre-install transform); seats discarded. */
	void movePassengersToWorld();

	/** deleteShipConfirmed. False: the ship is still there. */
	boolean deleteShip();

	/** Is the ship still in VS's ship list (after {@link #deleteShip} threw)? */
	boolean shipStillExists();

	/** Name, unclaimed timer, bay protection of the old ship id into the carriage; the old id's entries removed. */
	void migrateShipKeyedState();

	/**
	 * Put the carriage's contents back in the ship's original cells (copy; the carriage keeps them): a cell that is gone
	 * is written in full (block, BE NBT, then its taken-over storage); a cell still there keeps its block and BE, and
	 * gets its items / fluids from the carriage only if that cell's storage was taken over (Create MountedStorage.valid)
	 * - so a removal that stopped half way never overwrites items still in the world.
	 */
	void writeBack();

	/** Clear only the cells {@link #writeBack} wrote in full (after a failed write-back). */
	void clearWrittenBack();

	/**
	 * After a failed write-back, for every source cell the removal never reached: if the carriage took over that
	 * cell's storage, clear the world cell (silently, no drops); otherwise drop the cell from the carriage - each block
	 * and its items end up in exactly one place (review M2).
	 */
	void reconcileRemainder();

	/** The kept carriage no longer refuses release because its old ship still exists (review M6). */
	void forgetSourceShip();

	/** Empty the carriage's block map and mounted storage (so nothing can be placed twice). */
	void clearCarriage();

	/** Remove the carriage entity (Create's remove places nothing). Must not throw. */
	void discardCarriage();

	void log(String message, Throwable cause);
}
