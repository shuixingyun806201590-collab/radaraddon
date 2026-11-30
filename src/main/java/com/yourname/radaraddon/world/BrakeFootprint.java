package com.yourname.radaraddon.world;

/** The actual horizontal passenger box swept over the last part of the predicted route, capped to a 2×2 square. */
final class BrakeFootprint {
	private BrakeFootprint() {}

	static int select(long[] out, double startX, double startZ, double endX, double endZ,
			double minX, double maxX, double minZ, double maxZ) {
		int ex = chunk(endX), ez = chunk(endZ);
		out[0] = key(ex, ez);
		if (!(minX <= 0 && maxX >= 0 && minZ <= 0 && maxZ >= 0)) return 1;
		int x0 = chunk(Math.min(startX, endX) + minX), x1 = chunk(Math.max(startX, endX) + maxX);
		int z0 = chunk(Math.min(startZ, endZ) + minZ), z1 = chunk(Math.max(startZ, endZ) + maxZ);
		if ((long) x1 - x0 > 1 || (long) z1 - z0 > 1) return 1;
		int count = 1;
		for (int i = 0; i <= x1 - x0; i++) for (int j = 0; j <= z1 - z0; j++) {
			int x = x0 + i, z = z0 + j;
			if (x == ex && z == ez) continue;
			// The X and Z separating axes already overlap. Test the remaining axis perpendicular to the path.
			double dx = endX - startX, dz = endZ - startZ;
			double centerX = x * 16.0 + 8 - (minX + maxX) * .5;
			double centerZ = z * 16.0 + 8 - (minZ + maxZ) * .5;
			double cross = dx * (endZ - centerZ) - dz * (endX - centerX);
			if (Math.abs(cross) <= Math.abs(dx) * (8 + (maxZ - minZ) * .5) + Math.abs(dz) * (8 + (maxX - minX) * .5))
				out[count++] = key(x, z);
		}
		return count;
	}

	private static int chunk(double coordinate) { return (int) Math.floor(coordinate / 16); }
	private static long key(int x, int z) { return ((long) z << 32) | (x & 0xffffffffL); }
}
