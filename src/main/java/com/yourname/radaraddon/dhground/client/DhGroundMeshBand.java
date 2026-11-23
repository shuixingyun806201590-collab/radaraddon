package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;

/**
 * FAR-MESH (user/Fable 11-23: no border line between tiers): a tier's band toward the next coarser one. Its tiles cover the box
 * [x0, x1] x [z0, z1] (blocks); within `width` of the box's edge heights and light go over into the coarser tier's, its colour
 * into the texture's 2 x 2 average, and on the edge itself the heights are the coarser tiles' own (`coarse`: those there are,
 * by key). Made on the render thread, read on the filling thread (not changed after).
 */
final class DhGroundMeshBand {
	final double x0, x1, z0, z1, width;
	final java.util.Map<Long, DhGroundTile> coarse;
	final boolean coarseFlat, coarseDetail;

	DhGroundMeshBand(double x0, double x1, double z0, double z1, double width, java.util.Map<Long, DhGroundTile> coarse, boolean coarseFlat, boolean coarseDetail) {
		this.x0 = x0;
		this.x1 = x1;
		this.z0 = z0;
		this.z1 = z1;
		this.width = width;
		this.coarse = coarse;
		this.coarseFlat = coarseFlat;
		this.coarseDetail = coarseDetail;
	}
}
