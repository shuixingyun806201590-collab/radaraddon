package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.arrest.ArrestLink;
import com.yourname.radaraddon.vehicle.arrest.ArrestOutput;
import com.yourname.radaraddon.vehicle.arrest.TailhookRuntime;
import com.yourname.radaraddon.vehicle.arrest.TailhookSpec;
import com.yourname.radaraddon.vehicle.catapult.CatapultLink;
import com.yourname.radaraddon.vehicle.catapult.CatapultOutput;
import com.yourname.radaraddon.vehicle.catapult.CatapultTuning;
import com.yourname.radaraddon.vehicle.wheel.AircraftLanding;
import com.yourname.radaraddon.vehicle.wheel.LandingFrame;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.TaxiControl;
import com.yourname.radaraddon.vehicle.wheel.TaxiSeat;
import com.yourname.radaraddon.vehicle.wheel.WheelCommand;
import com.yourname.radaraddon.vehicle.wheel.TrackCrushScan;
import com.yourname.radaraddon.vehicle.wheel.TrackStability;
import com.yourname.radaraddon.vehicle.wheel.GiantGrade;
import com.yourname.radaraddon.vehicle.wheel.TrackHullFace;
import com.yourname.radaraddon.vehicle.wheel.TrackHullShape;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelColumnCache;
import com.yourname.radaraddon.vehicle.wheel.WheelControlBus;
import com.yourname.radaraddon.vehicle.wheel.WheelControls;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe;
import com.yourname.radaraddon.vehicle.wheel.WheelSpec;
import com.yourname.radaraddon.vehicle.wheel.WheelStepResult;
import com.yourname.radaraddon.vehicle.wheel.WheelTuning;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vehicle.wheel.WheelVehicleSolver;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/**
 * 车轮/起落架物理（VW-0/VW-1）：一船一个，挂在 VS 物理线程，每个物理子步按当时位姿算全部车轮的力。顶层类。
 * <p>
 * 只经 {@link VsPhysics#wheelController} 取得。用 {@code setAttachment}（不进存档）挂载：
 * VS 2.3 {@code ShipObjectServer.setAttachment} 放进非持久 attachedData 并加入 forceInducers；
 * 船卸载后消失，方块实体下一 tick 重新挂。
 * <p>
 * 线程：主线程写 {@link #putWheel}（不可变快照，含刹车/转向/收放/Create 驱动）；物理线程只读快照，
 * 只写 {@link #lastState}/{@link #lastResult}/{@link #lastKeys}（volatile，供主线程采样地形、动画与诊断）。
 * 红石汇总与座椅输入只在主线程用。物理线程通过 taxiForwardSpeed 发布相对地速。
 * 船被 QoS / 手动冻结（static）时不施力（VS 也会丢弃 static 船上的力）。
 * <p>
 * AG-1：同一个附件也跑尾钩（主线程 {@link #putHook}）：钩臂动力学、对全部阻拦索的连续扫掠判钩、钩住后的拦阻力
 * （{@link TailhookRuntime}）；拦阻反力分两点（两个滑轮座）给甲板船。没有车轮、只有尾钩的飞机也跑。
 */
public final class VsWheelInducer implements ShipForcesInducer {
	private static final Map<Class<?>, Method[]> KINEMATICS = new ConcurrentHashMap<>();
	private static final AtomicLong ERRORS = new AtomicLong();
	/** VW-4：VS 物理步长缓存（秒）与上次读配置的时间。 */
	private static volatile double physDt = WheelTuning.PHYS_DT;
	private static volatile long physDtRead = Long.MIN_VALUE;

