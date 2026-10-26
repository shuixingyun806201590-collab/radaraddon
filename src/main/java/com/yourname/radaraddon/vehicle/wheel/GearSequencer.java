package com.yourname.radaraddon.vehicle.wheel;

/**
 * 起落架收放时序：先开舱门 → 支柱收/放 → 关舱门。顶层类，纯 Java；服务端（物理）和客户端（动画）跑同一份。
 * <p>
 * {@code gear}：0 = 收起，1 = 放下锁定；{@code door}：0 = 关，1 = 全开。
 * 地面防收锁：机轮承重时调用方传 {@code wantDown = true}，收起指令不执行；收到一半又触地也会自动放下。
 */
public final class GearSequencer {
	public static final double DOOR_SECONDS = 0.6;

	private double gear = 1.0;
	private double door = 0.0;

	public GearSequencer() {}

	public GearSequencer(double gear, double door) {
		set(gear, door);
	}

	public void set(double gear, double door) {
		this.gear = Double.isFinite(gear) ? WheelTuning.clamp01(gear) : 1.0;
		this.door = Double.isFinite(door) ? WheelTuning.clamp01(door) : 0.0;
	}

	/** 推进 dt 秒。{@code gearSeconds ≤ 0} = 不可收放（恒放下）。 */
	public void step(double dt, boolean wantDown, double gearSeconds) {
		if (!(dt > 0)) return;
		if (!(gearSeconds > 0)) {
			gear = 1.0;
			door = 0.0;
			return;
		}
		double target = wantDown ? 1.0 : 0.0;
		if (gear != target) {
			if (door < 1.0) {
				door = Math.min(1.0, door + dt / DOOR_SECONDS);
			} else {
				double stepG = dt / gearSeconds;
				gear = target > gear ? Math.min(target, gear + stepG) : Math.max(target, gear - stepG);
			}
		} else if (door > 0.0) {
			door = Math.max(0.0, door - dt / DOOR_SECONDS);
		}
	}

	public double gear() { return gear; }

	public double door() { return door; }

	public boolean moving(boolean wantDown) { return gear != (wantDown ? 1.0 : 0.0) || door > 0.0; }
}
