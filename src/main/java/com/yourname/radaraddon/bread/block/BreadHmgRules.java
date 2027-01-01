package com.yourname.radaraddon.bread.block;

/**
 * Aim limits and reload counts for the mounted heavy machine gun. No Minecraft types, so the offline test can compile it.
 * Pitch is positive upward, unlike the player camera.
 */
public final class BreadHmgRules {
	public static final double YAW_MAX = 60;
	public static final double PITCH_DOWN = 32;
	public static final double PITCH_UP = 40;
	public static final int BELT = 150;
	public static final int RELOAD_TICKS = 60;
	public static final int TRIGGER_HOLD_TICKS = 10;
	/** Original muzzle height above the block bottom. Decompiled {@code fromY = y + 0.4}. */
	public static final double MUZZLE_Y = 0.4;
	public static final double MUZZLE_REACH = 1.6;

	public static final String[] MODELS = {"heavymachinegun", "heavymachinegun_2", "heavymachinegun_3",
        "heavymachinegunstandlow", "heavymachinegunstandhigh", "heavymachinegun_2standlow",
        "heavymachinegun_2standhigh", "heavymachinegun_3standlow", "heavymachinegun_3standhigh"};
    public static int kind(String id) {
        for(int i=0;i<MODELS.length;i++)if(MODELS[i].equals(id))return i;return 0;
    }
    public static boolean isStandId(String id) { return kind(id)>=3; }
    public static double seatHeight(int kind) { return kind>=3 && kind%2==0 ? 0.85 : 0.1; }
    private BreadHmgRules() {}

	public static double wrapYaw(double yaw) {
		double w = yaw % 360.0;
		if (w <= -180.0) w += 360.0;
		if (w > 180.0) w -= 360.0;
		return w;
	}

	public static double[] clampAim(double yawRel, double pitch) {
		double yaw = wrapYaw(yawRel);
		if (yaw > YAW_MAX) yaw = YAW_MAX;
		if (yaw < -YAW_MAX) yaw = -YAW_MAX;
		if (pitch > PITCH_UP) pitch = PITCH_UP;
		if (pitch < -PITCH_DOWN) pitch = -PITCH_DOWN;
		return new double[] { yaw, pitch };
	}

	/** Built-frame unit direction. facingYaw is {@code Direction.toYRot()} (north = 180). */
	public static double[] dir(float facingYaw, double yawRel, double pitch) {
		double yaw = Math.toRadians(facingYaw + yawRel);
		double p = Math.toRadians(pitch);
		double cp = Math.cos(p);
		return new double[] { -Math.sin(yaw) * cp, Math.sin(p), Math.cos(yaw) * cp };
	}

	/** Built-frame direction to aim relative to the block facing. */
	public static double[] relAim(double bx, double by, double bz, float facingYaw) {
		double horiz = Math.sqrt(bx * bx + bz * bz);
		double yaw = Math.toDegrees(Math.atan2(-bx, bz));
		double pitch = Math.toDegrees(Math.atan2(by, horiz));
		return new double[] { wrapYaw(yaw - facingYaw), pitch };
	}

	/**
	 * North-facing block-local pivots in MODELS order; stand models pivot at their support joint.
	 * BreadHmgRenderer turns the gun half about this point, so the muzzle and the spent case are turned about it too.
	 */
	public static final double[][] PIVOT = { { 9.82769 / 16.0, 9.0 / 16.0, 0.5 }, { 10.0 / 16.0, 6.75 / 16.0, 0.5 }, { 8.375 / 16.0, 8.5 / 16.0, 0.5 },
        {0.5,5/16.0,13/16.0}, {0.5,17/16.0,13/16.0},
        {0.5,5/16.0,11/16.0}, {0.5,17/16.0,11/16.0},
        {0.5,5/16.0,13/16.0}, {0.5,17/16.0,13/16.0} };
    public static final double[][] BARREL = {
        {.5,8.5/16,-1},{.5,8.5/16,-1},{.5,8.5/16,-1},
        {.5,7.5/16,-1},{.5,19.5/16,-1},{.5,8.5/16,-1},{.5,20.5/16,-1},
        {7.9/16,8.0/16,-15.6/16},{7.9/16,20.0/16,-15.6/16}
    };
	/** Barrel axis at zero aim, facing north, block-local: the three *_gun.json barrels end at z = -16 px on x = 8, y = 8.5 px. */
	public static final double BARREL_X = 0.5, BARREL_Y = 8.5 / 16.0, BARREL_TIP_Z = -1.0;
	/** The muzzle point sits this far in front of the drawn barrel end. */
	public static final double MUZZLE_AHEAD = 0.05;