	private final transient ConcurrentHashMap<Long, WheelSpec> wheels = new ConcurrentHashMap<>();
	private final transient WheelVehicleSolver solver = new WheelVehicleSolver();
    private final transient TrackStability stability = new TrackStability();
	/** TR-4 变速箱快照（物理线程每步写，主线程读：HUD / 声音 / 排气烟）：{档位, 换档中 1/0, 发动机转速比, 负荷}。 */
	private volatile double[] gearbox = {1, 0, 0.25, 0};
	private final transient WheelControlBus bus = new WheelControlBus();
	private transient volatile double massHint;
	private transient volatile long controlTick = Long.MIN_VALUE;
	private transient volatile WheelControls controls = WheelControls.NONE;
	/** 机载雷达 HUD 的起落架手柄（true = 收起）；与红石"收起"取或。附件不存盘，重进世界回到放下。 */
	private transient volatile boolean hudGearUp;
	/** HUD 刹车：按住期间客户端每 10 tick 续一次，到期（{@link #HUD_BRAKE_HOLD_TICKS} 没续）自动松开；停机刹车是锁存。 */
	public static final long HUD_BRAKE_HOLD_TICKS = 20;
	private transient volatile long hudBrakeUntil = Long.MIN_VALUE;
	/** GV-1 地面 AI 驱动覆盖（主线程写、主线程读：车轮方块实体构造 WheelCommand 时用；物理线程不读）。 */
	private transient volatile GroundDriveOverride groundDrive;
	private transient volatile boolean hudPark;
	private transient volatile AircraftLanding landing;
	private final transient TaxiControl taxi = new TaxiControl();
	private transient volatile double taxiForwardSpeed = Double.NaN;
	private transient TaxiSeat taxiSeat;
	private transient volatile WheelBodyState lastState;
	private transient volatile boolean giantTrack;
	private transient volatile GiantGrade grade;
	public GiantGrade grade() { return grade; }
	private transient volatile WheelStepResult lastResult;
	/** 与 {@link #lastResult} 各数组同序的轮子 key。 */
	private transient volatile long[] lastKeys = new long[0];
	private transient Vector3d prevPos;
	private transient long prevNanos;
	/** 本船 id（EM-1：反作用力 / QoS 关联要知道"谁站在谁上面"）。 */
	private transient volatile long shipId;
	// ---- AG-1 尾钩 ----
	private final transient ConcurrentHashMap<Long, TailhookSpec> hooks = new ConcurrentHashMap<>();
	/** 物理线程独占：每只尾钩的运行态。 */
	private final transient HashMap<Long, TailhookRuntime> hookRuntime = new HashMap<>();
	/** 物理线程写、主线程读：尾钩 key → {臂角 rad, 钩尖离甲板面 m（NaN = 不在阻拦索甲板面上）, 钩住 1/0}。 */
	private final transient ConcurrentHashMap<Long, double[]> hookState = new ConcurrentHashMap<>();
	/** 物理线程写、主线程取：尾钩 key → 最近事件（CATCH / TRAP / PARTED / RELEASE / BOLTER_原因 …）。 */
	private final transient ConcurrentHashMap<Long, String> hookEvents = new ConcurrentHashMap<>();
	/** 机载雷达 HUD 的尾钩手柄（true = 放下）；与尾钩方块的红石取或。附件不存盘，重进世界回到收起。 */
	private transient volatile boolean hudHookDown;

	public VsWheelInducer() {}

