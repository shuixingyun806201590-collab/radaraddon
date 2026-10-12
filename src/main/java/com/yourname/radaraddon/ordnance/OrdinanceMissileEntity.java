package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.munition.VlsFlight;
import com.yourname.radaraddon.munitions.EarthPenetratorOps;
import com.yourname.radaraddon.vs2.ShipAimContact;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

/**
 * 一块实体，飞行外形仍是发射前那根钢弹。id 含 missile → RWR / 区块票。
 */
public class OrdinanceMissileEntity extends AbstractArrow implements IEntityAdditionalSpawnData {

	private static final EntityDataAccessor<Integer> DATA_LEN =
			SynchedEntityData.defineId(OrdinanceMissileEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_PACKED =
			SynchedEntityData.defineId(OrdinanceMissileEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_PACKED_HI =
			SynchedEntityData.defineId(OrdinanceMissileEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_ENGINE =
			SynchedEntityData.defineId(OrdinanceMissileEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> DATA_LEGACY =
			SynchedEntityData.defineId(OrdinanceMissileEntity.class, EntityDataSerializers.INT);

	private byte[] layout = new byte[]{
			(byte) OrdinanceKind.MOTOR.ordinal(),
			(byte) OrdinanceKind.CORE.ordinal(),
			(byte) OrdinanceKind.NOSE.ordinal()
	};

	public OrdinanceMissileEntity(EntityType<? extends OrdinanceMissileEntity> type, Level level) {
		super(type, level);
		this.pickup = Pickup.DISALLOWED;
		this.setNoGravity(true);
		this.setSilent(true);
	}

	public OrdinanceMissileEntity(PlayMessages.SpawnEntity packet, Level level) {
		this(com.yourname.radaraddon.RadarAddonMod.ORDINANCE_MISSILE.get(), level);
	}

	public void setLayout(byte[] kinds) {
		if (kinds == null || kinds.length == 0) {
			return;
		}
		this.layout = kinds.clone();
		syncLayout();
	}

	public byte[] layout() {
		return layout;
	}

	public int segmentCount() {
		return layout == null ? 3 : Math.max(1, layout.length);
	}

	private void syncLayout() {
		int packedLo = 0;
		int packedHi = 0;
		int n = Math.min(layout.length, OrdinanceScan.MAX_LEN);
		int lo = Math.min(n, 8);
		for (int i = 0; i < lo; i++) {
			packedLo |= (layout[i] & 0xF) << (i * 4);
		}
		for (int i = 8; i < n; i++) {
			packedHi |= (layout[i] & 0xF) << ((i - 8) * 4);
		}
		this.entityData.set(DATA_LEN, layout.length);
		this.entityData.set(DATA_PACKED, packedLo);
		this.entityData.set(DATA_PACKED_HI, packedHi);
	}

	private void readPacked() {
		int n = MthClamp(this.entityData.get(DATA_LEN), 1, OrdinanceScan.MAX_LEN);
		int packedLo = this.entityData.get(DATA_PACKED);
		int packedHi = this.entityData.get(DATA_PACKED_HI);
		byte[] next = new byte[n];
		int lo = Math.min(n, 8);
		for (int i = 0; i < lo; i++) {
			next[i] = (byte) ((packedLo >> (i * 4)) & 0xF);
		}
		for (int i = 8; i < n; i++) {
			next[i] = (byte) ((packedHi >> ((i - 8) * 4)) & 0xF);
		}
		this.layout = next;
	}

	private static int MthClamp(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		this.entityData.define(DATA_LEN, 3);
		this.entityData.define(DATA_PACKED, packDefault());
		this.entityData.define(DATA_PACKED_HI, 0);
		this.entityData.define(DATA_ENGINE, true);
		this.entityData.define(DATA_LEGACY, 0);
	}

	public void setLegacyMask(int mask) {
		this.entityData.set(DATA_LEGACY, mask);
	}

	public int legacyMask() {
		return this.entityData.get(DATA_LEGACY);
	}

	public boolean legacyAt(int index) {
		if (index < 0 || index > 31) {
			return false;
		}
		return (legacyMask() & (1 << index)) != 0;
	}

	private static int packDefault() {
		return OrdinanceKind.MOTOR.ordinal()
				| (OrdinanceKind.CORE.ordinal() << 4)
				| (OrdinanceKind.NOSE.ordinal() << 8);
	}

	public void setEngineLit(boolean on) {
		if (this.entityData.get(DATA_ENGINE) != on) {
			this.entityData.set(DATA_ENGINE, on);
		}
	}

	public boolean engineLit() {
		return this.entityData.get(DATA_ENGINE);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_LEN.equals(key) || DATA_PACKED.equals(key) || DATA_PACKED_HI.equals(key)) {
			readPacked();
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		int n = segmentCount();
		buf.writeByte(n);
		for (int i = 0; i < n; i++) {
			buf.writeByte(layout[i]);
		}
		buf.writeInt(legacyMask());
		CompoundTag nbt = this.getPersistentData();
		buf.writeDouble(nbt.getDouble(OrdinanceBallisticFlight.NBT_LX));
		buf.writeDouble(nbt.getDouble(OrdinanceBallisticFlight.NBT_LY));
		buf.writeDouble(nbt.getDouble(OrdinanceBallisticFlight.NBT_LZ));
		buf.writeDouble(nbt.getDouble(OrdinanceBallisticFlight.NBT_OX));
		buf.writeDouble(nbt.getDouble(OrdinanceBallisticFlight.NBT_OY));
		buf.writeDouble(nbt.getDouble(OrdinanceBallisticFlight.NBT_OZ));
		buf.writeByte(nbt.getByte(OrdinanceBallisticFlight.NBT_PF));
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		int n = buf.readUnsignedByte();
		n = MthClamp(n, 1, OrdinanceScan.MAX_LEN);
		byte[] next = new byte[n];
		buf.readBytes(next);
		this.layout = next;
		syncLayout();
		if (buf.readableBytes() >= 4) {
			setLegacyMask(buf.readInt());
		}
		if (buf.readableBytes() >= 24) {
			double lx = buf.readDouble();
			double ly = buf.readDouble();
			double lz = buf.readDouble();
			CompoundTag nbt = this.getPersistentData();
			nbt.putDouble(OrdinanceBallisticFlight.NBT_LX, lx);
			nbt.putDouble(OrdinanceBallisticFlight.NBT_LY, ly);
			nbt.putDouble(OrdinanceBallisticFlight.NBT_LZ, lz);
			nbt.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, lx);
			nbt.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, ly);
			nbt.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, lz);
			if (buf.readableBytes() >= 24) {
				nbt.putDouble(OrdinanceBallisticFlight.NBT_OX, buf.readDouble());
				nbt.putDouble(OrdinanceBallisticFlight.NBT_OY, buf.readDouble());
				nbt.putDouble(OrdinanceBallisticFlight.NBT_OZ, buf.readDouble());
			}
			if (buf.readableBytes() >= 1) {
				nbt.putByte(OrdinanceBallisticFlight.NBT_PF, buf.readByte());
			}
			Vec3 launch = new Vec3(lx, ly, lz);
			if (launch.lengthSqr() > 1.0e-8) {
				BreadMissileVsSafety.alignLookToDir(this, launch, true);
			}
		}
	}

	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
		if (this.level() != null && VS2ReflectionHelper.isOfficialShipyardChunk(
				this.level(), Mth.floor(x) >> 4, Mth.floor(z) >> 4)) {
			return;
		}
		this.setPos(x, y, z);
		this.xo = x;
		this.yo = y;
		this.zo = z;
		this.xOld = x;
		this.yOld = y;
		this.zOld = z;
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putByteArray("ord_layout", layout);
		tag.putBoolean("ord_eng", engineLit());
		tag.putInt("ord_look", legacyMask());
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		if (tag.contains("ord_layout")) {
			byte[] raw = tag.getByteArray("ord_layout");
			if (raw.length > 0) {
				this.layout = raw;
				syncLayout();
			}
		}
		if (tag.contains("ord_eng")) {
			setEngineLit(tag.getBoolean("ord_eng"));
		}
		if (tag.contains("ord_look")) {
			setLegacyMask(tag.getInt("ord_look"));
		}
	}

