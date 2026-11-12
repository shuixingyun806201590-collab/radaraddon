package com.yourname.radaraddon.vehicle.wheel;

/**
 * TU-1 车轮调校（履带 / 汽车轮胎的机械动力数值框，{@link WheelTuneBehaviour}）：四个档位 0..{@link #STEPS} → 物理系数。
 * 纯数据、不可变、无 MC 依赖（测试直接调）。顶层类。
 * <ul>
 *   <li>抓地 = 档位 / 20（下限 1 档 = 5%，默认 20 = 100%，满 50 = 250%）：乘到抓地上限与履带驱动牵引上；</li>
 *   <li>刹车力 = 档位 / 50（0%..100%，默认 50）：乘到刹车量（红石 0..15 → 0..1）上；</li>
 *   <li>悬挂硬度 = 档位 / 10（下限 2 档 = ×0.2，默认 10 = ×1，满 ×5）：乘到弹簧刚度上（阻尼按刚度现算，跟着走）；</li>
 *   <li>高度（只汽车轮胎）：档位 = 轮子整组下移 px（0..50，用户 10-31「轮胎也要可以向下 50px」）→ 物理 extension = px / 16 m，
 *       画面同一个数（{@code CarTirePose.dropPx}）。履带没有这一行：负重轮上下移走扳手（TU-1 A′，量程不封顶）。</li>
 * </ul>
 * 默认档位算出来正好 1.0 / 0（整数 / 整数），乘上去逐位不变。
 * <p>
 * IB-1 另带一个不存盘、不进数值框的阻尼倍数 {@link #damp}（方块决定：大号交错负重轮叠的层数，{@link TrackPose#ibDamp}；默认 1.0，乘上去逐位不变）。
 */
public final class WheelTune {
	public static final int STEPS = 50, MILESTONE = 10;
	public static final int GRIP = 0, BRAKE = 1, STIFF = 2, HEIGHT = 3, ROWS = 4;
	public static final int GRIP_DEFAULT = 20, BRAKE_DEFAULT = 50, STIFF_DEFAULT = 10, HEIGHT_DEFAULT = 0;
	public static final WheelTune DEFAULT = new WheelTune(GRIP_DEFAULT, BRAKE_DEFAULT, STIFF_DEFAULT, HEIGHT_DEFAULT);

	private final int grip, brake, stiff, height;
	private final double damp;

	public WheelTune(int grip, int brake, int stiff, int height) {
		this(grip, brake, stiff, height, 1.0);
	}

	private WheelTune(int grip, int brake, int stiff, int height, double damp) {
		this.grip = clamp(grip);
		this.brake = clamp(brake);
		this.stiff = clamp(stiff);
		this.height = clamp(height);
		this.damp = damp;
	}

	/** IB-1 同一份档位、阻尼倍数换成 {@code d}（物理用，不存盘）。 */
	public WheelTune withDamp(double d) {
		return d == damp ? this : new WheelTune(grip, brake, stiff, height, d);
	}

	/** IB-1 阻尼倍数（默认 1.0）。 */
	public double damp() {
		return damp;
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
			case GRIP -> new WheelTune(step, brake, stiff, height, damp);
			case BRAKE -> new WheelTune(grip, step, stiff, height, damp);
			case STIFF -> new WheelTune(grip, brake, step, height, damp);
			case HEIGHT -> new WheelTune(grip, brake, stiff, step, damp);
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

	/** 轮子整组下移 px：只汽车轮胎（= 高度档位），其余 0。 */
	public double dropPx(WheelKind kind) {
		return kind != null && kind.isTire() ? height : 0.0;
	}

	public boolean isDefault() {
		return grip == GRIP_DEFAULT && brake == BRAKE_DEFAULT && stiff == STIFF_DEFAULT && height == HEIGHT_DEFAULT;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof WheelTune t && t.grip == grip && t.brake == brake && t.stiff == stiff && t.height == height && Double.compare(t.damp, damp) == 0;
	}

	@Override
	public int hashCode() {
		return (((grip * 64 + brake) * 64 + stiff) * 64 + height) * 31 + Double.hashCode(damp);
	}

	@Override
	public String toString() {
		return "WheelTune[grip=" + grip + ", brake=" + brake + ", stiff=" + stiff + ", height=" + height + (damp == 1.0 ? "" : ", damp=" + damp) + "]";
	}
}
