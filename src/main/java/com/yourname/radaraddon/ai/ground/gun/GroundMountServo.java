package com.yourname.radaraddon.ai.ground.gun;

/**
 * GV-9: lays a CBC cannon mount (TAOV structure turret) on yaw / pitch commands through its yaw / pitch interface speeds, the way TAOV's own
 * cannon controller does (speed = clamp(-100 · error / 20, ±100)), but closed on the bore GV-3 reads back from the gun and with the
 * direction of each axis learned on the fly: TAOV / CBC angle and speed sign conventions are not used at all. If three moving ticks in a
 * row turn the axis against its command, that axis's sign flips (logged by the caller). Pure Java, top-level class.
 */
public final class GroundMountServo {
	static final double GAIN = 100.0 / 20.0, MAX = 100.0, MIN_MOVE_DEG = 0.02;
	static final int FLIP_AFTER = 3;

	double cmdYaw = Double.NaN, cmdPitch = Double.NaN;
	final double[] sign = {1.0, 1.0};
	private final double[] lastRaw = new double[2];
	private final double[] lastMeas = {Double.NaN, Double.NaN};
	private final int[] wrong = new int[2];
	int flips;

	/** Speeds {yaw, pitch} for this tick from the measured bore angles (ship frame, degrees); zero when there is no command. */
	public double[] step(double measYaw, double measPitch) {
		double[] out = new double[2];
		double[] meas = {measYaw, measPitch};
		double[] cmd = {cmdYaw, cmdPitch};
		for (int a = 0; a < 2; a++) {
			if (!Double.isNaN(lastMeas[a]) && Math.abs(lastRaw[a]) > 1.0) {
				double d = GroundGunFrame.wrap(meas[a] - lastMeas[a]);
				if (Math.abs(d) > MIN_MOVE_DEG) {
					if (d * lastRaw[a] < 0) {
						if (++wrong[a] >= FLIP_AFTER) {
							sign[a] = -sign[a];
							wrong[a] = 0;
							flips++;
						}
					} else {
						wrong[a] = 0;
					}
				}
			}
			lastMeas[a] = meas[a];
			double raw = Double.isNaN(cmd[a]) ? 0.0 : Math.max(-MAX, Math.min(MAX, GAIN * GroundGunFrame.wrap(cmd[a] - meas[a])));
			lastRaw[a] = raw;
			out[a] = sign[a] * raw;
		}
		return out;
	}
}
