package com.yourname.radaraddon.network;

/**
 * WP-1 P3 一格车轮 / 履带 / 起落架的高频视觉状态（{@link WheelVisualsCodec} 的编码对象，{@link WheelVisualsPacket} 的数据）。
 * 顶层纯 Java 数据类（网络字段所需类型不嵌套）；字段值是调用方的真实值，量化只在编码 / 解码时发生。
 * 可选段由 {@code has*} 决定在不在：不在的段解码后保持默认值，客户端不会去碰对应字段。
 */
public final class WheelVisualEntry {
	/** 方块坐标 {@code BlockPos.asLong()}（船上是船坞坐标）。 */
	public long pos;
	public boolean contact, wantDown = true, shifting;
	public boolean hasGear, hasExt, hasHydro, hasGearbox, hasPhase;
	/** 减震压缩 m、转向角 rad、滚速 m/s。 */
	public double comp, steer, roll;
	/** 起落架放下程度 / 舱门 0..1（{@link #hasGear}）。 */
	public double gear, door;
	/** 支柱加长当前值 m（{@link #hasExt}）、液气升高 m（{@link #hasHydro}）。 */
	public double ext, hydro;
	/** 履带排尾格变速箱：发动机转速比 / 负荷 0..1、档位（负 = 倒档；{@link #hasGearbox}）。 */
	public double engine, load;
	public int trackGear;
	/** 履带排尾格板相位（块；{@link #hasPhase}）。 */
	public float phase;

	public WheelVisualEntry() {}

	public WheelVisualEntry(long pos) {
		this.pos = pos;
	}
}
