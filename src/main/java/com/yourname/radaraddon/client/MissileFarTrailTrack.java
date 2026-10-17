package com.yourname.radaraddon.client;

import java.util.UUID;

/** Ring of recent far-trail samples. Top-level; no inner types. */
public final class MissileFarTrailTrack {
	public static final int CAP = 48;
	public UUID id;
	public boolean powered;
	public long receivedTick;
	public final double[] x = new double[CAP];
	public final double[] y = new double[CAP];
	public final double[] z = new double[CAP];
	public int head;
	public int count;

	public void push(double px, double py, double pz, boolean on, long tick) {
		powered = on;
		receivedTick = tick;
		x[head] = px;
		y[head] = py;
		z[head] = pz;
		head = (head + 1) % CAP;
		if (count < CAP) {
			count++;
		}
	}

	public double lastX() {
		return x[prev(0)];
	}

	public double lastY() {
		return y[prev(0)];
	}

	public double lastZ() {
		return z[prev(0)];
	}

	public int prev(int age) {
		int i = head - 1 - age;
		if (i < 0) {
			i += CAP;
		}
		return i;
	}
}
