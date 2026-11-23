package com.yourname.radaraddon.limb;

/**
 * LIMB-12: one arm of a crawling hull (LimbCrawlPlan): fixed - its base relative to the centre of mass in the hull's
 * frame, the way it points out of its base (hull frame, unit), its reach - and the plan's state for it. Top-level class.
 */
public final class LimbCrawlArm {
	public final double[] rel, face;
	public final double reach;
	public int state = LimbCrawlPlan.FREE;
	/** The hold (world) and its face's outward normal, while reaching or gripping. */
	public double[] hold, normal;
	public int ticks;
	/** The last hold it reached for and never shut on (world; null none): not picked again (real client run 3). */
	public double[] missed;
	/** LIMB-CRAWL-FIX: the nearest its claw has come to the hold this reach (blocks), ticks since it last came 0.2 nearer, reaches given up in a row, ticks to sit out. */
	public double bestMiss = Double.POSITIVE_INFINITY;
	public int sinceBetter, stalls, sitOut;

	/** An arm pointing out from the centre (the offline cases' arms). */
	public LimbCrawlArm(double[] rel, double reach) {
		this(rel, rel, reach);
	}

	public LimbCrawlArm(double[] rel, double[] face, double reach) {
		this.rel = rel.clone();
		double l = Math.sqrt(face[0] * face[0] + face[1] * face[1] + face[2] * face[2]);
		this.face = l < 1.0e-9 ? new double[] {0, -1, 0} : new double[] {face[0] / l, face[1] / l, face[2] / l};
		this.reach = reach;
	}

	public boolean ground() {
		return normal != null && normal[1] > 0.5;
	}
}
