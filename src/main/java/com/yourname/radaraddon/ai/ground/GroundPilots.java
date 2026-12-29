package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.ai.ground.core.GroundCores;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 地面 AI 车的驾驶调度（GV-1，PL-007 L0/L1 的游戏侧，主线程）：
 * <ul>
 *   <li>{@link #post}：上层（GV-2 局部规划 / GV-4 战术）每拍给本船一份 {@link GroundDriveIntent}（= 心跳）；</li>
 *   <li>{@link #coreTick}：核心方块实体每 tick 调：读物理线程最近一步的车体状态（{@code VsWheelInducer.lastState}，只读）→ 驾驶员一拍 →
 *       经 {@link VsPhysics#groundDrive} 写 {@link GroundDriveOverride}（车轮方块实体构造 WheelCommand 时用；物理线程不读）；
 *       没有意图或意图超过 2 s 没更新 → 驾驶员刹车；</li>
 *   <li>{@link #coreBroken}：核心被拆 → AI 放手、本船驻车（玩家接上 Create 转速 / 红石即让位）。</li>
 * </ul>
 * 一船多个核心只跑一次（按 gameTime）。顶层类，FORGE 总线订阅（服务器停止时清空）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundPilots {
	private static final Map<Long, GroundPilot> PILOTS = new HashMap<>();
	/** 多久没跑（tick）的驾驶员丢掉（船卸载 / 核心没了）。 */
	private static final long FORGET_TICKS = 600;
	private static long lastPrune = Long.MIN_VALUE;

	private GroundPilots() {
	}

	/** 上层给本船的驱动意图（每拍调 = 心跳；GV-2 / GV-4 用）。会取消调试指令。 */
	public static void post(long shipId, GroundDriveIntent intent, long gameTime) {
		if (shipId <= 0 || intent == null) return;
		GroundPilot p = pilotOrNew(shipId);
		p.intent = intent;
		p.intentTick = gameTime;
		p.debug = false;
	}

	/** OP 调试：给本船一个一直有效的意图（自己当心跳源），直到 stop 或上层 {@link #post}。 */
	public static void debugOrder(long shipId, GroundDriveIntent intent, long gameTime) {
		if (shipId <= 0 || intent == null) return;
		GroundPilot p = pilotOrNew(shipId);
		p.driver.reset();
		p.intent = intent;
		p.intentTick = gameTime;
		p.debug = true;
	}

	/** 上层重规划后清掉本船驾驶员的卡住 / 脱困 / 到点状态（GV-2：换了路径、标完高代价格之后）。 */
	public static void forget(long shipId) { PILOTS.remove(shipId); }

	public static void reset(long shipId) {
		GroundPilot p = PILOTS.get(shipId);
		if (p != null) p.driver.reset();
	}

	/** GV-10：生成路径指定本船的驾驶员模型（轮式步战车 = {@link GroundModel#IFV_W}），之后不再按车轮自动挑。 */
	public static void setModel(long shipId, GroundModel model) {
		GroundPilot p = pilotOrNew(shipId);
		p.model(model);
		p.modelPinned = true;
	}

	/** GV-10：本船驾驶员现在用的模型（GV-2 寻路建导航驾驶员时用）；还没有驾驶员 = T72。 */
	public static GroundModel modelOf(long shipId) {
		GroundPilot p = PILOTS.get(shipId);
		return p == null ? GroundModel.T72 : p.model();
	}

	/** 本船的驾驶员（调试 / GV-2 读状态）；没有 = null。 */
	@Nullable
	public static GroundPilot pilot(long shipId) {
		return PILOTS.get(shipId);
	}

	private static GroundPilot pilotOrNew(long shipId) {
		GroundPilot p = PILOTS.get(shipId);
		if (p == null) {
			p = new GroundPilot(shipId);
			PILOTS.put(shipId, p);
		}
		return p;
	}

	/** 核心方块实体每 tick（服务端）：跑本船驾驶员一拍并写驱动覆盖。 */
	public static void coreTick(Level level, BlockPos corePos, Direction facing) {
		coreTick(level, corePos, facing, "");
	}

	public static void coreTick(Level level, BlockPos corePos, Direction facing, String driveModel) {
		long t0 = System.nanoTime();  // 含查船 / 取车轮控制器（调试指令里显示的主线程耗时）
		Object ship = VsPhysics.shipAt(level, corePos);
		long sid = VsPhysics.shipId(ship);
		if (ship == null || sid <= 0) return;
		long now = level.getGameTime();
		prune(now);
		GroundPilot p = pilotOrNew(sid);
		if (p.lastTick == now) return;
		p.lastTick = now;
		VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(ship);
		WheelBodyState b = ind == null ? null : ind.lastState();
		if (b == null) return;  // 还没有车轮 / 物理还没跑过一步
		// GV-10：只有 CT-1 汽车轮胎、没有履带的船按汽车开（前轮转向、不原地转）；每秒看一次（车轮方块实体陆续挂上来）
		if (!p.modelPinned && (p.modelCheck == Long.MIN_VALUE || now - p.modelCheck >= 20)) {
			p.modelCheck = now;
			p.model("n1000".equals(driveModel) ? GroundModel.N1000
                    : ind.tiresOnly() ? GroundModel.wheeled(driveModel) : GroundModel.T72);
		}
		WheelVec fwd = new WheelVec(facing.getStepX(), 0, facing.getStepZ());
		GroundState s = GroundState.of(b, fwd);
		// The unified seat also controls vehicles whose pilot has no ground-guard combat adapter.
		if (com.yourname.radaraddon.tank.TankSeatSessions.driving(sid)) {
			p.lastState = s;
			p.driver.reset();
			p.tactical = false;
			if (level instanceof ServerLevel server && GroundGuardCombat.supports(driveModel))
				GroundGuardCombat.yieldDrive(server, sid, corePos, true);
			return;
		}
		if (p.debug) p.intentTick = now;
		double age = p.intent == null ? Double.POSITIVE_INFINITY : (now - p.intentTick) * 0.05;
		GroundDriveIntent maneuver = null;
		if (level instanceof ServerLevel server && GroundGuardCombat.supports(driveModel)) {
			var input = ind.groundDrive();
			boolean manual = input != null && !input.ai() && input.fresh(now);
			boolean relinquish = GroundGuardCombat.yieldDrive(server, sid, corePos, manual);
			if (manual || relinquish) {
				if (!manual && input != null && input.ai()) ind.setGroundDrive(null);
				p.lastState = s;
				p.driver.reset();
				p.tactical = false;
				return;
			}
			maneuver = GroundGuardCombat.drive(server, sid, corePos, s, p.model(), p.debug);
		}
		// Never post a transient maneuver into the persistent goto/convoy heartbeat.
		if (p.tactical != (maneuver != null)) p.driver.reset();
		p.tactical = maneuver != null;
		GroundDriveIntent selected = p.tactical ? maneuver : p.intent;
		if (selected != null && GroundGuardCombat.supports(driveModel) && selected.speed() != 0) {
			double cap = p.model().cruiseLimit(b.mass(), selected.speed() < 0);
			if (Math.abs(selected.speed()) > cap)
				selected = new GroundDriveIntent(Math.copySign(cap,selected.speed()),selected.heading(),
						selected.curvature(),selected.stopX(),selected.stopZ());
		}
		GroundDriveOutput o = p.driver.step(s, selected, p.tactical ? 0 : age, 0.05);
		if (p.tactical && (p.driver.status() == GroundDriver.ESCAPE || p.driver.status() == GroundDriver.STUCK)) {
			GroundGuardCombat.obstructed((ServerLevel) level, sid);
			p.driver.reset();
			o = p.driver.step(s, GroundDriveIntent.STOP, 0, .05);
		}
		if (level instanceof ServerLevel server && !p.debug) {
			int side = FriendlyArmor.armorSide(server, sid);
			if (side != 0) {
				GroundTraffic traffic = p.traffic;
				if (traffic.needsBounds(server.dimension(), side, now)) {
					var box = VsPhysics.localBounds(ship);
					if (box != null) traffic.bounds(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
				}
				traffic.observe(server.dimension(), side, now, b, s, p.model());
				o = traffic.apply(p, PILOTS.values(), o);
			}
		}
		GroundDriveOverride drive = o.car() ? GroundDriveOverride.driveCar(o.left(), o.right(), o.steer(), o.brake(), fwd, b.comShip(), now)
				: GroundDriveOverride.drive(o.left(), o.right(), o.brake(), fwd, b.comShip(), now);
        ind.setGroundDrive(o.car() && p.model().heavyWheeled() ? drive.truckDrive() : drive);
		boolean moving = Math.abs(s.speed()) > 0.05 || Math.abs(o.left()) > 0.05 || Math.abs(o.right()) > 0.05;
		p.lastOut = o;
		p.lastState = s;
		p.nanos += System.nanoTime() - t0;
		p.runs++;
		if (moving && o.brake() < 1.0) VsPhysics.wake(ship);
	}

	/** 核心被拆 / 打掉：AI 放手，本船驻车（刹死，直到有 Create 转速 / 红石）。 */
	public static void coreBroken(Level level, BlockPos corePos, Direction facing) {
		Object ship = VsPhysics.shipAt(level, corePos);
		long sid = VsPhysics.shipId(ship);
		if (ship == null || sid <= 0) return;
		PILOTS.remove(sid);
		VsPhysics.groundDrive(ship, GroundDriveOverride.park(new WheelVec(facing.getStepX(), 0, facing.getStepZ()), level.getGameTime()));
		RadarAddonMod.LOGGER.info("[GroundAI] core removed on ship {}: AI released, vehicle parked", sid);
	}

	/** 核心所在区块卸载：只忘掉驾驶员（覆盖随车轮控制器一起没了）。 */
	public static void coreUnloaded(Level level, BlockPos corePos) {
		long sid = VsPhysics.shipId(VsPhysics.shipAt(level, corePos));
		if (sid > 0) PILOTS.remove(sid);
	}

	private static void prune(long now) {
		if (now - lastPrune < 100 && now >= lastPrune) return;
		lastPrune = now;
		for (Iterator<GroundPilot> it = PILOTS.values().iterator(); it.hasNext(); ) {
			GroundPilot p = it.next();
			long ref = Math.max(p.lastTick, p.intentTick);
			if (ref != Long.MIN_VALUE && (now - ref > FORGET_TICKS || ref - now > FORGET_TICKS)) it.remove();
		}
	}

	public static int count() {
		return PILOTS.size();
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		PILOTS.clear();
		GroundCores.clear();
		lastPrune = Long.MIN_VALUE;
	}
}
