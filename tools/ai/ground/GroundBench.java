package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.vehicle.wheel.CarTireMount;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackGearbox;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelCommand;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelGround;
import com.yourname.radaraddon.vehicle.wheel.WheelHeightProbe;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import com.yourname.radaraddon.vehicle.wheel.WheelSpec;
import com.yourname.radaraddon.vehicle.wheel.WheelStepResult;
import com.yourname.radaraddon.vehicle.wheel.WheelTuning;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vehicle.wheel.WheelVehicleSolver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * GV-1 地面 AI 闭环台（离线，无 Minecraft / VS）：真实 {@link WheelVehicleSolver} + {@link WheelGround}（与游戏同一份代码）、
 * 6 自由度刚体（同 test_track_sim 的台架；车体碰撞改成沿 ±x / ±z / 上 最近方向推出：墙、树桩、门框、台阶边）、体素 + 坡面合成地形，
 * 物理 60 Hz、AI 20 Hz。车轮方块实体那一拍用上一拍 AI 写的 {@link GroundDriveOverride} 构造 {@link WheelCommand}（同一函数，最坏一拍延迟）。
 * <p>
 * 模式：identify（辨识 GroundModel 表）、scenarios（场景回归门）、baseline（无覆盖时 WheelCommand 与原式逐字段相同）、perf（主线程微基准）。
 * 输出行 "M 场景 指标 值" / "I 键 值" / "DONE"，由 tools/ai/test_ground_ai.py 判门。
 */
public class GroundBench {
	static final double DT = 1.0 / 60.0;
	static final double BY = 64.0;
	/** 平地地面高度（方块顶）。 */
	static final double G0 = 63.0;
	/** 车体碰墙（水平推出）的刚度倍数。 */
	static final double WALL_STIFF = 10.0;

	// ================= 地形 =================
	public interface Terrain {
		double h(double x, double z);

		default double water(double x, double z) {
			return Double.NEGATIVE_INFINITY;
		}
	}

	/** 体素列：每格 (floor x, floor z) 一个顶高（覆盖底面函数），每格可有水面。 */
	public static final class Vox implements Terrain {
		final Terrain base;
		final Map<Long, Double> cols = new HashMap<>();
		final Map<Long, Double> wet = new HashMap<>();

		public Vox(Terrain base) {
			this.base = base;
		}

		static long key(int x, int z) {
			return ((long) x << 32) ^ (z & 0xffffffffL);
		}

		public Vox col(int x, int z, double top) {
			cols.put(key(x, z), top);
			return this;
		}

		/** 矩形 [x0,x1) × [z0,z1) 的列顶高。 */
		public Vox box(int x0, int x1, int z0, int z1, double top) {
			for (int x = x0; x < x1; x++) for (int z = z0; z < z1; z++) col(x, z, top);
			return this;
		}

		public Vox water(int x0, int x1, int z0, int z1, double level) {
			for (int x = x0; x < x1; x++) for (int z = z0; z < z1; z++) wet.put(key(x, z), level);
			return this;
		}

		@Override
		public double h(double x, double z) {
			Double c = cols.get(key((int) Math.floor(x), (int) Math.floor(z)));
			return c == null ? base.h(x, z) : c;
		}

		@Override
		public double water(double x, double z) {
			Double w = wet.get(key((int) Math.floor(x), (int) Math.floor(z)));
			return w == null ? Double.NEGATIVE_INFINITY : w;
		}
	}

	public static Terrain flat() {
		return (x, z) -> G0;
	}

	/** z ≤ zStart 起上坡（车头 −Z），坡度 deg，最高 rise。 */
	static Terrain ramp(double zStart, double deg, double rise) {
		double t = Math.tan(Math.toRadians(deg));
		return (x, z) -> G0 + Math.max(0.0, Math.min(rise, (zStart - z) * t));
	}

	/** 下坡：z ≥ zStart 是 G0 + drop 的平台，往 −Z 下坡到 G0。 */
	static Terrain rampDown(double zStart, double deg, double drop) {
		double t = Math.tan(Math.toRadians(deg));
		return (x, z) -> G0 + Math.max(0.0, Math.min(drop, drop - (zStart - z) * t));
	}

	/** 横坡：往 +X 升高 deg。 */
	static Terrain side(double deg) {
		double t = Math.tan(Math.toRadians(deg));
		return (x, z) -> G0 + x * t;
	}

	// ================= 车 =================
	public interface Ctl {
		/** 本拍给 {左, 右, 刹车}；null = 用驾驶员。 */
		double[] cmd(Tank t);
	}

	/**
	 * GV-3 真蓝图 t72.nbt 组装后的车（{@link T72Hull}，由 ground_blueprint.py 生成）：重型履带两侧各 N 格、车宽 W 格（履带在 x = 0 与 W − 1），车头 −Z；
	 * 质量 / 惯量 / 质心按方块表（VS vs_mass）累加；炮塔 + 炮是结构实体，VS 不计其质量，也不参与地形碰撞。车体系 → 台架：x = r + (W − 1) / 2、z = fMax − f、y = BY + u。
	 */
	public static final class Tank {
		public final WheelKind kind;
		public final int N, W;
		final double R, TRAVEL;
		/** 车体外形（含油桶）长 / 宽 m（给 GroundModel.length / width）。 */
		public final double lengthM, widthM;
		public double mass, ix, iy, iz;
		public WheelVec comShip;
		public WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
		double qx, qy, qz, qw = 1;
		WheelVec[] anchors;
		boolean[] rightSide;
		WheelVec[] hullPts;
		WheelSpec[] specs;
		final WheelVehicleSolver solver = new WheelVehicleSolver();
		public Terrain terrain;
		public long step;
		long gameTime = 1000;
		/** 方块"加速度"设定：履带 = 功率重量比 ÷ 10 hp/t（默认 2 = 20 hp/t）。 */
		double accel = 2.0;
		GroundDriveOverride ovr, ovrNext;
		WheelStepResult last;
		int[] dmg;
		double climbF, climbR;
		final WheelVec fwdShip = new WheelVec(0, 0, -1);
		public GroundDriver driver;
		public GroundDriveIntent intent;
		public double intentAge;
		public GroundDriveOutput lastOut;
		public Ctl ctl;
		public double maxRoll, maxPitch, wallPush, maxPen;
		public int liftoffs;
		boolean[] wasOn;

		public Tank(Terrain terrain, double x0, double z0, double yaw, double drop) {
			this(terrain, x0, z0, yaw, drop, 0.0);
		}

