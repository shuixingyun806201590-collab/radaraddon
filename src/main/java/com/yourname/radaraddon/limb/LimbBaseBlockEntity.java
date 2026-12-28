package com.yourname.radaraddon.limb;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CranePartOwner;
import com.yourname.radaraddon.crane.rig.CraneRigFollow;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsFootInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * LIMB-1 limb base block entity: the one tick source of a limb (as the flat crane's base, TK-013). Holds the part table
 * (one {@link CranePartEntity} per moving segment, owned through {@link CranePartOwner}), each hinge ({k0, a0, b0, n},
 * LimbChain#hinges; NBT row keys K / A / B / N, a LIMB-1 row has only K: a 1x1 on the line) and the joint table ({@link LimbJoints}: pitch / yaw rows in the crane's servo). Every tick, after the entities
 * ticked, on both sides: servo step (the client follows the server's progress, {@link CraneRigFollow}) → forward
 * kinematics ({@link LimbKinematics}) → every part posed. Server-authoritative; synced with this block entity's own
 * update packet (no channel, no new packet) on a command / redstone change, every {@link #SYNC_TICKS} while moving and
 * once when it stops. Works the same in a ship's shipyard (everything here is in this level's block coordinates).
 * <p>
 * LIMB-3 test walker: a limb with two or more hinges is a {@link LimbLeg} (foot cell found at assembly, key
 * {@link #NBT_FOOT}). The walk command ({@link LimbWalk}) gives every leg of a ship the same gait ({@link #NBT_GAIT}:
 * mode, start / stop game time, cycle, phase, direction, stride, lift, height, R1 duty); each tick, both sides, the joint targets
 * come from {@link LimbGait#targets} at this level's game time (the client computes the same, so the legs need no
 * packet per tick), then the servo steps. While its feet are on ({@code feet}) a leg on a VS ship hands its foot to
 * the ship's physics ({@link VsPhysics#footController}, {@link LimbFootSpec}: where the foot is in the shipyard and the
 * ground under it, sampled here on the main thread from loaded chunks) every server tick. Manual joint commands end the
 * gait (the feet stay); redstone is not applied while a gait runs.
 * <p>
 * R2 (user 11-17 「5m/s ... 转向 爬坡 越过障碍 下坡 森林复杂地形」): the gait is a {@link LimbGaitParams} (R2 adds the ramp,
 * speed, this hip's place for turning, the turn asked); while a gait runs the server steers and adapts it every tick with
 * {@link LimbLegControl} - the turn (heading hold toward the heading asked, {@link #setTurn}), the ground sampled from the
 * world ({@link LimbGroundProbe}), the ship's legs' slope ({@link VsFootInducer#groundAlong}) - in the order the offline
 * walker runs it, and sends the control's results ({@link #NBT_CTL}: turn rate, heights, lift, foothold, lean) to the
 * client every {@link #CTL_SYNC_TICKS} while they change; the client applies them to the same gait at the same game
 * time (it samples nothing). Top-level class.
 */
public class LimbBaseBlockEntity extends SmartBlockEntity implements CranePartOwner {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final String NBT_ASSEMBLED = "LimbAssembled", NBT_PARTS = "LimbParts", NBT_JOINTS = "LimbJoints", NBT_TIME = "LimbGt",
			NBT_REDSTONE = "LimbRedstone", NBT_FOOT = "LimbFoot", NBT_GAIT = "LimbGait", NBT_CTL = "LimbCtl";
	/** LIMB-8 (add-only): the segments in the world being edited (part indices); LIMB-8b: the glue taken off with the parts. */
	static final String NBT_OUT = "LimbOut", NBT_GLUE = "LimbGlue";
	/** LIMB-10 (add-only): a claw on the tip - the limb is a tentacle. */
	static final String NBT_CLAW = "Claw";
	/** R2: the control's results go to the client at most this often (ticks) while they change by more than {@link #CTL_EPS}. */
	static final int CTL_SYNC_TICKS = 2;
	static final double CTL_EPS = 0.02;
	/**
	 * R2: and once they have changed by more than {@link #CTL_SETTLED_EPS} since the last send, at least this often (ticks): a
	 * standing leg's height settles by less than CTL_EPS a tick, its servo keeps up within the tick (never "moving"), and the
	 * client's legs stood up to CTL_EPS off the server's (real game R2: parts 0.0011 blocks / 0.03 deg off; R1, no control: 0).
	 */
	static final int CTL_SETTLE_TICKS = 10;
	static final double CTL_SETTLED_EPS = 1.0e-4;
	/** Ground is looked for from this far above the foot centre down to this far below it (blocks). */
	static final double GROUND_UP = 1.0, GROUND_DOWN = 3.0;
	/**
	 * R3b: how long (s) the ship's physics may run ahead of / behind the server's pose of it: a walker at v m/s publishes a
	 * foot grid reaching 1 + v · this columns out (at most {@link #GRID_REACH_MAX}; 1 = R2's 3 x 3 up to 10 m/s).
	 */
	static final double GRID_LEAD_SECONDS = 0.1;
	static final int GRID_REACH_MAX = 4;

	/** R3b: the foot grid's reach (columns) for a walk at {@code speed} m/s. */
	static int gridReach(double speed) {
		double v = Double.isFinite(speed) ? Math.abs(speed) : 0.0;
		return Math.max(1, Math.min(GRID_REACH_MAX, 1 + (int) Math.floor(v * GRID_LEAD_SECONDS)));
	}
	/** The server sends the joints at least this often (ticks) while one moves (CraneRigFollow assumes ≤ its CAP_TICKS). */
	static final int SYNC_TICKS = 20;
	/** Unclaimed parts are looked up this often (ticks), the client within this far of where the part should be (RIG-S1). */
	static final int REBIND_TICKS = 10;
	static final double REBIND_REACH = 16.0;

	private final List<UUID> parts = new ArrayList<>();
    private final com.yourname.radaraddon.crane.rig.CranePartMotion partMotion=
            new com.yourname.radaraddon.crane.rig.CranePartMotion();
	private int[][] hinges = new int[0][];
    private float mountYawDeg;

    public float mountYawDeg() { return mountYawDeg; }

    public Vec3 mountedFacing() {
        double[] v = LimbKinematics.rotateYaw(LimbKinematics.forward(facing().get2DDataValue()), mountYawDeg);
        return new Vec3(v[0], 0, v[2]);
    }

    public void setMountYawDeg(float value) {
        if (!(level instanceof ServerLevel) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        float deg = LimbKinematics.validMount(value);
        if (mountYawDeg == deg) return;
        if (gait != LimbGait.OFF) {
            double changed = gaitMountTurn + deg - mountYawDeg;
            gaitMountTurn = Math.IEEEremainder(changed, 180.0);
            if (Math.abs(changed - gaitMountTurn) % 360.0 > 90.0) gaitDir = -gaitDir;
        }
        mountYawDeg = deg;
        footPrev = null;
        groundRef = Double.NaN;
        hinges = LimbKinematics.mounted(hinges, deg);
        leg = null;
        if (tentacleCtl != null) tentacleCtl.mountChanged();
        snapNext.addAll(parts);
        setChanged();
        sendData();
    }
	public final LimbSlide slide=new LimbSlide();
	private long slideScan=Long.MIN_VALUE;
	private void resetSlide() {
		slide.configure(new byte[0]);
		slideScan=Long.MIN_VALUE;
	}

	// Read the actual captured blocks. The outer tube ends immediately before the next joint.
	void discoverSlide() {
		if (level==null || hinges.length<2 || slideScan>level.getGameTime()) return;
		slideScan=level.getGameTime()+40;
		var partsNow=boundParts();
		byte[] counts=new byte[hinges.length-1];
		if (partsNow.size()<counts.length) return;
		for (int i=0;i+1<hinges.length && i<partsNow.size();i++) {
			var part=partsNow.get(i);
			if (part==null || part.getContraption()==null) return;
			var blocks=part.getContraption().getBlocks();
			BlockPos end=slideEnd(i);
			int count=0;
			while (count<com.yourname.radaraddon.crane.TelescopicBoomMath.MAX_SECTIONS) {
				var info=blocks.get(end.relative(facing().getOpposite(),count));
				if (info==null || com.yourname.radaraddon.crane.TelescopicBoomBlock.facingOf(info.state())!=facing()) break;
				count++;
			}
			counts[i]=(byte)count;
		}
		slide.configure(counts);
	}
	public BlockPos slideEnd(int i) {
		int f=facing().get2DDataValue();
		int[] a=LimbKinematics.anchorCell(f,hinges[i]), b=LimbKinematics.anchorCell(f,hinges[i+1]);
		return new BlockPos(b[0]-a[0],b[1]-a[1],b[2]-a[2]).relative(facing().getOpposite(),(hinges[i+1][3]-1)/2+1);
	}

	void adjustSlide(double wanted) {
		adjustSlide(wanted*0.5,wanted*0.5);
	}
	void adjustSlide(double drop,double stride) {
		if (servo==null) return;
		slide.apply(slide.targets(drop,stride));
		if (!slide.changed()) return;
		int f=facing().get2DDataValue();
		int[][] h=slide.geometry(hinges);
		Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition);
		// A slide must not move a downstream link through a wall even when its angles are unchanged.
		var movingParts=boundParts();
		if (LimbTentacleClearance.buried(level,ship,worldPosition,f,h,servo.values(),movingParts)) {
			boolean retract=true;
			for(int i=0;i<hinges.length-1;i++) retract &= slide.travel(i)<=slide.prior(i);
			slide.undo();
			if (retract && LimbTentacleClearance.buried(level,ship,worldPosition,f,slide.geometry(hinges),servo.values(),movingParts))
				slide.undo();
			else slide.apply(slide.snapshot());
		}
	}

	private boolean assembled;
	/** LIMB-4: the leg's damage state ({@link LimbDamage#NBT}, add-only; the art / damage session's class). */
	private final LimbDamage damage = new LimbDamage();
	@Nullable
	private CraneRigServo servo;
	@Nullable
	private CraneRigFollow follow;
	private final Map<UUID, WeakReference<CranePartEntity>> bound = new HashMap<>();
	// Disk-only segment geometry. VMod's entity capture box can omit extended parts.
	private final Map<UUID, CompoundTag> recovery = new HashMap<>();
	private final Map<UUID, Integer> missingTicks = new HashMap<>();
	private final java.util.Set<UUID> snapNext = new java.util.HashSet<>();
	private final Map<UUID, UUID> copiedIds = new HashMap<>();
	private static final String SEGMENT="LimbSegmentV1", ORIGIN="LimbOriginV1";

	private BlockPos restAnchor(int row) {
		int[] d=LimbKinematics.anchorCell(facing().get2DDataValue(),hinges[row]);
		return worldPosition.offset(d[0],d[1],d[2]);
	}

	private CranePartEntity current(UUID id) {
		var ref=bound.get(id);
		var part=ref==null?null:ref.get();
		return part!=null && part.isAlive() && part.level()==level && worldPosition.equals(part.owner()) ? part:null;
	}

	public boolean adoptCopy(CranePartEntity part, UUID original) {
		UUID id=copiedIds.get(original);
		if (id==null || !(level instanceof ServerLevel) || part.level()!=level || !worldPosition.equals(part.owner())) return false;
		int i=parts.indexOf(id);
		if (i<0 || part.getContraption()==null || !restAnchor(i).equals(part.getContraption().anchor)) return false;
		if (current(id)!=null) {
			part.discard();
			return true;
		}
		parts.set(i,part.getUUID());
		copiedIds.put(original,part.getUUID());
		recovery.remove(id);
		missingTicks.remove(id);
		setChanged();
		sendData();
		return bindPart(part);
	}

	private void saveSegment(CompoundTag row,int i) {
		if (i<out.length && out[i] || !damage.usable()) return;
		UUID id=parts.get(i);
		CranePartEntity part=current(id);
		if (part==null && level instanceof ServerLevel sl && sl.getEntity(id) instanceof CranePartEntity found
				&& found.isAlive() && worldPosition.equals(found.owner())) part=found;
		CompoundTag data=recovery.get(id);
		if (part!=null && part.getContraption()!=null && !part.getContraption().getBlocks().isEmpty()) {
			data=part.getContraption().writeNBT(false);
			data.putLong("LimbLastCell",part.blockPosition().subtract(worldPosition).asLong());
		}
		if (data!=null) row.put(SEGMENT,data.copy());
	}

	private void recover(ServerLevel sl,int i,double[] pose) {
		UUID id=parts.get(i);
		var saved=recovery.get(id);
		if (saved==null || !damage.usable() || i<out.length && out[i]) return;
		BlockPos rest=restAnchor(i);
		BlockPos prior=worldPosition.offset(BlockPos.of(saved.getLong("LimbLastCell")));
		BlockPos now=LimbPartChunks.anchor(worldPosition,pose);
		if (!LimbPartChunks.entitiesLoaded(sl,prior)) {
			if (prior.closerThan(worldPosition,512))
				sl.getChunkSource().addRegionTicket(LimbPartChunks.TICKET,new net.minecraft.world.level.ChunkPos(prior),0,worldPosition);
			return;
		}
		if (!LimbPartChunks.entitiesLoaded(sl,rest) || !LimbPartChunks.entitiesLoaded(sl,now)
				|| missingTicks.merge(id,REBIND_TICKS,Integer::sum)<60 || sl.getEntity(id)!=null) return;
		var data=saved.copy();
		data.remove("LimbLastCell");
		data.put("Anchor",net.minecraft.nbt.NbtUtils.writeBlockPos(rest));
		var c=new com.yourname.radaraddon.crane.rig.CranePartContraption();
		try {
			c.readNBT(sl,data,false);
			if (c.getBlocks().isEmpty()) throw new IllegalStateException("empty segment");
		} catch (RuntimeException ex) {
			LOG.warn("[limb-load] invalid segment base={} row={}",worldPosition,i,ex);
			recovery.remove(id);
			return;
		}
		var part=CranePartEntity.create(sl,c,Vec3.atLowerCornerOf(worldPosition).add(pose[0],pose[1],pose[2]));
		part.setUUID(id);
		part.setOwner(worldPosition);
		part.snapPose(part.position(),new double[]{pose[3],pose[4],pose[5],pose[6]});
		if (sl.addFreshEntity(part)) {
			bindPart(part);
			LOG.info("[limb-load] restored base={} row={} blocks={}",worldPosition,i,c.getBlocks().size());
		} else missingTicks.put(id,0);
	}
	private boolean toggleNextTick;
	@Nullable
	private UUID toggleBy;
	/** LIMB-8: segments put back into blocks to be edited (part index; saved, in the client packet); one asked for by a wrench. */
	private boolean[] out = new boolean[0];
	/** LIMB-8b: the super glue taken off with the parts, {segment, box relative to the base} (server; saved, not sent). */
	private final List<double[]> glue = new ArrayList<>();
	private int editNextTick = -1;
	@Nullable
	private UUID editBy;
	/** Redstone in: up (top), down (back / bottom), left, right. */
	private final int[] redstone = new int[4];
	private int syncAge;
	private boolean wasMoving;
	// ---- LIMB-3 leg / gait (saved, in the client packet) ----
	@Nullable
	private int[] foot;
	/** LIMB-7b: the new core's joint targets and the game time they hold until (#coreDrive; not saved). */
	private double[] coreT;
	private long coreUntil = Long.MIN_VALUE;
	/** LIMB-10: the joints' speed while driven (deg/s; NaN: the sprint's, LimbJoints#servoSpeed). */
	private double coreSpeed = Double.NaN;
	/** LIMB-14: a tentacle's joints follow its targets through this (both sides; not saved) - and the game time it last ran. */
	@Nullable
	private LimbJointFollower smooth;   // LIMB-IK2 P0-B: LimbJointProfile (ik2) or LimbJointSmooth (legacy), LimbTentacleConfig
	private long smoothTick = Long.MIN_VALUE;
	/** LIMB-14: no clearance this tick (LimbJointsPacket#CONTACT; LIMB-14c: the server never asks it now - always false there). */
    private boolean finalPose;
    void finalPose(boolean value){finalPose=value;}
    private double[] lastTipPose;
    private boolean coreContact;
	/** LIMB-10: a claw on the tip (saved: {@link #NBT_CLAW}); the tentacle's controller (server, made on the first order; not saved). */
	private boolean claw;
    private boolean lance;
    private final LimbSweep sweep=new LimbSweep();
    final com.yourname.radaraddon.cannon.lance.LimbLance emitter=new com.yourname.radaraddon.cannon.lance.LimbLance();
    public boolean lance() { return tentacle() && lance; }
	@Nullable
	private LimbTentacle tentacleCtl;
	/** LIMB-10 (client): how far the claw is open (0 closed .. 1 open), a tick ago, and where it goes (LimbJointsPacket). */
	private float clawOpen, clawOpenO, clawWant;
	private int clawHeld;
	@Nullable
	private LimbLeg leg;
	private int gait = LimbGait.OFF;
	/** The foot pushes on the ground (VS ship only); {@code relaxing}: the feet come off once the joints are back at 0. */
	private boolean feet, relaxing;
	/**
	 * R3g: lying down (LimbWalk#legLost) - the game time it began (−1: not), this leg's height from / to and the ticks it
	 * takes (every leg of the ship the same; LimbPose#lieHeight); then the feet come off and the joints go back to 0.
	 */
	private long lieStart = -1L;
	private double lieFrom = Double.NaN, lieTo = Double.NaN, lieTicks = 1.0;
	/**
	 * R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): standing over the feet a lost leg left (LimbWalk#legLost) - the game
	 * time the move began (−1: not) and this foot's hold off its stand point (LimbGaitParams#holdAlong / #holdSide).
	 */
	private long holdStart = -1L;
	private double gaitHoldAlong, gaitHoldSide;
	/**
	 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): a driver's throttle on this walk (LimbDriveMath#throttleAt): from
	 * {@code thrFrom} at game time {@code thrAt} (−1: none, full) toward {@code thrTo} at {@code thrRate} a tick.
	 */
	private long thrAt = -1L;
	/** LIMB-5 R1: game time a driver's walk ended here (both sides; not saved): the joints back at LimbPose#RETURN_SERVO. */
	private long walkEnded = Long.MIN_VALUE / 2;
	private double thrFrom = 1.0, thrTo = 1.0, thrRate;
	private long gaitStart, gaitStop = -1L;
	private double gaitCycle = Double.POSITIVE_INFINITY, gaitPhase, gaitStride, gaitLift, gaitHeight, gaitDuty = LimbGait.duty(LimbGait.TROT);
	private int gaitDir = 1;
	private double gaitMountTurn;
	// R2: the ramp (ticks), the walk's speed, this hip from the hips' centroid (walk frame), the farthest hip, the stride cap
	private double gaitRamp = Double.POSITIVE_INFINITY, gaitSpeed, gaitAlong, gaitSide, gaitReachAlong, gaitReachSide, gaitStrideMax;
	// R3: the foot out from under the hip, the walk's and the stand's foot-link posture (LimbGaitParams#out / upright / uprightStand)
	private double gaitOut, gaitUpright, gaitUprightStand;
	// R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): a turn on the spot - the most it turns (deg/s, 0 = a walk), this
	// foot's way further out, what the body turns about (LimbGaitParams#spinMax / spinOut / spinAlong / spinSide)
	private double gaitSpinMax, gaitSpinOut, gaitSpinAlong, gaitSpinSide;
	// R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」): the body's pitch move (LimbPose kind, the game time it started, the
	// pitch it started from, its amplitude / target; every leg of the ship the same) and a jump (its start, -1 none; its plan;
	// this leg's height then; this leg's landing not over yet)
	private int poseKind = LimbPose.NONE;
	private long poseStart;
	private double poseFrom, poseAmp;
	private long jumpStart = -1L;
	@Nullable
	private double[] jumpPlan;
	private double jumpBase;
	private boolean jumping;
	/** R2 turn: the rate asked and the heading the walk should have (saved with the gait: T, Q, T0). */
	private final LimbHeading heading = new LimbHeading();
	/** R2: this leg's control (server: computed every tick; client: the server's last results). */
	private final LimbLegControl ctl = new LimbLegControl();
	private final LimbGround ground = new LimbGround();
	// server: the ground this leg stands / lands on (its spec), control results last sent, ticks since
	private double groundRef = Double.NaN;
	@Nullable
	private double[] ctlSent;
	private int ctlAge;
	// server only: the foot published last tick (shipyard) and whether it is published
	@Nullable
	private double[] footPrev;
	private boolean footOut;

	public LimbBaseBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
	}

	int geometryKey() {
		return 31 * (31 * java.util.Arrays.deepHashCode(hinges) + java.util.Arrays.hashCode(foot)) + facing().ordinal();
	}

	public Direction facing() {
		BlockState st = getBlockState();
		return st.hasProperty(LimbBaseBlock.FACING) ? st.getValue(LimbBaseBlock.FACING) : Direction.NORTH;
	}

	public boolean assembled() {
		return assembled;
	}

	/** LIMB-4: this leg's damage state (the art / damage session's; LimbDamage). */
	public LimbDamage damage() {
		return damage;
	}

	/** LIMB-4: whether the walk may use this leg (not destroyed / disabled; LIMB-8: no segment out being edited). */
	public boolean legUsable() {
		return damage.usable() && !anyOut();
	}

	// ---- LIMB-8: one segment edited on its own ----------------------------------------------------------------------------

	/** Whether a segment is in the world being edited (the leg holds still at rest meanwhile). */
	public boolean anyOut() {
		for (boolean b : out) {
			if (b) {
				return true;
			}
		}
		return false;
	}

	/** The part index of part entity {@code id} (-1: not this leg's). */
	public int partIndex(UUID id) {
		return parts.indexOf(id);
	}

	/** A wrench on segment {@code j}'s joint on the moving leg: it goes back into blocks in this block entity's next tick. */
	public void requestEditOut(int j, ServerPlayer player) {
		editNextTick = j;
		editBy = player.getUUID();
	}

	/** The segment out whose hinge has a cell at {@code p} (-1: none). */
	public int outAt(BlockPos p) {
		Direction f = facing();
		Direction r = f.getClockWise();
		int dx = p.getX() - worldPosition.getX(), dy = p.getY() - worldPosition.getY(), dz = p.getZ() - worldPosition.getZ();
		int k = dx * f.getStepX() + dz * f.getStepZ(), a = dx * r.getStepX() + dz * r.getStepZ();
		for (int j = 0; j < out.length && j < hinges.length; j++) {
			int[] h = hinges[j];
			if (out[j] && k >= h[0] && k < h[0] + h[3] && a >= h[1] && a < h[1] + h[3] && dy >= h[2] && dy < h[2] + h[3]) {
				return j;
			}
		}
		return -1;
	}

	private void say(@Nullable ServerPlayer player, net.minecraft.network.chat.Component m) {
		if (player != null) {
			player.displayClientMessage(m, true);
		}
	}

	/**
	 * Segment {@code j} back into blocks, the rest of the leg held straight (at rest: the blocks sit on the grid where they
	 * were built) as part entities. Not while walking, not on a broken leg.
	 */
	private void editOut(int j, @Nullable ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !assembled || j < 0 || j >= parts.size() || j >= hinges.length) {
			return;
		}
		if (!damage.usable()) {
			say(player, LimbAssembler.msg("broken"));
			return;
		}
		if (gait == LimbGait.TROT || gait == LimbGait.CRAWL) {
			say(player, LimbAssembler.msg("segment_walking"));
			return;
		}
		endGait();   // standing on its feet: the leg lets go of the ground and holds still
		if (out.length != parts.size()) {
			out = java.util.Arrays.copyOf(out, parts.size());
		}
		if (out[j]) {
			return;
		}
		CranePartEntity e = boundNow().get(parts.get(j));
		if (e == null || !e.isAlive()) {
			say(player, LimbAssembler.msg("parts_missing", String.valueOf(j + 1)));
			return;
		}
		// the whole leg straight, then this segment's blocks back where they were built
		CraneRigServo s = servo;
		if (s != null) {
			for (int i = 0; i < s.size(); i++) {
				s.snapTo(i, 0.0);
			}
		}
		dropFoot(sl);
		double[][] rest = LimbKinematics.rest(facing().get2DDataValue(), hinges);
		Map<UUID, CranePartEntity> now = boundNow();
		for (int i = 0; i < parts.size() && i < rest.length; i++) {
			CranePartEntity p = now.get(parts.get(i));
			if (p != null && p.isAlive()) {
				p.snapPose(new net.minecraft.world.phys.Vec3(worldPosition.getX() + rest[i][0], worldPosition.getY() + rest[i][1],
						worldPosition.getZ() + rest[i][2]), CraneRigMath.IDENTITY);
			}
		}
		e.setOwner(null);
		e.disassemble();
		if (e.isAlive()) {
			e.setOwner(worldPosition);
			say(player, LimbAssembler.msg("segment_refused", String.valueOf(j + 1)));
			return;
		}
		bound.remove(parts.get(j));
		out[j] = true;
		final int seg = j;
		LimbAssembler.putGlue(sl, worldPosition, glue, seg);   // LIMB-8b: its glue back with its blocks
		glue.removeIf(g -> (int) g[0] == seg);
		LOG.info("[limb] segment {} of base {} out for editing", j + 1, worldPosition.toShortString());
		say(player, LimbAssembler.msg("segment_out", String.valueOf(j + 1)));
		syncAge = 0;
		setChanged();
		sendData();
	}

	/** Segment {@code j} (out) read again from the world and made a part entity; true if it is back on. */
	public boolean editIn(int j, @Nullable ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !assembled || j < 0 || j >= out.length || !out[j] || j >= hinges.length) {
			return false;
		}
		int next = j + 1 < hinges.length ? hinges[j + 1][0] : -1;
		LimbAssembly o;
		try {
			o = LimbAssembler.assembleSegment(sl, worldPosition, facing(), hinges[j], next);
		} catch (RuntimeException ex) {
			LOG.error("[limb] putting segment {} back on at {} failed", j + 1, worldPosition.toShortString(), ex);
			o = LimbAssembly.failed(LimbAssembler.msg("internal_error"));
		}
		if (!o.ok()) {
			say(player, o.message);
			return false;
		}
		parts.set(j, o.parts.get(0));
		out[j] = false;
		for (double[] g : o.glue) {
			g[0] = j;
			glue.add(g);
		}
		if (next < 0 && o.foot != null) {
			foot = o.foot.clone();
		}
		if (next < 0) {
			lance=o.lance; claw = o.claw;
            if (servo!=null) LimbJoints.limit(servo,hinges);
            emitter.reset();
            tentacleCtl=null;
		}
		leg = null;
		say(player, LimbAssembler.msg("segment_in", String.valueOf(j + 1)));
		syncAge = 0;
		setChanged();
		sendData();
		return true;
	}

	public int jointCount() {
		return hinges.length;
	}

	/** LIMB-7b: the hinges as assembled (LimbChain#hinges rows; a copy). */
	public int[][] hinges() {
		int[][] h = new int[hinges.length][];
		for (int i = 0; i < h.length; i++) {
			h[i] = hinges[i].clone();
		}
		return slide.geometry(h);
	}

	/** LIMB-7b: the foot cell found at assembly (null: none - not a leg). */
	@Nullable
	public int[] footCell() {
		return foot == null ? null : foot.clone();
	}

	/**
	 * LIMB-7b: the new core drives this leg until game time {@code until}: its joints go to {@code targets} (the servo's rows:
	 * pitch, yaw per joint) at the sprint's servo speed, its own gait and foot are not run. The server's LimbCoreWalker every
	 * tick; the client from LimbJointsPacket. Not saved: when it stops coming the leg is its own again.
	 */
	public void coreDrive(double[] targets, long until) {
		if (targets == null) coreT = null;
        else {
            if (coreT == null || coreT.length != targets.length) coreT = new double[targets.length];
            System.arraycopy(targets, 0, coreT, 0, targets.length);
        }
		coreUntil = until;
	}

	/** LIMB-14: no clearance this tick (the client from LimbJointsPacket#CONTACT; LIMB-14c: never sent now). */
	public void coreContact(boolean contact) {
		coreContact = contact;
	}

	/** LIMB-10: the joints' speed while driven (deg/s; NaN: the sprint's). */
	public void coreSpeed(double degPerSec) {
		coreSpeed = degPerSec;
	}

	/** LIMB-10: a claw on this limb's tip - a tentacle, not a leg (assembled). */
	public boolean tentacle() {
		return assembled && claw;
	}

	/** LIMB-10 (server): this tentacle's controller, made on the first order; null when not a tentacle. */
	@Nullable
	public LimbTentacle tentacleControl() {
		if (!tentacle() || level == null || level.isClientSide()) {
			return null;
		}
		if (tentacleCtl == null) {
			tentacleCtl = new LimbTentacle();
		}
		return tentacleCtl;
	}

	/** LIMB-10 (client): where the claw goes (0 closed .. 1 open; LimbJointsClient). */
	public void clawTo(float open) {
		clawWant = Math.max(0.0F, Math.min(1.0F, open));
	}

	/** LIMB-10 (client): what the claw holds (LimbTentacleWheel HOLD_*; LimbJointsClient). */
	public void heldTo(int kind) {
		clawHeld = kind;
	}

	/** LIMB-10 (client): what the claw holds (LimbTentacleWheel HOLD_*). */
	public int clawHeld() {
		return clawHeld;
	}

	/** LIMB-10 (client): how far the claw is open at {@code pt}. */
	public float clawOpen(float pt) {
		return clawOpenO + (clawOpen - clawOpenO) * pt;
	}

	/** LIMB-7b: the new core drives this leg now. */
	public boolean coreDriven() {
		return level != null && coreT != null && level.getGameTime() <= coreUntil;
	}

	/** LIMB-14 (tests / traces): the tentacle joint follower's angles (null: none yet). */
	@Nullable
	public double[] smoothed() {
		if (claw && !lance && servo!=null) return servo.values();
        return smooth == null || !smooth.ready(servo == null ? -1 : servo.size()) ? null : smooth.values();
	}

	/** LIMB-7b: the new core's joint angles into the servo. */
	private void coreTargets(CraneRigServo s) {
        double[] t = coreT;
        if (claw && !lance && level!=null && (!level.isClientSide || finalPose) && t!=null && t.length==s.size()) {
            // Already integrated. A second follower would add delay and leave the swept trajectory.
            for (int i=0;i<t.length;i++) {
                s.setSpeed(i,LimbJoints.servoSpeed(1));
                s.setTarget(i,t[i]);
            }
            return;
        }
        if(lance && level!=null && level.isClientSide && finalPose && t!=null && t.length==s.size()){
            for(int i=0;i<t.length;i++)s.snapTo(i,t[i]);
            return;
        }
		if (claw && Double.isFinite(coreSpeed) && level != null) {
			// LIMB-14: a tentacle's joints through a damped spring each, at the order's speed; the servo takes its angles exactly
			long now = level.getGameTime();
			// LIMB-IK2 P0-B: ik2 - each joint under an acceleration / jerk limit with braking (LimbJointProfile); legacy - LIMB-14's spring
			boolean ik2 = LimbTentacleConfig.ik2();
			if (smooth == null || ik2 != smooth instanceof LimbJointProfile) {
				smooth = ik2 ? new LimbJointProfile() : new LimbJointSmooth();
			}
			if (!smooth.ready(s.size())) {
				smooth.reset(s.values());
			} else if (now - smoothTick != 1L) {
				smooth.resume(s.values());   // LIMB-IK2: ticks missed (or a time sync): ik2 keeps its speed, legacy starts at rest as before
			}
			smoothTick = now;
			double[] out = smooth.step(t, coreSpeed);
            if(lance && !level.isClientSide && tentacleCtl!=null && out.length>=2){
                int j=out.length-2;
                double before=out[j],side=out[j+1];
                tentacleCtl.followTip(facing().get2DDataValue(),slide.geometry(hinges),s.values(),out,coreSpeed);
                if(before!=out[j])smooth.pin(j,out[j]);
                if(side!=out[j+1])smooth.pin(j+1,out[j+1]);
            }
			for (int i = 0; i < s.size(); i++) {
				s.setSpeed(i, LimbJoints.servoSpeed(1.0));
				double d = s.setTarget(i, out[i]);
				if (Math.abs(d - out[i]) > 1.0e-9) {
					smooth.pin(i, d);   // at a limit: held there, at rest
				}
			}
			return;
		}
		double v = Double.isFinite(coreSpeed) ? coreSpeed : LimbJoints.servoSpeed(1.0);
		for (int i = 0; i < s.size(); i++) {
			s.setSpeed(i, v);
			s.setTarget(i, t != null && i < t.length && Double.isFinite(t[i]) ? t[i] : s.value(i));
		}
	}

	/** LIMB-3: this limb as a leg; null = not one (under two hinges, or assembled before LIMB-3: put back and assemble again). */
	@Nullable
	public LimbLeg leg() {
		if (leg == null && assembled && foot != null && !claw) {   // LIMB-10: a tentacle is no leg
			leg = LimbLeg.of(facing().get2DDataValue(), hinges, foot);
		}
		return leg;
	}

	public int gait() {
		return gait;
	}

	public boolean feet() {
		return feet;
	}

	public long gaitStart() {
		return gaitStart;
	}

	public long gaitStop() {
		return gaitStop;
	}

	/** Walking (trotting or crawling, started or about to start, not yet stopped). */
	public boolean walking() {
		return (gait == LimbGait.TROT || gait == LimbGait.CRAWL) && gaitStop < 0L;
	}

	/** R3f: walking a turn on the spot (LimbWalkPlan#spin), not stopping. */
	public boolean spinning() {
		return walking() && gaitSpinMax > 0.0;
	}

	/** The foot centre now (relative to this level: shipyard on a ship); null = not a leg. */
	@Nullable
	public double[] footNow() {
		LimbLeg l = leg();
		CraneRigServo s = servo;
		if (l == null || s == null) {
			return null;
		}
		int f2 = facing().get2DDataValue();
		int[][] geometry = slide.geometry(hinges);
		double[] c = LimbKinematics.carry(LimbKinematics.solve(f2, geometry, s.values()), geometry, f2, hinges.length - 1, l.foot[0], l.foot[1], l.foot[2]);
		return new double[] {worldPosition.getX() + c[0], worldPosition.getY() + c[1], worldPosition.getZ() + c[2]};
	}

	@Nullable
	public CraneRigServo servo() {
		return servo;
	}

	// ---- parts ----------------------------------------------------------------------------------------------------------

	/**
	 * LIMB-11: a tentacle's segments shove nothing (real client 11-19: swung at 540 deg/s they threw a sheep 28 blocks up
	 * and pushed a villager 8 blocks before the claw closed on it); a leg's still push what it steps into.
	 */
	@Override
	public boolean partsPush(net.minecraft.world.entity.Entity e) {
		return !tentacle();
	}

    // Transient, assigned only by the verified S50 controller, never copied with a schematic.
    private long stalkerHull;

    void stalkerHull(long shipId) { stalkerHull=shipId; }

    void retireStalker(ServerLevel level,long ship){
        if(ship<=0 || stalkerHull!=ship || !assembled)return;
        if(tentacleCtl!=null)tentacleCtl.release();
        dropFoot(level);
        for(UUID part:parts)retirePart(level,part);
        clearTable();
    }
    private void retirePart(ServerLevel level, UUID id) {
        CranePartEntity part=current(id);
        if (part==null && level.getEntity(id) instanceof CranePartEntity found) part=found;
        if (part!=null && part.level()==level && part.isAlive() && id.equals(part.getUUID())
                && worldPosition.equals(part.owner())) part.discard();
    }

    public boolean listsPart(UUID id) {
        if (!assembled || isRemoved()) return false;
        int i=parts.indexOf(id);
        return i>=0 && !(i<out.length && out[i]);
    }

    /** A UUID in a newly arrived table is not a pose. Wait for followPose to snap this exact entity. */
    public boolean posedPart(CranePartEntity part) {
        UUID id=part.getUUID();
        return listsPart(id) && !snapNext.contains(id) && current(id)==part && level.getEntity(part.getId())==part;
    }

    /** Maximum reach of the anchor chain including every slide at full extension. */
    public double partReach() {
        double reach=slide.sections, x=.5,y=.5,z=.5;
        int facing=facing().get2DDataValue();
        for (int[] hinge:hinges) {
            double[] p=LimbKinematics.pivot(facing,hinge);
            double dx=p[0]-x,dy=p[1]-y,dz=p[2]-z;
            reach+=Math.sqrt(dx*dx+dy*dy+dz*dz);
            x=p[0];y=p[1];z=p[2];
        }
        return reach+1;
    }

	@Override
	public boolean bindPart(CranePartEntity part) {
		if (!assembled || part.level()!=level || !worldPosition.equals(part.owner())) return false;
		UUID id=part.getUUID();
		if (!listsPart(id)) return false;
		part.markLimb();
		if (current(id)!=part) {
			bound.put(id,new WeakReference<>(part));
			snapNext.add(id);
			missingTicks.remove(id);
			recovery.remove(id);
		}
		return true;
	}

	/** The parts' pose now (base-relative anchors, LimbKinematics#solve; null: no servo). */
	@Nullable
	private double[][] currentPose() {
		CraneRigServo s = servo;
		return s == null || s.size() != 2 * hinges.length ? null : LimbKinematics.solve(facing().get2DDataValue(), slide.geometry(hinges), s.values());
	}

	private Map<UUID, CranePartEntity> boundNow() {
		Map<UUID, CranePartEntity> out = new HashMap<>();
		for (Map.Entry<UUID, WeakReference<CranePartEntity>> e : bound.entrySet()) {
			CranePartEntity p = e.getValue().get();
			if (p != null) {
				out.put(e.getKey(), p);
			}
		}
		return out;
	}

	/** LIMB-4: the part entities in part order (null: not bound here, or broken off). */
	public List<CranePartEntity> boundParts() {
		List<CranePartEntity> out = new ArrayList<>(parts.size());
		for (UUID id : parts) {
			out.add(current(id));
		}
		return out;
	}

	// ---- assembly ---------------------------------------------------------------------------------------------------------

	/** A player's click: assembled / put back in this block entity's next tick (as Create's bearing). */
	public void requestToggle(ServerPlayer player) {
		toggleNextTick = true;
		toggleBy = player.getUUID();
	}

	boolean assembleForS50() {
        if (!assembled && !toggleNextTick && operator==null) toggle(null);
        return assembled && !anyOut();
    }

    private void toggle(@Nullable ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (assembled && !damage.usable()) {   // LIMB-4: a broken leg is repaired (wrench) before it is put back
			if (player != null) {
				player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.radaraddon.limb_base.broken"), true);
			}
			return;
		}
		if (assembled && anyOut()) {
			// LIMB-8: the segments being edited go back on first (a second click puts the whole leg back)
			for (int j = 0; j < out.length; j++) {
				if (out[j] && !editIn(j, player)) {
					return;
				}
			}
			return;
		}
		LimbAssembly o;
		try {
			o = assembled ? LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), currentPose(), false)
					: LimbAssembler.assemble(sl, worldPosition, facing());
		} catch (RuntimeException e) {
			// a throw here must not take the server down with the click; logged in full
			LOG.error("[limb] {} at {} failed", assembled ? "putting back" : "assembling", worldPosition.toShortString(), e);
			o = LimbAssembly.failed(LimbAssembler.msg("internal_error"));
		}
		if (o.ok()) {
			if (assembled) {
				dropFoot(sl);
				LimbAssembler.putGlue(sl, worldPosition, glue, -1);   // LIMB-8b: the glue back with the blocks
				clearTable();
			} else {
				glue.clear();
				glue.addAll(o.glue);
				parts.clear();
				parts.addAll(o.parts);
				resetSlide();
				hinges = LimbKinematics.mounted(o.hinges.clone(), mountYawDeg);
				foot = o.foot == null ? null : o.foot.clone();
				lance=o.lance; claw = o.claw;
				tentacleCtl = null;
				leg = null;
				assembled = !parts.isEmpty();
				servo = LimbJoints.fresh(hinges);
				bound.clear();
				applyRedstone();
			}
		}
		if (player != null) {
			player.displayClientMessage(o.message, true);
		}
		syncAge = 0;
		setChanged();
		sendData();
	}

	private void clearTable() {
        stalkerHull=0;
		recovery.clear();
		missingTicks.clear();
		copiedIds.clear();
		snapNext.clear();
		out = new boolean[0];
		glue.clear();
		parts.clear();
		resetSlide();
		hinges = new int[0][];
		assembled = false;
		servo = null;
		follow = null;
		bound.clear();
		foot = null;
		lance=false; emitter.reset(); claw = false;   // LIMB-10
		tentacleCtl = null;
		leg = null;
		gait = LimbGait.OFF;
		feet = relaxing = false;
		gaitStop = -1L;
		footPrev = null;
		endJump();
		poseKind = LimbPose.NONE;
	}

	/** Broken (Create calls this only when not unloading the chunk): the parts go back into the world. */
	@Override
	public void remove() {
		super.remove();
		if (level instanceof ServerLevel sl && assembled && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			dropFoot(sl);
            // AIPool.discard marks the hull available *before* restoring the shipyard.
            // Disassembling now would emit Create placement packets and restore the old
            // tail into the very chunks that TAOV is clearing for the next occupant.
            if (stalkerHull>0 && com.verr1.taov.unstable.AIServer.MANAGER!=null
                    && com.verr1.taov.unstable.AIServer.MANAGER.isInPool(stalkerHull)) {
                for (UUID id : parts) retirePart(sl,id);
                clearTable();
                return;
            }
			damage.restore(this);   // LIMB-4: broken-off parts back first, so their blocks come back too
			try {
				LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), currentPose(), out, true);
				LimbAssembler.putGlue(sl, worldPosition, glue, -1);
			} catch (RuntimeException e) {
				LOG.error("[limb] putting back (base broken) at {} failed", worldPosition.toShortString(), e);
			}
			clearTable();
		}
	}

	// ---- controls ---------------------------------------------------------------------------------------------------------

	/** Redstone into the faces (block tick): on a change, every joint's targets follow it. */
	public void setRedstone(int up, int down, int left, int right) {
		int[] now = {up, down, left, right};
		if (Arrays.equals(now, redstone)) {
			return;
		}
		System.arraycopy(now, 0, redstone, 0, 4);
		setChanged();
		if (assembled && servo != null && gait == LimbGait.OFF) {
			applyRedstone();
			commanded();
		}
	}

	private void applyRedstone() {
		CraneRigServo s = servo;
		if (s != null) {
			LimbJoints.all(s, LimbJoints.pitchFromRedstone(redstone[0], redstone[1]), LimbJoints.yawFromRedstone(redstone[3], redstone[2]));
		}
	}

	/** Command: joint {@code j}'s targets (NaN yaw: unchanged). Returns false if there is no such joint. */
	public boolean setJoint(int j, double pitch, double yaw) {
		CraneRigServo s = servo;
		if (!assembled || s == null || j < 0 || 2 * j + 1 >= s.size()) {
			return false;
		}
		endGait();
		s.setTarget(2 * j, pitch);
		if (Double.isFinite(yaw)) {
			s.setTarget(2 * j + 1, yaw);
		}
		commanded();
		return true;
	}

	/** Command: every joint's targets (NaN yaw: unchanged). */
	public boolean setAll(double pitch, double yaw) {
		CraneRigServo s = servo;
		if (!assembled || s == null) {
			return false;
		}
		endGait();
		for (int j = 0; 2 * j + 1 < s.size(); j++) {
			s.setTarget(2 * j, pitch);
			if (Double.isFinite(yaw)) {
				s.setTarget(2 * j + 1, yaw);
			}
		}
		commanded();
		return true;
	}

	/** Command: every joint's speed (degrees per second, clamped by the servo). Returns the speed set, NaN if not assembled. */
	public double setSpeed(double degPerSecond) {
		CraneRigServo s = servo;
		if (!assembled || s == null) {
			return Double.NaN;
		}
		endGait();
		double v = Double.NaN;
		for (int i = 0; i < s.size(); i++) {
			v = s.setSpeed(i, degPerSecond);
		}
		commanded();
		return v;
	}

	private void commanded() {
		syncAge = 0;
		setChanged();
		sendData();
	}

	// ---- LIMB-3 gait (LimbWalk sets the same on every leg of a ship in one tick) ----------------------------------------

	/**
	 * A gait: {@code mode} STAND (now) or TROT / CRAWL starting at game time {@code start} (standing until then); the
	 * feet go on. Returns false if this is not a leg.
	 */
	public boolean beginGait(int mode, long start, double cycleTicks, double phase, int dir, double stride, double lift, double height, double duty) {
		LimbGaitParams g = new LimbGaitParams();
		g.cycleTicks = cycleTicks;
		g.rampTicks = cycleTicks;
		g.phase = phase;
		g.dir = dir;
		g.stride = stride;
		g.lift = lift;
		g.height = height;
		g.duty = duty;
		return beginGait(mode, start, g);
	}

	/**
	 * R2: a gait from a walk plan ({@link LimbWalkPlan#params}): as above, with the ramp, the walk's speed and this hip's
	 * place (turning). A new walk goes straight on from the heading the ship has when it starts; the control keeps the
	 * ground it knows (a walk started on a slope stands as it stood).
	 */
	public boolean beginGait(int mode, long start, LimbGaitParams g) {
		if (!assembled || servo == null || leg() == null) {
			return false;
		}
		double cycleTicks = g.cycleTicks, phase = g.phase, stride = g.stride, lift = g.lift, height = g.height, duty = g.duty;
		int dir = g.dir;
		gaitRamp = g.rampTicks;
		gaitSpeed = g.speed;
		gaitAlong = g.along;
		gaitMountTurn = g.mountTurn();
		gaitSide = g.side;
		gaitReachAlong = g.reachAlong;
		gaitReachSide = g.reachSide;
		gaitStrideMax = g.strideMax;
		gaitOut = g.out;
		gaitUpright = g.upright;
		gaitUprightStand = g.uprightStand;
		gaitSpinMax = Double.isFinite(g.spinMax) && g.spinMax > 0.0 ? g.spinMax : 0.0;
		gaitSpinOut = g.spinOut;
		gaitSpinAlong = g.spinAlong;
		gaitSpinSide = g.spinSide;
		heading.reset(start);
		ctl.omega = 0.0;
		endJump();
		lieStart = -1L;   // R3g: a new gait ends lying down
		holdStart = -1L;   // R3i: and standing over the feet a lost leg left
		gaitHoldAlong = gaitHoldSide = 0.0;
		thrAt = -1L;   // LIMB-5: a new walk goes at its own speed until a driver asks otherwise
		if (mode == LimbGait.STAND) {
			ctl.reset();
		}
		gait = mode;
		gaitStart = start;
		gaitStop = -1L;
		gaitCycle = cycleTicks;
		gaitPhase = phase;
		gaitDir = dir < 0 ? -1 : 1;
		gaitStride = stride;
		gaitLift = lift;
		gaitHeight = height;
		gaitDuty = duty > 0.0 && duty < 1.0 ? duty : LimbGait.duty(mode);
		feet = true;
		relaxing = false;
		commanded();
		return true;
	}

	/**
	 * R2: turn at {@code degPerSecond} (+ right) from game time {@code now} (0 = straight on), from the ship's heading then
	 * ({@link LimbHeading#ask}; LimbAdapt#turnRate holds the ship to it). Returns false if not walking.
	 */
	public boolean setTurn(double degPerSecond, long now) {
		if (!walking() || !heading.ask(degPerSecond, now)) {
			return false;
		}
		commanded();
		return true;
	}

	public double turnRate() {
		return heading.rate;
	}

	/** The walk slows down over one cycle from game time {@code at} and the leg stands. */
	public boolean stopGait(long at) {
		if (!walking()) {
			return false;
		}
		gaitStop = at;
		commanded();
		return true;
	}

	/** Every joint back to 0 at the standing speed; the feet come off once there (the body is lowered onto its belly). */
	public boolean relax() {
		return relax(LimbGait.STAND_SPEED);
	}

	/** R3g: as {@link #relax()} at {@code speed} deg/s (a walk left too few legs to stand: LimbGait#LIE_SPEED). */
	public boolean relax(double speed) {
		CraneRigServo s = servo;
		if (!assembled || s == null) {
			return false;
		}
		lieStart = -1L;
		holdStart = -1L;
		gaitHoldAlong = gaitHoldSide = 0.0;
		thrAt = -1L;
		gait = LimbGait.OFF;
		gaitStop = -1L;
		relaxing = feet;
		endJump();
		poseKind = LimbPose.NONE;
		for (int i = 0; i < s.size(); i++) {
			s.setSpeed(i, speed);
			s.setTarget(i, 0.0);
		}
		commanded();
		return true;
	}

	/** R3g: lying down (LimbWalk#legLost). */
	public boolean lyingDown() {
		return lieStart >= 0L;
	}

	/**
	 * R3g, server: standing, lie the body down - this leg's height from {@code from} to {@code to} over {@code ticks} from
	 * game time {@code now} (LimbPose#lieHeight; every leg of the ship the same ticks), then the feet off and the joints back
	 * to 0 (LimbWalk#legLost). False when not standing on its feet.
	 */
	public boolean lieDown(long now, double from, double to, double ticks) {
		if (!assembled || leg() == null || !feet || gait != LimbGait.STAND || !Double.isFinite(from) || !Double.isFinite(to)) {
			return false;
		}
		lieStart = now;
		lieFrom = from;
		lieTo = to;
		lieTicks = Math.max(1.0, ticks);
		commanded();
		return true;
	}

	/** R3g, server: down - the feet come off now (the body rests on its belly) and the joints go back to 0. */
	private void lieDone(ServerLevel sl) {
		relax(LimbGait.LIE_SPEED);
		relaxing = feet = false;
		dropFoot(sl);
		commanded();
	}

	/**
	 * R3i, server: standing (a fresh stand, LimbWalk#legLost), the body moves over the feet a lost leg left - this foot held
	 * {@code along} its facing and {@code side} to its right off its stand point (blocks; LimbWalkPlan#holdOffset), eased in
	 * from game time {@code now} (LimbPose#holdShare). False when not standing.
	 */
	public boolean holdOver(long now, double along, double side) {
		if (!assembled || leg() == null || gait != LimbGait.STAND || !Double.isFinite(along) || !Double.isFinite(side)) {
			return false;
		}
		holdStart = now;
		gaitHoldAlong = along;
		gaitHoldSide = side;
		commanded();
		return true;
	}

	/** LIMB-5 R1: the walk's planned speed (m/s; what the legs allow of the speed asked). */
	public double gaitSpeed() {
		return gaitSpeed;
	}

	/** LIMB-5: this walk's throttle at game time {@code now} (0..1; 1 when no driver asked). */
	public double throttleNow(long now) {
		return thrAt < 0L ? 1.0 : LimbDriveMath.throttleAt(thrAt, thrFrom, thrTo, thrRate, now);
	}

	/**
	 * LIMB-5, server: a driver's throttle on this walk - from where it is now toward {@code to} (0..1) at the gait's own
	 * acceleration (LimbDriveMath#rate of the walk's speed). False when not walking or turning on the spot.
	 */
	public boolean setThrottle(long now, double to) {
		if (!walking() || spinning()) {
			return false;
		}
		thrFrom = throttleNow(now);
		thrAt = now;
		thrTo = LimbDriveMath.clamp(to);
		// R1: down (braking) faster than up; each change keeps its own rate (TR), so the clients reckon the same
		thrRate = thrTo < thrFrom ? LimbDriveMath.rateDown(gaitSpeed, gaitRamp) : LimbDriveMath.rate(gaitSpeed, gaitRamp);
		commanded();
		return true;
	}

	/**
	 * LIMB-5, server: this walk (or turn on the spot) is a driver's - its throttle recorded at full when none yet (TA..TR, so it
	 * is saved): without a driver for its ship later (the server restarted, the chunks unloaded and came back) it stops itself
	 * ({@link #gaitTargets}); a walk asked by command (none recorded) walks on as ever.
	 */
	public void driven(long now) {
		if (!walking() || thrAt >= 0L) {
			return;
		}
		thrAt = now;
		thrFrom = 1.0;
		thrTo = 1.0;
		thrRate = LimbDriveMath.rate(gaitSpeed, gaitRamp);
		commanded();
	}

	/** R3i: standing over the feet a lost leg left (LimbWalk#legLost). */
	public boolean holding() {
		return holdStart >= 0L;
	}

	/**
	 * R3g: this leg was lost (LIMB-4 LimbDamage: its foot no longer bears, LimbWalk#legLost): what is left of it stops where it
	 * is - the gait ends, every joint held (it swung on with the walk's gait).
	 */
	public void holdStub() {
		CraneRigServo s = servo;
		endGait();
		if (s != null) {
			for (int i = 0; i < s.size(); i++) {
				s.setTarget(i, s.value(i));
			}
		}
		commanded();
	}

	/** A manual command takes the joints over: the gait ends where it is, the feet stay on. */
	private void endGait() {
		lieStart = -1L;
		holdStart = -1L;
		gaitHoldAlong = gaitHoldSide = 0.0;
		thrAt = -1L;
		gait = LimbGait.OFF;
		gaitStop = -1L;
		relaxing = false;
		endJump();
		poseKind = LimbPose.NONE;
	}

	// ---- R3c body moves (LimbWalk sets the same on every leg of a ship in one tick) ---------------------------------------

	/** R3c: the body's pitch (deg, + nose up) at game time {@code now}: the move's (LimbPose#pitch); none: level. */
	public double pitchAt(long now) {
		double p = poseKind == LimbPose.NONE ? 0.0 : LimbPose.pitch(poseKind, now - poseStart, poseFrom, poseAmp);
		return Double.isFinite(p) ? p : 0.0;
	}

	/**
	 * R3c: a pitch move ({@code kind}: LimbPose HOLD to {@code amp}, ROCK_DOWN / ROCK_UP {@code amp} each way) from the pitch
	 * the body is at at {@code now}. Standing or walking on its feet only; false otherwise.
	 */
	public boolean setPose(int kind, double amp, long now) {
		if (!assembled || leg() == null || !feet || gait == LimbGait.OFF || relaxing) {
			return false;
		}
		poseFrom = pitchAt(now);
		poseKind = kind;
		poseStart = now;
		poseAmp = Double.isFinite(amp) ? amp : 0.0;
		commanded();
		return true;
	}

	/** R3c: the pitch the body holds once its move is over. */
	public double pitchHeld() {
		return poseKind == LimbPose.NONE ? 0.0 : LimbPose.held(poseKind, poseFrom, poseAmp);
	}

	/** R3c: a pitch move under way at {@code now} (and a second after, the legs catching up): the standing servos run faster. */
	private boolean poseMoving(long now) {
		double len = poseKind == LimbPose.NONE ? 0.0 : LimbPose.moveLength(poseKind, poseFrom, poseAmp);
		return len > 0.0 && now - poseStart <= len + 20.0;
	}

	/** R3c: the joints are within LimbPose#SETTLED_GAP of their targets (a jump starts only from a settled stand). */
	public boolean settled() {
		CraneRigServo s = servo;
		if (s == null) {
			return false;
		}
		double[] t = new double[s.size()];
		for (int i = 0; i < t.length; i++) {
			t[i] = s.target(i);
		}
		return LimbPose.gap(s.values(), t) < LimbPose.SETTLED_GAP;
	}

	/** R3c: the foot's place along the walk from the hips' centroid (LimbLegControl#footAlong of this leg's gait). */
	public double footAlong() {
		return gaitAlong + (gaitDir < 0 ? -gaitOut : gaitOut) * Math.cos(Math.toRadians(gaitMountTurn));
	}

	/**
	 * R3c: a standing leg takes the frame of a walk plan's leg {@code frame} (LimbWalkPlan#framed: the nose that walk's
	 * forward, the hips' places along / across it), keeping what it stands on. False while walking (the walk's frame).
	 */
	public boolean frame(LimbGaitParams frame) {
		if (walking() || gait == LimbGait.OFF) {
			return false;
		}
		gaitDir = frame.dir < 0 ? -1 : 1;
		gaitMountTurn = frame.mountTurn();
		gaitAlong = frame.along;
		gaitSide = frame.side;
		gaitReachAlong = frame.reachAlong;
		gaitReachSide = frame.reachSide;
		return true;
	}

	/** R3c: this leg's height now (hip to foot centre: the control's, else the plan's) - where a jump starts from. */
	public double heightNow() {
		return Double.isFinite(ctl.height) ? ctl.height : gaitHeight;
	}

	/** R3c: a jump with {@code plan} (LimbPose#jumpPlan) from game time {@code now}: standing on its feet only; false otherwise. */
	public boolean beginJump(double[] plan, long now) {
		double[] p = LimbPose.jumpPlanOf(plan);
		if (p == null || !assembled || leg() == null || !feet || relaxing || gait != LimbGait.STAND || jumping) {
			return false;
		}
		jumpPlan = p;
		jumpStart = now;
		jumpBase = heightNow();
		jumping = true;
		ctl.jumpStart();
		commanded();
		return true;
	}

	/** R3c: this leg is jumping (its landing not over yet). */
	public boolean jumping() {
		return jumping;
	}

	private void endJump() {
		jumping = false;
		jumpStart = -1L;
		jumpPlan = null;
	}

	/**
	 * This tick's gait targets into the servo (both sides, same game time → same targets). The server ends a stopped walk
	 * (standing) and a walk stopped before it started. R2: the server steers the gait and adapts it to the ground first
	 * ({@link #control}); the client applies the server's last results.
	 */
	private void gaitTargets(CraneRigServo s, long now, boolean server) {
		LimbLeg l = leg();
		if (gait == LimbGait.OFF || l == null) {
			return;
		}
		int pattern = gait;
		boolean walk = pattern == LimbGait.TROT || pattern == LimbGait.CRAWL;
		// LIMB-5: a driver's walk (#driven) whose ship has no driver - the server restarted, the chunks unloaded and came back,
		// the driver let go long ago (LimbDrive#ORPHAN_TICKS) - stops: no one else would ever stop it. R1: braking as a driver
		// letting go does (the throttle down, then it stands at none) - the gait's own stop ramps down as slowly as it started
		// (5 m/s: 3.4 s, then 0.3 m/s on); a turn on the spot stops as /radar_limb stop does
		if (server && walk && thrAt >= 0L && gaitStop < 0L && now >= gaitStart && level instanceof ServerLevel own
				&& !LimbDrive.drives(VsPhysics.shipId(VsPhysics.shipAt(own, worldPosition)))) {
			if (spinning() || throttleNow(now) <= 0.0) {
				stopGait(now);
			} else if (thrTo > 0.0) {
				setThrottle(now, 0.0);
			}
		}
		double ticks = now - gaitStart, stopTicks = gaitStop >= 0L ? now - gaitStop : -1.0;
		// LIMB-5: a walk at no throttle steps in place (no stride, LimbLegControl#steer); stopped so, it ends at once - no stride
		// to ramp down (the stop's ramp would step on in place for a cycle). R1: each leg once its foot is down - ended in its
		// swing, the lifted leg took the stand's speed (LimbGait#STAND_SPEED) to come down, and a turn on the spot asked then
		// waited for it (real game after 5 m/s: 2.5 s)
		boolean idle = walk && throttleNow(now) <= 0.0 && (gaitStop < 0L || now < gaitStart || !stepping(ticks));
		if (walk && (now < gaitStart || gaitStop >= 0L && (idle || LimbGait.stopped(stopTicks, gaitRamp)))) {
			pattern = LimbGait.STAND;
			if (server && gaitStop >= 0L) {
				if (thrAt >= 0L) {
					walkEnded = now;   // R1: a driver's walk (the client sees it end in #read)
				}
				gait = LimbGait.STAND;
				gaitStop = -1L;
				thrAt = -1L;   // LIMB-5: the walk's throttle goes with it
				commanded();
			}
		}
		if (server && lieStart >= 0L && now - lieStart >= lieTicks && level instanceof ServerLevel down) {
			lieDone(down);   // R3g: down (before this tick's stand targets would take the joints back)
			return;
		}
		if (server && pattern == LimbGait.STAND && holdStart >= 0L && level instanceof ServerLevel held
				&& LimbWalk.tilt(held, worldPosition) > LimbWalkPlan.HOLD_TILT_MAX) {
			LimbWalk.legLost(held, worldPosition);   // R3i: not keeping its balance on the feet left - they lie it down
			return;
		}
		LimbGaitParams g = params(pattern);
		if (walk) {
			g.throttle = throttleNow(now);   // LIMB-5: the driver's throttle (1 for a walk asked by command)
		}
		if (pattern == LimbGait.STAND && holdStart >= 0L) {
			// R3i: standing over the feet a lost leg left - each foot held off its stand point, eased in (LimbPose#holdShare)
			double share = LimbPose.holdShare(now - holdStart);
			g.holdAlong = gaitHoldAlong * share;
			g.holdSide = gaitHoldSide * share;
		}
		if (server && level instanceof ServerLevel sl) {
			control(sl, g, l, now, ticks, stopTicks, pattern != LimbGait.STAND);
		} else {
			if (pattern != LimbGait.STAND) {
				ctl.asked = heading.rate != 0.0;   // R3: as the server's turn (LimbAdapt#fit)
				ctl.steer(g);
			}
			ctl.apply(g);
		}
		double[] t = LimbGait.targets(g, ticks, stopTicks, l, hinges.length);
		if (pattern == LimbGait.STAND && !jumping) {
			LimbPose.foldFirst(l, s.values(), t);   // R3e: an arched leg folds its ankle before hip and knee move
		}
		// R3b: a sprint's servos faster; R3c: a jump's as a sprint's, a pitch move's faster than the stand's
		double speed = pattern == LimbGait.STAND ? LimbPose.standServo(jumping, poseMoving(now), LimbPose.gap(s.values(), t)) : LimbGait.walkSpeed(g, l);
		if (pattern == LimbGait.STAND && (lieStart >= 0L || holdStart >= 0L && now - holdStart < LimbPose.HOLD_TICKS)) {
			speed = LimbPose.standServo(true, false, 0.0);   // R3g: lying down's as a jump's; R3i: moving over the feet left too
		} else if (pattern == LimbGait.STAND && !jumping && now - walkEnded < LimbPose.RETURN_TICKS) {
			speed = Math.max(speed, LimbPose.RETURN_SERVO);   // LIMB-5 R1: a driver's walk just ended
		}
		for (int i = 0; i < s.size(); i++) {
			s.setSpeed(i, speed);
			s.setTarget(i, i < t.length ? t[i] : 0.0);
		}
	}

	/** LIMB-5 R1: this leg's foot in its swing {@code ticks} into the walk (LimbLegControl#phaseOf). */
	private boolean stepping(double ticks) {
		return LimbLegControl.phaseOf(params(gait), ticks)[1] > 0.5;
	}

	/** This leg's gait as saved ({@code pattern}: this tick's - standing before a walk's start / after its stop). */
	private LimbGaitParams params(int pattern) {
		LimbGaitParams g = new LimbGaitParams();
		g.pattern = pattern;
		g.duty = gaitDuty;
		g.cycleTicks = gaitCycle;
		g.rampTicks = gaitRamp;
		g.phase = gaitPhase;
		g.dir = gaitDir;
		g.setMountTurn(gaitMountTurn);
		g.stride = gaitStride;
		g.lift = gaitLift;
		g.height = gaitHeight;
		g.speed = gaitSpeed;
		g.along = gaitAlong;
		g.side = gaitSide;
		g.reachAlong = gaitReachAlong;
		g.reachSide = gaitReachSide;
		g.strideMax = gaitStrideMax;
		g.out = gaitOut;
		g.upright = gaitUpright;
		g.uprightStand = gaitUprightStand;
		g.spinMax = gaitSpinMax;
		g.spinOut = gaitSpinOut;
		g.spinAlong = gaitSpinAlong;
		g.spinSide = gaitSpinSide;
		return g;
	}

	/**
	 * R2, server: steers this tick's gait {@code g} (the turn: heading hold toward the heading asked) and adapts it to the
	 * ground ({@link LimbGroundProbe}, {@link LimbLegControl#terrain}), as the offline walker does each tick. Not on a
	 * loaded ship: the plan's gait, flat.
	 */
	private void control(ServerLevel sl, LimbGaitParams g, LimbLeg l, long now, double ticks, double stopTicks, boolean walkingNow) {
		Object ship = VsPhysics.shipAt(sl, worldPosition);
		double hNom = g.height, baseLift = g.lift;
		double[] jp = jumping && !walkingNow ? jumpPlan : null;
		if (jumping && (jp == null || now - jumpStart >= LimbPose.jumpEnd(jp))) {
			endJump();   // over whatever happened (LimbPose#jumpEnd), or a walk began
			commanded();
			jp = null;
		}
		int f2 = facing().get2DDataValue();
		double ramp = walkingNow ? LimbGait.ramp(g, ticks, stopTicks) : 0.0;   // R3f: a turn on the spot's own
		if (walkingNow && ship != null) {
			double[] f0 = LimbKinematics.rotateYaw(LimbKinematics.forward(f2), mountYawDeg - gaitMountTurn);
			Vec3 fw = VsPhysics.directionToWorld(ship, new Vec3(f0[0] * gaitDir, 0.0, f0[2] * gaitDir), false);
			double going = fw == null ? Double.NaN : LimbAdapt.heading(fw.x, fw.z);
			double target = heading.target(now, going);
			if (Double.isFinite(target)) {
				ctl.turn(heading.rate, target, going);
			}
		}
		if (walkingNow) {
			ctl.steer(g);
		}
		double[] ph = walkingNow ? LimbLegControl.phaseOf(g, ticks) : new double[] {0.0, 0.0, 0.0};
		boolean swing = walkingNow && ramp > 0.0 && ph[1] > 0.5;
		double[] foot = footNow();
		if (ship == null || foot == null) {
			groundRef = Double.NaN;
			ctl.apply(g);
			return;
		}
		ground.reachBand = poseMoving(now) ? LimbPose.REACH_BAND : 0.0;   // R3c: a pitch move moves the body by position
		groundRef = new LimbGroundProbe(sl).sample(ship, worldPosition, f2, l, g, ctl, foot, ramp, swing, ph[2], hNom,
				VsPhysics.footControllerIfPresent(ship), LimbPose.slope(pitchAt(now)), ground);
		if (lieStart >= 0L) {
			// R3g: lying down - the height straight down to the fold (LimbPose#lieHeight), the ground not followed
			ctl.lower(g, LimbPose.lieHeight(lieFrom, lieTo, lieTicks, now - lieStart), ground.reachNow, l);
			return;
		}
		if (jp != null) {
			// R3c: the jump's heights from where this leg stood, the landing giving way as the body comes down (LimbLegControl#jump)
			double tj = now - jumpStart;
			Vec3 vel = VsPhysics.linearVelocity(ship);
			boolean over = ctl.jump(g, jumpBase + LimbPose.jumpOffset(jp, tj), LimbPose.jumpPhase(jp, tj) == LimbPose.AIR, ground.reachNow,
					vel == null ? Double.NaN : vel.y, LimbPose.FALL_SHARE * jp[LimbPose.J_V], l);
			if (over) {
				endJump();
				commanded();
			}
			return;
		}
		ctl.terrain(g, swing, swing ? (ph[0] - g.duty) / (1.0 - g.duty) : 0.0, ground, hNom, baseLift, l);
	}

	/** R3: a saved number, 0 when absent / not finite. */
	private static double finite(@Nullable CompoundTag g, String key) {
		double v = g != null && g.contains(key, Tag.TAG_DOUBLE) ? g.getDouble(key) : 0.0;
		return Double.isFinite(v) ? v : 0.0;
	}

	/** R2, server: the control's results as sent to the client. */
	private double[] ctlNow() {
		return new double[] {ctl.omega, ctl.height, ctl.heightFrom, ctl.lift, ctl.liftPower, ctl.shift, ctl.shiftFrom, ctl.lean, ctl.pitchLean, ctl.pitch};
	}

	/** R2, server: the client needs the control's results again (changed by more than CTL_EPS since last sent). */
	/** The control's results off the last sent by more than {@code eps} (the turn rate: {@code epsTurn}), or one became / stopped being NaN. */
	private boolean ctlChanged(double eps, double epsTurn) {
		double[] now = ctlNow(), sent = ctlSent;
		if (sent == null) {
			return true;
		}
		for (int i = 0; i < now.length; i++) {
			boolean a = Double.isFinite(now[i]), b = Double.isFinite(sent[i]);
			if (a != b || a && Math.abs(now[i] - sent[i]) > (i == 0 ? epsTurn : eps)) {
				return true;
			}
		}
		return false;
	}

	/** Server: the foot to the ship's physics (or taken off it). */
	private void publishFoot(ServerLevel sl, CraneRigServo s) {
		LimbLeg l = leg();
		// LIMB-4: a broken leg has no foot (its foot part fell off): the physics must not stand on it
		Object ship = feet && l != null && damage.usable() ? VsPhysics.shipAt(sl, worldPosition) : null;
		if (anyOut()) {
			ship = null;   // LIMB-8: a segment out being edited - the leg holds still off the ground
		}
		if (ship == null) {
			dropFoot(sl);
			return;
		}
		VsFootInducer ind = VsPhysics.footController(ship);
		double[] now = footNow();
		Vec3 w = now == null ? null : VsPhysics.pointToWorld(ship, new Vec3(now[0], now[1], now[2]), false);
		if (ind == null || w == null || !Double.isFinite(w.x) || !Double.isFinite(w.y) || !Double.isFinite(w.z)) {
			return;   // not a loaded ship this tick: the physics drops the foot when it goes stale
		}
		double[] prev = footPrev != null ? footPrev : now;
		footPrev = now;
		int cx = (int) Math.floor(w.x), cz = (int) Math.floor(w.z);
		WheelLevelProbe probe = new WheelLevelProbe(sl);
		// R3b: a fast walker's grid reaches further: the physics sees the ship up to GRID_LEAD_SECONDS on (LimbFootSpec#reach)
		int reach = gridReach(gait != LimbGait.OFF ? gaitSpeed : 0.0), side = 2 * reach + 1;
		double[] tops = new double[side * side];
		for (int dz = -reach; dz <= reach; dz++) {
			for (int dx = -reach; dx <= reach; dx++) {
				tops[(dz + reach) * side + dx + reach] = probe.top(cx + dx + 0.5, cz + dz + 0.5, w.y + GROUND_UP, w.y - GROUND_DOWN);
			}
		}
		ind.putFoot(new LimbFootSpec(worldPosition.asLong(), prev, now, LimbLeg.RADIUS, cx, cz, tops, System.nanoTime(), groundRef,
				gait != LimbGait.OFF ? footAlong() : Double.NaN));   // the foot's place (R3: out from the hip)
		footOut = true;
		if (walking() || s.moving()) {
			// a walking / rising walker must not be frozen idle (QoS): throttled per ship
			if (sl.getGameTime() % 20L == 0L) {
				VsPhysics.wake(ship);
			}
		}
	}

	private void dropFoot(ServerLevel sl) {
		footPrev = null;
		if (!footOut) {
			return;
		}
		footOut = false;
		VsFootInducer ind = VsPhysics.footControllerIfPresent(VsPhysics.shipAt(sl, worldPosition));
		if (ind != null) {
			ind.removeFoot(worldPosition.asLong());
		}
	}

	/** The foot's last physics step on the ship: {normal force N, slip m/s, nanos}; null = none. Server. */
	@Nullable
	public double[] footLoad() {
		if (!(level instanceof ServerLevel sl)) {
			return null;
		}
		VsFootInducer ind = VsPhysics.footControllerIfPresent(VsPhysics.shipAt(sl, worldPosition));
		return ind == null ? null : ind.load(worldPosition.asLong());
	}

	// ---- tick -------------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		damage.tick(this);   // LIMB-4: hit registry, repair timeout, damaged look
		if (toggleNextTick && level instanceof ServerLevel sl) {
			toggleNextTick = false;
			toggle(toggleBy == null ? null : sl.getServer().getPlayerList().getPlayer(toggleBy));
			toggleBy = null;
		}
		if (editNextTick >= 0 && level instanceof ServerLevel sl) {
			int j = editNextTick;
			editNextTick = -1;
			editOut(j, editBy == null ? null : sl.getServer().getPlayerList().getPlayer(editBy));
			editBy = null;
		}
		CraneRigServo s = servo;
		if (!assembled || s == null || s.size() != 2 * hinges.length) {
			return;
		}
		// after the entities ticked (both sides): servo, then the kinematics, then every claimed part
		boolean client = level.isClientSide();
        long traceStart=lance && LimbToolTrace.ON ? System.nanoTime() : 0;
		CraneRigFollow f = follow;
		if (client) {
			// LIMB-10: the claw toward where the server says, at its own speed (drawn interpolated: LimbClawRender)
			clawOpenO = clawOpen;
			clawOpen += Math.max(-LimbTentacle.CLAW_STEP, Math.min(LimbTentacle.CLAW_STEP, clawWant - clawOpen));
		} else if (claw) {
			// LIMB-10: a tentacle's controller drives it (coreDrive) from its assembly on: standing by, or its order
			if (tentacleCtl == null) {
				tentacleCtl = new LimbTentacle();
			}
			if (lance) emitter.point((ServerLevel)level,this);
            tentacleCtl.tick((ServerLevel) level, this, s);
		}
		// LIMB-7b: driven by the new core (LimbCoreWalker), the joints follow its angles - its own gait not run
		boolean core = coreDriven();
		if (core) {
			coreTargets(s);
		} else {
			gaitTargets(s, level.getGameTime(), !client);
		}
		if (client && f != null && gait == LimbGait.OFF && !core) {
			f.tick(s);
		} else {
			// the server, or a client running the same gait from the same game time
			s.step();
		}
		if (anyOut()) {
			// LIMB-8: a segment is out being edited - the rest of the leg holds still, straight (its blocks were put back there)
			for (int i = 0; i < s.size(); i++) {
				s.snapTo(i, 0.0);
			}
		}
		if (claw && core && !coreContact && !(client && finalPose) && !anyOut()) {
			// LIMB-14: a tentacle's segments stop against solid blocks - the world's, its own hull's (both sides alike)
			LimbTentacleClearance.keep(level, worldPosition, facing().get2DDataValue(), slide.geometry(hinges), s, boundParts(), smooth, lance ? sweep : null, lance ? footCell() : null);
		} else if (claw && !client) {
			LimbTentacleClearance.idle(worldPosition);   // not tried this tick: nothing held back (no stale count for the detour)
		}
        if(!client && claw && core && tentacleCtl!=null){
            double[] angles=s.values();
            if(!lance || !java.util.Arrays.equals(angles,lastTipPose) || (level.getGameTime()+worldPosition.hashCode())%2==0){
                LimbJointsPacket.send((ServerLevel)level,worldPosition,new long[]{worldPosition.asLong()},
                    new double[][]{angles},new float[]{lance ? 0 : tentacleCtl.clawTarget()},
                    new byte[]{(byte)(lance ? 0 : tentacleCtl.holding())},new float[]{(float)coreSpeed},
                    new byte[]{LimbJointsPacket.FINAL_POSE});
                lastTipPose=angles;
            }
        }
        double[][] pose = LimbKinematics.solve(facing().get2DDataValue(), slide.geometry(hinges), s.values());
        boolean resync=partMotion.resync(level,worldPosition) || jumping;
        if (!client && level.getGameTime() % LimbPartChunks.EVERY == 0L) {
			// LB-2: the chunks the parts stand in load with the base (on a ship VS loads only the ship chunks with blocks)
			LimbPartChunks.keep((ServerLevel) level, worldPosition, pose, LimbKinematics.rest(facing().get2DDataValue(), hinges));
		}
		rebind(pose,resync);
		for (int i = 0; i < parts.size() && i < pose.length; i++) {
			WeakReference<CranePartEntity> ref = bound.get(parts.get(i));
			CranePartEntity e = ref == null ? null : ref.get();
			if (e != null && e.isAlive()) {
				double[] p = pose[i];
				if (!worldPosition.equals(e.owner()) || e.level()!=level || i<out.length && out[i]) continue;
				Vec3 at=Vec3.atLowerCornerOf(worldPosition).add(p[0],p[1],p[2]);
				double[] rotation={p[3],p[4],p[5],p[6]};
				e.followPose(at,rotation,snapNext.remove(parts.get(i)) || resync);
                if (!client && lance && i==parts.size()-1) emitter.tick((ServerLevel)level,this,e);
			}
		}
		if (traceStart!=0) LimbToolTrace.record(level.getGameTime(),System.nanoTime()-traceStart,client);
        if (!client) {
            ServerLevel sl = (ServerLevel) level;
            if (core) {
				dropFoot(sl);   // LIMB-7b: the new core puts the force on the planted feet itself (VsFootInducer)
			} else {
				publishFoot(sl, s);
			}
			if (relaxing && !s.moving()) {
				relaxing = feet = false;
				dropFoot(sl);
				commanded();
			}
			boolean moving = s.moving();
			ctlAge++;
			// R3c: a jump / a pitch move changes the legs' heights fast - the client's legs follow every tick while it lasts
			int every = jumping || poseMoving(level.getGameTime()) ? 1 : CTL_SYNC_TICKS;
			if (lieStart >= 0L) {
				every = 1;   // R3g: lying down too
			}
			if (gait != LimbGait.OFF && (ctlAge >= every && ctlChanged(CTL_EPS, 0.2)
					|| ctlAge >= CTL_SETTLE_TICKS && ctlChanged(CTL_SETTLED_EPS, CTL_SETTLED_EPS))) {
				// R2: the client runs the same gait with the control's results (heights, lift, foothold, turn) from here
				ctlAge = 0;
				syncAge = 0;
				sendData();
			} else if (moving && ++syncAge >= SYNC_TICKS || !moving && wasMoving) {
				// moving: the client's follower is told at least every SYNC_TICKS; stopped: saved where it stopped, told once
				syncAge = 0;
				setChanged();
				sendData();
			}
			wasMoving = moving;
		}
	}

	/**
	 * RIG-S1 (as the crane base): a part only claims its owner from its own tick, and a part entity in a chunk this side
	 * has not loaded does not tick (a client gets only the ship chunks VS sends) - the base looks such a part up itself:
	 * the server by UUID, the client near where the part should be.
	 */
	private void rebind(double[][] pose,boolean force) {
        boolean scheduled=level!=null && level.getGameTime()%REBIND_TICKS==0;
		if (level==null || !scheduled && !force) {
			return;
		}
		for (int i = 0; i < parts.size() && i < pose.length; i++) {
			UUID id = parts.get(i);
			WeakReference<CranePartEntity> ref = bound.get(id);
			CranePartEntity have = ref == null ? null : ref.get();
			if (have != null && have.isAlive() && have.level()==level && worldPosition.equals(have.owner())) {
				continue;
			}
			CranePartEntity found = null;
			if (level instanceof ServerLevel sl) {
				if (sl.getEntity(id) instanceof CranePartEntity e && e.isAlive()) {
					found = e;
				}
			} else {
				double[] a = pose[i];
				AABB box = new AABB(worldPosition.getX() + a[0], worldPosition.getY() + a[1], worldPosition.getZ() + a[2],
						worldPosition.getX() + a[0] + 1.0, worldPosition.getY() + a[1] + 1.0, worldPosition.getZ() + a[2] + 1.0)
						.inflate(REBIND_REACH);
				for (CranePartEntity e : level.getEntitiesOfClass(CranePartEntity.class, box, c -> c.isAlive() && id.equals(c.getUUID()))) {
					found = e;
					break;
				}
			}
			if (found!=null && worldPosition.equals(found.owner())) bindPart(found);
			else if (scheduled && level instanceof ServerLevel sl && !(i<out.length && out[i]) && damage.usable()) {
				if (recovery.containsKey(id)) recover(sl,i,pose[i]);
				else if (missingTicks.merge(id,REBIND_TICKS,Integer::sum)==60)
					LOG.warn("[limb-load] no saved geometry base={} row={} uuid={} foundOwner={}",worldPosition,i,id,found==null?null:found.owner());
			}
		}
	}

	// ---- save / sync ------------------------------------------------------------------------------------------------------

	@Override
	protected void write(CompoundTag compound, boolean clientPacket) {
        if(!clientPacket && gaitDesign.length>0) compound.putByteArray("LimbGaitDesign1",gaitDesign);
		super.write(compound, clientPacket);
		if (clientPacket && level != null) {
			compound.putLong(NBT_TIME, level.getGameTime());
		}
		compound.putFloat("mountYawDeg", mountYawDeg);
		compound.putBoolean(NBT_ASSEMBLED, assembled);
		if (!clientPacket && assembled) compound.putLong(ORIGIN,worldPosition.asLong());
		ListTag rows = new ListTag();
		for (int i = 0; i < parts.size() && i < hinges.length; i++) {
			CompoundTag t = new CompoundTag();
			t.putUUID("Id", parts.get(i));
			if (!clientPacket && level instanceof ServerLevel) saveSegment(t,i);
			t.putInt("K", hinges[i][0]);
			t.putInt("A", hinges[i][1]);
			t.putInt("B", hinges[i][2]);
			t.putInt("N", hinges[i][3]);
			if (hinges[i].length > 4 && hinges[i][4] != 0) {
				t.putInt("W", hinges[i][4]);   // R3e (add-only): a wide-angle joint; R3h: 1 bending down (R3e's), 2 up
			}
			rows.add(t);
		}
		compound.put(NBT_PARTS, rows);
		if (!clientPacket && !glue.isEmpty()) {
			ListTag gl = new ListTag();
			for (double[] g : glue) {
				ListTag t = new ListTag();
				for (double d : g) {
					t.add(net.minecraft.nbt.DoubleTag.valueOf(d));
				}
				gl.add(t);
			}
			compound.put(NBT_GLUE, gl);
		}
		if (anyOut()) {
			List<Integer> o = new ArrayList<>();
			for (int j = 0; j < out.length; j++) {
				if (out[j]) {
					o.add(j);
				}
			}
			compound.putIntArray(NBT_OUT, o.stream().mapToInt(Integer::intValue).toArray());
		}
		CraneRigServo s = servo;
		if (s != null) {
			ListTag l = new ListTag();
			for (int i = 0; i < s.size(); i++) {
				CompoundTag t = new CompoundTag();
				t.putDouble("V", s.value(i));
				t.putDouble("T", s.target(i));
				t.putDouble("S", s.speed(i));
				l.add(t);
			}
			compound.put(NBT_JOINTS, l);
		}
		// LIMB-4: the damage state (left out while undamaged)
		CompoundTag dmg = new CompoundTag();
		damage.write(dmg);
		if (clientPacket) {
			dmg.remove(LimbDamage.NBT_LOST);   // LIMB-4: the fallen parts' saved entities stay on the server
		}
		if (!dmg.isEmpty()) {
			compound.put(LimbDamage.NBT, dmg);
		}
		if (!clientPacket) {
			compound.putIntArray(NBT_REDSTONE, redstone);
		}
		if (assembled && foot != null) {
			compound.putIntArray(NBT_FOOT, foot);
		}
		if (assembled && claw) {
			compound.putBoolean("LanceTip",lance); compound.putBoolean(NBT_CLAW, true);   // LIMB-10 (add-only; the client's packet too: it draws the claw)
		}
		if (assembled && (gait != LimbGait.OFF || feet)) {
			CompoundTag g = new CompoundTag();
			g.putInt("M", gait);
			g.putBoolean("F", feet);
			g.putBoolean("R", relaxing);
			g.putLong("S0", gaitStart);
			g.putLong("S1", gaitStop);
			g.putDouble("C", gaitCycle);
			g.putDouble("P", gaitPhase);
			g.putInt("D", gaitDir);
			if (gaitMountTurn != 0.0) g.putDouble("MountTurn", gaitMountTurn);
			g.putDouble("W", gaitStride);
			g.putDouble("L", gaitLift);
			g.putDouble("H", gaitHeight);
			g.putDouble("U", gaitDuty);
			// R2 (add-only keys)
			g.putDouble("A", gaitRamp);
			g.putDouble("V", gaitSpeed);
			g.putDouble("XA", gaitAlong);
			g.putDouble("XS", gaitSide);
			g.putDouble("RA", gaitReachAlong);
			g.putDouble("RS", gaitReachSide);
			g.putDouble("SM", gaitStrideMax);
			// R3 (add-only keys)
			g.putDouble("O", gaitOut);
			g.putDouble("UW", gaitUpright);
			g.putDouble("US", gaitUprightStand);
			// R3f (add-only keys): a turn on the spot
			g.putDouble("NM", gaitSpinMax);
			g.putDouble("NO", gaitSpinOut);
			g.putDouble("NA", gaitSpinAlong);
			g.putDouble("NS", gaitSpinSide);
			if (thrAt >= 0L) {   // LIMB-5 (add-only): a driver's throttle
				g.putLong("TA", thrAt);
				g.putDouble("TF", thrFrom);
				g.putDouble("TT", thrTo);
				g.putDouble("TR", thrRate);
			}
			if (holdStart >= 0L) {   // R3i (add-only): standing over the feet a lost leg left
				g.putLong("HT", holdStart);
				g.putDouble("HA", gaitHoldAlong);
				g.putDouble("HS", gaitHoldSide);
			}
			if (lieStart >= 0L) {   // R3g (add-only): lying down
				g.putLong("YS", lieStart);
				g.putDouble("YF", lieFrom);
				g.putDouble("YO", lieTo);
				g.putDouble("YN", lieTicks);
			}
			// R3c (add-only keys): the pitch move, the jump
			g.putInt("PK", poseKind);
			g.putLong("PT", poseStart);
			g.putDouble("PF", poseFrom);
			g.putDouble("PA", poseAmp);
			g.putBoolean("JA", jumping);
			g.putLong("JT", jumpStart);
			g.putDouble("JB", jumpBase);
			if (jumpPlan != null) {
				for (int i = 0; i < jumpPlan.length; i++) {
					g.putDouble("JP" + i, jumpPlan[i]);
				}
			}
			g.putDouble("T", heading.rate);
			g.putLong("T0", heading.from);
			g.putDouble("Q", heading.ref);
			compound.put(NBT_GAIT, g);
			if (clientPacket) {
				double[] c = ctlNow();
				CompoundTag k = new CompoundTag();
				String[] keys = {"W", "H", "F", "L", "P", "S", "S0", "N", "PL", "PI"};   // R3c: PL, PI (add-only)
				for (int i = 0; i < keys.length; i++) {
					k.putDouble(keys[i], c[i]);
				}
				compound.put(NBT_CTL, k);
				if (level != null && !level.isClientSide()) {
					ctlSent = c;
				}
			}
		}
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		super.read(compound, clientPacket);
        if(!clientPacket){
            byte[] saved=compound.getByteArray("LimbGaitDesign1");
            gaitDesign=saved.length<=com.yourname.radaraddon.limb.core.GaitProfile.MAX_BYTES?saved:new byte[0];
            operator=null;
        }
		List<UUID> before = new ArrayList<>(parts);
		boolean copied=!clientPacket && compound.contains(ORIGIN,Tag.TAG_LONG) && compound.getLong(ORIGIN)!=worldPosition.asLong();
		if (!clientPacket) {
			recovery.clear();
			missingTicks.clear();
			copiedIds.clear();
			snapNext.clear();
			bound.clear();
		}
		parts.clear();
		ListTag rows = compound.contains(NBT_PARTS, Tag.TAG_LIST) ? compound.getList(NBT_PARTS, Tag.TAG_COMPOUND) : new ListTag();
		List<int[]> hs = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			CompoundTag t = rows.getCompound(i);
			int size = t.contains("N", Tag.TAG_INT) ? t.getInt("N") : 1;
			if (t.hasUUID("Id") && t.getInt("K") > 0 && LimbHingeShape.isSize(size)) {
				UUID old=t.getUUID("Id");
				UUID id=copied ? UUID.randomUUID():old;
				parts.add(id);
				if (copied) copiedIds.put(old,id);
				if (!clientPacket && t.contains(SEGMENT,Tag.TAG_COMPOUND)) recovery.put(id,t.getCompound(SEGMENT).copy());
				hs.add(new int[] {t.getInt("K"), t.getInt("A"), t.getInt("B"), size, t.getInt("W")});
			}
		}
        if (!clientPacket && stalkerHull>0 && level instanceof ServerLevel sl && !before.equals(parts)) {
            for (UUID id : before) if (!parts.contains(id)) retirePart(sl,id);
            stalkerHull=0;
        }
		float incoming = LimbKinematics.validMount(compound.getFloat("mountYawDeg"));
        if (mountYawDeg != incoming) {
            footPrev = null;
            groundRef = Double.NaN;
            leg = null;
            if (clientPacket) snapNext.addAll(parts);
        }
        mountYawDeg = incoming;
        hinges = LimbKinematics.mounted(hs.toArray(new int[0][]), mountYawDeg);
		assembled = compound.getBoolean(NBT_ASSEMBLED) && !parts.isEmpty();
		if (!clientPacket) {
			glue.clear();
			ListTag gl = compound.contains(NBT_GLUE, Tag.TAG_LIST) ? compound.getList(NBT_GLUE, Tag.TAG_LIST) : new ListTag();
			for (int i = 0; i < gl.size(); i++) {
				ListTag t = gl.getList(i);
				if (t.size() == 7) {
					double[] g = new double[7];
					for (int c = 0; c < 7; c++) {
						g[c] = t.getDouble(c);
					}
					glue.add(g);
				}
			}
		}
		out = new boolean[parts.size()];
		for (int j : compound.contains(NBT_OUT, Tag.TAG_INT_ARRAY) ? compound.getIntArray(NBT_OUT) : new int[0]) {
			if (j >= 0 && j < out.length) {
				out[j] = true;
			}
		}
		damage.read(compound.contains(LimbDamage.NBT, Tag.TAG_COMPOUND) ? compound.getCompound(LimbDamage.NBT) : new CompoundTag());
		bound.keySet().removeIf(id -> !parts.contains(id));
		if (!clientPacket && compound.contains(NBT_REDSTONE, Tag.TAG_INT_ARRAY)) {
			int[] r = compound.getIntArray(NBT_REDSTONE);
			System.arraycopy(r, 0, redstone, 0, Math.min(4, r.length));
		}
		int[] ft = compound.contains(NBT_FOOT, Tag.TAG_INT_ARRAY) ? compound.getIntArray(NBT_FOOT) : null;
		foot = assembled && ft != null && ft.length == 3 ? ft : null;
		lance=assembled && compound.getBoolean("LanceTip"); claw = assembled && compound.getBoolean(NBT_CLAW);   // LIMB-10
		leg = null;
		CompoundTag g = compound.contains(NBT_GAIT, Tag.TAG_COMPOUND) ? compound.getCompound(NBT_GAIT) : null;
		int gaitWas = gait;
		long thrWas = thrAt;
		gait = g == null ? LimbGait.OFF : Math.max(LimbGait.OFF, Math.min(LimbGait.CRAWL, g.getInt("M")));
		if (clientPacket && level != null && (gaitWas == LimbGait.TROT || gaitWas == LimbGait.CRAWL) && thrWas >= 0L && gait == LimbGait.STAND) {
			walkEnded = level.getGameTime();   // LIMB-5 R1: as the server's #gaitTargets - a driver's walk ended
		}
		feet = g != null && g.getBoolean("F");
		relaxing = g != null && g.getBoolean("R");
		gaitStart = g == null ? 0L : g.getLong("S0");
		gaitStop = g == null ? -1L : g.getLong("S1");
		gaitCycle = g != null && g.contains("C", Tag.TAG_DOUBLE) ? g.getDouble("C") : Double.POSITIVE_INFINITY;
		gaitPhase = g == null ? 0.0 : g.getDouble("P");
		gaitDir = g != null && g.getInt("D") < 0 ? -1 : 1;
		gaitMountTurn = Math.IEEEremainder(finite(g, "MountTurn"), 180.0);
		gaitStride = g == null ? 0.0 : g.getDouble("W");
		gaitLift = g == null ? 0.0 : g.getDouble("L");
		gaitHeight = g == null ? 0.0 : g.getDouble("H");
		double u = g != null && g.contains("U", Tag.TAG_DOUBLE) ? g.getDouble("U") : Double.NaN;
		gaitDuty = u > 0.0 && u < 1.0 ? u : LimbGait.duty(gait);
		// R2 keys (absent: an R1 walk - its ramp was one cycle, no turn)
		gaitRamp = g != null && g.contains("A", Tag.TAG_DOUBLE) ? g.getDouble("A") : gaitCycle;
		gaitSpeed = g == null ? 0.0 : g.getDouble("V");
		gaitAlong = g == null ? 0.0 : g.getDouble("XA");
		gaitSide = g == null ? 0.0 : g.getDouble("XS");
		gaitReachAlong = g == null ? 0.0 : g.getDouble("RA");
		gaitReachSide = g == null ? 0.0 : g.getDouble("RS");
		gaitStrideMax = g != null && g.contains("SM", Tag.TAG_DOUBLE) ? g.getDouble("SM") : gaitStride;
		// R3 keys (absent: an R2 walk - the foot under the hip, knee and ankle bent alike)
		gaitOut = finite(g, "O");
		gaitUpright = finite(g, "UW");
		gaitUprightStand = finite(g, "US");
		// R3f keys (absent: a walk, not a turn on the spot)
		gaitSpinMax = Math.max(0.0, finite(g, "NM"));
		gaitSpinOut = finite(g, "NO");
		gaitSpinAlong = finite(g, "NA");
		gaitSpinSide = finite(g, "NS");
		thrAt = g != null && g.contains("TA", Tag.TAG_LONG) ? g.getLong("TA") : -1L;   // LIMB-5 (absent: no driver's throttle, full)
		thrFrom = thrAt >= 0L ? LimbDriveMath.clamp(g.getDouble("TF")) : 1.0;
		thrTo = thrAt >= 0L ? LimbDriveMath.clamp(g.getDouble("TT")) : 1.0;
		thrRate = thrAt >= 0L ? finite(g, "TR") : 0.0;
		holdStart = g != null && g.contains("HT", Tag.TAG_LONG) ? g.getLong("HT") : -1L;   // R3i (absent: not holding)
		gaitHoldAlong = holdStart >= 0L ? finite(g, "HA") : 0.0;
		gaitHoldSide = holdStart >= 0L ? finite(g, "HS") : 0.0;
		lieStart = g != null && g.contains("YS", Tag.TAG_LONG) ? g.getLong("YS") : -1L;   // R3g (absent: not lying down)
		lieFrom = g == null ? Double.NaN : g.getDouble("YF");
		lieTo = g == null ? Double.NaN : g.getDouble("YO");
		lieTicks = Math.max(1.0, finite(g, "YN"));
		if (!Double.isFinite(lieFrom) || !Double.isFinite(lieTo)) {
			lieStart = -1L;
		}
		// R3c keys (absent: level, no jump)
		int pk = g == null ? LimbPose.NONE : g.getInt("PK");
		poseKind = pk >= LimbPose.NONE && pk <= LimbPose.ROCK_UP ? pk : LimbPose.NONE;
		poseStart = g == null ? 0L : g.getLong("PT");
		poseFrom = finite(g, "PF");
		poseAmp = finite(g, "PA");
		double[] jpRead = new double[8];
		for (int i = 0; i < jpRead.length; i++) {
			jpRead[i] = g != null && g.contains("JP" + i, Tag.TAG_DOUBLE) ? g.getDouble("JP" + i) : Double.NaN;
		}
		jumpPlan = LimbPose.jumpPlanOf(jpRead);
		jumping = g != null && g.getBoolean("JA") && jumpPlan != null && gait == LimbGait.STAND;
		jumpStart = jumping && g.contains("JT", Tag.TAG_LONG) ? g.getLong("JT") : -1L;
		jumpBase = finite(g, "JB");
		if (!jumping || jumpStart < 0L || !(jumpBase > 0.0)) {
			endJump();
		}
		double rate = g == null ? 0.0 : g.getDouble("T");
		heading.rate = Double.isFinite(rate) ? rate : 0.0;
		heading.from = g == null ? 0L : g.getLong("T0");
		heading.ref = g != null && g.contains("Q", Tag.TAG_DOUBLE) ? g.getDouble("Q") : Double.NaN;
		CompoundTag k = clientPacket && compound.contains(NBT_CTL, Tag.TAG_COMPOUND) ? compound.getCompound(NBT_CTL) : null;
		if (k != null) {
			ctl.omega = num(k, "W");
			ctl.height = num(k, "H");
			ctl.heightFrom = num(k, "F");
			ctl.lift = num(k, "L");
			double pw = num(k, "P");
			ctl.liftPower = pw > 0.0 ? pw : LimbGait.LIFT_POWER;
			ctl.shift = Double.isFinite(num(k, "S")) ? num(k, "S") : 0.0;
			ctl.shiftFrom = Double.isFinite(num(k, "S0")) ? num(k, "S0") : 0.0;
			ctl.lean = Double.isFinite(num(k, "N")) ? num(k, "N") : 0.0;
			ctl.pitchLean = Double.isFinite(num(k, "PL")) ? num(k, "PL") : 0.0;
			ctl.pitch = Double.isFinite(num(k, "PI")) ? num(k, "PI") : 0.0;
			if (!Double.isFinite(ctl.omega)) {
				ctl.omega = 0.0;
			}
		} else if (!clientPacket || g == null) {
			ctl.reset();
		}
		if (!assembled) {
			servo = null;
			follow = null;
			return;
		}
		CraneRigServo got = LimbJoints.fresh(hinges);
		ListTag l = compound.contains(NBT_JOINTS, Tag.TAG_LIST) ? compound.getList(NBT_JOINTS, Tag.TAG_COMPOUND) : new ListTag();
		for (int i = 0; i < got.size() && i < l.size(); i++) {
			CompoundTag t = l.getCompound(i);
			got.load(i, num(t, "V"), num(t, "T"), num(t, "S"), Double.NaN, Double.NaN);
		}
		LimbJoints.limit(got, hinges);
		long serverTime = compound.contains(NBT_TIME, Tag.TAG_LONG) ? compound.getLong(NBT_TIME) : CraneRigFollow.NO_TIME;
		CraneRigServo mine = servo;
		boolean first = mine == null || mine.size() != got.size() || !before.equals(parts);
		if (clientPacket && !first) {
			// client (as the crane, RIG-S2): targets / speeds / limits from the server, values only past the threshold;
			// the packet as sent becomes the prediction the shown joints follow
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

    byte[] gaitDesign=new byte[0];
    UUID operator;
    boolean controlledBy(net.minecraft.server.level.ServerPlayer p) {
        if(operator==null)return true;
        var user=p.serverLevel().getServer().getPlayerList().getPlayer(operator);
        var seat=user==null || !user.isAlive() || user.serverLevel()!=p.serverLevel()?null:LimbSeat.authorized(user);
        if(seat==null || com.yourname.radaraddon.vs2.VsPhysics.shipAt(p.serverLevel(),seat)
                !=com.yourname.radaraddon.vs2.VsPhysics.shipAt(p.serverLevel(),getBlockPos())) {
            operator=null;
            return true;
        }
        return operator.equals(p.getUUID());
    }
}
