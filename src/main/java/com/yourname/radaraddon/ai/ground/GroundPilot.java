package com.yourname.radaraddon.ai.ground;

import java.util.Locale;

/**
 * 一辆地面 AI 车的运行时（GV-1，主线程）：驾驶员、当前意图与心跳、调试指令、最近一拍的状态与耗时。顶层类，由 {@link GroundPilots} 管。
 */
public final class GroundPilot {
	final long shipId;
	final GroundTraffic traffic = new GroundTraffic();
	GroundDriver driver;
	/** GV-10：上次按车轮种类挑模型的 gameTime；pinned = 生成路径指定了模型（不再自动挑）。 */
	long modelCheck = Long.MIN_VALUE;
	boolean modelPinned;
	GroundDriveIntent intent;
	/** 意图最近一次更新的 gameTime（心跳）。 */
	long intentTick = Long.MIN_VALUE;
	/** 调试指令下的意图（OP 指令自己当心跳源，一直有效，直到 stop / 新的上层意图）。 */
	boolean debug, tactical;
	/** 本船最近一次跑驾驶员的 gameTime（一船多个核心只跑一次）。 */
	long lastTick = Long.MIN_VALUE;
	GroundDriveOutput lastOut;
	GroundState lastState;
	/** 主线程耗时统计（ns，全部 / 次数，调试指令看平均）。 */
	long nanos, runs;

	GroundPilot(long shipId) {
		this.shipId = shipId;
		this.driver = new GroundDriver(GroundModel.T72);
	}

	/** GV-10：换驾驶员模型（履带 T72 / 汽车 IFV_W）；同一个模型不动。 */
	void model(GroundModel m) {
		if (m != null && m != driver.model()) driver = new GroundDriver(m);
	}

	public boolean waitingForTraffic(long now) {
		return lastOut != null && lastOut.status() == GroundDriver.TRAFFIC && (lastTick == now || lastTick == now - 1);
	}

	public boolean holdingAt(long now) {
        return !debug && intent == GroundDriveIntent.STOP && (intentTick == now || intentTick == now-1);
    }

    public boolean hasDebugOrder() {
		return debug;
	}

	public GroundModel model() {
		return driver.model();
	}

	public GroundDriveOutput lastOutput() {
		return lastOut;
	}

	public GroundState lastState() {
		return lastState;
	}

	/** 调试一行（中文）。 */
	public String describe(long gameTime) {
		StringBuilder sb = new StringBuilder();
		GroundDriveOutput o = lastOut;
		GroundState s = lastState;
		sb.append("船").append(shipId).append(' ').append(o == null ? "未运行" : GroundDriver.statusName(o.status()));
		if (model() == GroundModel.IFV8) sb.append(" 八轮步战车测试车型");
		if (model() == GroundModel.TRUCK) sb.append(" 卡车测试车型");
		if (s != null) {
			sb.append(String.format(Locale.ROOT, " 速度%.1fm/s 航向%.0f° 俯仰%.0f° 侧倾%.0f°", s.speed(), Math.toDegrees(s.yaw()),
					Math.toDegrees(s.pitch()), Math.toDegrees(s.roll())));
		}
		if (o != null) {
			if (o.car()) sb.append(String.format(Locale.ROOT, " 汽车 车速%.1f 转向%+.2f 刹%.1f", o.left(), o.steer(), o.brake()));
			else sb.append(String.format(Locale.ROOT, " 左%.1f 右%.1f 刹%.1f", o.left(), o.right(), o.brake()));
			if (!Double.isNaN(o.dist())) sb.append(String.format(Locale.ROOT, " 距停车点%.1fm", o.dist()));
			if (o.attempts() > 0) sb.append(" 脱困").append(o.attempts()).append("次");
			if (!Double.isNaN(o.stuckX())) sb.append(String.format(Locale.ROOT, " 卡在(%.0f,%.0f)", o.stuckX(), o.stuckZ()));
		}
		sb.append(intent == null ? " 无意图" : debug ? " 调试指令" : String.format(Locale.ROOT, " 心跳%.1fs前", (gameTime - intentTick) * 0.05));
		if (runs > 0) sb.append(String.format(Locale.ROOT, " 主线程%.3fms/拍", nanos / 1e6 / runs));
		return sb.toString();
	}
}