		public Tank(Terrain terrain, double x0, double z0, double yaw, double drop, double roll) {
			kind = WheelKind.TRACK_HEAVY;
			R = kind.radius;
			TRAVEL = kind.travel;
			this.terrain = terrain;
			// ---- 真蓝图方块表（车体系 r / u / f → 台架 x / y / z）----
			int rMin = Integer.MAX_VALUE, rMax = Integer.MIN_VALUE, fMin = Integer.MAX_VALUE, fMax = Integer.MIN_VALUE;
			for (double[] b : T72Hull.BLOCKS) {
				rMin = Math.min(rMin, (int) b[0]);
				rMax = Math.max(rMax, (int) b[0]);
				fMin = Math.min(fMin, (int) b[2]);
				fMax = Math.max(fMax, (int) b[2]);
			}
			W = rMax - rMin + 1;
			int fTrackMin = Integer.MAX_VALUE, fTrackMax = Integer.MIN_VALUE;
			for (int[] tr : T72Hull.TRACKS) {
				fTrackMin = Math.min(fTrackMin, tr[1]);
				fTrackMax = Math.max(fTrackMax, tr[1]);
			}
			N = fTrackMax - fTrackMin + 1;
			lengthM = fMax - fMin + 1;
			widthM = W;
			List<double[]> blocks = new ArrayList<>();
			for (double[] b : T72Hull.BLOCKS) blocks.add(new double[]{b[0] - rMin + 0.5, BY + b[1] + 0.5, fMax - b[2] + 0.5, b[3]});
			double m = 0, cx = 0, cy = 0, cz = 0;
			for (double[] b : blocks) {
				m += b[3];
				cx += b[0] * b[3];
				cy += b[1] * b[3];
				cz += b[2] * b[3];
			}
			mass = m;
			comShip = new WheelVec(cx / m, cy / m, cz / m);
			for (double[] b : blocks) {
				double dx = b[0] - comShip.x, dy = b[1] - comShip.y, dz = b[2] - comShip.z, self = b[3] / 6.0;
				ix += b[3] * (dy * dy + dz * dz) + self;
				iy += b[3] * (dx * dx + dz * dz) + self;
				iz += b[3] * (dx * dx + dy * dy) + self;
			}
			// ---- 履带挂点：左侧（r < 0）在前，各侧从车头到车尾（cellType 用下标 % N 判端格）----
			anchors = new WheelVec[2 * N];
			rightSide = new boolean[2 * N];
			WheelVec left = new WheelVec(-1, 0, 0), right = new WheelVec(1, 0, 0);
			int[] filled = new int[2 * N];
			for (int[] tr : T72Hull.TRACKS) {
				boolean rs = tr[0] > 0;
				int k = fTrackMax - tr[1];
				int i = (rs ? N : 0) + k;
				anchors[i] = CarTireMount.anchor(tr[0] - rMin, (int) BY, fMax - tr[1], rs ? right : left, kind);
				rightSide[i] = rs;
				filled[i]++;
			}
			for (int f : filled) if (f != 1) throw new IllegalStateException("T72Hull.TRACKS: 两侧各 N 格连续的履带表坏了");
			// ---- 车体碰撞点（按方块格：底面网格 + 无邻格的侧面 + 顶面）----
			List<WheelVec> pts = new ArrayList<>();
			java.util.Set<Long> cells = new java.util.HashSet<>();
			for (double[] b : blocks) cells.add(cellKey((int) Math.floor(b[0]), (int) Math.floor(b[1] - BY), (int) Math.floor(b[2])));
			java.util.Set<String> seen = new java.util.HashSet<>();
			for (double[] b : blocks) {
				int bx = (int) Math.floor(b[0]), by = (int) Math.floor(b[1] - BY), bz = (int) Math.floor(b[2]);
				if (!cells.contains(cellKey(bx, by - 1, bz))) for (int i = 0; i <= 2; i++) for (int k = 0; k <= 2; k++) addPt(pts, seen, bx + i * 0.5, BY + by, bz + k * 0.5);
				if (!cells.contains(cellKey(bx, by + 1, bz))) for (int i = 0; i <= 2; i++) for (int k = 0; k <= 2; k++) addPt(pts, seen, bx + i * 0.5, BY + by + 1.0, bz + k * 0.5);
				for (double y : new double[]{BY + by + 0.1, BY + by + 0.5, BY + by + 0.9}) {
					if (!cells.contains(cellKey(bx - 1, by, bz))) for (int k = 0; k <= 2; k++) addPt(pts, seen, bx, y, bz + k * 0.5);
					if (!cells.contains(cellKey(bx + 1, by, bz))) for (int k = 0; k <= 2; k++) addPt(pts, seen, bx + 1.0, y, bz + k * 0.5);
					if (!cells.contains(cellKey(bx, by, bz - 1))) for (int i = 0; i <= 2; i++) addPt(pts, seen, bx + i * 0.5, y, bz);
					if (!cells.contains(cellKey(bx, by, bz + 1))) for (int i = 0; i <= 2; i++) addPt(pts, seen, bx + i * 0.5, y, bz + 1.0);
				}
			}
			hullPts = pts.toArray(new WheelVec[0]);
			int[] pr = TrackPose.presets(kind)[0];
			climbF = TrackPose.climbBlocks(kind, true, pr[0]);
			climbR = TrackPose.climbBlocks(kind, false, pr[0]);
			// 航向 yaw（右正）= 绕 +Y 转 −yaw；侧倾 roll（右侧抬起正）= 绕 +Z 转 roll；q = q偏航 · q侧倾
			double a = -yaw / 2, b = roll / 2;
			double s1 = Math.sin(a), w1 = Math.cos(a), s2 = Math.sin(b), w2 = Math.cos(b);
			qw = w1 * w2;
			qx = s1 * s2;
			qy = s1 * w2;
			qz = w1 * s2;
			double hubShip = anchors[0].y - CarTireMount.staticHubDrop(kind);
			pos = new WheelVec(x0, terrain.h(x0, z0) + drop + R - hubShip + comShip.y, z0);
			specs = new WheelSpec[2 * N];
			wasOn = new boolean[2 * N];
			driver = new GroundDriver(GroundModel.T72);
			intent = GroundDriveIntent.STOP;
			refresh();
		}

		static long cellKey(int x, int y, int z) {
			return ((long) x << 40) ^ ((long) (y & 0xfffff) << 20) ^ (z & 0xfffff);
		}

		static void addPt(List<WheelVec> pts, java.util.Set<String> seen, double x, double y, double z) {
			String k = x + "," + y + "," + z;
			if (seen.add(k)) pts.add(new WheelVec(x, y, z));
		}

		int cellType(int i) {
			int k = i % N;
			return N == 1 ? TrackPose.SINGLE : k == 0 ? TrackPose.FRONT_END : k == N - 1 ? TrackPose.REAR_END : TrackPose.MID;
		}

		WheelFrame rot() {
			return WheelFrame.fromQuaternion(qx, qy, qz, qw);
		}

		WheelBodyState state() {
			return new WheelBodyState(pos, comShip, rot(), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz});
		}

		long nanos() {
			return Math.round(step * DT * 1e9);
		}

		public GroundState gs() {
			return GroundState.of(state(), fwdShip);
		}

		/** 车轮方块实体那一拍：采地形条带，用覆盖构造 WheelCommand（与 WheelBlockEntityBase 同一函数；没有 Create 转速、没有红石）。 */
		void refresh() {
			WheelBodyState b = state();
			WheelVec fwd = b.rot().apply(fwdShip);
			Terrain t = terrain;
			WheelHeightProbe probe = (x, z, top, bottom) -> {
				double g = t.h(x, z);
				return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN;
			};
			int[] pr = TrackPose.presets(kind)[0];
			for (int i = 0; i < 2 * N; i++) {
				WheelVec an = b.toWorld(anchors[i]);
				double along = b.pointVelocity(an).dot(fwd);
				boolean bare = dmg != null && (dmg[i] & WheelCommand.TRACK_BARE) != 0;
				double[] sh = bare ? TrackDamage.bareShoe(kind, cellType(i), pr[0], pr[1]) : TrackPose.shoe(kind, cellType(i), pr[0], pr[1]);
				WheelGround g = WheelGround.sample(probe, an, fwd, along, TrackPose.shoeReach(kind, sh), TRAVEL, nanos(), along >= 0 ? climbF : climbR,
						true, TrackPose.sideHalf(kind));
				WheelCommand c = GroundDriveOverride.command(ovr, gameTime, kind, anchors[i], fwdShip, 0.0, 0.0, 1.0, 0.0, accel, 0.0, Double.NaN,
						dmg == null ? 0 : dmg[i]);
				specs[i] = new WheelSpec(i, anchors[i], fwdShip, kind, g.withShoe(sh), c, nanos());
			}
		}

