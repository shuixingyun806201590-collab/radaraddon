package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * TR-4 甩掉的履带：断带后从车上铺到地上的整条链（世界坐标、存档持久、不动），直到玩家把车开回来用扳手接回去
 * （{@link TrackBlockEntity#repairTick}）。顶层类。
 * <p>
 * TR-5：逐块存（{@link TrackUnwind#chain} 交来）——第 k 块板心离实体位置 (dx, dy, dz)、水平走向角 yaw（atan2(hx, hz)）、俯仰 pitch；
 * 新存档键 {@code Plates}（每块 5 个 float）。旧存档（TR-4 的"直线 + 高度"：{@code DirX / DirZ / Links}）照读，换成逐块。
 * 链条是实物：服务端加载着的实体登记在 {@link #layersNear} 里，履带格接地采样取方块与链条较高者（{@link TrackChainProbe}）。
 * 画面复用履带模型的 {@code link} 骨骼（{@code client.ThrownTrackRenderer}）。记住来自哪艘船的哪一排（{@code ship} + 排尾格船坞坐标
 * {@code rowKey}），修理时按这个找回。
 */
public class ThrownTrackEntity extends Entity implements IEntityAdditionalSpawnData, GeoEntity {
	/** 履带板节距 m（= {@link TrackPose#LINK_PITCH} px）。 */
	public static final double SPACING = TrackPose.LINK_PITCH / 16.0;
	public static final int MAX_LINKS = 512;
	/** 服务端加载着的甩掉履带（接地采样找链条用；加进世界 / 移出世界时登记 / 注销）。 */
	private static final Set<ThrownTrackEntity> LIVE = ConcurrentHashMap.newKeySet();

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private boolean heavy;
	/** 第 k 块：板心离实体位置 m、水平走向角 rad、俯仰 rad。 */
	private float[] px = new float[0], py = new float[0], pz = new float[0], yaw = new float[0], pitch = new float[0];
	private long ship, rowKey;
	private TrackChainLayer layer;
	/** TR-6 H R1 ③ 第 k 块甩出来之前在履带上的耐久（{@link TrackPlates}；画面按它变暗）；null = 全好。新存档键 {@code PlateHp}、生成数据末尾追加。 */
	private float[] hp;

	public ThrownTrackEntity(EntityType<? extends ThrownTrackEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	/** TR-4 服务端生成（直链）：{@code origin} = 第一块履带板下的地面点，{@code dir} = 链往哪边铺（水平），{@code heights} = 每块离 origin 高 m。 */
	public static ThrownTrackEntity create(Level level, WheelKind kind, Vec3 origin, double dirX, double dirZ, double[] heights,
			long ship, long rowKey) {
		ThrownTrackEntity e = new ThrownTrackEntity(RadarAddonMod.THROWN_TRACK.get(), level);
		e.heavy = kind == WheelKind.TRACK_HEAVY;
		e.fromLine((float) dirX, (float) dirZ, heights, TrackPose.beltPx(kind) / 32.0);
		e.ship = ship;
		e.rowKey = rowKey;
		e.setPos(origin.x, origin.y, origin.z);
		return e;
	}

	/** TR-5 服务端生成（逐块）：{@code chain} = 世界坐标的整条链（{@link TrackUnwind#chain}，链上顺序），实体放在第一块板心。 */
	public static ThrownTrackEntity create(Level level, WheelKind kind, TrackChainLayer chain, long ship, long rowKey) {
		ThrownTrackEntity e = new ThrownTrackEntity(RadarAddonMod.THROWN_TRACK.get(), level);
		e.heavy = kind == WheelKind.TRACK_HEAVY;
		int n = Math.min(MAX_LINKS, chain.count());
		double ox = n > 0 ? chain.x(0) : 0.0, oy = n > 0 ? chain.y(0) : 0.0, oz = n > 0 ? chain.z(0) : 0.0;
		e.alloc(n);
		for (int k = 0; k < n; k++) {
			e.px[k] = (float) (chain.x(k) - ox);
			e.py[k] = (float) (chain.y(k) - oy);
			e.pz[k] = (float) (chain.z(k) - oz);
			e.yaw[k] = (float) Math.atan2(chain.headX(k), chain.headZ(k));
			e.pitch[k] = (float) chain.pitch(k);
		}
		e.ship = ship;
		e.rowKey = rowKey;
		e.setPos(ox, oy, oz);
		return e;
	}

	private void alloc(int n) {
		px = new float[n];
		py = new float[n];
		pz = new float[n];
		yaw = new float[n];
		pitch = new float[n];
		hp = null;
		layer = null;
	}

	/** TR-6 H R1 ③ 服务端生成时（加进世界前）：第 k 块的耐久（同块序；短了 / null = 后面的全好）。 */
	public void setPlateHp(@Nullable double[] h) {
		if (h == null) {
			hp = null;
			return;
		}
		hp = new float[px.length];
		boolean any = false;
		for (int k = 0; k < hp.length; k++) {
			hp[k] = k < h.length && Double.isFinite(h[k]) ? (float) Math.max(0.0, Math.min(TrackDamage.FULL, h[k])) : (float) TrackDamage.FULL;
			any |= hp[k] < TrackDamage.FULL;
		}
		if (!any) hp = null;
	}

	/** 第 k 块的耐久（画面变暗；没记 = 完好）。 */
	public float linkHp(int k) {
		return hp != null && k >= 0 && k < hp.length ? hp[k] : (float) TrackDamage.FULL;
	}

	/** 旧格式（直链 + 每块离 origin 的地面高）→ 逐块：板心在地面上 {@code lift} m（TR-4 画法：半个板厚）。 */
	private void fromLine(float dirX, float dirZ, double[] heights, double lift) {
		double l = Math.sqrt(dirX * dirX + dirZ * dirZ);
		double dx = l > 1e-6 ? dirX / l : 0.0, dz = l > 1e-6 ? dirZ / l : 1.0;
		int n = Math.min(MAX_LINKS, heights.length);
		alloc(n);
		float yw = (float) Math.atan2(dx, dz);
		for (int k = 0; k < n; k++) {
			double s = k * SPACING;
			px[k] = (float) (dx * s);
			py[k] = (float) (heights[k] + lift);
			pz[k] = (float) (dz * s);
			yaw[k] = yw;
			int a = Math.max(0, k - 1), b = Math.min(n - 1, k + 1);
			double ds = (b - a) * SPACING;
			pitch[k] = ds > 0 ? (float) Math.atan2(heights[b] - heights[a], ds) : 0f;
		}
	}

	public WheelKind kind() { return heavy ? WheelKind.TRACK_HEAVY : WheelKind.TRACK_LIGHT; }
	public int links() { return px.length; }
	/** 第 k 块板心离实体位置 m（画面）。 */
	public float linkX(int k) { return px[k]; }
	public float linkY(int k) { return py[k]; }
	public float linkZ(int k) { return pz[k]; }
	public float linkYaw(int k) { return yaw[k]; }
	public float linkPitch(int k) { return pitch[k]; }
	public long ship() { return ship; }
	public long rowKey() { return rowKey; }

	/** 第 k 块履带板的世界坐标（板心）。 */
	public Vec3 linkPos(int k) {
		return new Vec3(getX() + px[k], getY() + py[k], getZ() + pz[k]);
	}

	/** 世界坐标的整层（接地采样用；位置 / 板变了重建）。 */
	public TrackChainLayer layer() {
		TrackChainLayer l = layer;
		if (l != null) return l;
		l = new TrackChainLayer(kind());
		for (int k = 0; k < px.length; k++) {
			l.add(getX() + px[k], getY() + py[k], getZ() + pz[k], Math.sin(yaw[k]), Math.cos(yaw[k]), pitch[k], k);
		}
		layer = l;
		return l;
	}

	/** 服务端：{@code level} 里水平离 (x, z) {@code r} m 以内有板的甩掉履带的链条层（接地采样，{@link TrackChainProbe}）。 */
	public static List<TrackChainLayer> layersNear(Level level, double x, double z, double r) {
		List<TrackChainLayer> out = new ArrayList<>();
		for (ThrownTrackEntity e : LIVE) {
			if (e.isRemoved() || e.level() != level) continue;
			double[] b = e.layer().bounds();
			if (x < b[0] - r || x > b[2] + r || z < b[1] - r || z > b[3] + r) continue;
			out.add(e.layer());
		}
		return out;
	}

	/** 世界点到这条链（任一块）的最近距离 m。 */
	public double distanceTo(Vec3 p) {
		return px.length == 0 ? position().distanceTo(p) : layer().distanceTo(p.x, p.y, p.z);
	}

	@Override
	public void setPos(double x, double y, double z) {
		super.setPos(x, y, z);
		layer = null;
	}

	@Override
	public void onAddedToWorld() {
		super.onAddedToWorld();
		if (!level().isClientSide) LIVE.add(this);
	}

	@Override
	public void onRemovedFromWorld() {
		LIVE.remove(this);
		super.onRemovedFromWorld();
	}

	@Override
	protected void defineSynchedData() {}

	@Override
	public void tick() {
		// 一堆铁：不动、不受力；只防区块边上被推（noPhysics）
	}

	@Override
	public boolean isPickable() { return false; }

	@Override
	public boolean isPushable() { return false; }

	@Override
	public boolean shouldBeSaved() { return true; }

	@Override
	public AABB getBoundingBoxForCulling() {
		if (px.length == 0) return new AABB(position(), position()).inflate(1.0);
		double[] b = layer().bounds();
		double y0 = getY(), y1 = getY();
		for (float y : py) {
			y0 = Math.min(y0, getY() + y);
			y1 = Math.max(y1, getY() + y);
		}
		return new AABB(b[0], y0, b[1], b[2], y1, b[3]).inflate(0.5);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		heavy = tag.getBoolean("Heavy");
		if (tag.contains("Plates", Tag.TAG_LIST)) {
			ListTag list = tag.getList("Plates", Tag.TAG_FLOAT);
			int n = Math.min(MAX_LINKS, list.size() / 5);
			alloc(n);
			for (int k = 0; k < n; k++) {
				px[k] = list.getFloat(5 * k);
				py[k] = list.getFloat(5 * k + 1);
				pz[k] = list.getFloat(5 * k + 2);
				yaw[k] = list.getFloat(5 * k + 3);
				pitch[k] = list.getFloat(5 * k + 4);
			}
		} else {
			// TR-4 旧存档：直链 + 每块地面高
			ListTag list = tag.getList("Links", Tag.TAG_FLOAT);
			double[] hs = new double[Math.min(MAX_LINKS, list.size())];
			for (int k = 0; k < hs.length; k++) hs[k] = list.getFloat(k);
			fromLine(tag.getFloat("DirX"), tag.getFloat("DirZ"), hs, TrackPose.beltPx(kind()) / 32.0);
		}
		if (tag.contains("PlateHp", Tag.TAG_LIST)) {
			ListTag hl = tag.getList("PlateHp", Tag.TAG_FLOAT);
			double[] h = new double[hl.size()];
			for (int k = 0; k < h.length; k++) h[k] = hl.getFloat(k);
			setPlateHp(h);
		}
		ship = tag.getLong("Ship");
		rowKey = tag.getLong("Row");
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putBoolean("Heavy", heavy);
		ListTag list = new ListTag();
		for (int k = 0; k < px.length; k++) {
			list.add(FloatTag.valueOf(px[k]));
			list.add(FloatTag.valueOf(py[k]));
			list.add(FloatTag.valueOf(pz[k]));
			list.add(FloatTag.valueOf(yaw[k]));
			list.add(FloatTag.valueOf(pitch[k]));
		}
		tag.put("Plates", list);
		if (hp != null) {
			ListTag hl = new ListTag();
			for (float h : hp) hl.add(FloatTag.valueOf(h));
			tag.put("PlateHp", hl);
		}
		tag.putLong("Ship", ship);
		tag.putLong("Row", rowKey);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	/** 生成数据（履带通道协议 3 起）：重型、块数、每块 5 个 float（同存档 Plates）。 */
	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeBoolean(heavy);
		buf.writeVarInt(px.length);
		for (int k = 0; k < px.length; k++) {
			buf.writeFloat(px[k]);
			buf.writeFloat(py[k]);
			buf.writeFloat(pz[k]);
			buf.writeFloat(yaw[k]);
			buf.writeFloat(pitch[k]);
		}
		// TR-6 H R1 ③ 追加：每块耐久（有受损的才写；老客户端读到这里为止）
		buf.writeBoolean(hp != null);
		if (hp != null) for (float h : hp) buf.writeFloat(h);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		heavy = buf.readBoolean();
		int n = Math.min(MAX_LINKS, buf.readVarInt());
		alloc(n);
		for (int k = 0; k < n; k++) {
			px[k] = buf.readFloat();
			py[k] = buf.readFloat();
			pz[k] = buf.readFloat();
			yaw[k] = buf.readFloat();
			pitch[k] = buf.readFloat();
		}
		if (buf.isReadable() && buf.readBoolean()) {
			double[] h = new double[n];
			for (int k = 0; k < n && buf.readableBytes() >= 4; k++) h[k] = buf.readFloat();
			setPlateHp(h);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// 静止的一条履带：没有动画
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}
}
