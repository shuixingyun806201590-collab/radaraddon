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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
 * 弹射控制台方块实体（EM-1 P2，新 ID {@code radaraddon:emals_controller}）。顶层类，主线程。
 * <p>
 * 每 tick：认轨道（{@link EmalsTrackGeom}，1 s 一次或甲板变了）→ 推进梭车 / 看门狗（{@link CatapultLink#stepMain}）→
 * 取物理线程事件提示玩家 → READY 时在本甲板的候选前起落架里挂钩（{@link CatapultHookIndex}）→ HOOKED 时响应发令
 * （红石上升沿 / HUD 弹射键）做预检、挂钩飞机保持唤醒 → 弹射结束按实际用能扣储能飞轮。
 * 力只在物理线程算（飞机的车轮 inducer，见 {@link CatapultLinks}）。
 * 新 NBT 键：{@code EmalsSpeed}（末速档下标）；其余为客户端同步字段。
 */
public class EmalsControllerBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
	private static final double TICK = 0.05;
	/** 挂钩后物理线程这么久没推进 → 脱钩 / 中止。 */
	private static final double STALE_SECONDS = 0.5;
	private static final double NOTIFY_RADIUS = 48.0;
	private static final int DEFAULT_SPEED = 2;
	private static final int HEARTBEAT_TICKS = 40;

	private int speedIdx = DEFAULT_SPEED;
	// ---- 服务端运行态（不存盘：重进世界梭车回到起点、没挂钩） ----
	@Nullable
	private EmalsTrackGeom geom;
	@Nullable
	private CatapultLink link;
	private long deckId = -1;
	private boolean fireRequest;
	private long hookedAircraft;
	private boolean inShot;
	/** 正在挂钩区里停稳计时的飞机（0 = 没有）与开始时刻。 */
	private long dwellAircraft;
	private long dwellSince;
	private int heartbeat;
	private int lastPhaseSent = -1;
	// ---- 同步给客户端（渲染 / 护目镜） ----
	private int phaseOrd;
	private float shuttleS, shuttleV, accel;
	@Nullable
	private BlockPos trackStart;
	private Direction trackFacing = Direction.NORTH;
	private int trackLen;
	private float storedMJ;
	private int stores;
	private float hookedMassT;
	private String preReason = "";
	private float preFeasible = Float.NaN;
	private float lastRelease = Float.NaN, lastPeakG, lastP2m, lastEnergyMJ;
	// ---- 客户端外推 ----
	private int ticksSinceSync;

	public EmalsControllerBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.EMALS_CONTROLLER_BE.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

	public double endSpeed() { return CatapultTuning.END_SPEEDS[speedIdx]; }

	/** 红石上升沿（主线程）：下一 tick 处理。 */
	public void requestFire() { fireRequest = true; }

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
		if (ship != null) VsPhysics.deckController(ship);  // 轨道所在船发布甲板快照、接收弹射反力
		if (geom == null || gt % 20 == 0 || shipId != deckId) rescan(shipId);
		CatapultLink l = link;
		if (l == null) {
			consumeFireRequest(null);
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
		long deckKey = shipId > 0 ? shipId : CatapultHookIndex.worldKey(level);
		if (phase == CatapultPhase.READY) {
			tryHook(l, deckKey, shipId, gt, now);
		} else if (phase == CatapultPhase.HOOKED && !CatapultHookIndex.present(deckKey, l.aircraftId(), l.noseKey(), gt)) {
			l.unhook();  // 前起落架收了 / 拆了 / 飞机滑走了
			notifyNear(Component.translatable("radaraddon.emals.unhooked"));
		}
		consumeFireRequest(l);
		if (l.engaged()) VsPhysics.wakeById(l.aircraftId());
		if (l.phase() == CatapultPhase.HOOKED && gt % 10 == 0) previewPreflight(l);
		sync(gt);
	}

	// ---- 轨道 ----

	private void rescan(long shipId) {
		EmalsTrackGeom g = EmalsTrackGeom.scan(level, worldPosition);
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
		geom = g;
		deckId = shipId;
		link = g != null && g.valid()
				? new CatapultLink(new CatapultShot(g.startLocal(), g.dirLocal(), WheelVec.UP, g.stroke()), shipId) : null;
		trackStart = g == null ? null : g.start();
		trackFacing = g == null ? Direction.NORTH : g.facing();
		trackLen = g == null ? 0 : g.length();
		lastPhaseSent = -1;
	}

	// ---- 挂钩 / 发令 ----

	private void tryHook(CatapultLink l, long deckKey, long shipId, long gt, long now) {
		List<CatapultHookCandidate> cands = CatapultHookIndex.on(deckKey, gt);
		if (cands.isEmpty()) {
			dwellAircraft = 0;
			return;
		}
		WheelBodyState deck = shipId > 0 ? DeckRegistry.snapshot(shipId, now) : CatapultLink.WORLD_DECK;
		if (deck == null) return;  // 甲板船还没发布快照（刚挂上 inducer）：下一 tick 再试
		boolean dwelling = false;
		for (CatapultHookCandidate c : cands) {
			WheelBodyState air = c.inducer().lastState();
			if (air == null || c.aircraftId() == shipId || CatapultLinks.get(c.aircraftId()) != null) continue;
			if (!l.inHookZone(air, deck, c.hookShip())) continue;
			// 停稳 HOOK_DWELL_SECONDS 才挂：慢慢滑过起点的飞机不会被牵制杆拽住
			if (dwellAircraft != c.aircraftId()) {
				dwellAircraft = c.aircraftId();
				dwellSince = gt;
			}
			dwelling = true;
			if ((gt - dwellSince) * TICK < CatapultTuning.HOOK_DWELL_SECONDS) return;
			if (!l.tryHook(c.aircraftId(), c.noseKey(), air, deck, c.hookShip(), now)) continue;
			if (!CatapultLinks.attach(c.aircraftId(), l)) {
				l.unhook();
				continue;
			}
			hookedAircraft = c.aircraftId();
			dwellAircraft = 0;
			previewPreflight(l);
			notifyNear(Component.translatable("radaraddon.emals.hooked", fmt(l.status().mass() / 1000.0), fmt(endSpeed())));
			return;
		}
		if (!dwelling) dwellAircraft = 0;
	}

	private void consumeFireRequest(@Nullable CatapultLink l) {
		boolean want = fireRequest | (l != null && l.consumeFireRequest());
		fireRequest = false;
		if (!want) return;
		if (l == null) {
			notifyNear(Component.translatable(geom == null ? "radaraddon.emals.no_track" : "radaraddon.emals.bad_track",
					CatapultTuning.MIN_TRACK, CatapultTuning.MAX_TRACK));
			return;
		}
		CatapultPhase phase = l.phase();
		if (phase != CatapultPhase.HOOKED) {
			notifyNear(Component.translatable(phase == CatapultPhase.READY ? "radaraddon.emals.not_hooked" : "radaraddon.emals.busy"));
			return;
		}
		List<EmalsStorageBlockEntity> st = storages();
		double energy = 0;
		for (EmalsStorageBlockEntity s : st) energy += s.energy();
		CatapultPreflight p = l.fire(endSpeed(), energy);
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

	/** HOOKED 时按当前末速档 / 储能预演预检，给护目镜看（不发令）。 */
	private void previewPreflight(CatapultLink l) {
		CatapultStatus s = l.status();
		double energy = 0;
		for (EmalsStorageBlockEntity st : storages()) energy += st.energy();
		CatapultPreflight p = CatapultPreflight.check(s.mass(), 0.0, endSpeed(), l.stroke(), energy);
		hookedMassT = (float) (s.mass() / 1000.0);
		preReason = p.reason();
		preFeasible = (float) p.feasibleSpeed();
	}

	/** 弹射结束（脱钩 / 中止）：按实际用能依次扣储能飞轮，记下本次数据。 */
	private void finishShot(CatapultLink l) {
		inShot = false;
		CatapultStatus s = l.status();
		double need = s.energyJ();
		for (EmalsStorageBlockEntity st : storages()) {
			if (need <= 0) break;
			need -= st.drain(need);
		}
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

	// ---- 玩家 ----

	public void cycleSpeed(Player player) {
		speedIdx = (speedIdx + 1) % CatapultTuning.END_SPEEDS.length;
		setChanged();
		if (link != null && link.phase() == CatapultPhase.HOOKED) previewPreflight(link);
		lastPhaseSent = -1;
		player.displayClientMessage(Component.translatable("radaraddon.emals.speed_set", fmt(endSpeed())), true);
	}

	public void cancel(Player player) {
		CatapultLink l = link;
		if (l != null && l.phase() == CatapultPhase.HOOKED) {
			l.unhook();
			player.displayClientMessage(Component.translatable("radaraddon.emals.unhooked"), true);
		} else {
			player.displayClientMessage(Component.translatable("radaraddon.emals.not_hooked"), true);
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

	/** 贴着控制台的储能飞轮，以及贴着它们的飞轮（广度优先，最多 {@link CatapultTuning#MAX_STORES} 台）。 */
	private List<EmalsStorageBlockEntity> storages() {
		List<EmalsStorageBlockEntity> out = new ArrayList<>();
		if (level == null) return out;
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		queue.add(worldPosition);
		seen.add(worldPosition);
		while (!queue.isEmpty() && out.size() < CatapultTuning.MAX_STORES) {
			BlockPos p = queue.poll();
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (!seen.add(n)) continue;
				if (level.getBlockEntity(n) instanceof EmalsStorageBlockEntity s && !s.isRemoved()) {
					out.add(s);
					queue.add(n);
					if (out.size() >= CatapultTuning.MAX_STORES) break;
				}
			}
		}
		return out;
	}

	// ---- 同步 ----

	private void sync(long gt) {
		CatapultLink l = link;
		CatapultStatus s = l == null ? null : l.status();
		int ph = s == null ? CatapultPhase.READY.ordinal() : s.phase().ordinal();
		// 张紧 / 行程每 tick 同步（≤ 3 s）；回位是匀速，客户端外推，半秒校一次
		boolean moving = s != null && (s.phase() == CatapultPhase.TENSION || s.phase() == CatapultPhase.STROKE
				|| (s.phase() == CatapultPhase.RETRACT && gt % 10 == 0));
		if (gt % 10 == 0) {
			List<EmalsStorageBlockEntity> st = storages();
			double e = 0;
			for (EmalsStorageBlockEntity x : st) e += x.energy();
			float mj = (float) (e / 1e6);
			if (Math.abs(mj - storedMJ) > 0.5f || st.size() != stores) lastPhaseSent = -1;
			storedMJ = mj;
			stores = st.size();
		}
		if (!moving && ph == lastPhaseSent && ++heartbeat < HEARTBEAT_TICKS) return;
		heartbeat = 0;
		lastPhaseSent = ph;
		phaseOrd = ph;
		shuttleS = s == null ? 0f : (float) s.shuttleS();
		shuttleV = s == null ? 0f : (float) s.shuttleV();
		accel = s == null ? 0f : (float) s.accel();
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
		if (trackStart != null) {
			tag.putLong("TrackStart", trackStart.asLong());
			tag.putInt("TrackFacing", trackFacing.get3DDataValue());
			tag.putInt("TrackLen", trackLen);
		}
		tag.putFloat("StoredMJ", storedMJ);
		tag.putInt("Stores", stores);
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
		speedIdx = tag.contains("EmalsSpeed") ? Math.max(0, Math.min(CatapultTuning.END_SPEEDS.length - 1, tag.getInt("EmalsSpeed")))
				: DEFAULT_SPEED;
		if (!clientPacket) return;
		phaseOrd = Math.max(0, Math.min(CatapultPhase.values().length - 1, tag.getInt("Phase")));
		shuttleS = tag.getFloat("ShuttleS");
		shuttleV = tag.getFloat("ShuttleV");
		accel = tag.getFloat("Accel");
		BlockPos oldStart = trackStart;
		int oldLen = trackLen;
		Direction oldFacing = trackFacing;
		if (tag.contains("TrackStart")) {
			trackStart = BlockPos.of(tag.getLong("TrackStart"));
			trackFacing = Direction.from3DDataValue(tag.getInt("TrackFacing"));
			trackLen = tag.getInt("TrackLen");
		} else {
			trackStart = null;
			trackLen = 0;
		}
		if (!java.util.Objects.equals(oldStart, trackStart) || oldLen != trackLen || oldFacing != trackFacing) invalidateRenderBoundingBox();
		storedMJ = tag.getFloat("StoredMJ");
		stores = tag.getInt("Stores");
		hookedMassT = tag.getFloat("HookedMassT");
		preReason = tag.getString("PreReason");
		preFeasible = tag.getFloat("PreFeasible");
		lastRelease = tag.getFloat("LastRelease");
		lastPeakG = tag.getFloat("LastPeakG");
		lastP2m = tag.getFloat("LastP2m");
		lastEnergyMJ = tag.getFloat("LastEnergyMJ");
		ticksSinceSync = 0;
	}

	// ---- 客户端渲染 ----

	@Nullable
	public BlockPos trackStart() { return trackStart; }

	public Direction trackFacing() { return trackFacing; }

	public int trackLength() { return trackLen; }

	public CatapultPhase phase() { return CatapultPhase.values()[phaseOrd]; }

	/** 渲染用：梭车离起点 m（按同步值外推：行程中按 v + a·t，回位按回位速度）。 */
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
		if (trackStart == null || trackLen <= 0) return box;
		BlockPos end = trackStart.relative(trackFacing, trackLen - 1);
		return box.minmax(new AABB(trackStart).minmax(new AABB(end)).inflate(1));
	}

	// ---- 护目镜 ----

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.emals.goggle.title")));
		if (trackStart == null) {
			tooltip.add(line(Component.translatable("radaraddon.emals.goggle.no_track")));
		} else if (trackLen < CatapultTuning.MIN_TRACK || trackLen > CatapultTuning.MAX_TRACK) {
			tooltip.add(line(Component.translatable("radaraddon.emals.goggle.bad_track", trackLen,
					CatapultTuning.MIN_TRACK, CatapultTuning.MAX_TRACK)));
		} else {
			tooltip.add(line(Component.translatable("radaraddon.emals.goggle.track", trackLen,
					fmt(trackLen - CatapultTuning.BRAKE_ZONE))));
		}
		tooltip.add(line(Component.translatable("radaraddon.emals.goggle.phase",
				Component.translatable("radaraddon.emals.phase." + phase().name().toLowerCase(Locale.ROOT)))));
		tooltip.add(line(Component.translatable("radaraddon.emals.goggle.speed", fmt(endSpeed()))));
		tooltip.add(line(Component.translatable("radaraddon.emals.goggle.stores", fmt(storedMJ), stores,
				fmt(stores * CatapultTuning.STORE_J / 1e6))));
		if (phase() == CatapultPhase.HOOKED && hookedMassT > 0) {
			tooltip.add(line(Component.translatable("OK".equals(preReason) ? "radaraddon.emals.goggle.pre_ok" : "radaraddon.emals.goggle.pre_bad",
					fmt(hookedMassT), Component.translatable("radaraddon.emals.reason." + preReason.toLowerCase(Locale.ROOT)),
					fmt(preFeasible))));
		}
		if (Float.isFinite(lastRelease) || lastEnergyMJ > 0) {
			tooltip.add(line(Component.translatable("radaraddon.emals.goggle.last",
					Float.isFinite(lastRelease) ? fmt(lastRelease) : "-", fmt(lastPeakG), fmt(lastP2m), fmt(lastEnergyMJ))));
		}
		tooltip.add(line(Component.translatable("radaraddon.emals.goggle.help")));
		return true;
	}

	private static Component line(Component c) {
		return Component.literal("    ").append(c);
	}

	private static String fmt(double v) {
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