	@Nullable
	static VsWheelInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsWheelInducer existing = s.getAttachment(VsWheelInducer.class);
			if (existing != null) return existing;
			VsWheelInducer created = new VsWheelInducer();
			created.shipId = VsPhysics.shipId(ship);
			s.setAttachment(VsWheelInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	static VsWheelInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsWheelInducer.class);
		} catch (Throwable t) {
			return null;
		}
	}

	// ---- 主线程 ----

	public void putWheel(WheelSpec spec) { if (spec != null) wheels.put(spec.key(), spec); }

	// Server thread only. Require all retractable wheels, including the last door, to be stowed.
    private final transient it.unimi.dsi.fastutil.longs.LongOpenHashSet closedGear = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    public void gearClosed(long key, boolean closed) {
        if (closed) closedGear.add(key);
        else closedGear.remove(key);
    }

    public boolean allGearClosed() {
        if (closedGear.isEmpty()) return false;
        boolean found = false;
        for (WheelSpec wheel : wheels.values()) {
            if (!wheel.kind().retractable) continue;
            if (!closedGear.contains(wheel.key())) return false;
            found = true;
        }
        return found;
    }

    public void removeWheel(long key) {
        closedGear.remove(key);
		WheelSpec removed = wheels.remove(key);
		if (removed != null && removed.kind().isGear()) landing = null; // unload/reassembly restarts immunity
		if (wheels.isEmpty()) {
			taxiForwardSpeed = Double.NaN;
			stopTaxi();
		}
		bus.remove(key);
	}

	public int wheelCount() { return wheels.size(); }

	/** Server thread only. Called by gear blocks, once per ship per game tick. */
	public void landingTick(net.minecraft.server.level.ServerLevel level, Object ship, long tick) {
		if (landing == null) landing = new AircraftLanding();
		landing.tick(level, ship, shipId, tick);
	}

	/** CREW-P2：本船挂着的车轮里有没有这一种（主线程读，遍历几格车轮）。 */
	public boolean any(java.util.function.Predicate<com.yourname.radaraddon.vehicle.wheel.WheelKind> p) {
		for (WheelSpec w : wheels.values()) if (p.test(w.kind())) return true;
		return false;
	}

	/** GV-10：本船挂着 CT-1 汽车轮胎、没有履带（地面 AI 按汽车开：前轮转向、不原地转）。主线程读，遍历几格车轮。 */
	public boolean tiresOnly() {
		boolean tire = false;
		for (WheelSpec w : wheels.values()) {
			if (w.kind().isTrack()) return false;
			if (w.kind().isTire()) tire = true;
		}
		return tire;
	}

	public WheelControlBus bus() { return bus; }

	/** 包处理已按真实乘坐关系查船。一个附件只接受一个驾驶者，其他乘员不能用零包松开他的输入。 */
	public void hudTaxi(ServerPlayer player, int flags, long now) {
		if (taxiSeat != null && (!taxi.fresh(now) || !taxiSeat.occupied())) stopTaxi();
		if (taxiSeat != null && !taxiSeat.owns(player)) return;
		if (flags == 0 && taxiSeat == null) return;
		if (hudGearUp || !Double.isFinite(taxiForwardSpeed) || wheels.isEmpty()) {
			stopTaxi();
			return;
		}
		if (taxiSeat == null) taxiSeat = new TaxiSeat(player);
		taxi.input(flags, now);
	}

	private void stopTaxi() {
		taxi.clear();
		taxiSeat = null;
	}

	public WheelCommand gearCommand(WheelCommand base) {
		return taxi.merge(base);
	}

	/** 本 tick 全船红石汇总（每 tick 只算一次，所有轮子读同一份）。 */
	public WheelControls controls(long gameTime) {
		if (controlTick != gameTime) {
			controlTick = gameTime;
			WheelControls c = bus.resolve(gameTime);
			boolean hudBrake = hudPark || gameTime <= hudBrakeUntil;
			controls = (hudGearUp && !c.retract()) || (hudBrake && c.brake() < 1.0)
					? new WheelControls(c.retract() || hudGearUp, hudBrake ? 1.0 : c.brake(), c.steer()) : c;
			if (taxiSeat != null) {
				if (!taxiSeat.occupied()) stopTaxi();
				else {
					taxi.tick(gameTime, taxiForwardSpeed, controls.retract());
					if (!taxi.fresh(gameTime)) taxiSeat = null;
				}
			}
		}
		return controls;
	}

	/** HUD 手柄切换（主线程），返回切换后是否为"收起"；下一 tick 生效。 */
	public boolean toggleHudGearUp() {
		hudGearUp = !hudGearUp;
		controlTick = Long.MIN_VALUE;
		return hudGearUp;
	}

	public boolean hudGearUp() { return hudGearUp; }

	/** HUD 刹车按住（续期）/ 松开（主线程）。 */
	public void hudBrake(boolean on, long gameTime) {
		hudBrakeUntil = on ? gameTime + HUD_BRAKE_HOLD_TICKS : Long.MIN_VALUE;
		controlTick = Long.MIN_VALUE;
	}

	/** HUD 停机刹车切换，返回切换后是否锁上。 */
	public boolean toggleHudPark() {
		hudPark = !hudPark;
		controlTick = Long.MIN_VALUE;
		return hudPark;
	}

	public void setMassHint(double mass) { if (mass > 0 && Double.isFinite(mass)) massHint = mass; }

	// ---- AG-1 尾钩（主线程） ----

	public void putHook(TailhookSpec spec) { if (spec != null) hooks.put(spec.key(), spec); }

	public void removeHook(long key) {
		hooks.remove(key);
		hookState.remove(key);
		hookEvents.remove(key);
	}

	public int hookCount() { return hooks.size(); }

	/** 尾钩上一物理步的 {臂角 rad, 钩尖离甲板面 m, 钩住 1/0, 该步 System.nanoTime}；没有返回 null。 */
	@Nullable
	public double[] hookState(long key) { return hookState.get(key); }

	/** 取走尾钩最近事件（取一次就清）；没有返回 null。 */
	@Nullable
	public String pollHookEvent(long key) { return hookEvents.remove(key); }

	/** HUD 尾钩手柄切换（主线程），返回切换后是否"放下"。 */
	public boolean toggleHudHookDown() {
		hudHookDown = !hudHookDown;
		return hudHookDown;
	}

	public boolean hudHookDown() { return hudHookDown; }

	public double massHint() { return massHint; }

	/** GV-1：地面 AI 本 tick 的驱动覆盖（{@link GroundDriveOverride#command}）；没有 = null。主线程。 */
	@Nullable
	public GroundDriveOverride groundDrive() { return groundDrive; }

	/** GV-1：地面 AI 写驱动覆盖（主线程，经 {@code VsPhysics.groundDrive}）；null = 撤掉。 */
	public void setGroundDrive(@Nullable GroundDriveOverride o) { groundDrive = o; }

	/** TR-6 G：本船履带碾碎墙后主线程加一（{@link #touchTerrain}）；车轮方块实体见它变了就重采地形条带（静止时也采）。 */
	private transient volatile long terrainEpoch;

	public long terrainEpoch() { return terrainEpoch; }

	/** TR-6 G（主线程）：地形被本船拆了，所有车轮下一 tick 重采。 */
	public void touchTerrain() { terrainEpoch = terrainEpoch + 1; }

	/** WP-1 P1：整船地形列缓存（主线程独占，物理线程不碰）与它所属的世界 / tick / 地形代次。 */
	private transient WheelColumnCache columnCache;
	private transient Level columnLevel;
	private transient long columnTick = Long.MIN_VALUE;
	private transient long columnEpoch;

	/**
	 * WP-1 P1（仅服务端主线程）：本船本 tick 所有车轮 / 履带格共用的方块列缓存（{@link WheelLevelProbe} 的结果只由方块列和 y 范围定）。
	 * 世界、tick、{@link #terrainEpoch} 任一变了就换代清空；世界变了底层探针随之重建。
	 */
	public WheelColumnCache columnCache(Level level, long gameTime, long epoch) {
		if (columnCache == null || columnLevel != level) {
			columnCache = new WheelColumnCache(new WheelLevelProbe(level));
			columnLevel = level;
		} else if (columnTick != gameTime || columnEpoch != epoch) {
			columnCache.nextGeneration();
		}
		columnTick = gameTime;
		columnEpoch = epoch;
		return columnCache;
	}

	/** TR-6 G R2：车体正面快照（主线程 TrackHullSampler 写、物理线程只读）；null = 没在动 / 没有。 */
	private transient volatile TrackHullFace hullFace;
	/** TR-6 G R2（主线程）：本船船形（车头 / 车尾面）与上次采样的 tick。 */
	private transient TrackHullShape hullShape;
	private transient long hullTick = Long.MIN_VALUE;

	public void setHullFace(@Nullable TrackHullFace face) { hullFace = face; }

	@Nullable
	public TrackHullShape hullShape() { return hullShape; }

	public void setHullShape(@Nullable TrackHullShape shape) { hullShape = shape; }

	/** TR-6 G R2（主线程）：这一 tick 还没采过就记下并返回 true（一船一 tick 只采一次）。 */
	public boolean claimHullTick(long gameTime) {
		if (hullTick == gameTime) return false;
		hullTick = gameTime;
		return true;
	}

	/** TR-4 履带车变速箱快照 {档位（负 = 倒档）, 换档中 1/0, 发动机转速比 0..1, 负荷 0..1}（主线程只读）。 */
	public double[] gearboxState() { return gearbox.clone(); }

	/** 地面防收锁：上一物理步有轮子承重。 */
	public boolean weightOnWheels() {
		WheelStepResult r = lastResult;
		return r != null && r.contacts() > 0;
	}

	/** 上一物理步里这只轮子在结果数组中的下标；没有返回 −1。 */
	public int indexOf(long key) {
		long[] keys = lastKeys;
		for (int i = 0; i < keys.length; i++) if (keys[i] == key) return i;
		return -1;
	}

	@Nullable
	public WheelBodyState lastState() { return lastState; }

	/** GT-1 R3 这辆车装着巨型履带（物理线程每步按车轮写；主线程 {@code TrackHullSampler} 据此推平软方块，{@code TrackFoliage}）。 */
	public boolean giantTrack() { return giantTrack; }

	@Nullable
	public WheelStepResult lastResult() { return lastResult; }

	// ---- 物理线程 ----

	@Override
	public void applyForces(PhysShip physShip) {
		if (physShip == null || (wheels.isEmpty() && hooks.isEmpty())) return;
		try {
			if (physShip.isStatic()) return;
			long now = System.nanoTime();
			double dt = physicsDt(now);
			WheelBodyState state = readState(physShip, now);
			if (state == null) return;
			lastState = state;
			WheelVec f = WheelVec.ZERO, t = WheelVec.ZERO;
			if (!wheels.isEmpty()) {
				WheelVec[] wt = wheelsAndCatapult(state, now, dt);
				f = wt[0];
				t = wt[1];
			}
			// AG-1：尾钩（判钩 / 拦阻力），反力分两点给甲板船
			if (!hooks.isEmpty()) {
				WheelVec[] at = arrest(state, now, dt);
				if (at != null) {
					f = f.add(at[0]);
					t = t.add(at[1]);
				}
			}
			if (f.x != 0 || f.y != 0 || f.z != 0) physShip.applyInvariantForce(new Vector3d(f.x, f.y, f.z));
			if (t.x != 0 || t.y != 0 || t.z != 0) physShip.applyInvariantTorque(new Vector3d(t.x, t.y, t.z));
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	/** 车轮 + 弹射器一步；返回 {力, 对本船质心的力矩}（世界系）。 */
	private WheelVec[] wheelsAndCatapult(WheelBodyState state, long now, double dt) {
		WheelSpec[] specs = wheels.values().toArray(new WheelSpec[0]);
		java.util.Arrays.sort(specs, (a, b) -> Long.compare(a.key(), b.key()));
		// EM-1：站在别的船甲板上的轮子取该船本物理步的快照（没有 / 过期 → 该轮本步不接地）
		WheelBodyState[] decks = null;
		for (int i = 0; i < specs.length; i++) {
			if (specs[i].deckId() <= 0) continue;
			if (decks == null) decks = new WheelBodyState[specs.length];
			decks[i] = DeckRegistry.snapshot(specs[i].deckId(), now);
		}
		WheelStepResult r = stability.step(state, specs, solver.step(state, specs, decks, dt, now), dt, now);
		if (decks != null) {
			// 反作用力：甲板船受 −轮力（作用在接地点），由它自己的 VsDeckInducer 施加
			for (int i = 0; i < specs.length; i++) {
				WheelVec wf = r.wheelForce()[i];
				if (decks[i] == null || (wf.x == 0 && wf.y == 0 && wf.z == 0)) continue;
				DeckRegistry.addReaction(specs[i].deckId(), wf.mul(-1), r.wheelPoint()[i]);
				DeckRegistry.link(shipId, specs[i].deckId(), now);
			}
		}
		long[] keys = new long[specs.length];
		for (int i = 0; i < specs.length; i++) keys[i] = specs[i].key();
		lastKeys = keys;
		lastResult = r;
		taxiForwardSpeed = solver.taxiForwardSpeed();
		AircraftLanding observer = landing;
		if (observer != null) observer.publish(new LandingFrame(state, specs, r, solver.lastContacts(), decks, now));
		giantTrack = hasGiantTrack(specs);   // GT-1 R3 主线程推平软方块看它（TrackFoliage）
		// TR-6 G：履带格顶到世界地形墙面且够快 → 记碾压候选进本船队列（物理线程只入队，判定 / 拆方块 / 补速度在主线程 TrackCrushService）；
		// G R2 车体正面（主线程采好的快照）同样只入队
		try {
			grade = giantTrack ? GiantGrade.capture(state, specs, r, now) : null;
			if (r.contacts() > 0) TrackCrushScan.offer(shipId, state, specs, solver.lastContacts(), dt, now);
			TrackHullFace hull = hullFace;
			if (hull != null) TrackCrushScan.offerHull(shipId, state, hull, dt, now, hasGiantTrack(specs));
		} catch (RuntimeException e) {
			logOnce("trackCrush", e);  // 候选出错不能连累这一步的车轮力
		}
		com.yourname.radaraddon.vehicle.wheel.TrackGearbox gb = solver.gearbox();
		gearbox = new double[]{gb.gear(), gb.shifting() ? 1 : 0, gb.engine(), gb.load()};
		WheelVec f = r.force(), t = r.torque();
		// EM-1 P2：挂在弹射器上 → 弹射杆力（加在前轮挂点），等大反向给轨道所在船
		CatapultLink cat = CatapultLinks.get(shipId);
		if (cat != null) {
			WheelVec[] ct = catapult(cat, state, specs, r, now, dt);
			if (ct != null) {
				f = f.add(ct[0]);
				t = t.add(ct[1]);
			}
		}
		return new WheelVec[]{f, t};
	}

	/**
	 * AG-1 尾钩一步（每只尾钩一个 {@link TailhookRuntime}）：阻拦索在船上用该船本步快照（过期 → null：没钩住不判、钩住中零力松脱），
	 * 在陆上只和同维度的世界甲板配对。钩住就算接触（QoS 关联）；拦阻反力两点（滑轮座）给甲板船。返回 {力, 力矩}；没有力返回 null。
	 */
	@Nullable
	private WheelVec[] arrest(WheelBodyState state, long now, double dt) {
		List<ArrestLink> links = ArrestRegistry.all();
		hookRuntime.keySet().removeIf(k -> !hooks.containsKey(k));
		WheelVec f = WheelVec.ZERO, t = WheelVec.ZERO;
		Long[] keys = hooks.keySet().toArray(new Long[0]);
		java.util.Arrays.sort(keys);
		for (Long key : keys) {
			TailhookSpec spec = hooks.get(key);
			if (spec == null) continue;
			TailhookRuntime rt = hookRuntime.computeIfAbsent(key, k -> new TailhookRuntime());
			long wk = spec.worldKey();
			ArrestOutput o = rt.step(shipId, spec, state, links,
					l -> l.deckId() > 0 ? DeckRegistry.snapshot(l.deckId(), now) : (l.worldKey() == wk ? ArrestLink.WORLD_DECK : null),
					dt, now);
			ArrestLink eng = rt.engaged();
			hookState.put(key, new double[]{rt.theta(), rt.tipHeight(), eng != null ? 1 : 0, now});
			String ev = rt.pollEvent();
			if (!ev.isEmpty()) hookEvents.put(key, ev);
			if ("CLEAR".equals(ev)) hudHookDown = false;   // 钢索掉出钩 → 自动收钩（红石放下由方块实体锁住）
			if (eng != null && eng.deckId() > 0) DeckRegistry.link(shipId, eng.deckId(), now);  // 钩着就算接触：QoS 不单独冻住任一边
			if (o == null || !o.hasForce() || !o.force().finite()) continue;
			ArrestLink src = eng != null ? eng : ArrestRegistry.engagedFor(shipId);
			long deckId = src == null ? 0 : src.deckId();
			if (deckId > 0) {
				DeckRegistry.addReaction(deckId, o.reactA(), o.pointA());
				DeckRegistry.addReaction(deckId, o.reactB(), o.pointB());
			}
			f = f.add(o.force());
			t = t.add(o.point().sub(state.com()).cross(o.force()));
		}
		return f.x == 0 && f.y == 0 && f.z == 0 ? null : new WheelVec[]{f, t};
	}

	/**
	 * 弹射器一步：前轮是否压在甲板上取本步求解结果；轨道在船上就用该船本步快照（过期 → 传 null，行程中中止），
	 * 在陆上用世界恒等快照。返回 {力, 对本船质心的力矩}（世界系）；没有力返回 null。
	 */
	@Nullable
	private WheelVec[] catapult(CatapultLink cat, WheelBodyState state, WheelSpec[] specs, WheelStepResult r, long now, double dt) {
		boolean nose = false;
		int others = 0;
		double mainLoad = 0;
		for (int i = 0; i < specs.length && i < r.compression().length; i++) {
			if (specs[i].key() == cat.noseKey()) {
				nose = r.compression()[i] > 0;
			} else {
				others++;
				if (i < r.normalLoad().length) mainLoad += Math.max(0.0, r.normalLoad()[i]);
			}
		}
		// 主起落架还吃力 = 还在甲板上（看承重，不看压缩量）；只有前轮（没有别的起落架）就不做离舰判定
		boolean mains = others == 0 || mainLoad > CatapultTuning.FLYOFF_LOAD_W * state.mass() * CatapultTuning.G;
		long deckId = cat.deckId();
		WheelBodyState deck = deckId > 0 ? DeckRegistry.snapshot(deckId, now) : CatapultLink.WORLD_DECK;
		CatapultOutput o = cat.stepPhysics(state, deck, nose, mains, dt, now);
		if (o == null) return null;
		if (deckId > 0) DeckRegistry.link(shipId, deckId, now);  // 挂着就算接触：QoS 不单独冻住任一边
		WheelVec force = o.force();
		if (!force.finite() || (force.x == 0 && force.y == 0 && force.z == 0)) return null;
		if (deckId > 0) DeckRegistry.addReaction(deckId, force.mul(-1), o.point());
		return new WheelVec[]{force, o.point().sub(state.com()).cross(force)};
	}

	@Nullable
	private WheelBodyState readState(PhysShip physShip, long now) {
		ShipTransform tf = physShip.getTransform();
		if (tf == null) return null;
		Vector3dc p = tf.getPositionInWorld(), ps = tf.getPositionInShip();
		Quaterniondc q = tf.getShipToWorldRotation();
		if (p == null || ps == null || q == null) return null;
		Vector3dc[] vw = kinematics(physShip);
		WheelVec vel, omega;
		if (vw != null) {
			vel = new WheelVec(vw[0].x(), vw[0].y(), vw[0].z());
			omega = new WheelVec(vw[1].x(), vw[1].y(), vw[1].z());
		} else {
			// 读不到 PoseVel：线速度用差分，角速度置零（阻尼偏弱，但不会发散）
			double dt = prevPos == null ? 0 : (now - prevNanos) * 1e-9;
			vel = dt > 1e-4 && dt < 0.25
					? new WheelVec((p.x() - prevPos.x) / dt, (p.y() - prevPos.y) / dt, (p.z() - prevPos.z) / dt)
					: WheelVec.ZERO;
			omega = WheelVec.ZERO;
		}
		prevPos = new Vector3d(p);
		prevNanos = now;
		double mass = mass(physShip);
		if (!(mass > 0)) return null;
		return new WheelBodyState(new WheelVec(p.x(), p.y(), p.z()), new WheelVec(ps.x(), ps.y(), ps.z()),
				WheelFrame.fromQuaternion(q.x(), q.y(), q.z(), q.w()), vel, omega, mass, invInertia(physShip));
	}

	/**
	 * VW-4：船体系逆转动惯量（行优先 3×3）：VS 2.3 {@code PhysShipImpl.getInertia().getMomentOfInertiaTensor()}（反射）。
	 * 读不到 / 奇异 → null（求解器退回只按平动算有效质量）。
	 */
	@Nullable
	static double[] invInertia(PhysShip physShip) {
		try {
			Method inertia = ReflectCache.publicMethod(physShip.getClass(), "getInertia");
			Object in = inertia == null ? null : inertia.invoke(physShip);
			Method tensor = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getMomentOfInertiaTensor");
			Object t = tensor == null ? null : tensor.invoke(in);
			if (!(t instanceof Matrix3dc m)) return null;
			Matrix3d inv = new Matrix3d(m);
			if (!(Math.abs(inv.determinant()) > 1e-12)) return null;
			inv.invert();
			double[] out = new double[9];
			for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) out[3 * r + c] = inv.get(c, r);
			for (double v : out) if (!Double.isFinite(v)) return null;
			return out;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * VW-4：VS 实际物理步长（秒）。VS 2.3 同步模式下 = 物理速度 / (20 × 每游戏刻物理步数)（{@code VSCoreConfig.SERVER.pt}，默认 3 → 1/60），
	 * 不同步模式固定 1/60。原来写死 1/60：整合包把每刻物理步数调小（或物理速度调大）后，"一步停住"的摩擦按 1/60 算会每步过冲，
	 * 小车原地抖、自己溜（离线台架：1/20 时 10 s 溜 10–20 格）。每 5 s 重读一次配置；读不到用 1/60。
	 */
	static double physicsDt(long now) {
		if (now - physDtRead < 5_000_000_000L && physDtRead != Long.MIN_VALUE) return physDt;
		physDtRead = now;
		double dt = WheelTuning.PHYS_DT;
		try {
			Class<?> cfg = Class.forName("org.valkyrienskies.core.impl.config.VSCoreConfig");
			Object server = cfg.getField("SERVER").get(null);
			Method getPt = ReflectCache.publicMethod(server.getClass(), "getPt");
			Object pt = getPt == null ? null : getPt.invoke(server);
			Method sync = pt == null ? null : ReflectCache.publicMethod(pt.getClass(), "getSynchronizePhysics");
			Method ticks = pt == null ? null : ReflectCache.publicMethod(pt.getClass(), "getPhysicsTicksPerGameTick");
			Method getPhysics = ReflectCache.publicMethod(server.getClass(), "getPhysics");
			Object physics = getPhysics == null ? null : getPhysics.invoke(server);
			Method speed = physics == null ? null : ReflectCache.publicMethod(physics.getClass(), "getPhysicsSpeed");
			if (sync != null && ticks != null && Boolean.TRUE.equals(sync.invoke(pt))) {
				Object n = ticks.invoke(pt), sp = speed == null ? null : speed.invoke(physics);
				int perTick = n instanceof Number num ? Math.max(1, num.intValue()) : 3;
				double s = sp instanceof Number num && num.doubleValue() > 0 ? num.doubleValue() : 1.0;
				dt = s / (20.0 * perTick);
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			logOnce("physicsDt", e);
		}
		dt = Math.max(1.0 / 480.0, Math.min(0.2, dt));
		if (Math.abs(dt - physDt) > 1e-9) System.err.println("[RadarWheel] VS physics step " + String.format(java.util.Locale.ROOT, "%.4f", dt) + " s");
		physDt = dt;
		return dt;
	}

	/** VS 2.3 {@code PhysShipImpl.getPoseVel()} → {@code getVel()/getOmega()}；接口未导出，反射并缓存。 */
	@Nullable
	static Vector3dc[] kinematics(PhysShip physShip) {
		Method[] m = KINEMATICS.computeIfAbsent(physShip.getClass(), VsWheelInducer::resolveKinematics);
		if (m.length < 3) return null;
		try {
			Object pv = m[0].invoke(physShip);
			if (pv == null) return null;
			Object v = m[1].invoke(pv), w = m[2].invoke(pv);
			return v instanceof Vector3dc a && w instanceof Vector3dc b ? new Vector3dc[]{a, b} : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static Method[] resolveKinematics(Class<?> type) {
		try {
			Method pose = type.getMethod("getPoseVel");
			Class<?> pv = pose.getReturnType();
			return new Method[]{pose, pv.getMethod("getVel"), pv.getMethod("getOmega")};
		} catch (ReflectiveOperationException | RuntimeException e) {
			logOnce("PoseVel", e);
			return new Method[0];
		}
	}

	private double mass(PhysShip physShip) {
		return massOf(physShip, massHint);
	}

	/** VS 2.3 {@code PhysShipImpl.getInertia().getShipMass()}（反射）；读不到用 fallback。 */
	static double massOf(PhysShip physShip, double fallback) {
		try {
			Method inertia = ReflectCache.publicMethod(physShip.getClass(), "getInertia");
			Object in = inertia == null ? null : inertia.invoke(physShip);
			Method shipMass = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getShipMass");
			Object m = shipMass == null ? null : shipMass.invoke(in);
			if (m instanceof Number n && n.doubleValue() > 0) return n.doubleValue();
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
		return fallback;
	}

	/** GT-1 R2 这辆车装着巨型履带（车体正面的碾压候选按巨型档次判）。 */
	private static boolean hasGiantTrack(WheelSpec[] specs) {
		for (WheelSpec s : specs) if (s != null && s.kind() == com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_GIANT) return true;
		return false;
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) {
			System.err.println("[RadarWheel] " + where + " failed: " + t);
		}
	}
}
