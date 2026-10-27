package com.yourname.radaraddon.vehicle.catapult;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.LandingGearPose;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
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
	/** 挂着的前起落架方块（飞机船坞坐标 BlockPos.asLong，0 = 没挂）：客户端梭车画面锁到它的弹射杆挂头。 */
	private long hookedNose;
	private float hookedMassT;
	private String preReason = "";
	private float preFeasible = Float.NaN;
	private float lastRelease = Float.NaN, lastPeakG, lastP2m, lastEnergyMJ;
	// ---- 客户端外推 / 梭车画面（只在渲染线程用） ----
	private int ticksSinceSync;
	private double shownS, shownV;
	private long shownNanos;
	private boolean lockLive;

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
		} else if (phase == CatapultPhase.HOOKED
				&& l.notePresence(CatapultHookIndex.present(deckKey, l.aircraftId(), l.noseKey(), gt), TICK)) {
			// 前起落架收了 / 拆了 / 飞机滑走了：连续 1 s 没登记才脱（R4：甲板采样闪断、一颠不算）
			notifyNear(Component.translatable("radaraddon.emals.unhooked"));
		}
		if (l.consumeFireRequest()) fire(l);
		if (l.engaged()) VsPhysics.wakeById(l.aircraftId());
		if (l.phase() == CatapultPhase.HOOKED && gt % 5 == 0) previewPreflight(l);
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
		if (!l.tryHook(c.aircraftId(), c.noseKey(), zoneAir.get(pick), deck, c.hookShip(), c.forwardShip(), now)) return;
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
		} else if ("ALIGN".equals(p.reason())) {
			// R2：弹射杆挂头还没对正 / 还在落座：报出偏多少（导向会继续拉，坐稳后再发令）
			notifyNear(Component.translatable("radaraddon.emals.refused.align", fmt(Math.abs(l.lateral()) * 100.0), fmt(Math.abs(l.yawDeg())),
					fmt(CatapultTuning.ALIGN_LATERAL * 100.0), fmt(CatapultTuning.ALIGN_YAW_DEG)));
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
		String reason = p.ok() && !l.seatReady() ? "ALIGN" : p.reason();
		if (!reason.equals(preReason)) lastPhaseSent = -1;  // 对正 → 可弹射：马上同步给护目镜 / 控制台
		preReason = reason;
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
			if ("RELEASE".equals(ev) || "FLYOFF".equals(ev)) {
				CatapultStatus s = l.status();
				notifyNear(Component.translatable("RELEASE".equals(ev) ? "radaraddon.emals.release" : "radaraddon.emals.flyoff", fmt(s.releaseSpeed()),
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
		long nose = l != null && l.engaged() ? l.noseKey() : 0L;
		if (!moving && ph == lastPhaseSent && nose == hookedNose && ++heartbeat < HEARTBEAT_TICKS) return;
		hookedNose = nose;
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
		tag.putLong("HookedNose", hookedNose);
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
		hookedNose = tag.getLong("HookedNose");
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

	/**
	 * 渲染用（R2）：梭车（挂点）离起点 m。挂上后（含张紧、行程）锁到被挂前起落架<b>画面上</b>的弹射杆挂头（{@link #lockedS}），
	 * 跟飞机用同一套 VS 渲染变换，所以服务端 / 客户端插值差多少都不会让梭车跑到挂头前面或后面；刚挂上时梭车以
	 * {@link #ADVANCE_SPEED} 迎上去。锁结束（脱钩）后从最后的位置和速度刹停、再以回位速度退回起点——飞机继续向前，
	 * 挂头自己脱出推块。读不到飞机画面时退回同步值外推。
	 */
	public double renderShuttleS(float partial) {
		long now = System.nanoTime();
		double dt = shownNanos == 0L ? 0.0 : Math.min(0.25, (now - shownNanos) * 1e-9);
		shownNanos = now;
		CatapultPhase ph = phase();
		boolean engaged = ph == CatapultPhase.HOOKED || ph == CatapultPhase.TENSION || ph == CatapultPhase.STROKE;
		double locked = engaged ? lockedS(partial) : Double.NaN;
		if (Double.isFinite(locked)) {
			if (!lockLive && ph == CatapultPhase.HOOKED && Math.abs(locked - shownS) > ADVANCE_SPEED * Math.max(dt, 1e-3)) {
				shownS += Math.copySign(ADVANCE_SPEED * dt, locked - shownS);  // 梭车迎向弹射杆
				shownV = 0;
			} else {
				if (dt > 1e-4) shownV = (locked - shownS) / dt;
				shownS = locked;
				lockLive = true;
			}
		} else if (!engaged && (lockLive || shownV > 0 || shownS > 0)) {
			lockLive = false;
			if (shownV > 0) {
				shownV = Math.max(0.0, shownV - CatapultTuning.SHUTTLE_BRAKE_DECEL * dt);
				shownS += shownV * dt;
			} else {
				shownS = Math.max(0.0, shownS - CatapultTuning.RETRACT_SPEED * dt);
			}
		} else {
			lockLive = false;
			shownS = syncedShuttleS(partial);
			shownV = ph == CatapultPhase.STROKE ? shuttleV : 0.0;
		}
		return CatapultTuning.clamp(shownS, -CatapultTuning.HOOK_BEHIND, Math.max(0, trackLen - 1.0 - CatapultTuning.SHUTTLE_REACH));
	}

	/** 刚挂上时梭车迎向弹射杆的速度 m/s（只影响画面）。 */
	private static final double ADVANCE_SPEED = 2.0;

	/**
	 * 被挂前起落架画面上的弹射杆挂头离起点多远，再减去静载挂头前伸 = 梭车该放的"挂点"行程 m（渲染器再加 {@link CatapultTuning#SHUTTLE_REACH}）。
	 * 轮轴 = 前起落架挂点下移（行程 + 加长 − 画面压缩）；挂头前伸按机体相对甲板俯仰（{@link LandingGearPose#launchBarTipAhead}），
	 * 方向按<b>弹射杆</b>在甲板面内的投影（杆装在转向叉上：机头方向再转画面转角；R4 挂上后前轮随动，杆顺着轨道）。
	 * 读不到（飞机没加载 / 不是前起落架）返回 NaN。
	 */
	private double lockedS(float partial) {
		if (hookedNose == 0L || level == null) return Double.NaN;
		BlockPos np = BlockPos.of(hookedNose);
		if (!(level.getBlockEntity(np) instanceof WheelBlockEntityBase w) || !w.kind().hasLaunchBar()) return Double.NaN;
		Object air = VsPhysics.shipAt(level, np);
		if (air == null) return Double.NaN;
		Direction nf = w.getBlockState().getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
		WheelKind k = w.kind();
		Vec3 fwdShip = new Vec3(nf.getStepX(), 0, nf.getStepZ());
		Vec3 axle = new Vec3(np.getX() + 0.5, np.getY() + k.anchorY, np.getZ() + 0.5).add(fwdShip.scale(k.anchorFwd))
				.subtract(0, k.travel + w.renderExtension(partial) - w.renderCompression(partial) + k.launchBarHubDrop(), 0);  // 挂点（大轮前起落架虚拟到标准轮轴高）
		double st = w.renderSteer(partial);
		Vec3 barShip = fwdShip.scale(Math.cos(st)).add(new Vec3(-fwdShip.z, 0, fwdShip.x).scale(Math.sin(st)));  // 右正（同 WheelVehicleSolver）
		Vec3 axW = VsPhysics.pointToWorld(air, axle, true), fwW = VsPhysics.directionToWorld(air, fwdShip, true);
		Vec3 barW = VsPhysics.directionToWorld(air, barShip, true);
		if (axW == null || fwW == null || barW == null) return Double.NaN;
		Object deck = VsPhysics.shipAt(level, worldPosition);
		Vec3 axL = deck == null ? axW : VsPhysics.pointToLocal(deck, axW, true);
		Vec3 fwL = deck == null ? fwW : VsPhysics.directionToLocal(deck, fwW, true);
		Vec3 barL = deck == null ? barW : VsPhysics.directionToLocal(deck, barW, true);
		if (axL == null || fwL == null || barL == null || fwL.lengthSqr() < 1e-9) return Double.NaN;
		fwL = fwL.normalize();
		Direction f = facing();
		Vec3 dir = new Vec3(f.getStepX(), 0, f.getStepZ());
		Vec3 start = new Vec3(worldPosition.getX() + 0.5 - f.getStepX() * 0.5, worldPosition.getY() + 1.0,
				worldPosition.getZ() + 0.5 - f.getStepZ() * 0.5);
		Vec3 flat = new Vec3(barL.x, 0, barL.z);
		double pitchDown = -Math.asin(Math.max(-0.5, Math.min(0.5, fwL.y)));
		double flatAlong = flat.lengthSqr() < 1e-9 ? 1.0 : flat.normalize().dot(dir);
		double tip = axL.subtract(start).dot(dir) + LandingGearPose.launchBarTipAhead(k, pitchDown) * flatAlong;
		return tip - CatapultTuning.LAUNCH_BAR_TIP_AHEAD;
	}

	/** 同步值外推（读不到飞机画面时）：行程中按 v + a·t，回位按回位速度。 */
	private double syncedShuttleS(float partial) {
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
		return s;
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
		if (phase() == CatapultPhase.HOOKED && hookedMassT > 0 && "ALIGN".equals(preReason)) {
			out.add(Component.translatable("radaraddon.emals.goggle.pre_align", fmt(hookedMassT)));
		} else if (phase() == CatapultPhase.HOOKED && hookedMassT > 0 && !preReason.isEmpty()) {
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
