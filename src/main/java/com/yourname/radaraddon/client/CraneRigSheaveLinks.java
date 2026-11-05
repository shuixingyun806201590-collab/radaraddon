package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.UUID;

/**
 * RIG-7, client: the sheave cables of one flat crane (CraneRigRenderer) - every sheave (a cable sheave or a boom head)
 * with its part row and local cell, and the pairs CraneCableMath.link made of them (from = the deeper end). Built once
 * per part table ({@code ids}). Top-level class.
 */
final class CraneRigSheaveLinks {

	final List<UUID> ids;
	final int[] row;
	final BlockPos[] local;
	final List<int[]> pairs;

	CraneRigSheaveLinks(List<UUID> ids, int[] row, BlockPos[] local, List<int[]> pairs) {
		this.ids = ids;
		this.row = row;
		this.local = local;
		this.pairs = pairs;
	}
}
