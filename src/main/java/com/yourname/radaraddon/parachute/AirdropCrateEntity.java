package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * PC-2 / PC-3 airdrop (空投物资箱): a packed chest or barrel - or, under the heavy cluster of three canopies (user 11-12
 * "多做一个物资的伞 大概就是三个伞的"), both halves of a double chest - thrown out (AirdropCrateItem). It falls, the static
 * line pulls the canopy (or the three) once it has dropped the line's length below where it was thrown
 * ({@link #STATIC_DROP}, {@link #CLUSTER_DROP}: the canopies open clear of a hovering helicopter; at most
 * {@link #STATIC_MAX} ticks), it comes down straight (ParachuteMath.stepCargo / stepCluster, the same opening as a
 * jumper's) and, landed, stands there as the chest again with everything in it; the canopies collapse beside it and go.
 * When the line pulled is synced ({@code OPENED}): every client draws the same opening.
 * <ul>
 * <li>The server flies it (no rider); everyone else interpolates the tracked moves. No packets of our own.</li>
 * <li>Where it lands: the payload goes into the first place (here, then one up) where every block of it is free to fill
 * and has the world's own ground under it, or water - a double chest both halves as they stood. Anywhere else - a VS
 * ship's deck (the world under it is air), into lava, a double chest with no room - it stays a crate item, dropped where
 * it stopped, that cannot burn or despawn: nothing it holds is ever lost.</li>
 * <li>It cannot be hurt or pushed while it falls (it flies its own state, a blast's push does not reach it); it saves
 * with its payload (a chunk unloading under it keeps it). A client that first sees it mid-air gets its age in the spawn
 * data, so the canopies are drawn as open as they are, not opening again.</li>
 * </ul>
 * Top-level class.
 */
public class AirdropCrateEntity extends Entity implements IEntityAdditionalSpawnData {

	public static final byte FLYING = 0, LANDED = 1;
	public static final int DEFAULT_COLOR = 0xBFA77A;
	/** The static line: it pulls once the crate is this far under where it was thrown (the cluster's taller streamers: further), or after STATIC_MAX ticks. */
	public static final double STATIC_DROP = 10.0, CLUSTER_DROP = 14.0;
	public static final int STATIC_MAX = 40;
	/** Ticks the collapse takes, and when the entity goes once landed. */
	public static final int COLLAPSE_TICKS = 32, LANDED_LIFE = 44;
	/** Ticks in a row it has not moved: stopped on something (a ship's deck) - landed. */
	static final int STILL_LANDED = 6;
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<BlockState> BLOCK = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.BLOCK_STATE);
	/** A double chest's second half (air: none) and where it stands from the first ((dx + 1) + 3 (dz + 1)). */
	private static final EntityDataAccessor<BlockState> BLOCK2 = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.BLOCK_STATE);
	private static final EntityDataAccessor<Integer> OFFSET = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.INT);
	/** How many canopies: 1, or a cluster of 3. */
	private static final EntityDataAccessor<Byte> CANOPIES = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.BYTE);
	/** The age when the static line pulled (-1: not yet). */
	private static final EntityDataAccessor<Integer> OPENED = SynchedEntityData.defineId(AirdropCrateEntity.class, EntityDataSerializers.INT);

	private int age, stateAge, still;
	private double throwY = Double.NaN;
	/** The server's copy of what it carries (contents included); null once put down. */
	@Nullable
	private AirdropPayload payload;
	@Nullable
	private double[] flight;
	private int lerpSteps;
	private double lerpX, lerpY, lerpZ;

	public AirdropCrateEntity(EntityType<? extends AirdropCrateEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
		blocksBuilding = true;
	}

	/** What it carries. */
	public void carry(AirdropPayload p) {
		payload = p;
		entityData.set(BLOCK, p.state);
		entityData.set(BLOCK2, p.state2 != null ? p.state2 : Blocks.AIR.defaultBlockState());
		entityData.set(OFFSET, (p.dx + 1) + 3 * (p.dz + 1));
		entityData.set(COLOR, p.color);
		entityData.set(CANOPIES, (byte) p.canopies);
	}

	@Override
	protected void defineSynchedData() {
		entityData.define(STATE, FLYING);
		entityData.define(COLOR, DEFAULT_COLOR);
		entityData.define(BLOCK, Blocks.CHEST.defaultBlockState());
		entityData.define(BLOCK2, Blocks.AIR.defaultBlockState());
		entityData.define(OFFSET, 4);
		entityData.define(CANOPIES, (byte) 1);
		entityData.define(OPENED, -1);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (STATE.equals(key)) {
			stateAge = 0;
		}
	}

	public byte state() {
		return entityData.get(STATE);
	}

	public int color() {
		return entityData.get(COLOR);
	}

	public BlockState block() {
		return entityData.get(BLOCK);
	}

	/** A double chest's second half, or null. */
	@Nullable
	public BlockState block2() {
		BlockState s = entityData.get(BLOCK2);
		return s.isAir() ? null : s;
	}

	/** Where the second half stands from the first: {dx, dz}. */
	public int[] offset() {
		int o = entityData.get(OFFSET);
		return new int[] {o % 3 - 1, o / 3 - 1};
	}

	public int canopies() {
		return entityData.get(CANOPIES);
	}

	public int openedAt() {
		return entityData.get(OPENED);
	}

	// ---- tick ----------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		age++;
		stateAge++;
		if (level().isClientSide()) {
			lerp();
			return;
		}
		if (state() == FLYING) {
			fly();
		} else if (stateAge > LANDED_LIFE) {
			discard();
		}
	}

	/** Server: one tick of the fall - free until the static line pulls, then the canopy (or the cluster). */
	private void fly() {
		if (flight == null) {
			Vec3 v = getDeltaMovement();
			flight = ParachuteMath.start(v.x, v.y, v.z, getYRot());
		}
		if (Double.isNaN(throwY)) {
			throwY = getY();
		}
		boolean cluster = canopies() >= RoundShape.CLUSTER;
		if (openedAt() < 0 && (getY() <= throwY - (cluster ? CLUSTER_DROP : STATIC_DROP) || age >= STATIC_MAX)) {
			entityData.set(OPENED, age);
		}
		double ticks = openedAt() < 0 ? -1.0 : age - openedAt();
		if (cluster) {
			ParachuteMath.stepCluster(flight, ticks);
		} else {
			ParachuteMath.stepCargo(flight, ticks);
		}
		Vec3 v = new Vec3(flight[ParachuteMath.VX], flight[ParachuteMath.VY], flight[ParachuteMath.VZ]);
		Vec3 from = position();
		setDeltaMovement(v);
		move(MoverType.SELF, v);
		if (horizontalCollision) {
			flight[ParachuteMath.VX] *= 0.2;
			flight[ParachuteMath.VZ] *= 0.2;
		}
		still = position().distanceToSqr(from) < 1.0E-6 ? still + 1 : 0;
		if (age > 2 && (onGround() || isInWater() || isInLava() || still >= STILL_LANDED)) {
			land();
		}
	}

	/** Server: the chest (both halves) stands where it came down - or, where it cannot, the crate item is left there safe. */
	private void land() {
		Level level = level();
		AirdropPayload p = payload != null ? payload
				: new AirdropPayload(block(), null, block2(), null, offset()[0], offset()[1], color(), canopies());
		BlockPos at = BlockPos.containing(getX(), getY() + 0.2, getZ());
		BlockPos spot = null;
		if (!isInLava()) {
			boolean water = isInWater();
			for (BlockPos q : new BlockPos[] {at, at.above()}) {
				if (p.fits(level, q, b -> water || onWorldGround(b))) {
					spot = q;
					break;
				}
			}
		}
		if (spot != null) {
			p.place(level, spot);
		} else {
			ItemEntity item = new ItemEntity(level, getX(), getY() + 0.3, getZ(), AirdropCrateItem.of(p));
			item.setInvulnerable(true);
			item.setUnlimitedLifetime();
			level.addFreshEntity(item);
		}
		payload = null;
		setDeltaMovement(Vec3.ZERO);
		entityData.set(STATE, LANDED);
		stateAge = 0;
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
	}

	/** The world's own ground right under {@code p} (a ship's deck is not: the world there is air). */
	private boolean onWorldGround(BlockPos p) {
		BlockPos below = p.below();
		return !level().getBlockState(below).getCollisionShape(level(), below).isEmpty();
	}

	private void lerp() {
		if (lerpSteps > 0) {
			setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
			lerpSteps--;
		}
	}

	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
		lerpX = x;
		lerpY = y;
		lerpZ = z;
		lerpSteps = teleport ? 1 : 3;
	}

	// ---- for the renderer ------------------------------------------------------------------------------------------------

	/** Ticks since the static line pulled the canopy, as this client counts (negative: still in free fall). */
	public double deployTicks(float pt) {
		return openedAt() < 0 ? -1.0 : Math.max(0.0, age + pt - openedAt());
	}

	/** 0..1 of the collapse once landed. */
	public double collapse(float pt) {
		return state() == FLYING ? 0.0 : Math.min(1.0, (stateAge + pt) / COLLAPSE_TICKS);
	}

	public int age() {
		return age;
	}

	// ---- no harm, no pushing ---------------------------------------------------------------------------------------------

	@Override
	public boolean hurt(DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return false;
	}

	/** The canopies are far above and wide of the crate's box: not culled by it (a cluster spreads wider and taller). */
	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(7.0, 1.0, 7.0).expandTowards(0.0, 12.0, 0.0);
	}

	// ---- save ------------------------------------------------------------------------------------------------------------

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		if (tag.contains("Payload")) {
			carry(AirdropPayload.read(tag.getCompound("Payload"), level().holderLookup(Registries.BLOCK)));
		}
		entityData.set(STATE, tag.getByte("State"));
		age = tag.getInt("Age");
		entityData.set(OPENED, tag.contains("OpenedAt") ? tag.getInt("OpenedAt") : -1);
		throwY = tag.contains("ThrowY") ? tag.getDouble("ThrowY") : Double.NaN;
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		if (payload != null) {
			CompoundTag p = new CompoundTag();
			payload.write(p);
			tag.put("Payload", p);
		}
		tag.putByte("State", state());
		tag.putInt("Age", age);
		tag.putInt("OpenedAt", openedAt());
		if (!Double.isNaN(throwY)) {
			tag.putDouble("ThrowY", throwY);
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	/** Its age rides in the spawn packet: a client that first sees it mid-air draws the canopy as open as it is. */
	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeVarInt(age);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		age = buf.readVarInt();
	}

	/** Where the canopies' middle is (world), for their light. */
	public BlockPos canopyPos() {
		double up = canopies() >= RoundShape.CLUSTER ? RoundShape.CONFLUENCE + RoundShape.CLUSTER_EXT + RoundShape.SKIRT_Y * RoundShape.CLUSTER_SCALE
				: RoundShape.SKIRT_Y + RoundShape.CROWN * 0.5;
		return BlockPos.containing(getX(), getY() + 1.0 + up, getZ());
	}
}
