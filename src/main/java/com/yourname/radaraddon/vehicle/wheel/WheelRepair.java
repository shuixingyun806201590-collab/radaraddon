package com.yourname.radaraddon.vehicle.wheel;

/**
 * WD-1 车轮扳手修理的进度（纯 Java，顶层类；服务端 {@code WheelBlockEntityBase.repairTick} 只调它，离线单测同一份）。照履带
 * （{@code TrackBlockEntity.repairTick}）：包每 4 tick 一个；上次推进后超过 {@link #KEEP_TICKS} tick 没修 = 清零、本包按首包算 +0.2 s；
 * 连着修每包 + min(0.25, Δtick × 0.05) s；需时变了（例：打飞的轮子滚出 / 回到 6 m 内）清零。需时：爆胎 {@link #FLAT_SECONDS}、
 * 轮子被打飞 {@link #NEW_SECONDS}（现场换一只新的）、打飞的轮子在 {@link #RANGE} m 内 = 捡回来装上 {@link #REFIT_SECONDS}。不耗材料。
 */
public final class WheelRepair {
	public static final double FLAT_SECONDS = 8.0, NEW_SECONDS = 16.0, REFIT_SECONDS = 8.0, RANGE = 6.0;
	public static final long KEEP_TICKS = 600;
	/** 离上次推进超过这么多 tick 算"刚拿起扳手开修"（放开修那一声）。 */
	public static final long START_GAP_TICKS = 10;

	private double done, need;
	private long last = Long.MIN_VALUE;

	/**
	 * 需时 s：{@link WheelDamage#GONE} = 打飞的轮子在 {@link #RANGE} m 内 {@link #REFIT_SECONDS}、否则 {@link #NEW_SECONDS}；
	 * 爆胎 {@link WheelDamage#FLAT}（或还没爆、只掉了耐久）= {@link #FLAT_SECONDS}。
	 */
	public static double need(int state, boolean wheelNear) {
		if (state == WheelDamage.GONE) return wheelNear ? REFIT_SECONDS : NEW_SECONDS;
		return FLAT_SECONDS;
	}

	/** 这一包是不是"刚开修"（第一包或隔了 {@link #START_GAP_TICKS} tick 以上）。在 {@link #step} 之前问。 */
	public boolean starting(long now) {
		return last == Long.MIN_VALUE || now - last > START_GAP_TICKS;
	}

	/** 推进一包（{@code now} = gameTime，{@code need} = 本包需时 s）：返回 true = 修好了（进度清零，下次从头）。 */
	public boolean step(long now, double need) {
		boolean fresh = last == Long.MIN_VALUE || now - last > KEEP_TICKS;
		if (fresh || this.need != need) done = 0.0;
		double dt = fresh ? 0.2 : Math.min(0.25, (now - last) * 0.05);
		last = now;
		this.need = need;
		done += dt;
		if (done < need) return false;
		reset();
		return true;
	}

	/** 清零（修好 / 指令修好）。需时保留给进度条。 */
	public void reset() {
		done = 0.0;
		last = Long.MIN_VALUE;
	}

	/** 客户端：同步来的进度（只给进度条）。 */
	public void show(double done, double need, long now) {
		this.done = Double.isFinite(done) ? done : 0.0;
		this.need = Double.isFinite(need) ? need : 0.0;
		last = now;
	}

	public double done() { return done; }

	public double need() { return need; }

	public long last() { return last; }
}
