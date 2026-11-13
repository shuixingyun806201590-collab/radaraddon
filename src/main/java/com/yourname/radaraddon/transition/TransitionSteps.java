package com.yourname.radaraddon.transition;

import java.util.List;

/**
 * CVBG-RAIL-1 §3.5 / §3.9 (review H5): the one place that orders an install (VS ship → rail carriage) and a release
 * (carriage → new VS ship), checks the ledger before committing and rolls back every failure. The game supplies an
 * {@link InstallPort} / {@link ReleasePort}; the offline test supplies fakes with failures injected - both run this code.
 * <p>Rules (TK-016 1, 2, 3, 8e): the structure and its items live in exactly one place at the end of every path; the
 * ledger is compared before the old form is deleted; a copy is made before the source is cleared; the carriage is
 * emptied before it is discarded.
 * <p>Install: facts → target volume → [guard] ledger(source) → capture → packet size → remove source → ledger(carriage)
 * = before? → spawn → passengers to world → delete ship → migrate. Release: settling / duplicate → [guard]
 * ledger(carriage) → create ship → write cells → ledger(target) = carriage? → pose → migrate, dismount → empty and
 * discard the carriage. Pure; top-level class.
 */
public final class TransitionSteps {

	/** Spawn data above this is refused (Create sends the structure in the spawn packet; review M3, an estimate). */
	public static final long MAX_PACKET_BYTES = 900_000L;

	private TransitionSteps() {}

	// ---- install ---------------------------------------------------------------------------------------------------------

	public static TransitionOutcome install(InstallPort p) {
		List<ShipEligibility.Refusal> refusals = ShipEligibility.check(p.facts());
		if (!refusals.isEmpty()) {
			return TransitionOutcome.refused(refusals);
		}
		if (!p.targetVolumeClear()) {
			return TransitionOutcome.refused(ShipEligibility.Reason.TARGET_BLOCKED);
		}
		p.guardBegin();
		try {
			TransitionLedger before = p.ledgerSource();
			boolean captured;
			try {
				captured = p.captureIntoCarriage();
			} catch (RuntimeException e) {
				p.log("install: capture threw (world untouched)", e);
				safeDrop(p);
				return TransitionOutcome.refused(ShipEligibility.Reason.CAPTURE_FAILED);
			}
			if (!captured) {
				safeDrop(p);
				return TransitionOutcome.refused(ShipEligibility.Reason.CAPTURE_FAILED);
			}
			if (p.packetBytes() > MAX_PACKET_BYTES) {
				safeDrop(p);
				return TransitionOutcome.refused(ShipEligibility.Reason.PACKET_TOO_BIG);
			}
			// from here the world changes: every failure goes through rollbackInstall
			try {
				p.removeSource();
			} catch (RuntimeException e) {
				return rollbackInstall(p, before, false, "remove source", e);
			}
			TransitionLedger carriage = p.ledgerCarriage();
			if (!before.equals(carriage)) {
				return rollbackInstall(p, before, false, "ledger before/carriage " + before.diff(carriage), null);
			}
			boolean spawned;
			try {
				spawned = p.spawnCarriage();
			} catch (RuntimeException e) {
				return rollbackInstall(p, before, false, "spawn", e);
			}
			if (!spawned) {
				return rollbackInstall(p, before, false, "spawn refused", null);
			}
			try {
				p.movePassengersToWorld();
			} catch (RuntimeException e) {
				return rollbackInstall(p, before, true, "passengers", e);
			}
			boolean deleted;
			try {
				deleted = p.deleteShip();
			} catch (RuntimeException e) {
				return rollbackInstall(p, before, true, "delete ship", e);
			}
			if (!deleted) {
				return rollbackInstall(p, before, true, "delete ship refused", null);
			}
			// committed: the ship is gone, the carriage holds everything
			try {
				p.migrateShipKeyedState();
			} catch (RuntimeException e) {
				p.log("install: migrating ship-keyed state failed (structure intact)", e);
			}
			return TransitionOutcome.ok();
		} finally {
			p.guardEnd();
		}
	}

