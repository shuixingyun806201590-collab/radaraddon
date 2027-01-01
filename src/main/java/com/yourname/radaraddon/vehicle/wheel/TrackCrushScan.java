package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G 物理线程：每个物理子步求解完，从这一步的接地里挑"履带格顶到世界地形的墙面、朝墙够快"的记进本船碾压队列。顶层类，纯 Java。
 * <p>
 * 只入队（{@link TrackCrushQueue#offer}），不读写任何方块：接触点 / 法线来自求解器这一步的接地（{@link WheelVehicleSolver#lastContacts}，
 * 按主线程采好的地形条带算出来），墙那一格的坐标由接触点和法线算（{@link TrackCrush#cell}）。判定、拆方块、补速度都在主线程
 * {@link TrackCrushService}。由 {@code vs2.VsWheelInducer} 在求解之后同一线程调，离线测试用同一份。
 * <p>
 * 每格看两处接触：轮子接地本身（轻型履带正撞墙时就是墙面）和外形压到底那一处的硬接触（重型履带诱导轮撞墙时主接地还在地面上，
 * 墙只出现在这里；同求解器"这一步会压进去"再放宽 {@link TrackCrush#HULL_LEAD}：履带方块整格碰撞箱比默认轻型诱导轮靠前，
 * VS 方块碰撞会先把车刹住）。站在别的船甲板上的轮子不看（不拆别的船）。
 * <p>
 * TR-6 G R2 车体正面（{@link #offerHull}）：主线程采好的车体前 / 后面与前方世界格快照（{@link TrackHullFace}），按这一步的位姿把每个
 * 面采样点沿运动方向扫 vn·dt + {@link TrackCrush#HULL_LEAD}，碰到采到有碰撞的格就记一条（同样只入队、不读世界方块）。
 */
public final class TrackCrushScan {
	private TrackCrushScan() {}

	/**
	 * 这一步的候选进本船队列，返回入队几条。{@code contacts} 与 {@code specs} 同序（求解器这一步的接地）；{@code dt} = 物理步长 s。
	 */
	public static int offer(long shipId, WheelBodyState b, WheelSpec[] specs, WheelContact[] contacts, double dt, long nanos) {
		if (shipId <= 0 || b == null || !(b.mass() > 0) || specs == null || contacts == null || contacts.length != specs.length) return 0;
		int added = 0;
		TrackCrushQueue q = null;
		for (int i = 0; i < specs.length; i++) {
			WheelSpec s = specs[i];
			WheelContact c = contacts[i];
			if (s == null || c == null || !c.hit() || !s.kind().isTrack() || s.deckId() > 0) continue;
			boolean giant = s.kind() == WheelKind.TRACK_GIANT;
			WheelCommand cmd = s.cmd();
			boolean pushing = giant && cmd.driving() && !cmd.noDrive() && !cmd.stowed() && cmd.brake() == 0
					&& b.vel().dot(b.dirToWorld(s.forwardShip())) * cmd.driveSpeed() > 0;
			TrackCrushCandidate main = TrackCrush.candidate(b, c.point(), c.normal(), 0.0, dt, nanos, giant, pushing);
			TrackCrushCandidate hard = Double.isFinite(c.capGap())
					? TrackCrush.candidate(b, c.capPoint(), c.capNormal(), c.capGap(), dt, nanos, giant, pushing) : null;
			if (main == null && hard == null) continue;
			if (q == null) q = TrackCrushQueue.forShip(shipId);
			if (main != null && q.offer(main)) added++;
			if (hard != null && q.offer(hard)) added++;
		}
		return added;
	}

	/** 面采样点往回多扫一点 m（已经贴上 / 稍微压进墙里的那一步也算）、扫描步长 m。 */
	public static final double SWEEP_BACK = 0.05, SWEEP_STEP = 0.05;

	/**
	 * TR-6 G R2 物理线程：车体运动方向那一面（{@link TrackHullFace#front}）的每个采样点按这一步位姿变到世界系，沿水平运动方向 f
	 * 从 −{@link #SWEEP_BACK} 扫到 vn·dt + {@link TrackCrush#HULL_LEAD}（vn = 这一点速度沿 f），第一格采到有碰撞的记一条候选
	 * （法线 −f）。快照过期（{@link TrackCrush#STALE_NANOS}）/ 这一点朝前 ≤ {@link TrackCrush#SPEED_MIN} 不记。返回入队几条。
	 */
	public static int offerHull(long shipId, WheelBodyState b, TrackHullFace face, double dt, long nanos) {
		return offerHull(shipId, b, face, dt, nanos, false);
	}

	/** 同上，GT-1 R2 {@code giant} = 这辆车装着巨型履带：车体正面的候选也按巨型档次判。 */
	public static int offerHull(long shipId, WheelBodyState b, TrackHullFace face, double dt, long nanos, boolean giant) {
		if (shipId <= 0 || b == null || !(b.mass() > 0) || face == null || face.shape == null) return 0;
		if (nanos - face.nanos > TrackCrush.STALE_NANOS || !(dt > 0)) return 0;
		WheelVec f = face.shape.heading(b, face.front), n = f.mul(-1);
		double[] pts = face.front ? face.shape.front : face.shape.rear;
		int added = 0;
		TrackCrushQueue q = null;
		for (int i = 0; i + 2 < pts.length; i += 3) {
			WheelVec p = b.toWorld(new WheelVec(pts[i], pts[i + 1], pts[i + 2]));
			WheelVec v = b.pointVelocity(p);
			double vn = v.dot(f);
			if (!TrackCrush.moving(vn, giant, face.pushing) || !p.finite() || !v.finite()) continue;
			double reach = vn * dt + TrackCrush.HULL_LEAD, span = reach + SWEEP_BACK;
			int steps = Math.max(1, (int) Math.ceil(span / SWEEP_STEP));
			for (int k = 0; k <= steps; k++) {
				double s = -SWEEP_BACK + span * k / steps;
				double x = p.x + f.x * s, z = p.z + f.z * s;
				int cx = (int) Math.floor(x), cy = (int) Math.floor(p.y), cz = (int) Math.floor(z);
				if (!face.solid(cx, cy, cz)) continue;
				if (q == null) q = TrackCrushQueue.forShip(shipId);
				if (q.offer(new TrackCrushCandidate(cx, cy, cz, new WheelVec(x, p.y, z), n, v, vn, b.mass(), nanos, giant, giant && face.pushing))) added++;
				break;
			}
		}
		return added;
	}
}
