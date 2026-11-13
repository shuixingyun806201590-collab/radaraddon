package com.yourname.radaraddon.transition;

import java.util.List;

/**
 * CVBG-RAIL-1 §3.5 / §3.9 (review H5): the one place that orders an install (VS ship → rail carriage) and a release
 * (carriage → new VS ship), checks the ledger before committing and rolls back every failure. The game supplies an
 * {@link InstallPort} / {@link ReleasePort}; the offline test supplies fakes with failures injected - both run this code.
 * <p>Rules (TK-016 1, 2, 3, 8e): the structure and its items live in exactly one place at the end of every path; the
 * ledger is compared before the old form is deleted; a copy is made before the source is cleared; the carriage is
 * emptied before it is discarded.
 * <p>Gate-1 review (H1-H3, M1, M2, M5, M6): once the world has changed, ANY throwable from a port method (checks
 * included, {@link Error}s included) goes through the rollback; an {@link Error} is rethrown after the rollback. Before
 * the world changes a throwable only drops the in-memory capture.
 * <p>Install: facts → target volume → [guard] ledger(source), capture, packet size → remove source → ledger(carriage)
 * = before? → spawn → passengers to world → delete ship (threw but gone = committed) → migrate. Release: settling /
 * duplicate → [guard] ledger(carriage) → create ship → write cells → ledger(target) = carriage? → pose → migrate,
 * dismount → empty and discard the carriage. Pure; top-level class.
 */
public final class TransitionSteps {

	/** Spawn data above this is refused (Create sends the structure in the spawn packet; review M3, an estimate). */
	public static final long MAX_PACKET_BYTES = 900_000L;

	private TransitionSteps() {}

	// ---- install ---------------------------------------------------------------------------------------------------------

	public static TransitionOutcome install(InstallPort p) {
		// read only: anything thrown here propagates, nothing has changed
		List<ShipEligibility.Refusal> refusals = ShipEligibility.check(p.facts());
		if (!refusals.isEmpty()) {
			return TransitionOutcome.refused(refusals);
		}
		if (!p.targetVolumeClear()) {
			return TransitionOutcome.refused(ShipEligibility.Reason.TARGET_BLOCKED);
		}
		p.guardBegin();
		try {
			return installGuarded(p);
		} finally {
			try {
				p.guardEnd();
			} catch (Throwable t) {
				p.log("install: guard end failed (result kept)", t);
			}
		}
	}

	private static TransitionOutcome installGuarded(InstallPort p) {
		TransitionLedger before;
		// phase 1: the world is not changed yet
		try {
			before = p.ledgerSource();
			if (!p.captureIntoCarriage()) {
				safeDrop(p);
				return TransitionOutcome.refused(ShipEligibility.Reason.CAPTURE_FAILED);
			}
			if (p.packetBytes() > MAX_PACKET_BYTES) {
				safeDrop(p);
				return TransitionOutcome.refused(ShipEligibility.Reason.PACKET_TOO_BIG);
			}
		} catch (Throwable t) {
			p.log("install: capture phase failed (world untouched)", t);
			safeDrop(p);
			rethrowIfError(t);
			return TransitionOutcome.refused(ShipEligibility.Reason.CAPTURE_FAILED);
		}
		// phase 2: the world changes; every failure goes through rollbackInstall
		boolean spawned = false;
		Throwable[] lateError = new Throwable[1];
		try {
			p.removeSource();
			TransitionLedger carriage = p.ledgerCarriage();
			if (!before.equals(carriage)) {
				return rollbackInstall(p, before, false, "ledger before/carriage " + before.diff(carriage), null);
			}
			if (!p.spawnCarriage()) {
				return rollbackInstall(p, before, false, "spawn refused", null);
			}
			spawned = true;
			p.movePassengersToWorld();
			if (!deleteShip(p, lateError)) {
				return rollbackInstall(p, before, true, "delete ship refused", null);
			}
		} catch (Throwable t) {
			TransitionOutcome o = rollbackInstall(p, before, spawned, "install step failed: " + t, t);
			rethrowIfError(t);
			return o;
		}
		// committed: the ship is gone, the carriage holds everything
		try {
			p.migrateShipKeyedState();
		} catch (Throwable t) {
			p.log("install: migrating ship-keyed state failed (structure intact)", t);
			lateError[0] = lateError[0] == null ? t : lateError[0];
		}
		if (lateError[0] != null) {
			rethrowIfError(lateError[0]);
		}
		return TransitionOutcome.ok();
	}

