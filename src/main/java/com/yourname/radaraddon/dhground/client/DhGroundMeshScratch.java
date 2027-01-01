package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;

/**
 * FAR-MESH stutter 11-24: DhGroundMeshBuild.tile()'s working arrays, one set a thread, used again for every tile (they were made
 * anew a tile, some 20 KB each). Top-level (project rule).
 */
final class DhGroundMeshScratch {
	// State for this tile only. Mesh builders must never borrow another worker's fade.
	int fadeArrival, plainEdges;
	boolean upgrade, distanceMorph;
	static final int M = DhGroundTile.N + 3, N1 = DhGroundTile.N + 1;
	final double[] base = new double[M * M], fine = new double[M * M], target = new double[M * M], w = new double[M * M], h = new double[M * M], to = new double[M * M];
	final int[] light = new int[N1 * N1], faceLight = new int[DhGroundTile.N * DhGroundTile.N], ao = new int[M * M];
	final float[] nx = new float[M * M], nz = new float[M * M];
	/** v7 fan (11-25): one cell's five vertices before they are written as triangles: 0 a, 1 d, 2 e, 3 b, 4 the middle. */
	final float[] vx = new float[5], vy = new float[5], vz = new float[5], vu = new float[5], vv = new float[5], vnx = new float[5], vnz = new float[5];
	final int[] vl = new int[5], vao = new int[5];
	final double[] vw = new double[5], vdh = new double[5];
	/** FM2-1b truth morph: a cell's four corner lights as drawn (la, lb, ld, le). */
	final int[] quad = new int[4];
	/** FM2-1b adaptive cells: one cell's thirteen places (u, v quarter cells, at u * 5 + v): the height drawn now, before a correction, the band's weight, dh. */
	final double[] pl = new double[25], plWas = new double[25], plW = new double[25], plDh = new double[25];
	/** Local river/truth water, bounded to one cell's clipped triangles. */
	final double[] water = new double[com.yourname.radaraddon.dhground.DhGroundWater.VERTEX_DOUBLES];
	int[] vertexTable = new int[0];
	short[] indexStream = new short[0];
	private DhGroundMeshScratch prior;
	private static final ThreadLocal<DhGroundMeshScratch> MINE = ThreadLocal.withInitial(DhGroundMeshScratch::new);

	/** FM2-1b truth morph: a second set, for the tile as it was drawn before its samples were corrected (DhGroundMeshTruth); cleared as get() clears. */
	DhGroundMeshScratch prior() {
		if (prior == null) prior = new DhGroundMeshScratch();
		java.util.Arrays.fill(prior.nx, 0f);
		java.util.Arrays.fill(prior.nz, 0f);
		java.util.Arrays.fill(prior.faceLight, 0);
		return prior;
	}

	/** This thread's set as it is (the tile being built's arrays). */
	static DhGroundMeshScratch current() {
		return MINE.get();
	}

	/** This thread's set; the arrays read before they are written cleared (normals, face light). */
	static DhGroundMeshScratch get() {
		DhGroundMeshScratch s = MINE.get();
		java.util.Arrays.fill(s.nx, 0f);
		java.util.Arrays.fill(s.nz, 0f);
		java.util.Arrays.fill(s.faceLight, 0);
		return s;
	}
}

