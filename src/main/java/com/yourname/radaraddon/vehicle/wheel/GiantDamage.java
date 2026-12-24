package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.Arrays;

/**
 * GT-1 R1 巨型履带损伤（用户 11-14「这些也要加上我们之前一样的履带损坏」：规则同 TR-4 / TR-5 / TR-6 H；顶层类，主动轮主块
 * {@link GiantSprocketBlockEntity} 持有，服务端权威、整份 NBT 同步给客户端画）。
 * <ul>
 *   <li>履带板按块记、跟着履带转（同 {@link TrackPlates}）：块数 {@link #plateCount}（同渲染：max(4, round(静载环长 / 节距))），第 k 块占静载环带
 *       弧长 [(相位 + k), (相位 + k + 1)) × 节距（画面上按当前环长同比伸缩）；履带相对车身走 → 相位按负重轮滚动线速度积分（{@link #advance}）；</li>
 *   <li>命中点（侧视，画面坐标 px：z 沿履带、y 向上）→ {@link #partAt}：离环带中心线 {@link #BELT_BAND} px 以内 = 履带板；落在轮缘圆里 = 那只轮；
 *       打在悬挂上 = 该支柱；别处（部件方块角上）= 履带板；</li>
 *   <li>板：离销近两块分伤（{@link TrackPlates#spread}），分完各自再波及前后一块 {@link TrackPlates#SPLASH}；轮：各一份耐久；</li>
 *   <li>巨型更耐打：板伤 ÷ {@link #PLATE_TOUGH}、轮伤 ÷ {@link #WHEEL_TOUGH}（大口径穿甲同一块板 2 发断、同一只轮 3 发打坏；机炮板心 6 发）；</li>
 *   <li>后果同 {@link TrackDamage#flags}：板打到 0 / 主动轮或诱导轮打坏（断口在那只轮的弧上，{@link TrackDamage#breakOnWheel}）= 断带
 *       （{@link TrackDamage#BROKEN}：全条不驱动、不刹车，另一侧按 {@code TRACK_LIMP} 跛行），车再走 {@link #THROW_AFTER} m 整条甩到地上
 *       （{@link TrackDamage#OFF}：光负重轮）；负重轮打坏 = 那只不承重（画面上拿掉、环带不再绕它）；主动轮打坏 = 不驱动。</li>
 * </ul>
 */
public final class GiantDamage {
	/** 巨型板 / 轮耐打倍数（伤害除以它）。 */
	public static final double PLATE_TOUGH = 2.0, WHEEL_TOUGH = 3.0;
	/** 断带以后车再走这么多 m 整条甩掉。 */
	public static final double THROW_AFTER = 3.0;
	/** 离环带中心线多少 px 以内算打在履带板上（板厚 4 + 齿）。 */
	public static final double BELT_BAND = 3.5;
	/** {@link #partAt}：打在履带板上（否则 = 部件序号）。 */
	public static final int BELT = -1;

	private int state = TrackDamage.OK;
	/** 各部件耐久（按摆法序号；悬挂独立耐久，沿用原槽位）。 */
	private double[] wheel = new double[0];
	/** 对应的部件根格（摆法变了按根格把耐久挪过去）。 */
	private BlockPos[] roots = new BlockPos[0];
	/** 各块板耐久。 */
	private double[] plate = new double[0];
	/** 板相位（块，[0, n)）。 */
	private double phase;
	/** 断带以后车又走了多少 m。 */
	private double rolled;

	// Client-only clocks, not saved. Never replay destruction on first tracking or layout replacement.
	private long[] lostAt = new long[0];
	private long beltAt = Long.MIN_VALUE;
	public double lossAge(int i, long now, float partial) {
		long at = i < 0 ? beltAt : i < lostAt.length ? lostAt[i] : Long.MIN_VALUE;
		return at == Long.MIN_VALUE || now < at ? 1000 : now - at + partial;
	}