	/**
	 * deleteShipConfirmed; if it threw, the ship being gone counts as deleted (review M5) and the throwable is kept in
	 * {@code late} to surface after the commit.
	 */
	private static boolean deleteShip(InstallPort p, Throwable[] late) throws Throwable {
		try {
			return p.deleteShip();
		} catch (Throwable t) {
			boolean still;
			try {
				still = p.shipStillExists();
			} catch (Throwable t2) {
				p.log("install: cannot tell whether the ship is still there; assuming it is", t2);
				still = true;
			}
			if (still) {
				throw t;
			}
			p.log("install: delete ship threw but the ship is gone - committed", t);
			late[0] = t;
			return true;
		}
	}

	/**
	 * Put the carriage's contents back in the ship's cells (a copy), empty the carriage, then compare the put-back
	 * cells' ledger with {@code before}. If writing back fails: clear the cells written in full, reconcile the cells the
	 * removal never reached (each block kept in exactly one place), and keep the structure in the carriage - spawned now
	 * if it was not yet - with its link to the old ship forgotten so it can still be released (review M2, M6).
	 */
	static TransitionOutcome rollbackInstall(InstallPort p, TransitionLedger before, boolean spawned, String why, Throwable cause) {
		p.log("install rolled back: " + why, cause);
		try {
			p.writeBack();
		} catch (Throwable e) {
			p.log("install: write-back failed, keeping the structure in the carriage", e);
			try {
				p.clearWrittenBack();
			} catch (Throwable e2) {
				p.log("install: clearing a partial write-back failed", e2);
			}
			try {
				p.reconcileRemainder();
			} catch (Throwable e2) {
				p.log("install: reconciling the cells the removal never reached failed", e2);
			}
			boolean kept = spawned;
			if (!spawned) {
				try {
					kept = p.spawnCarriage();
				} catch (Throwable e3) {
					p.log("install: could not spawn the carriage to keep the structure", e3);
				}
			}
			if (kept) {
				try {
					p.forgetSourceShip();
				} catch (Throwable e4) {
					p.log("install: could not unlink the kept carriage from the old ship", e4);
				}
			} else {
				p.log("install: STRUCTURE ONLY IN MEMORY - write-back and keeper spawn both failed", null);
			}
			return TransitionOutcome.of(TransitionOutcome.Status.ROLLBACK_FAILED, why + "; write-back failed");
		}
		// written back: empty the carriage first, so a failing check can never leave two copies (review H2)
		if (spawned) {
			discardCarriage(p);
		} else {
			try {
				p.clearCarriage();
			} catch (Throwable e) {
				p.log("install: emptying the unspawned capture failed", e);
			}
			safeDrop(p);
		}
		TransitionLedger back;
		try {
			back = p.ledgerSource();
		} catch (Throwable e) {
			p.log("install: the put-back ledger could not be read", e);
			return TransitionOutcome.of(TransitionOutcome.Status.ROLLBACK_MISMATCH, why + "; put-back not verified");
		}
		if (!before.equals(back)) {
			p.log("install: put-back ledger differs " + before.diff(back), null);
			return TransitionOutcome.of(TransitionOutcome.Status.ROLLBACK_MISMATCH, why);
		}
		return TransitionOutcome.of(TransitionOutcome.Status.ROLLED_BACK, why);
	}

	// ---- release ---------------------------------------------------------------------------------------------------------

