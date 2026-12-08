package com.yourname.radaraddon.vs2;

/** One bounded diagnostic request; no Level, chunk, entity or native pointer crosses threads. */
public final class ShipVoxelReadback {
    final int x, y, z;
    final long targetShip;
    final long deadline = System.nanoTime() + 2_000_000_000L;
    volatile String result = "pending";
    ShipVoxelReadback(long targetShip, int x, int y, int z) { this.targetShip=targetShip; this.x=x; this.y=y; this.z=z; }
    public String result() { return result.equals("pending") && System.nanoTime()>deadline ? "expired-no-physics-result" : result; }
}