	@Override
	protected ItemStack getPickupItem() {
		return new ItemStack(com.yourname.radaraddon.RadarAddonMod.ORDINANCE_CORE_ITEM.get());
	}

	/** 子类外可读 {@code AbstractArrow.inGround}（protected）。 */
	public boolean stuckInGround() {
		return this.inGround;
	}

	@Override
	protected void checkInsideBlocks() {
		if (this.isNoPhysics() || BreadMissileVsSafety.wantsLaunchNoclip(this)) {
			return;
		}
		super.checkInsideBlocks();
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double dist) {
		return VlsFlight.shouldRenderFar(dist);
	}

	@Override
	public boolean shouldBeSaved() {
		return !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this) && super.shouldBeSaved();
	}

	@Override
	public void tick() {
		this.noCulling = true;
		if (!this.level().isClientSide() && this.level() instanceof ServerLevel sl) {
			Vec3 here = this.position();
			if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(here)) {
				Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(sl, here.x, here.y, here.z);
				if (world != null && !com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(world)) {
					this.setPos(world.x, world.y, world.z);
				}
			}
		}
		if (BreadMissileVsSafety.wantsLaunchNoclip(this)) {
			this.setNoPhysics(true);
		}
		if (this.level().isClientSide()) {
			if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.entityTick(this)) return;
		} else if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this)
				|| (com.yourname.radaraddon.munition.runtime.MunitionRuntime.admissionEnabled(this)
                    && OrdinanceAssembly.eligible(this))) {
			if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.entityTick(this)) return;
		}
		super.tick();
		if (this.level().isClientSide() && this.isAlive() && this.engineLit()) {
			OrdinanceTrail.puff(this);
		}
		if (!this.level().isClientSide() && this.isAlive()) {
			OrdinanceBallisticFlight.tick(this);
			if (this.isAlive() && OrdinanceWarhead.tickPenetrator(this)) {
				OrdinanceBallisticFlight.alignLook(this, this.tickCount <= OrdinanceBallisticFlight.LOOK_RAIL_TICKS);
				return;
			}
			if (this.isAlive() && this.inGround) {
				if (BreadMissileVsSafety.skipLaunchInGround(this)) {
					OrdinanceBallisticFlight.alignLook(this, this.tickCount <= OrdinanceBallisticFlight.LOOK_RAIL_TICKS);
					return;
				}
				if (OrdinanceWarhead.onStuck(this)) {
					return;
				}
				detonate();
				return;
			}
		}
		if (this.isAlive()) {
			OrdinanceBallisticFlight.alignLook(this, this.tickCount <= OrdinanceBallisticFlight.LOOK_RAIL_TICKS);
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, hit.getLocation())) return;
		if (BreadMissileVsSafety.skipLaunchHit(this, hit)) {
			return;
		}
		if (handleTargetShipHit(hit)) {
			return;
		}
		super.onHitEntity(hit);
		if (OrdinanceWarhead.noseOf(this) == OrdinanceKind.NOSE_AP) {
			EarthPenetratorOps.arm(this);
			return;
		}
		detonate();
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, hit.getLocation())) return;
		if (BreadMissileVsSafety.skipLaunchHit(this, hit)) {
			return;
		}
		if (handleTargetShipHit(hit)) {
			return;
		}
		super.onHitBlock(hit);
		if (OrdinanceWarhead.onBlockHit(this, hit)) {
			return;
		}
		detonate();
	}

	public void detonate() {
		if (this.level().isClientSide()) {
			return;
		}
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, this.position())) return;
		OrdinanceWarhead.detonate(this);
	}

	private boolean handleTargetShipHit(HitResult hit) {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this)) {
			com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, hit.getLocation());
			return true;
		}
		if (!(this.level() instanceof ServerLevel sl)) return false;
		long shipId = this.getPersistentData().getLong("target_ship");
		if (shipId == 0L) return false;
		if (ShipAimContact.placeAtDirectContact(sl, this, shipId)) {
			if (OrdinanceWarhead.noseOf(this) == OrdinanceKind.NOSE_AP) {
				EarthPenetratorOps.arm(this);
				BreadMissileVsSafety.clearInGround(this);
			} else {
				detonate();
			}
			return true;
		}
		if (ShipAimContact.isEmptyTargetAabbHit(sl, hit, shipId)) {
			BreadMissileVsSafety.beginAabbPass(this, shipId);
			BreadMissileVsSafety.clearInGround(this);
			return true;
		}
		return false;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return false;
	}
}
