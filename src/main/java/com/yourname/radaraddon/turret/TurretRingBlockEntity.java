package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CranePartOwner;
import com.yourname.radaraddon.crane.rig.CraneRigFollow;
import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.lang.ref.WeakReference;
import com.yourname.radaraddon.cannon.MountedAircraftCannonContraption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * PL-023 P1 turret ring: the only tick source of its turret (TK-005 / TK-013). Active, the glued structure on top of it is
 * one {@link CranePartEntity} this block entity poses every tick on both sides, after the entities ticked: anchor = the
 * pivot cell (the block on the ring), rotation = the yaw servo's value about the vertical axis. The server's servo is the
 * authority; the client follows the server's progress ({@link CraneRigFollow}, RIG-S2 - it never runs at 20 Hz on its
 * own). Everything goes over this block entity's own update packet (no channel, no new packet): on a command, every
 * {@link #SYNC_TICKS} while turning, once when it stops.
 * <p>
 * Yaw is in degrees, Minecraft's convention, relative to the turret as built (0 = as built; positive turns south toward
 * west, i.e. clockwise seen from above). Stowing turns the turret back to 0 first and only then puts the blocks back.
 * <p>
 * Saved here (new keys only, nothing keyed by a ship id): {@code TurretActive}, {@code TurretPart}, {@code TurretYaw},
 * {@code TurretGlue}, {@code TurretStow}, {@code TurretLost}, {@code TurretDmg}, {@code TurretLiveCells}. Top-level class.
 */
public class TurretRingBlockEntity extends SmartBlockEntity implements CranePartOwner, rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption.Block {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final String NBT_ACTIVE = "TurretActive", NBT_PART = "TurretPart", NBT_YAW = "TurretYaw", NBT_GLUE = "TurretGlue",
			NBT_STOW = "TurretStow", NBT_LOST = "TurretLost", NBT_DMG = "TurretDmg", NBT_TIME = "TurretTime", NBT_LIVE = "TurretLiveCells",
			NBT_BALLAST_MASS = "TurretBallastMass", NBT_BALLAST_REL = "TurretBallastRel", NBT_BALLAST_BLOCKS = "TurretBallastBlocks";
	/** Default traverse (deg/s) and the fastest a command may ask for. */
	public static final double SLEW_DEFAULT = 24.0, SLEW_MAX = 120.0;
	static final int SYNC_TICKS = 10, REBIND_TICKS = 10;
	static final double REBIND_REACH = 2.0;
	static final int PARTIAL_HEAL_TICKS = 20, PARTIAL_HEAL = 3;

	private boolean active;
	@Nullable
	private UUID partId;
	@Nullable
	private CraneRigServo servo;
	@Nullable
	private CraneRigFollow follow;
	private WeakReference<CranePartEntity> bound = new WeakReference<>(null);
	private List<AABB> glue = List.of();
	/** P1b: the turret's live blocks (TurretFrames): real blocks left in the world, by position. Saved and synced. */
	private List<BlockPos> live = List.of();
	private boolean toggleNextTick;
    private final com.yourname.radaraddon.crew.CrewTurretOccupancy crewOccupancy = new com.yourname.radaraddon.crew.CrewTurretOccupancy();
    /** Latched for seat-equipped vehicles, including when their last seat is destroyed. */
    private boolean crewAutomatic;
    private long crewReadyAt = Long.MIN_VALUE, crewEmptyAt = Long.MIN_VALUE, crewRetryAt = Long.MIN_VALUE;

	private boolean assembleNextTick;
	private boolean redstonePowered;
	private boolean dockedRotor;
	private net.minecraft.core.Direction dockRotorFacing = net.minecraft.core.Direction.NORTH;

	/** Live CBC cannon assembled directly on this horizontal turret ring (no trunnion required). */

	@Nullable
	private UUID mergeConfirmBy;
	private long mergeConfirmUntil = Long.MIN_VALUE;

	private final List<RingMountedCannon> mountedCannons = new ArrayList<>();
	@Nullable
	private UUID toggleBy;
	/** Server: turning back to 0 to be put back as blocks. */
	private boolean stowing;
	/** Blocks shot off the turret since it was activated. */
	private int lost;
	/** Server: accumulated autocannon damage per local cell (CBC's partial damage, kept here for turret blocks). */
	private final Map<Long, Integer> partial = new HashMap<>();
	private final TurretLease lease = new TurretLease();
	private int syncAge;
	private boolean wasMoving;
	/** Server: game time since which the active turret's part could not be found (-1: found); logged once past a while. */
	/** §10: game time this ring was last struck by a round or an explosion (its removal right after = destroyed by fire). */
	private long hitTick = Long.MIN_VALUE;
	/** §10: an ammunition store of the turret was shot through - the ammunition goes off from the next tick. */
	private boolean cookoffNextTick;
	/** A live block (real position) whose store set the cook-off going: broken once the blast has used its ammunition up. */
	@Nullable
	private BlockPos storeLive;
	/** The store whose piercing set the cook-off going, and where it was hit (its other content drops there after the blast). */
	@Nullable
	private BlockPos storeCell;
	@Nullable
	private Vec3 storeAt;
	/** §10.1: clicks of a wrench held on the ring toward putting the blown-off turret back, and when the last one came. */
	private int reattach;
	private long reattachAt = Long.MIN_VALUE;
	private long missingSince = -1L;
	/**
	 * TURRET-P5: the mass (kg) of the turret's blocks that left the ship's shipyard when it was activated, its centre from
	 * the pivot as built, and how many blocks that was (0: not counted yet). 0 mass: nothing is put back (no ship, a ship on
	 * wheels or legs, an old save). The guns' share is their trunnions'.
	 */
	private double ballastMass;
	private double[] ballastRel = new double[3];
	private int ballastBlocks, ballastNow;
	private final double[] pitchShift=new double[3];
	/** Transient: this ring has a load said on its ship; since when the part is missing (−1: it is there). */
	private boolean ballastSaid;
	private long ballastMissing = -1L;
	private boolean missingLogged, mixedLogged;

