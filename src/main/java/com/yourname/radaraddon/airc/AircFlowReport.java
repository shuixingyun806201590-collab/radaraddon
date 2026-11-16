package com.yourname.radaraddon.airc;

import java.util.Arrays;

/**
 * AIRC-2a: what one step of the flooding network did. The arrays per opening are indexed like {@link AircTopology#portals}
 * (openings inside one pool stay 0), the arrays per pool like the pools. A mutable holder the caller keeps; top-level.
 */
public final class AircFlowReport {
	/** Water through each opening, m3/s, from its side a to its side b. */
	public double[] water = new double[0];
	/** Gas bubbling through each opening against the water, m3/s (at the pressure of the side it leaves): a to b, b to a. */
	public double[] gasAB = new double[0], gasBA = new double[0];
	/** The part of {@link #water} that is the exchange flow (water down, gas up through the same opening). */
	public double[] exchange = new double[0];
	/** Per pool: the height of its water surface above the sea as the step started (NaN: the step did not look at the pool). */
	public double[] level = new double[0];
	/** Per pool: the gauge pressure of its gas after the step, metres of water (0: open to the atmosphere, or not looked at). */
	public double[] gauge = new double[0];
	/** m3 this step: water in from the sea, water back out to it, gas (at one atmosphere) out to the sea or the sky. */
	public double seaIn, seaOut, gasOut;
	/** Openings with a flow element, pools and gas pockets solved for, solves, corrections of a gas's pressure. */
	public int active, unknowns, solves, refines;
	public boolean converged, asleep;
	/** m3 of water (and of gas) the step's clamps took or gave: 0 but for a pool that ran dry inside the step. */
	public double loss, gasLoss;
	/** Whether the step changed any amount (false: nothing to publish). */
	public boolean changed;

	void begin(int portals, int pools) {
		if (water.length != portals) {
			water = new double[portals];
			gasAB = new double[portals];
			gasBA = new double[portals];
			exchange = new double[portals];
		} else {
			Arrays.fill(water, 0);
			Arrays.fill(gasAB, 0);
			Arrays.fill(gasBA, 0);
			Arrays.fill(exchange, 0);
		}
		if (level.length != pools) {
			level = new double[pools];
			gauge = new double[pools];
		} else Arrays.fill(gauge, 0);
		Arrays.fill(level, Double.NaN);
		seaIn = seaOut = gasOut = loss = gasLoss = 0;
		active = unknowns = solves = refines = 0;
		converged = true;
		asleep = changed = false;
	}
}
