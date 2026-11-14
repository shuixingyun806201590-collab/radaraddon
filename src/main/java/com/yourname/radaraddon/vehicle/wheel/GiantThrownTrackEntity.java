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

import javax.annotation.Nullable;

/**
 * GT-1 R1 甩到地上的巨型履带（新增实体 ID {@code radaraddon:giant_thrown_track}）：断带后车再走 {@link GiantDamage#THROW_AFTER} m，整条从轮子上
 * 掉下来，沿履带方向平铺在部件下面的地上（每块板落到那一处的地面）；扳手接回去时（{@link GiantSprocketBlockEntity#repairTick}，主块
 * {@code RELAY_RANGE} 内）消失，没人管 {@link #LIFE_TICKS} 后自己消失。不动、不受力、不挡路。
 * 每块板 = 销点（横向起边、板外面贴地）的偏移 xyz（相对实体位置，格）；整条一个走向 {@link #yaw}（画面 +z 转到的世界方向）；耐久（null = 全好）给画面压暗用。
 * 画面：{@code client.GiantThrownTrackRenderer}（巨型履带板网格）。
 */
public class GiantThrownTrackEntity extends Entity implements IEntityAdditionalSpawnData {
	public static final int MAX_PLATES = 512;
	public static final int LIFE_TICKS = 20 * 60 * 20;
	private float yaw;
	private float[] px = new float[0], py = new float[0], pz = new float[0];
	@Nullable
	private float[] hp;
	private int age;

	public GiantThrownTrackEntity(EntityType<? extends GiantThrownTrackEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	/** {@code pins} = 每块板销点（世界坐标）；{@code yaw} = atan2(走向 x, 走向 z)；{@code plateHp} 同块数（null = 全好）。 */
	public static GiantThrownTrackEntity create(Level level, Vec3[] pins, float yaw, @Nullable double[] plateHp) {
		GiantThrownTrackEntity e = new GiantThrownTrackEntity(RadarAddonMod.GIANT_THROWN_TRACK.get(), level);
		int n = Math.min(MAX_PLATES, pins.length);
		Vec3 o = n > 0 ? pins[0] : Vec3.ZERO;
		e.setPos(o.x, o.y, o.z);
		e.yaw = yaw;
		e.alloc(n);
		for (int k = 0; k < n; k++) {
			e.px[k] = (float) (pins[k].x - o.x);
			e.py[k] = (float) (pins[k].y - o.y);
			e.pz[k] = (float) (pins[k].z - o.z);
		}
		if (plateHp != null && plateHp.length == n) {
			e.hp = new float[n];
			for (int k = 0; k < n; k++) e.hp[k] = (float) plateHp[k];
		}
		return e;
	}

	private void alloc(int n) {
		px = new float[n];
		py = new float[n];
		pz = new float[n];
	}

	public int plates() { return px.length; }
	public float plateX(int k) { return px[k]; }
	public float plateY(int k) { return py[k]; }
	public float plateZ(int k) { return pz[k]; }
	public float yaw() { return yaw; }

	public float plateHp(int k) {
		return hp != null && k >= 0 && k < hp.length ? hp[k] : (float) TrackDamage.FULL;
	}

	/** 世界点到这条（任一块销点）的最近水平距离 m。 */
	public double distanceTo(Vec3 p) {
		double best = position().distanceTo(p);
		for (int k = 0; k < px.length; k++) {
			double dx = getX() + px[k] - p.x, dy = getY() + py[k] - p.y, dz = getZ() + pz[k] - p.z;
			best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
		}
		return best;
	}

	@Override
	protected void defineSynchedData() {}

	@Override
	public void tick() {
		if (!level().isClientSide && ++age > LIFE_TICKS) discard();
	}

	@Override
	public boolean isPickable() { return false; }

	@Override
	public boolean isPushable() { return false; }

	@Override
	public boolean shouldBeSaved() { return true; }

	@Override
	public AABB getBoundingBoxForCulling() {
		double x0 = getX(), x1 = getX(), y0 = getY(), y1 = getY(), z0 = getZ(), z1 = getZ();
		for (int k = 0; k < px.length; k++) {
			x0 = Math.min(x0, getX() + px[k]);
			x1 = Math.max(x1, getX() + px[k]);
			y0 = Math.min(y0, getY() + py[k]);
			y1 = Math.max(y1, getY() + py[k]);
			z0 = Math.min(z0, getZ() + pz[k]);
			z1 = Math.max(z1, getZ() + pz[k]);
		}
		return new AABB(x0, y0, z0, x1, y1, z1).inflate(4.5);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		yaw = tag.getFloat("Yaw");
		age = tag.getInt("Age");
		ListTag list = tag.getList("Plates", Tag.TAG_FLOAT);
		int n = Math.min(MAX_PLATES, list.size() / 3);
		alloc(n);
		for (int k = 0; k < n; k++) {
			px[k] = list.getFloat(3 * k);
			py[k] = list.getFloat(3 * k + 1);
			pz[k] = list.getFloat(3 * k + 2);
		}
		hp = null;
		if (tag.contains("PlateHp", Tag.TAG_LIST)) {
			ListTag hl = tag.getList("PlateHp", Tag.TAG_FLOAT);
			if (hl.size() == n) {
				hp = new float[n];
				for (int k = 0; k < n; k++) hp[k] = hl.getFloat(k);
			}
		}
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putFloat("Yaw", yaw);
		tag.putInt("Age", age);
		ListTag list = new ListTag();
		for (int k = 0; k < px.length; k++) {
			list.add(FloatTag.valueOf(px[k]));
			list.add(FloatTag.valueOf(py[k]));
			list.add(FloatTag.valueOf(pz[k]));
		}
		tag.put("Plates", list);
		if (hp != null) {
			ListTag hl = new ListTag();
			for (float h : hp) hl.add(FloatTag.valueOf(h));
			tag.put("PlateHp", hl);
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	/** 生成数据：走向、块数、每块 3 个 float（同存档 Plates）、有没有耐久 + 每块耐久。 */
	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeFloat(yaw);
		buf.writeVarInt(px.length);
		for (int k = 0; k < px.length; k++) {
			buf.writeFloat(px[k]);
			buf.writeFloat(py[k]);
			buf.writeFloat(pz[k]);
		}
		buf.writeBoolean(hp != null);
		if (hp != null) for (float h : hp) buf.writeFloat(h);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		yaw = buf.readFloat();
		int n = Math.min(MAX_PLATES, buf.readVarInt());
		alloc(n);
		for (int k = 0; k < n; k++) {
			px[k] = buf.readFloat();
			py[k] = buf.readFloat();
			pz[k] = buf.readFloat();
		}
		hp = null;
		if (buf.readBoolean()) {
			hp = new float[n];
			for (int k = 0; k < n; k++) hp[k] = buf.readFloat();
		}
	}
}
