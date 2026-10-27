package com.yourname.radaraddon.vehicle.arrest;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.ArrestRegistry;
import com.yourname.radaraddon.vs2.CatapultHookIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 阻拦机（AG-1，新方块实体 ID {@code radaraddon:arrest_sheave}）：只挂在主滑轮座（朝南 / 朝东）上。顶层类，主线程。
 * <p>
 * 每 tick：认配对（1 s 一次或所在船变了）→ 登记阻拦索 {@link ArrestRegistry}（飞机物理线程据此判钩）→ 甲板船发布快照 / 接收反力 →
 * 收回 / 换索 / 看门狗（{@link ArrestLink#stepMain}）→ 取物理线程事件提示玩家 → 编号（按透镜朝向从舰尾往前）→ 同步给客户端画钢索。
 * 力只在物理线程算（飞机的车轮 inducer）。新 NBT：{@code ArrestRunout}（拉出长度档）、{@code ArrestArmed}（启用）；其余为客户端同步字段。
 */
public class ArrestSheaveBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
	private static final double TICK = 0.05;
	private static final double STALE_SECONDS = 0.5;
	private static final double NOTIFY_RADIUS = 128.0;
	private static final int HEARTBEAT_TICKS = 20;

	private int runoutIdx = ArrestTuning.DEFAULT_RUNOUT_INDEX;
	private boolean armed = true;
	// ---- 服务端运行态（不存盘：重进世界钢索复位） ----
	@Nullable
	private ArrestWireGeom geom;
	@Nullable
	private ArrestLink link;
	private long deckId = -1;
	private int heartbeat;
	private int lastPhaseSent = -1;
	private long lastHookSent;
	// ---- 同步给客户端 ----
	private int phaseOrd;
	private int span;
	private int wireNo = 1;
	/** 钩住时：尾钩方块（飞机船坞 BlockPos.asLong），客户端把 V 字顶点锁到它画面上的钩尖。 */
	private long hookedHook;
	private float vx, vy, vz;
	private boolean hasVertex;
	private float retractLeft, partLeft;
	private float lastV0 = Float.NaN, lastRunout, lastPeakG, lastPeakLoad, lastOffset, lastTime;
	private String lastReason = "";
	// ---- 客户端外推 ----
	private int ticksSinceSync;

	public ArrestSheaveBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.ARREST_SHEAVE_BE.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

	public double runout() { return ArrestTuning.RUNOUTS[runoutIdx]; }

	@Nullable
	public ArrestLink link() { return link; }

	public Direction facing() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof ArrestSheaveBlock ? st.getValue(ArrestSheaveBlock.FACING) : Direction.SOUTH;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			ticksSinceSync++;
			return;
		}
		if (!VsPhysics.isLiveLevel(level)) return;
		long gt = level.getGameTime(), now = System.nanoTime();
		Object ship = VsPhysics.shipAt(level, worldPosition);
		long shipId = ship == null ? 0 : Math.max(0, VsPhysics.shipId(ship));
		if (ship != null) VsPhysics.deckController(ship);  // 钢索所在船发布甲板快照、接收拦阻反力
		if (geom == null || gt % 20 == 0 || shipId != deckId) rescan(shipId);
		ArrestLink l = link;
		if (l == null) {
			sync(gt);
			return;
		}
		l.stepMain(TICK, now, STALE_SECONDS);
		drainEvents(l);
		if (gt % 20 == 0) {
			wireNo = number(l, gt);
			l.setWireNo(wireNo);
		}
		if (l.engaged()) VsPhysics.wakeById(l.aircraftId());
		sync(gt);
	}

	// ---- 配对 ----

	private void rescan(long shipId) {
		ArrestWireGeom g = ArrestWireGeom.scan(level, worldPosition);
		if (g != null && g.equals(geom) && shipId == deckId) return;
		ArrestLink old = link;
		if (old != null) {
			if (old.engaged()) notifyNear(Component.translatable("radaraddon.arrest.wire_changed"));
			ArrestRegistry.unregister(old);
		}
		geom = g;
		deckId = shipId;
		span = g == null ? 0 : g.span;
		link = g == null ? null : new ArrestLink(new ArrestShot(g.a(), g.b()), shipId, shipId > 0 ? 0 : CatapultHookIndex.worldKey(level));
		if (link != null) {
			link.setRunout(runout());
			link.setArmed(armed);
			ArrestRegistry.register(link);
		}
		lastPhaseSent = -1;
		invalidateRenderBoundingBox();
	}

	/** 本甲板上的阻拦索按"离舰尾多远"编号（1 号最靠后）；舰尾方向取透镜朝向，没透镜按沿甲板方向的坐标。 */
	private int number(ArrestLink me, long gt) {
		long key = me.deckId() > 0 ? me.deckId() : me.worldKey();
		Direction aft = LandingLensIndex.aft(key, gt);
		WheelVec ax;
		if (aft != null) {
			ax = new WheelVec(aft.getStepX(), 0, aft.getStepZ());
		} else {
			WheelVec ab = me.b().sub(me.a());
			ax = new WheelVec(-ab.z, 0, ab.x).normalize(new WheelVec(0, 0, 1));
		}
		double mine = me.a().add(me.b()).mul(0.5).dot(ax);
		int n = 1;
		for (ArrestLink o : ArrestRegistry.all()) {
			if (o == me || !o.alive() || o.deckId() != me.deckId() || o.worldKey() != me.worldKey()) continue;
			if (o.a().add(o.b()).mul(0.5).dot(ax) > mine + 1e-6) n++;
		}
		return n;
	}

	// ---- 玩家操作 ----

	public void cycleRunout(Player player) {
		runoutIdx = (runoutIdx + 1) % ArrestTuning.RUNOUTS.length;
		if (link != null) link.setRunout(runout());
		setChanged();
		lastPhaseSent = -1;
		player.displayClientMessage(Component.translatable("radaraddon.arrest.runout_set", fmt(runout()),
				fmt(ArrestTuning.maxSpeed(runout()))), true);
	}

	public void toggleArmed(Player player) {
		armed = !armed;
		if (link != null) link.setArmed(armed);
		setChanged();
		lastPhaseSent = -1;
		player.displayClientMessage(Component.translatable(armed ? "radaraddon.arrest.armed" : "radaraddon.arrest.disarmed"), true);
	}

	private void drainEvents(ArrestLink l) {
		for (String ev = l.pollEvent(); ev != null; ev = l.pollEvent()) {
			ArrestStatus s = l.status();
			if ("CATCH".equals(ev)) {
				notifyNear(Component.translatable("radaraddon.arrest.catch", wireNo, fmt(s.v())));
			} else if ("TRAP".equals(ev)) {
				notifyNear(Component.translatable("radaraddon.arrest.trap", wireNo, fmt(s.lastV0()), fmt(s.lastRunout()),
						fmt(s.lastPeakG()), fmt(s.lastTime()), fmt(Math.abs(s.lastOffset()))));
			} else if ("PARTED".equals(ev)) {
				notifyNear(Component.translatable("radaraddon.arrest.parted", wireNo, fmt(s.lastV0()), fmt(ArrestTuning.maxSpeed(s.runout()))));
			} else if (ev.startsWith("ABORT")) {
				notifyNear(Component.translatable("radaraddon.arrest.event." + ev.toLowerCase(Locale.ROOT)));
			}
			lastPhaseSent = -1;
		}
	}

	private void notifyNear(Component msg) {
		Vec3 c = Vec3.atCenterOf(worldPosition);
		Object ship = VsPhysics.shipAt(level, worldPosition);
		if (ship != null) {
			Vec3 w = VsPhysics.pointToWorld(ship, c, false);
			if (w != null) c = w;
		}
		for (Player p : level.players()) {
			if (p.distanceToSqr(c) <= NOTIFY_RADIUS * NOTIFY_RADIUS) p.displayClientMessage(msg, true);
		}
	}

	// ---- 同步 ----

	private void sync(long gt) {
		ArrestLink l = link;
		ArrestStatus s = l == null ? null : l.status();
		int ph = s == null ? ArrestPhase.READY.ordinal() : s.phase().ordinal();
		long hook = l != null && l.engaged() ? l.hookKey() : 0L;
		// 钩住时每 2 tick 同步一次（V 字顶点兜底；画面主要锁到尾钩）；收回是匀速，客户端外推，心跳校一次
		boolean moving = s != null && (s.phase() == ArrestPhase.RUNOUT || s.phase() == ArrestPhase.HOLD || s.phase() == ArrestPhase.SLACK)
				&& gt % 2 == 0;
		if (!moving && ph == lastPhaseSent && hook == lastHookSent && ++heartbeat < HEARTBEAT_TICKS) return;
		heartbeat = 0;
		lastPhaseSent = ph;
		lastHookSent = hook;
		phaseOrd = ph;
		hookedHook = hook;
		WheelVec v = s == null ? null : s.vertex();
		hasVertex = v != null;
		if (v != null) {
			vx = (float) v.x;
			vy = (float) v.y;
			vz = (float) v.z;
		}
		if (s != null) {
			retractLeft = (float) s.retractLeft();
			partLeft = (float) s.partLeft();
			lastV0 = (float) s.lastV0();
			lastRunout = (float) s.lastRunout();
			lastPeakG = (float) s.lastPeakG();
			lastPeakLoad = (float) s.lastPeakLoad();
			lastOffset = (float) s.lastOffset();
			lastTime = (float) s.lastTime();
			lastReason = s.lastReason();
		}
		sendData();
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("ArrestRunout", runoutIdx);
		tag.putBoolean("ArrestArmed", armed);
		if (!clientPacket) return;
		tag.putInt("Phase", phaseOrd);
		tag.putInt("Span", span);
		tag.putInt("WireNo", wireNo);
		tag.putLong("HookedHook", hookedHook);
		tag.putBoolean("HasVertex", hasVertex);
		tag.putFloat("Vx", vx);
		tag.putFloat("Vy", vy);
		tag.putFloat("Vz", vz);
		tag.putFloat("RetractLeft", retractLeft);
		tag.putFloat("PartLeft", partLeft);
		tag.putFloat("LastV0", lastV0);
		tag.putFloat("LastRunout", lastRunout);
		tag.putFloat("LastPeakG", lastPeakG);
		tag.putFloat("LastPeakLoad", lastPeakLoad);
		tag.putFloat("LastOffset", lastOffset);
		tag.putFloat("LastTime", lastTime);
		tag.putString("LastReason", lastReason);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		runoutIdx = tag.contains("ArrestRunout")
				? Math.max(0, Math.min(ArrestTuning.RUNOUTS.length - 1, tag.getInt("ArrestRunout"))) : ArrestTuning.DEFAULT_RUNOUT_INDEX;
		armed = !tag.contains("ArrestArmed") || tag.getBoolean("ArrestArmed");
		if (!clientPacket) return;
		phaseOrd = Math.max(0, Math.min(ArrestPhase.values().length - 1, tag.getInt("Phase")));
		int oldSpan = span;
		span = tag.getInt("Span");
		if (oldSpan != span) invalidateRenderBoundingBox();
		wireNo = tag.getInt("WireNo");
		hookedHook = tag.getLong("HookedHook");
		hasVertex = tag.getBoolean("HasVertex");
		vx = tag.getFloat("Vx");
		vy = tag.getFloat("Vy");
		vz = tag.getFloat("Vz");
		retractLeft = tag.getFloat("RetractLeft");
		partLeft = tag.getFloat("PartLeft");
		lastV0 = tag.getFloat("LastV0");
		lastRunout = tag.getFloat("LastRunout");
		lastPeakG = tag.getFloat("LastPeakG");
		lastPeakLoad = tag.getFloat("LastPeakLoad");
		lastOffset = tag.getFloat("LastOffset");
		lastTime = tag.getFloat("LastTime");
		lastReason = tag.getString("LastReason");
		ticksSinceSync = 0;
	}

	// ---- 客户端（渲染 / 护目镜） ----

	public ArrestPhase phase() { return ArrestPhase.values()[phaseOrd]; }
	public int span() { return span; }
	public int wireNo() { return wireNo; }
	public long hookedHook() { return hookedHook; }
	public boolean validWire() { return span >= ArrestTuning.MIN_SPAN; }

	/** 同步来的 V 字顶点（甲板本地）；收回中按收回速度外推；没有返回 null。 */
	@Nullable
	public WheelVec syncedVertex(float partial) {
		if (!hasVertex) return null;
		WheelVec v = new WheelVec(vx, vy, vz);
		if (phase() != ArrestPhase.RETRACT || retractLeft <= 1e-4) return v;
		double left = Math.max(0.0, retractLeft - ArrestTuning.RETRACT_SPEED * (ticksSinceSync + partial) * TICK);
		WheelVec a = ArrestWireGeom.endA(worldPosition, facing());
		WheelVec across = new WheelVec(facing().getStepX(), 0, facing().getStepZ());
		WheelVec d = v.sub(a);
		WheelVec onLine = a.add(across.mul(d.dot(across))).add(new WheelVec(0, d.y, 0));
		return onLine.add(v.sub(onLine).mul(left / retractLeft));
	}

	@Override
	protected AABB createRenderBoundingBox() {
		AABB box = new AABB(worldPosition).inflate(2);
		if (span <= 0) return box;
		Direction f = facing();
		double reach = ArrestTuning.RUNOUTS[ArrestTuning.RUNOUTS.length - 1] * ArrestTuning.OVERRUN_FACTOR;
		AABB far = new AABB(worldPosition.relative(f, span + 1)).inflate(2);
		AABB both = box.minmax(far);
		return both.inflate(f.getAxis() == Direction.Axis.X ? 0 : reach, 3, f.getAxis() == Direction.Axis.Z ? 0 : reach);
	}

	public void appendStatus(List<Component> out) {
		if (!validWire()) {
			out.add(Component.translatable("radaraddon.arrest.no_pair", ArrestTuning.MIN_SPAN, ArrestTuning.MAX_SPAN));
			return;
		}
		out.add(Component.translatable("radaraddon.arrest.goggle.wire", wireNo, span, fmt(runout()), fmt(ArrestTuning.maxSpeed(runout()))));
		Component phase = Component.translatable("radaraddon.arrest.phase." + phase().name().toLowerCase(Locale.ROOT));
		out.add(Component.translatable(armed ? "radaraddon.arrest.goggle.phase" : "radaraddon.arrest.goggle.phase_off", phase));
		if (phase() == ArrestPhase.PARTED) out.add(Component.translatable("radaraddon.arrest.goggle.parted", fmt(partLeft)));
		if (Float.isFinite(lastV0)) {
			out.add(Component.translatable("radaraddon.arrest.goggle.last", fmt(lastV0), fmt(lastRunout), fmt(lastPeakG), fmt(lastPeakLoad),
					fmt(Math.abs(lastOffset)), fmt(lastTime)));
		}
		if (!lastReason.isEmpty()) {
			out.add(Component.translatable("radaraddon.arrest.goggle.miss",
					Component.translatable("radaraddon.arrest.reason." + lastReason.toLowerCase(Locale.ROOT))));
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.goggle.title")));
		List<Component> lines = new ArrayList<>();
		appendStatus(lines);
		lines.add(Component.translatable("radaraddon.arrest.goggle.help"));
		for (Component c : lines) tooltip.add(Component.literal("    ").append(c));
		return true;
	}

	static String fmt(double v) {
		if (!Double.isFinite(v)) return "-";
		return String.format(Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : Math.abs(v) >= 10 ? "%.1f" : "%.2f", v);
	}

	@Override
	public void invalidate() {
		ArrestLink l = link;
		if (l != null && level != null && !level.isClientSide) ArrestRegistry.unregister(l);
		link = null;
		super.invalidate();
	}
}
