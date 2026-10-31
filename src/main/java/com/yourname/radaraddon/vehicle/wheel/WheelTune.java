package com.yourname.radaraddon.vehicle.wheel;

/**
 * TU-1 车轮调校（履带 / 汽车轮胎的机械动力数值框，{@link WheelTuneBehaviour}）：四个档位 0..{@link #STEPS} → 物理系数。
 * 纯数据、不可变、无 MC 依赖（测试直接调）。顶层类。
 * <ul>
 *   <li>抓地 = 档位 / 20（下限 1 档 = 5%，默认 20 = 100%，满 50 = 250%）：乘到抓地上限与履带驱动牵引上；</li>
 *   <li>刹车力 = 档位 / 50（0%..100%，默认 50）：乘到刹车量（红石 0..15 → 0..1）上；</li>
 *   <li>悬挂硬度 = 档位 / 10（下限 2 档 = ×0.2，默认 10 = ×1，满 ×5）：乘到弹簧刚度上（阻尼按刚度现算，跟着走）；</li>
 *   <li>高度：履带 = 档位 px 整排下沉（{@code TrackAdjust.setRowDrop}，不经这里的物理）；汽车轮胎 = 弹簧预载
 *       档位 / 50 × {@link #PRELOAD_MAX} × 静下沉（m）。</li>
 * </ul>
 * 默认档位算出来正好 1.0 / 0（整数 / 整数），乘上去逐位不变。
 */
public final class WheelTune {
	public static final int STEPS = 50, MILESTONE = 10;
	public static final int GRIP = 0, BRAKE = 1, STIFF = 2, HEIGHT = 3, ROWS = 4;
	public static final int GRIP_DEFAULT = 20, BRAKE_DEFAULT = 50, STIFF_DEFAULT = 10, HEIGHT_DEFAULT = 0;
	/** 汽车胎预载上限：静下沉的 90%（满档时静载下轮子差一点伸满，留点回弹）。 */
	public static final double PRELOAD_MAX = 0.9;
	public static final WheelTune DEFAULT = new WheelTune(GRIP_DEFAULT, BRAKE_DEFAULT, STIFF_DEFAULT, HEIGHT_DEFAULT);

	private final int grip, brake, stiff, height;

	public WheelTune(int grip, int brake, int stiff, int height) {
		this.grip = clamp(grip);
		this.brake = clamp(brake);
		this.stiff = clamp(stiff);
		this.height = clamp(height);
	}

	public static int clamp(int step) {
		return Math.max(0, Math.min(STEPS, step));
	}

	/** 某一行（{@link #GRIP} / {@link #BRAKE} / {@link #STIFF} / {@link #HEIGHT}）的档位；认不出的行 = −1。 */
	public int step(int row) {
		return switch (row) {
			case GRIP -> grip;
			case BRAKE -> brake;
			case STIFF -> stiff;
			case HEIGHT -> height;
			default -> -1;
		};
	}

	/** 换掉某一行的档位（认不出的行原样返回）。 */
	public WheelTune with(int row, int step) {
		return switch (row) {
			case GRIP -> new WheelTune(step, brake, stiff, height);
			case BRAKE -> new WheelTune(grip, step, stiff, height);
			case STIFF -> new WheelTune(grip, brake, step, height);
			case HEIGHT -> new WheelTune(grip, brake, stiff, step);
			default -> this;
		};
	}

	public static int defaultStep(int row) {
		return DEFAULT.step(row);
	}

	public double grip() {
		return Math.max(1, grip) / 20.0;
	}

	public double brake() {
		return brake / 50.0;
	}

	public double stiff() {
		return Math.max(2, stiff) / 10.0;
	}

	public int height() {
		return height;
	}

	/** 汽车胎弹簧预载 m（弹簧力 = 刚度 × (压缩 + 预载)）：只给汽车胎，其余 0。{@code staticSag} = 静下沉 m（sag × 行程）。 */
	public double preload(WheelKind kind, double staticSag) {
		if (kind == null || !kind.isTire() || height == 0) return 0.0;
		return height / (double) STEPS * PRELOAD_MAX * Math.max(0.0, staticSag);
	}

	public boolean isDefault() {
		return grip == GRIP_DEFAULT && brake == BRAKE_DEFAULT && stiff == STIFF_DEFAULT && height == HEIGHT_DEFAULT;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof WheelTune t && t.grip == grip && t.brake == brake && t.stiff == stiff && t.height == height;
	}

	@Override
	public int hashCode() {
		return ((grip * 64 + brake) * 64 + stiff) * 64 + height;
	}

	@Override
	public String toString() {
		return "WheelTune[grip=" + grip + ", brake=" + brake + ", stiff=" + stiff + ", height=" + height + "]";
	}
}
