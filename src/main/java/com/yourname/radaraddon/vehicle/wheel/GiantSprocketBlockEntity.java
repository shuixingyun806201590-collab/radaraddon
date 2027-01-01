package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * GT-1 巨型主动轮（轴线两头各一个；c 0 那个是主块）：
 * <ul>
 *   <li>Create：两头各接一面轴，互相传动比 1；整条履带的应力 = 各负重轮报的应力之和（只记在主块）；</li>
 *   <li>主块每秒看一次有没有部件放下 / 拆掉（{@link GiantParts#EPOCH}，另外每 10 s 兜底重扫），重新识别整条履带（{@link GiantScan}），
 *       变了就同步客户端、把负重轮 / 诱导轮 / 悬挂挂上 / 摘下（负重轮的驱动转速取主块）；</li>
 *   <li>GT-1 R1 损伤（{@link GiantDamage}，同 TR-4 / 5 / 6 H 的规则）：挨打（{@link #applyHit}，经 {@link GiantArmor}）、按负重轮滚动积分板相位、
 *       断带后走够 {@link GiantDamage#THROW_AFTER} m 甩到地上（{@link GiantThrownTrackEntity}）、把损伤标志推给负重轮（物理）、扳手修理
 *       （{@link #repairTick}，时间同普通履带：{@link TrackBlockEntity#REPAIR_SECONDS} / 甩掉找不到 {@link TrackBlockEntity#SPLICE_SECONDS}，
 *       每只打坏的轮子再加 {@link TrackBlockEntity#REPAIR_SECONDS}）；</li>
 *   <li>客户端：成形后由主块画整条（部件 + 履带板，{@code client.GiantTrackRenderer}），行驶距离 / 板相位按负重轮的滚动速度积分。</li>
 * </ul>
 */
public class GiantSprocketBlockEntity extends KineticBlockEntity {
	private static final int SCAN_TICKS = 20, FORCE_SCANS = 10, STRESS_TICKS = 20, PHASE_SYNC_TICKS = 100;
	private static final long REPAIR_KEEP_TICKS = 600;
	/** 同一 tick 里离上一发这么近（侧视 px）= 同一发横穿 4 格宽，不再算。 */
	private static final double SAME_SHOT_PX = 12.0;
	/** 修理进度条文字：修理 / 接回 / 现场拼接 / 现场配轮。 */
	public static final int REPAIR_HUD = 0, REPAIR_RELAY = 1, REPAIR_SPLICE = 2, REPAIR_WHEEL_NEW = 3;

	@Nullable
	private GiantLayout layout;
	private int reason = GiantScan.NO_IDLER;
	private long seenEpoch = -1;
	private long reportedShip;
	private boolean disabledRow;
	private int scanCd, idleScans, stressCd;
	private float stress;
	private final List<BlockPos> assigned = new ArrayList<>();
	/** 客户端：履带行驶距离 px（上一 tick / 本 tick，画面插值）。 */
	private double beltPx, lastBeltPx;
	private int indexed;

	// ---- GT-1 R1 损伤 ----
	private final GiantDamage damage = new GiantDamage();
	@Nullable
	private TrackLoop restLoop;
	@Nullable
	private GiantLayout restFor;
	@Nullable
	private UUID thrownId;
	private double repairDone, repairNeed;
	private int repairKind;
	private long repairLast = Long.MIN_VALUE;
	private int repairStep, phaseSyncCd;
	private long hitTick = Long.MIN_VALUE;
	private final double[] hitAt = new double[8];
	private int hitN;
	/** 客户端：画面板相位（块，不取模）/ 上一 tick / 同步来还没跟上的差。 */
	private double visPhase, lastVisPhase, phaseErr;
	private boolean phaseInit;
	/** GT-1 R6 客户端：上次同步来的总耐久（板 + 轮；断了 / 甩掉再扣一份）；掉了 = 中弹，坐车的人镜头抖一下（同普通履带）。 */
	private double seenHp = -1;

	public GiantSprocketBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public boolean isMaster() {
		BlockState s = getBlockState();
		return s.hasProperty(GiantParts.PART) && GiantKind.SPROCKET.c(s.getValue(GiantParts.PART)) == 0;
	}

	/** 轴线另一头那格。 */
	public BlockPos otherEnd() {
		BlockState s = getBlockState();
		Direction l = GiantParts.lateral(s.getValue(GiantParts.FACING));
		int c = GiantKind.SPROCKET.c(s.getValue(GiantParts.PART));
		return worldPosition.relative(l, c == 0 ? GiantKind.WIDTH - 1 : -(GiantKind.WIDTH - 1));
	}

	@Nullable
	public GiantLayout layout() {
		return layout;
	}

	public int reason() {
		return reason;
	}

	public double beltPx(float partial) {
		return lastBeltPx + (beltPx - lastBeltPx) * partial;
	}

	/** GT-1 R1 整条的损伤（客户端是同步来的那份，画面只读）。 */
	public GiantDamage damage() {
		return damage;
	}

	/** 客户端画面板相位（块，插值）。 */
	public double visPhase(float partial) {
		return lastVisPhase + (visPhase - lastVisPhase) * partial;
	}

	/** 静载环带（各负重轮静载、都绕；块数 / 板相位 / 命中按它）。没成形 / 不够两只轮 = null。 */
	@Nullable
	public TrackLoop restLoop() {
		GiantLayout l = layout;
		if (l == null) return null;
		if (restFor != l) {
			double[][] c = l.circles(null);
			restLoop = c[0].length >= 2 ? TrackLoop.ofCircles(c[0], c[1], c[2]) : null;
			restFor = l;
		}
		return restLoop;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (!isMaster()) {
			if (reportedShip != 0 || indexed != 0) releaseRow();
			return;
		}
		if (level.isClientSide) {
			clientTick();
			return;
		}
		if (--scanCd <= 0) {
			scanCd = SCAN_TICKS;
			long ep = GiantParts.EPOCH.get();
			if (ep != seenEpoch || ++idleScans >= FORCE_SCANS) {
				seenEpoch = ep;
				idleScans = 0;
				rescan();
			}
		}
		if (--stressCd <= 0) {
			stressCd = STRESS_TICKS;
			refreshStress();
		}
		if (layout != null) {
			damageTick();
			if (disabledRow && level.getGameTime() % 20 == 0) reportDrive();
		}
	}

	private void rescan() {
		GiantScanResult r = GiantScan.scan(level, worldPosition, getBlockState());
		boolean changed = !Objects.equals(r.layout, layout) || r.reason != reason;
		layout = r.layout;
		reason = r.reason;
		TrackLoop rest = restLoop();
		if (rest != null) damage.fit(layout, rest.length);
		assignParts();
		if (changed) {
			sendData();
			setChanged();
		}
	}

	/** 把这条履带的负重轮挂到本主块（前向 = 朝诱导轮）、诱导轮 / 悬挂记下本主块，不再属于本条的摘下；再推一遍损伤标志。 */
	private void assignParts() {
		List<BlockPos> now = new ArrayList<>();
		if (layout != null) {
			for (int i = 0; i < layout.size(); i++) {
				if (layout.kinds[i] == GiantKind.SPROCKET) continue;
				BlockPos r = layout.roots[i];
				now.add(r);
				if (!level.isLoaded(r)) continue;
				BlockEntity be = level.getBlockEntity(r);
				if (be instanceof GiantRoadBlockEntity rb) rb.assign(worldPosition, layout.dir.getOpposite());
				else if (be instanceof GiantPartBlockEntity pb) pb.assign(worldPosition);
			}
		}
		for (BlockPos r : assigned) {
			if (now.contains(r) || !level.isLoaded(r)) continue;
			BlockEntity be = level.getBlockEntity(r);
			if (be instanceof GiantRoadBlockEntity rb && worldPosition.equals(rb.sprocketPos())) rb.assign(null, null);
			else if (be instanceof GiantPartBlockEntity pb && worldPosition.equals(pb.master())) pb.assign(null);
		}
		assigned.clear();
		assigned.addAll(now);
		pushFlags();
	}

	/** GT-1 R1 各负重轮的物理损伤标志（{@link GiantDamage#roadFlags}）。 */
	private void pushFlags() {
		GiantLayout l = layout;
		disabledRow = l != null && damage.disabled(l);
		reportDrive();
		if (l == null || level == null) return;
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] != GiantKind.ROAD || !level.isLoaded(l.roots[i])) continue;
			if (level.getBlockEntity(l.roots[i]) instanceof GiantRoadBlockEntity rb && worldPosition.equals(rb.sprocketPos())) {
				rb.setGiantFlags(damage.roadFlags(l, i));
			}
		}
	}

	/** 应力 = 本条各负重轮按分到的质量 × 设定加速度算的应力之和（负重轮自己不接 Create 网络）。 */
	private void refreshStress() {
		float sum = 0f;
		for (BlockPos r : assigned) {
			if (level.isLoaded(r) && level.getBlockEntity(r) instanceof GiantRoadBlockEntity rb) sum += rb.stressNow();
		}
		if (Math.abs(sum - stress) <= 0.05f * Math.max(stress, 1e-3f)) return;
		stress = sum;
		if (hasNetwork()) getOrCreateNetwork().updateStressFor(this, stress);
	}

	@Override
	public float calculateStressApplied() {
		float s = isMaster() ? stress : 0f;
		lastStressApplied = s;
		return s;
	}

	/** 本条负重轮的平均滚动线速度 m/s（前进为正；服务端 = 物理结果，客户端 = 同步来的画面值）。 */
	private double meanRoll() {
		GiantLayout l = layout;
		if (l == null) return 0.0;
		double v = 0;
		int n = 0;
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] != GiantKind.ROAD || !level.isLoaded(l.roots[i])) continue;
			if (level.getBlockEntity(l.roots[i]) instanceof GiantRoadBlockEntity rb) {
				v += rb.rollNow();
				n++;
			}
		}
		return n > 0 ? v / n : 0.0;
	}

	// ---- GT-1 R1 损伤（服务端） ----

	private void damageTick() {
		double v = meanRoll();
		TrackLoop rest = restLoop();
		int st = damage.state();
		if (st == TrackDamage.OK) {
			damage.advance(v / 20.0, rest == null ? 0.0 : rest.length);
			// 受损的板跟着履带转：开着的时候隔一会儿同步一次相位（客户端自己积分，按它对齐）
			if (damage.platesDamaged() && Math.abs(v) > 0.05 && --phaseSyncCd <= 0) {
				phaseSyncCd = PHASE_SYNC_TICKS;
				sendData();
			}
		} else if (st == TrackDamage.BROKEN && damage.roll(v / 20.0)) {
			throwBelt();
			pushFlags();
			setChanged();
			sendData();
		}
	}

	/**
	 * 一发打在本条上：{@code p} = 命中点（船坞坐标），{@code dmg} = {@link TrackDamage#damage}（未除耐打倍数）；{@code beltOnly} = 只算履带板（测试指令）。
	 * 同一 tick 里落在上一发 {@link #SAME_SHOT_PX} px 以内的不再算（同一发横穿 4 格宽，每格都会回调一次）。
	 */
	public void applyHit(Vec3 p, double dmg, boolean heat, boolean small, boolean beltOnly) {
		if (!(level instanceof ServerLevel sl) || layout == null || !(dmg > 0)) return;
		GiantLayout l = layout;
		double[] f = l.toFrame(p);
		double y = f[1], z = f[2];
		long now = level.getGameTime();
		if (now != hitTick) {
			hitTick = now;
			hitN = 0;
		}
		for (int i = 0; i < hitN; i++) if (Math.hypot(hitAt[2 * i] - y, hitAt[2 * i + 1] - z) < SAME_SHOT_PX) return;
		if (hitN < 4) {
			hitAt[2 * hitN] = y;
			hitAt[2 * hitN + 1] = z;
			hitN++;
		}
		TrackLoop rest = restLoop();
		int part = beltOnly ? GiantDamage.BELT : damage.partAt(l, rest, y, z);
		boolean broke = false;
		if (part == GiantDamage.BELT) {
			if (rest != null && damage.state() != TrackDamage.OFF && damage.plateHit(rest, y, z, dmg / GiantDamage.PLATE_TOUGH) >= 0) {
				damage.breakBelt();
				broke = true;
			}
		} else if (damage.wheelHit(part, dmg / GiantDamage.WHEEL_TOUGH)) {
			wheelLost(part, y, z);
			broke = true;
			TrackDamageFx.destroyed(sl, TrackDamageFx.world(level, worldPosition, p));
		}
		TrackDamageFx.hit(sl, TrackDamageFx.world(level, worldPosition, p), broke, heat, small);
		pushFlags();
		setChanged();
		sendData();
	}

	/** 部件 {@code i} 刚被打坏：主动轮 / 诱导轮 = 断口在它的弧上离命中点 (y, z) 最近处、断带（TR-6 H R1，这一排还完好时）；负重轮只是不承重。 */
	private void wheelLost(int i, double y, double z) {
		GiantLayout l = layout;
		TrackLoop rest = restLoop();
		if (l == null || rest == null || !l.kinds[i].wheel() || damage.state() != TrackDamage.OK) return;
		GiantKind k = l.kinds[i];
		double cz = (l.along[i] + k.along / 2.0) * 16.0, cy = (l.y[i] + k.up / 2.0) * 16.0;
		double[] b = TrackDamage.breakOnWheel(cz, cy, k.beltR(), z, y);
		damage.killPlateAt(rest, TrackPlates.nearestArc(rest, b[1], b[0]));
		damage.breakBelt();
	}

	/** 断带后走够了：整条从轮子上掉到地上，沿履带方向平铺在部件下面（每块落到那一处地面），中点对着履带中间。 */
	private void throwBelt() {
		GiantLayout l = layout;
		TrackLoop rest = restLoop();
		int n = damage.plates();
		if (!(level instanceof ServerLevel sl) || l == null || rest == null || n == 0) return;
		double[][] c = l.circles(null);
		int last = c[0].length - 1;
		double bottom = Double.POSITIVE_INFINITY;
		for (int j = 0; j <= last; j++) bottom = Math.min(bottom, c[1][j] - c[2][j] - GiantGeom.T / 2.0);
		double mid = (c[0][0] - c[2][0] + c[0][last] + c[2][last]) / 2.0, z0 = mid - n * GiantGeom.PITCH / 2.0;
		Object ship = VsPhysics.shipAt(level, worldPosition);
		Vec3[] pins = new Vec3[n];
		double[] hp = new double[n];
		for (int k = 0; k < n; k++) {
			Vec3 local = l.fromFrame(0.0, bottom, z0 + k * GiantGeom.PITCH);
			Vec3 w = ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
			if (w == null) w = local;
			pins[k] = new Vec3(w.x, groundBelow(w), w.z);
			hp[k] = damage.plateHp(k);
		}
		Vec3 d = new Vec3(l.dir.getStepX(), 0.0, l.dir.getStepZ());
		Vec3 dw = ship == null ? d : VsPhysics.directionToWorld(ship, d, false);
		if (dw == null || dw.horizontalDistanceSqr() < 1e-6) dw = d;
		GiantThrownTrackEntity e = GiantThrownTrackEntity.create(level, pins, (float) Math.atan2(dw.x, dw.z), hp);
		sl.addFreshEntity(e);
		thrownId = e.getUUID();
		TrackDamageFx.hit(sl, pins[n / 2], true, false, false);
	}

	/** 世界点 w 下面（含上面 1 格）的地面高：往下找 16 格第一块有碰撞的（巨型部件本身不算）；找不到 = 原高。 */
	private double groundBelow(Vec3 w) {
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		int x = (int) Math.floor(w.x), z = (int) Math.floor(w.z), y0 = (int) Math.floor(w.y + 1.0);
		for (int y = y0; y > y0 - 16 && y > level.getMinBuildHeight(); y--) {
			mp.set(x, y, z);
			if (!level.isLoaded(mp)) break;
			BlockState s = level.getBlockState(mp);
			if (GiantArmor.isGiant(s)) continue;
			VoxelShape sh = s.getCollisionShape(level, mp);
			if (!sh.isEmpty()) return y + sh.max(Direction.Axis.Y);
		}
		return w.y;
	}

	/** 有损伤（扳手修理 / 准星提示）。 */
	public boolean damaged() {
		return layout != null && damage.damaged();
	}

	public double repairDone() { return repairDone; }
	public double repairNeed() { return repairNeed; }

	/** 进度条文字的翻译键（{@code client.TrackRepairClient}；同普通履带的键）。 */
	public String repairHudKey() {
		return switch (repairKind) {
			case REPAIR_RELAY -> "radaraddon.track.repair.hud_relay";
			case REPAIR_SPLICE -> "radaraddon.track.repair.hud_splice";
			case REPAIR_WHEEL_NEW -> "radaraddon.track.repair.hud_wheel_new";
			default -> "radaraddon.track.repair.hud";
		};
	}

	/**
	 * 服务端：玩家拿扳手对着本条任一部件格按住（每 4 tick 一次，{@code TrackRepairPacket}；人在不在车上、手里是不是扳手、够不够得着由收包处判）。
	 * 整条一起修：板 / 还在的轮子受伤 / 断带还挂着 = {@link TrackBlockEntity#REPAIR_SECONDS}；甩掉了 = 地上那条在主块 {@link TrackBlockEntity#RELAY_RANGE} m
	 * 内接回去（同样时间，地上那条消失），离得远提示开回去，找不到 = {@link TrackBlockEntity#SPLICE_SECONDS} 现场拼；每只打坏的轮子另加
	 * {@link TrackBlockEntity#REPAIR_SECONDS}（现场配一只）。车在动（&gt; {@link TrackBlockEntity#REPAIR_MAX_SPEED} m/s）不修。返回提示键（null = 正常进行中）。
	 */
	@Nullable
	public String repairTick(ServerPlayer player) {
		GiantLayout l = layout;
		if (!(level instanceof ServerLevel sl) || l == null) return null;
		if (!damage.damaged()) return "radaraddon.track.repair.fine";
		if (Math.abs(meanRoll()) > TrackBlockEntity.REPAIR_MAX_SPEED) return "radaraddon.track.repair.moving";
		Vec3 here = TrackDamageFx.world(level, worldPosition, Vec3.atCenterOf(worldPosition));
		GiantThrownTrackEntity thrown = null;
		boolean relay = damage.state() == TrackDamage.OFF;
		double belt = 0.0;
		int kind = REPAIR_HUD;
		if (relay) {
			thrown = thrownId != null && sl.getEntity(thrownId) instanceof GiantThrownTrackEntity t ? t : null;
			if (thrown != null && thrown.distanceTo(here) > TrackBlockEntity.RELAY_RANGE + GiantKind.WIDTH) return "radaraddon.track.repair.far";
			belt = thrown != null ? TrackBlockEntity.REPAIR_SECONDS : TrackBlockEntity.SPLICE_SECONDS;
			kind = thrown != null ? REPAIR_RELAY : REPAIR_SPLICE;
		} else if (damage.state() == TrackDamage.BROKEN || damage.platesDamaged() || damage.wheelsWorn(l)) {
			belt = TrackBlockEntity.REPAIR_SECONDS;
		}
		int gone = damage.wheelsGone(l);
		if (gone > 0 && !relay) kind = REPAIR_WHEEL_NEW;
		double need = Math.max(TrackBlockEntity.REPAIR_SECONDS, belt + (gone + damage.brokenStruts(l)) * TrackBlockEntity.REPAIR_SECONDS);
		long now = level.getGameTime();
		if (repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_KEEP_TICKS || repairNeed != need) repairDone = 0.0;
		if (repairLast == Long.MIN_VALUE || now - repairLast > 10) TrackDamageFx.repairStart(sl, here);
		double dt = repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_KEEP_TICKS ? 0.2 : Math.min(0.25, (now - repairLast) * 0.05);
		repairLast = now;
		repairNeed = need;
		repairKind = kind;
		repairDone += dt;
		if (++repairStep % 2 == 0) {
			player.swing(InteractionHand.MAIN_HAND, true);
			TrackDamageFx.repairTick(sl, worldPosition, player.getEyePosition().add(player.getLookAngle().scale(1.5)), repairStep / 2);
		}
		if (repairDone < need) {
			sendData();
			return null;
		}
		repairDone = 0.0;
		repairLast = Long.MIN_VALUE;
		repairNow();
		TrackDamageFx.repaired(sl, worldPosition, here);
		return relay ? "radaraddon.track.repair.relaid" : "radaraddon.track.repair.done";
	}

	/** 整条立即修好（扳手修完 / {@code /trackbreak repair}）：耐久回满、甩掉的接回去、地上那条消失。 */
	public void repairNow() {
		if (!(level instanceof ServerLevel sl)) return;
		damage.repairAll();
		if (thrownId != null && sl.getEntity(thrownId) instanceof GiantThrownTrackEntity t) t.discard();
		thrownId = null;
		pushFlags();
		setChanged();
		sendData();
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, worldPosition));
		if (id > 0) VsPhysics.wakeById(id);
	}

	/**
	 * TR-5 R1 测试指令的巨型分支（{@code /trackbreak}）：{@code belt} = 上段中间断带；{@code sprocket} / {@code idler} = 打坏那只（断口在它顶上）；
	 * {@code road} = 打坏离 {@code near}（船坞坐标）最近的负重轮；{@code repair} = 立即修好。返回失败原因（null = 成功）。
	 */
	@Nullable
	public String debug(String part, Vec3 near) {
		GiantLayout l = layout;
		TrackLoop rest = restLoop();
		if (!(level instanceof ServerLevel sl) || l == null || rest == null) return "这条巨型履带还没成形";
		if ("repair".equals(part)) {
			repairNow();
			return null;
		}
		double[] pt = new double[4];
		double[][] c = l.circles(null);
		int last = c[0].length - 1;
		switch (part) {
			case "belt" -> {
				if (damage.state() != TrackDamage.OK) return "这条巨型履带已经断了，先 /trackbreak repair";
				double top = Double.NEGATIVE_INFINITY;
				for (int j = 0; j <= last; j++) top = Math.max(top, c[1][j] + c[2][j]);
				rest.point(TrackPlates.nearestArc(rest, top, (c[0][0] + c[0][last]) / 2.0), pt);
				damage.plateHit(rest, pt[0], pt[1], 2.0 * TrackDamage.FULL);
				damage.breakBelt();
				TrackDamageFx.hit(sl, TrackDamageFx.world(level, worldPosition, l.fromFrame(32.0, pt[0], pt[1])), true, false, false);
			}
			case "sprocket", "idler" -> {
				GiantKind want = "sprocket".equals(part) ? GiantKind.SPROCKET : GiantKind.IDLER;
				int i = -1;
				for (int j = 0; j < l.size(); j++) if (l.kinds[j] == want && !damage.wheelGone(j)) i = j;
				if (i < 0) return "没有还在的" + ("sprocket".equals(part) ? "主动轮" : "诱导轮");
				double cz = (l.along[i] + want.along / 2.0) * 16.0, cy = (l.y[i] + want.up / 2.0) * 16.0;
				damage.wheelHit(i, 2.0 * TrackDamage.FULL);
				wheelLost(i, cy + want.beltR(), cz);
				TrackDamageFx.destroyed(sl, TrackDamageFx.world(level, worldPosition, l.fromFrame(32.0, cy, cz)));
			}
			case "road", "susp" -> {
				GiantKind target = part.equals("susp") ? GiantKind.SUSP : GiantKind.ROAD;
				double[] f = l.toFrame(near);
				int i = -1;
				double best = Double.POSITIVE_INFINITY;
				for (int j = 0; j < l.size(); j++) {
					if (l.kinds[j] != target || damage.wheelGone(j)) continue;
					double d = Math.abs((l.along[j] + 1.0) * 16.0 - f[2]);
					if (d < best) {
						best = d;
						i = j;
					}
				}
				if (i < 0) return target == GiantKind.SUSP ? "没有完好的悬挂" : "没有还在的负重轮";
				damage.wheelHit(i, 2.0 * TrackDamage.FULL);
				TrackDamageFx.destroyed(sl, TrackDamageFx.world(level, worldPosition, l.fromFrame(32.0, (l.y[i] + target.up * 0.5) * 16.0, (l.along[i] + 1.0) * 16.0)));
			}
			default -> {
				return "用法：/trackbreak [belt|sprocket|idler|road|susp|repair]";
			}
		}
		pushFlags();
		setChanged();
		sendData();
		return null;
	}

	// ---- Create：两头互相传动 ----

	@Override
	public List<BlockPos> addPropagationLocations(IRotate block, BlockState state, List<BlockPos> neighbours) {
		List<BlockPos> list = super.addPropagationLocations(block, state, neighbours);
		BlockPos o = otherEnd();
		if (!list.contains(o)) list.add(o);
		return list;
	}

	@Override
	public float propagateRotationTo(KineticBlockEntity target, BlockState stateFrom, BlockState stateTo, BlockPos diff,
			boolean connectedViaAxes, boolean connectedViaCogs) {
		if (target instanceof GiantSprocketBlockEntity && worldPosition.offset(diff).equals(otherEnd())) return 1.0f;
		return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
	}

	@Override
	public boolean isCustomConnection(KineticBlockEntity other, BlockState state, BlockState otherState) {
		return other instanceof GiantSprocketBlockEntity && other.getBlockPos().equals(otherEnd()) || super.isCustomConnection(other, state, otherState);
	}

	// ---- 客户端 ----

	private void clientTick() {
		if (indexed != GiantClientIndex.generation() && layout != null) {
			GiantClientIndex.register(worldPosition, layout);
			indexed = GiantClientIndex.generation();
		}
		lastBeltPx = beltPx;
		lastVisPhase = visPhase;
		if (layout == null) return;
		// GT-1 R6 发动机 / 履带 / 换档声、驾驶 HUD、镜头抖动（同普通履带；用户 11-16「巨型履带好像没加音效」）
		com.yourname.radaraddon.client.TrackDriveFx.tickGiant(this);
		// 履带相对车身的速度 = 负重轮的滚动线速度（m/s，前进为正：下段往主动轮那头走 = 环带弧长增加）
		double v = meanRoll();
		beltPx += v * 16.0 / 20.0;
		// 板相位：同服务端（完好才转），再把同步来的差慢慢跟上
		TrackLoop rest = restLoop();
		int n = damage.plates();
		if (damage.state() == TrackDamage.OK && rest != null && n > 0) visPhase += v / 20.0 * 16.0 / (rest.length / n);
		double c = phaseErr * 0.1;
		phaseErr -= c;
		visPhase += c;
	}

	/** 客户端收到服务端的板相位：差超过 2 块 / 头一次 → 直接对齐；否则之后每 tick 跟上一部分。 */
	private void followPhase() {
		int n = damage.plates();
		if (n == 0) return;
		double err = TrackPlates.wrapSym(damage.phase() - visPhase, n);
		if (!phaseInit || Math.abs(err) > 2.0) {
			visPhase = lastVisPhase = damage.phase();
			phaseErr = 0.0;
			phaseInit = true;
		} else {
			phaseErr = err;
		}
	}

	/** 总耐久（板 + 摆法里各部件；断了 / 甩掉再扣一份）：只用来看同步来的耐久掉没掉。 */
	private double clientHp() {
		double h = damage.state() == TrackDamage.OK ? 0.0 : -TrackDamage.FULL * (damage.state() == TrackDamage.OFF ? 2 : 1);
		for (int k = 0; k < damage.plates(); k++) h += damage.plateHp(k);
		if (layout != null) for (int i = 0; i < layout.size(); i++) h += damage.wheelHp(i);
		return h;
	}

	private void reportDrive() {
		long id = disabledRow && level instanceof ServerLevel && VsPhysics.isLiveLevel(level)
				? VsPhysics.shipId(VsPhysics.shipAt(level, worldPosition)) : 0;
		if (id != reportedShip) clearReport();
		if (id > 0) {
			TrackRowWatch.report(id, worldPosition.asLong(), level.dimension());
			reportedShip = id;
		}
	}

	private void clearReport() {
		if (reportedShip > 0) TrackRowWatch.report(reportedShip, worldPosition.asLong(), null);
		reportedShip = 0;
	}

	/** 主块移除、换角色与区块卸载都要撤销原有登记。 */
	private void releaseRow() {
		clearReport();
		if (level != null && level.isClientSide) {
			if (indexed == GiantClientIndex.generation()) GiantClientIndex.unregister(worldPosition);
			com.yourname.radaraddon.client.TrackEffects.remove(this);
			indexed = 0;
		}
	}

	@Override
	public void onChunkUnloaded() {
		releaseRow();
		super.onChunkUnloaded();
	}

	@Override
	public void invalidate() {
		releaseRow();
		super.invalidate();
	}

	@Override
	public AABB getRenderBoundingBox() {
		return layout != null ? layout.bounds() : new AABB(worldPosition).inflate(3.0);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		if (layout != null) tag.put("Giant", layout.save());
		tag.putByte("GiantWhy", (byte) reason);
		tag.put("GiantDmg", damage.save());
		if (thrownId != null) tag.putUUID("GiantThrown", thrownId);
		if (clientPacket) {
			tag.putFloat("GiantRepairDone", (float) repairDone);
			tag.putFloat("GiantRepairNeed", (float) repairNeed);
			tag.putByte("GiantRepairKind", (byte) repairKind);
		}
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		GiantLayout next = tag.contains("Giant") ? GiantLayout.load(tag.getCompound("Giant")) : null;
		reason = tag.getByte("GiantWhy");
		if (!Objects.equals(next, layout)) {
			layout = next;
			seenHp = -1;   // 摆法变了（拆 / 加部件）耐久总数跟着变，不算中弹
			if (level != null && level.isClientSide) releaseRow();
		}
		if (tag.contains("GiantDmg")) {
			if (clientPacket) damage.sync(tag.getCompound("GiantDmg"), layout,
					level != null && seenHp >= 0 ? level.getGameTime() : Long.MIN_VALUE);
			else damage.load(tag.getCompound("GiantDmg"), layout);
		}
		thrownId = tag.hasUUID("GiantThrown") ? tag.getUUID("GiantThrown") : null;
		if (clientPacket) {
			repairDone = tag.getFloat("GiantRepairDone");
			repairNeed = tag.getFloat("GiantRepairNeed");
			repairKind = tag.getByte("GiantRepairKind");
			followPhase();
			double hp = clientHp();
			if (seenHp >= 0 && hp < seenHp - 1e-6 && level != null && level.isClientSide) {
				com.yourname.radaraddon.client.TrackDriveFx.hit(level, worldPosition);
			}
			seenHp = hp;
		}
	}
}
