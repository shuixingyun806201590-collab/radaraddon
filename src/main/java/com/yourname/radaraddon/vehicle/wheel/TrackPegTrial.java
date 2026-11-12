package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.List;

/**
 * TR-5 {@link TrackLoop} 下段一个峰按比例 lam 换成反弯圆后的接触链（纯 Java，顶层类）：geometry._round_pegs 里 trial(lam) 同式。
 * lam ∈ [0, 1]：反弯圆半径 lam × rHi；挨着的端格压地接地圆再按 lam × rho 的虚圆往上挪（硬约束把反弯圆卡小时，虚的接地圆照样
 * 让开、履带斜着搭过来，折角本身变小）；挪了以后不贴的接地圆、整条从上面过去的反弯圆从链上拿掉。不合法 → null。
 */
final class TrackPegTrial {
	final List<double[]> ch;
	final List<Boolean> soft;
	final List<double[]> softs;
	/** 下一轮从 next + 1 接着看。 */
	final int next;

	private TrackPegTrial(List<double[]> ch, List<Boolean> soft, List<double[]> softs, int next) {
		this.ch = ch;
		this.soft = soft;
		this.softs = softs;
		this.next = next;
	}

	static TrackPegTrial run(double lam, List<double[]> ch, List<Boolean> soft, List<double[]> softs, List<double[]> hard, double[][] lows, int k,
			double z, double y, double uz, double uy, double rHi, double rho, boolean ibRow) {
		double r = lam * rHi;
		double[] peg = {z - r * uz, y - r * uy, -r};
		double[] virt = {z - lam * rho * uz, y - lam * rho * uy, -lam * rho};
		boolean nearA = soft.get(k - 1), nearB = soft.get(k + 1);
		double za = ch.get(k - 1)[0], zb = ch.get(k + 1)[0];
		List<double[]> sc = new ArrayList<>(softs.size());
		for (double[] c : softs) {
			double[] d = (nearA && c[0] == za) || (nearB && c[0] == zb) ? TrackLoop.softLiftFor(c, virt) : c;
			sc.add(TrackLoop.softLiftFor(d, peg));
		}
		List<double[]> c2 = new ArrayList<>(ch);
		List<Boolean> s2 = new ArrayList<>(soft);
		c2.set(k, peg);
		s2.set(k, false);
		for (int i = 0; i < c2.size(); i++) {
			if (!s2.get(i)) continue;
			double zi = c2.get(i)[0];
			for (double[] d : sc) {
				if (d[0] == zi) {
					c2.set(i, d);
					break;
				}
			}
		}
		// 缩了以后不贴（转向反了）的端格压地接地圆、整条从上面过去的反弯圆从链上拿掉
		int j = k;
		boolean has = true, moved = true;
		while (moved) {
			moved = false;
			for (int i = j - 1; i <= j + 1; i++) {
				boolean isPeg = has && i == j;
				// IB-1 前一个峰已做好的反弯圆被这个反弯圆顶成左转：履带从它上面过、不再贴，同样拿掉（geometry._round_pegs 同式）
				boolean prevRev = ibRow && i == j - 1 && i > 0 && i < c2.size() && c2.get(i)[2] < 0.0;
				if (!(0 < i && i < c2.size() - 1) || !(s2.get(i) || isPeg || prevRev)) continue;
				double ta = TrackLoop.gtanFor(c2.get(i - 1), c2.get(i)), tb = TrackLoop.gtanFor(c2.get(i), c2.get(i + 1));
				if (Double.isNaN(ta) || Double.isNaN(tb)) continue;
				double tu = TrackLoop.turn(tb - ta);
				if ((s2.get(i) && tu < -1e-9) || ((isPeg || prevRev) && tu > 1e-9)) {
					c2.remove(i);
					s2.remove(i);
					if (isPeg) has = false;
					else if (i < j) j--;
					moved = true;
					break;
				}
			}
		}
		List<double[]> ups = new ArrayList<>(hard);
		ups.addAll(sc);
		if (!TrackLoop.chainOkFor(c2, Math.max(0, j - 3), Math.min(c2.size() - 1, j + 3), ups, lows)) return null;
		// 反弯圆拿掉了 → 下一个接触挪到了 j，回来接着看它
		return new TrackPegTrial(c2, s2, sc, has ? j : j - 1);
	}
}