	/** BreadHmgRenderer's yaw turn of the gun (degrees about +Y): the drawn barrel then points along {@link #dir}. */
	public static double renderFace(float facingYaw, double aimYaw) {
		return 180.0 - facingYaw - aimYaw;
	}

	/**
	 * Matches the renderer: pitch and yaw about the gun pivot, then the fixed stand's block-facing turn.
	 * The first three models retain their historical single combined turn.
	 * Returned relative to the block's bottom centre.
	 */
	public static double[] gunPoint(int kind, float facingYaw, double aimYaw, double aimPitch, double px, double py, double pz) {
		double[] c = PIVOT[Math.max(0, Math.min(PIVOT.length - 1, kind))];
		double x = px - c[0], y = py - c[1], z = pz - c[2];
		double p = Math.toRadians(aimPitch);
		double y1 = y * Math.cos(p) - z * Math.sin(p), z1 = y * Math.sin(p) + z * Math.cos(p);
		double f = Math.toRadians(kind>=3 ? -aimYaw : renderFace(facingYaw, aimYaw));
		double x2 = x * Math.cos(f) + z1 * Math.sin(f), z2 = -x * Math.sin(f) + z1 * Math.cos(f);
		double rx=c[0]+x2-.5, rz=c[2]+z2-.5;
        if(kind>=3) {
            double base=Math.toRadians(renderFace(facingYaw,0));
            return new double[]{rx*Math.cos(base)+rz*Math.sin(base),c[1]+y1,-rx*Math.sin(base)+rz*Math.cos(base)};
        }
        return new double[] {rx,c[1]+y1,rz};
	}

	/** Muzzle relative to the block's bottom centre: just in front of the drawn barrel end, for any aim. */
	public static double[] muzzleBuilt(int kind, float facingYaw, double aimYaw, double aimPitch) {
		double[] b=BARREL[Math.max(0,Math.min(BARREL.length-1,kind))];
        return gunPoint(kind, facingYaw, aimYaw, aimPitch, b[0], b[1], b[2] - MUZZLE_AHEAD);
	}

	public static double[] muzzleBuilt(float facingYaw, double aimYaw, double aimPitch) {
		return muzzleBuilt(0, facingYaw, aimYaw, aimPitch);
	}

	/** BREAD-HMG-2 card 3.3: spent case {x, y, z} off the block's bottom centre (receiver, right side), then {vx, vy, vz} out to the right. */
	public static double[] ejectBuilt(int kind, float facingYaw, double aimYaw, double aimPitch) {
		double[] c = PIVOT[Math.max(0, Math.min(PIVOT.length - 1, kind))];
		double[] at = gunPoint(kind, facingYaw, aimYaw, aimPitch, c[0] + EJECT_SIDE, c[1] + 0.05, c[2] - EJECT_BACK);
		double f = Math.toRadians(renderFace(facingYaw, aimYaw));
		double rx = Math.cos(f), rz = -Math.sin(f);
		return new double[] { at[0], at[1], at[2], rx * EJECT_SPEED, EJECT_UP, rz * EJECT_SPEED };
	}

	public static final double EJECT_BACK = 0.1, EJECT_SIDE = 0.2, EJECT_SPEED = 0.15, EJECT_UP = 0.12;

	/** Distance along unit {@code u} from {@code o} to where the ray leaves the box; 0 when it misses the box. */
	public static double exitDistance(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
			double ox, double oy, double oz, double ux, double uy, double uz) {
		double[] o = { ox, oy, oz }, d = { ux, uy, uz }, lo = { minX, minY, minZ }, hi = { maxX, maxY, maxZ };
		double near = 0.0, far = Double.POSITIVE_INFINITY;
		for (int i = 0; i < 3; i++) {
			if (Math.abs(d[i]) < 1.0E-12) {
				if (o[i] < lo[i] || o[i] > hi[i]) return 0.0;
				continue;
			}
			double t1 = (lo[i] - o[i]) / d[i], t2 = (hi[i] - o[i]) / d[i];
			near = Math.max(near, Math.min(t1, t2));
			far = Math.min(far, Math.max(t1, t2));
		}
		return far >= near && Double.isFinite(far) ? far : 0.0;
	}

	/** One available full box loads 150 rounds only into an empty belt. Counts are boxes. */
    public static int reloadTake(int belt, int inGun, int inPlayer) {
        return belt<=0 && (inGun>0 || inPlayer>0) ? BELT : 0;
    }

	public static boolean mayFire(boolean redstone, boolean triggerHeld, int belt, boolean reloading, boolean hasOperator) {
		return belt > 0 && !reloading && (hasOperator ? triggerHeld : redstone);
	}

	static boolean cooled(long now, long last, int interval) {
		return last == Long.MIN_VALUE || (now >= last && now - last >= Math.max(1, interval));
	}
}