	public void sync(CompoundTag t, @Nullable GiantLayout layout, long tick) {
		double[] previous = wheel;
		int prevState = state;
		load(t, layout);
		boolean fresh = tick == Long.MIN_VALUE || previous.length != wheel.length || lostAt.length != wheel.length;
		if (fresh) {
			lostAt = new long[wheel.length];
			Arrays.fill(lostAt, Long.MIN_VALUE);
		} else {
			for (int i = 0; i < wheel.length; i++) {
				if (wheel[i] > 0) lostAt[i] = Long.MIN_VALUE;
				else if (previous[i] > 0) lostAt[i] = tick;
			}
		}
		if (fresh || state != TrackDamage.BROKEN) beltAt = Long.MIN_VALUE;
		else if (prevState == TrackDamage.OK) beltAt = tick;
	}

	public static int plateCount(double loopLen) {
		return Math.max(4, (int) Math.round(loopLen / GiantGeom.PITCH));
	}

	public int state() { return state; }
	public double phase() { return phase; }
	public int plates() { return plate.length; }
	public double plateHp(int k) { return k >= 0 && k < plate.length ? plate[k] : TrackDamage.FULL; }
	public double wheelHp(int i) { return i >= 0 && i < wheel.length ? wheel[i] : TrackDamage.FULL; }
	public boolean wheelGone(int i) { return !(wheelHp(i) > 0); }

	/** 摆法 / 静载环长变了：耐久按根格挪到新序号（新部件 = 满），板按比例换到新块数（同号取伤重的）。 */
	public void fit(@Nullable GiantLayout l, double restLen) {
		if (l == null) return;
		double[] w = new double[l.size()];
		for (int i = 0; i < w.length; i++) {
			w[i] = TrackDamage.FULL;
			for (int j = 0; j < roots.length; j++) if (roots[j].equals(l.roots[i]) && j < wheel.length) w[i] = wheel[j];
		}
		wheel = w;
		roots = Arrays.copyOf(l.roots, l.roots.length);
		int n = plateCount(restLen);
		if (n != plate.length) {
			double[] p = new double[n];
			Arrays.fill(p, TrackDamage.FULL);
			for (int k = 0; k < plate.length; k++) {
				int m = (int) Math.min(n - 1, Math.floor(k * (double) n / plate.length));
				p[m] = Math.min(p[m], plate[k]);
			}
			phase = plate.length > 0 ? TrackPlates.wrap(phase * n / plate.length, n) : 0.0;
			plate = p;
		}
	}

