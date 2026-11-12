package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * PC-5: one canopy of a fighter's drag chute, out of a DragChuteBlockEntity on a VS ship: {@link #ROUND} (a ribbon
 * canopy on a long riser, as the J-10's / F-16's) or {@link #CROSS} (a cruciform one on its lines straight from the
 * tail; a pair, {@link #side()} -1 and +1, splayed apart {@link #SPLAY} as the Su-27's). Server: while {@link #OPEN} it
 * rides the pack's block (its exit face, a shipyard position) and pulls the ship through VsPhysics only (DragChuteMath
 * drag at the centre of mass, and its torque about it from the tail - it straightens the aircraft into its track); torn
 * away when opened too fast, released when slow (or on a redstone pulse), it flies free: carried on a little, sinking,
 * coming to rest on the ground and going. Every client draws it (DragCanopyRenderer): attached, on its own render of the
 * ship along the synced trailing direction (sagging when slow, never into the ground the server sees under it); free,
 * at this entity. The state, direction, speed, the ground under it and its resting ground are synced; the ship, the
 * pack, the kind, the side and the age ride in the spawn data. Not saved (a reload loses a chute: the pack is spent).
 * Top-level class.
 */
public class DragCanopyEntity extends Entity implements IEntityAdditionalSpawnData {

	public static final byte OPEN = 0, RELEASED = 1, TORN = 2;
	/** The canopy: a ribbon round one on a riser, or a cruciform one. */
	public static final byte ROUND = 0, CROSS = 1;
	public static final int DEFAULT_COLOR = 0xFFFFFF;
	/** The riser from the tail to the lines' confluence (m): the J-10's / F-16's long one; a cruciform's lines start at the tail. */
	public static final double RISER_ROUND = 5.5, RISER_CROSS = 0.4;
	/** A pair splays apart this much (tan, about 16 deg) - side by side, just touching, as in the Su-27 / Su-30 photos. */
	public static final double SPLAY = 0.29;
	/**
	 * How far up the wake it rides (the photos: a J-10's canopy level with the fin root, a Su-27's pair well over the
	 * tail cone); from the exit to the canopy's middle (m) and its radius there, keeping it off the ground.
	 */
	public static final double RIDE_ROUND = 0.05, RIDE_CROSS = 0.2, REACH_ROUND = 12.5, REACH_CROSS = 7.6, CLEAR_ROUND = 2.3, CLEAR_CROSS = 2.5;
	/** Ticks between the server's looks at the ground under the canopy. */
	static final int FLOOR_EVERY = 4;
	/** Free: ticks to empty out, at rest before it goes, at most free. */
	public static final int EMPTY_TICKS = 20, REST_LIFE = 100, FREE_LIFE = 400;
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.INT);
	/** The way it streams (unit, world): against the velocity. */
	private static final EntityDataAccessor<Float> DIR_X = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DIR_Y = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DIR_Z = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.FLOAT);
	/** The airspeed it fills at (m/s, to a tenth); free, the speed it was let go at (it empties from there). */
	private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.FLOAT);
	/** Free and down: the ground's height (world y), else NaN. */
	private static final EntityDataAccessor<Float> REST_Y = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.FLOAT);
	/** Attached: the ground under the canopy (world y; NaN nothing within reach) - a slow or low one is kept over it. */
	private static final EntityDataAccessor<Float> FLOOR = SynchedEntityData.defineId(DragCanopyEntity.class, EntityDataSerializers.FLOAT);

	private long shipId;
	private BlockPos attach = BlockPos.ZERO;
	private Direction face = Direction.SOUTH;
	private byte kind = ROUND, side;
	private int age, stateAge, slowTicks;
	private Vec3 free = Vec3.ZERO;
	@Nullable
	private Object applier;
	/** Client (r4): what is drawn, eased every frame toward the synced direction, speed and ground (no 20 Hz steps). */
	@Nullable
	private Vec3 drawDir;
	private double drawSpeed = -1.0, drawFloor = Double.NaN, drawTime = -1.0;
	/** Client: time constants (ticks) - the chute swinging after a turn, emptying, the ground under it. */
	static final double EASE_DIR = 2.5, EASE_SPEED = 3.0, EASE_FLOOR = 4.0;

	public DragCanopyEntity(EntityType<? extends DragCanopyEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
		noPhysics = true;
	}

	/** Server: pulled out of the pack at {@code attach} (shipyard) through its {@code face} on {@code ship}: a {@code kind}, on {@code side} (-1, 0, +1). */
	public static DragCanopyEntity deploy(ServerLevel level, Object ship, BlockPos attach, Direction face, int color, byte kind, int side) {
		DragCanopyEntity e = new DragCanopyEntity(ParachuteRegistry.DRAG_CANOPY.get(), level);
		e.shipId = VsPhysics.shipId(ship);
		e.attach = attach.immutable();
		e.face = face;
		e.kind = kind;
		e.side = (byte) Integer.signum(side);
		e.entityData.set(COLOR, color & 0xFFFFFF);
		Vec3 at = exitWorld(ship, attach, face, false);
		Vec3 back = VsPhysics.directionToWorld(ship, Vec3.atLowerCornerOf(face.getNormal()), false);
		if (back != null && back.lengthSqr() > 1.0E-6) {
			e.setDir(e.splayed(ship, back.normalize()));
		}
		e.moveTo(at != null ? at.x : attach.getX() + 0.5, at != null ? at.y : attach.getY() + 0.5, at != null ? at.z : attach.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(e);
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ARMOR_EQUIP_ELYTRA, SoundSource.BLOCKS, 2.0F, 0.6F);
		return e;
	}

	/** The riser before the lines' confluence (m), by kind. */
	public static double riser(byte kind) {
		return kind == CROSS ? RISER_CROSS : RISER_ROUND;
	}

	/**
	 * Where a canopy of {@code kind} streams (unit, world) from an exit at height {@code atY}: along {@code dir}, riding up
	 * the wake, sagging and emptying when slow (DragChuteMath.trail), never into the {@code floor}
	 * (DragChuteMath.overFloor). The server lets it go along this; the client draws it along this.
	 */
	public static Vec3 stream(byte kind, Vec3 dir, double speed, double atY, double floor) {
		boolean cross = kind == CROSS;
		double[] d = DragChuteMath.trail(new double[] {dir.x, dir.y, dir.z}, speed, cross ? RIDE_CROSS : RIDE_ROUND);
		double clear = (cross ? CLEAR_CROSS : CLEAR_ROUND) * (0.4 + 0.6 * DragChuteMath.fill(speed));
		double[] u = DragChuteMath.overFloor(d, atY, floor, cross ? REACH_CROSS : REACH_ROUND, clear);
		return new Vec3(u[0], u[1], u[2]);
	}

	/** The way it streams, {@code back} (unit, world) turned out to its side of a pair - across the aircraft (the pack face's clockwise side). */
	private Vec3 splayed(Object ship, Vec3 back) {
		if (side == 0) {
			return back;
		}
		Vec3 across = VsPhysics.directionToWorld(ship, Vec3.atLowerCornerOf(face.getClockWise().getNormal()), false);
		if (across == null || across.lengthSqr() < 1.0E-6) {
			return back;
		}
		return back.add(across.normalize().scale(side * SPLAY)).normalize();
	}

	/** The middle of the pack's exit face (world): where the riser leaves the aircraft. */
	@Nullable
	public static Vec3 exitWorld(Object ship, BlockPos attach, Direction face, boolean render) {
		return VsPhysics.pointToWorld(ship, Vec3.atCenterOf(attach).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), render);
	}

	@Override
	protected void defineSynchedData() {
		entityData.define(STATE, OPEN);
		entityData.define(COLOR, DEFAULT_COLOR);
		entityData.define(DIR_X, 0.0F);
		entityData.define(DIR_Y, 0.0F);
		entityData.define(DIR_Z, 1.0F);
		entityData.define(SPEED, 0.0F);
		entityData.define(REST_Y, Float.NaN);
		entityData.define(FLOOR, Float.NaN);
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

	public Vec3 dir() {
		return new Vec3(entityData.get(DIR_X), entityData.get(DIR_Y), entityData.get(DIR_Z));
	}

	public float speed() {
		return entityData.get(SPEED);
	}

	/** Free and resting: the ground's height; else NaN. */
	public float restY() {
		return entityData.get(REST_Y);
	}

	/** Attached: the ground under the canopy (world y), NaN none seen. */
	public float floor() {
		return entityData.get(FLOOR);
	}

	public long shipId() {
		return shipId;
	}

	public BlockPos attach() {
		return attach;
	}

	public Direction face() {
		return face;
	}

	public byte kind() {
		return kind;
	}

	public int side() {
		return side;
	}

	public int age() {
		return age;
	}

	public int stateAge() {
		return stateAge;
	}

	/**
	 * Client, once a frame at {@code now} (age + partial tick): eases the drawn direction, speed and ground toward the
	 * synced ones (DragChuteMath.ease), so a turn swings the chute across smoothly and a slowing one sags smoothly.
	 */
	public void easeDrawn(double now) {
		double dt = drawTime < 0.0 ? 0.0 : Math.max(0.0, Math.min(5.0, now - drawTime));
		drawTime = now;
		Vec3 dir = dir();
		if (drawDir == null || dt <= 0.0 && drawSpeed < 0.0) {
			drawDir = dir;
			drawSpeed = speed();
			drawFloor = floor();
			return;
		}
		Vec3 d = drawDir.lerp(dir, DragChuteMath.ease(dt, EASE_DIR));
		drawDir = d.lengthSqr() > 1.0E-8 ? d.normalize() : dir;
		drawSpeed += (speed() - drawSpeed) * DragChuteMath.ease(dt, EASE_SPEED);
		double f = floor();
		drawFloor = Double.isNaN(f) || Double.isNaN(drawFloor) ? f : drawFloor + (f - drawFloor) * DragChuteMath.ease(dt, EASE_FLOOR);
	}

	/** Client: the eased direction (unit), speed and ground ({@link #easeDrawn} first). */
	public Vec3 drawDir() {
		return drawDir != null ? drawDir : dir();
	}

	public double drawSpeed() {
		return drawSpeed >= 0.0 ? drawSpeed : speed();
	}

	public double drawFloor() {
		return drawTime >= 0.0 ? drawFloor : floor();
	}

	private void setDir(Vec3 d) {
		entityData.set(DIR_X, (float) d.x);
		entityData.set(DIR_Y, (float) d.y);
		entityData.set(DIR_Z, (float) d.z);
	}

	// ---- tick ----------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		age++;
		stateAge++;
		if (level().isClientSide() || !VsPhysics.isLiveLevel(level())) {
			return;
		}
		if (state() != OPEN) {
			flyFree();
			return;
		}
		Object ship = VsPhysics.shipAt(level(), attach);
		if (ship == null || VsPhysics.shipId(ship) != shipId || !(level().getBlockEntity(attach) instanceof DragChuteBlockEntity)) {
			let(RELEASED, Vec3.ZERO);                                       // the pack or its aircraft is gone
			return;
		}
		Vec3 at = exitWorld(ship, attach, face, false);
		if (at != null) {
			setPos(at.x, at.y, at.z);
		}
		pull(ship);
	}

	/** Server: one tick of the open chute on the aircraft. */
	private void pull(Object ship) {
		Vec3 v = VsPhysics.linearVelocity(ship);
		double speed = v.length();
		if (DragChuteMath.tears(speed, age)) {
			level().playSound(null, getX(), getY(), getZ(), SoundEvents.SHIELD_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
			let(TORN, v.scale(DragChuteMath.DT));
			return;
		}
		double mass = VsPhysics.inertiaMass(ship);
		double[] f = DragChuteMath.drag(new double[] {v.x, v.y, v.z}, mass, DragChuteMath.open(age));
		if (applier == null) {
			applier = VsPhysics.attachApplier(ship);
		}
		VsPhysics.wake(ship);                                               // vs-physics rule: wake, then push
		VsPhysics.applyForce(ship, applier, new Vec3(f[0], f[1], f[2]));
		Vec3 com = VsPhysics.worldPos(ship);
		if (com != null) {
			double[] tau = DragChuteMath.torque(new double[] {getX() - com.x, getY() - com.y, getZ() - com.z}, f);
			VsPhysics.applyTorque(ship, applier, new Vec3(tau[0], tau[1], tau[2]));
		}
		if (speed > 0.5) {
			setDir(splayed(ship, v.scale(-1.0 / speed)));
		}
		entityData.set(SPEED, Math.round(speed * 10.0) / 10.0F);
		if (age % FLOOR_EVERY == 0) {
			probeFloor();
		}
		slowTicks = speed < DragChuteMath.V_RELEASE && age > DragChuteMath.FULL_TICKS ? slowTicks + 1 : 0;
		if (DragChuteMath.release(slowTicks)) {
			level().playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.5F, 1.2F);
			let(RELEASED, v.scale(DragChuteMath.DT));
		}
	}

	/** Server: the ground under the canopy's middle (skipping its own aircraft), for keeping a slow one off it. */
	private void probeFloor() {
		Vec3 mid = position().add(dir().scale(kind == CROSS ? REACH_CROSS : REACH_ROUND));
		WorldShipRayHit hit = WorldShipRayClip.clip(level(), mid.add(0.0, 2.0, 0.0), mid.add(0.0, -40.0, 0.0), shipId);
		entityData.set(FLOOR, hit == null || hit.miss() ? Float.NaN : (float) hit.location().y);
	}

	/** Server, a redstone pulse on the pack: jettison it now. */
	void jettison() {
		if (state() == OPEN) {
			Object ship = VsPhysics.shipAt(level(), attach);
			level().playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.5F, 1.2F);
			let(RELEASED, ship == null ? Vec3.ZERO : VsPhysics.linearVelocity(ship).scale(DragChuteMath.DT));
		}
	}

	/**
	 * Let go (released or torn): from the lines' confluence where it was drawn (its sag and all: {@link #stream}),
	 * carried on at {@code vel} (blocks a tick); the speed it filled at stays (the client empties it from there); the pack
	 * is spent.
	 */
	private void let(byte state, Vec3 vel) {
		Vec3 d = stream(kind, dir(), speed(), getY(), floor());
		Vec3 conf = position().add(d.scale(riser(kind)));
		setPos(conf.x, conf.y, conf.z);
		setDir(d);
		free = vel;
		entityData.set(STATE, state);
		stateAge = 0;
		if (level().getBlockEntity(attach) instanceof DragChuteBlockEntity be) {
			be.spent();
		}
	}

	/** Server, free: drags itself to a stop in a few blocks, sinks, comes to rest on the ground, then goes. */
	private void flyFree() {
		if (!Float.isNaN(restY())) {
			if (stateAge > REST_LIFE + EMPTY_TICKS || age > FREE_LIFE + REST_LIFE) {
				discard();
			}
			return;
		}
		Vec3 from = position(), to = from.add(free.x, Math.min(free.y, 0.0) - 0.3, free.z);
		WorldShipRayHit hit = WorldShipRayClip.clip(level(), from, to, 0L);
		if (hit != null && !hit.miss()) {
			setPos(hit.location().x, hit.location().y + 0.05, hit.location().z);
			entityData.set(REST_Y, (float) hit.location().y);
			stateAge = 0;
			return;
		}
		setPos(from.x + free.x, from.y + free.y, from.z + free.z);
		double h = Math.hypot(free.x, free.z);
		Vec3 d = dir(), level = new Vec3(d.x, 0.0, d.z);                // a pair keeps its splay: they come down side by side
		if (level.lengthSqr() < 1.0E-4 && h > 0.02) {
			level = new Vec3(-free.x / h, 0.0, -free.z / h);
		}
		if (level.lengthSqr() > 1.0E-6) {
			setDir(d.lerp(level.normalize(), 0.15).normalize());          // it settles level as it drifts down
		}
		free = new Vec3(free.x * 0.85, Math.max(free.y - 0.03, -0.25), free.z * 0.85);
		if (age > FREE_LIFE) {
			discard();
		}
	}

	// ---- an entity of looks only ---------------------------------------------------------------------------------------

	@Override
	public boolean hurt(DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	/** Transient: a reload does not keep it (the pack counts as spent). */
	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	/** The canopy streams well behind: never culled by the entity's own small box. */
	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(24.0, 12.0, 24.0);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	/** The ship, the pack, its face, the kind, the side and the age ride in the spawn packet: every client draws it on the same ship, as open as it is. */
	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeLong(shipId);
		buf.writeBlockPos(attach);
		buf.writeByte(face.get3DDataValue());
		buf.writeByte(kind);
		buf.writeByte(side);
		buf.writeVarInt(age);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		shipId = buf.readLong();
		attach = buf.readBlockPos();
		face = Direction.from3DDataValue(buf.readByte());
		kind = buf.readByte();
		side = buf.readByte();
		age = buf.readVarInt();
	}
}
