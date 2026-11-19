package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;
import java.util.List;

/**
 * LIMB-14c: how deep a tentacle part's block centres lie in solid blocks, for LimbTentacleClearance#keep - each point's way
 * out of its block (a {@link LimbTentacleSolid}: the own hull or the world, and the world under a ship), summed (blocks).
 * A segment may move as long as this does not grow (real client Q: counted as points in, an arm whose joint the hull's
 * fall had pressed into the grass got one more point in with every way out it tried, and lay there). Top-level class.
 */
final class LimbTentacleDepth {
	private final LimbTentacleSolid solid;

	LimbTentacleDepth(LimbTentacleSolid solid) {
		this.solid = solid;
	}

	/** Part pose {@code p} (relative to the base block's corner: anchor x y z, rotation x y z w): its points' depth, summed. */
	double of(double[] p, List<double[]> cells) {
		double[] q = {p[3], p[4], p[5], p[6]};
		double sum = 0;
		for (double[] c : cells) {
			double[] r = CraneRigMath.rotate(q, c[0], c[1], c[2]);
			double[] o = solid.out(p[0] + 0.5 + r[0], p[1] + 0.5 + r[1], p[2] + 0.5 + r[2]);
			sum += o == null ? 0.0 : o[3];
		}
		return sum;
	}
}