	/**
	 * 侧视命中点 (y, z)（画面坐标 px）打在什么上：{@link #BELT} 或部件序号（含独立悬挂）。{@code loop} = 静载环带（null = 没环带：只认轮子）。
	 * 履带已甩掉 / 打在履带板带外的部件方块角上时：没打着轮子 = {@link #BELT}（由调用方决定还算不算）。
	 */
	public int partAt(GiantLayout l, @Nullable TrackLoop loop, double y, double z) {
		if (loop != null && state != TrackDamage.OFF && beltDist(loop, y, z) <= BELT_BAND) return BELT;
		for (int i = 0; i < l.size(); i++) {
			GiantKind k = l.kinds[i];
			if (!k.wheel() || wheelGone(i)) continue;
			double cz = (l.along[i] + k.along / 2.0) * 16.0, cy = (l.y[i] + k.up / 2.0) * 16.0;
			if (Math.hypot(z - cz, y - cy) <= k.rimR() + 0.5) return i;
		}
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] != GiantKind.SUSP) continue;
			if (z < l.along[i] * 16.0 || z > (l.along[i] + GiantKind.SUSP.along) * 16.0 || y < l.y[i] * 16.0 || y > (l.y[i] + GiantKind.SUSP.up) * 16.0) continue;
			if (!wheelGone(i)) return i;
		}
		return BELT;
	}

	/** 悬挂 {@code i} 下面那只负重轮的序号（没有 = −1）。 */
	public static int roadUnder(GiantLayout l, int i) {
		for (int j = 0; j < l.size(); j++) {
			if (l.kinds[j] == GiantKind.ROAD && l.along[j] == l.along[i] && l.y[j] + GiantKind.ROAD.up == l.y[i]) return j;
		}
		return -1;
	}

	/** 离环带中心线的距离 px。 */
	public static double beltDist(TrackLoop loop, double y, double z) {
		double[] pt = new double[4];
		loop.point(TrackPlates.nearestArc(loop, y, z), pt);
		return Math.hypot(pt[0] - y, pt[1] - z);
	}

	/** 弧长 s 处的板坐标（整数 = 板心，同 {@link TrackPlates#spread}）。 */
	private double coord(TrackLoop loop, double s) {
		int n = plate.length;
		return TrackPlates.wrap(s / (loop.length / n) - phase - 0.5, n);
	}

	/**
	 * 一发打在履带板上（已除过 {@link #PLATE_TOUGH}）：环带最近处那块（离销近两块分伤）+ 前后各波及。一发就够断一块的不分伤。
	 * 返回这一发打到 0 的那块（没有 = −1）。
	 */
	public int plateHit(TrackLoop loop, double y, double z, double dmg) {
		int n = plate.length;
		if (n == 0 || !(dmg > 0)) return -1;
		int[] idx = new int[2];
		double[] w = new double[2];
		TrackPlates.spread(coord(loop, TrackPlates.nearestArc(loop, y, z)), n, idx, w);
		if (dmg >= TrackDamage.FULL) {
			w[0] = 1.0;
			w[1] = 0.0;
		}
		double[] got = new double[n];
		for (int i = 0; i < 2; i++) {
			double d = dmg * w[i];
			if (!(d > 0)) continue;
			got[idx[i]] += d;
			got[(idx[i] + n - 1) % n] += d * TrackPlates.SPLASH;
			got[(idx[i] + 1) % n] += d * TrackPlates.SPLASH;
		}
		int dead = -1;
		double most = 0.0;
		for (int k = 0; k < n; k++) {
			double d = got[k], before = plate[k];
			if (!(d > 0) || !(before > 0)) continue;
			plate[k] = Math.max(0.0, before - d);
			if (before <= d && d > most) {
				most = d;
				dead = k;
			}
		}
		return dead;
	}

	/** 断口落在弧长 s 那块板上（端轮打坏时断在它的弧上）。 */
	public void killPlateAt(TrackLoop loop, double s) {
		int n = plate.length;
		if (n == 0) return;
		plate[(int) TrackPlates.wrap(Math.floor(coord(loop, s) + 0.5), n)] = 0.0;
	}

	/** 部件 {@code i} 挨一发（已除过 {@link #WHEEL_TOUGH}）；返回这一发打坏了它。 */
	public boolean wheelHit(int i, double dmg) {
		if (i < 0 || i >= wheel.length || !(wheel[i] > 0) || !(dmg > 0)) return false;
		wheel[i] = Math.max(0.0, wheel[i] - dmg);
		return !(wheel[i] > 0);
	}

	/** 断带（只从完好断；断了 / 甩掉的不变）。 */
	public boolean breakBelt() {
		if (state != TrackDamage.OK) return false;
		state = TrackDamage.BROKEN;
		rolled = 0.0;
		return true;
	}

	/** 完好的履带相对车身走了 {@code meters}（前进为正）：相位跟着走（静载节距）。断了 / 甩掉的不转。 */
	public void advance(double meters, double restLen) {
		int n = plate.length;
		if (state != TrackDamage.OK || n == 0 || !Double.isFinite(meters) || !(restLen > 0)) return;
		phase = TrackPlates.wrap(phase + meters * 16.0 / (restLen / n), n);
	}

	/** 断带后车走了 {@code meters}：攒够 {@link #THROW_AFTER} m → 整条甩掉（{@link TrackDamage#OFF}），返回 true（这一下甩掉的）。 */
	public boolean roll(double meters) {
		if (state != TrackDamage.BROKEN || !Double.isFinite(meters)) return false;
		rolled += Math.abs(meters);
		if (rolled < THROW_AFTER) return false;
		state = TrackDamage.OFF;
		return true;
	}

	/** 交给负重轮 {@code i} 的物理损伤标志（同 {@link TrackDamage#flags}：任一主动轮坏了 = 不驱动）。 */
	public int roadFlags(GiantLayout l, int i) {
		boolean sprocketDead = false;
		for (int j = 0; j < l.size(); j++) if (l.kinds[j] == GiantKind.SPROCKET && wheelGone(j)) sprocketDead = true;
		int flags = TrackDamage.flags(state, sprocketDead, wheelHp(i), false);
		int strut = suspension(l, i);
		if (strut >= 0 && wheelGone(strut)) flags |= WheelCommand.GIANT_COLLAPSED | WheelCommand.TRACK_NO_DRIVE;
		if (wheelHp(i) <= TrackDamage.FULL * 0.5 || strut >= 0 && wheelHp(strut) <= TrackDamage.FULL * 0.5)
			flags |= WheelCommand.GIANT_WORN;
		return flags;
	}

	public static int suspension(GiantLayout l, int road) {
		for (int j = 0; j < l.size(); j++) if (l.kinds[j] == GiantKind.SUSP && l.along[j] == l.along[road]
				&& l.y[road] + GiantKind.ROAD.up == l.y[j]) return j;
		return -1;
	}

	/** A single failed station does not stop the whole side. */
	public boolean disabled(GiantLayout l) {
		if (state != TrackDamage.OK) return true;
		boolean live = false;
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] == GiantKind.ROAD) {
				int strut = suspension(l, i);
				if (strut >= 0 && !wheelGone(i) && !wheelGone(strut)) live = true;
			} else if (l.kinds[i].wheel() && wheelGone(i)) return true;
		}
		return !live;
	}

	public int brokenStruts(GiantLayout l) {
		int count = 0;
		for (int i = 0; i < l.size(); i++) if (l.kinds[i] == GiantKind.SUSP && wheelGone(i)) count++;
		return count;
	}

	public boolean platesDamaged() {
		for (double h : plate) if (h < TrackDamage.FULL) return true;
		return false;
	}

	/** 还在、但受了伤的轮子（悬挂不算）。 */
	public boolean wheelsWorn(GiantLayout l) {
		for (int i = 0; i < wheel.length && i < l.size(); i++) if (l.kinds[i].wheel() && wheel[i] > 0 && wheel[i] < TrackDamage.FULL) return true;
		return false;
	}

	public int wheelsGone(GiantLayout l) {
		int n = 0;
		for (int i = 0; i < wheel.length && i < l.size(); i++) if (l.kinds[i].wheel() && wheelGone(i)) n++;
		return n;
	}

	public boolean damaged() {
		if (state != TrackDamage.OK || platesDamaged()) return true;
		for (double h : wheel) if (h < TrackDamage.FULL) return true;
		return false;
	}

	/** 最差那块板的耐久（完好 = FULL）。 */
	public double worstPlate() {
		double m = TrackDamage.FULL;
		for (double h : plate) m = Math.min(m, h);
		return m;
	}

	/** 全修好（板、轮、甩掉的接回去）。 */
	public void repairAll() {
		state = TrackDamage.OK;
		rolled = 0.0;
		Arrays.fill(plate, TrackDamage.FULL);
		Arrays.fill(wheel, TrackDamage.FULL);
	}

	/** 存盘 / 同步（耐久 × 100 取整）：GdState / GdWheel / GdPlate / GdPhase / GdRolled。根格不存（摆法同步过来按序号对上，读回后下次 {@link #fit} 用）。 */
	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putByte("GdState", (byte) state);
		t.putIntArray("GdWheel", pack(wheel));
		t.putIntArray("GdPlate", pack(plate));
		t.putFloat("GdPhase", (float) phase);
		t.putFloat("GdRolled", (float) rolled);
		return t;
	}

	/** 读回；{@code l} = 同一份 NBT 里的摆法（耐久按它的根格对上）。 */
	public void load(CompoundTag t, @Nullable GiantLayout l) {
		int s = t.getByte("GdState");
		state = s == TrackDamage.BROKEN || s == TrackDamage.OFF ? s : TrackDamage.OK;
		wheel = unpack(t.getIntArray("GdWheel"));
		plate = unpack(t.getIntArray("GdPlate"));
		roots = l != null && l.size() == wheel.length ? Arrays.copyOf(l.roots, l.roots.length) : new BlockPos[0];
		double p = t.getFloat("GdPhase");
		phase = plate.length > 0 && Double.isFinite(p) ? TrackPlates.wrap(p, plate.length) : 0.0;
		rolled = Math.max(0.0, t.getFloat("GdRolled"));
	}

	private static int[] pack(double[] a) {
		int[] o = new int[a.length];
		for (int i = 0; i < a.length; i++) o[i] = (int) Math.round(a[i] * 100.0);
		return o;
	}

	private static double[] unpack(int[] a) {
		double[] o = new double[a.length];
		for (int i = 0; i < a.length; i++) o[i] = Math.max(0.0, Math.min(TrackDamage.FULL, a[i] / 100.0));
		return o;
	}
}
