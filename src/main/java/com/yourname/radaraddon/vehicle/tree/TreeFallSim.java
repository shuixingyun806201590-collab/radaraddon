package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 倒下的树：绕支点底边翻倒的刚体（顶层类，纯 Java，不可变；服务端实体与客户端渲染用同一份输入算出逐 tick 完全相同的角度表）。
 * <p>
 * 坐标：每格相对支点 —— s 沿倒向、h 竖直向上、l 横向（倒向左手边 (−dz, dx)）。转过 θ 后 s' = s cosθ + h sinθ、h' = h cosθ − s sinθ、
 * l 不变（转轴 = 竖直 × 倒向 = (dz, 0, −dx)，右手系 +θ 把竖直转向倒向）。
 * <p>
 * 动力学：θ'' = g (s̄ cosθ + h̄ sinθ) / k² − D ω|ω|。s̄ / h̄ = 质心，k² = 绕支点的回转半径²（每格是单位立方体：自身 1/6），
 * 质量按树干 {@link #W_LOG}、树叶 {@link #W_LEAF}、挂件 {@link #W_ATT}；D = {@link #DRAG} × 树叶占质量的比例（树冠兜风，大冠倒得慢一点）。
 * 初速度 ω0 由车给（{@link TreeFell#omega0}），不够翻过质心最高点的按 1.1 倍翻过去要的最小值给（车推着它过去）。固定子步半隐式欧拉，
 * 记下每 tick 的 θ / ω，到 {@link #THETA_MAX} 或 {@link #MAX_TICKS} 为止。
 * <p>
 * 落地（服务端，{@link #hits}）：采样格（树干 / 树枝；树叶软，砸地时压扁，不挡树干）转到 θ 处，格中心往下 {@link #PROBE_DROP} 落在 {@link TreeWorld#ground}
 * 上 = 砸到了；上一 tick 没砸到这一 tick 砸到 → 二分出落地角（{@link #landAngle}）。客户端不自己判落地，等实体同步。
 */
public final class TreeFallSim {
	public static final double G = 9.81;
	/** 一 tick 秒数、每 tick 子步。 */
	public static final double TICK = 0.05;
	public static final int SUBSTEPS = 10;
	/** 最多倒到多少 rad（112°：顺坡倒下去也停住）、最多算多少 tick。 */
	public static final double THETA_MAX = Math.toRadians(112.0);
	public static final int MAX_TICKS = 400;
	/** 质量权重。 */
	public static final double W_LOG = 1.0, W_LEAF = 0.12, W_ATT = 0.05;
	/** 树冠兜风阻尼系数（× 树叶质量比例）。 */
	public static final double DRAG = 0.35;
	/** 落地探测：格中心往下多少格（格底面 0.5，留 0.05 不压进地）。 */
	public static final double PROBE_DROP = 0.45;
	/** 落地采样格上限（树干格，多了等距抽）。 */
	public static final int SAMPLE_MAX = 640;

	/** 每格相对支点：s / h / l（格中心）与类别；采样格下标。 */
	private final float[] s, h, l;
	private final byte[] part;
	private final int[] samples;
	/** 倒向、支点（相对原点格）。 */
	public final double dirX, dirZ, pivotX, pivotY, pivotZ;
	/** 质心、回转半径²、阻尼。 */
	public final double scm, hcm, k2, drag;
	/** 实际初角速度 rad/s。 */
	public final double omega0;
	/** 每 tick 的 θ / ω（下标 = 倒下后第几 tick；最后一个 = 到顶）。 */
	private final float[] theta, omega;

	/**
	 * {@code rel}：每 4 个 int 一格（相对原点格的 x, y, z, part）；{@code px/py/pz}：支点相对原点格；(dirX, dirZ)：倒向单位向量；
	 * {@code omegaPush}：车给的初角速度。
	 */
	public TreeFallSim(int[] rel, double px, double py, double pz, double dirX, double dirZ, double omegaPush) {
		int n = rel.length / 4;
		double dl = Math.sqrt(dirX * dirX + dirZ * dirZ);
		this.dirX = dl > 0 ? dirX / dl : 1.0;
		this.dirZ = dl > 0 ? dirZ / dl : 0.0;
		this.pivotX = px;
		this.pivotY = py;
		this.pivotZ = pz;
		s = new float[n];
		h = new float[n];
		l = new float[n];
		part = new byte[n];
		double m = 0, ms = 0, mh = 0, inertia = 0, leafM = 0;
		int nLogs = 0;
		for (int i = 0; i < n; i++) {
			double cx = rel[i * 4] + 0.5 - px, cy = rel[i * 4 + 1] + 0.5 - py, cz = rel[i * 4 + 2] + 0.5 - pz;
			double si = cx * this.dirX + cz * this.dirZ, li = -cx * this.dirZ + cz * this.dirX;
			s[i] = (float) si;
			h[i] = (float) cy;
			l[i] = (float) li;
			int p = rel[i * 4 + 3];
			part[i] = (byte) p;
			double w = p == TreePart.LOG ? W_LOG : p == TreePart.LEAF ? W_LEAF : W_ATT;
			if (p == TreePart.LOG) nLogs++;
			if (p == TreePart.LEAF) leafM += w;
			m += w;
			ms += w * si;
			mh += w * cy;
			inertia += w * (si * si + cy * cy + 1.0 / 6.0);
		}
		if (m <= 0) m = 1;
		scm = ms / m;
		hcm = mh / m;
		k2 = Math.max(0.25, inertia / m);
		drag = DRAG * leafM / m;
		// 落地采样格：只取树干 / 树枝（树叶软，砸地时压扁——按树叶判落地，平地上树冠先着地、树干停在 50° 斜插着；离线 F2 实测），
		// 超过上限按下标等距抽
		int stride = Math.max(1, (int) Math.ceil(nLogs / (double) SAMPLE_MAX));
		int[] tmp = new int[Math.min(nLogs, SAMPLE_MAX) + 1];
		int k = 0, li = 0;
		for (int i = 0; i < n && k < tmp.length; i++) {
			if (part[i] == TreePart.LOG && (li++ % stride) == 0) tmp[k++] = i;
		}
		samples = java.util.Arrays.copyOf(tmp, k);
		// 翻过质心最高点要的最小角速度（不计阻尼）：½ k² ω² ≥ g (r − h̄)
		double r = Math.sqrt(scm * scm + hcm * hcm);
		double wMin = Math.sqrt(2.0 * G * Math.max(0.0, r - hcm) / k2);
		double w0 = Double.isFinite(omegaPush) ? Math.max(0.0, omegaPush) : 0.0;
		omega0 = Math.max(w0, 1.1 * wMin + 0.02);
		// 角度表
		float[] th = new float[MAX_TICKS + 1], om = new float[MAX_TICKS + 1];
		double a = 0.0, w = omega0, dt = TICK / SUBSTEPS;
		double peak = Math.atan2(-scm, hcm);   // 质心最高点
		int t = 0;
		th[0] = 0f;
		om[0] = (float) w;
		while (t < MAX_TICKS && a < THETA_MAX) {
			for (int k2i = 0; k2i < SUBSTEPS; k2i++) {
				double acc = G * (scm * Math.cos(a) + hcm * Math.sin(a)) / k2 - drag * w * Math.abs(w);
				w += acc * dt;
				if (w < 0.05 && a < peak) w = 0.05;  // 阻尼把它卡在顶上：车还推着，慢慢翻过去
				a += w * dt;
			}
			t++;
			th[t] = (float) Math.min(a, THETA_MAX);
			om[t] = (float) w;
		}
		theta = java.util.Arrays.copyOf(th, t + 1);
		omega = java.util.Arrays.copyOf(om, t + 1);
	}

	/** 格数。 */
	public int size() { return s.length; }

	/** 角度表长度 − 1 = 倒到 {@link #THETA_MAX} 用几 tick。 */
	public int fallTicks() { return theta.length - 1; }

	/** 第 t tick（可带小数）的 θ（表外按最后一个）。 */
	public double thetaAt(double t) {
		if (!(t > 0)) return 0.0;
		int i = (int) Math.floor(t);
		if (i >= theta.length - 1) return theta[theta.length - 1];
		double f = t - i;
		return theta[i] + (theta[i + 1] - theta[i]) * f;
	}

	/** 第 t tick 的 ω。 */
	public double omegaAt(int t) {
		return omega[Math.max(0, Math.min(omega.length - 1, t))];
	}

	/** 第 i 格（格中心）转过 θ 后相对原点格的位置 {x, y, z}。 */
	public double[] at(int i, double th, double[] out) {
		double c = Math.cos(th), sn = Math.sin(th);
		double sp = s[i] * c + h[i] * sn, hp = h[i] * c - s[i] * sn;
		out[0] = pivotX + dirX * sp - dirZ * l[i];
		out[1] = pivotY + hp;
		out[2] = pivotZ + dirZ * sp + dirX * l[i];
		return out;
	}

	public int part(int i) { return part[i]; }

	/** 采样格数。 */
	public int sampleCount() { return samples.length; }

	/**
	 * 转过 θ 时有没有采样格砸到地（原点格世界坐标 ox / oy / oz）：格中心往下 {@link #PROBE_DROP} 那一点所在的格 {@link TreeWorld#ground}。
	 * 只看 θ &gt; 0 往下走的那部分（h' 比原来低的），立着时脚下的地不算。
	 */
	public boolean hits(TreeWorld w, int ox, int oy, int oz, double th) {
		double[] p = new double[3];
		double c = Math.cos(th), sn = Math.sin(th);
		for (int i : samples) {
			double hp = h[i] * c - s[i] * sn;
			if (hp >= h[i] - 0.05) continue;  // 没往下走（支点附近、往后翘的）
			at(i, th, p);
			int x = (int) Math.floor(ox + p[0]), y = (int) Math.floor(oy + p[1] - PROBE_DROP), z = (int) Math.floor(oz + p[2]);
			if (w.ground(x, y, z)) return true;
		}
		return false;
	}

	/** 上一 tick θa 没砸到、这一 tick θb 砸到：二分 6 次出落地角（没砸到的那一侧）。 */
	public double landAngle(TreeWorld w, int ox, int oy, int oz, double a, double b) {
		for (int k = 0; k < 6; k++) {
			double m = 0.5 * (a + b);
			if (hits(w, ox, oy, oz, m)) b = m;
			else a = m;
		}
		return a;
	}

	/**
	 * 落地后的回弹（客户端画面，服务端不用）：第 τ tick 比落地角少多少 rad。砸地角速度 ω 越大弹得越高（封顶 4°），两下衰减。
	 */
	public static double bounce(double omegaImpact, double tau) {
		if (!(tau > 0) || tau > 14) return 0.0;
		double amp = Math.min(Math.toRadians(4.0), 0.022 * Math.abs(omegaImpact));
		double first = tau < 6 ? Math.sin(Math.PI * tau / 6.0) : 0.0;
		double second = tau >= 6 && tau < 10 ? 0.3 * Math.sin(Math.PI * (tau - 6) / 4.0) : 0.0;
		return amp * (first + second);
	}
}
