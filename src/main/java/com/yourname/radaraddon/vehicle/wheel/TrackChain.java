package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-5 B 履带上段松紧（纯 Java，顶层类）：客户端每排一个（{@code client.TrackChainClient} 按排尾格存），排尾格画环带时先
 * {@link #step} 推进状态，再在 {@link TrackLoop#links} 摆好整圈履带板之后 {@link #apply}：只动上段（环带弧长在
 * ({@link TrackLoop#bottom}, {@link TrackLoop#length}) 里的板：主动轮上出点 → 诱导轮上入点）。
 * <ul>
 *   <li>驱动张力（后驱：前进时主动轮拉下段，上段是松边；刹车 / 减速时主动轮往回拽，拉的是上段）：履带给车身的纵向合力 / 质量
 *       F = 车身沿车头的加速度 + g·sin(抬头角)（运动学，按车身速度：满刹抱死时履带停转但车还在滑、起步打滑时履带空转都不影响；
 *       不在船上没有车身速度时用履带速度。不用同步来的发动机负荷：不驱动时那个值不更新，停车后还挂着旧值）；f = F / {@link #A_REF}
 *       夹在 ±1；倒车（履带往后走）时主动轮拉上段，f 至少绷到 −{@link #REV_TAUT}。</li>
 *   <li>目标下垂 = 静载松度 × (1 + 张力项)，张力项 = f ≥ 0 ? {@link #K_SLACK}·f : f（猛拉 = 3 倍静载松度，正好垂到负重轮顶；
 *       满刹 / 倒车 = 拉直）。状态按"下垂 / 静载松度"存（{@link #ratio}），二阶弹簧阻尼跟目标（{@link #SAG_HZ} / {@link #SAG_ZETA}：
 *       会过冲晃一下）；画面取 max(0, ·)（链条拉直了不会往上拱）。静载松度 {@link #slack} = 静载时上段内表面离负重轮顶的空隙 ×
 *       {@link #SLACK_FRAC}，上段短于 {@link #SPAN_REF} 按长度缩。</li>
 *   <li>车速 &gt; {@link #WAVE_V} 时上段叠加沿履带走向传播的波（波长 {@link #WAVE_LEN} px、频率 {@link #WAVE_HZ} × 车速），
 *       幅值 = {@link #WAVE_K} × 车速²（{@link #WAVE_FADE} m/s 内淡入，封顶 {@link #WAVE_MAX}）。</li>
 *   <li>几何（{@link #offset}）：上段沿弧长 x ∈ (0, L)，竖直向下的位移场 w(x) = (下垂 + 波)·sin(πx / L)，每 {@link #GRID} px 夹在
 *       上下限之间（{@link #limits}：下限 = 销两边一节范围里最高的轮顶（负重轮 / 诱导轮 / 主动轮齿尖）+ 半个板厚 + {@link #WHEEL_GAP}，
 *       上限 = 挡泥板下 {@link #FENDER_GAP} px 减外表面 + 连接器 + 板斜时连接器翘起；两头各一节不动；斜率 ≤ {@link #SLOPE}）；
 *       刚性板挂在两头的销上，销按弧长比例落到下垂后的上段上（多出的长度均摊到每一节），板心跟两销中点、朝向按两销连线（相邻板共用销，
 *       链条不断开）。最后逐块按刚体板核对：内表面不进轮子、外表面 + 连接器不顶挡泥板（原环带本来更近的不更差），差一点竖直推回、
 *       还不行就往原位退到刚好合格。</li>
 * </ul>
 * 时间 / 行驶距离 / 车身速度由调用方给（客户端 = (gameTime + partialTick) / 20、排尾格 renderDistance、船在这排中间那点的速度沿车头），
 * 与帧率无关；断带 / 诱导轮坏时不调（TR-4 塌带 / C 段断带链条另画）。
 */
public final class TrackChain {
	/** 静载松度 = 静载上段内表面离负重轮顶空隙的这么多（轻 3 px → 1 px、重 2.2 px → 0.73 px）。 */
	public static final double SLACK_FRAC = 1.0 / 3.0;
	/** 上段（弧长）短于这么多 px 时静载松度按比例缩，最少缩到 SPAN_MIN。 */
	public static final double SPAN_REF = 48.0, SPAN_MIN = 0.3;
	/** 履带合力 / 质量到这么多 m/s² 算"猛拉 / 猛刹"（f = ±1）。 */
	public static final double A_REF = 1.0;
	/** 松边放大：f = 1 时目标下垂 = (1 + K_SLACK) × 静载松度。 */
	public static final double K_SLACK = 2.0;
	/** 算"在走"的履带速度 m/s；倒车到 V_MOVE + V_REV 时上段至少绷到 −REV_TAUT。 */
	public static final double V_MOVE = 0.3, V_REV = 1.0, REV_TAUT = 0.8;
	/** 下垂弹簧阻尼：固有频率 Hz、阻尼比（0.3 ≈ 过冲 37%）。 */
	public static final double SAG_HZ = 1.4, SAG_ZETA = 0.3;
	/** 速度 / 加速度低通时间常数 s；单帧加速度夹在 ±A_CLAMP m/s²（同步来的速度一跳不顶满太久）。 */
	public static final double TAU_V = 0.08, TAU_A = 0.15, A_CLAMP = 12.0;
	/** 两次调用隔超过这么多 s（没画 / 卡顿）只重新对时，不积分。 */
	public static final double MAX_GAP = 0.5;
	/** 行驶距离一帧跳超过 JUMP_SPEED × dt + 1 m（spin 取模）当这一帧速度不变。 */
	public static final double JUMP_SPEED = 40.0;
	/** 高速抖：起抖车速 m/s、淡入 m/s、幅值系数 px / (m/s)²、幅值上限 px、波长 px、频率 Hz / (m/s)。 */
	public static final double WAVE_V = 4.0, WAVE_FADE = 1.0, WAVE_K = 0.6 / 64.0, WAVE_MAX = 1.2, WAVE_LEN = 24.0, WAVE_HZ = 0.5;
	/** 上段板内表面离轮子至少 px；外表面（含连接器）离挡泥板至少 px。 */
	public static final double WHEEL_GAP = 0.02, FENDER_GAP = 0.1;
	/** 履带板几何（{@code art/track/geometry.py} SHOE_HALF / CONN 同值）：板半长、连接器伸出板面、连接器 z 范围。 */
	public static final double SHOE_HALF = 1.6, CONN_OUT = 0.25, CONN_Z0 = 1.25, CONN_Z1 = 2.75;
	/** 挡泥板盖住本格 ±8 px（车头格往前多 1 px）；板心离装着侧裙的格中心 8 + FENDER_REACH 以内都按有挡泥板算（多 1 px + 连接器 2.75 px）。 */
	public static final double FENDER_REACH = 4.0;
	/** 上段位移上下限的取点间隔 px、斜率上限（链条刚度）、没挡泥板时往上不限（px）。 */
	public static final double GRID = 0.25, SLOPE = 0.4, FREE = 1e3;
	/** 挡泥板下表面再往下 {@link #FENDER_GAP}：上段板外表面 + 连接器的上限 px。 */
	private static final double FENDER_Y_LIMIT = TrackPose.FENDER_Y - FENDER_GAP;
	private static final double TWO_PI = 2.0 * Math.PI, RATIO_MIN = -1.0, RATIO_MAX = 2.0 + K_SLACK, SUB_DT = 1.0 / 120.0;

	/** 下垂 / 静载松度（画面取 max(0, ·)）、其变化率 1/s。 */
	private double ratio = 1.0, ratioRate;
	private double lastT = Double.NaN, lastDist = Double.NaN;
	/** 低通后的履带速度 m/s（前进为正）、车身沿车头速度 m/s、其加速度 m/s²；张力 f、目标比、波幅 px、波相位 rad。 */
	private double speed, hull, accel, effort, target = 1.0, amp, phase;

	/**
	 * 推进到 {@code time}：按行驶距离差分出履带速度（高速抖、倒车），按车身速度差分出加速度（驱动张力），算目标下垂，二阶跟随；
	 * 更新高速抖的幅值与相位。
	 *
	 * @param time      s（单调；倒退 / 隔太久只对时）
	 * @param distance  整排行驶距离 m（前进为正，同 {@link TrackLoop#links}）
	 * @param hullSpeed 车身在这排处沿车头的速度 m/s（前进为正）；NaN = 不知道（不在船上），按履带速度
	 * @param pitchSin  车头方向的抬头正弦（车头朝上坡为正；不在船上 = 0）
	 */
	public void step(double time, double distance, double hullSpeed, double pitchSin) {
		placedCurrent = false;
		if (!Double.isFinite(time) || !Double.isFinite(distance)) return;
		boolean hasHull = Double.isFinite(hullSpeed);
		if (Double.isNaN(lastT) || time < lastT || time - lastT > MAX_GAP) {
			lastT = time;
			lastDist = distance;
			if (hasHull) hull = hullSpeed;
			accel = 0.0;
			return;
		}
		double dt = time - lastT;
		if (dt < 1e-6) return;
		double dd = distance - lastDist;
		lastT = time;
		lastDist = distance;
		double raw = Math.abs(dd) > JUMP_SPEED * dt + 1.0 ? speed : dd / dt;
		double k = 1.0 - Math.exp(-dt / TAU_V);
		speed += (raw - speed) * k;
		double before = hull;
		hull += ((hasHull ? hullSpeed : raw) - hull) * k;
		double aRaw = Math.max(-A_CLAMP, Math.min(A_CLAMP, (hull - before) / dt));
		accel += (aRaw - accel) * (1.0 - Math.exp(-dt / TAU_A));
		double ps = Double.isFinite(pitchSin) ? Math.max(-1.0, Math.min(1.0, pitchSin)) : 0.0;
		double f = Math.max(-1.0, Math.min(1.0, (accel + WheelTuning.G * ps) / A_REF));
		if (speed < -V_MOVE) f = Math.min(f, -REV_TAUT * Math.min(1.0, (-speed - V_MOVE) / V_REV));
		effort = f;
		target = 1.0 + (f >= 0.0 ? K_SLACK * f : f);
		double w = TWO_PI * SAG_HZ;
		int sub = (int) Math.ceil(dt / SUB_DT);
		double h = dt / sub;
		for (int i = 0; i < sub; i++) {
			ratioRate += (w * w * (target - ratio) - 2.0 * SAG_ZETA * w * ratioRate) * h;
			ratio += ratioRate * h;
		}
		if (ratio < RATIO_MIN || ratio > RATIO_MAX) {
			ratio = Math.max(RATIO_MIN, Math.min(RATIO_MAX, ratio));
			ratioRate = 0.0;
		}
		double v = Math.abs(speed);
		amp = Math.min(WAVE_MAX, WAVE_K * v * v * Math.max(0.0, Math.min(1.0, (v - WAVE_V) / WAVE_FADE)));
		phase = (phase + TWO_PI * WAVE_HZ * speed * dt) % TWO_PI;
	}

	/** 下垂 / 静载松度（二阶状态，可以过冲到 0 以下：画面按 0）。 */
	public double ratio() { return ratio; }
	/** 目标下垂 / 静载松度 = 1 + 张力项。 */
	public double target() { return target; }
	/** 驱动张力 f（−1..1：+ = 主动轮拉下段 / 上段松，− = 拉上段 / 绷直）。 */
	public double effort() { return effort; }
	/** 低通后的履带速度 m/s、车身速度 m/s、车身加速度 m/s²。 */
	public double speed() { return speed; }
	public double hullSpeed() { return hull; }
	public double accel() { return accel; }
	/** 高速抖的幅值 px 与相位 rad。 */
	public double waveAmp() { return amp; }
	public double wavePhase() { return phase; }

	/** 画面下垂 px = max(0, 比) × 静载松度。 */
	public double sagPx(WheelKind kind, TrackLoop loop) {
		return Math.max(0.0, ratio) * slack(kind, loop);
	}

	/** 静载松度 px：静载上段内表面离负重轮顶的空隙 × {@link #SLACK_FRAC}，上段短于 {@link #SPAN_REF} 按长度缩。 */
	public static double slack(WheelKind kind, TrackLoop loop) {
		double gap = TrackPose.topY(kind) - TrackPose.beltPx(kind) / 2.0 - TrackPose.HUB_Y - TrackPose.roadRadius(kind) * 16.0;
		double top = loop.length - loop.bottom;
		return SLACK_FRAC * Math.max(0.0, gap) * Math.max(SPAN_MIN, Math.min(1.0, top / SPAN_REF));
	}

	/** 按当前状态把上段板挪到下垂 + 抖的位置（{@link #offset}）；返回挪了几块。 */
	public int apply(TrackLoop loop, WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR,
			boolean[] fender, double distance, int count, double[] ys, double[] zs, double[] rots) {
		return apply(loop, kind, us, dyF, dzF, dyR, dzR, liftF, liftR, fender, 0, distance, count, ys, zs, rots);
	}

	/** 同上；TU-1 A {@code dropPx} = 负重轮整排下移（环带系往下了，挡泥板在方块上 = 环带系里高出 D px）；dy 是环带系里的（{@link TrackPose#loopDy}）。 */
	public int apply(TrackLoop loop, WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR,
			boolean[] fender, int dropPx, double distance, int count, double[] ys, double[] zs, double[] rots) {
		return solve(this, loop, kind, us, dyF, dzF, dyR, dzR, liftF, liftR, fender, dropPx, distance, count, ys, zs, rots, sagPx(kind, loop), amp, phase);
	}

	/**
	 * 纯函数：把 {@link TrackLoop#links} 摆出来的上段板（右侧坐标，相对排尾格）挪到下垂 {@code sag} px + 波（幅值 {@code amp} px、
	 * 相位 {@code phase}）的位置；各参数与渲染器求环带时同一组（{@link TrackLoop#of} 的减震、两端端轮偏移 / 随减震上下量），
	 * {@code fender[i]} = 第 i 格装着侧裙 / 挡泥板。返回挪了几块。
	 */
	public static int offset(TrackLoop loop, WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR,
			boolean[] fender, double distance, int count, double[] ys, double[] zs, double[] rots, double sag, double amp, double phase) {
		return offset(loop, kind, us, dyF, dzF, dyR, dzR, liftF, liftR, fender, 0, distance, count, ys, zs, rots, sag, amp, phase);
	}

	/** 同上，TU-1 A 负重轮下移 {@code dropPx}：挡泥板上限按环带系里的挡泥板高（方块上，高出 D px）。 */
	public static int offset(TrackLoop loop, WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR,
			boolean[] fender, int dropPx, double distance, int count, double[] ys, double[] zs, double[] rots, double sag, double amp, double phase) {
		return solve(null, loop, kind, us, dyF, dzF, dyR, dzR, liftF, liftR, fender, dropPx, distance, count, ys, zs, rots, sag, amp, phase);
	}

	// The renderer alternates previous/current immutable loops. Never key live arrays by identity.
	private Shape recent, previous;
	private boolean placedCurrent;
	private static final class Shape {
		TrackLoop loop;
		WheelKind kind;
		double[] us;
		boolean[] fender;
		int dyF,dzF,dyR,dzR,drop,count,steps;
		double liftF,liftR;
		double[][] wh,lim,curve;
		double[] base,envelope,wave;
		final double[] point=new double[4], first=new double[4], second=new double[4], pinA=new double[2], pinB=new double[2];
		double lastSag=Double.NaN, lastAmp, lastPhase;

		// Rebuild the least recently used endpoint in place. Capacity is not the active sample count.
		void rebuild(TrackLoop loop, WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR,
				boolean[] fender, int drop, int count, double fenderY, double half, double top, double step) {
			this.loop=loop; this.kind=kind;
			if (this.us == null || this.us.length != us.length) this.us = new double[us.length];
			System.arraycopy(us,0,this.us,0,us.length);
			if (fender == null) this.fender = null;
			else {
				if (this.fender == null || this.fender.length != fender.length) this.fender = new boolean[fender.length];
				System.arraycopy(fender,0,this.fender,0,fender.length);
			}
			this.dyF=dyF; this.dzF=dzF; this.dyR=dyR; this.dzR=dzR; this.drop=drop; this.count=count;
			this.liftF=liftF; this.liftR=liftR;
			wh=wheels(kind,us,dyF,dzF,dyR,dzR,liftF,liftR,wh);
			steps=Math.max(2,(int)Math.ceil(top/GRID));
			if (base == null || base.length <= steps) {
				int size = steps + 16;
				curve=new double[3][size];
				base=new double[size]; envelope=new double[size]; wave=new double[size];
				lim=new double[2][size];
			}
			lastSag=Double.NaN;
			limits(loop,wh,fender,fenderY,us.length,half,top,step/2.0+SHOE_HALF,step,this);
		}

		boolean matches(TrackLoop l, WheelKind k, double[] u, int a, int b, int c, int d, double lf, double lr,
				boolean[] f, int height, int links) {
			return loop==l && kind==k && dyF==a && dzF==b && dyR==c && dzR==d && liftF==lf && liftR==lr
					&& drop==height && count==links && java.util.Arrays.equals(us,u) && java.util.Arrays.equals(fender,f);
		}
	}

	private static int solve(TrackChain owner, TrackLoop loop, WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR,
			double liftF, double liftR, boolean[] fender, int dropPx, double distance, int count, double[] ys, double[] zs,
			double[] rots, double sag, double amp, double phase) {
		int drop = TrackPose.clampDrop(dropPx);
		double fenderY = drop == 0 ? FENDER_Y_LIMIT : FENDER_Y_LIMIT + drop;
		int n = us.length;
		double top = loop.length - loop.bottom;
		if (n < 2 || count <= 0 || !(top > 2.0 * TrackPose.LINK_PITCH)) return 0;
		if (!(sag > 1e-6) && !(amp > 1e-6)) return 0;
		double half = TrackPose.beltPx(kind) / 2.0;
		double step = loop.length / count;
		Shape shape=owner==null ? null : owner.recent;
		if (shape==null || !shape.matches(loop,kind,us,dyF,dzF,dyR,dzR,liftF,liftR,fender,drop,count)) {
			shape=owner==null ? null : owner.previous;
			if (shape==null || !shape.matches(loop,kind,us,dyF,dzF,dyR,dzR,liftF,liftR,fender,drop,count)) {
				if (shape==null) shape=new Shape();
				shape.rebuild(loop,kind,us,dyF,dzF,dyR,dzR,liftF,liftR,fender,drop,count,fenderY,half,top,step);
			}
			if (owner!=null) {
				// After step(), B is drawn first and A is only an interpolation input.
				// Keep B first so next tick's B replaces the old A, not the reusable B.
				if (owner.placedCurrent) owner.previous=shape;
				else { owner.previous=owner.recent; owner.recent=shape; }
			}
		}
		if (owner!=null) owner.placedCurrent=true;
		double[][] wh=shape.wh;
		double[][] run=run(shape,sag,amp,phase);
		double ref = loop.ref(-8.0 * (n - 1));
		double d16 = Double.isFinite(distance) ? distance * 16.0 : 0.0;
		double[] pt = shape.point, b1 = shape.first, b2 = shape.second, q1 = shape.pinA, q2 = shape.pinB;
		int moved = 0;
		for (int k = 0; k < count && k < ys.length; k++) {
			// 同 TrackLoop.links 的弧长：只动上段
			double s = ref + TrackPose.P0 + d16 + k * step;
			if (!(wrap(s, loop.length) > loop.bottom)) continue;
			loop.point(s, pt);
			// 板心在环带上（凸弯处往里挪不到 0.4 px）：对不上 = links 的相位口径变了，不动这块
			if (Math.abs(pt[0] - ys[k]) + Math.abs(pt[1] - zs[k]) > 1.0) continue;
			// 刚性板挂在两头的销上：两销各落到下垂后的上段上，板心跟两销中点一起挪、朝向按两销连线（相邻板共用销，链条不断开）
			loop.point(s - step / 2.0, b1);
			loop.point(s + step / 2.0, b2);
			pin(run, shape.steps, wrap(s - step / 2.0, loop.length) - loop.bottom, top, b1, q1);
			pin(run, shape.steps, wrap(s + step / 2.0, loop.length) - loop.bottom, top, b2, q2);
			if (q1[0] == b1[0] && q1[1] == b1[1] && q2[0] == b2[0] && q2[1] == b2[1]) continue;
			double cz = q2[1] - q1[1], cy = q2[0] - q1[0];
			double ln = Math.sqrt(cz * cz + cy * cy);
			if (!(ln > 1e-9)) continue;
			double y = ys[k] + (q1[0] + q2[0] - b1[0] - b2[0]) / 2.0, z = zs[k] + (q1[1] + q2[1] - b1[1] - b2[1]) / 2.0;
			double rot = TrackLoop.linkAngle(cy / ln, cz / ln);
			// 刚体板核对：内表面不进轮子、外表面 + 连接器不顶挡泥板（原环带本来就更近的，不比它更差，所以原位一定合格）：
			// 差一点就竖直推回去；还不行（夹在顶起的负重轮和挡泥板之间、板一斜连接器角就顶上去）就往原位退，二分取最少的退法
			double minClr = Math.min(0.0, clearance(wh, ys[k], zs[k], rots[k], half));
			double maxTop = fenderAt(fender, n, zs[k], 0.0) ? Math.max(fenderY, topOf(ys[k], rots[k], half)) : Double.POSITIVE_INFINITY;
			for (int it = 0; it < 8; it++) {
				double c = clearance(wh, y, z, rot, half);
				if (c >= minClr) break;
				y += 1.5 * (minClr - c) + 1e-6;
			}
			double tp = topOf(y, rot, half);
			if (tp > maxTop) y -= tp - maxTop;
			if (!fits(wh, half, y, z, rot, minClr, maxTop)) {
				double dy = y - ys[k], dz = z - zs[k], dr = Math.IEEEremainder(rot - rots[k], TWO_PI), ok = 0.0, bad = 1.0;
				for (int it = 0; it < 12; it++) {
					double t = (ok + bad) / 2.0;
					if (fits(wh, half, ys[k] + dy * t, zs[k] + dz * t, rots[k] + dr * t, minClr, maxTop)) ok = t;
					else bad = t;
				}
				if (!(ok > 0.0)) continue;
				y = ys[k] + dy * ok;
				z = zs[k] + dz * ok;
				rot = rots[k] + dr * ok;
			}
			ys[k] = y;
			zs[k] = z;
			rots[k] = rot;
			moved++;
		}
		return moved;
	}

	/**
	 * 上段位移场（销的位移）的上下限 {hi[], lo[]}：沿上段弧长 x = 0..L 每 ≤ {@link #GRID} px 一点，hi = 最多往下几 px（{@link #floorY}：
	 * 销两边各一块板够得着的范围 ±reach 里最高的轮顶 + 半个板厚——两销都不低于它，两销连线上的板也压不进轮子；原环带已经更低就是 0），
	 * lo = 最多往上几 px（盖着挡泥板处：外表面 + 连接器到挡泥板下 {@link #FENDER_GAP}，再留板斜 {@link #SLOPE} 时连接器远端翘起的
	 * {@link #CONN_Z1} × SLOPE；负数；没挡泥板 −{@link #FREE}）。两头各 {@code hold}（一节）都是 0：链条沿切线离开主动轮 / 搭上诱导轮，
	 * 跨在端轮弧上的那块板不被拧进轮子；再取斜率 {@link #SLOPE} 的包络（离顶住的地方每 px 最多多挪 SLOPE px：链条板间转角有限，
	 * 不会在凸起的负重轮边一下掉下去 / 在挡泥板边上一下翘起来）。
	 */
	private static void limits(TrackLoop loop, double[][] wh, boolean[] fender, double fenderY, int n, double half, double top, double reach,
			double hold, Shape shape) {
		int m = shape.steps;
		double dx = top / m, ds = SLOPE * dx;
		double[] hi = shape.lim[0], lo = shape.lim[1], pt = shape.point;
		Arrays.fill(hi, 0, m+1, 0.0);
		Arrays.fill(lo, 0, m+1, 0.0);
		for (int i = 0; i <= m; i++) {
			double x=i*dx;
			loop.point(loop.bottom+x,pt);
			shape.base[i]=pt[0];
			shape.curve[0][i]=pt[1];
			shape.envelope[i]=Math.sin(Math.PI*x/top);
			shape.wave[i]=TWO_PI*x/WAVE_LEN;
			if (i==0 || i==m || x<=hold || x>=top-hold) continue;
			// 板斜 = 原环带这里的斜度 + 位移场斜率（≤ SLOPE）：斜板内表面比中心线低 half / cos，连接器远端翘起 CONN_Z1 × sin
			double tilt = Math.min(1.0, Math.abs(pt[2]) + SLOPE);
			hi[i] = Math.max(0.0, pt[0] - floorY(wh, half, pt[1], reach) - 0.5 * half * tilt * tilt);
			lo[i] = fenderAt(fender, n, pt[1], hold / 2.0) ? -Math.max(0.0, fenderY - half - CONN_OUT - CONN_Z1 * tilt - pt[0]) : -FREE;
		}
		for (int i = 1; i <= m; i++) {
			hi[i] = Math.min(hi[i], hi[i - 1] + ds);
			lo[i] = Math.max(lo[i], lo[i - 1] - ds);
		}
		for (int i = m - 1; i >= 0; i--) {
			hi[i] = Math.min(hi[i], hi[i + 1] + ds);
			lo[i] = Math.max(lo[i], lo[i + 1] - ds);
		}
	}

	/**
	 * 下垂后的上段 {z[], y[], 累计弧长[]}：{@link #limits} 的每个格点（原上段弧长 x_i）竖直下移 w = (下垂 + 波)·sin(πx / L)，夹在上下限之间
	 * （两头 0）。
	 */
	private static double[][] run(Shape shape, double sag, double amp, double phase) {
		if (shape.lastSag==sag && shape.lastAmp==amp && (amp==0 || shape.lastPhase==phase)) return shape.curve;
		double[][] lim=shape.lim;
		double[] gz=shape.curve[0],gy=shape.curve[1],gc=shape.curve[2];
		int m=shape.steps;
		for (int i=0;i<=m;i++) {
			double raw=i==0 || i==m ? 0.0 : shape.envelope[i]*(sag+amp*Math.sin(shape.wave[i]-phase));
			gy[i]=shape.base[i]-Math.max(lim[1][i],Math.min(lim[0][i],raw));
			if (i > 0) gc[i] = gc[i - 1] + Math.sqrt((gz[i] - gz[i - 1]) * (gz[i] - gz[i - 1]) + (gy[i] - gy[i - 1]) * (gy[i] - gy[i - 1]));
		}
		shape.lastSag=sag; shape.lastAmp=amp; shape.lastPhase=phase;
		return shape.curve;
	}

	/**
	 * 原上段弧长 x 处的销（原位置 base = {y, z, …}）落到下垂后的上段上 → out = {y, z}：按弧长比例（x / L × 新上段长）取点，上段整体等比
	 * 伸长（下垂 / 抖多出来的长度均摊到每一节，不在陡处把某一节拉开）；上段外不动。
	 */
	private static void pin(double[][] run, int m, double x, double top, double[] base, double[] out) {
		out[0] = base[0];
		out[1] = base[1];
		if (!(x > 0.0) || !(x < top)) return;
		double[] gz = run[0], gy = run[1], gc = run[2];
		double c = x / top * gc[m];
		int lo = 0, hi = m;
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (gc[mid] <= c) lo = mid;
			else hi = mid;
		}
		double seg = gc[hi] - gc[lo], f = seg > 1e-12 ? (c - gc[lo]) / seg : 0.0;
		out[0] = gy[lo] + (gy[hi] - gy[lo]) * f;
		out[1] = gz[lo] + (gz[hi] - gz[lo]) * f;
	}

	/** z ± reach 范围里最高的轮顶 + 半个板厚 + {@link #WHEEL_GAP}（板中心线不低于它，平板 / 斜板都压不进轮子）；下面没轮子 = −∞。 */
	private static double floorY(double[][] wh, double half, double z, double reach) {
		double best = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < wh[0].length; i++) {
			double r = wh[2][i], dz = Math.max(0.0, Math.abs(z - wh[0][i]) - reach);
			if (dz >= r) continue;
			best = Math.max(best, wh[1][i] + Math.sqrt(r * r - dz * dz));
		}
		return best + half + WHEEL_GAP;
	}

	/** 板心 z 处上面有挡泥板（离装着侧裙的格中心 8 + {@link #FENDER_REACH} + extra 以内；销按 extra = 半节距：板心算有，两头的销也算有）。 */
	private static boolean fenderAt(boolean[] fender, int n, double z, double extra) {
		if (fender == null) return false;
		for (int i = 0; i < n && i < fender.length; i++) {
			if (fender[i] && Math.abs(z + 16.0 * (n - 1 - i)) < 8.0 + FENDER_REACH + extra) return true;
		}
		return false;
	}

	/**
	 * 画出来的轮子 {z[], y[], 外缘半径[]}（右侧坐标，相对排尾格）：各格负重轮（中间格；端格端轮挪开后也有，{@link TrackPose#endRoad}）
	 * 按 {@link TrackPose#roadRadius}；诱导轮轮缘 / 主动轮齿尖按 {@link TrackPose#endWheelR}（位置同 {@link TrackLoop#of} 的端轮）。
	 */
	static double[][] wheels(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR) {
		return wheels(kind,us,dyF,dzF,dyR,dzR,liftF,liftR,null);
	}

	private static double[][] wheels(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, double[][] wh) {
		int n = us.length;
		boolean a = TrackPose.endRoad(kind, true, dyF, dzF), b = TrackPose.endRoad(kind, false, dyR, dzR);
		int total = n < 2 ? 2 + (n == 1 && (a || b) ? 1 : 0) : n + (a ? 1 : 0) + (b ? 1 : 0);
		if (wh == null || wh[0].length != total) wh = new double[3][total];
		int k = 0;
		double rr = TrackPose.roadRadius(kind) * 16.0;
		for (int i = 0; i < n; i++) {
			boolean road = i > 0 && i < n - 1 || i == 0 && TrackPose.endRoad(kind, true, dyF, dzF) || i == n - 1 && TrackPose.endRoad(kind, false, dyR, dzR);
			if (!road) continue;
			wh[0][k] = -16.0 * (n - 1 - i);
			wh[1][k] = TrackPose.HUB_Y + us[i];
			wh[2][k++] = rr;
		}
		wh[0][k] = -16.0 * (n - 1) - dzF;
		wh[1][k] = TrackPose.idlerY(kind) + dyF + liftF;
		wh[2][k++] = TrackPose.endWheelR(kind, true);
		wh[0][k] = dzR;
		wh[1][k] = TrackPose.sprocketY(kind) + dyR + liftR;
		wh[2][k++] = TrackPose.endWheelR(kind, false);
		return wh;
	}

	/** 刚体板合格：离轮子不比 minClr 近、最高点不高于 maxTop。 */
	private static boolean fits(double[][] wh, double half, double y, double z, double rot, double minClr, double maxTop) {
		return clearance(wh, y, z, rot, half) >= minClr - 1e-6 && topOf(y, rot, half) <= maxTop + 1e-9;
	}

	/** 刚体履带板（板心 (y, z)、rotX）离最近轮子外缘的距离 px（板身 ±半厚 × ±{@link #SHOE_HALF} 的矩形；压进去为负）。 */
	static double clearance(double[][] wh, double y, double z, double rot, double half) {
		double c = Math.cos(rot), s = Math.sin(rot), best = Double.POSITIVE_INFINITY;
		for (int i = 0; i < wh[0].length; i++) {
			double dy = wh[1][i] - y, dz = wh[0][i] - z;
			// 世界 → 板本地：本地 (ly, lz) → 世界 (ly cos − lz sin, ly sin + lz cos)
			double ly = dy * c + dz * s, lz = -dy * s + dz * c;
			double qy = ly - Math.max(-half, Math.min(half, ly)), qz = lz - Math.max(-SHOE_HALF, Math.min(SHOE_HALF, lz));
			best = Math.min(best, Math.sqrt(qy * qy + qz * qz) - wh[2][i]);
		}
		return best;
	}

	/** 刚体履带板最高点 px：板身四角 + 两侧连接器（伸出板面 {@link #CONN_OUT}，z {@link #CONN_Z0}..{@link #CONN_Z1}）四角。 */
	static double topOf(double y, double rot, double half) {
		double c = Math.cos(rot), s = Math.sin(rot), h2 = half + CONN_OUT, best = Double.NEGATIVE_INFINITY;
		for (int a = -1; a <= 1; a += 2) {
			best = Math.max(best, Math.max(a * half * c - SHOE_HALF * s, a * half * c + SHOE_HALF * s));
			best = Math.max(best, Math.max(a * h2 * c - CONN_Z0 * s, a * h2 * c - CONN_Z1 * s));
		}
		return y + best;
	}

	private static double wrap(double s, double len) {
		double m = s % len;
		return m < 0 ? m + len : m;
	}
}
