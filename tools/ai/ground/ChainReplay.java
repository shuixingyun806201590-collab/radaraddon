import com.yourname.radaraddon.ai.ground.GroundBench;
import com.yourname.radaraddon.ai.ground.GroundDriveOutput;
import com.yourname.radaraddon.ai.ground.GroundNavBridge;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Locale;

/**
 * GV-6：GroundChainBench 的回放 JSON（GV-2 格式 radaraddon-ground-nav-replay-1 + 可选扩展字段 "drv"，见 docs/ai/assets/ground_nav/replay-format.md）。
 * 只在 {@code -Dchain.replay=DIR} 时启用（{@code -Dchain.frame=N} 每 N 个 AI tick 一帧，默认 5）；不影响闭环台的指标与门。一个场景一个实例。
 */
final class ChainReplay {
	static final String DIR = System.getProperty("chain.replay");
	static final int FRAME = Integer.getInteger("chain.frame", 5);
	static final String[] STATUS = {"IDLE", "DRIVE", "PIVOT", "ARRIVED", "ESCAPE", "STUCK", "NO_HEARTBEAT"};

	final PrintWriter w;
	final int n;
	final GroundRoute[] written;
	final String[] lastEvent;
	final int[] lastStatus;
	final StringBuilder events = new StringBuilder();
	boolean first = true;

	private ChainReplay(PrintWriter w, int n) {
		this.w = w;
		this.n = n;
		written = new GroundRoute[n];
		lastEvent = new String[n];
		lastStatus = new int[n];
		for (int i = 0; i < n; i++) {
			lastEvent[i] = "";
			lastStatus[i] = -1;
		}
	}

	/** 没开回放返回 null。 */
	static ChainReplay open(Scenario sc, SynthTerrain t, int n) {
		if (DIR == null) return null;
		try {
			PrintWriter w = new PrintWriter(new FileWriter(DIR + "/" + sc.name + ".json"));
			synchronized (GroundNavHarness.class) {
				GroundNavHarness.frameEvery = FRAME;
				GroundNavHarness.writeReplayHead(w, sc, t, n, com.yourname.radaraddon.ai.ground.GroundModel.T72);
			}
			return new ChainReplay(w, n);
		} catch (IOException e) {
			throw new IllegalStateException("replay " + DIR + "/" + sc.name + ".json", e);
		}
	}

	/** 每个 AI tick 调一次（物理步之后）：记事件，按 FRAME 写帧。 */
	void tick(long tick, double time, GroundBench.Tank[] tanks, GroundNavPilot[] pilots, GroundPlatoon platoon) {
		for (int i = 0; i < n; i++) {
			GroundNavPilot p = pilots[i];
			if (p.lastEventTick == tick && !p.lastEvent.equals(lastEvent[i])) {
				lastEvent[i] = p.lastEvent;
				event(time, i, p.lastEvent);
			}
			GroundDriveOutput o = tanks[i].lastOut;
			int st = o == null ? -1 : o.status();
			if (st != lastStatus[i]) {
				// DRIVE / IDLE 在每次换路时会闪一下，只记有意义的驾驶员状态
				if (lastStatus[i] >= 0 && st >= com.yourname.radaraddon.ai.ground.GroundDriver.PIVOT) event(time, i, "driver " + STATUS[st]);
				lastStatus[i] = st;
			}
		}
		if (tick % FRAME != 0) return;
		StringBuilder sb = new StringBuilder();
		sb.append(first ? "" : ",").append("{\"t\":").append(String.format(Locale.ROOT, "%.2f", time)).append(",\"v\":[");
		first = false;
		for (int i = 0; i < n; i++) {
			GroundState g = tanks[i].gs();
			com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = pilots[i].intent;
			sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.2f,%.2f,%.2f,%.3f,%.2f,%d,\"%s\",%.2f,%.3f]", g.x(), g.z(), g.y(),
					GroundNavBridge.yawToNavHeading(g.yaw()), g.speed(), in.mode, in.why, in.speed, in.curvature));
		}
		sb.append("]");
		boolean any = false;
		for (int i = 0; i < n; i++) {
			GroundRoute r = pilots[i].route();
			if (r == null || r == written[i]) continue;
			sb.append(any ? "," : ",\"routes\":{").append("\"").append(i).append("\":[");
			for (int p = 0; p < r.n(); p++) sb.append(p > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.1f,%.1f,%.1f]", r.x[p], r.z[p], r.vCap[p]));
			sb.append("]");
			written[i] = r;
			any = true;
		}
		if (any) sb.append("}");
		sb.append(",\"cand\":[");
		for (int i = 0; i < n; i++) {
			sb.append(i > 0 ? "," : "").append("[");
			int c = pilots[i].local.bestCount;
			for (int p = 0; p < c; p += 2) sb.append(p > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.1f,%.1f]", pilots[i].local.bestX[p], pilots[i].local.bestZ[p]));
			sb.append("]");
		}
		sb.append("]");
		// GV-6 扩展：驾驶员（GV-1）状态 / 档位 / 脱困次数 / 侧倾俯仰（度）/ 刹车
		sb.append(",\"drv\":[");
		for (int i = 0; i < n; i++) {
			GroundDriveOutput o = tanks[i].lastOut;
			GroundState g = tanks[i].gs();
			sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "{\"st\":\"%s\",\"gear\":%d,\"att\":%d,\"roll\":%.1f,\"pitch\":%.1f,\"brake\":%.2f}",
					o == null ? "IDLE" : STATUS[o.status()], tanks[i].gear(), o == null ? 0 : o.attempts(), Math.toDegrees(g.roll()), Math.toDegrees(g.pitch()),
					o == null ? 0.0 : o.brake()));
		}
		sb.append("]");
		if (platoon != null) {
			sb.append(String.format(Locale.ROOT, ",\"platoon\":{\"lambda\":%.2f,\"cap\":%.1f,\"slots\":[", platoon.lambda, platoon.suggestedCap));
			for (int i = 0; i < platoon.followers.length; i++) sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.1f,%.1f]", platoon.slotX[i], platoon.slotZ[i]));
			sb.append("]}");
		}
		sb.append("}");
		w.print(sb);
	}

	void event(double time, int veh, String what) {
		events.append(events.length() > 0 ? "," : "").append(String.format(Locale.ROOT, "{\"t\":%.2f,\"veh\":%d,\"what\":\"%s\"}", time, veh, what));
	}

	void close() {
		w.print("],\"source\":\"chain\",\"events\":[" + events + "]}");
		w.close();
	}
}
