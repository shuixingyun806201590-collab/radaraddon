package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.List;

/**
 * CVBG-RAIL-1 §3.1 / §3.5-3: everything the install check needs to know about one VS ship, gathered by the game side
 * (read only, loaded chunks only) and judged by {@link ShipEligibility}. Plain fields so the offline test can build any
 * case. Top-level class.
 */
public final class ShipFacts {
	public long shipId;
	public String name = "";
	/** The selection still points at a slide rail on this ship (same id) and has not expired. */
	public boolean selectionValid = true;
	/** The ground rail clicked is itself on a VS ship. */
	public boolean targetOnShip;
	/** Name starts with ai_ / ai- / aiN (ShipYardOps.isAiOrSystemShipName). */
	public boolean aiOrSystemName;
	/** In TAOV's AI roster (AiCombatMass.isTaovAi). */
	public boolean taovAi;
	/** worldClaims entry or bound to some player's profile. */
	public boolean claimed;
	public boolean insured;
	/** A static hold (VsPhysics.isStaticHeld) - only its owner may let go (TK-016 18). */
	public boolean staticHeld;
	public boolean campaignShell;
	public boolean campaignTank;
	/** ControlCraft companion ships referencing / referenced by this one. */
	public int companions;
	/** Entities in the shipyard box (grown by 1) other than glue, Create seats and the seats' passengers (TK-016 8c). */
	public int foreignEntities;
	/** Block ids outside the whitelist (first few). */
	public final List<String> offWhitelist = new ArrayList<>();
	/** Block ids whose BE NBT holds a position reference inside the source box that the writer cannot follow. */
	public final List<String> coordinateRefs = new ArrayList<>();
	/**
	 * Block ids whose block entity does not survive the release writer's round trip unchanged (load + save at another
	 * position): such a ship could get on the rail and never off it (gate-2 review H2).
	 */
	public final List<String> notRoundTrip = new ArrayList<>();
	public int blockCount;
	/** Cells in the shipyard box that would be scanned (scan cost bound, gate-2 review). */
	public long boxVolume;
	/** Ship scale is not 1 (the carriage draws blocks at scale 1). */
	public boolean scaled;
	public int unloadedChunks;
	/** m/s. */
	public double speed;
	/** deg/s. */
	public double spinDegPerSec;
	/** Angle (deg) between the ship's up and the world's up. */
	public double tiltDeg;
	/** Blocks from the ship's rail centre to the landing point above the ground rail. */
	public double installDistance;
	/** Real mass (kg) from VsPhysics.inertiaMassOrNaN; NaN = unreadable. */
	public double mass = Double.NaN;
	/** A cell lies in a campaign base, or the level is the industry dimension (no ships there). */
	public boolean forbiddenPlace;
}
