package com.yourname.radaraddon.vehicle.wheel;

/** VsWheelInducer 的主线程滑行输入与逐轮合并。无包时不介入原车轮控制。 */
public final class TaxiControl {
	private static final int HOLD_TICKS = 12;
	private final TaxiInputState state = new TaxiInputState();
	private long hudTaxiUntil = Long.MIN_VALUE;
	private long lastStep = Long.MIN_VALUE;
	private int flags;
	private boolean steering;

	public boolean fresh(long tick) {
		return tick < hudTaxiUntil && tick >= hudTaxiUntil - HOLD_TICKS;
	}

	public void input(int keys, long tick) {
		if (!fresh(tick)) clear();
		flags = keys;
		hudTaxiUntil = tick + HOLD_TICKS;
	}

	public void clear() {
		hudTaxiUntil = Long.MIN_VALUE;
		flags = 0;
		steering = false;
		state.reset();
		lastStep = Long.MIN_VALUE;
	}

	/** 上一物理步没有放下并承重的起落架时，地速为 NaN。每船每刻至多积分一次。 */
	public void tick(long tick, double forwardSpeed, boolean retract) {
		if (!fresh(tick) || retract || !Double.isFinite(forwardSpeed)) {
			clear();
			return;
		}
		if (lastStep == tick) return;
		lastStep = tick;
		// 回中最后一刻也给求解器明确的零舵量，然后交回红石。
		steering = state.steer() != 0 || (flags & (TaxiInputState.LEFT | TaxiInputState.RIGHT)) != 0;
		if (flags == 0 && !steering) {
			clear();
			return;
		}
		state.step((flags & TaxiInputState.FORWARD) != 0, (flags & TaxiInputState.BACK) != 0,
				(flags & TaxiInputState.LEFT) != 0, (flags & TaxiInputState.RIGHT) != 0, forwardSpeed, 0.05);
	}

	/** 仅给起落架调用。纵向方向键优先于 Create，松开后还给轴；任意刹车都切断推进，包括不可刹的前轮。 */
	public WheelCommand merge(WheelCommand base) {
		double brake = Math.max(base.brake(), state.brake());
		boolean drive = base.deployed() >= 1 && Double.isFinite(state.targetSpeed());
		boolean steer = steering && base.deployed() >= 1 && !base.castering();
		if (!drive && !steer && brake == base.brake() && !(brake > 0 && base.driving())) return base;
		double speed = brake > 0 ? Double.NaN : drive ? state.targetSpeed() : base.driveSpeed();
		return new WheelCommand(brake, steer ? state.steer() : base.steer(), base.deployed(), speed,
				drive ? WheelTuning.DRIVE_ACCEL_DEFAULT : base.driveAccel(), base.extension(), base.caster(),
				steer ? base.track() | WheelCommand.TAXI_STEER : base.track());
	}
}