	public static TransitionOutcome release(ReleasePort p) {
		// read only: anything thrown here propagates, nothing has changed
		if (p.settling()) {
			return TransitionOutcome.refused(ShipEligibility.Reason.SETTLING);
		}
		if (p.fromShipStillExists()) {
			p.log("release refused: the ship this carriage came from still exists (crash duplicate?)", null);
			return TransitionOutcome.refused(ShipEligibility.Reason.DUPLICATE_SUSPECTED);
		}
		p.guardBegin();
		try {
			return releaseGuarded(p);
		} finally {
			try {
				p.guardEnd();
			} catch (Throwable t) {
				p.log("release: guard end failed (result kept)", t);
			}
		}
	}

	private static TransitionOutcome releaseGuarded(ReleasePort p) {
		TransitionLedger carriage;
		try {
			carriage = p.ledgerCarriage();
		} catch (Throwable t) {
			p.log("release: carriage ledger failed (nothing changed)", t);
			rethrowIfError(t);
			return TransitionOutcome.refused(ShipEligibility.Reason.CHECK_FAILED);
		}
		boolean created;
		try {
			created = p.createShip();
		} catch (Throwable t) {
			p.log("release: create ship threw; queueing any half-made ship for deletion", t);
			try {
				p.queueDeleteShip();
			} catch (Throwable t2) {
				p.log("release: queueing the half-made ship failed", t2);
			}
			rethrowIfError(t);
			return TransitionOutcome.refused(ShipEligibility.Reason.CREATE_FAILED);
		}
		if (!created) {
			return TransitionOutcome.refused(ShipEligibility.Reason.CREATE_FAILED);
		}
		try {
			p.writeShip();
			TransitionLedger target = p.ledgerTarget();
			if (!carriage.equals(target)) {
				return rollbackRelease(p, "ledger carriage/target " + carriage.diff(target), null);
			}
			if (!p.setShipPose()) {
				return rollbackRelease(p, "ship pose refused", null);
			}
		} catch (Throwable t) {
			TransitionOutcome o = rollbackRelease(p, "release step failed: " + t, t);
			rethrowIfError(t);
			return o;
		}
		// committed: the new ship holds everything; the carriage is emptied and discarded
		Throwable late = null;
		try {
			p.migrateToNewShip();
		} catch (Throwable t) {
			p.log("release: migrating ship-keyed state failed (ship intact)", t);
			late = t;
		}
		try {
			p.dismountPassengers();
		} catch (Throwable t) {
			p.log("release: dismounting passengers failed", t);
			late = late == null ? t : late;
		}
		discardCarriage(p);
		if (late != null) {
			rethrowIfError(late);
		}
		return TransitionOutcome.ok();
	}

	/** Clear what was written into the new ship, queue the empty ship for deletion; the carriage was never touched. */
	static TransitionOutcome rollbackRelease(ReleasePort p, String why, Throwable cause) {
		p.log("release rolled back: " + why, cause);
		TransitionOutcome.Status status = TransitionOutcome.Status.ROLLED_BACK;
		try {
			p.clearShipCells();
		} catch (Throwable e) {
			p.log("release: clearing the new ship's cells failed", e);
			status = TransitionOutcome.Status.ROLLBACK_FAILED;
		}
		try {
			p.queueDeleteShip();
		} catch (Throwable e) {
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
		} catch (Throwable e) {
			p.log("emptying the carriage failed; discarding it anyway", e);
		} finally {
			p.discardCarriage();
		}
	}

	static void discardCarriage(ReleasePort p) {
		try {
			p.clearCarriage();
		} catch (Throwable e) {
			p.log("emptying the carriage failed; discarding it anyway", e);
		} finally {
			p.discardCarriage();
		}
	}

	private static void safeDrop(InstallPort p) {
		try {
			p.dropCapture();
		} catch (Throwable e) {
			p.log("dropping the capture failed", e);
		}
	}

	private static void rethrowIfError(Throwable t) {
		if (t instanceof Error e) {
			throw e;
		}
	}
}
