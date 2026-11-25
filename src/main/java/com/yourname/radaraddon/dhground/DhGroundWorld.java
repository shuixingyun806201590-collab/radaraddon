package com.yourname.radaraddon.dhground;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** PL-024 B: what the server keeps for one world: how its ground is had ({@link DhGroundMaker}, null: not at all), and the tiles made or being made. */
public final class DhGroundWorld {
	public static final int TILES_KEPT = 8192;
	public final int name;
	public final DhGroundMaker maker;
	/** A tile is worked out once, whoever asks and however many at the same moment. Completed with null: it failed. */
	public final ConcurrentHashMap<Long, CompletableFuture<DhGroundTile>> tiles = new ConcurrentHashMap<>();
	/** FAR-MESH: the same with colour codes (asked by the mesh only: working them out takes about twice the time of the rest). */
	public final ConcurrentHashMap<Long, CompletableFuture<DhGroundTile>> coloured = new ConcurrentHashMap<>();

	/** FAR-MESH disk cache D (null: none, or it could not be had). */
	public volatile DhGroundDiskCache disk;

	/** FAR-MESH truth kept (DhGroundTruthCache): server thread only. */
	public final DhGroundTruthCache truth = new DhGroundTruthCache();

	/** FM2-1b true heights (L0) of the mesh's sample columns: server thread only. */
	final DhGroundTruthHeights.Store heights = new DhGroundTruthHeights.Store();

	public DhGroundWorld(int name, DhGroundMaker maker) {
		this.name = name;
		this.maker = maker;
	}
}
