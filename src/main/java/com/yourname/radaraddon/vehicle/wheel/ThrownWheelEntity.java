package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * TR-6 H 打掉的端轮（新实体 ID {@code radaraddon:thrown_wheel}）：诱导轮 / 主动轮耐久打到 0 的那一下从车上掉下来，自己的刚体物理
 * （{@link WheelDebris}，服务端权威）落地、弹、滚、慢慢倒下侧躺、睡下；扳手修那一格时在 {@link TrackBlockEntity#RELAY_RANGE} 内就捡回去
 * （{@link TrackBlockEntity#repairTick}）。顶层类。
 * <p>
 * 同步：位置走原版实体位置包（客户端 {@link #lerpTo} 三 tick 插值），朝向是四个 float 同步数据（四元数，变了才发；客户端球面插值）；
 * 睡着不动就不发。存盘：位姿 / 速度 / 角动量 / 睡没睡（{@code Body}）、种类（{@code Heavy} / {@code Idler}）、来自哪艘船（{@code Ship}）、
 * 哪一排（排尾格船坞坐标 {@code Row}）、哪一格（{@code Cell}）。落地声：本 tick 接近速度 ≥ {@link #IMPACT_SOUND} m/s 才放（弹几下的小磕碰不放），
 * 不冒白烟。画面复用履带模型的诱导轮 / 主动轮骨骼（{@code client.ThrownWheelRenderer}，不画轮轴：断轴留在车上）。
 * <p>
 * WD-1：汽车轮胎 / 起落架机轮被打飞（{@link #dropWheel}）也是这个实体（同一个注册 ID）：存盘 / 生成数据只新增 {@code Kind}（{@link WheelKind#id}；
 * 旧实体没有 = 履带端轮原式），物理是通用圆柱碎块（{@link WheelDebris#WheelDebris(WheelKind)}），画面用那种轮子的模型只画一只轮子骨骼。
 */
public class ThrownWheelEntity extends Entity implements IEntityAdditionalSpawnData, GeoEntity {
	private static final EntityDataAccessor<Float> QW = SynchedEntityData.defineId(ThrownWheelEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> QX = SynchedEntityData.defineId(ThrownWheelEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> QY = SynchedEntityData.defineId(ThrownWheelEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> QZ = SynchedEntityData.defineId(ThrownWheelEntity.class, EntityDataSerializers.FLOAT);
	/** 落地声门槛 m/s、两声之间至少隔几 tick。 */
	public static final double IMPACT_SOUND = 2.0;
	private static final int SOUND_GAP = 6;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private boolean heavy, idler;
	/** WD-1 汽车轮胎 / 起落架机轮的种类（存盘 / 生成数据 {@code Kind}）；null = 履带端轮（旧实体）。 */
	@Nullable
	private WheelKind wheelKind;
	/** WD-1 读到认不出的 {@code Kind}（不是能打飞的轮子）：下一 tick 记日志后移除，不拿履带端轮的形状去算。 */
	private boolean badKind;
	private long ship, rowKey, cellKey;
	/** 服务端物理（客户端 null）。 */
	@Nullable
	private WheelDebris body;
	@Nullable
	private WheelDebrisGround ground;
	private int soundWait;
	/** 客户端：画面四元数（本 tick / 上 tick / 同步来的目标）、还剩几 tick 插值；位置插值目标。 */
	private final float[] q = {1f, 0f, 0f, 0f}, qPrev = {1f, 0f, 0f, 0f}, qGoal = {1f, 0f, 0f, 0f};
	private int qSteps, lerpSteps;
	private boolean qSeen;
	private double lerpX, lerpY, lerpZ;

	public ThrownWheelEntity(EntityType<? extends ThrownWheelEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	/** 同下，不知道是哪一发打的（默认大口径从外侧前方打来，命中点 = 轮心）。 */
	@Nullable
	public static ThrownWheelEntity drop(ServerLevel level, TrackBlockEntity cell) {
		return drop(level, cell, null, null, TrackDamage.BIG_AP);
	}

	/**
	 * 服务端：端格 {@code cell} 的端轮刚被打坏（耐久到 0 那一下），在轮心世界位姿生成一只被打飞的轮子并加进世界；不是端格 / 不在活世界 → null。
	 * 初速 = 车身在轮心的速度 + TR-6 H R3 离车初速（{@link TrackWheelKick#launch}：侧面来弹只掉下，前 / 后方来弹顺弹道打飞 η × 弹重 × 弹速 / 轮重，
	 * 去掉朝车体里的分量；被本排挡住时横向出到侧裙外）；角速度 = 轮子当时转速（履带线速度 / 端轮半径）+ 偏心命中绕轮轴的翻转（命中点离轮心
	 * r × 冲量只留绕轮轴那份，{@link TrackWheelKick#hitArm} / {@link WheelDebris#kick}）；立着时往外倒。
	 *
	 * @param hitShip  命中点（船坞坐标；null = 轮心）
	 * @param shellVel 弹丸世界速度 m/s（null = 没有弹丸：调试指令 / 破甲射流 → 默认大口径）
	 * @param round    {@link TrackDamage#BIG_AP} / AUTO_AP / HEAT
	 */
	@Nullable
	public static ThrownWheelEntity drop(ServerLevel level, TrackBlockEntity cell, @Nullable Vec3 hitShip, @Nullable Vec3 shellVel, int round) {
		BlockState s = cell.getBlockState();
		if (!(s.getBlock() instanceof TrackBlock) || !VsPhysics.isLiveLevel(level)) return null;
		int type = cell.cellType();
		if (type == TrackPose.MID) return null;
		WheelKind kind = cell.kind();
		boolean idler = type == TrackPose.FRONT_END;
		Direction f = s.getValue(TrackBlock.FACING), out = CarTireBlock.outboard(s);
		double[] hub = cell.endHubPx();
		BlockPos p = cell.getBlockPos();
		Vec3 outS = new Vec3(out.getStepX(), 0, out.getStepZ()), upS = new Vec3(0, 1, 0), fwdS = new Vec3(f.getStepX(), 0, f.getStepZ());
		Vec3 local = new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5).add(outS.scale(WheelDebris.hubX(kind) / 16.0))
				.add(upS.scale(hub[0] / 16.0)).add(fwdS.scale(-hub[1] / 16.0));
		Vec3 pos = local, ex = outS, ey = upS, fw = fwdS, vel = Vec3.ZERO, hitW = hitShip;
		Object sh = VsPhysics.shipAt(level, p);
		if (sh != null) {
			hitW = hitShip == null ? null : VsPhysics.pointToWorld(sh, hitShip, false);
			Vec3 w = VsPhysics.pointToWorld(sh, local, false), a = VsPhysics.directionToWorld(sh, outS, false),
					b = VsPhysics.directionToWorld(sh, upS, false), c = VsPhysics.directionToWorld(sh, fwdS, false);
			if (w != null && a != null && b != null && c != null && a.lengthSqr() > 1e-9 && b.lengthSqr() > 1e-9 && c.lengthSqr() > 1e-9) {
				pos = w;
				ex = a.normalize();
				ey = b.normalize();
				fw = c.normalize();
				vel = VsPhysics.pointVelocity(sh, w);
			}
		}
		ey = ey.subtract(ex.scale(ey.dot(ex))).normalize();
		fw = fw.subtract(ex.scale(fw.dot(ex))).subtract(ey.scale(fw.dot(ey))).normalize();
		Vec3 ez = ex.cross(ey);
		WheelDebris d = new WheelDebris(kind, idler);
		// TR-6 H R3 离车初速：侧面来弹只掉下，前 / 后方来弹顺弹道打飞；横向出到侧裙外（被自己这一排挡住时顺排那份被吃掉）
		double[] outW = {ex.x, ex.y, ex.z}, upW = {ey.x, ey.y, ey.z};
		double[] kick = TrackWheelKick.launch(shellVel == null ? null : new double[]{shellVel.x, shellVel.y, shellVel.z}, round, d, outW,
				new double[]{fw.x, fw.y, fw.z}, upW);
		double[] imp = {kick[0], kick[1], kick[2]};
		Vec3 v = vel.add(kick[3] - imp[0], kick[4] - imp[1], kick[5] - imp[2]);
		double rc = (idler ? TrackPose.idlerRho(kind) - TrackPose.beltPx(kind) / 2.0 : TrackPose.sprocketRho(kind)) / 16.0;
		Vec3 spin = ey.cross(fw).scale(cell.beltSpeed() / rc);
		// H R3 不加随机翻滚（不原地打转、不在空中歪：歪着落地先磕外侧轮缘会往车上倒）；立着时往外倒（place 倒向 −1 = 轮轴外端朝下）
		Vec3 om = spin;
		ThrownWheelEntity e = new ThrownWheelEntity(RadarAddonMod.THROWN_WHEEL.get(), level);
		e.heavy = kind == WheelKind.TRACK_HEAVY;
		e.idler = idler;
		d.place(pos.x, pos.y, pos.z, WheelDebris.quat(new double[]{ex.x, ex.y, ex.z}, new double[]{ey.x, ey.y, ey.z}, new double[]{ez.x, ez.y, ez.z}),
				new double[]{v.x, v.y, v.z}, new double[]{om.x, om.y, om.z}, -1.0);
		// 偏心命中：冲量打在命中点（离轮心最多一个轮半径）上 → 翻滚（力臂去掉会原地打转的那份，TrackWheelKick.hitArm）
		Vec3 r = hitW == null ? Vec3.ZERO : hitW.subtract(pos);
		if (r.length() > d.radius) r = r.scale(d.radius / r.length());
		double[] arm = TrackWheelKick.hitArm(new double[]{r.x, r.y, r.z}, imp, outW);
		d.kick(arm[0], arm[1], arm[2], imp[0], imp[1], imp[2]);
		e.body = d;
		e.ship = VsPhysics.shipId(sh);
		TrackBlockEntity lead = cell.rowCell(cell.rowCells() - 1);
		e.rowKey = (lead != null ? lead : cell).getBlockPos().asLong();
		e.cellKey = p.asLong();
		e.setPos(pos.x, pos.y, pos.z);
		e.syncPose();
		level.addFreshEntity(e);
		return e;
	}

	/**
	 * WD-1 服务端：汽车轮胎 / 起落架机轮 {@code be} 刚被打飞（{@code WheelBlockEntityBase.dropWheel}），在轮心世界位姿生成一只（每次打飞一只）；
	 * 标准车轮（静态模型）/ 履带 / 不在活世界 → null（只有特效）。轮心 = 挂点沿船体向下伸出 加长 + 行程 − 压缩；本体 x = 轮轴（汽车轮胎朝外侧，
	 * 起落架朝车头右侧）；初速 = 船上轮心的速度 + 沿来弹方向 3 m/s（不知道来弹 = 沿轮轴往外）+ 向上 2 m/s；自旋 = 轮速 / 半径（绕轮轴）。
	 */
	@Nullable
	public static ThrownWheelEntity dropWheel(WheelBlockEntityBase be, @Nullable Vec3 shellVel) {
		WheelKind kind = be.kind();
		if (!(be.getLevel() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level) || !WheelDebris.supports(kind)) return null;
		BlockState s = be.getBlockState();
		if (!s.hasProperty(HorizontalDirectionalBlock.FACING)) return null;
		Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
		Vec3 fwdS = new Vec3(f.getStepX(), 0, f.getStepZ()), upS = new Vec3(0, 1, 0);
		Vec3 axleS = s.getBlock() instanceof CarTireBlock ? Vec3.atLowerCornerOf(CarTireBlock.outboard(s).getNormal()) : fwdS.cross(upS);
		WheelVec a = be.anchorShip(kind, new WheelVec(fwdS.x, 0, fwdS.z));
		Vec3 local = new Vec3(a.x, a.y - (be.extensionNow() + kind.travel - be.visComp), a.z);
		Vec3 pos = local, ex = axleS, ey = upS, fw = fwdS, vel = Vec3.ZERO;
		BlockPos p = be.getBlockPos();
		Object sh = VsPhysics.shipAt(level, p);
		if (sh != null) {
			Vec3 w = VsPhysics.pointToWorld(sh, local, false), ax = VsPhysics.directionToWorld(sh, axleS, false),
					b = VsPhysics.directionToWorld(sh, upS, false), c = VsPhysics.directionToWorld(sh, fwdS, false);
			if (w != null && ax != null && b != null && c != null && ax.lengthSqr() > 1e-9 && b.lengthSqr() > 1e-9 && c.lengthSqr() > 1e-9) {
				pos = w;
				ex = ax.normalize();
				ey = b.normalize();
				fw = c.normalize();
				vel = VsPhysics.pointVelocity(sh, w);
			}
		}
		ey = ey.subtract(ex.scale(ey.dot(ex))).normalize();
		fw = fw.subtract(ex.scale(fw.dot(ex))).subtract(ey.scale(fw.dot(ey))).normalize();
		Vec3 ez = ex.cross(ey);
		Vec3 dir = shellVel != null && shellVel.lengthSqr() > 1e-6 ? shellVel.normalize() : ex;
		Vec3 v = vel.add(dir.scale(KNOCK_ALONG)).add(0.0, KNOCK_UP, 0.0);
		Vec3 om = ey.cross(fw).scale(be.visRoll / kind.radius);
		WheelDebris d = new WheelDebris(kind);
		d.place(pos.x, pos.y, pos.z, WheelDebris.quat(new double[]{ex.x, ex.y, ex.z}, new double[]{ey.x, ey.y, ey.z}, new double[]{ez.x, ez.y, ez.z}),
				new double[]{v.x, v.y, v.z}, new double[]{om.x, om.y, om.z}, -1.0);
		ThrownWheelEntity e = new ThrownWheelEntity(RadarAddonMod.THROWN_WHEEL.get(), level);
		e.wheelKind = kind;
		e.body = d;
		e.ship = VsPhysics.shipId(sh);
		e.rowKey = e.cellKey = p.asLong();
		e.setPos(pos.x, pos.y, pos.z);
		e.syncPose();
		level.addFreshEntity(e);
		return e;
	}

	/** WD-1 打飞初速：沿来弹方向 / 向上 m/s（叠在船上那一点的速度上）。 */
	public static final double KNOCK_ALONG = 3.0, KNOCK_UP = 2.0;

	public WheelKind kind() { return wheelKind != null ? wheelKind : heavy ? WheelKind.TRACK_HEAVY : WheelKind.TRACK_LIGHT; }

	/** WD-1 这只是汽车轮胎 / 起落架机轮（{@link #dropWheel}）；false = 履带端轮。 */
	public boolean genericWheel() { return wheelKind != null; }

	/** 物理碎块：WD-1 车轮 = 通用圆柱；履带端轮 = 诱导轮 / 主动轮形状。 */
	private WheelDebris newBody() {
		return wheelKind != null ? new WheelDebris(wheelKind) : new WheelDebris(kind(), idler);
	}
	/** 诱导轮（车头格）；false = 主动轮。 */
	public boolean idler() { return idler; }
	public long ship() { return ship; }
	public long rowKey() { return rowKey; }
	public long cellKey() { return cellKey; }
	/** 服务端：睡下了（测试 / 调试）。 */
	public boolean asleep() { return body != null && body.asleep(); }

	@Override
	protected void defineSynchedData() {
		entityData.define(QW, 1f);
		entityData.define(QX, 0f);
		entityData.define(QY, 0f);
		entityData.define(QZ, 0f);
	}

	/** 服务端：把物理朝向写进同步数据（变了才算脏）。 */
	private void syncPose() {
		if (body == null) return;
		set(QW, (float) body.qw());
		set(QX, (float) body.qx());
		set(QY, (float) body.qy());
		set(QZ, (float) body.qz());
	}

	private void set(EntityDataAccessor<Float> key, float v) {
		if (entityData.get(key) != v) entityData.set(key, v);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (!level().isClientSide || !(QW.equals(key) || QX.equals(key) || QY.equals(key) || QZ.equals(key))) return;
		qGoal[0] = entityData.get(QW);
		qGoal[1] = entityData.get(QX);
		qGoal[2] = entityData.get(QY);
		qGoal[3] = entityData.get(QZ);
		if (!qSeen) {
			System.arraycopy(qGoal, 0, q, 0, 4);
			System.arraycopy(qGoal, 0, qPrev, 0, 4);
			qSeen = true;
		}
		qSteps = 3;
	}

	/** 客户端：位置包到了 → 三 tick 插过去（原版非生物实体是直接跳）。 */
	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
		lerpX = x;
		lerpY = y;
		lerpZ = z;
		lerpSteps = teleport ? 1 : Math.max(1, steps);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide) {
			clientTick();
			return;
		}
		if (!VsPhysics.isLiveLevel(level()) || !level().hasChunkAt(blockPosition())) return;
		if (badKind) {
			RadarAddonMod.LOGGER.warn("[radaraddon] thrown_wheel {} has an unknown Kind; removed", getUUID());
			discard();
			return;
		}
		if (body == null) {
			// 读档读不出物理状态：在原地按默认朝向重新落地
			body = newBody();
			body.place(getX(), getY(), getZ(), new double[]{1, 0, 0, 0}, new double[3], new double[3], 1.0);
		}
		// 被别处挪了（/tp 等）：物理跟过去重新落地
		if (Math.abs(getX() - body.x()) > 1e-6 || Math.abs(getY() - body.y()) > 1e-6 || Math.abs(getZ() - body.z()) > 1e-6) {
			body.moveTo(getX(), getY(), getZ());
		}
		if (ground == null) ground = new WheelDebrisGround(level());
		ground.clear();
		double impact = body.step(0.05, ground);
		setPos(body.x(), body.y(), body.z());
		syncPose();
		if (soundWait > 0) soundWait--;
		if (impact >= IMPACT_SOUND && soundWait == 0 && ModSounds.TRACK_HIT_BIG.isPresent()) {
			// 钢轮落地 / 撞墙那一下（用中弹的大口径金属声，压低音调、按接近速度调音量）
			float vol = (float) Math.max(0.3, Math.min(1.0, 0.3 + 0.12 * impact));
			level().playSound(null, getX(), getY(), getZ(), ModSounds.TRACK_HIT_BIG.get(), SoundSource.BLOCKS, vol,
					(heavy ? 0.7f : 0.8f) + level().random.nextFloat() * 0.1f);
			soundWait = SOUND_GAP;
		}
	}

	private void clientTick() {
		System.arraycopy(q, 0, qPrev, 0, 4);
		if (lerpSteps > 0) {
			setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
			lerpSteps--;
		}
		if (qSteps > 0) {
			slerp(q, qGoal, 1.0f / qSteps, q);
			qSteps--;
		}
	}

	/** 客户端画面朝向（本体 → 世界，{w, x, y, z}），上 tick 与本 tick 之间按 {@code partial} 球面插值。 */
	public float[] renderQuat(float partial) {
		float[] o = new float[4];
		slerp(qPrev, q, partial, o);
		return o;
	}

	/** a → b 球面插值 t（走短的那边），写进 out（可以就是 a）。 */
	private static void slerp(float[] a, float[] b, float t, float[] out) {
		double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3], s = dot < 0 ? -1.0 : 1.0;
		dot = Math.abs(dot);
		double wa, wb;
		if (dot > 0.9995) {
			wa = 1.0 - t;
			wb = t * s;
		} else {
			double th = Math.acos(dot), sn = Math.sin(th);
			wa = Math.sin((1.0 - t) * th) / sn;
			wb = Math.sin(t * th) / sn * s;
		}
		double w = wa * a[0] + wb * b[0], x = wa * a[1] + wb * b[1], y = wa * a[2] + wb * b[2], z = wa * a[3] + wb * b[3];
		double n = Math.sqrt(w * w + x * x + y * y + z * z);
		if (n < 1e-9) return;
		out[0] = (float) (w / n);
		out[1] = (float) (x / n);
		out[2] = (float) (y / n);
		out[3] = (float) (z / n);
	}

	@Override
	public boolean isPickable() { return false; }

	@Override
	public boolean isPushable() { return false; }

	@Override
	public boolean shouldBeSaved() { return true; }

	/** 实体位置 = 轮心：剔除框按轮心 ± 最大半径（WD-1 车轮 = 半径 + 0.3）。 */
	@Override
	public AABB getBoundingBoxForCulling() {
		return new AABB(position(), position()).inflate(wheelKind != null ? wheelKind.radius + 0.3 : 0.7);
	}

	/** WD-1 {@code Kind}：空 = 履带端轮；能打飞的轮子 = 那种；认不出 = 标坏（服务端下一 tick 移除）。 */
	private void readKind(String id) {
		wheelKind = null;
		badKind = false;
		if (id == null || id.isEmpty()) return;
		WheelKind k = WheelKind.byId(id);
		if (k.id.equals(id) && WheelDebris.supports(k)) wheelKind = k;
		else badKind = true;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		heavy = tag.getBoolean("Heavy");
		idler = tag.getBoolean("Idler");
		ship = tag.getLong("Ship");
		rowKey = tag.getLong("Row");
		cellKey = tag.getLong("Cell");
		// WD-1 新键：旧实体没有 = 履带端轮
		readKind(tag.contains("Kind") ? tag.getString("Kind") : "");
		if (badKind) return;
		ListTag list = tag.getList("Body", Tag.TAG_DOUBLE);
		double[] d = new double[list.size()];
		for (int i = 0; i < d.length; i++) d[i] = list.getDouble(i);
		WheelDebris b = newBody();
		body = b.load(d) ? b : null;
		if (body != null) syncPose();
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putBoolean("Heavy", heavy);
		tag.putBoolean("Idler", idler);
		tag.putLong("Ship", ship);
		tag.putLong("Row", rowKey);
		tag.putLong("Cell", cellKey);
		if (wheelKind != null) tag.putString("Kind", wheelKind.id);
		if (body != null) {
			ListTag list = new ListTag();
			for (double v : body.save()) list.add(DoubleTag.valueOf(v));
			tag.put("Body", list);
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	/** 生成数据：重型、诱导轮 / 主动轮、此刻朝向（第一帧就对，不等同步数据）；WD-1 末尾新增 {@code Kind}（空 = 履带端轮）。 */
	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeBoolean(heavy);
		buf.writeBoolean(idler);
		buf.writeFloat(entityData.get(QW));
		buf.writeFloat(entityData.get(QX));
		buf.writeFloat(entityData.get(QY));
		buf.writeFloat(entityData.get(QZ));
		buf.writeUtf(wheelKind == null ? "" : wheelKind.id);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		heavy = buf.readBoolean();
		idler = buf.readBoolean();
		for (int i = 0; i < 4; i++) q[i] = qPrev[i] = qGoal[i] = buf.readFloat();
		qSeen = true;
		readKind(buf.isReadable() ? buf.readUtf() : "");
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// 物理驱动：没有动画
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}
}
