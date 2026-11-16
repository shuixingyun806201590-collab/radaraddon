package com.yourname.radaraddon.transition.rail;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.transition.CarriageToShip;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * CVBG-RAIL-1 §3.8: a ship riding a slide rail as a Create structure. It is its OWN only tick source (no owner block):
 * every tick, on both sides, the pose is computed from {@link RailCarriageState} - settling: smoothstep / slerp from the
 * ship's pose onto the rail over {@link RailPose#SETTLE_TICKS}; on the rail: {@link CarriageMotion#pose} at path position u,
 * supported over the structure's length (RAIL-2 §3.2; step ③ moves u). The server publishes the state as synced data when it changes; vanilla movement packets are ignored
 * (the pose is the state's). One unit quaternion is the only rotation source (as CranePartEntity): render and
 * applyRotation slerp previous → current, collision uses the current one.
 * <p>Never put back into the world through Create: {@link #disassemble} and {@link #kill} turn it back into a VS ship
 * ({@link CarriageToShip}), never Create's lossy addBlocksToWorld (review M4). Create actors do not run (§3.5 note).
 * Top-level class.
 */
public class RailCarriageEntity extends AbstractContraptionEntity {

	static final String NBT_STATE = "RailState", NBT_PATH = "RailPath", NBT_NAME = "RailShipName",
			NBT_UNCLAIMED = "RailUnclaimedSince", NBT_BAY = "RailBayProtect", NBT_FROM = "RailFromShip";

	private static final EntityDataAccessor<CompoundTag> STATE = SynchedEntityData.defineId(RailCarriageEntity.class,
			EntityDataSerializers.COMPOUND_TAG);
	/**
	 * Motion, apart from {@code STATE} (§3.12: the path is not sent every tick): u as whole block + fraction (exact at
	 * any coordinate), v, and the server game time of the sample.
	 */
	private static final EntityDataAccessor<Integer> U_BLOCK = SynchedEntityData.defineId(RailCarriageEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> U_FRAC = SynchedEntityData.defineId(RailCarriageEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(RailCarriageEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Long> SAMPLE_T = SynchedEntityData.defineId(RailCarriageEntity.class, EntityDataSerializers.LONG);

	private RailCarriageState state = new RailCarriageState();
	private double[] rot = CraneRigMath.IDENTITY.clone();
	private double[] prevRot = CraneRigMath.IDENTITY.clone();
	@Nullable
	private ContraptionRotationState rotationState;
	@Nullable
	private double[] lastAngles;
	private String shipName = "";
	private long unclaimedSince = -1L, bayProtect = -1L, fromShip = -1L;
	/** Saved state unreadable: frozen in place, may still be turned back into a ship. */
	private boolean broken;
	private boolean released;
	/** KILL / DISASSEMBLE asked while settling: run once on the rail (§3.9-1). Not saved: a restart drops it (logged). */
	@Nullable
	private CarriageToShip.Cause pendingRelease;
	/**
	 * Client: settling progress never goes back (gate-2 review M7) - below 20 TPS the client clock runs ahead and the
	 * server's time sync pulls it back; the end pose equals the on-rail pose, so running ahead just waits there.
	 */
	private long clientSettleStart = Long.MIN_VALUE;
	private boolean discardRetryLogged;
	private double clientSettleT;
	/** Client: shown path position, following the server's samples (never ahead of them). */
	private final RailCarriageFollow follow = new RailCarriageFollow();
	@Nullable
	private CompoundTag lastStateTag;
	private long lastSampleT = Long.MIN_VALUE;
	/** Local cells and their extents at yaw k (cached; the blocks never change on the rail). */
	@Nullable
	private int[][] cellCache;
	@Nullable
	private double[] extentCache;
	private int extentK = -1;
	/** Automatic releases (open end, derail) under the retry rule (§3.12, design check H1). Not saved. */
	private final ReleaseRetry retry = new ReleaseRetry();
	private boolean derailHeld;
	@Nullable
	private CarriageMotion.Leads leadsCache;
	private long lastSoundTick = Long.MIN_VALUE;
	@Nullable
	private CarriageToShip.Cause heldFor;

	public RailCarriageEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	public RailCarriageEntity(net.minecraftforge.network.PlayMessages.SpawnEntity packet, Level level) {
		this(RadarAddonMod.RAIL_CARRIAGE.get(), level);
	}

	/** A new carriage holding {@code contraption}, at the ship's exact pose, settling onto the rail per {@code st}. */
	public static RailCarriageEntity create(Level level, RailCarriageContraption contraption, RailCarriageState st) {
		RailCarriageEntity e = new RailCarriageEntity(RadarAddonMod.RAIL_CARRIAGE.get(), level);
		e.setContraption(contraption);
		e.state = st;
		e.rot = CraneRigMath.normalize(st.q0);
		e.prevRot = e.rot.clone();
		e.setPos(st.e0[0], st.e0[1], st.e0[2]);
		e.xo = e.xOld = st.e0[0];
		e.yo = e.yOld = st.e0[1];
		e.zo = e.zOld = st.e0[2];
		e.publish();
		return e;
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		entityData.define(STATE, new CompoundTag());
		entityData.define(U_BLOCK, 0);
		entityData.define(U_FRAC, 0.0F);
		entityData.define(SPEED, 0.0F);
		entityData.define(SAMPLE_T, Long.MIN_VALUE);
	}

	// ---- state -----------------------------------------------------------------------------------------------------------

	public RailCarriageState state() {
		return state;
	}

	public RailCarriageContraption railContraption() {
		return getContraption() instanceof RailCarriageContraption c ? c : null;
	}

	/** Settling onto the rail. A broken carriage never settles (it may be released where it stands). */
	public boolean settling() {
		return !broken && state.mode == RailCarriageState.SETTLING;
	}

	/** Server: a release that must wait for the end of settling. */
	private boolean deferWhileSettling(CarriageToShip.Cause cause) {
		if (!settling()) {
			return false;
		}
		if (pendingRelease == null) {
			RadarAddonMod.LOGGER.info("[CVBG] rail carriage {}: {} while settling, deferred until it is on the rail", getId(), cause);
		}
		pendingRelease = cause;
		return true;
	}

	public boolean broken() {
		return broken;
	}

	public String shipName() {
		return shipName;
	}

	public long unclaimedSince() {
		return unclaimedSince;
	}

	public long bayProtect() {
		return bayProtect;
	}

	public long fromShip() {
		return fromShip;
	}

	/** Install: what the old ship id carried (§3.5-11). */
	public void setMigrated(String name, long unclaimed, long bay, long fromShipId) {
		shipName = name == null ? "" : name;
		unclaimedSince = unclaimed;
		bayProtect = bay;
		fromShip = fromShipId;
	}

	/** Gate-1 review M6: a carriage kept after a failed install write-back no longer refuses release. */
	public void forgetSource() {
		fromShip = -1L;
	}

	/** Released or emptied: never act again (a second release / kill does nothing). */
	public void markReleased() {
		released = true;
	}

	public boolean released() {
		return released;
	}

	/** Server: the state changed - sync it. */
	void publish() {
		CompoundTag t = new CompoundTag();
		ListTag d = new ListTag();
		for (double x : state.encode()) {
			d.add(DoubleTag.valueOf(x));
		}
		t.put("d", d);
		t.putLongArray("p", state.encodePath());
		entityData.set(STATE, t);
	}

	/** Server: the motion changed - sync the small fields (§3.12). */
	void publishMotion(long now) {
		double fl = Math.floor(state.u);
		entityData.set(U_BLOCK, (int) fl);
		entityData.set(U_FRAC, (float) (state.u - fl));
		entityData.set(SPEED, (float) state.v);
		entityData.set(SAMPLE_T, now);
	}

	private void readSynced() {
		CompoundTag t = entityData.get(STATE);
		if (t != null && t != lastStateTag && t.contains("d", Tag.TAG_LIST)) {
			lastStateTag = t;
			RailCarriageState s = decode(t.getList("d", Tag.TAG_DOUBLE), t.getLongArray("p"));
			if (s != null) {
				state = s;
			}
		}
		long ts = entityData.get(SAMPLE_T);
		if (ts != Long.MIN_VALUE && ts != lastSampleT) {
			lastSampleT = ts;
			follow.sample(entityData.get(U_BLOCK) + (double) entityData.get(U_FRAC), entityData.get(SPEED), ts);
		}
	}

	// ---- motion helpers (RailCarriageMotionDriver) --------------------------------------------------------------------------

	/** Carriage-local cells {x, y, z} (anchor = 0,0,0). */
	int[][] cells() {
		if (cellCache == null) {
			RailCarriageContraption c = railContraption();
			if (c == null) {
				return new int[0][];
			}
			int[][] out = new int[c.getBlocks().size()][];
			int i = 0;
			for (BlockPos p : c.getBlocks().keySet()) {
				out[i++] = new int[] {p.getX(), p.getY(), p.getZ()};
			}
			cellCache = out;
		}
		return cellCache;
	}

	/** {@link CarriageMotion#extents} at the current yaw. */
	double[] extents() {
		if (extentCache == null || extentK != state.k || state.path == null) {
			extentK = state.k;
			extentCache = CarriageMotion.extents(cells(), state.k, state.path == null ? 0 : state.path.axis);
		}
		return extentCache;
	}

	/** Another carriage's collision set this carriage's motion. */
	void setMotion(double u, double v, long now) {
		state.u = u;
		state.v = v;
		publishMotion(now);
	}

	ReleaseRetry retry() {
		return retry;
	}

	boolean derailHeld() {
		return derailHeld;
	}

	void clearDerailHold() {
		derailHeld = false;
	}

	/**
	 * The carriage's span along the rail at the current yaw (RAIL-2 §3.2); before the structure has arrived (client) the
	 * anchor cell, without caching that.
	 */
	double[] along() {
		int axis = state.path == null ? 0 : state.path.axis;
		if (cellCache == null && cells().length == 0) {
			return CarriageMotion.along(null, state.k, axis);
		}
		return leads().along(state.k, axis);
	}

	/** Pitch (rise per block along +u) of the carriage's support on the rail now; 0 off the rail (RAIL-2 §3.2). */
	public double railPitch() {
		RailPath path = state.path;
		if (path == null || !Double.isFinite(state.u)) {
			return 0.0;
		}
		double[] ab = along();
		return path.support(state.u, ab[0], ab[1])[0];
	}

	/** Leading faces cache for the sweep (gate-3 review H1). */
	CarriageMotion.Leads leads() {
		if (leadsCache == null) {
			leadsCache = new CarriageMotion.Leads(cells());
		}
		return leadsCache;
	}

	/** A derail release did not complete: frozen until a click turns it into a ship. */
	void holdDerail() {
		derailHeld = true;
	}

	long lastSoundTick() {
		return lastSoundTick;
	}

	void markSound(long now) {
		lastSoundTick = now;
	}

	/** One WARN per cause while held. */
	void warnHeld(CarriageToShip.Cause cause, com.yourname.radaraddon.transition.TransitionOutcome o) {
		if (heldFor != cause) {
			heldFor = cause;
			RailCarriageMotionDriver.warnHold(this, cause, o);
		}
	}

	@Nullable
	static RailCarriageState decode(ListTag d, long[] path) {
		double[] a = new double[d.size()];
		for (int i = 0; i < a.length; i++) {
			a[i] = d.getDouble(i);
		}
		try {
			return RailCarriageState.decode(a, path);
		} catch (RuntimeException e) {
			// gate-1 review low 4: bad saved / synced data must not break chunk loading
			RadarAddonMod.LOGGER.error("[CVBG] unreadable rail carriage state", e);
			return null;
		}
	}

	// ---- tick: the pose from the state -------------------------------------------------------------------------------------

	@Override
	protected void tickContraption() {
		prevRot = rot.clone();
		Level level = level();
		if (level.isClientSide()) {
			readSynced();
		}
		if (broken || state.path == null) {
			return;
		}
		long now = level.getGameTime();
		if (state.mode == RailCarriageState.SETTLING && !level.isClientSide()
				&& now - state.settleStart >= RailPose.SETTLE_TICKS) {
			state.mode = RailCarriageState.ON_RAIL;
			publish();
			publishMotion(now);
		}
		if (level.isClientSide()) {
			follow.tick();
		} else if (state.mode == RailCarriageState.ON_RAIL && !released && pendingRelease == null
				&& level instanceof net.minecraft.server.level.ServerLevel sl) {
			if (!RailCarriageMotionDriver.tick(this, sl, now)) {
				return;                               // turned back into a ship
			}
		}
		applyPose(now);
		// Create actors (drills, deployers...) do not run on a carriage (§3.5)
		if (!level.isClientSide() && pendingRelease != null && !settling() && !released) {
			CarriageToShip.Cause c = pendingRelease;
			pendingRelease = null;
			if (!CarriageToShip.release(this, c, null).isOk()) {
				RadarAddonMod.LOGGER.error("[CVBG] rail carriage {}: deferred {} could not turn it back into a ship, kept", getId(), c);
			}
		}
	}

	/** Pose at game time {@code now} from the state (both sides). */
	void applyPose(long now) {
		double[] e, q;
		if (state.mode == RailCarriageState.SETTLING) {
			double t = (now - state.settleStart) / (double) RailPose.SETTLE_TICKS;
			if (level().isClientSide()) {
				if (clientSettleStart != state.settleStart) {
					clientSettleStart = state.settleStart;
					clientSettleT = 0.0;
				}
				t = Math.max(t, clientSettleT);
				clientSettleT = t;
			}
			double[] p = RailPose.settle(state.e0, state.q0, state.e1, state.q1, t);
			e = new double[] {p[0], p[1], p[2]};
			q = new double[] {p[3], p[4], p[5], p[6]};
		} else {
			RailPath path = state.path;
			double u = state.u;
			if (level().isClientSide() && !Double.isNaN(follow.shown())) {
				u = follow.shown();                    // the client shows the followed position (never ahead, §3.8)
			}
			double[] ab = along();
			double[] p = CarriageMotion.pose(path, state.k, u, ab[0], ab[1]);
			e = new double[] {p[0], p[1], p[2]};
			q = new double[] {p[3], p[4], p[5], p[6]};
		}
		rot = CraneRigMath.normalize(q);
		rotationState = null;
		setPos(e[0], e[1], e[2]);
	}

	/** Current rotation (copy). */
	public double[] rotation() {
		return rot.clone();
	}

	public double[] rotation(float partialTicks) {
		return CraneRigMath.slerp(prevRot, rot, partialTicks);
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

	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
		// the pose comes from the synced state on both sides, never from vanilla movement packets
	}

	@Override
	public void teleportTo(double x, double y, double z) {
	}

	@Override
	protected float getStalledAngle() {
		return 0.0F;
	}

	@Override
	protected void handleStallInformation(double x, double y, double z, float angle) {
	}

	@Override
	protected StructureTransform makeStructureTransform() {
		return new StructureTransform(BlockPos.containing(getAnchorVec().add(0.5, 0.5, 0.5)), 0.0F, 0.0F, 0.0F);
	}

	// ---- back into a VS ship ---------------------------------------------------------------------------------------------

	@Override
	public boolean handlePlayerInteraction(Player player, BlockPos localPos, Direction side, InteractionHand hand) {
		RailCarriageContraption c = railContraption();
		StructureBlockInfo info = c == null ? null : c.getBlocks().get(localPos);
		if (info != null && info.state().getBlock() instanceof SlideRailBlock && hand == InteractionHand.MAIN_HAND
				&& player.getMainHandItem().isEmpty()) {
			if (!level().isClientSide() && player instanceof ServerPlayer sp) {
				CarriageToShip.release(this, CarriageToShip.Cause.CLICK, sp);
			}
			return true;
		}
		return super.handlePlayerInteraction(player, localPos, side, hand);
	}

	/** Never Create's lossy put-back: another mod asking for a disassembly gets a VS ship. */
	@Override
	public void disassemble() {
		if (level().isClientSide() || released || deferWhileSettling(CarriageToShip.Cause.DISASSEMBLE)) {
			return;
		}
		CarriageToShip.release(this, CarriageToShip.Cause.DISASSEMBLE, null);
	}

	/** /kill would make the blocks vanish (Create's kill only ejects passengers): turn it back into a ship instead. */
	@Override
	public void kill() {
		if (level().isClientSide() || released || deferWhileSettling(CarriageToShip.Cause.KILL)) {
			return;
		}
		if (!CarriageToShip.release(this, CarriageToShip.Cause.KILL, null).isOk()) {
			RadarAddonMod.LOGGER.error("[CVBG] /kill on rail carriage {}: could not turn it back into a ship, kept", getId());
		}
	}

	@Override
	protected void onBelowWorld() {
		RadarAddonMod.LOGGER.error("[CVBG] rail carriage {} fell below the world; trying to turn it back into a ship", getId());
		if (!level().isClientSide() && !released && !deferWhileSettling(CarriageToShip.Cause.KILL)) {
			CarriageToShip.release(this, CarriageToShip.Cause.KILL, null);
		}
	}

	@Override
	public void tick() {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level())) {
			return;
		}
		if (released && !level().isClientSide()) {
			try {
				discard();                            // a discard that threw last tick (gate-2 review low item): retry
			} catch (RuntimeException e) {
				if (!discardRetryLogged) {
					discardRetryLogged = true;
					RadarAddonMod.LOGGER.error("[CVBG] rail carriage {}: discard keeps failing (emptied, inert)", getId(), e);
				}
			}
			return;
		}
		super.tick();
	}

	// ---- save ------------------------------------------------------------------------------------------------------------

	@Override
	protected void writeAdditional(CompoundTag compound, boolean spawnPacket) {
		super.writeAdditional(compound, spawnPacket);
		ListTag d = new ListTag();
		for (double x : state.encode()) {
			d.add(DoubleTag.valueOf(x));
		}
		compound.put(NBT_STATE, d);
		compound.putLongArray(NBT_PATH, state.encodePath());
		if (!spawnPacket) {
			compound.putString(NBT_NAME, shipName);
			compound.putLong(NBT_UNCLAIMED, unclaimedSince);
			compound.putLong(NBT_BAY, bayProtect);
			compound.putLong(NBT_FROM, fromShip);
		}
	}

	@Override
	protected void readAdditional(CompoundTag compound, boolean spawnData) {
		super.readAdditional(compound, spawnData);
		RailCarriageState s = decode(compound.getList(NBT_STATE, Tag.TAG_DOUBLE), compound.getLongArray(NBT_PATH));
		if (s == null || s.path == null) {
			broken = true;
			RadarAddonMod.LOGGER.error("[CVBG] rail carriage {} has no readable state; frozen (it can still be turned back into a ship)",
					getUUID());
		} else {
			state = s;
			rot = CraneRigMath.normalize(s.mode == RailCarriageState.SETTLING ? s.q0 : s.q1);
			prevRot = rot.clone();
		}
		if (!spawnData) {
			shipName = compound.getString(NBT_NAME);
			unclaimedSince = compound.contains(NBT_UNCLAIMED) ? compound.getLong(NBT_UNCLAIMED) : -1L;
			bayProtect = compound.contains(NBT_BAY) ? compound.getLong(NBT_BAY) : -1L;
			fromShip = compound.contains(NBT_FROM) ? compound.getLong(NBT_FROM) : -1L;
		}
	}
}
