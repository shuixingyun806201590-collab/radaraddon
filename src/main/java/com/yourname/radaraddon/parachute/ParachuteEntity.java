package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * PC-1 / PC-2: an open canopy ridden by the jumper - the square paraglider (kind {@link #GLIDER}, 滑翔伞) or the round
 * paratrooper parachute (kind {@link #ROUND}, 降落伞; user 11-11 "这是滑翔伞"). A vehicle like vanilla's boat, so the multiplayer
 * path is vanilla's: the controlling client flies it ({@link ParachuteMath} with the rider's keys) and sends the vehicle
 * moves (ServerboundMoveVehiclePacket, sent by LocalPlayer for a vehicle it controls), the server checks the moves and
 * tracks it to every other client, which interpolates ({@link #lerpTo}). No packets of our own.
 * <ul>
 * <li>No vanilla gravity ({@code setNoGravity}): the canopy's sink is its own, and the server's "vehicle floating"
 * kick never counts a no-gravity vehicle.</li>
 * <li>Landing is the server's: ground (a collision probe just under it - vanilla's onGround is not kept for a vehicle
 * the client moves: a move that only reaches the ground, or none, reads "in the air"), water or lava ejects the rider
 * (fall reset; a touchdown sink over ParachuteMath.HARD_LANDING hurts), then the canopy collapses (state
 * {@link #LANDED}) and goes; a client that has stopped moving it ({@link #STILL_LANDED}: on a VS deck the probe does
 * not see) has landed too. The sink is taken from the client's own moves as the server applies them
 * ({@link #move}, MoverType.PLAYER, from ServerboundMoveVehiclePacket - before the entity's tick, so its tick would see
 * no drop at all). Its own fall damage is never handed to the rider.</li>
 * <li>Cut away: holding sneak for {@link #CUT_HOLD} ticks (ParachuteEvents lets vanilla's sneak-dismount through then);
 * the canopy, rider gone, collapses as it drifts off ({@link #CUT}).</li>
 * </ul>
 * Every client draws the opening from its own count of ticks since the pull ({@link #deployTicks}; the age rides in the
 * spawn data, so a client that first sees it mid-air does not see it open again), the bank
 * from the heading's rate (the controlling client: its own; others: from the interpolated heading). Top-level class.
 */
public class ParachuteEntity extends Entity implements IEntityAdditionalSpawnData {

	public static final byte FLYING = 0, LANDED = 1, CUT = 2;
	/** Canopy kinds: the square ram-air paraglider, the round paratrooper canopy. */
	public static final byte GLIDER = 0, ROUND = 1;
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(ParachuteEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(ParachuteEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(ParachuteEntity.class, EntityDataSerializers.INT);
	/** Ticks of held sneak that cut the canopy away. */
	public static final int CUT_HOLD = 20;
	/** Ticks the collapse takes on the ground / cut away (the renderer's 0..1), and when the entity goes. */
	public static final int COLLAPSE_TICKS = 32, LANDED_LIFE = 44, CUT_LIFE = 70;
	public static final int DEFAULT_COLOR = 0x5A6640;

	private int age, stateAge;
	// Server-local handoff from EscapeSeat. A canopy can stop ticking while its column loads.
	private int ejectedPilotId;
	private long ejectionUntil = Long.MIN_VALUE;
	@Nullable
	private double[] flight;
	private float bank, prevBank, pitch, prevPitch;
	private int lerpSteps;
	private double lerpX, lerpY, lerpZ;
	private float lerpYaw;
	private long cutFirst = Long.MIN_VALUE, cutLast = Long.MIN_VALUE;
	/** PC-6: opened by the static line with sneak held - no cut-away until sneak has been let go once (Fable r1 #8). */
	private boolean cutHeld;
	/** PC-6: when that hold started (game time) - gaps in the first CUT_GRACE ticks are the round trip, not a release (Fable code r1 #1). */
	private long cutHeldFrom;
	/** PC-6, server: the rider of the last tick (a cut-away cools his pack down: no new canopy at once, Fable code r1 #2). */
	@Nullable
	private java.util.UUID serverRider;
	public static final int CUT_GRACE = 20;
	/** PC-6, client: the canopy's smoothed velocity (blocks a tick, for RoundShape.trail); the last rider and when (the landing roll). */
	private double trailX, trailY, trailZ;
	@Nullable
	private java.util.UUID lastRider;
	private int lastRiderTick;
	/** PC-7, client: the last rider was a player (only a player rolls on landing: LandingRoll is cleared by drawing him). */
	private boolean lastRiderPlayer;
	/** PC-7, server: the jump's ParachuteLandEvent is posted (at most once a canopy). */
	private boolean ended;
	private double sink0, sink1, sink2, moveSink;
	private int stillMoves;
	/** How far under the parachute the server probes for ground. */
	static final double GROUND_PROBE = 0.08;
	/**
	 * Moves in a row the rider's client sent without moving: it has stopped on something the probe cannot see (a VS
	 * ship's deck - the server's block collision does not see ships). A flying canopy always sinks; a lagging client
	 * sends no moves at all, which does not count.
	 */
	static final int STILL_LANDED = 6;
	/**
	 * The rider's client moves the canopy to the jumper at most this far: the server takes a vehicle move of more than
	 * 10 blocks as "moved too quickly" and puts it back (not for a single player's own server - the cap holds there too,
	 * the same everywhere); 6 plus a tick of terminal-speed flight stays under it. A longer lag shows as a short lift.
	 */
	static final double SNAP_MAX = 6.0;

	public ParachuteEntity(EntityType<? extends ParachuteEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
		blocksBuilding = false;
	}

	/**
	 * Server: the jumper pulls the canopy - spawned on them with their heading, and ridden. The rider's client moves it
	 * from where the jumper really is, at their real speed ({@link #fly}).
	 */
	public static ParachuteEntity deploy(Level level, LivingEntity jumper, int color, byte kind) {
		ParachuteEntity e = new ParachuteEntity(ParachuteRegistry.PARACHUTE.get(), level);
		e.moveTo(jumper.getX(), jumper.getY(), jumper.getZ(), jumper.getYRot(), 0.0F);
		e.setDeltaMovement(jumper.getDeltaMovement());
		e.entityData.set(COLOR, color & 0xFFFFFF);
		e.entityData.set(KIND, kind == ROUND ? ROUND : GLIDER);
		level.addFreshEntity(e);
		jumper.startRiding(e, true);
		level.playSound(null, jumper.getX(), jumper.getY(), jumper.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F, 0.8F);
		return e;
	}

	public void markEjection(Player pilot) {
		if (age == 0 && pilot.getVehicle() == this && getFirstPassenger() == pilot) {
			ejectedPilotId = pilot.getId();
			ejectionUntil = level().getGameTime() + ParachuteMath.DEPLOY_TICKS;
		}
	}

	public boolean openingAfterEjection(Player pilot) {
		return level().getGameTime() < ejectionUntil && age < ParachuteMath.DEPLOY_TICKS
				&& state() == FLYING && !isRemoved() && pilot.isAlive() && pilot.level() == level()
				&& pilot.getId() == ejectedPilotId && pilot.getVehicle() == this && getFirstPassenger() == pilot
				&& distanceToSqr(pilot) < 36;
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		ejectionUntil = Long.MIN_VALUE;
	}

	@Override
	protected void defineSynchedData() {
		entityData.define(STATE, FLYING);
		entityData.define(COLOR, DEFAULT_COLOR);
		entityData.define(KIND, GLIDER);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (STATE.equals(key)) {
			stateAge = 0;
			// PC-6: a paratrooper's touchdown (not a cut-away, not into water): his landing roll, seen by every client
			if (level().isClientSide() && state() == LANDED && kind() == ROUND && lastRider != null && lastRiderPlayer
					&& tickCount - lastRiderTick <= 5 && !isInWater()) {
				java.util.UUID who = lastRider;
				long now = level().getGameTime();
				DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.LandingRoll.start(who, now));
			}
		}
	}

	public byte state() {
		return entityData.get(STATE);
	}

	public int color() {
		return entityData.get(COLOR);
	}

	public byte kind() {
		return entityData.get(KIND);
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
		prevBank = bank;
		prevPitch = pitch;
		resetFallDistance();
		byte st = state();
		if (st == FLYING) {
			if (isControlledByLocalInstance() && getControllingPassenger() != null) {
				fly();
			} else if (!level().isClientSide() && mobRider() != null) {
				fly();                                   // PC-7: an NPC does not steer - the server flies his canopy
			} else if (level().isClientSide()) {
				lerp();
				// others see the bank from the heading's change
				bank += (float) ((ParachuteMath.bank(Mth.wrapDegrees(getYRot() - yRotO)) - bank) * 0.2);
			}
			if (!level().isClientSide()) {
				serverFlying();
			}
		} else {
			if (isControlledByLocalInstance()) {
				collapseDrift(st);
			} else if (level().isClientSide()) {
				lerp();
			}
			bank *= 0.9F;
			if (!level().isClientSide() && stateAge > (st == LANDED ? LANDED_LIFE : CUT_LIFE)) {
				discard();
			}
		}
		if (level().isClientSide() && kind() == ROUND) {
			trailX += (getX() - xo - trailX) * 0.3;
			trailY += (getY() - yo - trailY) * 0.3;
			trailZ += (getZ() - zo - trailZ) * 0.3;
			Entity rider = getFirstPassenger();
			if (rider != null) {
				lastRider = rider.getUUID();
				lastRiderTick = tickCount;
				lastRiderPlayer = rider instanceof Player;
			}
		}
	}

	/** The controlling client: one tick of flight with the rider's keys. */
	private void fly() {
		if (flight == null) {
			// start from the jumper as this client has them, before their first ride tick: the server's copy of a player
			// has no real speed (the client moves it), and its position is a round trip behind a fast fall - the canopy
			// opens where the jumper is, at the speed they fall, on a server as in single player (both are this path)
			Entity rider = getControllingPassenger();
			Vec3 v = rider != null ? rider.getDeltaMovement() : getDeltaMovement();
			if (rider != null && level().isClientSide()) {
				double dx = rider.getX() - getX(), dy = rider.getY() - getY(), dz = rider.getZ() - getZ();
				double d = Math.sqrt(dx * dx + dy * dy + dz * dz), k = d > SNAP_MAX ? SNAP_MAX / d : 1.0;
				setPos(getX() + dx * k, getY() + dy * k, getZ() + dz * k);
				setOldPosAndRot();
			}
			flight = ParachuteMath.start(v.x, v.y, v.z, getYRot());
		}
		double[] in = level().isClientSide()
				? DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> com.yourname.radaraddon.client.ParachuteClientInput::read) : null;
		if (onGround() || isInWater()) {
			// touched down here: hold still until the server ejects the rider
			setDeltaMovement(Vec3.ZERO);
			return;
		}
		double fwd = in == null ? 0 : in[0], strafe = in == null ? 0 : in[1];
		boolean jump = in != null && in[2] > 0;
		boolean round = kind() == ROUND;
		if (round) {
			ParachuteMath.stepRound(flight, fwd, strafe, age);              // no glide, no flare: jump does nothing
		} else {
			ParachuteMath.step(flight, fwd, strafe, jump, age);
		}
		Vec3 v = new Vec3(flight[ParachuteMath.VX], flight[ParachuteMath.VY], flight[ParachuteMath.VZ]);
		setDeltaMovement(v);
		move(MoverType.SELF, v);
		if (horizontalCollision) {
			// a wall or a tree: the canopy's way forward is stopped
			flight[ParachuteMath.VX] *= 0.2;
			flight[ParachuteMath.VZ] *= 0.2;
		}
		setYRot((float) flight[ParachuteMath.YAW]);
		bank += (float) ((ParachuteMath.bank(flight[ParachuteMath.YAW_RATE]) - bank) * 0.25);
		float pitchGoal = round ? (float) (4 * fwd) : (float) (fwd > 0 ? 6 * fwd : 9 * fwd) - (jump ? 12.0F : 0.0F);
		pitch += (pitchGoal - pitch) * 0.15F;
	}

	/** Server, flying: the rider gone - cut away; ground / water / lava under it - landed. */
	private void serverFlying() {
		Entity rider = getFirstPassenger();
		sink2 = sink1;
		sink1 = sink0;
		sink0 = moveSink;
		moveSink = 0.0;
		if (!(rider instanceof Player)) {
			if (rider instanceof LivingEntity mob) {
				mobFlying(mob);
				return;
			}
			if (rider != null) {
				ejectPassengers();
			}
			setState(CUT);
			coolCutPack();
			postEnd(CUT, 0.0F);
			return;
		}
		serverRider = rider.getUUID();
		if (age > 2 && (onGroundProbe() || stillMoves >= STILL_LANDED || isInWater() || isInLava())) {
			land((Player) rider);
		}
	}

	/** PC-6 (server): cut away - the jumper's packs of this kind cool down, so the next canopy is not pulled at once. */
	private void coolCutPack() {
		Player p = serverRider == null ? null : level().getPlayerByUUID(serverRider);
		if (p != null) {
			p.getCooldowns().addCooldown(kind() == ROUND ? ParachuteRegistry.PACK.get() : ParachuteRegistry.PARAGLIDER.get(), ParachuteItem.COOLDOWN);
		}
	}

	/** PC-6: ticks since the pull, on the server (StaticLineEvents: a block click right after a pull is not also used). */
	public int age() {
		return age;
	}

	/** Server: something solid within GROUND_PROBE under the parachute. */
	private boolean onGroundProbe() {
		return onGround() || !level().noCollision(this, getBoundingBox().move(0.0, -GROUND_PROBE, 0.0));
	}

	/** Server: the rider's client moves the parachute here (MoverType.PLAYER); the largest drop of a move since the last tick. */
	@Override
	public void move(MoverType type, Vec3 delta) {
		if (type == MoverType.PLAYER && !level().isClientSide() || mobFlown(type)) {
			moveSink = Math.max(moveSink, -delta.y);
			stillMoves = delta.lengthSqr() < 1.0E-6 ? stillMoves + 1 : 0;
		}
		super.move(type, delta);
	}

	private void land(Player rider) {
		double sink = Math.max(sink0, Math.max(sink1, sink2));
		setState(LANDED);
		ejectPassengers();
		rider.resetFallDistance();
		float dmg = ParachuteMath.landingDamage(sink);
		if (dmg > 0.0F) {
			rider.hurt(level().damageSources().fall(), dmg);
		}
		level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
		postEnd(LANDED, dmg);
	}

	// ---- PC-7: an NPC under the canopy (the server flies it; he lands as a player does) ------------------------------

	/** The rider if he is an NPC (a living non-player), else null. */
	@Nullable
	public LivingEntity mobRider() {
		return getFirstPassenger() instanceof LivingEntity l && !(l instanceof Player) ? l : null;
	}

	/** The server's own move of an NPC's flying canopy: its sink counts, as a player's client moves do. */
	private boolean mobFlown(MoverType type) {
		return type == MoverType.SELF && !level().isClientSide() && state() == FLYING && mobRider() != null;
	}

	/**
	 * Server, flying, an NPC rider: dead or gone - cut away (no landing for him); on the ground, a ship's deck (the probe
	 * cannot see ships: deckBelow), stopped, in water or lava - landed.
	 */
	private void mobFlying(LivingEntity mob) {
		serverRider = mob.getUUID();
		if (!mob.isAlive() || mob.isRemoved()) {
			ejectPassengers();
			setState(CUT);
			postEnd(CUT, 0.0F);
			return;
		}
		if (age > 2 && (onGroundProbe() || deckBelow() || stillMoves >= STILL_LANDED || isInWater() || isInLava())) {
			land(mob);
		}
	}

	/**
	 * Server: ground or a VS ship's deck within the probe under the canopy, or within this tick's sink (a fast early drop
	 * must not pass through a thin deck in one move, Fable code r1 #6) - a ray: ships' blocks are not in the level's.
	 */
	private boolean deckBelow() {
		double reach = 0.5 + GROUND_PROBE + Math.max(0.0, sink0);
		return level() instanceof net.minecraft.server.level.ServerLevel sl
				&& StaticLineHooks.groundBelow(sl, position().add(0.0, 0.5, 0.0), reach + 0.1) <= reach;
	}

	/** An NPC touches down: as {@link #land(Player)} - landed before the eject, his fall reset, a hard landing hurts. */
	private void land(LivingEntity rider) {
		double sink = Math.max(sink0, Math.max(sink1, sink2));
		setState(LANDED);
		ejectPassengers();
		rider.resetFallDistance();
		float dmg = ParachuteMath.landingDamage(sink);
		if (dmg > 0.0F) {
			rider.hurt(level().damageSources().fall(), dmg);
		}
		level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.NEUTRAL, 1.0F, 0.7F);
		postEnd(LANDED, dmg);
	}

	/** Server: the jump is over - ParachuteLandEvent, at most once a canopy, never for a canopy that had no rider. */
	private void postEnd(byte outcome, float damage) {
		if (ended || serverRider == null || level().isClientSide()) {
			return;
		}
		ended = true;
		LivingEntity jumper = level().getPlayerByUUID(serverRider);
		if (jumper == null && level() instanceof net.minecraft.server.level.ServerLevel sl && sl.getEntity(serverRider) instanceof LivingEntity l) {
			jumper = l;
		}
		net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new ParachuteLandEvent(jumper, serverRider, this, outcome, damage, position()));
	}

	/** Landed: stays where it is; cut away: drifts up and back as it collapses. */
	private void collapseDrift(byte st) {
		if (st == CUT) {
			double yr = Math.toRadians(getYRot());
			Vec3 v = new Vec3(Math.sin(yr) * 0.08, 0.04 - stateAge * 0.004, -Math.cos(yr) * 0.08);
			setDeltaMovement(v);
			move(MoverType.SELF, v);
		} else {
			setDeltaMovement(Vec3.ZERO);
		}
	}

	private void lerp() {
		if (lerpSteps > 0) {
			setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
			setYRot(getYRot() + (float) Mth.wrapDegrees(lerpYaw - getYRot()) / lerpSteps);
			lerpSteps--;
		}
	}

	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
		lerpX = x;
		lerpY = y;
		lerpZ = z;
		lerpYaw = yRot;
		lerpSteps = teleport ? 1 : 4;
	}

	/** Cut away (server): sneak held for CUT_HOLD ticks (one dismount attempt a tick while held) - true once allowed. */
	public boolean cutAway(long gameTime) {
		if (cutHeld) {
			if (gameTime - cutLast > 2 && gameTime - cutHeldFrom > CUT_GRACE) {
				cutHeld = false;
			} else {
				cutLast = gameTime;
				return false;
			}
		}
		if (gameTime - cutLast > 2) {
			cutFirst = gameTime;
		}
		cutLast = gameTime;
		return gameTime - cutFirst >= CUT_HOLD;
	}

	/**
	 * PC-6 (server): this canopy was opened by the static line while its jumper held sneak - the hold that opened it
	 * does not count toward cutting it away; he must let go first.
	 */
	public void holdCutUntilReleased() {
		cutHeld = true;
		cutHeldFrom = level().getGameTime();
		cutLast = cutHeldFrom;
	}

	// ---- for the renderer ------------------------------------------------------------------------------------------------

	/**
	 * PC-6: the T-5 canopy streaming behind on its way open (RoundShape.trail), from this client's smoothed velocity in
	 * the canopy's heading frame; {@code sinceFull}: ticks since it filled (it rights itself after).
	 */
	public double[] trail(double sinceFull) {
		double h = Math.toRadians(getYRot());
		double fwd = -trailX * Math.sin(h) + trailZ * Math.cos(h), side = trailX * Math.cos(h) + trailZ * Math.sin(h);
		return RoundShape.trail(fwd, side, -trailY, sinceFull);
	}

	/** Ticks since the pull (its opening), as the server counted them when this client first saw it, then counted on. */
	public double deployTicks(float pt) {
		return age + pt;
	}

	/** 0..1 of the collapse (landed / cut away), 0 while flying. */
	public double collapse(float pt) {
		return state() == FLYING ? 0.0 : Math.min(1.0, (stateAge + pt) / COLLAPSE_TICKS);
	}

	public double bank(float pt) {
		return Mth.lerp(pt, prevBank, bank);
	}

	public double pitch(float pt) {
		return Mth.lerp(pt, prevPitch, pitch);
	}

	// ---- riding ----------------------------------------------------------------------------------------------------------

	@Nullable
	@Override
	public LivingEntity getControllingPassenger() {
		return getFirstPassenger() instanceof Player p ? p : null;
	}

	@Override
	public boolean isControlledByLocalInstance() {
		LivingEntity rider = getControllingPassenger();
		return rider instanceof Player p ? p.isLocalPlayer() : !level().isClientSide();
	}

	/** The rider hangs with their feet at the parachute's position (Player.getMyRidingOffset is -0.35). */
	@Override
	public double getPassengersRidingOffset() {
		return 0.35;
	}

	/** Hanging in the harness, not sitting. */
	@Override
	public boolean shouldRiderSit() {
		return false;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().isEmpty() && state() == FLYING;
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction move) {
		super.positionRider(passenger, move);
		if (hasPassenger(passenger) && !(passenger instanceof Player)) {
			// PC-7: an NPC's riding offset is his own (a player's -0.35 puts his feet here): his feet at the canopy's position
			move.accept(passenger, getX(), getY(), getZ());
		}
		// turned with the canopy, the body under it; the head looks about freely within 120 deg
		float turn = Mth.wrapDegrees(getYRot() - yRotO);
		passenger.setYRot(passenger.getYRot() + turn);
		passenger.setYHeadRot(passenger.getYHeadRot() + turn);
		clampRider(passenger);
	}

	@Override
	public void onPassengerTurned(Entity passenger) {
		clampRider(passenger);
	}

	private void clampRider(Entity passenger) {
		if (passenger instanceof LivingEntity l) {
			l.setYBodyRot(getYRot());
		}
		float f = Mth.wrapDegrees(passenger.getYRot() - getYRot()), g = Mth.clamp(f, -120.0F, 120.0F);
		passenger.yRotO += g - f;
		passenger.setYRot(passenger.getYRot() + g - f);
		passenger.setYHeadRot(passenger.getYRot());
	}

	/** The parachute's own fall is never handed to the rider (vanilla would, on landing). */
	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith() {
		return false;
	}

	@Override
	public boolean isAttackable() {
		return false;
	}

	/** The canopy is far above and wide of the jumper's box: not culled by it. */
	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(5.0, 1.0, 5.0).expandTowards(0.0, 8.5, 0.0);
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		return new Vec3(getX(), getY(), getZ());
	}

	// ---- save ------------------------------------------------------------------------------------------------------------

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		if (tag.contains("Color")) {
			entityData.set(COLOR, tag.getInt("Color"));
		}
		entityData.set(STATE, tag.getByte("State"));
		entityData.set(KIND, tag.getByte("Kind") == ROUND ? ROUND : GLIDER);
		age = tag.getInt("Age");
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putInt("Color", color());
		tag.putByte("State", state());
		tag.putByte("Kind", kind());
		tag.putInt("Age", age);
	}

	/** Forge's spawn packet (as the mod's other entities): the speed comes along, the opening starts from it. */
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

	/** Where the canopy's middle is (world), for its light. */
	public BlockPos canopyPos() {
		double up = kind() == ROUND ? RoundShape.SKIRT_Y + RoundShape.CROWN * 0.5 : ParachuteShape.LINE;
		return BlockPos.containing(getX(), getY() + ParachuteShape.SHOULDER + up, getZ());
	}
}
