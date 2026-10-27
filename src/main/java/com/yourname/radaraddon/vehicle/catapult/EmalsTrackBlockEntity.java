package com.yourname.radaraddon.vehicle.catapult;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.CatapultHookCandidate;
import com.yourname.radaraddon.vs2.CatapultHookIndex;
import com.yourname.radaraddon.vs2.CatapultLinks;
import com.yourname.radaraddon.vs2.DeckRegistry;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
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
 * 弹射器本体（EM-1 R1，新方块实体 ID {@code radaraddon:emals_track}）：只挂在轨道**起点段**上。顶层类，主线程。
 * <p>
 * 一条轨道就是一台弹射器：有没有控制台都能用（飞行员在机载雷达 HUD 上挂钩 / 弹射 / 换档 / 脱钩，或者停稳 1 s 自动挂钩）；
 * 弹射控制台只是绑定到这里的遥控面板。每 tick：认轨道（1 s 一次或甲板变了）→ 推进梭车 / 看门狗（{@link CatapultLink#stepMain}）→
 * 取物理线程事件提示玩家 → 执行 HUD / 控制台的请求 → READY 时在本甲板的候选前起落架里挂钩（{@link CatapultHookIndex}），
 * 同时把"在挂钩区里"的飞机登记给 HUD（{@link CatapultLinks#offerZone}）→ HOOKED 时预检、发令 → 挂钩飞机保持唤醒。
 * 力只在物理线程算（飞机的车轮 inducer，见 {@link CatapultLinks}）。
 * 新 NBT 键：{@code EmalsSpeed}（末速档下标）；其余为客户端同步字段（梭车画面、护目镜、控制台界面）。
 */
public class EmalsTrackBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
	private static final double TICK = 0.05;
	/** 挂钩后物理线程这么久没推进 → 脱钩 / 中止。 */
	private static final double STALE_SECONDS = 0.5;
	private static final double NOTIFY_RADIUS = 64.0;
	/** 下过指令的玩家（控制台 / HUD）这么久内也收提示，即使离轨道远。 */
	private static final long LISTEN_TICKS = 20 * 60;
	private static final int HEARTBEAT_TICKS = 40;

	private int speedIdx = CatapultTuning.DEFAULT_SPEED_INDEX;
	// ---- 服务端运行态（不存盘：重进世界梭车回到起点、没挂钩） ----
	@Nullable
	private EmalsTrackGeom geom;
	@Nullable
	private CatapultLink link;
	private long deckId = -1;
	private long hookedAircraft;
	private boolean inShot;
	/** 正在挂钩区里停稳计时的飞机（0 = 没有）与开始时刻。 */
	private long dwellAircraft;
	private long dwellSince;
	private final Map<UUID, Long> listeners = new HashMap<>();
	private int heartbeat;
	private int lastPhaseSent = -1;
	// ---- 同步给客户端（渲染 / 护目镜 / 控制台界面） ----
	private int phaseOrd;
	private float shuttleS, shuttleV, accel;
	private int trackLen;
	private long deckShip;
	private float hookedMassT;
	private String preReason = "";
	private float preFeasible = Float.NaN;
	private float lastRelease = Float.NaN, lastPeakG, lastP2m, lastEnergyMJ;
	// ---- 客户端外推 ----
	private int ticksSinceSync;

	public EmalsTrackBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.EMALS_TRACK_BE.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

	public double endSpeed() { return CatapultTuning.END_SPEEDS[speedIdx]; }

	/** 主线程：这台弹射器的跨线程外壳（轨道无效时为 null）。控制台 / HUD 的操作经它的请求位。 */
	@Nullable
	public CatapultLink link() { return link; }

	/** 主线程：记下下指令的玩家，之后一分钟内的提示也发给他（控制台可能离轨道很远）。 */
	public void addListener(Player player) {
		if (player != null && level != null) listeners.put(player.getUUID(), level.getGameTime());
	}

	private boolean isStart() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof EmalsTrackBlock && st.getValue(EmalsTrackBlock.PART) == EmalsTrackPart.START;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			ticksSinceSync++;
			return;
		}
		if (!VsPhysics.isLiveLevel(level) || !isStart()) return;
		long gt = level.getGameTime(), now = System.nanoTime();
		Object ship = VsPhysics.shipAt(level, worldPosition);
		long shipId = ship == null ? 0 : Math.max(0, VsPhysics.shipId(ship));
		if (ship != null) VsPhysics.deckController(ship);  // 轨道所在船发布甲板快照、接收弹射反力
		if (geom == null || gt % 20 == 0 || shipId != deckId) rescan(shipId);
		CatapultLink l = link;
		if (l == null) {
			sync(gt);
			return;
		}
		l.stepMain(TICK, now, STALE_SECONDS);
		drainEvents(l);
		if (hookedAircraft != 0 && !l.engaged()) {
			CatapultLinks.detach(hookedAircraft, l);
			hookedAircraft = 0;
		}
		CatapultPhase phase = l.phase();
		if (inShot && (phase == CatapultPhase.READY || phase == CatapultPhase.RETRACT)) finishShot(l);
		int steps = l.consumeSpeedSteps();
		if (steps != 0) stepSpeed(steps);
		if (l.consumeUnhookRequest()) {
			if (phase == CatapultPhase.HOOKED) {
				l.unhook();
				notifyNear(Component.translatable("radaraddon.emals.unhooked"));
			} else {
				notifyNear(Component.translatable("radaraddon.emals.not_hooked"));
			}
		}
		long deckKey = shipId > 0 ? shipId : CatapultHookIndex.worldKey(level);
		long hookReq = l.consumeHookRequest();
		phase = l.phase();
		if (phase == CatapultPhase.READY) {
			tryHook(l, deckKey, shipId, gt, now, hookReq);
		} else if (phase == CatapultPhase.HOOKED && !CatapultHookIndex.present(deckKey, l.aircraftId(), l.noseKey(), gt)) {
			l.unhook();  // 前起落架收了 / 拆了 / 飞机滑走了
			notifyNear(Component.translatable("radaraddon.emals.unhooked"));
		}
		if (l.consumeFireRequest()) fire(l);
		if (l.engaged()) VsPhysics.wakeById(l.aircraftId());
		if (l.phase() == CatapultPhase.HOOKED && gt % 10 == 0) previewPreflight(l);
		sync(gt);
	}

	// ---- 轨道 ----

	private void rescan(long shipId) {
		EmalsTrackGeom g = EmalsTrackGeom.fromStart(level, worldPosition);
		if (g != null && g.equals(geom) && shipId == deckId) return;
		CatapultLink old = link;
		if (old != null) {
			if (old.engaged()) {
				old.abort();
				drainEvents(old);
				if (inShot) finishShot(old);
				notifyNear(Component.translatable("radaraddon.emals.track_changed"));
			}
			if (hookedAircraft != 0) CatapultLinks.detach(hookedAircraft, old);
		}
		hookedAircraft = 0;
		inShot = false;
		dwellAircraft = 0;
		geom = g;
		deckId = shipId;
		deckShip = shipId;
		link = g != null && g.valid()
				? new CatapultLink(new CatapultShot(g.startLocal(), g.dirLocal(), WheelVec.UP, g.stroke()), shipId) : null;
		if (link != null) link.setEndSpeed(endSpeed());
		trackLen = g == null ? 0 : g.length();
		lastPhaseSent = -1;
		invalidateRenderBoundingBox();
	}

	// ---- 挂钩 / 发令 / 换档 ----

	/**
	 * READY：挂钩区里的候选都登记给 HUD；有挂钩请求（HUD / 控制台）就立即挂请求的那架（0 = 任意一架），
	 * 否则停稳 {@link CatapultTuning#HOOK_DWELL_SECONDS} 自动挂（慢慢滑过起点的飞机不会被牵制杆拽住）。
	 */
	private void tryHook(CatapultLink l, long deckKey, long shipId, long gt, long now, long hookReq) {
		List<CatapultHookCandidate> cands = CatapultHookIndex.on(deckKey, gt);
		WheelBodyState deck = shipId > 0 ? DeckRegistry.snapshot(shipId, now) : CatapultLink.WORLD_DECK;
		if (cands.isEmpty() || deck == null) {  // 甲板船还没发布快照（刚挂上 inducer）：下一 tick 再试
			dwellAircraft = 0;
			if (hookReq >= 0) notifyNear(Component.translatable("radaraddon.emals.no_aircraft"));
			return;
		}
		List<CatapultHookCandidate> zone = new ArrayList<>(2);
		List<WheelBodyState> zoneAir = new ArrayList<>(2);
		for (CatapultHookCandidate c : cands) {
			WheelBodyState air = c.inducer().lastState();
			if (air == null || c.aircraftId() == shipId || CatapultLinks.get(c.aircraftId()) != null) continue;
			if (!l.inHookZone(air, deck, c.hookShip())) continue;
			CatapultLinks.offerZone(c.aircraftId(), l, gt);
			zone.add(c);
			zoneAir.add(air);
		}
		if (zone.isEmpty()) {
			dwellAircraft = 0;
			if (hookReq >= 0) notifyNear(Component.translatable("radaraddon.emals.no_aircraft"));
			return;
		}
		int pick = -1;
		if (hookReq >= 0) {
			for (int i = 0; i < zone.size() && pick < 0; i++) {
				if (hookReq == 0 || zone.get(i).aircraftId() == hookReq) pick = i;
			}
		} else {
			CatapultHookCandidate c = zone.get(0);
			if (dwellAircraft != c.aircraftId()) {
				dwellAircraft = c.aircraftId();
				dwellSince = gt;
			}
			if ((gt - dwellSince) * TICK >= CatapultTuning.HOOK_DWELL_SECONDS) pick = 0;
		}
		if (pick < 0) {
			if (hookReq > 0) notifyNear(Component.translatable("radaraddon.emals.no_aircraft"));
			return;
		}
		CatapultHookCandidate c = zone.get(pick);
		if (!l.tryHook(c.aircraftId(), c.noseKey(), zoneAir.get(pick), deck, c.hookShip(), now)) return;
		if (!CatapultLinks.attach(c.aircraftId(), l)) {
			l.unhook();
			return;
		}
		hookedAircraft = c.aircraftId();
		dwellAircraft = 0;
		previewPreflight(l);
		notifyNear(Component.translatable("radaraddon.emals.hooked", fmt(l.status().mass() / 1000.0), fmt(endSpeed())));
	}

	private void fire(CatapultLink l) {
		CatapultPhase phase = l.phase();
		if (phase != CatapultPhase.HOOKED) {
			notifyNear(Component.translatable(phase == CatapultPhase.READY ? "radaraddon.emals.not_hooked" : "radaraddon.emals.busy"));
			return;
		}
		CatapultPreflight p = l.fire(endSpeed());
		preReason = p.reason();
		preFeasible = (float) p.feasibleSpeed();
		if (p.ok()) {
			inShot = true;
			notifyNear(Component.translatable("radaraddon.emals.fire", fmt(endSpeed()), fmt(p.requiredJ() / 1e6), fmt(p.accel() / CatapultTuning.G)));
		} else {
			notifyNear(Component.translatable("radaraddon.emals.refused." + p.reason().toLowerCase(Locale.ROOT), fmt(p.feasibleSpeed())));
		}
		lastPhaseSent = -1;
	}

	/** 末速换档（HUD / 控制台），循环；挂着飞机时重新预演预检。 */
	private void stepSpeed(int steps) {
		int n = CatapultTuning.END_SPEEDS.length;
		speedIdx = Math.floorMod(speedIdx + steps, n);
		if (link != null) {
			link.setEndSpeed(endSpeed());
			if (link.phase() == CatapultPhase.HOOKED) previewPreflight(link);
		}
		setChanged();
		lastPhaseSent = -1;
		notifyNear(Component.translatable("radaraddon.emals.speed_set", fmt(endSpeed())));
	}

	/** HOOKED 时按当前末速档预演预检，给护目镜 / 控制台看（不发令）。 */
	private void previewPreflight(CatapultLink l) {
		CatapultStatus s = l.status();
		CatapultPreflight p = CatapultPreflight.check(s.mass(), 0.0, endSpeed(), l.stroke());
		hookedMassT = (float) (s.mass() / 1000.0);
		preReason = p.reason();
		preFeasible = (float) p.feasibleSpeed();
	}

	/** 弹射结束（脱钩 / 中止）：记下本次数据（用电只记录，不设上限）。 */
	private void finishShot(CatapultLink l) {
		inShot = false;
		CatapultStatus s = l.status();
		lastEnergyMJ = (float) (s.energyJ() / 1e6);
		lastRelease = (float) s.releaseSpeed();
		lastPeakG = s.mass() > 0 ? (float) (s.peakForce() / (s.mass() * CatapultTuning.G)) : 0f;
		lastP2m = s.meanForce() > 0 ? (float) (s.peakForce() / s.meanForce()) : 0f;
		lastPhaseSent = -1;
	}

	private void drainEvents(CatapultLink l) {
		for (String ev = l.pollEvent(); ev != null; ev = l.pollEvent()) {
			if ("RELEASE".equals(ev)) {
				CatapultStatus s = l.status();
				notifyNear(Component.translatable("radaraddon.emals.release", fmt(s.releaseSpeed()),
						fmt(s.mass() > 0 ? s.peakForce() / (s.mass() * CatapultTuning.G) : 0)));
			} else if (!ev.isEmpty()) {
				notifyNear(Component.translatable("radaraddon.emals.event." + ev.toLowerCase(Locale.ROOT)));
			}
		}
	}

	/** 提示：轨道起点 64 m 内的玩家 + 一分钟内下过指令的玩家（控制台可能在舰岛上）。 */
	private void notifyNear(Component msg) {
		Vec3 c = Vec3.atCenterOf(worldPosition);
		Object ship = VsPhysics.shipAt(level, worldPosition);
		if (ship != null) {
			Vec3 w = VsPhysics.pointToWorld(ship, c, false);
			if (w != null) c = w;
		}
		long gt = level.getGameTime();
		listeners.values().removeIf(t -> gt - t > LISTEN_TICKS);
		for (Player p : level.players()) {
			if (p.distanceToSqr(c) <= NOTIFY_RADIUS * NOTIFY_RADIUS || listeners.containsKey(p.getUUID())) p.displayClientMessage(msg, true);
		}
	}

	// ---- 同步 ----

	private void sync(long gt) {
		CatapultLink l = link;
		CatapultStatus s = l == null ? null : l.status();
		int ph = s == null ? CatapultPhase.READY.ordinal() : s.phase().ordinal();
		// 张紧 / 行程每 tick 同步（≤ 3 s）；回位是匀速，客户端外推，半秒校一次
		boolean moving = s != null && (s.phase() == CatapultPhase.TENSION || s.phase() == CatapultPhase.STROKE
				|| (s.phase() == CatapultPhase.RETRACT && gt % 10 == 0));
		if (!moving && ph == lastPhaseSent && ++heartbeat < HEARTBEAT_TICKS) return;
		heartbeat = 0;
		lastPhaseSent = ph;
		phaseOrd = ph;
		shuttleS = s == null ? 0f : (float) s.shuttleS();
		shuttleV = s == null ? 0f : (float) s.shuttleV();
		accel = s == null ? 0f : (float) s.accel();
		if (s == null || s.phase() == CatapultPhase.READY) hookedMassT = 0f;
		sendData();
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("EmalsSpeed", speedIdx);
		if (!clientPacket) return;
		tag.putInt("Phase", phaseOrd);
		tag.putFloat("ShuttleS", shuttleS);
		tag.putFloat("ShuttleV", shuttleV);
		tag.putFloat("Accel", accel);
		tag.putInt("TrackLen", trackLen);
		tag.putLong("DeckShip", deckShip);
		tag.putFloat("HookedMassT", hookedMassT);
		tag.putString("PreReason", preReason);
		tag.putFloat("PreFeasible", preFeasible);
		tag.putFloat("LastRelease", lastRelease);
		tag.putFloat("LastPeakG", lastPeakG);
		tag.putFloat("LastP2m", lastP2m);
		tag.putFloat("LastEnergyMJ", lastEnergyMJ);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		speedIdx = tag.contains("EmalsSpeed")
				? Math.max(0, Math.min(CatapultTuning.END_SPEEDS.length - 1, tag.getInt("EmalsSpeed"))) : CatapultTuning.DEFAULT_SPEED_INDEX;
		if (!clientPacket) return;
		phaseOrd = Math.max(0, Math.min(CatapultPhase.values().length - 1, tag.getInt("Phase")));
		shuttleS = tag.getFloat("ShuttleS");
		shuttleV = tag.getFloat("ShuttleV");
		accel = tag.getFloat("Accel");
		int oldLen = trackLen;
		trackLen = tag.getInt("TrackLen");
		if (oldLen != trackLen) invalidateRenderBoundingBox();
		deckShip = tag.getLong("DeckShip");
		hookedMassT = tag.getFloat("HookedMassT");
		preReason = tag.getString("PreReason");
		preFeasible = tag.getFloat("PreFeasible");
		lastRelease = tag.getFloat("LastRelease");
		lastPeakG = tag.getFloat("LastPeakG");
		lastP2m = tag.getFloat("LastP2m");
		lastEnergyMJ = tag.getFloat("LastEnergyMJ");
		ticksSinceSync = 0;
	}

	// ---- 客户端（渲染 / 控制台界面 / 护目镜） ----

	public Direction facing() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof EmalsTrackBlock ? st.getValue(EmalsTrackBlock.FACING) : Direction.NORTH;
	}

	public int trackLength() { return trackLen; }

	public long deckShip() { return deckShip; }

	public CatapultPhase phase() { return CatapultPhase.values()[phaseOrd]; }

	public boolean validTrack() { return trackLen >= CatapultTuning.MIN_TRACK && trackLen <= CatapultTuning.MAX_TRACK; }

	public float hookedMassT() { return hookedMassT; }

	public String preflightReason() { return preReason; }

	public float preflightFeasible() { return preFeasible; }

	public float lastRelease() { return lastRelease; }

	public float lastPeakG() { return lastPeakG; }

	public float lastPeakToMean() { return lastP2m; }

	public float lastEnergyMJ() { return lastEnergyMJ; }

	/** 渲染用：梭车（挂点）离起点 m（按同步值外推：行程中按 v + a·t，回位按回位速度）。 */
	public double renderShuttleS(float partial) {
		double t = (ticksSinceSync + partial) * TICK;
		double s = shuttleS;
		CatapultPhase ph = phase();
		if (ph == CatapultPhase.STROKE) {
			s += shuttleV * t + 0.5 * accel * t * t;
		} else if (ph == CatapultPhase.RETRACT && shuttleV <= 0) {
			s -= CatapultTuning.RETRACT_SPEED * t;  // 制动段刹停只要几厘米，画面上直接从停点回位
		} else if (ph == CatapultPhase.READY) {
			s = 0;
		}
		return CatapultTuning.clamp(s, 0.0, Math.max(0, trackLen - 1.0 - CatapultTuning.SHUTTLE_REACH));
	}

	@Override
	protected AABB createRenderBoundingBox() {
		AABB box = new AABB(worldPosition).inflate(1);
		if (trackLen <= 1) return box;
		return box.minmax(new AABB(worldPosition.relative(facing(), trackLen - 1)).inflate(1));
	}

	/** 护目镜 / 控制台共用的状态行。 */
	public void appendStatus(List<Component> out) {
		if (!validTrack()) {
			out.add(Component.translatable("radaraddon.emals.goggle.bad_track", trackLen, CatapultTuning.MIN_TRACK, CatapultTuning.MAX_TRACK));
		} else {
			out.add(Component.translatable("radaraddon.emals.goggle.track", trackLen, fmt(trackLen - CatapultTuning.BRAKE_ZONE)));
		}
		out.add(Component.translatable("radaraddon.emals.goggle.phase",
				Component.translatable("radaraddon.emals.phase." + phase().name().toLowerCase(Locale.ROOT))));
		out.add(Component.translatable("radaraddon.emals.goggle.speed", fmt(endSpeed())));
		if (phase() == CatapultPhase.HOOKED && hookedMassT > 0 && !preReason.isEmpty()) {
			out.add(Component.translatable("OK".equals(preReason) ? "radaraddon.emals.goggle.pre_ok" : "radaraddon.emals.goggle.pre_bad",
					fmt(hookedMassT), Component.translatable("radaraddon.emals.reason." + preReason.toLowerCase(Locale.ROOT)),
					fmt(preFeasible)));
		}
		if (Float.isFinite(lastRelease) || lastEnergyMJ > 0) {
			out.add(Component.translatable("radaraddon.emals.goggle.last",
					Float.isFinite(lastRelease) ? fmt(lastRelease) : "-", fmt(lastPeakG), fmt(lastP2m), fmt(lastEnergyMJ)));
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.emals.goggle.title")));
		List<Component> lines = new ArrayList<>();
		appendStatus(lines);
		lines.add(Component.translatable("radaraddon.emals.goggle.help"));
		for (Component c : lines) tooltip.add(Component.literal("    ").append(c));
		return true;
	}

	static String fmt(double v) {
		if (!Double.isFinite(v)) return "-";
		return String.format(Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : Math.abs(v) >= 10 ? "%.1f" : "%.2f", v);
	}

	// ---- 生命周期 ----

	@Override
	public void invalidate() {
		CatapultLink l = link;
		if (l != null && level != null && !level.isClientSide) {
			l.abort();
			if (hookedAircraft != 0) CatapultLinks.detach(hookedAircraft, l);
			hookedAircraft = 0;
		}
		super.invalidate();
	}
}
