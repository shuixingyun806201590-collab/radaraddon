package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBeltSpeed;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackGearbox;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * TR-4 一辆履带车（一艘船）在客户端的驾驶状态：各排排尾格每 tick 报（{@link TrackDriveFx#tick}），HUD、发动机 / 履带声、镜头抖动、
 * 排气烟都读这里。顶层类（渲染 / 声音数据类型不用嵌套类）。
 */
@OnlyIn(Dist.CLIENT)
public final class TrackDriveState {
	public final long id;
	/** 上次报到 / 换档 / 有人在开（转速离了怠速、吃力或在走）/ 在走的 gameTime。 */
	public long seen, gearChangedAt = Long.MIN_VALUE, activeAt = Long.MIN_VALUE, movingAt = Long.MIN_VALUE;
	/** TR-5 R1 第一次报到的 gameTime（刚加载 / 刚进视野的车不放启动声）；发动机这次放启动声的 gameTime；发动机声该不该响（上一 tick）。 */
	public long firstSeen = Long.MIN_VALUE;
	public int gear = 1, prevGear = 1;
	public boolean shifting;
	/** 有一排是重型履带（履带声用轴心国那套；只置不清，排的种类不会变，避免一 tick 里先报轻排时声音来回换）。 */
	public boolean heavy;
	/** GT-1 R6 这辆车有巨型履带（用重型那套录音、整体压低音调；只置不清，同 {@link #heavy}）。 */
	public boolean giant;
	public double engine = 0.25, load, speed;
	/** 竖直颠簸（各格减震变化），镜头抖动用；换档一晃 / 中弹的脉冲（每 tick 衰减）。 */
	public double rough, shiftKick, hitPulse;
	/** 左 / 右两侧：履带状态（{@link TrackDamage#OK} / BROKEN / OFF）、主动轮坏、最差耐久 0..1。 */
	public int leftState = TrackDamage.OK, rightState = TrackDamage.OK;
	public boolean leftDrive = true, rightDrive = true;
	public double leftHp = 1, rightHp = 1;
	public boolean hasLeft, hasRight;
	/** 声音位置（世界坐标，渲染变换）。 */
	public Vec3 anchor = Vec3.ZERO;
	Vec3 localAnchor;
	TrackLoopSound engineSound, throttleSound, clatterSound;
	private long frame = Long.MIN_VALUE;

	TrackDriveState(long id) {
		this.id = id;
	}

	/** 一排的排尾格报到：同一 tick 里多排取最大（档位 / 转速 / 负荷 / 地速同一台变速箱，各排一样）。 */
	void report(TrackBlockEntity lead, long tick, Vec3 world, double roughRow) {
		begin(tick, world, lead.gear(), lead.shifting(), lead.engine(), lead.load());
		if (lead.kind() == WheelKind.TRACK_HEAVY) heavy = true;
		speed = Math.max(speed, Math.abs(lead.rowBelt()));
		moved(tick, roughRow);
		int state = lead.rowState();
		double worst = 1.0;
		boolean drive = true;
		int n = Math.max(1, lead.rowCells());
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? lead : lead.rowCell(i);
			if (c == null) continue;
			worst = Math.min(worst, Math.min(c.beltOff() ? 0.0 : c.beltHp(), c.roadHp()) / TrackDamage.FULL);
			int type = c.cellType();
			if (type != TrackPose.MID) worst = Math.min(worst, c.endHp() / TrackDamage.FULL);
			if ((type == TrackPose.REAR_END || type == TrackPose.SINGLE) && c.endHp() <= 0) drive = false;
		}
		// TR-6 H R1 ③ 履带耐久按块记：这一侧 = 最差那块
		worst = Math.min(worst, lead.plateWorst() / TrackDamage.FULL);
		side(lead.rightSide(), state, drive, worst);
	}

	/**
	 * GT-1 R6 一条巨型履带（主动轮主块）报到：变速箱快照来自它的领头负重轮（同普通履带排尾格的口径），地速 = 负重轮平均滚动线速度，
	 * 状态 / 能不能驱动 / 最差耐久 0..1 按整条的 {@code GiantDamage}，左右按它在车身中线哪一侧。
	 */
	void reportGiant(long tick, Vec3 world, double roughRow, int g, boolean sh, double en, double ld, double belt, boolean right, int state,
			boolean drive, double worst) {
		begin(tick, world, g, sh, en, ld);
		heavy = true;
		giant = true;
		speed = Math.max(speed, Math.abs(belt));
		moved(tick, roughRow);
		side(right, state, drive, worst);
	}

	/** 同一 tick 里头一个报到的清掉上一 tick 的地速 / 颠簸 / 两侧；档位 / 转速 / 负荷同一台变速箱，各排一样。 */
	private void begin(long tick, Vec3 world, int g, boolean sh, double en, double ld) {
		if (frame != tick) {
			frame = tick;
			rough = 0;
			speed = 0;
			hasLeft = hasRight = false;
		}
		seen = tick;
		if (firstSeen == Long.MIN_VALUE) firstSeen = tick;
		anchor = world;
		if (g != gear) {
			prevGear = gear;
			gear = g;
			gearChangedAt = tick;
			shiftKick = 1.0;
		}
		shifting = sh;
		engine = en;
		load = ld;
	}

	/** 地速已取最大之后：颠簸取最大，在走 / 有人在开的时刻。 */
	private void moved(long tick, double roughRow) {
		rough = Math.max(rough, roughRow);
		if (speed > TrackBeltSpeed.MOVING) movingAt = tick;
		if (speed > 0.3 || load > 0.02 || engine > TrackGearbox.IDLE + 0.02) activeAt = tick;
	}

	private void side(boolean right, int state, boolean drive, double worst) {
		if (right) {
			hasRight = true;
			rightState = state;
			rightDrive = drive;
			rightHp = worst;
		} else {
			hasLeft = true;
			leftState = state;
			leftDrive = drive;
			leftHp = worst;
		}
	}
}
