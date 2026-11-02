package com.yourname.radaraddon.ai.ground.gun;

/** GV-11：一辆坦克炮塔装配体方块在世界里的中心（{@link GroundTurretArmor} 每刻最多算一次）、是否属于火炮、所属装配体与局部坐标、整体包围盒。顶层数据类。 */
public final class GroundTurretArmorShape {
	public long tick = Long.MIN_VALUE;
	public int n;
	public double[] x = new double[64], y = new double[64], z = new double[64];
	public boolean[] gun = new boolean[64];
	/** Per block: which turret part (contraption entity) it belongs to and its contraption-local position (for the face normal). */
	public Object[] part = new Object[64];
	public long[] local = new long[64];
	public double minX, minY, minZ, maxX, maxY, maxZ;

	void add(double px, double py, double pz, boolean isGun, Object owner, long localPos) {
		if (n == x.length) {
			x = java.util.Arrays.copyOf(x, n * 2);
			y = java.util.Arrays.copyOf(y, n * 2);
			z = java.util.Arrays.copyOf(z, n * 2);
			gun = java.util.Arrays.copyOf(gun, n * 2);
			part = java.util.Arrays.copyOf(part, n * 2);
			local = java.util.Arrays.copyOf(local, n * 2);
		}
		if (n == 0) {
			minX = maxX = px;
			minY = maxY = py;
			minZ = maxZ = pz;
		} else {
			minX = Math.min(minX, px);
			minY = Math.min(minY, py);
			minZ = Math.min(minZ, pz);
			maxX = Math.max(maxX, px);
			maxY = Math.max(maxY, py);
			maxZ = Math.max(maxZ, pz);
		}
		x[n] = px;
		y[n] = py;
		z[n] = pz;
		gun[n] = isGun;
		part[n] = owner;
		local[n] = localPos;
		n++;
	}
}
