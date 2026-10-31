package com.yourname.radaraddon.network;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * WP-1 P3 每船批量视觉同步的编码 / 解码（纯 Java，只用 {@link ByteBuffer}，离线可往返单测）。
 * <p>
 * 包体：u16 条数 + 逐条（上限 {@link #MAX_ENTRIES}）。每条：
 * <pre>
 *  long  pos                       BlockPos.asLong()
 *  byte  flags                     bit0 contact, bit1 wantDown, bit2 shifting, bit3 gear段, bit4 ext段, bit5 hydro段, bit6 变速箱段, bit7 相位段
 *  short comp                      0.1 mm（±3.2767 m，饱和）
 *  short steer                     1e-4 rad（±3.2767 rad，饱和）
 *  short roll                      0.01 m/s（±327.67 m/s，饱和）
 *  [gear段]   ubyte gear, ubyte door     /255
 *  [ext段]    short ext                  1 mm（±32.767 m，饱和）
 *  [hydro段]  short hydro                1 mm
 *  [变速箱段] ubyte engine, ubyte load   /255；byte 档位（负 = 倒档，夹在 ±127）
 *  [相位段]   float phase                排尾格 TrackPlates 相位（块）
 * </pre>
 * 量化最大误差都小于对应同步阈值（{@code WheelBlockEntityBase.syncVisuals} 的 0.01 / 0.01 / 0.3 / 0.15 / 0.2，液气 0.03，变速箱 0.06 / 0.15）的 1/10。
 * 非有限值按 0 编码。解码不抛异常：条数越界 / 数据截断返回 {@code null}（调用方丢包并记日志）。
 */
public final class WheelVisualsCodec {
	/** 每包最多条数（编码端按区块分组后再切包；解码端越界丢整包）。 */
	public static final int MAX_ENTRIES = 256;

	public static final double COMP_SCALE = 10000.0, STEER_SCALE = 10000.0, ROLL_SCALE = 100.0, EXT_SCALE = 1000.0, HYDRO_SCALE = 1000.0,
			UNIT_SCALE = 255.0;

	static final int F_CONTACT = 1, F_WANT = 2, F_SHIFT = 4, F_GEAR = 8, F_EXT = 16, F_HYDRO = 32, F_BOX = 64, F_PHASE = 128;
	private static final int HEAD = 8 + 1 + 2 + 2 + 2;

	private WheelVisualsCodec() {}

	/** 一条编码后的字节数。 */
	public static int size(WheelVisualEntry e) {
		int n = HEAD;
		if (e.hasGear) n += 2;
		if (e.hasExt) n += 2;
		if (e.hasHydro) n += 2;
		if (e.hasGearbox) n += 3;
		if (e.hasPhase) n += 4;
		return n;
	}

	/** 整包字节数（含 u16 条数）。 */
	public static int size(List<WheelVisualEntry> entries) {
		int n = 2;
		for (WheelVisualEntry e : entries) n += size(e);
		return n;
	}

	/** 编码；条数超过 {@link #MAX_ENTRIES} 是调用方的错（抛 {@link IllegalArgumentException}）。 */
	public static void encode(List<WheelVisualEntry> entries, ByteBuffer out) {
		if (entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("too many wheel visual entries: " + entries.size());
		out.putShort((short) entries.size());
		for (WheelVisualEntry e : entries) {
			int flags = (e.contact ? F_CONTACT : 0) | (e.wantDown ? F_WANT : 0) | (e.shifting ? F_SHIFT : 0) | (e.hasGear ? F_GEAR : 0)
					| (e.hasExt ? F_EXT : 0) | (e.hasHydro ? F_HYDRO : 0) | (e.hasGearbox ? F_BOX : 0) | (e.hasPhase ? F_PHASE : 0);
			out.putLong(e.pos);
			out.put((byte) flags);
			out.putShort(quant(e.comp, COMP_SCALE));
			out.putShort(quant(e.steer, STEER_SCALE));
			out.putShort(quant(e.roll, ROLL_SCALE));
			if (e.hasGear) {
				out.put(unit(e.gear));
				out.put(unit(e.door));
			}
			if (e.hasExt) out.putShort(quant(e.ext, EXT_SCALE));
			if (e.hasHydro) out.putShort(quant(e.hydro, HYDRO_SCALE));
			if (e.hasGearbox) {
				out.put(unit(e.engine));
				out.put(unit(e.load));
				out.put((byte) Math.max(-127, Math.min(127, e.trackGear)));
			}
			if (e.hasPhase) out.putFloat(Float.isFinite(e.phase) ? e.phase : 0f);
		}
	}

	/**
	 * 解码；成功时读指针停在最后一条之后。条数 &gt; {@link #MAX_ENTRIES} 或数据截断返回 {@code null}。
	 */
	public static List<WheelVisualEntry> decode(ByteBuffer in) {
		if (in.remaining() < 2) return null;
		int n = in.getShort() & 0xFFFF;
		if (n > MAX_ENTRIES) return null;
		List<WheelVisualEntry> list = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			if (in.remaining() < HEAD) return null;
			WheelVisualEntry e = new WheelVisualEntry(in.getLong());
			int flags = in.get() & 0xFF;
			e.contact = (flags & F_CONTACT) != 0;
			e.wantDown = (flags & F_WANT) != 0;
			e.shifting = (flags & F_SHIFT) != 0;
			e.hasGear = (flags & F_GEAR) != 0;
			e.hasExt = (flags & F_EXT) != 0;
			e.hasHydro = (flags & F_HYDRO) != 0;
			e.hasGearbox = (flags & F_BOX) != 0;
			e.hasPhase = (flags & F_PHASE) != 0;
			e.comp = in.getShort() / COMP_SCALE;
			e.steer = in.getShort() / STEER_SCALE;
			e.roll = in.getShort() / ROLL_SCALE;
			int more = (e.hasGear ? 2 : 0) + (e.hasExt ? 2 : 0) + (e.hasHydro ? 2 : 0) + (e.hasGearbox ? 3 : 0) + (e.hasPhase ? 4 : 0);
			if (in.remaining() < more) return null;
			if (e.hasGear) {
				e.gear = (in.get() & 0xFF) / UNIT_SCALE;
				e.door = (in.get() & 0xFF) / UNIT_SCALE;
			}
			if (e.hasExt) e.ext = in.getShort() / EXT_SCALE;
			if (e.hasHydro) e.hydro = in.getShort() / HYDRO_SCALE;
			if (e.hasGearbox) {
				e.engine = (in.get() & 0xFF) / UNIT_SCALE;
				e.load = (in.get() & 0xFF) / UNIT_SCALE;
				e.trackGear = in.get();
			}
			if (e.hasPhase) {
				e.phase = in.getFloat();
				if (!Float.isFinite(e.phase)) e.hasPhase = false;
			}
			list.add(e);
		}
		return list;
	}

	/** 量化成 short（四舍五入，饱和，非有限值 = 0）。 */
	public static short quant(double v, double scale) {
		if (!Double.isFinite(v)) return 0;
		return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * scale)));
	}

	/** 0..1 量化成无符号字节（夹在 0..1，非有限值 = 0）。 */
	public static byte unit(double v) {
		if (!Double.isFinite(v)) return 0;
		return (byte) Math.round(Math.max(0.0, Math.min(1.0, v)) * UNIT_SCALE);
	}
}
