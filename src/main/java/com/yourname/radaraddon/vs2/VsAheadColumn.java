package com.yourname.radaraddon.vs2;

/**
 * VSPEED-2: what was worked out for one column: the sections from `low` up to the world's top. Those from `firstEmpty`
 * up hold nothing; of those under it, dense[section - low] holds 4096 kinds (0 air, 1 solid, 2 water, 3 lava; x + 16 * z
 * + 256 * y), or one kind when the array has one entry, or is null where the section is not given at all. `failed`: the
 * generator could not be asked.
 */
public final class VsAheadColumn {
	public static final byte AIR = 0, SOLID = 1, WATER = 2, LAVA = 3;
	public final int cx, cz, low, firstEmpty;
	public final byte[][] dense;
	public final boolean failed;
	public final long nanos;
    public long readyNs;
    public long fillNs, classifyNs;
    public VsAheadPrepared prepared;
    public long prepareNs;

	public VsAheadColumn(int cx, int cz, int low, int firstEmpty, byte[][] dense, boolean failed, long nanos) {
		this.cx = cx;
		this.cz = cz;
		this.low = low;
		this.firstEmpty = firstEmpty;
		this.dense = dense;
		this.failed = failed;
		this.nanos = nanos;
        this.readyNs = System.nanoTime();
	}
}
