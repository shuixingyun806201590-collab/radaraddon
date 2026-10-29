package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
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
 * TR-4 甩掉的履带：断带后车一开，整条履带从车上滑下来平铺在地上（世界坐标、存档持久、不动），直到玩家把车开回来用扳手接回去
 * （{@link TrackBlockEntity#repairTick}）。顶层类。
 * <p>
 * 一条直链：从实体位置沿水平方向 {@code (dirX, dirZ)} 每 {@link #SPACING} m 一块履带板，第 k 块离实体位置高 {@code ys[k]}（贴着地形）、
 * 俯仰 {@code pitch[k]} rad；画面复用履带模型的 {@code link} 骨骼（{@code client.ThrownTrackRenderer}）。记住来自哪艘船的哪一排
 * （{@code ship} + 排尾格船坞坐标 {@code rowKey}），修理时按这个找回。
 */
public class ThrownTrackEntity extends Entity implements IEntityAdditionalSpawnData, GeoEntity {
	/** 履带板节距 m（= {@link TrackPose#LINK_PITCH} px）。 */
	public static final double SPACING = TrackPose.LINK_PITCH / 16.0;
	public static final int MAX_LINKS = 512;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private boolean heavy;
	private float dirX = 0f, dirZ = 1f;
	private float[] ys = new float[0], pitch = new float[0];
	private long ship, rowKey;

	public ThrownTrackEntity(EntityType<? extends ThrownTrackEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	/** 服务端生成：{@code origin} = 第一块履带板下的地面点，{@code dir} = 链往哪边铺（水平单位向量），{@code heights} = 每块离 origin 高 m。 */
	public static ThrownTrackEntity create(Level level, WheelKind kind, Vec3 origin, double dirX, double dirZ, double[] heights,
			long ship, long rowKey) {
		ThrownTrackEntity e = new ThrownTrackEntity(RadarAddonMod.THROWN_TRACK.get(), level);
		e.heavy = kind == WheelKind.TRACK_HEAVY;
		double l = Math.sqrt(dirX * dirX + dirZ * dirZ);
		e.dirX = (float) (l > 1e-6 ? dirX / l : 0.0);
		e.dirZ = (float) (l > 1e-6 ? dirZ / l : 1.0);
		int n = Math.min(MAX_LINKS, heights.length);
		e.ys = new float[n];
		e.pitch = new float[n];
		for (int k = 0; k < n; k++) e.ys[k] = (float) heights[k];
		e.computePitch();
		e.ship = ship;
		e.rowKey = rowKey;
		e.setPos(origin.x, origin.y, origin.z);
		return e;
	}

	/** 每块按前后两块的高差定俯仰（贴着地形起伏）。 */
	private void computePitch() {
		int n = ys.length;
		for (int k = 0; k < n; k++) {
			int a = Math.max(0, k - 1), b = Math.min(n - 1, k + 1);
			double ds = (b - a) * SPACING;
			pitch[k] = ds > 0 ? (float) Math.atan2(ys[b] - ys[a], ds) : 0f;
		}
	}

	public WheelKind kind() { return heavy ? WheelKind.TRACK_HEAVY : WheelKind.TRACK_LIGHT; }
	public int links() { return ys.length; }
	public float linkY(int k) { return ys[k]; }
	public float linkPitch(int k) { return pitch[k]; }
	public float dirX() { return dirX; }
	public float dirZ() { return dirZ; }
	public long ship() { return ship; }
	public long rowKey() { return rowKey; }

	/** 第 k 块履带板的世界坐标（地面点）。 */
	public Vec3 linkPos(int k) {
		double s = k * SPACING;
		return new Vec3(getX() + dirX * s, getY() + ys[k], getZ() + dirZ * s);
	}

	/** 世界点到这条链（任一块）的最近距离 m。 */
	public double distanceTo(Vec3 p) {
		double best = Double.POSITIVE_INFINITY;
		for (int k = 0; k < ys.length; k += 2) best = Math.min(best, linkPos(k).distanceTo(p));
		if (ys.length > 0) best = Math.min(best, linkPos(ys.length - 1).distanceTo(p));
		return best;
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
		Vec3 end = ys.length > 0 ? linkPos(ys.length - 1) : position();
		return new AABB(position(), end).inflate(1.0);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		heavy = tag.getBoolean("Heavy");
		dirX = tag.getFloat("DirX");
		dirZ = tag.getFloat("DirZ");
		ListTag list = tag.getList("Links", Tag.TAG_FLOAT);
		int n = Math.min(MAX_LINKS, list.size());
		ys = new float[n];
		pitch = new float[n];
		for (int k = 0; k < n; k++) ys[k] = list.getFloat(k);
		computePitch();
		ship = tag.getLong("Ship");
		rowKey = tag.getLong("Row");
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putBoolean("Heavy", heavy);
		tag.putFloat("DirX", dirX);
		tag.putFloat("DirZ", dirZ);
		ListTag list = new ListTag();
		for (float y : ys) list.add(FloatTag.valueOf(y));
		tag.put("Links", list);
		tag.putLong("Ship", ship);
		tag.putLong("Row", rowKey);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeBoolean(heavy);
		buf.writeFloat(dirX);
		buf.writeFloat(dirZ);
		buf.writeVarInt(ys.length);
		for (float y : ys) buf.writeFloat(y);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		heavy = buf.readBoolean();
		dirX = buf.readFloat();
		dirZ = buf.readFloat();
		int n = Math.min(MAX_LINKS, buf.readVarInt());
		ys = new float[n];
		pitch = new float[n];
		for (int k = 0; k < n; k++) ys[k] = buf.readFloat();
		computePitch();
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
