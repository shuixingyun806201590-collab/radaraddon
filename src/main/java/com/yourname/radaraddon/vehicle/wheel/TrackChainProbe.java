package com.yourname.radaraddon.vehicle.wheel;

import java.util.List;

/**
 * TR-5 链条是实物：地形高度探针 = 方块与地上链条（{@link TrackChainLayer}）取较高者（纯 Java，顶层类；离线仿真 / 游戏服务端同一份）。
 * 履带格的地形条带用它采样（{@code TrackBlockEntity.groundProbe}），光负重轮 / 履带压上甩掉的链条被顶起；断带一边铺一边开时，
 * 这一排压在自己铺下的链条上（= 原来的履带接地高度），开出链条就是光负重轮。链条四边带 {@link #MARGIN} 宽的斜边（见 {@link TrackChainLayer#top}）。
 */
public final class TrackChainProbe implements WheelHeightProbe {
	/** 物理采样时链条四边斜边宽 m（≈ 台阶辅助坡度；原地转向 1 tick 内履带横着挪约 0.1 m，横着上链条边不是突然一个台阶）。 */
	public static final double MARGIN = 0.25;

	/** 斜边每 1 m/s 横向速度再加宽多少 m（两个采样周期：地形条带 20 Hz 重采、物理拿到时已过一周期）。 */
	public static final double RAMP_PER_SPEED = 0.1;

	private final WheelHeightProbe base;
	private final TrackChainLayer[] layers;
	private final double ramp;

	public TrackChainProbe(WheelHeightProbe base, TrackChainLayer[] layers) {
		this(base, layers, MARGIN);
	}

	/** {@code ramp} = 链条四边斜边宽 m（{@link #ramp(double)}）。 */
	public TrackChainProbe(WheelHeightProbe base, TrackChainLayer[] layers, double ramp) {
		this.base = base;
		this.layers = layers;
		this.ramp = Double.isFinite(ramp) ? Math.max(MARGIN, ramp) : MARGIN;
	}

	/** 没有链条 → 原探针；否则包一层（斜边 {@link #MARGIN}）。 */
	public static WheelHeightProbe wrap(WheelHeightProbe base, List<TrackChainLayer> layers) {
		return wrap(base, layers, MARGIN);
	}

	/** 同上，斜边宽 {@code ramp} m。 */
	public static WheelHeightProbe wrap(WheelHeightProbe base, List<TrackChainLayer> layers, double ramp) {
		if (layers == null || layers.isEmpty()) return base;
		return new TrackChainProbe(base, layers.toArray(new TrackChainLayer[0]), ramp);
	}

	/**
	 * 这一格的斜边宽 m：{@link #MARGIN} + 横向速度 × {@link #RAMP_PER_SPEED}。原地转向时排两头横着扫过链条（重型 1.2 rad/s、离转心 3 m ≈ 4 m/s，
	 * 一个采样周期挪 0.2 m），条带又按横向无限宽算：斜边按横向速度加宽，扫上链条前就顺着斜边抬起来，不先压进去。
	 */
	public static double ramp(double lateralSpeed) {
		return MARGIN + (Double.isFinite(lateralSpeed) ? Math.abs(lateralSpeed) : 0.0) * RAMP_PER_SPEED;
	}

	@Override
	public double top(double x, double z, double yTop, double yBottom) {
		double g = base == null ? Double.NaN : base.top(x, z, yTop, yBottom);
		for (TrackChainLayer l : layers) {
			if (l == null) continue;
			double c = l.topPending(x, z, ramp);
			if (c <= yTop && c >= yBottom && !(c <= g)) g = c;
		}
		return g;
	}
}