	public TurretRingBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
	}

	// ---- state ----------------------------------------------------------------------------------------------------------

    List<PitchGroup> groups=List.of();
    public List<PitchGroup> groups(){return groups;}
    public PitchGroup groupAt(BlockPos pos){
        if(groups.isEmpty())return null;
        var local=pos.subtract(groupOrigin());
        for(var g:groups)if(g.cells.contains(local))return g;
        return null;
    }
    // Stored cells are build coordinates. The half-height displacement is pose-only.
    private BlockPos groupOffset = BlockPos.ZERO;
    public BlockPos groupOrigin(){ return TurretAssembler.pivot(worldPosition).offset(groupOffset); }
    public BlockPos groupCell(RingMountedCannon rc){
        return worldPosition.offset(rc.relAnchor).subtract(groupOrigin());
    }
    public boolean inGroup(RingMountedCannon rc, PitchGroup group){
        var local=groupCell(rc);
        if(group.cells.contains(local))return true;
        var gun=rc.entity();
        if(gun!=null && gun.getContraption()!=null)
            for(var cell:gun.getContraption().getBlocks().keySet())
                if(group.cells.contains(local.offset(cell)))return true;
        return false;
    }
    long nextCharge;
    float turretSlewDps;
    public double controlSpeed(double fallback){return turretSlewDps>0?turretSlewDps:fallback;}
    private boolean pitchPending;
    private long lastMotionSync = -100;
    public void pitchChanged(){setChanged();pitchPending=true;}
    public boolean crewAutomatic() { return crewAutomatic; }

	public boolean active() {
		return active;
	}

	public boolean stowing() {
		return stowing;
	}

	public int lostBlocks() {
		return lost;
	}

	public TurretLease lease() {
		return lease;
	}

	/**
	 * A live block of the active turret changed its state (a trunnion's support arm): its stand-in in the turning part,
	 * which is what is drawn, becomes {@code state} too (Create tells the clients). Nothing for a cell that is not live.
	 */
	public void refreshStandIn(BlockPos real, BlockState state) {
		CranePartEntity p = bodyAt(real);
		if (p == null || !active || !live.contains(real) || p.getContraption() == null) {
			return;
		}
		BlockPos local = real.subtract(TurretAssembler.pivot(worldPosition));
		StructureBlockInfo info = p.getContraption().getBlocks().get(local);
		if (info != null && !info.state().isAir() && info.state().getBlock() == state.getBlock() && info.state() != state) {
			p.setBlock(local.immutable(), new StructureBlockInfo(info.pos(), state, info.nbt()));
		}
	}

	/** P1b: the live blocks' positions (never modified in place). */
	public List<BlockPos> liveCells() {
		return live;
	}

	public boolean isLive(BlockPos pos) {
		return active && live.contains(pos);
	}

	public int ringSize() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof TurretRingBlock blk ? blk.ringSize() : 1;
	}

	public net.minecraft.core.Direction ringFacing() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof TurretRingBlock blk ? blk.facingOf(st) : net.minecraft.core.Direction.NORTH;
	}

	public List<BlockPos> footprint() {
		return TurretRingSpec.footprint(worldPosition, ringSize(), ringFacing());
	}

	/** Centre of the turret ring at pivot layer: what the turret turns about (world or shipyard). */
	public Vec3 pivotCentre() {
		return TurretRingSpec.pivotCenter(worldPosition, ringSize(), ringFacing());
	}

	public boolean isHalfHeight() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof TurretRingBlock blk && blk.halfHeight();
	}

	public boolean hasDockedRotor() {
		return dockedRotor;
	}

	public double dockVerticalOffset() {
		return dockedRotor ? (isHalfHeight() ? -1.5 : -1.0) : 0.0;
	}

	private double dockYawOffset() {
		if (!dockedRotor) {
			return 0.0;
		}
		return CraneRigMath.wrap(ringFacing().toYRot() - dockRotorFacing.toYRot());
	}

	public double[] partRotation(double yawDeg) {
		return rotation(yawDeg + dockYawOffset());
	}

	/** Contraption entity anchor at {@code yawDeg} so odd/even rings and docked rotors align cleanly around {@link #pivotCentre()}. */
	public Vec3 partAnchor(double yawDeg) {
		BlockPos pivot = TurretAssembler.pivot(worldPosition);
		double dockDy = dockedRotor ? (isHalfHeight() ? -1.5 : -1.0) : 0.0;
		Vec3 c = pivotCentre();
		net.minecraft.core.Direction localFac = dockedRotor ? dockRotorFacing : ringFacing();
		double[] lc = TurretRingSpec.centerOffset(ringSize(), localFac);
		double ldx = lc[0] - 0.5;
		double ldz = lc[1] - 0.5;
		double[] r = CraneRigMath.rotate(partRotation(yawDeg), ldx, 0.0, ldz);
		return new Vec3(c.x - 0.5 - r[0], pivot.getY() + dockDy, c.z - 0.5 - r[2]);
	}

	/** Scan directly above or nearby in the world (within 6.5 blocks) for a matching-size prefab {@link TurretRotorBlockEntity}. */
	@Nullable
	private TurretRotorBlockEntity findMatchingRotor(ServerLevel sl) {
		int size = ringSize();
		if (size < 2) {
			return null;
		}
		for (BlockPos cell : footprint()) {
			BlockPos above = cell.above();
			if (!sl.isLoaded(above)) continue;
			BlockPos rm = TurretRotorBlock.resolveMaster(sl, above);
			if (rm != null && sl.getBlockEntity(rm) instanceof TurretRotorBlockEntity rbe && rbe.ringSize() == size) {
				return rbe;
			}
		}
		Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, worldPosition);
		Vec3 worldCenter = ship != null
				? com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, pivotCentre(), false)
				: pivotCentre();
		if (worldCenter == null) {
			return null;
		}
		BlockPos centerPos = BlockPos.containing(worldCenter);
		TurretRotorBlockEntity best = null;
		double bestDist = 6.5 * 6.5;
		for (BlockPos p : BlockPos.betweenClosed(centerPos.offset(-6, -4, -6), centerPos.offset(6, 4, 6))) {
			if (!sl.isLoaded(p)) {
				continue;
			}
			if (sl.getBlockEntity(p) instanceof TurretRotorBlockEntity rbe && rbe.ringSize() == size) {
				double d = Vec3.atCenterOf(p).distanceToSqr(worldCenter);
				if (d < bestDist) {
					bestDist = d;
					best = rbe;
				}
			}
		}
		return best;
	}

	public boolean prefabReady(ServerLevel level) {
		return findMatchingRotor(level) != null;
	}

	/** Redstone activation on any cell of the ring footprint (rising edge assembles, falling edge stows when not seat-owned). */
	public void onRedstoneChanged() {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		boolean powered = false;
		for (BlockPos cell : footprint()) {
			if (sl.isLoaded(cell) && sl.hasNeighborSignal(cell)) {
				powered = true;
				break;
			}
		}
		if (powered == redstonePowered) {
			return;
		}
		redstonePowered = powered;
		setChanged();
		if (crewAutomatic) {
			return;
		}
		if (powered) {
			if (!active) {
				assemble();
			} else if (stowing) {
				stowing = false;
				if (servo != null) {
					servo.setTarget(0, servo.value(0));
				}
				commanded();
			}
		} else if (active && !stowing) {
			requestToggle(null);
		}
	}

	/** Yaw between the last two ticks (rendering). */
	public double yaw(float partialTicks) {
		CraneRigServo s = servo;
		return s == null ? 0.0 : s.value(0, partialTicks);
	}

	/** Current yaw (deg, see the class comment); 0 when not active. */
	public double yaw() {
		CraneRigServo s = servo;
		return s == null ? 0.0 : s.value(0);
	}

	public double yawTarget() {
		CraneRigServo s = servo;
		return s == null ? 0.0 : CraneRigMath.wrap(s.target(0));
	}

	public boolean turning() {
		CraneRigServo s = servo;
		return s != null && s.moving();
	}

	/** The turret's part entity (bound from its tick; the server also finds it by id); null when not active or not loaded. */
	@Nullable
	public CranePartEntity part() {
		CranePartEntity e = bound.get();
		if (e != null && e.isAlive()) {
			return e;
		}
		if (active && partId != null && level instanceof ServerLevel sl && sl.getEntity(partId) instanceof CranePartEntity p && p.isAlive() && mine(p)) {
			bound = new WeakReference<>(p);
			return p;
		}
		return null;
	}

	/** P2: the gun trunnions among this turret's live blocks (loaded ones). */
	public List<TurretTrunnionBlockEntity> trunnions() {
		List<TurretTrunnionBlockEntity> out = new ArrayList<>();
		if (level != null) {
			for (BlockPos p : live) {
				if (level.isLoaded(p) && level.getBlockEntity(p) instanceof TurretTrunnionBlockEntity t) {
					out.add(t);
				}
			}
		}
		return out;
	}

	/**
	 * Review M1: a part is this ring's only when it names this ring its owner - a copied ring (same saved part id: /clone,
	 * a creative pick with NBT, a blueprint copy) must not take the original's turret.
	 */
	private boolean mine(CranePartEntity p) {
		return worldPosition.equals(p.owner());
	}

	// ---- for the ship store / blueprint code (review B1) --------------------------------------------------------------------
	// BlueprintContraptionPrep finds these by name (isAssembled / disassemble / assemble), as on Create's bearings: an
	// active turret is stowed before its ship is captured (its part is an entity; a captured and re-spawned entity gets a
	// new id and its owner position does not move with the ship - the ring would never find it again) and activated again
	// after the ship is put back.

	public boolean isAssembled() {
		return active;
	}

	/** Stowed at once, as built: no turning back first (the caller is about to capture the ship's blocks). */
	@Override
	public void disassemble() {
		if (level instanceof ServerLevel sl && active && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			if (part() == null) {
				// re-review low item: the part entity has not come in with its chunk yet - stowing now would clear the
				// table and leave the turret's blocks in an entity nobody owns. Said, nothing changed.
				LOG.warn("[turret] ring {}: asked to stow for a ship capture but its part {} is not loaded yet - left active", worldPosition.toShortString(), partId);
				return;
			}
			putBack(sl, true, null);
		}
	}

	/** Activated from this block entity's next tick (nothing when already active). */
	public void assemble() {
		// review M5: "activate unless active", decided when it runs - never a toggle that could stow what something else activated
		assembleNextTick = true;
	}

	/** Local → world (shipyard) rotation of the turret at {@code yawDeg}: about +Y by −yaw (Minecraft's yaw turns the other way). */
	public static double[] rotation(double yawDeg) {
		return CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yawDeg);
	}

	static CraneRigServo freshServo() {
		CraneRigServo s = new CraneRigServo(new int[] {CraneRigLayout.ROOT}, new int[0]);
		s.setSpeed(0, SLEW_DEFAULT);
		return s;
	}

	// ---- commands (server) ----------------------------------------------------------------------------------------------

	/**
	 * Lay the turret to {@code yawDeg} at {@code slewDps} (NaN: keep the speed) for writer {@code who}
	 * ({@link TurretLease}). False: not active, stowing, not finite, or a higher writer holds the turret. The turret takes
	 * the shorter way round.
	 */
	public boolean command(int who, double yawDeg, double slewDps) {
		CraneRigServo s = servo;
		if (s == null || level == null || level.isClientSide() || !Double.isFinite(yawDeg)) {
			return false;
		}
		if (!TurretLeaseRules.write(lease, who, level.getGameTime(), active, stowing)) {
			return false;
		}
		double before = s.target(0), speedBefore = s.speed(0);
		if (Double.isFinite(slewDps)) {
			s.setSpeed(0, Math.max(0.5, Math.min(SLEW_MAX, slewDps)));
		}
		s.setTarget(0, s.value(0) + CraneRigMath.wrap(yawDeg - s.value(0)));
		if (Math.abs(s.target(0) - before) > 1.0e-6 || Math.abs(s.speed(0) - speedBefore) > 1.0e-6) {
            double oldDelta=CraneRigMath.wrap(before-s.value(0));
            double delta=CraneRigMath.wrap(s.target(0)-s.value(0));
            long elapsed=level.getGameTime()-lastMotionSync;
            if(elapsed>=3 || oldDelta*delta<0 || Math.abs(s.speed(0)-speedBefore)>.01
                    || Math.abs(CraneRigMath.wrap(delta-oldDelta))>30) commanded();
            else pitchPending=true;
		}
		return true;
	}

	/** Stop where it is (the explicit stop a writer owes on letting go, TK-018 #7) and release {@code who}'s lease. */
	public void halt(int who) {
		CraneRigServo s = servo;
		if (active && !stowing && s != null && level != null && !level.isClientSide() && lease.holder(level.getGameTime()) <= who) {
			if (s.moving()) {
				s.setTarget(0, s.value(0));
				commanded();
			}
		}
		lease.release(who);
	}

	private void commanded() {
        if(level!=null)lastMotionSync=level.getGameTime();
        pitchPending=false;
		syncAge = 0;
		setChanged();
		sendData();
	}

	/** A player's click: activated / stowed from this block entity's next tick (as Create's bearing). */
	public void requestToggle(@Nullable ServerPlayer player) {
		if (active && !stowing && player != null && level instanceof ServerLevel sl
				&& com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, worldPosition) != null) {
			long now = sl.getGameTime();
			if (!player.getUUID().equals(mergeConfirmBy) || now > mergeConfirmUntil) {
				mergeConfirmBy = player.getUUID();
				mergeConfirmUntil = now + 100L;
				player.displayClientMessage(
						net.minecraft.network.chat.Component.literal("炮塔动态结构合并进VS结构可能会卡掉原VS结构的方块，若确认请再次点击座圈方块")
								.withStyle(net.minecraft.ChatFormatting.RED),
						true);
				return;
			}
			mergeConfirmBy = null;
			mergeConfirmUntil = Long.MIN_VALUE;
		}
		toggleNextTick = true;
		toggleBy = player == null ? null : player.getUUID();
	}

	private void toggle(@Nullable ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (active) {
			// turned back as built first; the blocks go back when it gets there (tick)
			CraneRigServo s = servo;
			if (s != null && !stowing) {
				stowing = true;
				s.setSpeed(0, Math.max(s.speed(0), 45.0));
				s.setTarget(0, s.value(0) + CraneRigMath.wrap(0.0 - s.value(0)));
				for (TurretTrunnionBlockEntity t : trunnions()) {
					t.ceaseFire();
					t.lay(0.0, Double.NaN);   // P2: the guns come level while the turret turns back - the turret's own write, no lease (P3T H2)
				}
				ceaseFireMountedCannons(sl);
				if (player != null) {
					player.displayClientMessage(TurretAssembler.msg("stowing"), true);
				}
				commanded();
			}
			return;
		}
		if (adoptJammed(sl, player)) {
			return;
		}
		// P5: the ship weighed before the turret's blocks leave its shipyard
		Object ballastShip = com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, worldPosition);
		double[] weighed = TurretBallastLoad.reading(ballastShip);
		TurretAssembly o;
		boolean usedRotor = false;
		net.minecraft.core.Direction usedRotorFac = ringFacing();
		boolean remoteDock = false;
		try {
			TurretRotorBlockEntity rotor = findMatchingRotor(sl);
			groupOffset = BlockPos.ZERO;
			boolean directRotor = rotor != null && footprint().contains(rotor.getBlockPos().below()) && rotor.getBlockPos().getY() == worldPosition.getY() + 1
					&& com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, rotor.getBlockPos()))
					== com.yourname.radaraddon.vs2.VsPhysics.shipId(ballastShip);
			if (directRotor) {
				dockedRotor = true;
				dockRotorFacing = rotor.rotorFacing();
				groupOffset = rotor.getBlockPos().subtract(TurretAssembler.pivot(worldPosition));
				usedRotor = true;
				usedRotorFac = dockRotorFacing;
				o = TurretAssembler.assembleFromRotor(sl, worldPosition, rotor.getBlockPos(), rotor.footprint(),
						dockRotorFacing, false, partAnchor(0.0), partRotation(0.0));
			} else {
				dockedRotor = false;
				o = TurretAssembler.assemble(sl, worldPosition);
				if (!o.ok() && rotor != null) {
					BlockPos movedRotor = TurretAssembler.relocatePrefabTurret(sl, worldPosition, ringSize(), ringFacing(),
							rotor.getBlockPos(), rotor.footprint(), rotor.rotorFacing());
					if (movedRotor == null) {
						o = TurretAssembly.failed(TurretAssembler.msg("dock_blocked"));
					} else {
						dockedRotor = true;
						dockRotorFacing = ringFacing();
						usedRotor = true;
						usedRotorFac = ringFacing();
						remoteDock = true;
						groupOffset = movedRotor.subtract(TurretAssembler.pivot(worldPosition));
					List<BlockPos> movedFp = TurretRingSpec.footprint(movedRotor, ringSize(), ringFacing());
						o = TurretAssembler.assembleFromRotor(sl, worldPosition, movedRotor, movedFp,
								ringFacing(), false, partAnchor(0.0), partRotation(0.0));
						if (o.ok()) {
							o = new TurretAssembly(true, o.part(), o.glue(), o.live(), o.blocks(),
									TurretAssembler.msg("docked", ringSize(), ringSize(), o.blocks() + o.live().size()), o.cannons());
						}
					}
				}
			}
		} catch (RuntimeException e) {
			// a throw here must not take the server down with the click; logged in full
			LOG.error("[turret] activating at {} failed", worldPosition.toShortString(), e);
			o = TurretAssembly.failed(TurretAssembler.msg("internal_error"));
		}
		if (!o.ok()) {
			dockedRotor = false;
		} else if (usedRotor) {
			dockedRotor = true;
			dockRotorFacing = usedRotorFac;
			if (remoteDock) {
				sl.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.ANVIL_PLACE,
						net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.15F);
			}
		}
		if (o.ok()) {
			active = true;
			partId = o.part();
			glue = o.glue();
			live = o.live();
            TurretFrames.track(this);
            TurretBearings.tick(this);
			servo = freshServo();
			follow = null;
			bound = new WeakReference<>(null);
			stowing = false;
			lost = 0;
			partial.clear();
			measureBallast(ballastShip, weighed);   // P5: before the guns - each trunnion weighs its own
			// P2: every trunnion in the turret puts its cannon together (CBC's own assembly); a miss is told, the turret stays
			for (TurretTrunnionBlockEntity t : trunnions()) {
				net.minecraft.network.chat.Component said = t.assembleGun(this);
				if (!t.running() && player != null) {
					player.sendSystemMessage(said);
				}
			}
			assembleMountedCannons(sl, o.cannons());

		}
		if (player != null) {
			player.displayClientMessage(o.message(), true);
		}
		commanded();
	}

	private void putBack(ServerLevel sl, boolean force, @Nullable ServerPlayer player) {
		if(!PitchParts.canRestore(sl,worldPosition,groupOrigin(),part(),groups)){
			stowing=false;
			if(player!=null)player.displayClientMessage(TurretAssembler.msg("part_missing"),true);
			return;
		}
		TurretAssembly o;
		try {
            TurretBearings.disassemble(this);
			for (TurretTrunnionBlockEntity t : trunnions()) {
				t.disassembleGun();   // P2: the guns first, as built
			}
			if(!PitchParts.restore(sl,worldPosition,groupOrigin(),part(),groups)){stowing=false;return;}
            disassembleMountedCannons(sl);
			o = TurretAssembler.disassemble(sl, worldPosition, part(), glue, live, force);
		} catch (RuntimeException e) {
			LOG.error("[turret] stowing at {} failed", worldPosition.toShortString(), e);
			o = TurretAssembly.failed(TurretAssembler.msg("internal_error"));
		}
		if (o.ok()) {
			clearTable();
		} else {
			stowing = false;
		}
		if (player != null) {
			player.displayClientMessage(o.message(), true);
		}
		commanded();
	}

	/**
	 * P5: what the turret's blocks took off the ship, from the reading before the assembly and one now (VS's inertia data
	 * follows a block change within the call - measured, card §2). Nothing on a ship that rides on wheels or legs.
	 */
	private void measureBallast(@Nullable Object ship, @Nullable double[] before) {
		ballastMass = 0.0;
		ballastRel = new double[3];
		ballastBlocks = 0;
		ballastNow = 0;
		ballastMissing = -1L;
		if (ship == null) {
			return;
		}
		if (!TurretBallastLoad.applies(ship)) {
			LOG.info("[turret] ring {}: no weight put back - the ship rides on wheels, tracks or legs (its suspension goes by VS's own mass)", worldPosition.toShortString());
			return;
		}
		double[] after = TurretBallastLoad.reading(ship);
		double[] r = TurretBallastLoad.removed(before, after, worldPosition);
		if (r == null) {
			LOG.info("[turret] ring {}: no weight put back - the ship's mass could not be read or nothing left it (before {}, after {})", worldPosition.toShortString(),
					before == null ? "unreadable" : String.valueOf(before[0]), after == null ? "unreadable" : String.valueOf(after[0]));
			return;
		}
		ballastMass = r[0];
		ballastRel = new double[] {r[1], r[2], r[3]};
		LOG.info("[turret] ring {}: ship {} kg -> {} kg; {} kg of turret put back as weight, centre {} / {} / {} from the pivot", worldPosition.toShortString(), before[0], after[0],
				ballastMass, ballastRel[0], ballastRel[1], ballastRel[2]);
		setChanged();
	}

	/** P5, every server tick: this turret's share said on its ship, or taken back the moment it no longer holds. */
	private void ballastTick(ServerLevel sl) {
		if (!active || !(ballastMass > 0.0)) {
			return;
		}
		CranePartEntity p = part();
		long now = sl.getGameTime();
		if (p != null) {
			ballastMissing = -1L;
			if (ballastBlocks <= 0 || now % 5L == 0L || ballastNow <= 0) {
				int weight=TurretBallastLoad.weigh(this,p,pitchShift);
				if(weight>=0)ballastNow=weight;
				if (ballastBlocks <= 0 && ballastNow > 0) {
					ballastBlocks = ballastNow;
					setChanged();
				}
			}
		} else if (!sl.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(TurretAssembler.pivot(worldPosition)))) {
			// review 8.5 (low): where the part should be has not loaded its entities yet - not "missing"; the clock starts when it has
			ballastMissing = -1L;
		} else if (ballastMissing < 0L) {
			ballastMissing = now;
		}
		// the part not bound yet (just activated, just loaded): whole; missing for 10 s: no longer said
		boolean whole = ballastBlocks <= 0 || p == null;
		boolean say = TurretBallast.say(p != null, ballastMissing < 0L ? 0L : now - ballastMissing);
		double[] centre=ballastRel;
		if(!whole && !groups.isEmpty())centre=new double[]{centre[0]+pitchShift[0],centre[1]+pitchShift[1],centre[2]+pitchShift[2]};
		if (say && TurretBallastLoad.say(sl, worldPosition, worldPosition.asLong(), ballastMass, centre, whole ? 1 : ballastNow, whole ? 1 : ballastBlocks, yaw())) {
			ballastSaid = true;
		} else if (ballastSaid) {
			TurretBallastLoad.drop(sl, worldPosition, worldPosition.asLong());
			ballastSaid = false;
		}
	}

	/** P5 (tests, logs): {mass kg, rel x, y, z, blocks at activation, blocks now}. */
	public double[] ballast() {
		return new double[] {ballastMass, ballastRel[0], ballastRel[1], ballastRel[2], ballastBlocks, ballastNow};
	}

	private void clearTable() {
		// P5: the one place this ring takes its load back - and only while it still holds it (a jam hands it to the wreck first)
		if (ballastMass > 0.0 || ballastSaid) {
			TurretBallastLoad.drop(level, worldPosition, worldPosition.asLong());
		}
		ballastMass = 0.0;
		ballastRel = new double[3];
		ballastBlocks = 0;
		ballastNow = 0;
		ballastSaid = false;
		ballastMissing = -1L;
		active = false;
		partId = null;
		servo = null;
		follow = null;
		bound = new WeakReference<>(null);
		glue = List.of();
		live = List.of();
		stowing = false;
		dockedRotor = false;
		dockRotorFacing = net.minecraft.core.Direction.NORTH;
		mountedCannons.clear();
		partial.clear();
		TurretHits.forget(this);
		TurretFrames.forget(this);
	}

	/** Broken (Create calls this only when not unloading the chunk): the turret goes back into the world as built. */
	@Override
	public void remove() {
		super.remove();
		if (level instanceof ServerLevel sl && active && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			if (TurretCookoff.byFire(hitTick, sl.getGameTime()) && part()!=null) {
				// §10 (user 11-18): the ring was shot away - with ammunition in the turret it goes off and the turret is
				// blown off; without, the turret jams where it stands
				try {
					cookoff(sl, true);
				} catch (RuntimeException e) {
					LOG.error("[turret] cook-off at {} failed", worldPosition.toShortString(), e);
				}
				clearTable();
				return;
			}
			try {
                TurretBearings.disassemble(this);
				for (TurretTrunnionBlockEntity t : trunnions()) {
					t.disassembleGun();
				}
				PitchParts.recover(sl,worldPosition,groupOrigin(),part(),groups);
                disassembleMountedCannons(sl);
				TurretAssembler.disassemble(sl, worldPosition, part(), glue, live, true);
			} catch (RuntimeException e) {
				LOG.error("[turret] putting back (ring broken) at {} failed", worldPosition.toShortString(), e);
			}
			clearTable();
		}
	}

	// ---- hits (server) --------------------------------------------------------------------------------------------------

	/**
	 * A block of the active turret is destroyed (local cell of the part): it becomes air in the part, on every client
	 * through Create's own block-change packet; the part's collision is rebuilt. False when there was nothing there.
	 */
	public boolean breakBlock(BlockPos local) {
		return breakBlock(local, null);
	}

	/**
	 * As {@link #breakBlock(BlockPos)}; what the block held (Create's mounted storage: a chest, a barrel) drops at
	 * {@code dropAt} (world; null: the turret's pivot) as it does when the same block is shot off a hull, and whoever sat
	 * on a seat there is put down (review H1).
	 */
	public boolean breakBlock(BlockPos local, @Nullable Vec3 dropAt) {
		return breakBlock(local, dropAt, true, 0.0);
	}

	/**
	 * As above, for a round: {@code bigRound} false = an autocannon broke the block. An ammunition store then goes off
	 * only with {@link TurretCookoff#storeChance} against {@code roll} (uniform in [0, 1)); otherwise it spills.
	 */
	public boolean breakBlock(BlockPos local, @Nullable Vec3 dropAt, boolean bigRound, double roll) {
		return breakBlock(bodyAt(worldPosition.above().offset(local)),local,dropAt,bigRound,roll);
	}

	private CranePartEntity bodyAt(BlockPos real) {
		var group=groupAt(real);
		return group!=null && group.partId!=null ? group.child() : part();
	}

	boolean breakBlock(CranePartEntity p, BlockPos local, @Nullable Vec3 dropAt, boolean bigRound, double roll) {
		if (p == null || level == null || level.isClientSide()) {
			return false;
		}
		Contraption c = p.getContraption();
		StructureBlockInfo info = c == null ? null : c.getBlocks().get(local);
		if (info == null || info.state().isAir()) {
			return false;
		}
		// a live block's stand-in: its store is the real block's (the ammunition rack, an autoloader), read where it stands
		BlockPos liveReal = TurretAssembler.pivot(worldPosition).offset(local);
		if (live.contains(liveReal) && !level.isLoaded(liveReal)) return false;
		net.minecraft.world.level.block.entity.BlockEntity liveBe = live.contains(liveReal)
				? com.yourname.radaraddon.world.ExistingBlockEntities.get(level, liveReal) : null;
		double liveUnits = liveBe == null ? 0.0 : TurretAmmo.units(liveBe.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null));
		com.yourname.radaraddon.magazine.MagazineZone magazine = liveBe instanceof com.yourname.radaraddon.block.entity.MagazineBlockEntity m ? m.zone() : null;
		if (magazine != null) liveUnits += TurretAmmo.units(magazine.rack.shells);
		boolean goesOff = TurretCookoff.storeCooksOff(bigRound, TurretAmmo.units(p, local) + liveUnits, roll);
		if (goesOff && liveUnits > 0.0) {
			// the real block must outlive this call: the cook-off (next tick) counts and uses up what it holds; broken after it
			cookoffNextTick = true;
			storeCell = null;
			storeAt = dropAt;
			storeLive = liveReal.immutable();
			p.setBlock(local.immutable(), new StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null));
			c.invalidateColliders();
			partial.remove(local.asLong());
			lost++;
			setChanged();
			return true;
		}
		if (goesOff) {
			// §10 (user 11-18 "2 也要能殉爆", option "乙"): an ammunition store shot through - nothing spills, the turret's
			// ammunition goes off. A big round: always; an autocannon: by chance, else the ammunition spills below
			cookoffNextTick = true;
			storeCell = local.immutable();
			storeAt = dropAt;
		} else {
			TurretStorageDrops.spill((ServerLevel) level, p, local, dropAt != null ? dropAt : dropPoint());
		}
		p.setBlock(local.immutable(), new StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null));
		c.invalidateColliders();
		// P1b: a live block's stand-in was shot away - the real block goes with it
		BlockPos real = TurretAssembler.pivot(worldPosition).offset(local);
		if (live.contains(real)) {
			dropLive(real);
			if (TurretRegistry.isLiveBlock(level.getBlockState(real))) {
				level.destroyBlock(real, false);
			}
			sendData();
		}
		partial.remove(local.asLong());
		lost++;
		setChanged();
		return true;
	}

	// ---- §10 cook-off, §10.1 putting a blown-off turret back ------------------------------------------------------------------

	/**
	 * The ring block was struck by a cannon round, caught in an explosion or is being broken by the destruction service
	 * (from the block, {@link TurretHits}, DestructionBreaker; see {@link #remove()}): good for this tick only.
	 */
	public void markHit() {
		if (level != null) {
			hitTick = level.getGameTime();
		}
	}

	/**
	 * The turret's ammunition is asked: none - with the ring gone the turret jams where it stands (a new ring takes it
	 * over); some - it goes off (one blast of the destruction service at the pivot, power by {@link TurretCookoff}) and the
	 * turret is blown off ({@link TurretWrecks}). Guns go back as blocks first; live blocks stay on the hull, their
	 * stand-ins leave the part.
	 */
	private boolean cookoff(ServerLevel sl, boolean ringGone) {
		CranePartEntity p = part();
		if (p == null) {
			return false;
		}
		// the turret's storages and its live blocks' stores (the ammunition rack stays a block on the hull, but it is the
		// turret's ammunition: it goes off with it and is used up by the blast - not once more by the rack's own rules)
		List<net.minecraftforge.items.IItemHandler> racks = TurretGunPort.liveStores(this);
		for (BlockPos real : live) {
			if (com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, real) instanceof com.yourname.radaraddon.block.entity.MagazineBlockEntity mag
					&& mag.zone() != null && !racks.contains(mag.zone().rack.shells)) racks.add(mag.zone().rack.shells);
		}
		double units = TurretAmmo.units(p);
		for (net.minecraftforge.items.IItemHandler h : racks) {
			units += TurretAmmo.units(h);
		}
		double power = TurretCookoff.power(units);
		if (power <= 0.0 && !ringGone) {
			return false;
		}
		TurretBearings.disassemble(this);
		disassembleMountedCannons(sl);
		for (TurretTrunnionBlockEntity t : trunnions()) {
			t.disassembleGun();
		}
		BlockPos pivot = TurretAssembler.pivot(worldPosition);
		for (BlockPos real : live) {
			BlockPos local = real.subtract(pivot);
			var body=bodyAt(real);
			StructureBlockInfo info = body==null?null:body.getContraption().getBlocks().get(local);
			if (info != null && !info.state().isAir()) {
				body.setBlock(local, new StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null));
			}
			BlockState st = sl.isLoaded(real) ? sl.getBlockState(real) : null;
			if (st != null && st.hasProperty(TurretRegistry.CARRIED) && st.getValue(TurretRegistry.CARRIED)) {
				sl.setBlock(real, st.setValue(TurretRegistry.CARRIED, false), 2 | 16);
			}
		}
		p.getContraption().invalidateColliders();
		double yaw = yaw();
		if (power <= 0.0) {
			// P5: the wreck goes on carrying the turret's weight - handed over without a gap: the ring lets go of its
			// figures first (so clearTable takes nothing back), jam() says the load in this very call
			PitchParts.recover(sl,worldPosition,groupOrigin(),p,groups);
			double mass = ballastMass;
			double[] rel = ballastRel;
			int blocks = ballastBlocks > 0 ? ballastBlocks : TurretBallastLoad.blocks(p, pivot, List.of());
			ballastMass = 0.0;
			ballastRel = new double[3];
			ballastBlocks = 0;
			ballastSaid = false;
			TurretWrecks.jam(sl, worldPosition, p, yaw, glue, mass, rel, blocks);
			return true;
		}
		Vec3 centre = dropPoint();
		TurretAmmo.consume(p);
		for (net.minecraftforge.items.IItemHandler h : racks) {
			TurretAmmo.consume(h);
		}
		PitchParts.recover(sl,worldPosition,groupOrigin(),p,groups);
		TurretWrecks.blowOff(sl, worldPosition, p, yaw, glue, sl.getGameTime() ^ worldPosition.asLong());
		LOG.info("[turret] ring {}: {} units of ammunition went off, power {} at {}", worldPosition.toShortString(), units, power, centre);
		TurretBlast.at(sl, centre, power);
		return true;
	}

	/**
	 * §10.1: a wrench held on this (stowed) ring while its blown-off turret lies within reach - one call per click (a held
	 * use repeats every 4 ticks). False: nothing of this ring's to put back (the click is an ordinary one).
	 */
	public boolean repairClick(ServerPlayer player) {
		if (active || !(level instanceof ServerLevel sl)) {
			return false;
		}
		CranePartEntity wreck = TurretWrecks.find(sl, worldPosition, TurretWrecks.BLOWN);
		if (wreck == null) {
			return false;
		}
		if (TurretWrecks.flying(wreck)) {
			player.displayClientMessage(TurretAssembler.msg("wreck_flying"), true);
			return true;
		}
		reattach = TurretCookoff.reattachStep(reattach, reattachAt, sl.getGameTime());
		reattachAt = sl.getGameTime();
		if (reattach < TurretCookoff.REATTACH_CLICKS) {
			player.displayClientMessage(TurretAssembler.msg("reattaching", reattach * 100 / TurretCookoff.REATTACH_CLICKS), true);
			return true;
		}
		reattach = 0;
		List<AABB> wreckGlue = TurretWrecks.glue(wreck);
		TurretWrecks.clear(wreck);
		TurretAssembly o;
		try {
			// back on the ring as built, as blocks (a stow); the player activates it as usual afterwards
			o = TurretAssembler.disassemble(sl, worldPosition, wreck, wreckGlue, List.of(), true);
		} catch (RuntimeException e) {
			LOG.error("[turret] putting the blown-off turret back at {} failed", worldPosition.toShortString(), e);
			o = TurretAssembly.failed(TurretAssembler.msg("internal_error"));
		}
		player.displayClientMessage(o.ok() ? TurretAssembler.msg("reattached", o.blocks()) : o.message(), true);
		return true;
	}

	/** §10: a turret that jammed when its ring was shot away (no ammunition) is taken over by this new ring, turned as it is. */
	private boolean adoptJammed(ServerLevel sl, @Nullable ServerPlayer player) {
		CranePartEntity wreck = TurretWrecks.find(sl, worldPosition, TurretWrecks.JAM);
		if (wreck == null) {
			return false;
		}
		double yaw = TurretWrecks.yaw(wreck);
		glue = List.copyOf(TurretWrecks.glue(wreck));
		double[] carried = TurretWrecks.ballast(wreck);   // P5: {mass, rel x, y, z, blocks}, before the marker goes
		TurretWrecks.clear(wreck);
		wreck.setOwner(worldPosition);
		active = true;
		partId = wreck.getUUID();
		live = List.of();
		servo = freshServo();
		servo.load(0, yaw, yaw, Double.NaN, Double.NaN, Double.NaN);
		follow = null;
		bound = new WeakReference<>(wreck);
		stowing = false;
		lost = 0;
		partial.clear();
		if (player != null) {
			player.displayClientMessage(TurretAssembler.msg("unjammed"), true);
		}
		LOG.info("[turret] ring {} took over its jammed turret (part {}) at yaw {}", worldPosition.toShortString(), partId, yaw);
		// P5: the wreck's load is this ring's again, under the same key (never twice), said in this very call
		ballastMass = carried[0];
		ballastRel = new double[] {carried[1], carried[2], carried[3]};
		ballastBlocks = (int) carried[4];
		ballastNow = 0;
		ballastMissing = -1L;
		ballastSaid = false;
		ballastTick(sl);
		commanded();
		return true;
	}

	/** The pivot centre in the world (through the ship when the ring stands on one). */
	private Vec3 dropPoint() {
		Vec3 c = pivotCentre();
		Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, worldPosition);
		Vec3 w = ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, c, false);
		return w == null ? c : w;
	}

	private void dropLive(BlockPos real) {
		List<BlockPos> left = new ArrayList<>(live);
		left.remove(real);
		live = List.copyOf(left);
		TurretFrames.forget(this);
	}

	/**
	 * P1b, server, every {@link #REBIND_TICKS}: a live block that is no longer there (broken, replaced) loses its stand-in
	 * in the part.
	 */
	private void checkLive() {
		if (live.isEmpty() || level == null || level.getGameTime() % REBIND_TICKS != 0L) {
			return;
		}
		for (BlockPos real : live) {
			if (level.isLoaded(real) && !TurretRegistry.isLiveBlock(level.getBlockState(real))) {
				dropLive(real);
				CranePartEntity p = part();
				BlockPos local = real.subtract(TurretAssembler.pivot(worldPosition));
				if (p != null && p.getContraption().getBlocks().containsKey(local)) {
					StructureBlockInfo info = p.getContraption().getBlocks().get(local);
					p.setBlock(local, new StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null));
					p.getContraption().invalidateColliders();
				}
				setChanged();
				sendData();
				return;   // the list changed; the rest next time
			}
		}
	}

	/** Adds autocannon damage to a turret block; the new total. */
	public int addPartial(BlockPos local, int damage) {
		int total = partial.merge(local.asLong(), Math.max(0, damage), Integer::sum);
		setChanged();
		return total;
	}

	/**
	 * CBC's partial damage wears off: every {@link #PARTIAL_HEAL_TICKS} game ticks each damaged block loses
	 * {@link #PARTIAL_HEAL} (CBC 5.8.2 PartialBlockDamageManager.tick: 3 every 20 ticks) - the same here, or a turret block
	 * would fall to fewer autocannon rounds than the same block on the hull.
	 */
	private void healPartial(long gameTime) {
		if (partial.isEmpty() || gameTime % PARTIAL_HEAL_TICKS != 0L) {
			return;
		}
		partial.replaceAll((cell, damage) -> damage - PARTIAL_HEAL);
		partial.values().removeIf(damage -> damage <= 0);
		setChanged();
	}

	// ---- parts ----------------------------------------------------------------------------------------------------------

	@Override
	public boolean bindPart(CranePartEntity part) {
        if(active && mine(part))for(var g:groups)if(part.getUUID().equals(g.partId)){g.part=part;return true;}
		if (active && partId != null && partId.equals(part.getUUID()) && mine(part)) {
			bound = new WeakReference<>(part);
			missingSince = -1L;
			return true;
		}
		// Review M2 (TK-016 pit 14): entities and chunks are saved in separate files. After a crash the chunk can be the
		// older one: the turret's blocks are in the world again AND its part entity exists. Saying "not mine" makes the
		// part put itself back over those blocks (Create drops what is in the way: everything twice). Decide by the cells:
		// all still hold the part's blocks -> the part is the duplicate, discarded; none do -> not ours, it puts itself
		// back (false); mixed -> kept where it is, never posed, and logged - nothing is written either way.
		if (!active && level instanceof ServerLevel && mine(part) && part.getContraption() != null) {
			int same = 0, other = 0;
			BlockPos pivot = TurretAssembler.pivot(worldPosition);
			for (Map.Entry<BlockPos, StructureBlockInfo> en : part.getContraption().getBlocks().entrySet()) {
				if (en.getValue().state().isAir()) {
					continue;
				}
				BlockPos at = pivot.offset(en.getKey());
				if (!level.isLoaded(at)) {
					return true;   // cannot tell yet: held, asked again next tick
				}
				if (level.getBlockState(at).getBlock() == en.getValue().state().getBlock()) {
					same++;
				} else {
					other++;
				}
			}
			if (same > 0 && other == 0) {
				LOG.warn("[turret] ring {}: a part entity of this stowed ring found with all {} of its blocks still in the world (a crash between saves?): the duplicate entity is removed, the blocks stay",
						worldPosition.toShortString(), same);
				part.setOwner(null);
				part.discard();
				return true;
			}
			if (same > 0) {
				if (!mixedLogged) {
					mixedLogged = true;
					LOG.warn("[turret] ring {}: a part entity of this stowed ring overlaps blocks in the world ({} cells the same, {} different): left as it is, nothing put back - remove it by hand",
							worldPosition.toShortString(), same, other);
				}
				return true;
			}
		}
		return false;
	}

	/** RIG-S1 (as the crane / limb base): a part in a chunk this side has not loaded does not tick, so it never claims us. */
	private void rebind() {
		if (level == null || partId == null || level.getGameTime() % REBIND_TICKS != 0L) {
			return;
		}
		CranePartEntity have = bound.get();
		if (have != null && have.isAlive()) {
			return;
		}
		if (level instanceof ServerLevel sl) {
			if (sl.getEntity(partId) instanceof CranePartEntity e && e.isAlive() && mine(e)) {
				bound = new WeakReference<>(e);
				missingSince = -1L;
			} else if (level.isLoaded(TurretAssembler.pivot(worldPosition))) {
				// review M2: active, the pivot chunk loaded, no part - said once (not put right by itself: no second copy)
				if (missingSince < 0L) {
					missingSince = level.getGameTime();
				} else if (!missingLogged && level.getGameTime() - missingSince > 200L) {
					missingLogged = true;
					LOG.warn("[turret] ring {} is active but its part {} has not been found for 10 s (lost in a crash between saves, or removed): stowing will only put the glue back",
							worldPosition.toShortString(), partId);
				}
			}
			return;
		}
		BlockPos pivot = TurretAssembler.pivot(worldPosition);
		UUID id = partId;
		for (CranePartEntity e : level.getEntitiesOfClass(CranePartEntity.class, new AABB(pivot).inflate(REBIND_REACH), c -> c.isAlive() && id.equals(c.getUUID()) && mine(c))) {
			bound = new WeakReference<>(e);
			break;
		}
	}

    /** Occupied seats auto-assemble the turret if stowed, and NEVER auto-stow on dismount (turret stays dynamic). */
    private void crewTick(ServerLevel sl) {
        long now = sl.getGameTime();
        if (crewReadyAt == Long.MIN_VALUE) crewReadyAt = now + TurretCrewRules.LOAD_GRACE;
        boolean occupied = crewOccupancy.occupied(sl, this);
        if (!occupied) {
            return;
        }
        if (stowing) {
            stowing = false;
            if (servo != null) servo.setTarget(0, servo.value(0));
            commanded();
        } else if (!active && now >= crewRetryAt) {
            crewRetryAt = now + 40;
            toggle(null);
        }
    }

	// ---- tick -----------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
        if (level instanceof ServerLevel sl) crewTick(sl);
		if (toggleNextTick && level instanceof ServerLevel sl) {
			toggleNextTick = false;
			toggle(toggleBy == null ? null : sl.getServer().getPlayerList().getPlayer(toggleBy));
			toggleBy = null;
		}
		if (assembleNextTick && level instanceof ServerLevel) {
			assembleNextTick = false;
			if (!active) {
				toggle(null);
			}
		}
		if (cookoffNextTick && level instanceof ServerLevel sl) {
			cookoffNextTick = false;
			BlockPos spillCell = storeCell;
			Vec3 spillAt = storeAt;
			BlockPos brokenLive = storeLive;
			storeCell = null;
			storeAt = null;
			storeLive = null;
			if (active) {
				boolean went = false;
				CranePartEntity p = part();
				try {
					went = cookoff(sl, false);
					// what else the pierced store held (the ammunition is gone with the blast) drops where it was hit
					if (p != null && spillCell != null) {
						TurretStorageDrops.spill(sl, p, spillCell, spillAt != null ? spillAt : dropPoint());
					}
				} catch (RuntimeException e) {
					LOG.error("[turret] cook-off at {} failed", worldPosition.toShortString(), e);
				}
				if (went && brokenLive != null && level.isLoaded(brokenLive) && TurretRegistry.isLiveBlock(level.getBlockState(brokenLive))) {
					level.destroyBlock(brokenLive, false);   // the store that was shot through, now empty of ammunition
				}
				if (!went) {
					// pre-review low item: nothing went off (the part is not loaded, the ammunition is gone) - the turret stays this ring's
					return;
				}
				clearTable();
				commanded();
				return;
			}
		}
		if (level instanceof ServerLevel sl) {
			ballastTick(sl);
		}
		CraneRigServo s = servo;
		if (!active || s == null) {
			return;
		}
		boolean client = level.isClientSide();
		CraneRigFollow f = follow;
		if (client && f != null) {
			f.tick(s);
		} else {
			s.step();
		}
		rebind();
		CranePartEntity e = bound.get();
		if (e != null && e.isAlive()) {
			e.beforePose();
			e.setPose(partAnchor(s.value(0)), partRotation(s.value(0)));
		}
		for(var group:groups)group.advance();
        PitchParts.pose(this,s.value(0));
        poseMountedCannons(s.value(0), false);
		if (!client) {
			tickMountedCannons((ServerLevel) level);
		}
        TurretBearings.tick(this);
		if (!live.isEmpty()) {
			TurretFrames.track(this);
		}
		if (client) {
			return;
		}
		ServerLevel sl = (ServerLevel) level;
		TurretHits.track(this);
		checkLive();
		healPartial(sl.getGameTime());
		boolean moving = s.moving();
		if (stowing && !moving && Math.abs(CraneRigMath.wrap(s.value(0))) < 1.0e-6 && gunsLevel()) {
			putBack(sl, false, null);
			return;
		}
		if (moving && ++syncAge >= SYNC_TICKS || !moving && wasMoving || pitchPending && sl.getGameTime()-lastMotionSync>=3) {
            pitchPending=false;lastMotionSync=sl.getGameTime();
			// turning: the client's follower is told at least every SYNC_TICKS; stopped: saved where it stopped, told once
			syncAge = 0;
			setChanged();
			sendData();
		}
		wasMoving = moving;
	}

	/** P2: every gun of the turret is level and at rest (the turret is only put back then). */
	private boolean gunsLevel() {
        if (!TurretBearings.level(this)) return false;
		for (TurretTrunnionBlockEntity t : trunnions()) {
			if (t.running() && (t.elevating() || Math.abs(t.pitch()) > 1.0e-6)) {
				return false;
			}
		}
		return true;
	}

	// ---- save / sync ----------------------------------------------------------------------------------------------------

	@Override
	protected void write(CompoundTag compound, boolean clientPacket) {
		super.write(compound, clientPacket);
        compound.putFloat("TurretSlewDps",turretSlewDps);
        if(!groups.isEmpty())compound.put("PitchGroups",PitchGroup.save(groups,active));
		if (clientPacket && level != null) {
			compound.putLong(NBT_TIME, level.getGameTime());
		}
		compound.putBoolean(NBT_ACTIVE, active);
		if (!clientPacket) {
			compound.putBoolean("TurretRedstone", redstonePowered);
		}
		if (!active) {
			return;
		}
		if (partId != null) {
			compound.putUUID(NBT_PART, partId);
		}
		CraneRigServo s = servo;
		if (s != null) {
			CompoundTag t = new CompoundTag();
			t.putDouble("V", s.value(0));
			t.putDouble("T", s.target(0));
			t.putDouble("S", s.speed(0));
			compound.put(NBT_YAW, t);
		}
		compound.putBoolean(NBT_STOW, stowing);
		compound.putLong("GroupOffset", groupOffset.asLong());
		compound.putBoolean("TurretDockedRotor", dockedRotor);
		compound.putInt("TurretDockFac", dockRotorFacing.get2DDataValue());
		if (!mountedCannons.isEmpty()) {
			ListTag mcList = new ListTag();
			for (RingMountedCannon rc : mountedCannons) {
				CompoundTag ct = new CompoundTag();
				ct.putLong("P", rc.relAnchor.asLong());
				if (rc.entityId != null) ct.putUUID("U", rc.entityId);
				ct.putInt("R", rc.builtRate);
				ct.putInt("RR", rc.builtRateRaw);
				ct.putBoolean("L", rc.isLance);
				ct.putBoolean("A", rc.isAutocannon);
				mcList.add(ct);
			}
			compound.put("TurretMountedCannons", mcList);
		}
        compound.putBoolean("TurretCrewAutomatic", crewAutomatic);
		compound.putInt(NBT_LOST, lost);
		if (!clientPacket && ballastMass > 0.0) {
			compound.putDouble(NBT_BALLAST_MASS, ballastMass);
			ListTag rel = new ListTag();
			for (double v : ballastRel) {
				rel.add(net.minecraft.nbt.DoubleTag.valueOf(v));
			}
			compound.put(NBT_BALLAST_REL, rel);
			compound.putInt(NBT_BALLAST_BLOCKS, ballastBlocks);
		}
		if (!live.isEmpty()) {
			long[] cells = new long[live.size()];
			for (int i = 0; i < cells.length; i++) {
				cells[i] = live.get(i).subtract(worldPosition).asLong();   // relative: survives a ship's shipyard moving
			}
			compound.putLongArray(NBT_LIVE, cells);
		}
		if (clientPacket) {
			return;
		}
		ListTag g = new ListTag();
		for (AABB b : glue) {
			CompoundTag t = new CompoundTag();
			t.putDouble("x0", b.minX);
			t.putDouble("y0", b.minY);
			t.putDouble("z0", b.minZ);
			t.putDouble("x1", b.maxX);
			t.putDouble("y1", b.maxY);
			t.putDouble("z1", b.maxZ);
			g.add(t);
		}
		compound.put(NBT_GLUE, g);
		if (!partial.isEmpty()) {
			ListTag d = new ListTag();
			for (Map.Entry<Long, Integer> en : partial.entrySet()) {
				CompoundTag t = new CompoundTag();
				t.putLong("P", en.getKey());
				t.putInt("D", en.getValue());
				d.add(t);
			}
			compound.put(NBT_DMG, d);
		}
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		super.read(compound, clientPacket);
        turretSlewDps=PitchGroup.yawSpeed(compound.getFloat("TurretSlewDps"));
        var loadedGroups=PitchGroup.read(compound,net.minecraft.world.level.block.Rotation.NONE);
        for(var g:loadedGroups)for(var old:groups)if(g.name.equals(old.name) && java.util.Objects.equals(g.partId,old.partId)){
            g.part=old.part;
            if(clientPacket && active && partId!=null && compound.hasUUID(NBT_PART) && partId.equals(compound.getUUID(NBT_PART)))g.receive(old);
            break;
        }
        groups=loadedGroups;
		UUID before = partId;
		partId = compound.hasUUID(NBT_PART) ? compound.getUUID(NBT_PART) : null;
		active = compound.getBoolean(NBT_ACTIVE) && partId != null;
		if (!clientPacket) {
			redstonePowered = compound.getBoolean("TurretRedstone");
		}
		stowing = active && compound.getBoolean(NBT_STOW);
		dockedRotor = active && compound.getBoolean("TurretDockedRotor");
		groupOffset = dockedRotor ? BlockPos.of(compound.getLong("GroupOffset")) : BlockPos.ZERO;
		dockRotorFacing = net.minecraft.core.Direction.from2DDataValue(compound.getInt("TurretDockFac"));
		if (active && compound.contains("TurretMountedCannons", Tag.TAG_LIST)) {
			ListTag mcList = compound.getList("TurretMountedCannons", Tag.TAG_COMPOUND);
			java.util.Map<UUID, rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity> existing = new HashMap<>();
			for (RingMountedCannon rc : mountedCannons) {
				var g = rc.entity();
				if (g != null) existing.put(g.getUUID(), g);
			}
			mountedCannons.clear();
			for (int i = 0; i < mcList.size(); i++) {
				CompoundTag ct = mcList.getCompound(i);
				UUID uid = ct.hasUUID("U") ? ct.getUUID("U") : null;
				RingMountedCannon rc = new RingMountedCannon(BlockPos.of(ct.getLong("P")), uid,
						ct.contains("R") ? ct.getInt("R") : TurretTrunnionBlockEntity.RATE_FALLBACK,
						ct.contains("RR") ? ct.getInt("RR") : TurretTrunnionBlockEntity.RATE_FALLBACK,
						ct.getBoolean("L"), ct.getBoolean("A"));
				if (uid != null && existing.containsKey(uid)) {
					rc.entity = new WeakReference<>(existing.get(uid));
				}
				mountedCannons.add(rc);
			}
		} else if (!active) {
			mountedCannons.clear();
		}
        crewAutomatic = compound.getBoolean("TurretCrewAutomatic");
		lost = active ? compound.getInt(NBT_LOST) : 0;
		if (!clientPacket) {
			// P5: an old save has none of these - no load until the turret is stowed and activated again
			ListTag rel = compound.getList(NBT_BALLAST_REL, Tag.TAG_DOUBLE);
			double m = active ? compound.getDouble(NBT_BALLAST_MASS) : 0.0;
			boolean ok = m > 0.0 && Double.isFinite(m) && rel.size() == 3 && Double.isFinite(rel.getDouble(0) + rel.getDouble(1) + rel.getDouble(2));
			ballastMass = ok ? m : 0.0;
			ballastRel = ok ? new double[] {rel.getDouble(0), rel.getDouble(1), rel.getDouble(2)} : new double[3];
			ballastBlocks = ok ? Math.max(0, compound.getInt(NBT_BALLAST_BLOCKS)) : 0;
			ballastNow = 0;
		}
		List<BlockPos> cells = new ArrayList<>();
		if (active) {
			for (long c : compound.getLongArray(NBT_LIVE)) {
				cells.add(worldPosition.offset(BlockPos.of(c)));
			}
		}
		if (!cells.equals(live)) {
			live = List.copyOf(cells);
			TurretFrames.forget(this);
		}
		if (!clientPacket) {
			List<AABB> boxes = new ArrayList<>();
			ListTag g = compound.contains(NBT_GLUE, Tag.TAG_LIST) ? compound.getList(NBT_GLUE, Tag.TAG_COMPOUND) : new ListTag();
			for (int i = 0; i < g.size(); i++) {
				CompoundTag t = g.getCompound(i);
				AABB b = new AABB(t.getDouble("x0"), t.getDouble("y0"), t.getDouble("z0"), t.getDouble("x1"), t.getDouble("y1"), t.getDouble("z1"));
				if (Double.isFinite(b.minX + b.minY + b.minZ + b.maxX + b.maxY + b.maxZ)) {
					boxes.add(b);
				}
			}
			glue = active ? List.copyOf(boxes) : List.of();
			partial.clear();
			ListTag d = compound.contains(NBT_DMG, Tag.TAG_LIST) ? compound.getList(NBT_DMG, Tag.TAG_COMPOUND) : new ListTag();
			for (int i = 0; active && i < d.size(); i++) {
				partial.put(d.getCompound(i).getLong("P"), d.getCompound(i).getInt("D"));
			}
		}
		if (before == null || !before.equals(partId)) {
			bound = new WeakReference<>(null);
		}
		if (!active) {
			servo = null;
			follow = null;
			return;
		}
		CraneRigServo got = freshServo();
		CompoundTag y = compound.contains(NBT_YAW, Tag.TAG_COMPOUND) ? compound.getCompound(NBT_YAW) : new CompoundTag();
		got.load(0, num(y, "V"), num(y, "T"), num(y, "S"), Double.NaN, Double.NaN);
		long serverTime = compound.contains(NBT_TIME, Tag.TAG_LONG) ? compound.getLong(NBT_TIME) : CraneRigFollow.NO_TIME;
		CraneRigServo mine = servo;
		boolean first = mine == null || before == null || !before.equals(partId);
		if (clientPacket && !first) {
			// client (RIG-S2): target / speed from the server, the value only past the threshold; the packet as sent
			// becomes the prediction the shown yaw follows
			mine.resync(got, false);
			if (follow == null) {
				follow = new CraneRigFollow();
			}
			follow.onPacket(got, serverTime, System.nanoTime());
		} else {
			servo = got;
			if (clientPacket) {
				follow = new CraneRigFollow();
				follow.onPacket(got.copy(), serverTime, System.nanoTime());
			}
		}
	}

	private static double num(CompoundTag t, String key) {
		return t.contains(key, Tag.TAG_DOUBLE) ? t.getDouble(key) : Double.NaN;
	}

	// ---- native horizontal CBC cannon mounting & firing (no trunnion required) ------------------------------------------

	/** Reference direction of the first native gun, including a rotated mounting. */
	public float sightBaseYaw() {
		if (!mountedCannons.isEmpty()) {
			var gun = mountedCannons.get(0).entity.get();
			if (gun != null) return gun.getInitialOrientation().toYRot() + (float) dockYawOffset();
		}
		return ringFacing().toYRot();
	}

	@Nullable
	public Vec3 horizontalCannonCenter() {
		if (mountedCannons.isEmpty()) return null;
		var gun = mountedCannons.get(0).entity.get();
		return gun == null || !gun.isAlive() ? null : gun.position().add(0, .5, 0);
	}

	public boolean hasMountedCannons() {
		return !mountedCannons.isEmpty();
	}

	public List<RingMountedCannon> mountedCannonsView() {
		return java.util.Collections.unmodifiableList(mountedCannons);
	}

	/** Height (blocks) from ring pivot centre to the top of the turret roof/armor for non-clipping optic placement. */
	public double turretRoofHeight() {
		CranePartEntity p = part();
		double top = 1.8;
		if (p != null && p.getContraption() != null && p.getContraption().bounds != null) {
			top = Math.max(top, p.getContraption().bounds.maxY + dockVerticalOffset());
		}
		for (RingMountedCannon rc : mountedCannons) {
			top = Math.max(top, rc.relAnchor.getY() + dockVerticalOffset() + 0.6);
		}
		return Math.min(8.0, top);
	}

	private static boolean detectLance(rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption cannon) {
		if (!(cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption)) {
			return false;
		}
		for (StructureBlockInfo info : cannon.getBlocks().values()) {
			if (info != null && info.state().getBlock() instanceof com.yourname.radaraddon.cannon.lance.LanceModuleBlock) {
				return true;
			}
		}
		return false;
	}

	private void assembleMountedCannons(ServerLevel sl, List<BlockPos> cannonCells) {
		mountedCannons.clear();
		if (cannonCells == null || cannonCells.isEmpty()) {
			return;
		}
		for (BlockPos at : cannonCells) {
			if (!sl.isLoaded(at)) {
				continue;
			}
			try {
                var cannon = TurretRingWeaponCheck.create(sl.getBlockState(at));
                if (cannon == null || !cannon.assemble(sl, at)) {
					continue;
				}
				net.minecraft.core.Direction along = cannon.initialOrientation();
				if (!cannon.canBeTurnedByController(this)) {
					continue;
				}
				boolean isLance = detectLance(cannon);
				boolean isAuto = cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
				cannon.removeBlocksFromWorld(sl, BlockPos.ZERO);
				rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity e =
						rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity.create(sl, cannon, along, this);
				int rawRate = TurretTrunnionBlockEntity.RATE_FALLBACK;
				if (isAuto && cannon.getStartPos() != null
						&& cannon.presentBlockEntities.get(cannon.getStartPos()) instanceof rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity breech) {
					rawRate = breech.getFireRate();
					cannon.onRedstoneUpdate(sl, e, true, 0, this);
				}
				int rate = rawRate > 0 ? rawRate : TurretTrunnionBlockEntity.RATE_FALLBACK;
				RingMountedCannon rc = new RingMountedCannon(at.subtract(worldPosition), e.getUUID(), rate, rawRate, isLance, isAuto);
				rc.entity = new WeakReference<>(e);
				mountedCannons.add(rc);
				poseMountedCannon(rc, e, yaw(), true);
				if (!sl.addFreshEntity(e)) {
                    mountedCannons.remove(rc);
                    e.yaw=e.prevYaw=along.toYRot();
                    e.pitch=e.prevPitch=0;
                    e.setPos(Vec3.atBottomCenterOf(at));
                    e.disassemble();
                    LOG.warn("[turret] restored rejected assembly at {}",at);
                    continue;
                }
				LOG.info("[turret] ring {}: mounted live horizontal CBC cannon {} (lance={}, auto={}) at rel {}", worldPosition.toShortString(),
						cannon.getClass().getSimpleName(), isLance, isAuto, rc.relAnchor.toShortString());
			} catch (Exception ex) {
				LOG.warn("[turret] ring {}: failed to assemble CBC cannon at {}", worldPosition.toShortString(), at.toShortString(), ex);
			}
		}
	}

	private void poseMountedCannons(double yawDeg, boolean snap) {
		if (mountedCannons.isEmpty()) {
			return;
		}
		for (RingMountedCannon rc : mountedCannons) {
			var g = rc.entity();
			if (g == null && rc.entityId != null && level instanceof ServerLevel sl
					&& sl.getEntity(rc.entityId) instanceof rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity found
					&& found.isAlive()) {
				rc.entity = new WeakReference<>(found);
				g = found;
			}
			if (g != null && g.isAlive()) {
				poseMountedCannon(rc, g, yawDeg, snap);
			}
		}
	}

	private void poseMountedCannon(RingMountedCannon rc,
			rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity g,
			double yawDeg, boolean snap) {
		net.minecraft.core.Direction along = g.getInitialOrientation();
		float totalYaw = along.toYRot() + (float) (yawDeg + dockYawOffset());
		Vec3 built = Vec3.atBottomCenterOf(worldPosition.offset(rc.relAnchor));
        float elevation=0;
        for(var group:groups)if(inGroup(rc,group)){
            Vec3 origin=Vec3.atCenterOf(groupOrigin());
            built=origin.add(group.turn(built.add(0,.5,0).subtract(origin))).subtract(0,.5,0);
            elevation=group.angle*TurretTrunnionBlockEntity.pitchSign(along);
            break;
        }
        Vec3 c = pivotCentre();
		double[] v = CraneRigMath.rotate(partRotation(yawDeg), built.x - c.x, built.y - c.y, built.z - c.z);
		double x = c.x + v[0];
		double y = c.y + v[1] + dockVerticalOffset();
		double z = c.z + v[2];
		g.yaw = totalYaw;
		g.pitch = elevation;
		g.setDeltaMovement(Vec3.ZERO);
		if (snap) {
			g.prevYaw = totalYaw;
			g.prevPitch = elevation;
			g.setXRot(elevation);
			g.setYRot(totalYaw);
			g.xRotO = elevation;
			g.yRotO = totalYaw;
			g.xo = x; g.yo = y; g.zo = z;
			g.xOld = x; g.yOld = y; g.zOld = z;
		}
		g.setPos(x, y, z);
	}

	private void tickMountedCannons(ServerLevel sl) {
		long now = sl.getGameTime();
		for (RingMountedCannon rc : mountedCannons) {
			var g = rc.entity();
			if (g == null) {
				continue;
			}
			if (g.getContraption() instanceof MountedAircraftCannonContraption aircraft) {
                if (now >= rc.triggerUntil && aircraft.triggerPowered()) aircraft.releaseTrigger(sl,g,this);
                continue;
            }
			if (rc.isLance && rc.lanceHeld && now >= rc.triggerUntil
					&& g.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption big) {
				rc.lanceHeld = false;
				big.onRedstoneUpdate(sl, g, true, 0, this);
			}
			if (g.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption ac
					&& ac.getStartPos() != null
					&& ac.presentBlockEntities.get(ac.getStartPos()) instanceof rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity breech) {
				int want = now < rc.triggerUntil ? rc.builtRate : 0;
				if (breech.getFireRate() != want) {
					ac.onRedstoneUpdate(sl, g, true, want, this);
				}
			}
		}
	}

	/** Fire all live CBC cannons mounted on this horizontal turret ring. */
	public boolean fireMountedCannons() {
		return fireMountedCannons(null);
	}

	/** Fire live CBC cannons matching {@code filter} (null = all); handles sustained Light Lance hold-to-charge cleanly. */
	public boolean fireMountedCannons(@Nullable java.util.function.Predicate<RingMountedCannon> filter) {
		if (!(level instanceof ServerLevel sl) || !active || stowing || mountedCannons.isEmpty()) {
			return false;
		}
		long now = sl.getGameTime();
		boolean fired = false;
		for (RingMountedCannon rc : mountedCannons) {
			if (filter != null && !filter.test(rc)) {
				continue;
			}
			var g = rc.entity();
			if (g == null
					|| !(g.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption cannon)) {
				continue;
			}
			if (cannon instanceof MountedAircraftCannonContraption aircraft) {
                rc.triggerUntil = now + TurretTrunnionBlockEntity.TRIGGER_TICKS;
                if (!aircraft.triggerPowered()) aircraft.onRedstoneUpdate(sl,g,true,15,this);
                fired = true;
            } else if (rc.isLance) {
				rc.triggerUntil = now + 4L;
				if (!rc.lanceHeld) {
					rc.lanceHeld = true;
					cannon.onRedstoneUpdate(sl, g, true, 15, this);
				}
				fired = true;
			} else if (cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption) {
				rc.triggerUntil = now + TurretTrunnionBlockEntity.TRIGGER_TICKS;
				cannon.onRedstoneUpdate(sl, g, true, rc.builtRate, this);
				fired = true;
			} else {
				cannon.onRedstoneUpdate(sl, g, true, 15, this);
				fired = true;
			}
		}
		return fired;
	}

	public void releaseAircraft(java.util.function.Predicate<RingMountedCannon> keep) {
        if(!(level instanceof ServerLevel sl))return;
        for(var rc:mountedCannons){
            var g=rc.entity();
            if(g!=null && g.getContraption() instanceof MountedAircraftCannonContraption aircraft
                    && aircraft.triggerPowered() && !keep.test(rc)){
                rc.triggerUntil=Long.MIN_VALUE;
                aircraft.releaseTrigger(sl,g,this);
            }
        }
    }

    private void ceaseFireMountedCannons(ServerLevel sl) {
		for (RingMountedCannon rc : mountedCannons) {
			rc.triggerUntil = Long.MIN_VALUE;
			var g = rc.entity();
			if (g == null) {
				continue;
			}
			if (g.getContraption() instanceof MountedAircraftCannonContraption aircraft) {
                aircraft.releaseTrigger(sl,g,this);
            } else if (rc.isLance && rc.lanceHeld
					&& g.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption big) {
				rc.lanceHeld = false;
				big.onRedstoneUpdate(sl, g, true, 0, this);
			} else if (g.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption ac) {
				ac.onRedstoneUpdate(sl, g, true, 0, this);
			}
		}
	}

	private void disassembleMountedCannons(ServerLevel sl) {
        ceaseFireMountedCannons(sl);
		for (RingMountedCannon rc : mountedCannons) {
			var g = rc.entity.get();
			if (g == null) {
				BlockPos anchor = worldPosition.offset(rc.relAnchor);
				for (var e : sl.getEntitiesOfClass(
						rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity.class,
						new AABB(anchor).inflate(48.0), c -> c.isAlive() && c.getUUID().equals(rc.entityId) && c.getController() == this)) {
					g = e;
					break;
				}
			}
			if (g != null && g.isAlive()) {
				if (g.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption ac) {
					ac.onRedstoneUpdate(sl, g, true, rc.builtRateRaw, this);
				}
				net.minecraft.core.Direction along = g.getInitialOrientation();
				Vec3 built = Vec3.atBottomCenterOf(worldPosition.offset(rc.relAnchor));
				float y = along.toYRot();
				g.yaw = g.prevYaw = y;
				g.pitch = g.prevPitch = 0.0F;
				g.setXRot(0.0F); g.setYRot(y); g.xRotO = 0.0F; g.yRotO = y;
				g.setPos(built.x, built.y, built.z);
				g.saveWithoutId(new CompoundTag());
				g.disassemble();
				g.discard();
			}
		}
		mountedCannons.clear();
	}

	@Override
	public BlockPos getControllerBlockPos() {
		return worldPosition;
	}

	@Override
	public boolean isAttachedTo(com.simibubi.create.content.contraptions.AbstractContraptionEntity entity) {
		for (RingMountedCannon rc : mountedCannons) {
			if (rc.entity.get() == entity) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void attach(rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity entity) {
		if (!(entity.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption cannon)) {
			return;
		}
		UUID uid = entity.getUUID();
		for (RingMountedCannon rc : mountedCannons) {
			if (rc.entity.get() == entity || (rc.entityId != null && rc.entityId.equals(uid))) {
				rc.entity = new WeakReference<>(entity);
				rc.entityId = uid;
				poseMountedCannon(rc, entity, yaw(), true);
				return;
			}
		}
		for (RingMountedCannon rc : mountedCannons) {
			if (rc.entity.get() == null && rc.entityId == null) {
				rc.entity = new WeakReference<>(entity);
				rc.entityId = uid;
				poseMountedCannon(rc, entity, yaw(), true);
				return;
			}
		}
		int yComp = (int) Math.round(-dockVerticalOffset());
		BlockPos rel = entity.blockPosition().offset(0, yComp, 0).subtract(worldPosition);
		boolean isLance = detectLance(cannon);
		boolean isAuto = cannon instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
		RingMountedCannon added = new RingMountedCannon(rel, uid,
				TurretTrunnionBlockEntity.RATE_FALLBACK, TurretTrunnionBlockEntity.RATE_FALLBACK, isLance, isAuto);
		added.entity = new WeakReference<>(entity);
		mountedCannons.add(added);
		poseMountedCannon(added, entity, yaw(), true);
	}

	/** Detach this active turret from the ring into a free-floating soft-physics {@link CranePartEntity} for crane/physgun lifting. */
	@Nullable
	public CranePartEntity detachToSoftLift(ServerLevel sl) {
		if (!active || stowing) {
			return null;
		}
		CranePartEntity p = part();
		if (p == null) {
			return null;
		}
		// Put mounted CBC cannons & live blocks back into world briefly so soft-lift captures the whole turret cleanly
		double currentYaw = yaw();
		int size = ringSize();
		net.minecraft.core.Direction fac = dockedRotor ? dockRotorFacing : ringFacing();
		Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, worldPosition);
		double[] localFwd = CraneRigMath.rotate(partRotation(currentYaw), 0.0, 0.0, 1.0);
		Vec3 worldFwd = ship != null
				? com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship, new Vec3(localFwd[0], localFwd[1], localFwd[2]), false)
				: new Vec3(localFwd[0], localFwd[1], localFwd[2]);
		double liftYaw = worldFwd != null && worldFwd.horizontalDistanceSqr() > 1.0e-6
				? CraneRigMath.wrap(Math.toDegrees(Math.atan2(-worldFwd.x, worldFwd.z)))
				: CraneRigMath.wrap(currentYaw + dockYawOffset());
		Vec3 worldCenter = ship != null
				? com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, pivotCentre(), false)
				: pivotCentre();
		if (worldCenter == null) {
			worldCenter = pivotCentre();
		}
		// Stowed glue is relative to the outer ring. Lift snapshots use its pivot one cell above.
		List<AABB> savedGlue = glue.stream().map(box -> box.move(0, -1, 0)).toList();
		ListTag savedGroups = PitchGroup.save(groups, false);
		putBack(sl, true, null);
		BlockPos pivot = TurretAssembler.pivot(worldPosition);
		if(active)return null;
        BlockPos rotorMaster = TurretRotorBlock.resolveMaster(sl, pivot);
		if (rotorMaster == null) {
			rotorMaster = pivot;
		}
		var lifted = TurretSoftLift.liftFromWorld(sl, rotorMaster, size, fac,
				worldCenter.add(0, .35, 0), liftYaw, savedGlue, savedGroups);
		if (lifted != null) {
			groups = List.of();
			setChanged();
			sendData();
			var tag = TurretSoftLift.marker(lifted);
			tag.putLong("DetachedRingPos", worldPosition.asLong());
			tag.putLong("DetachedRingShipId", com.yourname.radaraddon.vs2.VsPhysics.shipId(ship));
			tag.putBoolean("LeftOriginRing", false);
		}
		return lifted;
	}

	/** Auto-dock an incoming soft-physics turret within ~2m onto this unoccupied outer ring. */
	public boolean dockFromSoftLift(ServerLevel sl, CranePartEntity softPart, int softSize,
			net.minecraft.core.Direction softFacing, List<AABB> savedGlue) {
		if (active || stowing || softSize != ringSize() || softPart == null || !softPart.isAlive()) {
			return false;
		}
		BlockPos placedRotor = TurretSoftLift.placeOntoRing(sl, softPart, worldPosition, ringSize(), ringFacing(), softFacing, savedGlue);
		if (placedRotor == null) {
			return false;
		}
		toggle(null);
		if (active) {
			sl.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.ANVIL_PLACE,
					net.minecraft.sounds.SoundSource.BLOCKS, 0.85F, 1.12F);
			return true;
		}
		return false;
	}

	@Override
	public void onStall() {
	}

	@Override
	public BlockPos getDismountPositionForContraption(rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity entity) {
		return worldPosition.above();
	}

	@Override
	public BlockState getControllerState() {
		return getBlockState();
	}
}
