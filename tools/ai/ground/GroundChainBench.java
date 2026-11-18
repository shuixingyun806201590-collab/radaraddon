import com.yourname.radaraddon.ai.ground.GroundBench;
import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundDriveOutput;
import com.yourname.radaraddon.ai.ground.GroundDriver;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundNavBridge;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * GV-INT 闭环台：GV-2 导航（真实 GroundNavPilot / GroundPlatoon，合成地形 SynthTerrain）→ {@link GroundNavBridge} 换算 → GV-1 驾驶员 → 真实
 * WheelVehicleSolver 履带车（{@link GroundBench.Tank}，GV-3 真蓝图质量表，物理 60 Hz / AI 20 Hz）。替身 SimTank 换成真车后跑 GV-2 的场景；
 * 输出 "M 场景 指标 值" 行给 {@code tools/ai/test_ground_chain.py} 判门，"C 名 值" 行是换算单元检查。
 * 用法：java GroundChainBench [all|convert|scenarios] [只跑的场景,逗号分隔]
 */
public final class GroundChainBench {
	/** 真车 + 真地形上多给的时限倍数（真车起步 / 坡上 / 窄处比运动学替身慢）。 */
	static final double TIME_FACTOR = 1.5;

	/** SynthTerrain → GV-1 台架地形：硬格（墙 / 树 / 岩浆）当 3 m 高的墙，水面 = 水底 + 深度。 */
	static final class NavTerrain implements GroundBench.Terrain {
		final SynthTerrain t;

		NavTerrain(SynthTerrain t) {
			this.t = t;
		}

		@Override
		public double h(double x, double z) {
			int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
			if (!t.inside(bx, bz)) return 64.0;
			int i = t.idx(bx, bz);
			int c = t.cls[i];
			if (c == GroundCell.SOLID || c == GroundCell.TREE || c == GroundCell.LAVA) return t.hgt[i] + 3.0;
			return t.standing(i);   // GV-13: a crushable obstacle stands until the bench's crush rule breaks it
		}

		@Override
		public double water(double x, double z) {
			int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
			if (!t.inside(bx, bz)) return Double.NEGATIVE_INFINITY;
			int i = t.idx(bx, bz);
			return t.cls[i] == GroundCell.WATER ? t.hgt[i] + t.depth[i] * 0.25 : Double.NEGATIVE_INFINITY;
		}
	}

	static void out(StringBuilder sb, String scen, String key, double v) {
		sb.append("M ").append(scen).append(' ').append(key).append(' ').append(String.format(Locale.ROOT, "%.6g", v)).append('\n');
	}

	/** GV-9：直线方向是悬崖 / 台阶、旁边有坡道的场景，另跑一遍不寻路的直线对照（{@link #runDirect}）。 */
	static final List<String> DIRECT = Arrays.asList("cliff_terrace", "ledge", "stairs");

	/** 闭环场景：GV-2 场景库里的（按名字），加两个本台专用的。 */
	static List<Scenario> scenarios() {
		List<Scenario> l = new ArrayList<>();
		for (Scenario s : ScenarioLib.all()) {
			switch (s.name) {
				case "flat": case "hills_gentle": case "ridge_climb": case "river_bridge": case "narrow_gate": case "craters": case "forest": case "village":
				case "crossing": case "cliff_terrace": case "ledge": case "stairs":
					l.add(s);
					break;
				default:
			}
		}
		// 掉头：起点朝西、终点在东（导航先给 PIVOT，航向换算要对）
		Scenario u = new Scenario("chain_uturn");
		u.terrain = ScenarioLib.std();
		u.vehicle(-30, 60, ScenarioLib.WEST, 230, 60);
		l.add(u);
		// GV-10 汽车（轮式步战车，前轴转向、不原地转）：同场景换车，名字前缀 car_；地图仍按 T-72 建（同游戏），驾驶 / 局部层按汽车
		for (Scenario s : ScenarioLib.all()) {
			switch (s.name) {
				case "flat": case "hills_gentle": case "craters": case "village":
					s.name = "car_" + s.name;
					l.add(s);
					break;
				default:
			}
		}
		Scenario cu = new Scenario("car_uturn");
		cu.terrain = ScenarioLib.std();
		cu.vehicle(-30, 60, ScenarioLib.WEST, 230, 60);
		l.add(cu);
		// 终点就在满舵转弯圆里（正横 7 m；满舵半径约 9 m）：局部层的圆弧够不着，导航提前交给驾驶员倒出圈再开过去；一开始就在交接距离内
		Scenario cs = new Scenario("car_side_goal");
		cs.terrain = ScenarioLib.std();
		cs.vehicle(-30, 60, ScenarioLib.EAST, -30, 53);
		cs.maxRatio = -1;
		l.add(cs);
		// 2 车编队：领车 + 1 跟随车，开阔地楔形
		Scenario p = new Scenario("chain_platoon2");
		p.terrain = new SynthTerrain(-128, -96, 384, 320, ScenarioLib.FORD);
		p.vehicle(-30, 60, ScenarioLib.EAST, 230, 60);
		p.vehicle(-45, 60, ScenarioLib.EAST, Double.NaN, Double.NaN);
		p.platoon = 1;
		p.maxRatio = -1;
		l.add(p);
		// GV-20: marches on worlds the real road / town generators built (野外道路 / 城镇 / 首都), T-72 and the wheeled IFV ("car_"); only when the
		// test exported them (-Dgw.dir)
		l.addAll(WorldScenes.marches());
		l.addAll(WorldScenes.carMarches());
		l.addAll(sectorMarches());   // PL-016 S5: a town's defenders between its siege sectors
		return l;
	}