		/** 一个游戏 tick（20 Hz）：车轮先用上一拍 AI 写的覆盖（最坏一拍延迟），AI（驾驶员或开环）再写这一拍的。 */
		void gameTick() {
			gameTime++;
			ovr = ovrNext;
			refresh();
			double[] c = ctl == null ? null : ctl.cmd(this);
			if (c == null) {
				lastOut = driver.step(gs(), intent, intentAge, 0.05);
				c = new double[]{lastOut.left(), lastOut.right(), lastOut.brake()};
			}
			ovrNext = GroundDriveOverride.drive(c[0], c[1], c[2], fwdShip, comShip, gameTime);
		}

		public void tick() {
			if (step % 3 == 0) gameTick();
			WheelBodyState b = state();
			WheelStepResult r = solver.step(b, specs, DT, nanos());
			last = r;
			WheelVec contactF = r.force(), t = r.torque();
			double kh = mass * WheelTuning.G / (0.01 * hullPts.length), mh = mass / hullPts.length, ch = 2 * Math.sqrt(kh * mh);
			for (WheelVec hp : hullPts) {
				WheelVec p = b.toWorld(hp);
				WheelVec pv = b.pointVelocity(p);
				if (p.y < terrain.water(p.x, p.z)) {
					// 水阻（近似；VS 浮力 / 进水不建模）：浸水的碰撞点按质量份额 0.8 /s 阻尼
					WheelVec hf = pv.mul(-0.8 * mh);
					contactF = contactF.add(hf);
					t = t.add(p.sub(pos).cross(hf));
				}
				double g = terrain.h(p.x, p.z);
				if (!(p.y < g)) continue;
				double pen = g - p.y;
				double esc = 99;
				int ax = 0, sg = 0;
				for (int a = 0; a < 2; a++) {
					for (int s = -1; s <= 1; s += 2) {
						for (int q = 1; q <= 24; q++) {
							double d = q / 32.0;
							if (d >= esc) break;
							double hx = a == 0 ? terrain.h(p.x + s * d, p.z) : terrain.h(p.x, p.z + s * d);
							if (hx <= p.y) {
								esc = d;
								ax = a;
								sg = s;
								break;
							}
						}
					}
				}
				WheelVec hf;
				if (esc < pen) {
					maxPen = Math.max(maxPen, esc);
					wallPush += DT / hullPts.length;
					// 墙面 10 倍刚度（整车有效质量远大于点质量，60 Hz 仍稳）：1 格宽的树桩 / 门框挡得住，不被挤穿
					double vn = ax == 0 ? pv.x * sg : pv.z * sg;
					double fn = Math.max(0, WALL_STIFF * kh * esc - Math.sqrt(WALL_STIFF) * ch * vn);
					WheelVec nrm = ax == 0 ? new WheelVec(sg, 0, 0) : new WheelVec(0, 0, sg);
					WheelVec vt = pv.reject(nrm);
					double vtl = vt.length();
					WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
					hf = nrm.mul(fn).add(ft);
				} else {
					maxPen = Math.max(maxPen, pen);
					double fn = Math.max(0, kh * pen - ch * pv.y);
					WheelVec vt = new WheelVec(pv.x, 0, pv.z);
					double vtl = vt.length();
					WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
					hf = new WheelVec(0, fn, 0).add(ft);
				}
				contactF = contactF.add(hf);
				t = t.add(p.sub(pos).cross(hf));
			}
			WheelVec total = contactF.add(new WheelVec(0, -mass * WheelTuning.G, 0));
			WheelFrame m = rot();
			WheelVec wb = m.unapply(omega);
			WheelVec lb = new WheelVec(ix * wb.x, iy * wb.y, iz * wb.z);
			WheelVec tb = m.unapply(t).sub(wb.cross(lb));
			WheelVec dwb = new WheelVec(tb.x / ix, tb.y / iy, tb.z / iz);
			omega = omega.add(m.apply(dwb).mul(DT));
			vel = vel.add(total.mul(DT / mass));
			pos = pos.add(vel.mul(DT));
			double ox = omega.x, oy = omega.y, oz = omega.z;
			double nx = qx + 0.5 * DT * (ox * qw + oy * qz - oz * qy);
			double ny = qy + 0.5 * DT * (oy * qw + oz * qx - ox * qz);
			double nz = qz + 0.5 * DT * (oz * qw + ox * qy - oy * qx);
			double nw = qw + 0.5 * DT * (-ox * qx - oy * qy - oz * qz);
			double nl = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
			qx = nx / nl;
			qy = ny / nl;
			qz = nz / nl;
			qw = nw / nl;
			step++;
			GroundState s = gs();
			maxRoll = Math.max(maxRoll, Math.abs(Math.toDegrees(s.roll())));
			maxPitch = Math.max(maxPitch, Math.abs(Math.toDegrees(s.pitch())));
			for (int i = 0; i < 2 * N; i++) {
				boolean on = r.compression()[i] > 0;
				if (wasOn[i] && !on) liftoffs++;
				wasOn[i] = on;
			}
		}

		public void run(double seconds) {
			int n = (int) Math.round(seconds / DT);
			for (int i = 0; i < n; i++) tick();
		}

		public double time() {
			return step * DT;
		}

		public double comHeight() {
			return pos.y - terrain.h(pos.x, pos.z);
		}

		/** GV-4：船 → 世界四元数 {x, y, z, w}（给炮塔台架当 VS 的 shipToWorldRotation）。 */
		public double[] rotation() {
			return new double[]{qx, qy, qz, qw};
		}

		/** GV-4：车体系点 → 世界（台架车体系：x = r + (W − 1)/2、y = BY + u、z = fMax − f，车头 −Z）。 */
		public WheelVec toWorld(WheelVec shipPoint) {
			return state().toWorld(shipPoint);
		}

		public WheelVec pointVelocity(WheelVec worldPoint) {
			return state().pointVelocity(worldPoint);
		}

		/** GV-4：给一侧全部履带格打 TR-4 损伤标志（{@code WheelCommand.TRACK_*}；0 = 修好），模拟穿甲打断履带后的原地死战。 */
		public void setTrackDamage(boolean right, int flags) {
			if (dmg == null) dmg = new int[2 * N];
			for (int i = 0; i < 2 * N; i++) if (rightSide[i] == right) dmg[i] = flags;
		}

