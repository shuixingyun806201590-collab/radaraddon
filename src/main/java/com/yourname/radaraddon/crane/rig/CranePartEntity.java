package com.yourname.radaraddon.crane.rig;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * RIG-0 (PL-013 flat crane): a Create structure entity in any orientation. One unit quaternion is the only pose source:
 * applyRotation / reverseRotation / render use it interpolated (slerp prev → current by partial tick), collision uses
 * the current one (as Create does). Nobody rides anything: an owner sets the pose every tick on both sides, after the
 * entity ticked ({@link #setPose}); the previous pose is snapshot at the start of {@link #tickContraption}. Position never
 * comes from vanilla movement packets (lerpTo / teleportTo do nothing, as on Create's ControlledContraptionEntity).
 * Synced entity data carries the pose only as a fallback for a client without an owner, written every
 * {@link #DATA_EVERY} ticks or on a jump. Top-level class.
 */
public class CranePartEntity extends AbstractContraptionEntity {

	static final String NBT_ROT = "CraneRot", NBT_SPIKE = "CraneSpike", NBT_OWNER = "CraneRigOwner";
	/** Server: pose written to entity data at least this often (ticks), and at once on a jump over RESYNC_DEG. */
	static final int DATA_EVERY = 10;
	static final double RESYNC_DEG = 2.0;

	private static final EntityDataAccessor<Quaternionf> ROT = SynchedEntityData.defineId(CranePartEntity.class,
			EntityDataSerializers.QUATERNION);
	/** Game time (server) the synced ROT belongs to. */
	private static final EntityDataAccessor<Integer> ROT_TICK = SynchedEntityData.defineId(CranePartEntity.class,
			EntityDataSerializers.INT);
	/** PL-023 §10: this part is a turret wreck (set by {@code turret.TurretWrecks} on the server; a client reads it). */
	private static final EntityDataAccessor<Boolean> WRECK = SynchedEntityData.defineId(CranePartEntity.class,
			EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> SOFT_LIFT = SynchedEntityData.defineId(CranePartEntity.class,
			EntityDataSerializers.BOOLEAN);

	private double[] rot = CraneRigMath.IDENTITY.clone();
	private double[] prevRot = CraneRigMath.IDENTITY.clone();
	/** Collision angles of {@link #rot}, recomputed when it changes, kept on the branch of the last ones. */
	@Nullable
	private ContraptionRotationState rotationState;
	@Nullable
	private double[] lastAngles;
	/** Client: an owner set the pose since the last entity tick (otherwise the synced data is used). */
	private boolean owned;
	private int dataAge;
	private double[] dataRot;
	/** RIG-0 spike parameters (null: not a spike part). */
	@Nullable
	CraneRigSpike.Params spike;
	/** RIG-1: the crane base that owns this part (null: none). Saved and in the spawn data. */
	@Nullable
	private BlockPos owner;
	/** RIG-P: this part's first claim this session was logged (a field, not a static set). */
	private boolean claimLogged;
	private java.util.UUID copiedLimbId;
	private int ownerWait,farTicks;
    private double partReach=-1;
	private boolean limbPart;

	public void markLimb() { limbPart=true; }
	/** RIG-S1: this entity ticked since the owner last posed it (false: not ticking here - see {@link #setPose}). */
	private boolean tickedSincePose = true;
	/** RIG-S1: "posed while not ticking" logged once for this entity. */
	private boolean notTickingLogged;

	public CranePartEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	public CranePartEntity(net.minecraftforge.network.PlayMessages.SpawnEntity packet, Level level) {
		this(RadarAddonMod.CRANE_PART.get(), level);
	}

	public static CranePartEntity create(Level level, CranePartContraption contraption, Vec3 anchor) {
		CranePartEntity e = new CranePartEntity(RadarAddonMod.CRANE_PART.get(), level);
		e.setContraption(contraption);
		e.setPos(anchor.x, anchor.y, anchor.z);
		return e;
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		entityData.define(ROT, new Quaternionf());
		entityData.define(ROT_TICK, 0);
		entityData.define(WRECK, false);
		entityData.define(SOFT_LIFT, false);
	}

	/** PL-023 §10: a turret wreck (synced; the owner is sent to a client only with the spawn, so a client cannot go by it). */
	public boolean wreck() {
		return entityData.get(WRECK);
	}

	public void setWreck(boolean wreck) {
		entityData.set(WRECK, wreck);
	}

	public boolean softLift() {
		return entityData.get(SOFT_LIFT);
	}

	public void setSoftLift(boolean softLift) {
		entityData.set(SOFT_LIFT, softLift);
	}

	// ---- pose ----------------------------------------------------------------------------------------------------------

	/**
	 * The owner's pose for this tick: {@code anchor} = entity position = the pivot's world (or shipyard) position minus
	 * (0.5, 0.5, 0.5); {@code q} = local → world rotation about the pivot. Both sides, after the entity ticked.
	 */
	public void setPose(Vec3 anchor, double[] q) {
		rot = CraneRigMath.normalize(q);
		rotationState = null;
		Level level = level();
		if (level != null && !level.isClientSide()) {
			// only a changed pose dirties the entity data (RIG-1 review 8): every DATA_EVERY ticks, at once on a jump
			double moved = dataRot == null ? Double.MAX_VALUE : angleBetween(dataRot, rot);
			if (moved > 1.0e-6 && (++dataAge >= DATA_EVERY || moved > RESYNC_DEG || dataRot == null)) {
				dataAge = 0;
				dataRot = rot.clone();
				entityData.set(ROT, toJoml(rot));
				entityData.set(ROT_TICK, (int) level.getGameTime());
			}
		} else {
			owned = true;
		}
		setPos(anchor.x, anchor.y, anchor.z);
	}

	/**
	 * RIG-S1 (user 11-06, crane on a VS ship: boom head adrift and twitching once the boom ran out past the hull): the
	 * owner calls this right before {@link #setPose}. A part in a chunk this side has not loaded (VS sends a client only
	 * the ship's chunks with blocks) does not tick, so the snapshot its tick takes (previous rotation and position) froze
	 * where it left the loaded chunks and every frame was drawn between that and the current pose. For a part that did
	 * not tick since the last pose the owner takes that snapshot here - the one exception to "the previous pose is the
	 * entity tick's snapshot" (RIG-2); a part that ticked is left alone.
	 */
	public void beforePose() {
		if (!tickedSincePose) {
			System.arraycopy(rot, 0, prevRot, 0, prevRot.length);
			xo = xOld = getX();
			yo = yOld = getY();
			zo = zOld = getZ();
			if (!notTickingLogged && owner != null && CraneRigProbeLog.on()) {
				notTickingLogged = true;
				Level lv = level();
				CraneRigProbeLog.line("chunk", owner, "part entity " + getId() + " posed while not ticking ("
						+ (lv != null && lv.isClientSide() ? "client" : "server")
						+ "): its chunk is not loaded on this side - the base keeps its previous pose");
			}
		}
		tickedSincePose = false;
	}

	/**
	 * Disassembly / orphan: {@link #setPose} with the previous pose set to the same one (no interpolation), so Create's
	 * moveCollidedEntitiesOnDisassembly (toLocalVector at partial tick 0 = the previous pose, with the current anchor)
	 * carries what stands on the part in the pose it is put back in (RIG-2 review 2).
	 */
	public void snapPose(Vec3 anchor, double[] q) {
		setPose(anchor, q);
        setOldPosAndRot();
		prevRot = rot.clone();
		rotationState = null;
	}

	/** Current pose (copy). */
	public double[] rotation() {
		return rot.clone();
	}

	/** Pose interpolated between the last two ticks. */
	public double[] rotation(float partialTicks) {
		return CraneRigMath.slerp(prevRot, rot, partialTicks);
	}

	/**
	 * Render point of a part-local position (contraption local, block (0,0,0) = the pivot cell): the interpolated anchor
	 * (as the entity render origin) + 0.5 + R(pt)·(local - 0.5). Same source as the structure's own render.
	 */
	public Vec3 renderPoint(Vec3 local, float partialTicks) {
		double[] v = CraneRigMath.rotate(rotation(partialTicks), local.x - 0.5, local.y - 0.5, local.z - 0.5);
		return new Vec3(net.minecraft.util.Mth.lerp(partialTicks, xo, getX()) + 0.5 + v[0],
				net.minecraft.util.Mth.lerp(partialTicks, yo, getY()) + 0.5 + v[1],
				net.minecraft.util.Mth.lerp(partialTicks, zo, getZ()) + 0.5 + v[2]);
	}

	/** RIG-0 spike motion of this part (null: not a spike part); synced in the spawn data. */
	@Nullable
	public CraneRigSpike.Params spikeParams() {
		return spike;
	}

	/** Client: the synced pose and the server tick it belongs to (the owner's re-phase check). */
	public double[] syncedRotation() {
		return fromJoml(entityData.get(ROT));
	}

	public int syncedTick() {
		return entityData.get(ROT_TICK);
	}

	@Override
	protected void tickContraption() {
		prevRot = rot.clone();
		tickedSincePose = true;
		if (level().isClientSide() && !owned) {
			// no owner on this client (yet): the server's pose from entity data
			rot = syncedRotation();
			rotationState = null;
		}
		owned = false;
		claimOwner();
		tickActors();
	}

    /** A normal pose preserves interpolation even in a non-ticking section. On a
     * jump/rebind both Create and vanilla must start at the newly solved anchor. */
    public void followPose(Vec3 at,double[] q,boolean resync) {
        if (resync || position().distanceToSqr(at)>64) {
            snapPose(at,q);
            tickedSincePose=false;
        } else {
            beforePose();
            setPose(at,q);
        }
    }

	/** RIG-1: owned by the crane base at {@code pos}. */
	public void setOwner(@Nullable BlockPos pos) {
		owner = pos == null ? null : pos.immutable();
        ownerWait=farTicks=0;
        partReach=-1;
		if (pos==null) { limbPart=false; copiedLimbId=null; }
	}

	@Nullable
	public BlockPos owner() {
		return owner;
	}

	/**
	 * RIG-1, both sides, every tick (as Create's controlled structures find their bearing): the owner's block entity is
	 * asked to take this part (the crane base; LIMB-1: or any {@link CranePartOwner}). Validation is separate so even a part
     * that never receives an entity tick is checked by CranePartWatch.
	 */
	private void claimOwner() {
		Level level = level();
		if (owner == null || level == null || !level.isLoaded(owner)) {
			return;
		}
		if (!level.isClientSide() && copiedLimbId!=null
				&& level.getBlockEntity(owner) instanceof com.yourname.radaraddon.limb.LimbBaseBlockEntity limb
				&& limb.adoptCopy(this,copiedLimbId)) {
			copiedLimbId=null;
			return;
		}
		if (level.getBlockEntity(owner) instanceof CraneBaseBlockEntity base && base.bind(this)) {
			if (!claimLogged && CraneRigProbeLog.on()) {
				claimLogged = true;
				CraneRigProbeLog.claimed(owner, base.rowOf(getUUID()), getUUID(), getId(), level.isClientSide());
			}
			return;
		}
		// LIMB-1: another owner of these parts (the limb base) claims the same way
        if (level.getBlockEntity(owner) instanceof CranePartOwner other) other.bindPart(this);
    }

    // These links have their own synchronized owner. Keeping a dead one for Create's
    // stale interpolation window re-enqueues it after the leave event invalidated it.
    @Override
    public boolean isAliveOrStale() {
        return limbPart ? isAlive() : super.isAliveOrStale();
    }

    // Create also draws cached contraptions without calling CranePartRenderer. Its default
    // readiness checks only initialization, even during a stale or not-yet-bound frame.
    @Override
    public boolean isReadyForRender() {
        return super.isReadyForRender() && renderablePart();
    }

    /** Never ask the chunk source to load an absent owner. Client rendering and the
     * server check consult the same UUID table, even before the first entity tick. */
    public boolean renderablePart() {
        if (!isAlive()) return false;
        if (spike!=null || wreck() || softLift()) return true;
        if (owner==null || !level().isLoaded(owner)) return false;
        var host=level().getBlockEntity(owner);
        if (host==null || host.isRemoved()) return false;
        if (host instanceof com.yourname.radaraddon.limb.LimbBaseBlockEntity limb)
            return level().isClientSide ? limb.posedPart(this) : limb.listsPart(getUUID());
        if (host instanceof CraneBaseBlockEntity crane) return crane.assembled() && crane.rowOf(getUUID())>=0;
        return host instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring
                && ring.active() && (ring.part()==this || ring.groups().stream().anyMatch(g->g.child()==this));
    }

    void checkOwner(net.minecraft.server.level.ServerLevel level) {
        if (spike!=null || wreck() || softLift()) return;
        if (owner!=null && !level.isLoaded(owner)) {
            ownerWait=farTicks=0;
            partReach=-1;
            return;
        }
        // An entity can be deserialized before its BE. VMod copies get their normal
        // remap window, with a last adoption attempt even in a non-ticking section.
        if (++ownerWait==1 || ownerWait%20==0 || farTicks>=9) {
            if (owner!=null && copiedLimbId!=null) claimOwner();
            if (!isAlive()) return;
            var host=owner==null ? null : level.getBlockEntity(owner);
            partReach=-1;
            if (host instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring) {
                // Preserve the ring's existing mixed-save duplicate recovery.
                if (!ring.active() && ring.bindPart(this)) {farTicks=0;return;}
                if (ring.active() && ring.bindPart(this)) partReach=3;
            } else if (host instanceof com.yourname.radaraddon.limb.LimbBaseBlockEntity limb
                    && limb.listsPart(getUUID())) partReach=limb.partReach();
            else if (host instanceof CraneBaseBlockEntity crane && !crane.isRemoved()
                    && crane.assembled() && crane.rowOf(getUUID())>=0) partReach=crane.partReach();
            if (partReach<0 && CraneRigFollow.unclaimed(ownerWait,copiedLimbId!=null)) {
                discardOrphan();
                return;
            }
        }
        if (owner!=null) {
            // The anchor and host are in ONE frame, so a teleport of the parent ship
            // cannot turn a valid local offset into a world-space separation.
            double dx=getX()-owner.getX(),dy=getY()-owner.getY(),dz=getZ()-owner.getZ();
            farTicks=CraneRigFollow.drift(farTicks,dx*dx+dy*dy+dz*dz,partReach);
            if (farTicks>=10) discardOrphan();
        }
    }

    private void discardOrphan() {
        if (owner!=null && CraneRigProbeLog.on()) CraneRigProbeLog.orphan(owner,getId());
        // A detached shield returns to its original socket, never to its current tilted pose.
        if(owner!=null && getPersistentData().getBoolean("RingPitchChild") && getContraption()!=null
                && level() instanceof net.minecraft.server.level.ServerLevel sl){
            BlockPos base=owner.above();
            if(sl.getBlockEntity(owner) instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring && ring.active())return;
            for(var pos:getContraption().getBlocks().keySet())if(!sl.hasChunkAt(base.offset(pos)))return;
            getContraption().getBlocks().entrySet().removeIf(entry->entry.getValue().state().isAir()
                    || !sl.getBlockState(base.offset(entry.getKey())).isAir());
            if(!getContraption().getBlocks().isEmpty()){
                snapPose(Vec3.atLowerCornerOf(base),CraneRigMath.IDENTITY);
                setOwner(null);
                disassemble();
                return;
            }
        }
        // Never materialize a missing owner's blocks at an airborne or stale pose.
        discard();
    }

	@Override
	public Vec3 applyRotation(Vec3 localPos, float partialTicks) {
		double[] v = CraneRigMath.rotate(rotation(partialTicks), localPos.x, localPos.y, localPos.z);
		return new Vec3(v[0], v[1], v[2]);
	}

	@Override
	public Vec3 reverseRotation(Vec3 localPos, float partialTicks) {
		double[] v = CraneRigMath.unrotate(rotation(partialTicks), localPos.x, localPos.y, localPos.z);
		return new Vec3(v[0], v[1], v[2]);
	}

	/** Collision: Create's matrix from these angles is Rᵀ (world → local) of the current pose; no yaw offset. */
	@Override
	public ContraptionRotationState getRotationState() {
		ContraptionRotationState s = rotationState;
		if (s == null) {
			double[] a = CraneRigMath.createAngles(rot, lastAngles);
			lastAngles = a;
			s = new ContraptionRotationState();
			s.xRotation = (float) a[0];
			s.yRotation = (float) a[1];
			s.zRotation = (float) a[2];
			s.secondYRotation = 0.0F;
			rotationState = s;
		}
		return s;
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void applyLocalTransforms(PoseStack matrixStack, float partialTicks) {
		double[] q = rotation(partialTicks);
		TransformStack.cast(matrixStack).nudge(getId()).centre();
		matrixStack.mulPose(new Quaternionf((float) q[1], (float) q[2], (float) q[3], (float) q[0]));
		TransformStack.cast(matrixStack).unCentre();
	}

	// ---- position: only from the owner ---------------------------------------------------------------------------------

	@Override
	public void setPos(double x, double y, double z) {
		super.setPos(x, y, z);
		Level level = level();
		if (level == null || !level.isClientSide()) {
			return;
		}
		for (Entity passenger : getPassengers()) {
			positionRider(passenger);
		}
	}

	/**
	 * Vanilla movement packets are ignored while an owner poses this part; a client part no owner posed last tick (its
	 * base not loaded or not ticking here) takes the server's tracked position instead (RIG-2; rotation falls back to
	 * the synced data in tickContraption).
	 */
	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
		Level level = level();
		if (level != null && level.isClientSide() && !owned) {
			setPos(x, y, z);
		}
	}

	@Override
	public void teleportTo(double x, double y, double z) {
		if (softLift()) {
			super.teleportTo(x, y, z);
		}
	}

	@Override
	protected float getStalledAngle() {
		return 0.0F;
	}

	@Override
	protected void handleStallInformation(double x, double y, double z, float angle) {
		setPos(x, y, z);
	}

	/**
	 * PL-023 §10 (review M9): a wrench on a part that is a turret wreck (the synced flag, both sides) takes it apart into items
	 * ({@code turret.TurretWrecks}); every other click is Create's, unchanged.
	 */
	@Override
	public boolean handlePlayerInteraction(net.minecraft.world.entity.player.Player player, BlockPos localPos, net.minecraft.core.Direction side,
			net.minecraft.world.InteractionHand hand) {
		if (wreck() && com.yourname.radaraddon.turret.TurretWrecks.wrenchOnWreck(this, player, hand)) {
			return true;
		}
		if (level().isClientSide() && !wreck() && com.yourname.radaraddon.crane.CraneRopeHolding.holds(player.getUUID())
                && (softLift() || owner != null && level().hasChunkAt(owner)
                && level().getBlockEntity(owner) instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring
                && ring.active())) return true;
		if (player instanceof net.minecraft.server.level.ServerPlayer sp
				&& com.yourname.radaraddon.crane.CraneRopeOps.tryAttachTurret(sp, this, localPos)) {
			return true;
		}
		if (softLift() && hand == net.minecraft.world.InteractionHand.MAIN_HAND && player.getItemInHand(hand).isEmpty()) {
			var info = getContraption() == null ? null : getContraption().getBlocks().get(localPos);
			boolean clickedRotor = localPos.equals(BlockPos.ZERO)
					|| (info != null && info.state().getBlock() instanceof com.yourname.radaraddon.turret.TurretRotorBlock);
			if (clickedRotor) {
				if (level() instanceof net.minecraft.server.level.ServerLevel sl && player instanceof net.minecraft.server.level.ServerPlayer sp) {
					com.yourname.radaraddon.turret.TurretSoftLift.blockify(sl, this, sp);
				}
				return true;
			}
		}
		return super.handlePlayerInteraction(player, localPos, side, hand);
	}

	// ---- disassembly: only from a single-axis quarter turn (RIG-1 handles the rest) ------------------------------------

	@Override
	public void disassemble() {
		if (CraneRigMath.singleAxisQuarter(rot) == null) {
			CraneRigSpike.warnOnce("disassemble refused: not a single-axis quarter turn " + getId());
			return;
		}
		super.disassemble();
	}

	@Override
	protected StructureTransform makeStructureTransform() {
		BlockPos at = BlockPos.containing(getAnchorVec().add(0.5, 0.5, 0.5));
		int[] sq = CraneRigMath.singleAxisQuarter(rot);
		if (sq == null || sq[0] < 0) {
			return new StructureTransform(at, 0.0F, 0.0F, 0.0F);
		}
		float deg = sq[1] * 90.0F;
		return new StructureTransform(at, sq[0] == 0 ? deg : 0.0F, sq[0] == 1 ? deg : 0.0F, sq[0] == 2 ? deg : 0.0F);
	}

	// ---- save / spawn data ------------------------------------------------------------------------------------------------

	@Override
	protected void writeAdditional(CompoundTag compound, boolean spawnPacket) {
		super.writeAdditional(compound, spawnPacket);
		ListTag r = new ListTag();
		for (double d : rot) {
			r.add(DoubleTag.valueOf(d));
		}
		compound.put(NBT_ROT, r);
		if (spike != null) {
			compound.put(NBT_SPIKE, spike.save());
		}
		if (owner != null) {
			compound.putLong(NBT_OWNER, owner.asLong());
			if (limbPart && !spawnPacket && getContraption()!=null && getContraption().anchor!=null) {
				// VMod relocates Create's Anchor, but leaves CraneRigOwner absolute.
				compound.putLong("LimbBaseOffset",owner.subtract(getContraption().anchor).asLong());
				compound.putUUID("LimbSourceId",getUUID());
			}
		}
	}

	@Override
	protected void readAdditional(CompoundTag compound, boolean spawnData) {
		super.readAdditional(compound, spawnData);
		ListTag r = compound.getList(NBT_ROT, Tag.TAG_DOUBLE);
		if (r.size() == 4) {
			rot = CraneRigMath.normalize(new double[] {r.getDouble(0), r.getDouble(1), r.getDouble(2), r.getDouble(3)});
			prevRot = rot.clone();
			rotationState = null;
		}
		spike = compound.contains(NBT_SPIKE, Tag.TAG_COMPOUND) ? CraneRigSpike.Params.load(compound.getCompound(NBT_SPIKE)) : null;
		owner = compound.contains(NBT_OWNER, Tag.TAG_LONG) ? BlockPos.of(compound.getLong(NBT_OWNER)) : null;
		if (owner!=null && compound.hasUUID("LimbSourceId") && compound.contains("LimbBaseOffset",Tag.TAG_LONG)
				&& getContraption()!=null && getContraption().anchor!=null) {
			limbPart=true;
			BlockPos moved=getContraption().anchor.offset(BlockPos.of(compound.getLong("LimbBaseOffset")));
			if (!owner.equals(moved)) {
				owner=moved;
				copiedLimbId=compound.getUUID("LimbSourceId");
			}
		}
	}

	@Override
	public void tick() {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level())) {
			return;
		}
		super.tick();
	}

	/**
	 * Create's contraption collider shoves (and carries) what this answers true for; LIMB-11: a {@link CranePartOwner}
	 * may keep its parts off entities (CranePartOwner#partsPush). The crane base is no such owner: unchanged for it.
	 */
	@Override
	public boolean canCollideWith(Entity e) {
		if (!super.canCollideWith(e)) {
			return false;
		}
		BlockPos o = owner;
		return o == null || !level().isLoaded(o) || !(level().getBlockEntity(o) instanceof CranePartOwner w) || w.partsPush(e);
	}

	// ---- helpers ----------------------------------------------------------------------------------------------------------

	/** Angle (degrees) of the rotation taking a to b. */
	static double angleBetween(double[] a, double[] b) {
		double dot = Math.abs(a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]);
		return Math.toDegrees(2.0 * Math.acos(Math.min(1.0, dot)));
	}

	static Quaternionf toJoml(double[] q) {
		return new Quaternionf((float) q[1], (float) q[2], (float) q[3], (float) q[0]);
	}

	static double[] fromJoml(Quaternionf q) {
		return CraneRigMath.normalize(new double[] {q.w, q.x, q.y, q.z});
	}
}
