package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircFlow;
import com.yourname.radaraddon.airc.AircFlowReport;
import com.yourname.radaraddon.airc.AircForce;
import com.yourname.radaraddon.airc.AircState;
import com.yourname.radaraddon.airc.AircTopology;

import java.util.concurrent.CompletableFuture;

/** AIRC-3: one ship's air chambers in the making (touched by its world's own thread only; the queries read {@link AircShipView}). */
final class AircShipState {
	final long shipId;
	Object ship;
	long[] chunks = new long[0];
	long seenTick, dirtyTick, firstDirtyTick, nextTryTick;
	/** The hull's blocks changed since it was last read; and since the reading in hand began (that one is begun again). */
	boolean dirty = true, changedDuringJob;
	int restarts;
	AircScan scan;
	/** The see-through watertight blocks of the reading being cut, and the faces the sea (or a room's water) shows through, of the cut in use (client). */
	int[] clearBlocks, faces = new int[0];
	/** Client: the reading's watertight blocks that do not fill their cells; and, of the cut in use, their cells of the grid (x y z each). */
	int[] partBlocks, part = new int[0];
	CompletableFuture<AircCut> cutting;
	AircTopology topology;
	int signature;
	AircShipView view;
	String note = "new";
	long jobStartNanos, lastJobMillis;

	// the water (the server computes it; the client is told)
	AircState water;
	AircFlow flow;
	final AircFlowReport report = new AircFlowReport();
	final AircForce force = new AircForce();
	double[] guess = new double[0], weightLevel = new double[0];
	/** Every pool's own water as the last weighing left it (volume and first moments, four slots a pool): for the lift. */
	double[] weightEach = new double[0];
	double seaY = Double.NaN;
	/** (Long ago, but not so far back that a difference of ticks overflows.) */
	long seaTick = -1_000_000_000L, sentTick = -1_000_000_000L, heardTick = -1_000_000_000L, savedTick;
	boolean unsent = true, unsaved;
	/** Per pool: a pocket of a few cells with no opening to anywhere (it holds no water). */
	boolean[] pocket = new boolean[0];
	/** Of every pool: the grid height of its lowest cells' floor. */
	int[] bottom = new int[0];
	/** The ship's inducer has been told of water weighing on it (it is told once more when the water has gone). */
	boolean loaded;
	/** The chambers' lift: the holder, whether the ship has been told one, tonnes for every m3 of dry room under the sea, and when that was last reckoned. */
	final com.yourname.radaraddon.airc.AircLift lift = new com.yourname.radaraddon.airc.AircLift();
	boolean lifted;
	double liftDensity;
	long liftTick = Long.MIN_VALUE / 2;
	/** After a failed tick the ship is left alone until then; how often it has failed since its hull was last cut. */
	long brokenUntilTick, rereadTick = -1_000_000_000L;
	int failures;
	/** The openings water or gas is passing through, as the server last said (client) or the last step found (server). */
	int[] flowPortal = new int[0];
	float[] flowWater = new float[0];
	byte[] flowGas = new byte[0];
	double stepMicros, stepMicrosMax;
	int unconverged;

	AircShipState(long shipId) {
		this.shipId = shipId;
	}
}