		public void resetStats() {
			maxRoll = 0;
			maxPitch = 0;
			wallPush = 0;
			maxPen = 0;
			liftoffs = 0;
		}
	}

	static void out(StringBuilder sb, String scen, String key, double v) {
		sb.append("M ").append(scen).append(' ').append(key).append(' ').append(String.format(Locale.ROOT, "%.6g", v)).append('\n');
	}

	static void idOut(StringBuilder sb, String key, double v) {
		sb.append("I ").append(key).append(' ').append(String.format(Locale.ROOT, "%.6g", v)).append('\n');
	}

	static Ctl fixed(double l, double r, double brake) {
		double[] c = {l, r, brake};
		return t -> c;
	}

	/** 保速开环：两侧均值 = 目标 v 夹在实际速度 ±{@link GroundDriver#RAMP} 内（同驾驶员），再 ±delta。 */
	static Ctl hold(double v, double delta, double vTop) {
		return t -> {
			double sp = t.gs().speed();
			double m = Math.max(sp - GroundDriver.RAMP, Math.min(sp + GroundDriver.RAMP, v));
			return new double[]{Math.min(vTop, m + delta), m - delta, 0};
		};
	}

	static double vTop() {
		return 256.0 * WheelKind.TRACK_HEAVY.speedPerRpm;
	}

	// ================= 辨识 =================
	/** 平地起步给远超极速的目标：各档实际到过的最高速、0 → 5 / 0 → 10 m/s 用时、极速。 */
	static String identifyTop() {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(flat(), 0, 0, 0, 0.0);
		t.ctl = fixed(0, 0, 1);
		t.run(2.0);
		t.ctl = fixed(20, 20, 0);
		double t5 = -1, t10 = -1, top = 0, t0 = t.time();
		double[] seen = new double[7];
		for (int i = 0; i < 60 * 60; i++) {
			t.tick();
			double v = t.gs().speed();
			top = Math.max(top, v);
			int g = Math.abs(t.solver.gearbox().gear());
			if (g >= 1 && g <= 6) seen[g] = Math.max(seen[g], v);
			if (t5 < 0 && v >= 5) t5 = t.time() - t0;
			if (t10 < 0 && v >= 10) t10 = t.time() - t0;
		}
		for (int g = 1; g <= 6; g++) {
			idOut(sb, "gearTop" + g, g == 6 ? Math.min(TrackGearbox.gearTop(g, vTop()), top) : TrackGearbox.gearTop(g, vTop()));
			idOut(sb, "gearSeen" + g, seen[g]);
		}
		idOut(sb, "top", top);
		idOut(sb, "vTop", vTop());
		idOut(sb, "accel", t5 > 0 ? 5.0 / t5 : 0);
		idOut(sb, "accel10", t10 > 0 ? 10.0 / t10 : 0);
		idOut(sb, "mass", t.mass);
		return sb.toString();
	}

	/** 10 m/s 满刹（抱死滑行）的平均减速度；顺带静载质心离地、轮距、几何侧翻角。 */
	static String identifyBrake() {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(flat(), 0, 0, 0, 0.0);
		t.ctl = fixed(0, 0, 1);
		t.run(2.0);
		double hc = t.comHeight();
		t.ctl = hold(10, 0, vTop());
		for (int i = 0; i < 60 * 30 && t.gs().speed() < 9.95; i++) t.tick();
		t.run(1.0);
		double v0 = t.gs().speed();
		WheelVec p0 = t.pos;
		t.ctl = fixed(Double.NaN, Double.NaN, 1);
		for (int i = 0; i < 60 * 20 && t.gs().speed() > 0.05; i++) t.tick();
		double d = t.pos.sub(p0).length();
		idOut(sb, "brakeV0", v0);
		idOut(sb, "brakeDist", d);
		idOut(sb, "brakeDecel", v0 * v0 / (2 * d));
		idOut(sb, "comHeight", hc);
		double gauge = t.anchors[t.N].x - t.anchors[0].x;
		idOut(sb, "gauge", gauge);
		idOut(sb, "tipSlope", Math.toDegrees(Math.atan(gauge / 2 / hc)));
		idOut(sb, "tipLatG", gauge / 2 / hc);
		idOut(sb, "sideHalf", TrackPose.sideHalf(t.kind));
			// 车高 = 舱盖顶离地（蓝图 2.69 m：车体层 0.5 + 1 + 炮塔层 1 + 舱盖 3/16；静载下沉已含在 hc）；外形长 / 宽按方块表
			idOut(sb, "height", BY + 2.0 + 3.0 / 16.0 - t.comShip.y + hc);
			idOut(sb, "length", t.lengthM);
			idOut(sb, "width", t.widthM);
		return sb.toString();
	}

	/**
	 * 原地转向：两侧 ±Δ。变速箱原地转向挂 1 档（TrackGearbox.choose），履带线速度到不了 1 档最高车速以上 → Δ 取到 1 档最高车速为止
	 * （求解器差速部分不受变速箱封顶，台架上更大的 Δ 转得更快，但那不是发动机给得出的）。
	 */
	static String identifyPivot() {
		StringBuilder sb = new StringBuilder();
		double top1 = TrackGearbox.gearTop(1, vTop());
		double best = 0;
		for (double d : new double[]{0.5, 1.0, top1}) {
			Tank t = new Tank(flat(), 0, 0, 0, 0.0);
			t.ctl = fixed(0, 0, 1);
			t.run(2.0);
			WheelVec p0 = t.pos;
			t.resetStats();
			t.ctl = fixed(d, -d, 0);
			t.run(4.0);
			double rate = 0;
			for (int i = 0; i < 120; i++) {
				t.tick();
				rate += t.gs().yawRate() / 120;
			}
			double drift = t.pos.sub(p0).length();
			String k = String.format(Locale.ROOT, "pivot_d%.2f_", d);
			idOut(sb, k + "rate", rate);
			idOut(sb, k + "drift", drift);
			idOut(sb, k + "lift", t.liftoffs);
			if (d == top1 && t.liftoffs == 0 && drift < 1.0) best = rate;
		}
		idOut(sb, "pivot0", best);
		idOut(sb, "pivotDelta", top1);
		return sb.toString();
	}

	/**
	 * 行进中转向：保速（{@link #hold}），两侧差 ±f·v；稳态（2.5 s 后 1.5 s 平均）的速度与偏航角速度、侧倾、离地。
	 * 速度表由脚本按"实际速度 ≥ 该档 90% 时做得到的最大角速度（侧倾 ≤ 8°、不离地）"汇总。
	 */
	static String identifyTurn(double v) {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(flat(), 0, 0, 0, 0.0);
		t.ctl = fixed(0, 0, 1);
		t.run(2.0);
		t.ctl = hold(v, 0.0, vTop());
		for (int i = 0; i < 60 * 40 && t.gs().speed() < v - 0.15; i++) t.tick();
		t.run(1.0);
		for (double f : new double[]{0.02, 0.04, 0.06, 0.08, 0.1, 0.12, 0.15, 0.2, 0.25, 0.3, 0.4, 0.6, 0.8, 1.0}) {
			t.resetStats();
			t.ctl = hold(v, f * v, vTop());
			t.run(2.5);
			double rate = 0, sp = 0;
			for (int i = 0; i < 90; i++) {
				t.tick();
				rate += t.gs().yawRate() / 90;
				sp += t.gs().speed() / 90;
			}
			String k = String.format(Locale.ROOT, "turn_v%02.0f_f%.2f_", v, f);
			idOut(sb, k + "rate", rate);
			idOut(sb, k + "speed", sp);
			idOut(sb, k + "roll", t.maxRoll);
			idOut(sb, k + "lift", t.liftoffs);
			idOut(sb, k + "delta", f * v);
			t.ctl = hold(v, 0.0, vTop());
			for (int i = 0; i < 60 * 20 && t.gs().speed() < v - 0.2; i++) t.tick();
			t.run(0.5);
		}
		return sb.toString();
	}

	/** 静止起步直上坡：坡 8 m 高，车头前 1.5 m 起坡，目标 6 m/s；记坡上最低速度。 */
	static String identifyClimb(double deg) {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(ramp(-5.0, deg, 8.0), 0, 0, 0, 0.0);
		t.ctl = fixed(0, 0, 1);
		t.run(2.0);
		double y0 = t.pos.y;
		t.ctl = fixed(6, 6, 0);
		double minV = 99;
		boolean top = false;
		for (int i = 0; i < 60 * 40 && !top; i++) {
			t.tick();
			if (t.pos.y - y0 > 1.0 && t.pos.y - y0 < 7.0) minV = Math.min(minV, t.gs().speed());
			top = t.pos.y - y0 >= 7.8 && t.pos.z < -5.0 - 8.0 / Math.tan(Math.toRadians(deg)) - 2;
		}
		idOut(sb, String.format(Locale.ROOT, "climb_%.0f", deg), top ? 1 : 0);
		idOut(sb, String.format(Locale.ROOT, "climbMinV_%.0f", deg), top ? minV : 0);
		return sb.toString();
	}

	/** 静止起步上台阶（格）：车头前 2.5 m，目标 3 m/s；记顶着台阶不动（&lt; 0.3 m/s）最长多久（磨上去的不算能上）。 */
	static String identifyStep(double h) {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank((x, z) -> z < -6.0 ? G0 + h : G0, 0, 0, 0, 0.0);
		t.ctl = fixed(0, 0, 1);
		t.run(2.0);
		double y0 = t.pos.y;
		t.ctl = fixed(3, 3, 0);
		double stall = 0, worst = 0;
		boolean moving = false;
		for (int i = 0; i < 60 * 25; i++) {
			t.tick();
			double v = t.gs().speed();
			if (v > 1.0) moving = true;
			stall = moving && v < 0.3 && t.pos.z > -14 ? stall + DT : 0;
			worst = Math.max(worst, stall);
		}
		boolean up = t.pos.y - y0 >= h - 0.1 && t.pos.z < -12;
		idOut(sb, String.format(Locale.ROOT, "step_%.2f", h), up ? 1 : 0);
		idOut(sb, String.format(Locale.ROOT, "stepStall_%.2f", h), worst);
		return sb.toString();
	}

	/** 楼梯坡：每 run 格升 1 格（MC 地形的"坡"），共 6 格高，静止起步目标 4 m/s；到顶且顶着不动 ≤ 1 s 才算能上。 */
	static String identifyStairs(int run) {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank((x, z) -> z < -6.0 ? G0 + Math.min(6.0, Math.floor((-6.0 - z) / run) + 1) : G0, 0, 0, 0, 0.0);
		t.ctl = fixed(0, 0, 1);
		t.run(2.0);
		double y0 = t.pos.y;
		t.ctl = fixed(4, 4, 0);
		double stall = 0, worst = 0;
		boolean moving = false, top = false;
		for (int i = 0; i < 60 * 45 && !top; i++) {
			t.tick();
			double v = t.gs().speed();
			if (v > 1.0) moving = true;
			stall = moving && v < 0.3 ? stall + DT : 0;
			worst = Math.max(worst, stall);
			top = t.pos.y - y0 >= 5.8;
		}
		idOut(sb, "stairs_" + run, top ? 1 : 0);
		idOut(sb, "stairsStall_" + run, worst);
		idOut(sb, "stairsDeg_" + run, Math.toDegrees(Math.atan(1.0 / run)));
		return sb.toString();
	}

	/** 横坡：刹车驻车 8 s 溜多远；再沿坡 4 m/s 走 15 s，每 10 m 横移多少、侧倾最大多少。 */
	static String identifySide(double deg) {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(side(deg), 0, 0, 0, 0.35, Math.toRadians(deg));
		t.ctl = fixed(0, 0, 1);
		t.run(3.0);
		WheelVec p0 = t.pos;
		t.resetStats();
		t.run(8.0);
		double slide = new WheelVec(t.pos.x - p0.x, 0, t.pos.z - p0.z).length();
		double parkRoll = t.maxRoll;
		t.ctl = hold(4, 0, vTop());
		WheelVec p1 = t.pos;
		t.run(15.0);
		double along = p1.z - t.pos.z, lat = Math.abs(t.pos.x - p1.x);
		String k = String.format(Locale.ROOT, "side_%.0f_", deg);
		idOut(sb, k + "slide", slide);
		idOut(sb, k + "parkRoll", parkRoll);
		idOut(sb, k + "drift", along > 1 ? lat / along * 10 : 99);
		idOut(sb, k + "maxRoll", t.maxRoll);
		idOut(sb, k + "along", along);
		return sb.toString();
	}

	// ================= 场景 =================
	/** 一个场景：地形、起点、航点（最后一个是停车点）、时限；中间航点给航向意图（纯追踪，到 3 m 换下一个，代 GV-2），最后一个给停车点意图。 */
	static final class Scen {
		final String name;
		final Terrain terrain;
		final double x0, z0, yaw0, timeout;
		final double[][] wps;
		boolean expectArrive = true;
		double heartbeatLossAt = Double.NaN;
		double startRoll;

		Scen(String name, Terrain terrain, double x0, double z0, double yaw0, double timeout, double[][] wps) {
			this.name = name;
			this.terrain = terrain;
			this.x0 = x0;
			this.z0 = z0;
			this.yaw0 = yaw0;
			this.timeout = timeout;
			this.wps = wps;
		}
	}

	static List<Scen> scenarios() {
		List<Scen> l = new ArrayList<>();
		l.add(new Scen("flat", flat(), 0, 0, 0, 40, new double[][]{{0, -60, 10}}));
		l.add(new Scen("behind", flat(), 0, 0, 0, 40, new double[][]{{6, 40, 8}}));
		l.add(new Scen("reverse", flat(), 0, 0, 0, 40, new double[][]{{0, 20, -3}}));
		l.add(new Scen("diag", flat(), 0, 0, 0, 40, new double[][]{{30, -30, 8}}));
		l.add(new Scen("fast_stop", flat(), 0, 0, 0, 30, new double[][]{{0, -60, 14}}));
		l.add(new Scen("slope_up", ramp(-8.0, 25, 8.0), 0, 0, 0, 50, new double[][]{{0, -40, 6}}));
		l.add(new Scen("slope_down", rampDown(-8.0, 25, 8.0), 0, 0, 0, 50, new double[][]{{0, -40, 10}}));
		l.add(new Scen("step1", (x, z) -> z < -8.0 ? G0 + 1 : G0, 0, 0, 0, 40, new double[][]{{0, -25, 4}}));
		Scen wall = new Scen("step2", (x, z) -> z < -8.0 ? G0 + 2 : G0, 0, 0, 0, 120, new double[][]{{0, -25, 4}});
		wall.expectArrive = false;
		l.add(wall);
		Scen side = new Scen("side15", side(15), 0, 0, 0, 40, new double[][]{{0, -50, 6}});
		side.startRoll = Math.toRadians(15);
		l.add(side);
		l.add(new Scen("ditch", (x, z) -> z < -10.0 && z > -12.0 ? G0 - 1 : G0, 0, 0, 0, 40, new double[][]{{0, -30, 5}}));
		l.add(new Scen("pit", (x, z) -> z < -9.0 && z > -16.0 ? G0 - 1 : G0, 0, 0, 0, 50, new double[][]{{0, -30, 4}}));
		l.add(new Scen("stump", new Vox(flat()).box(0, 1, -16, -15, G0 + 3), 0, 0, 0, 120, new double[][]{{0, -35, 4}}));
		l.add(new Scen("corner", new Vox(flat()).box(-20, 5, -21, -19, G0 + 3).box(-20, -18, -40, -19, G0 + 3), 0, 0, 0, 80,
				new double[][]{{11, -12, 6}, {11, -30, 6}, {0, -30, 4}}));
		// 窄门 7 m（真蓝图车宽 5 m：两侧各 1 m，与 RD-1 路宽 7 / 桥面净宽 7 一致）
		l.add(new Scen("gate", new Vox(flat()).box(-30, -3, -21, -20, G0 + 3).box(4, 30, -21, -20, G0 + 3), -10, 0, 0, 80,
				new double[][]{{0.5, -10, 4}, {0.5, -30, 4}, {0.5, -40, 4}}));
		l.add(new Scen("ford", new Vox((x, z) -> z < -15 && z > -30 ? G0 - 1.0 : G0).water(-20, 20, -30, -15, G0), 0, 0, 0, 50,
				new double[][]{{0, -45, 4}}));
		l.add(new Scen("bumpy", bumpy(), 0, 0, 0, 40, new double[][]{{0, -80, 8}}));
		// 11 m 宽巷道里掉头（真蓝图车体 8 × 5 m 含车尾油桶，对角线 9.43 m：只有原地转得开，边走边转会蹭墙）
		l.add(new Scen("alley_uturn", new Vox(flat()).box(-20, -5, -60, 30, G0 + 3).box(6, 20, -60, 30, G0 + 3), 0.5, 0, 0, 60,
				new double[][]{{0.5, 25, 5}}));
		// 起步就要转：停车点偏 27°、巡航 10 m/s（边加速边转向；两侧都比实际快 1 m/s 以上就饱和、转不过来）
		l.add(new Scen("launch_turn", flat(), 0, 0, 0, 30, new double[][]{{20, -40, 10}}));
		// 8 m/s 蛇形：折线 ±8 m 来回
		l.add(new Scen("slalom", flat(), 0, 0, 0, 40, new double[][]{{0, -20, 8}, {8, -40, 8}, {0, -60, 8}, {8, -80, 8}, {0, -100, 8}, {0, -130, 6}}));
		l.add(new Scen("hill_pivot", ramp(-6.0, 15, 6.0), 0, 0, 0, 60, new double[][]{{0, -30, 5}, {0, -6, 5}}));
		Scen hb = new Scen("heartbeat", flat(), 0, 0, 0, 30, new double[][]{{0, -300, 8}});
		hb.heartbeatLossAt = 8.0;
		hb.expectArrive = false;
		l.add(hb);
		return l;
	}

	/** 颠簸：每格 0 / 0.25 / 0.5 m 的块（确定性随机，起点周围 6 m 平）。 */
	static Terrain bumpy() {
		Vox v = new Vox(flat());
		Random r = new Random(1234);
		for (int x = -6; x < 6; x++) {
			for (int z = -90; z < -6; z++) {
				double p = r.nextDouble();
				if (p < 0.2) v.col(x, z, G0 + 0.5);
				else if (p < 0.45) v.col(x, z, G0 + 0.25);
			}
		}
		return v;
	}

	/** 纯追踪前视距离 m（GV-2 跟线的替身）。 */
	static final double LOOKAHEAD = 6.0;

	/**
	 * GV-2 替身：沿折线（起点 → 各航点）纯追踪——当前段上离车最近的点再往前 {@link #LOOKAHEAD} m 当前视点，给航向意图；
	 * 离终点 {@link #LOOKAHEAD} m 内（或已在最后一段且终点在前视范围内）给停车点意图。返回当前段下标。
	 */
	static int follow(Tank t, Scen sc, int wi, GroundState s) {
		double[][] pts = new double[sc.wps.length + 1][];
		pts[0] = new double[]{sc.x0, sc.z0};
		for (int i = 0; i < sc.wps.length; i++) pts[i + 1] = sc.wps[i];
		int seg = Math.max(wi, 0);
		// 前进到投影已过段尾的段
		while (seg < pts.length - 2) {
			double[] a = pts[seg], b = pts[seg + 1];
			double ux = b[0] - a[0], uz = b[1] - a[1], len = Math.hypot(ux, uz);
			double along = ((s.x() - a[0]) * ux + (s.z() - a[1]) * uz) / len;
			if (along < len - 0.5 && s.distTo(b[0], b[1]) > 3.0) break;
			seg++;
		}
		double[] goal = pts[pts.length - 1];
		double speed = sc.wps[Math.min(seg, sc.wps.length - 1)][2];
		if (seg == pts.length - 2 && (sc.wps.length == 1 || s.distTo(goal[0], goal[1]) < 2 * LOOKAHEAD)) {
			t.intent = GroundDriveIntent.toPoint(goal[0], goal[1], speed);
			return seg;
		}
		double[] a = pts[seg], b = pts[seg + 1];
		double ux = b[0] - a[0], uz = b[1] - a[1], len = Math.hypot(ux, uz);
		ux /= len;
		uz /= len;
		double along = (s.x() - a[0]) * ux + (s.z() - a[1]) * uz;
		double rest = along + LOOKAHEAD;
		double lx, lz;
		if (rest <= len || seg == pts.length - 2) {
			double r = Math.min(rest, len);
			lx = a[0] + ux * r;
			lz = a[1] + uz * r;
		} else {
			double[] c = pts[seg + 2];
			double vx = c[0] - b[0], vz = c[1] - b[1], l2 = Math.hypot(vx, vz), r = Math.min(rest - len, l2);
			lx = b[0] + vx / l2 * r;
			lz = b[1] + vz / l2 * r;
		}
		t.intent = GroundDriveIntent.heading(s.bearingTo(lx, lz), speed);
		return seg;
	}

	/** 到折线（起点 → 各航点）的最短距离 m。 */
	static double polyDist(Scen sc, double x, double z) {
		double best = Double.POSITIVE_INFINITY, ax = sc.x0, az = sc.z0;
		for (double[] w : sc.wps) {
			double ux = w[0] - ax, uz = w[1] - az, l2 = ux * ux + uz * uz;
			double u = l2 > 0 ? Math.max(0, Math.min(1, ((x - ax) * ux + (z - az) * uz) / l2)) : 0;
			best = Math.min(best, Math.hypot(x - (ax + u * ux), z - (az + u * uz)));
			ax = w[0];
			az = w[1];
		}
		return best;
	}

	static String runScen(Scen sc) {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(sc.terrain, sc.x0, sc.z0, sc.yaw0, sc.startRoll > 0 ? 0.35 : 0.0, sc.startRoll);
		t.intent = GroundDriveIntent.STOP;
		t.run(2.5);
		t.resetStats();
		double tStart = t.time();
		int wi = 0;
		double xtrack = 0;
		double arriveT = -1, downV = 0, downLate = 0, downFor = 0, overshoot = 0, maxEsc = 0, maxV = 0, stopT = -1;
		boolean stuck = false, flip = false;
		double[] goal = sc.wps[sc.wps.length - 1];
		double[] from = sc.wps.length > 1 ? sc.wps[sc.wps.length - 2] : new double[]{sc.x0, sc.z0};
		double ux = goal[0] - from[0], uz = goal[1] - from[1], ul = Math.hypot(ux, uz);
		ux /= ul;
		uz /= ul;
		int steps = (int) Math.round(sc.timeout / DT);
		for (int i = 0; i < steps; i++) {
			double el = t.time() - tStart;
			if (t.step % 3 == 0) {
				GroundState s = t.gs();
				wi = follow(t, sc, wi, s);
				t.intentAge = !Double.isNaN(sc.heartbeatLossAt) && el > sc.heartbeatLossAt ? el - sc.heartbeatLossAt : 0.0;
			}
			t.tick();
			GroundState s = t.gs();
			maxV = Math.max(maxV, Math.abs(s.speed()));
			xtrack = Math.max(xtrack, polyDist(sc, s.x(), s.z()));
			if (s.pitch() < -Math.toRadians(10)) {
				downV = Math.max(downV, Math.abs(s.speed()));
				downFor += DT;
				if (downFor > 2.0) downLate = Math.max(downLate, Math.abs(s.speed()));
			} else {
				downFor = 0;
			}
			if (t.maxRoll > 60 || t.maxPitch > 60) flip = true;
			if (t.intent.hasStop()) overshoot = Math.max(overshoot, (s.x() - goal[0]) * ux + (s.z() - goal[1]) * uz);
			GroundDriveOutput o = t.lastOut;
			if (o != null) {
				maxEsc = Math.max(maxEsc, o.attempts());
				if (o.status() == GroundDriver.ARRIVED && arriveT < 0 && t.intent.hasStop()) arriveT = el;
				if (o.status() == GroundDriver.STUCK) stuck = true;
				if (o.status() == GroundDriver.NO_HEARTBEAT && stopT < 0 && Math.abs(s.speed()) < 0.1) stopT = el;
			}
			if (arriveT >= 0 && el > arriveT + 3.0) break;
			if (stuck && o != null && o.status() == GroundDriver.STUCK && Math.abs(s.speed()) < 0.05) break;
			if (stopT >= 0 && el > stopT + 2.0) break;
		}
		GroundState s = t.gs();
		String n = sc.name;
		out(sb, n, "arrived", arriveT >= 0 ? 1 : 0);
		out(sb, n, "time", arriveT >= 0 ? arriveT : 999);
		out(sb, n, "err", s.distTo(goal[0], goal[1]));
		out(sb, n, "overshoot", overshoot);
		out(sb, n, "flip", flip ? 1 : 0);
		out(sb, n, "stuck", stuck ? 1 : 0);
		out(sb, n, "attempts", maxEsc);
		out(sb, n, "maxRoll", t.maxRoll);
		out(sb, n, "maxPitch", t.maxPitch);
		out(sb, n, "wall", t.wallPush);
		out(sb, n, "maxV", maxV);
		out(sb, n, "downV", downV);
		out(sb, n, "xtrack", xtrack);
		out(sb, n, "downLate", downLate);
		out(sb, n, "expect", sc.expectArrive ? 1 : 0);
		out(sb, n, "endV", Math.abs(s.speed()));
		out(sb, n, "endStatus", t.lastOut == null ? -1 : t.lastOut.status());
		out(sb, n, "stopT", stopT >= 0 ? stopT - (Double.isNaN(sc.heartbeatLossAt) ? 0 : sc.heartbeatLossAt) : 999);
		out(sb, n, "rise", t.pos.y - G0 - (t.comShip.y - BY) - 0.5);
		return sb.toString();
	}

	// ================= 基线逐字段 =================
	/**
	 * 20 万组随机输入（全部车轮种类、转速 / 红石 / 收放 / 加长 / 随动 / 损伤标志、NaN 与越界值）：
	 * 没有覆盖、覆盖过期（含时间倒退）、非履带（车轮 / 轮胎 / 起落架）遇到新鲜覆盖、驻车遇到玩家输入 → {@link WheelCommand} 与原式逐字段相同（record equals，
	 * double 按位比）；新鲜覆盖下履带按侧取速度、损伤标志照常。
	 */
	static String baseline() {
		StringBuilder sb = new StringBuilder();
		Random r = new Random(42);
		int n = 0, diffNull = 0, diffStale = 0, diffGear = 0, diffParkInput = 0, freshUsed = 0, flagsKept = 0, flagsN = 0, sideOk = 0, sideN = 0;
		WheelKind[] kinds = WheelKind.values();
		WheelVec fwd = new WheelVec(0, 0, -1);
		WheelVec com = new WheelVec(0, 64, 3);
		for (int i = 0; i < 200000; i++) {
			WheelKind k = kinds[r.nextInt(kinds.length)];
			double brake = r.nextInt(4) == 0 ? 0 : r.nextDouble() * 1.2 - 0.1, steer = r.nextInt(3) == 0 ? 0 : r.nextDouble() * 2.4 - 1.2;
			double dep = r.nextDouble() * 1.1, rpm = r.nextInt(4) == 0 ? 0 : (r.nextDouble() - 0.5) * 600, acc = r.nextInt(5) == 0 ? 0 : r.nextDouble() * 7;
			double ext = r.nextDouble() * 4 - 0.5, cas = r.nextInt(3) == 0 ? (r.nextDouble() - 0.5) * 4 : Double.NaN;
			if (r.nextInt(50) == 0) rpm = Double.NaN;
			if (r.nextInt(50) == 0) brake = Double.NaN;
			int fl = r.nextInt(8);
			WheelVec anchor = new WheelVec(r.nextDouble() * 8 - 4, 64.3, r.nextDouble() * 8);
			WheelVec wf = r.nextBoolean() ? fwd : new WheelVec(0, 0, 1);
			WheelCommand base = new WheelCommand(brake, steer, dep, WheelTuning.driveSpeed(k, rpm), acc, ext, cas, fl);
			long gt = 5000 + r.nextInt(100);
			n++;
			if (!base.equals(GroundDriveOverride.command(null, gt, k, anchor, wf, brake, steer, dep, rpm, acc, ext, cas, fl))) diffNull++;
			long staleTick = r.nextBoolean() ? gt - 3 - r.nextInt(100) : gt + 1 + r.nextInt(5);
			GroundDriveOverride stale = GroundDriveOverride.drive(3, -3, 0.5, fwd, com, staleTick);
			if (!base.equals(GroundDriveOverride.command(stale, gt, k, anchor, wf, brake, steer, dep, rpm, acc, ext, cas, fl))) diffStale++;
			GroundDriveOverride fresh = GroundDriveOverride.drive(3, -3, 0.0, fwd, com, gt - r.nextInt(3));
			WheelCommand fc = GroundDriveOverride.command(fresh, gt, k, anchor, wf, brake, steer, dep, rpm, acc, ext, cas, fl);
			// 吃覆盖的种类（独立列出，不用被测函数判）：只有履带；车轮 / 轮胎 / 起落架一律不受影响
			boolean ground = k == WheelKind.TRACK_LIGHT || k == WheelKind.TRACK_HEAVY;
			if (!ground && !base.equals(fc)) diffGear++;
			if (ground && !base.equals(fc)) freshUsed++;
			if (k.isTrack()) {
				flagsN++;
				boolean ok = fc.track() == fl && ((fl & WheelCommand.TRACK_NO_DRIVE) == 0 || (!fc.driving() && fc.brake() == 0))
						&& ((fl & WheelCommand.TRACK_LOST) == 0 || fc.stowed());
				if (ok) flagsKept++;
				if ((fl & WheelCommand.TRACK_NO_DRIVE) == 0 && acc > 0 && Math.abs(anchor.x) > 0.1) {
					sideN++;
					double want = (anchor.x > 0 ? -3 : 3) * (wf.z < 0 ? 1 : -1);
					if (Math.abs(fc.driveSpeed() - want) < 1e-12) sideOk++;
				}
			}
			boolean input = Double.isFinite(WheelTuning.driveSpeed(k, rpm)) || brake > 0 || steer != 0;
			if (ground && input && !base.equals(GroundDriveOverride.command(GroundDriveOverride.park(fwd, 0), gt, k, anchor,
					wf, brake, steer, dep, rpm, acc, ext, cas, fl))) diffParkInput++;
		}
		out(sb, "baseline", "cases", n);
		out(sb, "baseline", "diffNull", diffNull);
		out(sb, "baseline", "diffStale", diffStale);
		out(sb, "baseline", "diffGear", diffGear);
		out(sb, "baseline", "diffParkInput", diffParkInput);
		out(sb, "baseline", "freshUsed", freshUsed);
		out(sb, "baseline", "flagsKept", flagsN > 0 ? (double) flagsKept / flagsN : 0);
		out(sb, "baseline", "sideOk", sideN > 0 ? (double) sideOk / sideN : 0);
		WheelCommand pc = GroundDriveOverride.command(GroundDriveOverride.park(fwd, 0), 99999, WheelKind.TRACK_HEAVY, new WheelVec(1, 64, 1), fwd,
				0, 0, 1, 0, 2, 0, Double.NaN, 0);
		out(sb, "baseline", "parkBrakes", pc.brake() == 1.0 && !pc.driving() ? 1 : 0);
		return sb.toString();
	}

	// ================= 微基准 =================
	/**
	 * 主线程一车一拍的新增工作：GroundState.of + 驾驶员一拍 + 写一份覆盖 + 14 格履带各走一次 GroundDriveOverride.command
	 * （取代原来的 WheelCommand 构造）；同时测原来 14 次构造作对照。JIT 预热后取 5 轮最好。
	 */
	static String perf() {
		StringBuilder sb = new StringBuilder();
		Tank t = new Tank(flat(), 0, 0, 0, 0.0);
		t.run(1.0);
		WheelBodyState b = t.state();
		GroundDriver d = new GroundDriver(GroundModel.T72);
		GroundDriveIntent in = GroundDriveIntent.toPoint(40, -300, 8);
		Random r = new Random(7);
		int n = 1_000_000;
		double sink = 0;
		long best = Long.MAX_VALUE;
		for (int rep = 0; rep < 6; rep++) {
			long t0 = System.nanoTime();
			for (int i = 0; i < n; i++) {
				GroundState s = GroundState.of(b, t.fwdShip);
				GroundDriveOutput o = d.step(s, in, 0.0, 0.05);
				GroundDriveOverride ov = GroundDriveOverride.drive(o.left(), o.right(), o.brake(), t.fwdShip, t.comShip, i);
				for (int k = 0; k < 14; k++) {
					WheelCommand c = GroundDriveOverride.command(ov, i, WheelKind.TRACK_HEAVY, t.anchors[k], t.fwdShip, 0, 0, 1, 0, 2, 0, Double.NaN, 0);
					sink += c.driveSpeed();
				}
				if ((i & 1023) == 0) {
					b = new WheelBodyState(b.com().add(new WheelVec(r.nextDouble() - 0.5, 0, r.nextDouble() - 0.5)), b.comShip(), b.rot(), b.vel(),
							b.omega(), b.mass(), null);
				}
			}
			if (rep > 0) best = Math.min(best, System.nanoTime() - t0);
		}
		long bestBase = Long.MAX_VALUE;
		for (int rep = 0; rep < 6; rep++) {
			long t0 = System.nanoTime();
			for (int i = 0; i < n; i++) {
				for (int k = 0; k < 14; k++) {
					WheelCommand c = new WheelCommand(0, 0, 1, WheelTuning.driveSpeed(WheelKind.TRACK_HEAVY, i % 7), 2, 0, Double.NaN, 0);
					sink += c.driveSpeed();
				}
			}
			if (rep > 0) bestBase = Math.min(bestBase, System.nanoTime() - t0);
		}
		out(sb, "perf", "nsPerVehicleTick", (double) best / n);
		out(sb, "perf", "nsBaseline14", (double) bestBase / n);
		out(sb, "perf", "sink", Double.isNaN(sink) ? 0 : 1);
		return sb.toString();
	}

	// ================= 入口 =================
	public static void main(String[] args) throws Exception {
		String mode = args.length > 0 ? args[0] : "all";
		String only = args.length > 1 ? args[1] : null;
		List<Callable<String>> jobs = new ArrayList<>();
		if (mode.equals("identify") || mode.equals("all")) {
			jobs.add(GroundBench::identifyTop);
			jobs.add(GroundBench::identifyBrake);
			jobs.add(GroundBench::identifyPivot);
			for (double v : new double[]{2, 4, 6, 8, 10, 12, 14}) jobs.add(() -> identifyTurn(v));
			for (double a : new double[]{15, 20, 25, 30, 32, 34, 36, 38, 40, 42, 44}) jobs.add(() -> identifyClimb(a));
			for (double h : new double[]{0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0}) jobs.add(() -> identifyStep(h));
			for (double a : new double[]{10, 15, 20, 25, 30, 35, 40, 45, 50}) jobs.add(() -> identifySide(a));
			for (int run : new int[]{1, 2, 3, 4}) jobs.add(() -> identifyStairs(run));
		}
		if (mode.equals("scenarios") || mode.equals("all")) {
			for (Scen sc : scenarios()) if (only == null || ("," + only + ",").contains("," + sc.name + ",")) jobs.add(() -> runScen(sc));
		}
		if (mode.equals("baseline") || mode.equals("all")) jobs.add(GroundBench::baseline);
		ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors()));
		List<Future<String>> fs = new ArrayList<>();
		for (Callable<String> j : jobs) fs.add(ex.submit(j));
		StringBuilder all = new StringBuilder();
		for (Future<String> f : fs) all.append(f.get());
		ex.shutdown();
		System.out.print(all);
		if (mode.equals("perf") || mode.equals("all")) System.out.print(perf());
		System.out.println("DONE");
	}
}
