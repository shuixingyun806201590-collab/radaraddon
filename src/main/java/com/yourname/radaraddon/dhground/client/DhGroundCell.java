package com.yourname.radaraddon.dhground.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * DH-B2-P1/P2: the tiles of one square of {@link com.yourname.radaraddon.dhground.DhGroundGroupRule#CELL} blocks, of any tier,
 * drawn as one group of boxes (see that class for when it is made). Client thread only; the boxes themselves are made on the
 * drawing thread and only kept here.
 */
public final class DhGroundCell {
	/** Distant Horizons' group now drawn for it (-1: none). */
	public long group = -1;
	/** Its members changed since that group was made; a new one is being made (and the old one taken away after it). */
	public boolean dirty, building;
	/** Boxes in the group now drawn. */
	public int drawnBoxes;
	/** ns: when what is in it first changed since its group was made; until when it stays taken away for chunks loaded under it. */
	public long dirtySince, awayUntil;
	/** Tiles wanted in it still on their way (counted anew every so often). */
	public int pending;
	/** The part of it with chunks loaded on the client (counted anew every so often). */
	public double loaded;
	/** Tile key to its boxes (Distant Horizons' box objects). */
	public final HashMap<Long, List<Object>> boxes = new HashMap<>();

	public int boxCount() {
		int n = 0;
		for (List<Object> b : boxes.values()) n += b.size();
		return n;
	}

	public List<Object> all() {
		List<Object> out = new ArrayList<>(boxCount());
		for (List<Object> b : boxes.values()) out.addAll(b);
		return out;
	}
}