	/**
	 * Put the carriage's contents back in the ship's cells (a copy), then empty the carriage; the ledger of the put-back
	 * cells is compared with {@code before}. If writing back fails the partly written cells are cleared and the carriage
	 * keeps everything (spawned now if it was not yet) - never both, never neither.
	 */
	static TransitionOutcome rollbackInstall(InstallPort p, TransitionLedger before, boolean spawned, String why, Throwable cause) {
		p.log("install rolled back: " + why, cause);
		try {
			p.writeBack();
		} catch (RuntimeException e) {
			p.log("install: write-back failed, keeping the structure in the carriage", e);
			try {
				p.clearWrittenBack();
			} catch (RuntimeException e2) {
				p.log("install: clearing a partial write-back failed", e2);
			}
			if (!spawned) {
				boolean kept;
				try {
					kept = p.spawnCarriage();
				} catch (RuntimeException e3) {
					kept = false;
					p.log("install: could not spawn the carriage to keep the structure", e3);
				}
				if (!kept) {
					p.log("install: STRUCTURE ONLY IN MEMORY - write-back and keeper spawn both failed", null);
				}
			}
			return TransitionOutcome.of(TransitionOutcome.Status.ROLLBACK_FAILED, why + "; write-back failed");
		}
		TransitionLedger back = p.ledgerSource();
		if (spawned) {
			discardCarriage(p);
		} else {
			// never spawned: the in-memory capture is emptied too, so nothing can place it again
			try {
				p.clearCarriage();
			} catch (RuntimeException e) {
				p.log("install: emptying the unspawned capture failed", e);
			}
			safeDrop(p);
		}
		if (!before.equals(back)) {
			p.log("install: put-back ledger differs " + before.diff(back), null);
			return TransitionOutcome.of(TransitionOutcome.Status.ROLLBACK_MISMATCH, why);
		}
		return TransitionOutcome.of(TransitionOutcome.Status.ROLLED_BACK, why);
	}

	// ---- release ---------------------------------------------------------------------------------------------------------

	public static TransitionOutcome release(ReleasePort p) {
		if (p.settling()) {
			return TransitionOutcome.refused(ShipEligibility.Reason.SETTLING);
		}
		if (p.fromShipStillExists()) {
			p.log("release refused: the ship this carriage came from still exists (crash duplicate?)", null);
			return TransitionOutcome.refused(ShipEligibility.Reason.DUPLICATE_SUSPECTED);
		}
		p.guardBegin();
		try {
			TransitionLedger carriage = p.ledgerCarriage();
			boolean created;
			try {
				created = p.createShip();
			} catch (RuntimeException e) {
				p.log("release: create ship threw (nothing changed)", e);
				return TransitionOutcome.refused(ShipEligibility.Reason.CREATE_FAILED);
			}
			if (!created) {
				return TransitionOutcome.refused(ShipEligibility.Reason.CREATE_FAILED);
			}
			try {
				p.writeShip();
			} catch (RuntimeException e) {
				return rollbackRelease(p, "write ship", e);
			}
			TransitionLedger target = p.ledgerTarget();
			if (!carriage.equals(target)) {
				return rollbackRelease(p, "ledger carriage/target " + carriage.diff(target), null);
			}
			boolean posed;
			try {
				posed = p.setShipPose();
			} catch (RuntimeException e) {
				return rollbackRelease(p, "ship pose", e);
			}
			if (!posed) {
				return rollbackRelease(p, "ship pose refused", null);
			}
			// committed: the new ship holds everything; the carriage is emptied and discarded
			try {
				p.migrateToNewShip();
			} catch (RuntimeException e) {
				p.log("release: migrating ship-keyed state failed (ship intact)", e);
			}
			try {
				p.dismountPassengers();
			} catch (RuntimeException e) {
				p.log("release: dismounting passengers failed", e);
			}
			discardCarriage(p);
			return TransitionOutcome.ok();
		} finally {
			p.guardEnd();
		}
	}

	/** Clear what was written into the new ship, queue the empty ship for deletion; the carriage was never touched. */
	static TransitionOutcome rollbackRelease(ReleasePort p, String why, Throwable cause) {
		p.log("release rolled back: " + why, cause);
		TransitionOutcome.Status status = TransitionOutcome.Status.ROLLED_BACK;
		try {
			p.clearShipCells();
		} catch (RuntimeException e) {
			p.log("release: clearing the new ship's cells failed", e);
			status = TransitionOutcome.Status.ROLLBACK_FAILED;
		}
		try {
			p.queueDeleteShip();
		} catch (RuntimeException e) {
			p.log("release: queueing the new ship's deletion failed", e);
			status = TransitionOutcome.Status.ROLLBACK_FAILED;
		}
		return TransitionOutcome.of(status, why);
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------------

	/** Empty first (nothing left to place twice), then discard - discard runs even if emptying threw. */
	static void discardCarriage(InstallPort p) {
		try {
			p.clearCarriage();
		} catch (RuntimeException e) {
			p.log("emptying the carriage failed; discarding it anyway", e);
		} finally {
			p.discardCarriage();
		}
	}

	static void discardCarriage(ReleasePort p) {
		try {
			p.clearCarriage();
		} catch (RuntimeException e) {
			p.log("emptying the carriage failed; discarding it anyway", e);
		} finally {
			p.discardCarriage();
		}
	}

	private static void safeDrop(InstallPort p) {
		try {
			p.dropCapture();
		} catch (RuntimeException e) {
			p.log("dropping the capture failed", e);
		}
	}
}
