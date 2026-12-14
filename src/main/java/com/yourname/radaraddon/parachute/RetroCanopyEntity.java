package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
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
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * PC-4 a tank's parachute-and-retro-rocket landing (RetroMath): the canopy cluster, the rocket pack on its risers and
 * the ground probes, deployed by a RetroChuteBlockEntity on a VS ship. The server does the work: each tick it finds the
 * ship by the pack's own block ({@link #attach}, a shipyard position), stays on it, and pulls the ship through
 * VsPhysics only (drag, the righting torque, the rockets' thrust - the project's one way to push a ship, the same on a
 * dedicated server as in single player); the probes are a ray under the ship's hull (WorldShipRayClip, the ground or
 * another ship). Every client draws the cluster on its own render of the ship (RetroCanopyRenderer), so the canopies
 * never trail the tank; the state and the touchdown height are synced, the ship and the age ride in the spawn data.
 * No packets of our own. Transient (not saved): the block entity respawns it, open, if a reload loses it mid-air.
 * <ul>
 * <li>{@link #OPEN}: opening, then the steady sink; the probes hang out.</li>
 * <li>{@link #FIRING}: the rockets push (RetroExhaust: the bread arsenal's rocket flame and smoke at the pack, its smoke
 * blown off the ground); back to OPEN while they idle.</li>
 * <li>{@link #BRAKED}: stopped sinking (or out of fuel), settling the last bit.</li>
 * <li>{@link #CUT}: down - the canopies are let go and collapse round the tank; the pack's block is spent.</li>
 * </ul>
 * Top-level class.
 */
public class RetroCanopyEntity extends Entity implements IEntityAdditionalSpawnData {

	public static final byte OPEN = 0, FIRING = 1, BRAKED = 2, CUT = 3;
	public static final int DEFAULT_COLOR = 0x5A6640;
	/**
	 * The canopies' size against a single round one; how high over the pack's block the rocket pack hangs at the risers'
	 * confluence (m) - well clear of the tank, its jets spent before they reach it (user 11-12 "反推装置离坦克太近了"); the
	 * long slings from there to the hull's corners; RAISE: how much higher the whole cluster is drawn than over a crate.
	 */
	public static final double SCALE = 1.6, LIFT = 10.0, RAISE = LIFT - RoundShape.CONFLUENCE * SCALE;
	/** Ticks the collapse takes once cut, and when the entity goes. */
	public static final int COLLAPSE_TICKS = 40, CUT_LIFE = 70;
	/** Burnt out and this low (m): at most BRAKED_MAX ticks before the canopies are let go anyway. */
	static final int BRAKED_MAX = 40;
	static final double BRAKED_LOW = 2.0;
	/** Client: how often the slings' ends are looked for again (ticks), how far in along the diagonal (columns). */
	static final int LIFT_REFRESH = 20, LIFT_INSET = 2;
	/** How far down the probes look (m); how far apart two packs on one ship may be and still share it. */
	static final double PROBE_RANGE = 128.0, SHARE_RANGE = 48.0;
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(RetroCanopyEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(RetroCanopyEntity.class, EntityDataSerializers.INT);
	/** Where the ground was under the confluence when cut (world y): the canopies lie down there. */
	private static final EntityDataAccessor<Float> GROUND_Y = SynchedEntityData.defineId(RetroCanopyEntity.class, EntityDataSerializers.FLOAT);
	/** While the rockets push: their thrust over the weight (0..), so the clients' exhaust grows as they take the weight over. */
	private static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(RetroCanopyEntity.class, EntityDataSerializers.FLOAT);

	private long shipId;
	private BlockPos attach = BlockPos.ZERO;
	private int age, stateAge, burn, touchTicks;
	/** Client: the slings' ends on the hull (shipyard, one a corner), refreshed every LIFT_REFRESH ticks; null until found. */
	@Nullable
	private Vec3[] lift;
	/** Client: the rockets have just lit (the state synced to FIRING): the ignition burst on the next tick. */
	private boolean flash;
	@Nullable
	private Object applier;

	public RetroCanopyEntity(EntityType<? extends RetroCanopyEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
		noPhysics = true;
	}

	/** Server: deploy over the pack's block {@code attach} on {@code ship}, {@code age} ticks already open (0: just pulled). */
	public static RetroCanopyEntity deploy(ServerLevel level, Object ship, BlockPos attach, int color, int age) {
		RetroCanopyEntity e = new RetroCanopyEntity(ParachuteRegistry.RETRO_CANOPY.get(), level);
		e.shipId = VsPhysics.shipId(ship);
		e.attach = attach.immutable();
		e.age = age;
		e.entityData.set(COLOR, color & 0xFFFFFF);
		Vec3 at = attachWorld(ship, attach, false);
		e.moveTo(at != null ? at.x : attach.getX() + 0.5, at != null ? at.y : attach.getY() + 1.0, at != null ? at.z : attach.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(e);
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.BLOCKS, 2.0F, 0.5F);
		return e;
	}

	/** The pack's top (world): where the risers come from. */
	@Nullable
	public static Vec3 attachWorld(Object ship, BlockPos attach, boolean render) {
		return VsPhysics.pointToWorld(ship, Vec3.atCenterOf(attach).add(0.0, 0.5, 0.0), render);
	}

	/**
	 * The air under the ship (m): a probe ray from under the middle of its hull straight down to the ground, another ship
	 * (a deck) or a water surface (the rockets brake onto the water, not the sea bed), {@link #PROBE_RANGE} when nothing is near.
	 */
	public static double airBelow(Level level, Object ship) {
		AABB b = VsPhysics.worldBounds(ship);
		if (b == null) {
			return PROBE_RANGE;
		}
		Vec3 from = new Vec3((b.minX + b.maxX) * 0.5, b.minY - 0.05, (b.minZ + b.maxZ) * 0.5), to = from.subtract(0.0, PROBE_RANGE, 0.0);
		WorldShipRayHit hit = WorldShipRayClip.clip(level, from, to, VsPhysics.shipId(ship));
		double h = hit == null || hit.miss() ? PROBE_RANGE : from.y - hit.location().y + 0.05;
		BlockHitResult water = WorldShipRayClip.clipFluid(level, from, to);
		if (water != null && water.getType() != HitResult.Type.MISS) {
			h = Math.min(h, from.y - water.getLocation().y + 0.05);
		}
		return h;
	}

	@Override
	protected void defineSynchedData() {
		entityData.define(STATE, OPEN);
		entityData.define(COLOR, DEFAULT_COLOR);
		entityData.define(GROUND_Y, 0.0F);
		entityData.define(THROTTLE, 0.0F);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (STATE.equals(key)) {
			stateAge = 0;
			if (level().isClientSide() && state() == FIRING) {
				flash = true;
			}
		}
	}

	public byte state() {
		return entityData.get(STATE);
	}

	public int color() {
		return entityData.get(COLOR);
	}

	public float groundY() {
		return entityData.get(GROUND_Y);
	}

	/** The rockets' thrust over the weight while they push (synced, rounded to a twentieth). */
	public float throttle() {
		return entityData.get(THROTTLE);
	}

	public long shipId() {
		return shipId;
	}

	public BlockPos attach() {
		return attach;
	}

	private void setState(byte s) {
		if (state() != s) {
			entityData.set(STATE, s);
			stateAge = 0;
		}
	}

	// ---- tick ----------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		age++;
		stateAge++;
		if (level().isClientSide()) {
			if (lift == null || tickCount % LIFT_REFRESH == 0) {
				lift = findLift();
			}
			if (state() == FIRING) {
				if (flash) {
					flash = false;
					RetroExhaust.flash(this);                               // ignition: a burst, smoke pushed out all round
				}
				RetroExhaust.tick(this);                                    // flame cones, smoke column, ground dust (bread frames)
			}
			return;
		}
		if (!VsPhysics.isLiveLevel(level())) {
			return;
		}
        if ((tickCount & 3) == 1 || stateAge == 1) RetroViewPacket.broadcast(this);
		if (state() == CUT) {
			if (stateAge > CUT_LIFE) {
				discard();
			}
			return;
		}
		Object ship = VsPhysics.shipAt(level(), attach);
        if (ship == null) ship = VsPhysics.loadedShipById(level(),shipId);
		Level yard = VsPhysics.shipLevel(level(),ship);
		if (ship == null || VsPhysics.shipId(VsPhysics.shipAt(yard,attach)) != shipId || !(yard.getBlockEntity(attach) instanceof RetroChuteBlockEntity)) {
			cut(getY());                                                    // the pack or its ship is gone: let go
			return;
		}
		Vec3 at = attachWorld(ship, attach, false);
		if (at != null) {
			setPos(at.x, at.y, at.z);
		}
		pull(ship);
	}

	/**
	 * Server: one tick of the canopies (and the rockets) on the ship. Several packs on one ship each take their share of
	 * its mass (RetroMath's laws are linear in it): together they sink at {@code sink(mass / packs)} and brake it exactly once.
	 */
	private void pull(Object ship) {
		int packs = Math.max(1, level().getEntitiesOfClass(RetroCanopyEntity.class, getBoundingBox().inflate(SHARE_RANGE),
				c -> c.shipId == shipId && c.state() != CUT).size());
		double mass = VsPhysics.inertiaMass(ship) / packs;
		Vec3 v = VsPhysics.linearVelocity(ship);
		double height = airBelow(level(), ship);
		AABB hull = VsPhysics.worldBounds(ship);
		double groundY = (hull != null ? hull.minY : getY()) - height;     // the ground under the hull
		double open = RetroMath.open(age);
		double[] drag = RetroMath.drag(new double[] {v.x, v.y, v.z}, mass, open);
		// the rockets: lit by the time left to the ground at its own sink (RetroMath.rocket), idle while the canopies brake
		// enough, out for good once it stops sinking or the fuel (BURN_TICKS of thrust) is gone
		byte st = state();
		double thrust = st != BRAKED && age > RetroMath.BAG_TICKS ? RetroMath.rocket(mass, v.y, height, drag[1]) : 0.0;
		if (thrust > 0.0) {
			if (st != FIRING) {
				setState(FIRING);
				st = FIRING;
				level().playSound(null, getX(), getY() + LIFT, getZ(), MianbaosModernwarfareModSounds.MISSILELAUNCH.get(), SoundSource.BLOCKS, 4.0F, 0.6F);
			}
			entityData.set(GROUND_Y, (float) groundY);                     // the clients' dust (RetroExhaust)
			entityData.set(THROTTLE, Math.round(thrust / (mass * RetroMath.G) * 20.0) / 20.0F);
			if (++burn > RetroMath.BURN_TICKS) {
				setState(BRAKED);
				st = BRAKED;
			}
		} else if (st == FIRING) {
			st = burn > 0 && v.y >= -RetroMath.STOP_SPEED ? BRAKED : OPEN;  // stopped: out; else idle until the lead again
			setState(st);
		}
		if (applier == null) {
			applier = VsPhysics.attachApplier(ship);
		}
		VsPhysics.wake(ship);                                               // vs-physics rule: wake, then push
		VsPhysics.applyForce(ship, applier, new Vec3(drag[0], drag[1] + thrust, drag[2]));
		Vec3 up = VsPhysics.directionToWorld(ship, new Vec3(0.0, 1.0, 0.0), false);
		AABB box = VsPhysics.localBounds(ship);
		if (up != null && box != null) {
			Vec3 w = VsPhysics.angularVelocity(ship);
			double inertia = RetroMath.inertia(mass, box.getXsize(), box.getYsize(), box.getZsize());
			up = up.normalize();
			double[] tau = RetroMath.upright(new double[] {up.x, up.y, up.z}, new double[] {w.x, w.y, w.z}, inertia);
			VsPhysics.applyTorque(ship, applier, new Vec3(tau[0], tau[1], tau[2]).scale(open));
		}
		// down (resting on the ground a moment, not passing near it); or burnt out and as good as down (never cut away in
		// the air: burnt out high, it sinks on under the canopies)
		touchTicks = RetroMath.touched(height, v.y) ? touchTicks + 1 : 0;
		if (touchTicks >= RetroMath.TOUCH_TICKS && age > RetroMath.DEPLOY_TICKS || st == BRAKED && stateAge > BRAKED_MAX && height < BRAKED_LOW) {
			cut(groundY);
		}
	}

	/** Down (or lost): let the canopies go where they are, their ground at {@code groundY}; the pack is spent. */
	private void cut(double groundY) {
		if (state() == CUT) {
			return;
		}
		entityData.set(GROUND_Y, (float) groundY);
		setState(CUT);
		Object ship = VsPhysics.shipAt(level(),attach);
        if (ship == null) ship = VsPhysics.loadedShipById(level(),shipId);
		if (ship != null && VsPhysics.shipId(ship)==shipId && VsPhysics.shipLevel(level(),ship).getBlockEntity(attach) instanceof RetroChuteBlockEntity be) {
			be.spent();
		}
		level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
	}

	// ---- for the renderer ------------------------------------------------------------------------------------------------

	/** Client: the slings' ends on the hull (shipyard; [i]: corner sx = i & 2 ? max : min, sz = i & 1 ? max : min), or null. */
	@Nullable
	public Vec3[] liftPoints() {
		return lift;
	}

	/** Client tick, now and then: the hull's lifting points at its four corners. */
	@Nullable
	private Vec3[] findLift() {
		Object ship = VsPhysics.isLiveLevel(level()) ? VsPhysics.shipAt(level(), attach) : null;
		AABB box = ship == null || VsPhysics.shipId(ship) != shipId ? null : VsPhysics.localBounds(ship);
		if (box == null) {
			return null;
		}
		Vec3[] out = new Vec3[4];
		for (int i = 0; i < 4; i++) {
			out[i] = liftPoint(level(), box, (i & 2) == 0 ? 1 : -1, (i & 1) == 0 ? 1 : -1);
		}
		return out;
	}

	/**
	 * Shipyard: the top outer corner of the highest block near one corner of the hull's box ({@code sx, sz}: inward) - the
	 * corner column, or, the corner cut away, a column or two in along the diagonal; the box's corner if none. A column
	 * whose chunk is not loaded counts as air (PERF-4: reads never load a chunk).
	 */
	static Vec3 liftPoint(Level level, AABB box, int sx, int sz) {
		int x0 = sx > 0 ? Mth.floor(box.minX) : Mth.floor(box.maxX) - 1, z0 = sz > 0 ? Mth.floor(box.minZ) : Mth.floor(box.maxZ) - 1;
		int top = Mth.floor(box.maxY) - 1, bottom = Mth.floor(box.minY);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int in = 0; in <= LIFT_INSET; in++) {
			int x = x0 + sx * in, z = z0 + sz * in;
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			for (int y = top; y >= bottom; y--) {
				if (!level.getBlockState(p.set(x, y, z)).isAir()) {
					return new Vec3(x + 0.5 - sx * 0.4, y + 1.0, z + 0.5 - sz * 0.4);
				}
			}
		}
		return new Vec3(sx > 0 ? box.minX : box.maxX, box.maxY, sz > 0 ? box.minZ : box.maxZ);
	}

	/** Ticks since the pull. */
	public double deployTicks(float pt) {
		return age + pt;
	}

	/** 0..1 of the collapse once cut. */
	public double collapse(float pt) {
		return state() == CUT ? Math.min(1.0, (stateAge + pt) / COLLAPSE_TICKS) : 0.0;
	}

	/** Ticks the rockets have burnt (client: since it saw them light). */
	public int stateAge() {
		return stateAge;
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

	/** Transient: a reload does not keep it (the pack's block entity respawns it open if the tank is still in the air). */
	@Override
	public boolean shouldBeSaved() {
		return false;
	}

    @Override public boolean shouldRenderAtSqrDistance(double sq) {
        return sq <= RetroViewPacket.RANGE_SQ;
    }

	/** The cluster towers over the tank: never culled by the entity's own small box. */
	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(14.0, 4.0, 14.0).expandTowards(0.0, 40.0, 0.0);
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

	/** The ship, the pack's block and the age ride in the spawn packet: every client draws it on the same ship, as open as it is. */
	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeLong(shipId);
		buf.writeBlockPos(attach);
		buf.writeVarInt(age);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		shipId = buf.readLong();
		attach = buf.readBlockPos();
		age = buf.readVarInt();
	}
}
