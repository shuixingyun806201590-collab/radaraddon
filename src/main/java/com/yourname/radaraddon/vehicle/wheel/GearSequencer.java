package com.yourname.radaraddon.vehicle.wheel;

/**
 * 起落架收放时序：先开舱门 → 支柱收/放；收起后关舱门，放下后舱门保持打开。顶层类，纯 Java；
 * 服务端（物理）和客户端（动画）跑同一份。
 * <p>
 * {@code gear}：0 = 收起，1 = 放下锁定；{@code door}：0 = 关，1 = 全开。
 * 地面防收锁：机轮承重时调用方传 {@code wantDown = true}，收起指令不执行；收到一半又触地也会自动放下。
 */
public final class GearSequencer {
	public static final double DOOR_SECONDS = 0.6;

	private double gear = 1.0;
	private double door = 0.0;

	public GearSequencer() {}

	/** 放下状态的初始值：可收放的起落架舱门开着。 */
	public static GearSequencer deployed(boolean retractable) {
		return new GearSequencer(1.0, retractable ? 1.0 : 0.0);
	}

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
		} else if (wantDown) {
			// 放下后舱门保持打开：机轮压缩时会顶进舱里，关门必然穿模
			door = Math.min(1.0, door + dt / DOOR_SECONDS);
		} else {
			door = Math.max(0.0, door - dt / DOOR_SECONDS);
		}
	}

	public double gear() { return gear; }

	public double door() { return door; }

	public boolean moving(boolean wantDown) {
		return gear != (wantDown ? 1.0 : 0.0) || door != (wantDown ? 1.0 : 0.0);
	}

	/** 客户端纠偏：与服务端差得多（&gt;0.25）才跳，否则每次同步只拉近一部分，动画不跳帧。 */
	public void correctToward(double serverGear, double serverDoor, double fraction) {
		if (!Double.isFinite(serverGear) || !Double.isFinite(serverDoor)) return;
		if (Math.abs(serverGear - gear) > 0.25 || Math.abs(serverDoor - door) > 0.5) {
			set(serverGear, serverDoor);
			return;
		}
		double f = WheelTuning.clamp01(fraction);
		gear = WheelTuning.clamp01(gear + (serverGear - gear) * f);
		door = WheelTuning.clamp01(door + (serverDoor - door) * f);
	}
}