	/**
	 * PL-016 S5 (user 11-12: "the tanks in town do not move"): a town's defenders drive between its siege sectors - from the street
	 * nearest each sector's seed to the street nearest the square's seed, the way a defender goes from where it came in to where the
	 * players are. One scenario per sector of the hills town ("w_sector_" + its index).
	 */
	static List<Scenario> sectorMarches() {
		List<Scenario> l = new ArrayList<>();
		if (!WorldScenes.available()) return l;
		sectors(l, "city-capital", "w_sector_c", 32);
		sectors(l, "city-mc-river-hills", "w_sector_h", 0);
		return l;
	}

	/**
	 * One march per sector of {@code world} to its square: from the street nearest the sector's seed to the street nearest the square's
	 * seed, or (squareOff &gt; 0: the capital's square seed is its monument) to the ring road squareOff m east of it.
	 */
	private static void sectors(List<Scenario> l, String world, String prefix, double squareOff) {
		List<double[]> seeds = WorldGrid.seeds(world);
		if (seeds.isEmpty()) return;
		double[] goal = squareOff > 0 ? WorldScenes.nearestStreet(world, seeds.get(0)[1] + squareOff, seeds.get(0)[2]) : WorldScenes.nearestStreet(world, seeds.get(0)[1], seeds.get(0)[2]);
		for (int i = 1; i < seeds.size(); i++) {
			SynthTerrain t = WorldGrid.load(world, ScenarioLib.FORD);
			double[] from = hullCell(t, (int) seeds.get(i)[1], (int) seeds.get(i)[2]);
			if (from == null) continue;   // no room for a hull round this seed: no defender is built there (the siege checks count these)
			Scenario s = new Scenario(prefix + i);
			s.terrain = t;
			s.vehicle(from[0], from[1], 0.0, goal[0], goal[1]);   // built as the game builds it: GroundTankSpawner.request(.., 0.0), nose south
			s.timeLimit = 300;
			s.maxRatio = -1;
			s.minClear = -1;
			s.note = world + " sector " + i + " (kind " + (int) seeds.get(i)[0] + ") to the square";
			l.add(s);
		}
	}

	/**
	 * Where the game would build a defender round a seed: the nearest centre whose 13 x 13 square (CampaignGroundTanks.siegeSpot, T-72:
	 * half 6, height 4) stands on level ground, by the same pure search (SiegeSpotSearch) over the exported heights - a wall, a tree or
	 * water is a column that does not fit. Null when none within its reach.
	 */
	static double[] hullCell(SynthTerrain t, int ox, int oz) {
		int half = 6, height = 4;
		com.yourname.radaraddon.campaign.siege.SiegeSpotPatch p = com.yourname.radaraddon.campaign.siege.SiegeSpotPatch.around(ox, oz,
				com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.REACH, half);
		for (int z = p.z0; z < p.z0 + p.side; z++) {
			for (int x = p.x0; x < p.x0 + p.side; x++) {
				double h = t.trueHeight(x + 0.5, z + 0.5);
				int c = t.trueClass(x + 0.5, z + 0.5);
				if (Double.isNaN(h) || c == com.yourname.radaraddon.ai.ground.nav.GroundCell.UNKNOWN) continue;
				// the export keeps no block columns: stricter than the game's check, so a start never sits on what the grid smooths over
				// (a wall's foot, a kerb run): open or road ground only, every column within a block of the seed's patch centre
				boolean ground = c == com.yourname.radaraddon.ai.ground.nav.GroundCell.OPEN || c == com.yourname.radaraddon.ai.ground.nav.GroundCell.ROAD;
				int top = (int) Math.floor(h + 1.0e-6);
				p.set(x, z, ground ? top : top + 20, ground, top + 20);
			}
		}
		int k = com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.next(p, half, height, ox, oz, 0);
		for (; k >= 0; k = com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.next(p, half, height, ox, oz, k + 1)) {
			int cx = ox + com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.dx(k), cz = oz + com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.dz(k);
			double hc = t.trueHeight(cx + 0.5, cz + 0.5), lo = hc, hi = hc;
			for (int dz = -half; dz <= half; dz++)
				for (int dx = -half; dx <= half; dx++) {
					double h = t.trueHeight(cx + dx + 0.5, cz + dz + 0.5);
					lo = Math.min(lo, h);
					hi = Math.max(hi, h);
				}
			if (hi - lo <= 1.0) break;
		}
		if (k < 0) return null;
		return new double[] {ox + com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.dx(k) + 0.5, oz + com.yourname.radaraddon.campaign.siege.SiegeSpotSearch.dz(k) + 0.5};
	}

