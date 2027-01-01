package com.yourname.radaraddon.dhground.client;

final class DhGroundRetireFence {
	long sync;
	int refs;
	boolean ready;
	long lastBusyFrame = Long.MIN_VALUE;
	DhGroundRetireFence(long sync) { this.sync=sync; }
	void release() {
		if (--refs == 0 && sync != 0) {
			long retiredSync=sync;
			sync=0;
			try { org.lwjgl.opengl.GL32.glDeleteSync(retiredSync); }
			catch (RuntimeException ex) { DhGroundMesh.retirementError(ex); }
		}
	}
}
