package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;

/** PL-024 B: what the client has for one tile of rough ground: how far it has got, since when, and the group of boxes Distant Horizons draws for it. */
public final class DhGroundShown {
	/**
	 * CHECKING: waiting for Distant Horizons to say whether it has far terrain of its own there, before anything else is
	 * done. WANTED: to be asked of the server. ASKED: asked. BUILDING: answered, the boxes are being made. SHOWN: drawn. REAL: chunks or
	 * Distant Horizons' own terrain are there, nothing is drawn.
	 */
	public static final int CHECKING = 1, WANTED = 2, ASKED = 3, BUILDING = 4, SHOWN = 5, REAL = 6;
	public int state;
	/** ns: when it got into that state. */
	public long since;
	/** ns: when a tile that is SHOWN was last looked at for Distant Horizons' own terrain. */
	public long looked;
	/** ns: since when it is in no lane and nothing of another tier covers it (0: it is wanted, or covered). */
	public long unwanted;
	/** Distant Horizons is being asked about this tile right now (whatever state it is in). */
	public boolean looking;
	public long group = -1;
	public DhGroundTile tile;

	public DhGroundShown(int state, long now) {
		this.state = state;
		this.since = this.looked = now;
	}

	public void to(int state, long now) {
		this.state = state;
		this.since = now;
	}
}