	static String run(Scenario sc) {
		StringBuilder sb = new StringBuilder();
		SynthTerrain t = sc.terrain;
		t.computeHardDist();
		NavTerrain terrain = new NavTerrain(t);
		// GV-10：car_ 场景用轮式步战车（汽车模型 + 汽车台）；地图规则同游戏按 T-72，车体尺寸按本车（hull）
		boolean car = sc.name.startsWith("car_");
		GroundModel model = car ? GroundModel.IFV_W : GroundModel.T72;
		GroundNavRules rules = new GroundNavRules(GroundModel.T72);
		if (System.getProperty("nav.carMargin") != null) rules.carMargin = Double.parseDouble(System.getProperty("nav.carMargin"));   // GV-20 sweeps
		if (System.getProperty("nav.steepYaw") != null) rules.steepYaw = Double.parseDouble(System.getProperty("nav.steepYaw"));
		GroundNavRules hull = rules.forModel(model);
		GroundNavBudget budget = new GroundNavBudget();
		// GV-20: the generator-built world marches count budgets only (reproducible under load, as the tac bench); the GV-INT scenarios keep
		// the in-game 1 ms wall-clock cap
		if (!sc.name.startsWith("w_") && !sc.name.startsWith("car_w_")) budget.nanosPerTick = 1_000_000L;
		GroundNavMap map = new GroundNavMap(t, rules);
		int n = sc.vehicles.size();
		GroundReservations res = new GroundReservations(Math.max(8, n));
		GroundNavPilot[] pilots = new GroundNavPilot[n];
		GroundBench.Tank[] tanks = new GroundBench.Tank[n];
		GroundNavState[] states = new GroundNavState[n];
		GroundRoute[] lastRoute = new GroundRoute[n];
		for (int i = 0; i < n; i++) {
			double[] v = sc.vehicles.get(i);
			pilots[i] = new GroundNavPilot(i, model, map, res);
			tanks[i] = new GroundBench.Tank(terrain, v[0], v[1], GroundNavBridge.navHeadingToYaw(v[2]), 0.0, 0.0, car);
			tanks[i].intent = GroundDriveIntent.STOP;
			states[i] = new GroundNavState();
		}
		GroundPlatoon platoon = null;
		if (sc.platoon > 0) {
			GroundNavPilot[] f = new GroundNavPilot[sc.platoon];
			for (int i = 0; i < sc.platoon; i++) f[i] = pilots[i + 1];
			platoon = new GroundPlatoon(pilots[0], f);
		}
		// 车先落稳 2 s
		for (GroundBench.Tank k : tanks) k.run(2.0);
		for (int i = 0; i < n; i++) {
			double[] v = sc.vehicles.get(i);
			if (!Double.isNaN(v[3])) pilots[i].goTo(v[3], v[4]);
		}
		GroundContact[][] contacts = new GroundContact[n][Math.max(1, n)];
		for (int i = 0; i < n; i++) for (int j = 0; j < Math.max(1, n); j++) contacts[i][j] = new GroundContact();
		double[] followerX = new double[Math.max(1, sc.platoon)], followerZ = new double[Math.max(1, sc.platoon)];
		int maxTicks = (int) (sc.timeLimit * TIME_FACTOR * 20);
		double[] tickNanos = new double[maxTicks];
		int tickCount = 0;
		double minClear = Double.POSITIVE_INFINITY, travelled0 = 0, minGap = Double.POSITIVE_INFINITY, maxV0 = 0;
		int deepWater = 0, hardHits = 0, driverStuck = 0, maxAttempts = 0, escapeTicks = 0, pivots = 0;
		double hardX = Double.NaN, hardZ = Double.NaN, hardT = -1;   // GV-20: where the hull first touched a hard column
		int solidHits = 0;   // GV-20: ticks a leader's hull corner stood in a hard column that is no crushable obstacle (wall, rail, tree, deep water)
		boolean flip = false, done = false;
		int tick;
		for (tick = 0; tick < maxTicks && !done; tick++) {
			budget.beginTick();
			// 联系人（友车）
			for (int i = 0; i < n; i++) {
				int k = 0;
				for (int j = 0; j < n; j++) {
					if (j == i) continue;
					GroundState g = tanks[j].gs();
					GroundContact c = contacts[i][k++];
					c.id = j;
					c.kind = GroundContact.FRIEND;
					c.priority = pilots[j].priority;
					c.x = g.x();
					c.z = g.z();
					double hj = GroundNavBridge.yawToNavHeading(g.yaw());
					c.vx = Math.sin(hj) * g.speed();
					c.vz = Math.cos(hj) * g.speed();
					c.radius = hull.halfDiag;
					c.heading = hj;
					c.halfLength = hull.halfLength;
					c.halfWidth = hull.halfWidth;
				}
			}
			long t0 = System.nanoTime();
			double leaderCap = -1;
			if (platoon != null) {
				for (int i = 0; i < sc.platoon; i++) {
					GroundState g = tanks[i + 1].gs();
					followerX[i] = g.x();
					followerZ[i] = g.z();
				}
				GroundState g0 = tanks[0].gs();
				platoon.update(g0.x(), g0.z(), GroundNavBridge.yawToNavHeading(g0.yaw()), g0.speed(), followerX, followerZ, budget);
				leaderCap = platoon.suggestedCap;
			}
			if (sc.name.equals(System.getProperty("chain.trace")) && System.getProperty("chain.ltrace") != null) {   // GV-20: local candidates in [t0, t1]
				String[] lt = System.getProperty("chain.ltrace").split(",");
				double tt = tick * 0.05;
				pilots[0].local.trace = tt >= Double.parseDouble(lt[0]) && tt <= Double.parseDouble(lt[1]);
			}
			for (int i = 0; i < n; i++) {
				GroundBench.Tank k = tanks[i];
				GroundNavBridge.toNav(k.gs(), k.lastOut, states[i]);
				if (GroundNavBridge.driverBusy(k.lastOut)) {
					pilots[i].follower.touchProgress(budget.tick);
					escapeTicks++;
				}
				com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = pilots[i].tick(states[i], contacts[i], n - 1, budget);
				if (i == 0 && leaderCap >= 0 && in.mode == com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent.DRIVE && in.speed > leaderCap) in.speed = leaderCap;
				k.intent = GroundNavBridge.toDrive(in, states[i], pilots[i].arrived());
				k.intentAge = 0.0;
				GroundRoute r = pilots[i].route();
				if (r != lastRoute[i] && i == 0 && r != null && sc.name.equals(System.getProperty("chain.trace")) && System.getProperty("chain.route") != null) {
					StringBuilder rs = new StringBuilder("R " + sc.name + String.format(Locale.ROOT, " %.1f len %.1f:", tick * 0.05, r.length()));
					double[] rp = new double[2];
					for (double sv = 0; sv <= r.length(); sv += 4.0) {
						r.pointAt(sv, rp);
						rs.append(String.format(Locale.ROOT, " %.1f,%.1f", rp[0], rp[1]));
					}
					System.err.println(rs);
				}
				if (r != lastRoute[i]) {
					lastRoute[i] = r;
					k.driver.reset();   // GroundNavLink.replanned：换路后清驾驶员的卡住 / 到点状态
				}
			}
			tickNanos[tickCount++] = (System.nanoTime() - t0) / 1e6;
			// 物理 3 步（第一步里车轮方块实体 + 驾驶员一拍）
			for (int i = 0; i < n; i++) {
				GroundBench.Tank k = tanks[i];
				double vBefore = Math.abs(k.gs().speed());
				k.run(0.05);
				GroundState g = k.gs();
				if (i == 0) {
					travelled0 += 0.5 * (vBefore + Math.abs(g.speed())) * 0.05;
					maxV0 = Math.max(maxV0, Math.abs(g.speed()));
				}
				if ((k.maxRoll > 60 || k.maxPitch > 60) && !flip && sc.name.equals(System.getProperty("chain.trace")))
					System.err.println(String.format(Locale.ROOT, "FLIP %s %.2f x %.2f z %.2f y %.2f roll %.0f pitch %.0f", sc.name, tick * 0.05, k.gs().x(), k.gs().z(), k.gs().y(), k.maxRoll, k.maxPitch));
				if (k.maxRoll > 60 || k.maxPitch > 60) flip = true;
				double c = cornerClearance(t, g, hull.halfLength, hull.halfWidth);
				if (c < minClear) minClear = c;
				if (c <= 0.0 && hardHits++ == 0) {
					hardX = g.x();
					hardZ = g.z();
					hardT = tick * 0.05;
				}
				if (i == 0 && c <= 0.0 && solidCorner(t, g, hull.halfLength, hull.halfWidth)) {
					solidHits++;
					if (sc.name.equals(System.getProperty("chain.trace")))
						System.out.println(String.format(java.util.Locale.ROOT, "SOLID %s %.2f x %.2f z %.2f yaw %.0f v %.2f", sc.name, tick * 0.05, g.x(), g.z(), Math.toDegrees(g.yaw()), g.speed()));
				}
				if (t.trueClass(g.x(), g.z()) == GroundCell.WATER && t.trueDepth(g.x(), g.z()) > model.fordDepth + 1e-6) deepWater++;
				GroundDriveOutput o = k.lastOut;
				if (o != null) {
					if (o.status() == GroundDriver.PIVOT) pivots++;
					if (o.status() == GroundDriver.STUCK) driverStuck++;
					maxAttempts = Math.max(maxAttempts, o.attempts());
				}
			}
			for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
				GroundState a = tanks[i].gs(), b = tanks[j].gs();
				double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
				if (d < minGap) minGap = d;
			}
			// GV-20 debugging: -Dchain.clear=x0,z0,x1,z1,t prints the map's clearance (eighths, -1 unbuilt) over the box at time t
			if (sc.name.equals(System.getProperty("chain.trace")) && System.getProperty("chain.clear") != null) {
				String[] cb = System.getProperty("chain.clear").split(",");
				if (tick == Math.round(Double.parseDouble(cb[4]) * 20.0)) {
					int bx0 = Integer.parseInt(cb[0]), bz0 = Integer.parseInt(cb[1]), bx1 = Integer.parseInt(cb[2]), bz1 = Integer.parseInt(cb[3]);
					StringBuilder sbc = new StringBuilder("C      ");
					for (int x = bx0; x <= bx1; x++) sbc.append(String.format(Locale.ROOT, "%4d", x % 1000));
					System.out.println(sbc);
					for (int z = bz0; z <= bz1; z++) {
						sbc = new StringBuilder(String.format(Locale.ROOT, "C %5d", z));
						for (int x = bx0; x <= bx1; x++) sbc.append(String.format(Locale.ROOT, "%4d", map.clear8At(x + 0.5, z + 0.5)));
						System.out.println(sbc);
						sbc = new StringBuilder(String.format(Locale.ROOT, "G %5d", z));
						for (int x = bx0; x <= bx1; x++) sbc.append(String.format(Locale.ROOT, "%4d", (int) Math.round(100 * Math.hypot(map.gradXAt(x + 0.5, z + 0.5), map.gradZAt(x + 0.5, z + 0.5)))));
						System.out.println(sbc);
					}
				}
			}
			// GV-20 debugging: -Dchain.trace=scenario prints the leader once a second
			if (sc.name.equals(System.getProperty("chain.trace")) && tick % Integer.getInteger("chain.every", 20) == 0) {
				GroundState g = tanks[0].gs();
				GroundDriveOutput o = tanks[0].lastOut;
				System.err.println(String.format(Locale.ROOT, "T %s %.2f x %.2f z %.2f y %.2f v %.2f yaw %.0f drv %s want %.2f k %.3f nav %s %s", sc.name, tick * 0.05, g.x(), g.z(), g.y(),
						g.speed(), Math.toDegrees(GroundNavBridge.yawToNavHeading(g.yaw())), o == null ? "-" : String.valueOf(o.status()), pilots[0].intent.speed,
						pilots[0].intent.curvature, pilots[0].lastEvent, pilots[0].intent.mode));
			}
			boolean allDone = true;
			for (int i = 0; i < n; i++) {
				if (platoon != null && i > 0) continue;
				if (!(pilots[i].arrived() || pilots[i].failed())) allDone = false;
			}
			if (allDone && platoon != null) {
				for (int i = 0; i < sc.platoon; i++) {
					GroundState g = tanks[i + 1].gs();
					if (Math.hypot(g.x() - platoon.slotX[i], g.z() - platoon.slotZ[i]) > 6.0 && tick < maxTicks - 1) allDone = false;
				}
			}
			if (allDone) {
				// 领车真停住（驾驶员 ARRIVED 或速度为 0）再结束
				GroundDriveOutput o = tanks[0].lastOut;
				if (o != null && o.status() == GroundDriver.ARRIVED && Math.abs(tanks[0].gs().speed()) < 0.05) done = true;
				else if (pilots[0].failed()) done = true;
			}
		}
		double[] g0 = sc.vehicles.get(0);
		GroundState s0 = tanks[0].gs();
		double goalDist = Math.hypot(s0.x() - g0[3], s0.z() - g0[4]);
		double p50 = GroundNavHarness.percentile(tickNanos, tickCount, 0.5), p99 = GroundNavHarness.percentile(tickNanos, tickCount, 0.99);
		double refLen = -1;
		if (sc.maxRatio > 0) {
			map.maxChunks = Integer.MAX_VALUE;
			refLen = GroundNavHarness.reference(map, rules, budget, t, g0[0], g0[1], g0[3], g0[4]);
		}
		int stuckEvents = 0, replans = 0;
		for (GroundNavPilot p : pilots) {
			stuckEvents += p.stuckEventsTotal;
			replans += p.replans;
		}
		String name = sc.name;
		out(sb, name, "arrived", pilots[0].arrived() ? 1 : 0);
		out(sb, name, "failed", pilots[0].failed() ? 1 : 0);
		out(sb, name, "partial", pilots[0].partial ? 1 : 0);   // GV-20: "arrived" at the end of a partial route (the goal unreachable)
		out(sb, name, "time", tick * 0.05);
		out(sb, name, "timeLimit", sc.timeLimit * TIME_FACTOR);
		out(sb, name, "goalDist", goalDist);
		out(sb, name, "driverArrived", tanks[0].lastOut != null && tanks[0].lastOut.status() == GroundDriver.ARRIVED ? 1 : 0);
		out(sb, name, "endV", Math.abs(s0.speed()));
		out(sb, name, "travelled", travelled0);
		out(sb, name, "ref", refLen);
		out(sb, name, "ratio", refLen > 0 ? travelled0 / refLen : -1);
		out(sb, name, "maxV", maxV0);
		out(sb, name, "minClear", minClear);
		out(sb, name, "hardHits", hardHits);
		out(sb, name, "solidHits", solidHits);
		out(sb, name, "hardX", hardX);
		out(sb, name, "hardZ", hardZ);
		out(sb, name, "hardT", hardT);
		out(sb, name, "wallPush", tanks[0].wallPush);
		out(sb, name, "flip", flip ? 1 : 0);
		out(sb, name, "deepWater", deepWater);
		out(sb, name, "maxRoll", tanks[0].maxRoll);
		out(sb, name, "navStuck", stuckEvents);
		out(sb, name, "driverStuck", driverStuck);
		out(sb, name, "driverAttempts", maxAttempts);
		out(sb, name, "escapeTicks", escapeTicks);
		out(sb, name, "pivots", pivots);
		out(sb, name, "replans", replans);
		out(sb, name, "vehGap", n > 1 ? minGap : -1);
		out(sb, name, "navMs_p50", p50);
		out(sb, name, "navMs_p99", p99);
		if (platoon != null) {
			GroundState g = tanks[1].gs();
			out(sb, name, "followerSlotErr", Math.hypot(g.x() - platoon.slotX[0], g.z() - platoon.slotZ[0]));
			out(sb, name, "followerDist", Math.hypot(g.x() - s0.x(), g.z() - s0.z()));
		}
		return sb.toString();
	}

	/** GV-9 对照：同一场景不寻路，GV-1 直线开向终点（旧 /radar_ai ground goto = GroundDriveIntent.toPoint），同样时限；到没到（终点 2 m 内）、撞硬格、翻车。 */
	static String runDirect(Scenario sc) {
		StringBuilder sb = new StringBuilder();
		SynthTerrain t = sc.terrain;
		t.computeHardDist();
		NavTerrain terrain = new NavTerrain(t);
		GroundNavRules rules = new GroundNavRules(GroundModel.T72);
		double[] v = sc.vehicles.get(0);
		GroundBench.Tank k = new GroundBench.Tank(terrain, v[0], v[1], GroundNavBridge.navHeadingToYaw(v[2]), 0.0);
		k.intent = GroundDriveIntent.STOP;
		k.run(2.0);
		k.intent = GroundDriveIntent.toPoint(v[3], v[4], 6.0);
		int maxTicks = (int) (sc.timeLimit * TIME_FACTOR * 20), hardHits = 0;
		boolean flip = false, reached = false;
		for (int tick = 0; tick < maxTicks && !reached; tick++) {
			k.intentAge = 0.0;
			k.run(0.05);
			GroundState g = k.gs();
			if (k.maxRoll > 60 || k.maxPitch > 60) flip = true;
			if (cornerClearance(t, g, rules.halfLength, rules.halfWidth) <= 0.0) hardHits++;
			reached = Math.hypot(g.x() - v[3], g.z() - v[4]) <= 2.0;
		}
		GroundState g = k.gs();
		String name = "direct_" + sc.name;
		out(sb, name, "reached", reached ? 1 : 0);
		out(sb, name, "goalDist", Math.hypot(g.x() - v[3], g.z() - v[4]));
		out(sb, name, "hardHits", hardHits);
		out(sb, name, "flip", flip ? 1 : 0);
		return sb.toString();
	}

	/** GV-20：某个车体角落在不能碾的硬格里（墙 / 护栏 / 树 / 深水；能碾的栅栏、长椅不算）。 */
	static boolean solidCorner(SynthTerrain t, GroundState g, double halfLength, double halfWidth) {
		double fx = Math.sin(g.yaw()) * halfLength, fz = -Math.cos(g.yaw()) * halfLength;
		double rx = Math.cos(g.yaw()) * halfWidth, rz = Math.sin(g.yaw()) * halfWidth;
		for (int k = 0; k < 4; k++) {
			double px = g.x() + (k < 2 ? fx : -fx) + ((k & 1) == 0 ? rx : -rx), pz = g.z() + (k < 2 ? fz : -fz) + ((k & 1) == 0 ? rz : -rz);
			int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
			if (t.inside(bx, bz) && t.hard(bx, bz) && Float.isNaN(t.crushNeed[t.idx(bx, bz)])) return true;
		}
		return false;
	}

	/** 四个车体角到最近硬格面的最小距离 m（GV-1 航向：前 = (sin yaw, −cos yaw)，右 = (cos yaw, sin yaw)）。 */
	static double cornerClearance(SynthTerrain t, GroundState g, double halfLength, double halfWidth) {
		double fx = Math.sin(g.yaw()) * halfLength, fz = -Math.cos(g.yaw()) * halfLength;
		double rx = Math.cos(g.yaw()) * halfWidth, rz = Math.sin(g.yaw()) * halfWidth;
		double m = t.clearance(g.x() + fx + rx, g.z() + fz + rz);
		m = Math.min(m, t.clearance(g.x() + fx - rx, g.z() + fz - rz));
		m = Math.min(m, t.clearance(g.x() - fx + rx, g.z() - fz + rz));
		m = Math.min(m, t.clearance(g.x() - fx - rx, g.z() - fz - rz));
		return m;
	}

	/** 换算单元检查（"C 名 值"，1 = 过）。 */
	static String convert() {
		StringBuilder sb = new StringBuilder();
		double eps = 1e-9;
		// 航向：GV-2 0 = 南 +Z ↔ GV-1 π；东 +X 两边都是 +π/2；GV-2 π（北）↔ GV-1 0；西 −π/2 ↔ −π/2
		c(sb, "heading_south", Math.abs(GroundNavBridge.navHeadingToYaw(0.0) - Math.PI) < eps || Math.abs(GroundNavBridge.navHeadingToYaw(0.0) + Math.PI) < eps);
		c(sb, "heading_east", Math.abs(GroundNavBridge.navHeadingToYaw(Math.PI / 2) - Math.PI / 2) < eps);
		c(sb, "heading_north", Math.abs(GroundNavBridge.navHeadingToYaw(Math.PI)) < eps);
		c(sb, "heading_west", Math.abs(GroundNavBridge.navHeadingToYaw(-Math.PI / 2) + Math.PI / 2) < eps);
		// 往返
		boolean rt = true;
		for (int i = -36; i <= 36; i++) {
			double h = i * 5.0 * Math.PI / 180.0;
			rt &= Math.abs(GroundState.wrap(GroundNavBridge.yawToNavHeading(GroundNavBridge.navHeadingToYaw(h)) - h)) < 1e-9;
		}
		c(sb, "heading_roundtrip", rt);
		// 方向向量一致：GV-2 前 = (sin h, cos h)；GV-1 前 = (sin yaw, −cos yaw)
		boolean dir = true;
		for (int i = -36; i <= 36; i++) {
			double h = i * 5.0 * Math.PI / 180.0, yaw = GroundNavBridge.navHeadingToYaw(h);
			dir &= Math.abs(Math.sin(h) - Math.sin(yaw)) < 1e-9 && Math.abs(Math.cos(h) + Math.cos(yaw)) < 1e-9;
		}
		c(sb, "forward_vector", dir);
		// 曲率：GV-2 正 = 航向增大 = 面朝南转向东 = 左转 → GV-1 右转为正 → 反号；偏航角速度同
		c(sb, "curvature_sign", GroundNavBridge.navTurnToDrive(0.1) == -0.1 && GroundNavBridge.driveTurnToNav(-0.1) == 0.1);
		// 几何验证：GV-2 航向 h 以曲率 κ 走 ds 后航向 h + κ ds；换到 GV-1：yaw − κ ds = navHeadingToYaw(h + κ ds)
		boolean geo = true;
		for (int i = 0; i < 36; i++) {
			double h = i * 10.0 * Math.PI / 180.0, k = 0.05, ds = 2.0;
			double yaw1 = GroundNavBridge.navHeadingToYaw(h) + GroundNavBridge.navTurnToDrive(k) * ds;
			geo &= Math.abs(GroundState.wrap(yaw1 - GroundNavBridge.navHeadingToYaw(h + k * ds))) < 1e-9;
		}
		c(sb, "curvature_geometry", geo);
		// 意图：STOP → 刹停；PIVOT → 航向意图速度 0；DRIVE 远 → 曲率意图；DRIVE 近终点 → 停车点意图；倒车保号
		com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = new com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent();
		in.stop("x", true);
		GroundDriveIntent d = GroundNavBridge.toDrive(in, null);
		c(sb, "intent_stop", d.speed() == 0 && !d.hasHeading() && !d.hasCurvature() && !d.hasStop());
		in.pivot(Math.PI / 2, "p");
		d = GroundNavBridge.toDrive(in, null);
		c(sb, "intent_pivot", d.speed() == 0 && d.hasHeading() && Math.abs(d.heading() - Math.PI / 2) < eps && !d.hasStop());
		in.drive(6.0, 0.02, 0.3, "route");
		in.stopX = 100;
		in.stopZ = 100;
		in.stopDistance = 80;
		d = GroundNavBridge.toDrive(in, null);
		c(sb, "intent_drive", d.speed() == 6.0 && d.hasCurvature() && d.curvature() == -0.02 && !d.hasStop() && !d.hasHeading());
		in.stopDistance = 8;
		d = GroundNavBridge.toDrive(in, null);
		c(sb, "intent_final_approach", d.hasStop() && d.stopX() == 100 && d.stopZ() == 100 && d.speed() == 6.0);
		in.drive(-2.5, 0.1, 0.0, "reverse");
		in.stopDistance = 5;
		d = GroundNavBridge.toDrive(in, null);
		c(sb, "intent_reverse", d.speed() == -2.5 && d.hasCurvature() && d.curvature() == -0.1 && !d.hasStop());
		in.stop("arrived", false);
		d = GroundNavBridge.toDrive(in, null, true);
		c(sb, "intent_nav_arrived", d.hasStop() && d.stopX() == 100 && d.stopZ() == 100 && d.speed() == GroundNavBridge.ARRIVE_SPEED);
		d = GroundNavBridge.toDrive(in, null, false);
		c(sb, "intent_stop_not_arrived", !d.hasStop() && d.speed() == 0);
		// 回喂：航向 / 偏航角速度换算、driverStuck 只在 STUCK
		GroundState s = new GroundState(10, 64, 20, Math.PI / 2, 3.0, 0.0, 0.2, 0, 0, 0, 0);
		GroundNavState ns = new GroundNavState();
		GroundNavBridge.toNav(s, new GroundDriveOutput(0, 0, 0, GroundDriver.DRIVE, 0, Double.NaN, Double.NaN, Double.NaN), ns);
		c(sb, "nav_state", ns.x == 10 && ns.z == 20 && ns.y == 64 && Math.abs(ns.heading - Math.PI / 2) < eps && ns.speed == 3.0 && ns.yawRate == -0.2 && !ns.driverStuck);
		GroundNavBridge.toNav(s, new GroundDriveOutput(0, 0, 1, GroundDriver.STUCK, 4, 5, 10, 20), ns);
		c(sb, "nav_stuck", ns.driverStuck);
		// GV-20: the nav plans bends on steep grades inside the driver's steep-slope yaw cap (GroundNavRules.steepTan / steepYaw)
		com.yourname.radaraddon.ai.ground.nav.GroundNavRules sr = new com.yourname.radaraddon.ai.ground.nav.GroundNavRules(GroundModel.T72);
		c(sb, "steep_bend_rules", sr.steepYaw > 0.0 && sr.steepYaw <= GroundDriver.STEEP_YAW && sr.steepTan < Math.tan(GroundDriver.STEEP));
		c(sb, "driver_busy", GroundNavBridge.driverBusy(new GroundDriveOutput(0, 0, 0, GroundDriver.ESCAPE, 1, 5, Double.NaN, Double.NaN))
				&& !GroundNavBridge.driverBusy(new GroundDriveOutput(0, 0, 0, GroundDriver.DRIVE, 0, 5, Double.NaN, Double.NaN)));
		return sb.toString();
	}

	static void c(StringBuilder sb, String name, boolean ok) {
		sb.append("C ").append(name).append(' ').append(ok ? 1 : 0).append('\n');
	}

	public static void main(String[] args) throws Exception {
		String mode = args.length > 0 ? args[0] : "all";
		String only = args.length > 1 ? args[1] : null;
		StringBuilder all = new StringBuilder();
		if (mode.equals("convert") || mode.equals("all")) all.append(convert());
		if (mode.equals("scenarios") || mode.equals("all") || mode.equals("tours")) {
			List<Callable<String>> jobs = new ArrayList<>();
			// GV-RG: "tours" runs only the TK-020 reference-town tours (T-72 and car; -Dtour.towns), never part of "all"
			List<Scenario> list = mode.equals("tours") ? new ArrayList<>(WorldScenes.tours(false)) : scenarios();
			if (mode.equals("tours")) list.addAll(WorldScenes.tours(true));
			for (Scenario sc : list) {
				if (only != null && !Arrays.asList(only.split(",")).contains(sc.name)) continue;
				jobs.add(() -> run(sc));
				if (DIRECT.contains(sc.name)) jobs.add(() -> runDirect(sc));
			}
			ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(jobs.size(), Runtime.getRuntime().availableProcessors())));
			List<Future<String>> fs = new ArrayList<>();
			for (Callable<String> j : jobs) fs.add(ex.submit(j));
			for (Future<String> f : fs) all.append(f.get());
			ex.shutdown();
		}
		System.out.print(all);
		System.out.println("DONE");
	}
}
