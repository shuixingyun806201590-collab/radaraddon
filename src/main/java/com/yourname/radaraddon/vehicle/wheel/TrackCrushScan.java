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
			TrackCrushCandidate main = TrackCrush.candidate(b, c.point(), c.normal(), 0.0, dt, nanos);
			TrackCrushCandidate hard = Double.isFinite(c.capGap())
					? TrackCrush.candidate(b, c.capPoint(), c.capNormal(), c.capGap(), dt, nanos) : null;
			if (main == null && hard == null) continue;
			if (q == null) q = TrackCrushQueue.forShip(shipId);
			if (main != null && q.offer(main)) added++;
			if (hard != null && q.offer(hard)) added++;
		}
		return added;
	}
}
