package com.yourname.radaraddon.vehicle.wheel;

/** 一架飞机一个，主线程每刻推进一次。输入是按键，不接收客户端的速度或舵量。 */
public final class TaxiInputState {
	public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, MASK = 15;
	private static final double CENTER_RATE = 5.0;
	private double u, brake;
	private double targetSpeed = Double.NaN;

	public double steer() { return u * (0.35 + 0.65 * Math.abs(u)); }
	public double brake() { return brake; }
	public double targetSpeed() { return targetSpeed; }

	public void reset() {
		u = brake = 0;
		targetSpeed = Double.NaN;
	}

	public void step(boolean fwd, boolean back, boolean left, boolean right, double forwardSpeed, double dt) {
		if (!Double.isFinite(forwardSpeed) || !Double.isFinite(dt) || dt < 0) {
			reset();
			return;
		}
		int direction = left == right ? 0 : right ? 1 : -1;
		if (direction * u < 0) {
			// 换向跨过中点时只把剩余时间用于新方向，不能以回中速度越过中点。
			double toCenter = Math.abs(u) / CENTER_RATE;
			if (dt < toCenter) {
				u += direction * CENTER_RATE * dt;
			} else {
				u = direction * Math.min(1, WheelTuning.STEER_RATE * (dt - toCenter));
			}
		} else if (direction == 0) {
			u = Math.abs(u) <= CENTER_RATE * dt ? 0 : u - Math.copySign(CENTER_RATE * dt, u);
		} else {
			u = WheelTuning.clamp(u + direction * WheelTuning.STEER_RATE * dt, -1, 1);
		}

		if (back && !fwd && forwardSpeed > 0.4) {
			brake = brake == 0 ? 0.6 : Math.min(1.0, brake + dt); // 0.4 s 到满刹
			targetSpeed = Double.NaN;
			return;
		}
		brake = 0;
		if (fwd == back) {
			targetSpeed = Double.NaN;
		} else if (back) {
			targetSpeed = -3.5;
		} else {
			// 滑行中重新给油从当前速度接续，避免目标先归零导致反向制动。
			double start = targetSpeed >= 0 ? targetSpeed : Math.max(0, forwardSpeed);
			targetSpeed = Math.min(6.0, start + WheelTuning.DRIVE_ACCEL_DEFAULT * dt);
		}
	}
}
