package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-10 (user 11-18 「装上了机械爪 此时自动识别成非移动模块也就是机械触手」): one tentacle's controller (server, on its base
 * block entity, made when it is assembled; not saved - a restarted server finds it standing by again). Every server tick it
 * puts a target to the joints (LimbBaseBlockEntity#coreDrive, at the order's speed) and sends the angles, the claw and what
 * it holds to the clients (LimbJointsPacket):
 * <ul>
 *   <li>Standing by ({@link #REST}; user 11-18 「记得做待机的动画或者说动作」): a scorpion's-tail pose - the first third of the
 *       joints rising, the last third curling over - with a slow wave running out along it (pitch and yaw, larger toward the
 *       tip, each tentacle at its own phase) and the claw breathing a little open.</li>
 *   <li>{@link #AIM}: the claw's grip point at a world point ({@link LimbTentacleIK}, from the last solution; the target into
 *       the limb's own frame each tick - a ship's: its shipyard, its pose now).</li>
 *   <li>Tasks on a living thing (LimbTentacleOps, from the driver's wheel): grab it (the open claw follows it, closes within
 *       reach), carry it (it hangs in the claw: put at the grip point every tick), slam it (raise, strike down, hurt it and
 *       let go), fling it (swing low, whip up, let go with the swing's speed), put it where the crosshair was, let go.</li>
 * </ul>
 * Top-level class.
 */
public final class LimbTentacle {
	/** The claw opens / closes this much a tick (0..1: about 0.4 s). */
	public static final float CLAW_STEP = 0.125F;
	/** Joint speeds (deg/s): moving to a point; a strike (slam, fling). */
	public static final double SPEED = 150.0, SPEED_FAST = 540.0;
	/** Orders. */
	public static final int REST = 0, AIM = 1;
	/** Tasks (on top of an order: what the tentacle is doing with a target). */
	public static final int TASK_NONE = 0, TASK_GRAB = 1, TASK_HOLD = 2, TASK_SLAM = 3, TASK_FLING = 4, TASK_PLACE = 5, TASK_BRACE = 6, TASK_HANG = 7;
	/**
	 * LIMB-10 C: once the claw is on the ground a brace presses it this far past where it touched, fixed in the ship's own
	 * frame (blocks: the hull rises about this much there, then rests on it - LimbTentacleAnchor); a hang's rope slack.
	 * (Real client 11-18: aimed at a world point past the ground the joints re-solved after the rising hull every tick and
	 * pushed at the force cap until the walker rolled over.)
	 */
	public static final double BRACE_PRESS = 2.0, HANG_SLACK = 0.15;
	/** A brace's contact: the claw this near the ground's point (blocks). */
	public static final double BRACE_TOUCH = 0.5;
	/** LIMB-10 D: ships - grab, carry, slam, sting. */
	public static final int TASK_SHIPGRAB = 8, TASK_SHIPHOLD = 9, TASK_SHIPSLAM = 10, TASK_STING = 11;
	/**
	 * LIMB-12: crawling (LimbCrawl) - the claw open onto a hold its hull's plan gave it, shut there (within GRIP_SHUT), then
	 * its base pulled toward where the hull's target pose puts it (LimbTentacleAnchor GRIP) while the joints keep the claw
	 * on the hold; slipped further than GRIP_SLIP: open again, reaching.
	 */
	public static final int TASK_GRIP = 12;
	public static final double GRIP_SHUT = 0.7, GRIP_SLIP = 2.0;
	/** LIMB-12: the claw aims this far off its hold's face (blocks): on it, not in it. */
	public static final double GRIP_OFF = 0.25;
	/** A sting's / a slam's damage to each block it hits (WeaponDestructionService dose); blocks a slam damages at most. */
	public static final double STING_DOSE = 60.0, SLAM_DOSE = 40.0;
	public static final int SLAM_CELLS = 6;
	/** A sting pulls back this far (blocks) and thrusts this far past the point; looks this far round the tip for who is inside. */
	public static final double STING_BACK = 2.5, STING_IN = 0.6, PULL_OUT = 3.0;
	/** Standing by: the rise and the curl over (degrees over the whole tentacle), the wave (degrees at the tip, Hz, radians a joint). */
	/** LIMB-IK2 P1-B: stand-by base yaw spread between tentacles (degrees, ±), rounds a tick of the stand-by solve. */
	public static final double STANDBY_SPREAD = 8.0;
	public static final int STANDBY_ROUNDS = 4;
	public static final double STANDBY_RISE = 75.0, STANDBY_CURL = -85.0, WAVE_PITCH = 4.0, WAVE_YAW = 7.0, WAVE_HZ = 0.17, WAVE_STEP = 0.35;
	/** Living targets. A claw directly above the head also has a narrow vertical catch envelope. */
	public static final double GRAB_REACH = S50Claw.REACH;
	public static final int GRAB_TICKS = 200;
	/**
	 * A grab slows from {@link #SPEED} to this share of it within {@link #GRAB_SLOW} blocks of the target: the moving
	 * segments are Create contraptions and shove what they touch (real client 11-19: at full speed the claw swatted the
	 * villager 20 blocks aside and 40 up before closing on it in the air).
	 */
	public static final double GRAB_SLOW = 5.0, GRAB_SLOW_MIN = 0.55;
	/**
	 * Slam: the raise above the grip (blocks), its damage (half hearts) and the most the strike's speed adds (half a point a
	 * block/s); fling: the let-go speed (blocks/tick). LIMB-14c (user 11-19 「攻击实体时向下砸只能砸一次 而且伤害太低了 我估计会
	 * 砸一次会有50伤害」): 40 + up to 10 a strike (12 + 8 before), and it slams again and again while it holds the thing - until
	 * it is dead, let go (an order), or another order comes.
	 */
	public static final double SLAM_RAISE = 5.0, SLAM_DAMAGE = 40.0, SLAM_SPEED_MAX = 10.0, FLING_UP = 1.8, FLING_OUT = 0.7;
	/** LIMB-14c: a slam's raise lasts this many ticks at least. */
	public static final int SLAM_UP_TICKS = 8;
	/**
	 * A slam's strike lands when the held thing's feet are this near the ground under it (blocks), or the claw is on the
	 * strike point; it gives up after STRIKE_TICKS without landing - nothing hurt, still held (real client 11-19: the hit
	 * came on a 14-tick time-out 15 blocks up, the mob was dropped and the fall killed it, whatever the attack setting).
	 */
	public static final double STRIKE_LAND = 0.35;
	public static final int STRIKE_TICKS = 40;
	/** A held thing is lifted at most this far (blocks) out of the ground the claw goes through; deeper, it stays put. */
	public static final double FREE_LIFT = 3.0;

	private int mode = REST;
    private float mountYawDeg;

    void mountChanged() {
        motion = null;
        retry.reset();
        ik2.reset();
        stuck.reset();
        way.clear();
        back = detour = sighted = false;
        blocked = tries = 0;
        overY = Double.NEGATIVE_INFINITY;
        grip = gripPrev = null;
        values = null;
        guided = null;
    }
	@Nullable
	private Vec3 target, approach;
    private final LimbToolPose toolPose=new LimbToolPose();
    private int toolStall;
    private long nextRoute;
    private double[] localGoal,toolRest;
    void followTip(int f,int[][] hinges,double[] current,double[] out,double speed){
        if(localGoal!=null && !toolPose.blocked())
            LimbToolPose.follow(f,hinges,toolRest,localGoal,current,out,speed);
    }
	/** A target fixed in the ship's own frame (shipyard; null: {@link #target}, a world point). */
	@Nullable
	private Vec3 bracePress;
    private int braceMiss;
    private double braceLoad;
	private double speed = SPEED;
	private float clawWant, claw;
	@Nullable
	private double[] values;
	/** LIMB-IK2 P0-A: this tentacle's ik2 solve (its guide while a candidate is taken over; not saved). */
	private final LimbTentacleIK2 ik2 = new LimbTentacleIK2();
	/** LIMB-IK2 P1-A: blocked / out-of-reach watch of the ik2 aim. */
	private final LimbTentacleStuck stuck = new LimbTentacleStuck();
	private double residual = Double.NaN;
	@Nullable
	private Vec3 grip, gripPrev, baseVelocity;
	private Vec3 lag=Vec3.ZERO, lagRate=Vec3.ZERO;
	// the task
	private int task = TASK_NONE, stage, stageTicks;
	private final LimbInstinct instinct = new LimbInstinct();
	private Vec3 windupTarget;
	@Nullable
	private UUID heldId, driverId;
	private UUID handUser;
    private boolean waitingForRoom;
    void transferControl(UUID next) {
        if(handUser!=null) endGuide();
        if(next!=null && (task==TASK_HOLD || task==TASK_SHIPHOLD || task==TASK_HANG))driverId=next;
    }

    private LimbJointMotion motion;
    private LimbArmShape shape;
    private final LimbCapsuleWorld field = new LimbCapsuleWorld();
    private final LimbTentacleSpace space = new LimbTentacleSpace();
    private final LimbProbeRetry retry = new LimbProbeRetry();

    float clawTarget() { return clawWant; }
    boolean obstructed() { return waitingForRoom || retry.active() || motion!=null && motion.blocked(); }

    private final ClawGuide handMotion=new ClawGuide();

	int handFlags(ServerPlayer viewer) {
		int f=lead!=null ? ClawGuide.ASSIST : supporting!=null ? ClawGuide.BRACE : 0;
		if (task==TASK_HANG && stage==1)
			return viewer!=null && viewer.getUUID().equals(driverId)?ClawGuide.BRACE:ClawGuide.OTHER;
		if(waitingForRoom) f|=ClawGuide.BLOCKED;
        if (handUser==null) return f;
		if (viewer==null || !guidedBy(viewer)) return f|ClawGuide.OTHER;
		if (task==TASK_SHIPHOLD && holdMode==HOLD_LIFTED) f|=ClawGuide.HEAVY;
		return f|ClawGuide.DIRECT|handMotion.flags;
	}

	double handError() {return handGoal==null || grip==null ? 0 : grip.distanceTo(handGoal);}
	boolean freeGuide() {return task==TASK_NONE && heldId==null;}
	boolean atLimit(Vec3 root) {return handGoal!=null && root.distanceTo(handGoal)>0.92*reach;}
	boolean movableBy(ServerPlayer player) {return player.getUUID().equals(driverId) && lead==null && supporting==null;}
	private Vec3 handGoal;
	private long handUntil;

	boolean guidedBy(ServerPlayer p) { return p.getUUID().equals(handUser); }

	boolean canGuide(ServerPlayer p, boolean carrying) {
		if (handUser!=null || lead!=null || supporting!=null || passage!=null) return false;
		if (!carrying) return freeGuide() && (mode==REST || StalkerUnit.watching(this));
		return p.getUUID().equals(driverId) && (task==TASK_HOLD || task==TASK_SHIPHOLD && lift && point==null);
	}

	void guide(ServerPlayer p, @Nullable Vec3 dest) {
		if (dest==null) { endGuide(); return; }
		if (handUser==null) { StalkerUnit.takeOver(this); guided=null; stuck.reset(); handMotion.reset(); blocked=0; detour=false; }
		handUser=p.getUUID();
		handUntil=p.serverLevel().getGameTime()+LimbTentacleWheel.GUIDE_TIMEOUT;
		handGoal=dest;
	}

	private void endGuide() {
		handGoal=null;
		handUser=null;
		if (task==TASK_NONE) rest();
	}

	private Vec3 handPoint(Vec3 base) {
		Vec3 delta=handGoal.subtract(base);
		double cap=Math.max(0.25,reach*0.92);
		return delta.lengthSqr()>cap*cap ? base.add(delta.normalize().scale(cap)) : handGoal;
	}
	@Nullable
	private Vec3 point, top;
	private double reach = Double.NaN;
	// LIMB-10 C: a brace / hang - the surface's outward normal, the block held, what goes to the physics this tick
	@Nullable
	private Vec3 normal;
	@Nullable
	private BlockPos holdBlock;
	private int anchorKind;
	/** Requested world position of the hull while anchored. */
	private Vec3 suspendedGoal;
	private int suspendedKeys, lostContact;
	private long inputUntil;
	private int inputSeq;
	private boolean inputSeen,autoRise;
	boolean suspensionInput(ServerPlayer p,int keys,int seq,long now) {
		if (task!=TASK_HANG || !p.getUUID().equals(driverId)) return false;
		if (!inputSeen || now>=inputUntil || seq-inputSeq>0) {
			suspendedKeys=keys;
			inputSeq=seq;
			inputSeen=true;
			inputUntil=now+12;
		}
		return true;
	}

	private LimbTentacleAnchor suspension;
	private void suspend(ServerLevel level,Object ship,BlockPos pos) {
		ServerPlayer pilot=driverId==null?null:level.getServer().getPlayerList().getPlayer(driverId);
		BlockPos seat=pilot==null?null:LimbSeat.authorized(pilot);
		Vec3 local=VsPhysics.centerOfMassInShip(ship);
		Vec3 center=local==null?null:VsPhysics.pointToWorld(ship,local,false);
		Vec3 mount=ship==null?null:VsPhysics.pointToWorld(ship,Vec3.atCenterOf(pos),false);
		lostContact=grip==null || grip.distanceTo(point)>2.2 ? lostContact+1 : 0;
		if (center==null || mount==null || grip==null || !Double.isFinite(reach) || mount.distanceTo(point)>reach+1.5 || lostContact>10) {
			say(level,"hang_lost");rest();return;
		}
		if (suspendedGoal==null) {
			VsPhysics.wake(ship);
			suspendedGoal=center;
		}
		boolean live=seat!=null && pilot.isAlive() && !pilot.isSpectator() && pilot.serverLevel()==level
				&& VsPhysics.shipId(VsPhysics.shipAt(level,seat))==VsPhysics.shipId(ship);
		int k=live && level.getGameTime()<inputUntil ? suspendedKeys : 0;
		if ((k&63)!=0) autoRise=false;
		if (autoRise && stageTicks<=Math.min(16,reach*1.7)) k=16;
		Vec3 f=Vec3.directionFromRotation(0,live?pilot.getYRot():0);
		suspendedGoal=ClawSuspension.goal(k,f,suspendedGoal,center,mount,point,reach);
		// Equivalent resultant of the arm and its base torque. Keep roll neutral.
		double bias=ClawSuspension.bias();
		suspension=LimbTentacleAnchor.gripAnchor(local.x,local.y,local.z,
				suspendedGoal.x,suspendedGoal.y+bias,suspendedGoal.z,1,System.nanoTime());
	}
	private boolean anchored;
	@Nullable
	private double[] gripLocal;
	// LIMB-10 D: the target ship (its id), the claw's point on it (its shipyard), the sting's way in (world), the formation flag
	private long shipId = -1L;
	private LimbTentacle lead;
	private Vec3 spacing;
	private LimbTentacle supporting;

	void assist(LimbTentacle main, Vec3 delta) {
		lead = main;
		spacing = delta;
	}

	void support(LimbTentacle main) {
		supporting = main;
	}

	private long lastActive;
	private boolean lifting(ServerLevel level) {
		if (level.getGameTime()-lastActive>2) return false;
		return task == TASK_SHIPGRAB || task == TASK_SHIPHOLD;
	}
	/** LIMB-11: the ship's station settings this tick (no station: LimbStationSettings#DEFAULT). */
	private LimbStationSettings set = LimbStationSettings.DEFAULT;
	@Nullable
	private Vec3 shipLocal, stingDir;
	private boolean lift, swarm, autoSlam;
    private UUID huntTarget;
    private boolean friendlyHunter;
    private S50Claw dive;
    private boolean watchArc;
    private long recoverUntil;

    boolean diving() {return task==TASK_GRAB && dive!=null && dive.diving();}
    boolean recoveringArc() {return lastActive<recoverUntil;}

    void watchArc(Vec3 at) {
        aim(at,null,85);
        watchArc=true;
    }

    private void endArc() {
        if (dive!=null || watchArc) recoverUntil=lastActive+S50Claw.RECOVER;
        dive=null;
        watchArc=false;
    }

    S50ArmorCombat predator;

    boolean extract(ServerLevel level,Object ship,LivingEntity rider,boolean friendly) {
        if (predator==null || grip==null || !StalkerPerception.mayExtract(level,ship,friendly,rider,shipId)) return false;
        Vec3 clear=free(level,rider,grip.add(0,-rider.getBbHeight()*.5,0));
        if (clear==null || ClawPassage.sweep(level,LimbSpace.near(level,grip,5,null),
                rider.getBoundingBox().getCenter(),clear.add(0,rider.getBbHeight()*.5,0),.24,.24)!=null) return false;
        rider.stopRiding();
        if (!StalkerPerception.mayHold(level,ship,friendly,rider)) return false;
        start(TASK_HOLD,null);
        shipId=-1;
        grabId=null;
        autoSlam=false;
        heldId=huntTarget=rider.getUUID();
        friendlyHunter=friendly;
        claw(false);
        if (rider instanceof ServerPlayer p) p.connection.teleport(clear.x,clear.y,clear.z,p.getYRot(),p.getXRot());
        else rider.teleportTo(clear.x,clear.y,clear.z);
        rider.fallDistance=0;
        return true;
    }

    void hunt(LivingEntity e, boolean friendly) {
        grab(e,null);
        driverId=null;
        huntTarget=e.getUUID();
        friendlyHunter=friendly;
    }
	/** LIMB-12: where the hull's target pose puts this arm's base (world; null: not yet gripping) and how many grips share it. */
	@Nullable
	private Vec3 crawlBase, crawlWaypoint;
	private boolean crawlOpen;
	private int crawlShare = 1;
	private int slams, stings;
	/** LIMB-14c: mob slams landed since the server started (tests / traces). */
	private int mobSlams;
	/**
	 * LIMB-14c: how the ship held is lifted - {@link #HOLD_ALONE} the held ship alone pulled (this hull held on the world by
	 * another tentacle, or a mass unknown), {@link #HOLD_ROPE} a rope pulling both (the held ship the lighter, or slammed /
	 * pinned), {@link #HOLD_LIFTED} the held ship heavier: this hull is the one lifted, its base raised over the hold.
	 */
	public static final int HOLD_ALONE = 0, HOLD_ROPE = 1, HOLD_LIFTED = 2;
	private int holdMode = HOLD_ALONE;
	/** LIMB-14c: a lifted hull's base goal in the held ship's own frame (its shipyard), set when the lift starts. */
	@Nullable
	private Vec3 liftLocal;
	/** LIMB-14c: a hull lifted by the heavier ship it holds goes up this far over where its base was (blocks). */
	public static final double LIFT_UP = 2.5;

	/** Aim the grip point at world point {@code at}; with {@code dir} (world, any length; null: any) the claw pointing that way. */
	public void aim(Vec3 at, @Nullable Vec3 dir, double degPerSec) {
        watchArc=false;
		mode = AIM;
		target = at;
		approach = dir == null || dir.lengthSqr() < 1.0e-9 ? null : dir.normalize();
		speed = degPerSec;
	}

	/** LIMB-12: crawl - reach for hold {@code at} (world; {@code n} its face's outward normal), the claw open. */
	public void crawlReach(Vec3 at, Vec3 n) {
		if (task != TASK_GRIP || point == null || point.distanceToSqr(at) > 1.0e-6 || !n.equals(normal)) {
			start(TASK_GRIP, null);
			point = at;
			normal = n;
			crawlBase = null;
		}
		crawlWaypoint = null;
	}

	/** Keep the final hold fixed while the planner opens the claw and guides it over a step. */
	void crawlArc(Vec3 at, boolean open) {
		crawlWaypoint = at;
		crawlOpen = open;
		crawlBase = null;
		stage = 0;
	}

	/** LIMB-12: crawl - keep hold {@code at} and pull the base toward {@code base} (world), one of {@code share} grips. */
	public void crawlGrip(Vec3 at, Vec3 n, Vec3 base, int share) {
		crawlReach(at, n);
		crawlBase = base;
		crawlShare = Math.max(1, share);
	}

	/** LIMB-12: the claw is shut on its crawl hold. */
	public boolean crawlShut() {
		return task == TASK_GRIP && stage == 1 && claw <= .001F && grip != null
				&& grip.distanceTo(point.add(normal.scale(GRIP_OFF))) <= (crawlBase == null ? GRIP_SHUT : GRIP_SLIP);
	}

	/** LIMB-12: crawl - let go (stand by), if crawling. */
	public void crawlLetGo() {
		if (task == TASK_GRIP) {
			task = TASK_NONE;
			crawlBase = null;
			rest();
		}
	}

	/** Back to standing by (a held thing stays held: carried). */
	public void rest() {
		instinct.cancel();
		standBy();
	}

	private void standBy() {
        predator=null;
        endArc();
		handGoal=null;
		handUser=null;
		lead = supporting = null;
		spacing = null;
		ik2.reset();
		stuck.reset();
		mode = REST;
        retry.reset();
		target = null;
		approach = null;
		speed = SPEED;
		if (task != TASK_HOLD) {
			task = heldId != null ? TASK_HOLD : TASK_NONE;
		}
	}

	/** Open ({@code true}) or close the claw. */
	public void claw(boolean open) {
		clawWant = open ? 1.0F : 0.0F;
	}

	/** Grab living thing {@code e} for driver {@code driver} (LimbTentacleOps checked it may). */
	public void grab(LivingEntity e, @Nullable ServerPlayer driver) {
		start(TASK_GRAB, driver);
        huntTarget=null;
		autoSlam=false;
		heldId = null;
		point = null;
		claw(true);
		target = e.getBoundingBox().getCenter();
		this.grabId = e.getUUID();
		passage=new ClawPassage(false);
	}

	/** Slam what it holds down onto {@code ground} (world; null: straight below). */
	public void slam(@Nullable Vec3 ground, @Nullable ServerPlayer driver) {
		start(TASK_SLAM, driver);
		point = ground;
		top = null;
	}

	/** Fling what it holds up and away. */
	public void fling(@Nullable ServerPlayer driver) {
		start(TASK_FLING, driver);
		top = null;
	}

	/** Put what it holds on top of block {@code at} (world: the top face's middle). */
	public void place(Vec3 at, @Nullable ServerPlayer driver) {
		start(TASK_PLACE, driver);
		point = at;
	}

	/** LIMB-10 C: hold the hull up from the ground at {@code on} (its outward normal {@code n}): the claw pressed on it. */
	public void brace(Vec3 on, Vec3 n, @Nullable ServerPlayer driver) {
		start(TASK_BRACE, driver);
		point = on;
		normal = n.normalize();
		claw(false);
	}

	/** LIMB-10 C: hang the hull from block {@code block} (the claw shuts on its face at {@code on}, outward normal {@code n}). */
	public void hang(Vec3 on, Vec3 n, BlockPos block, @Nullable ServerPlayer driver) {
		start(TASK_HANG, driver);
		suspendedGoal=null;
		inputSeen=false;
		autoRise=true;
		lostContact=suspendedKeys=0;
		inputUntil=0;
		point = on;
		normal = n.normalize();
		holdBlock = block.immutable();
		claw(true);
	}

	/** LIMB-10 D: grab ship {@code ship} at its shipyard point {@code local}; {@code lifted}: carried up, else held where it is. */
	public void grabShip(Object ship, Vec3 local, boolean lifted, @Nullable ServerPlayer driver) {
		start(TASK_SHIPGRAB, driver);
		point = null;
		shipId = VsPhysics.shipId(ship);
		shipLocal = local;
		lift = lifted;
		claw(true);
	}

	/** LIMB-10 D: put the ship it holds down on top of block face {@code at} (world), then let go. */
	public void placeShip(Vec3 at, @Nullable ServerPlayer driver) {
		instinct.cancel();
		driverId = driver == null ? driverId : driver.getUUID();
		task = TASK_SHIPHOLD;
		point = at;
		stageTicks = 0;
	}

	/** LIMB-10 D: slam the ship it holds onto the ground, again and again (until let go). */
	public void slamShip(@Nullable ServerPlayer driver) {
		start(TASK_SHIPSLAM, driver);
		slams = 0;
	}

	/**
	 * LIMB-10 D: sting ship {@code ship} at its shipyard point {@code local}, along world direction {@code dir} (user 11-18
	 * 「蝎子一样的突刺攻击」): pull back, thrust, the blocks there damaged; deeper as they break; whoever the breach shows (a
	 * player or a living thing on that ship within PULL_OUT of the tip, in clear sight) is pulled out and held - in a
	 * formation ({@code inSwarm}) slammed at once.
	 */
	private long autoHull=-1;
	void autoSting(Object ship,Vec3 local,Vec3 dir,long own) {
		sting(ship,local,dir,false,null);
		autoHull=own;
		driverId=null;
	}

	public void sting(Object ship, Vec3 local, Vec3 dir, boolean inSwarm, @Nullable ServerPlayer driver) {
		start(TASK_STING, driver);
		shipId = VsPhysics.shipId(ship);
		shipLocal = local;
		stingDir = dir.normalize();
		swarm = inSwarm;
		stings = 0;
		claw(false);
	}

	/** LIMB-IK2: the order now is a strike's (fast(): any swing setting) - over 1.5 × SPEED; ballistic, no posture, no load. */
	boolean strike() {
		return speed > SPEED * 1.5;
	}

	/** Load-bearing tasks prioritize endpoint accuracy over standby posture. */
	boolean physical() {
		return task == TASK_SHIPGRAB || task == TASK_SHIPHOLD || task == TASK_SHIPSLAM || task == TASK_STING || task == TASK_GRIP
				|| task == TASK_BRACE || task == TASK_HANG;
	}

	/** A strike's joint speed (deg/s): SPEED_FAST times the station's swing. */
	private double fast() {
		return SPEED_FAST * set.swingK();
	}

	/** LIMB-11: the living thing it is reaching for (null: none). */
	@Nullable
	public UUID grabTarget() {
		return task == TASK_GRAB ? grabId : null;
	}

	/** LIMB-11 (the station's automatic grab): grab {@code e} and slam it once held. */
	public void grabAndStrike(LivingEntity e) {
		grab(e, null);
		driverId=null;
		autoSlam = true;
	}

	/** LIMB-10 D: the ship it holds or stings (-1: none). */
	public long targetShip() {
		return shipId;
	}

	/** LIMB-10 D: stings / slams done in this task (tests, logs). */
	public int strikes() {
		return task == TASK_STING ? stings : slams;
	}

	/** LIMB-10 C: holding the hull up / hanging it now (the physics has its hold). */
	public boolean anchored() {
		return anchored;
	}

	/** Let go of what it holds (it falls; a ship too). */
	public void release() {
        huntTarget=null;
		letGo(Vec3.ZERO);
		task = TASK_NONE;
		shipId = -1L;
		liftLocal = null;
		claw(true);
		rest();
	}

	public int mode() {
		return mode;
	}

	public int task() {
		return task;
	}

	/** Holding the hull up from the ground or hanging it (a brace / hang order may move it elsewhere). */
	public boolean anchoring() {
		return task == TASK_BRACE || task == TASK_HANG;
	}

	/** Busy with a target (grabbing, striking, putting down, holding a ship) - not free for a new one. */
	public boolean busy() {
		return handUser!=null || task != TASK_NONE && task != TASK_HOLD || heldId != null;
	}

	/** What it holds: LimbTentacleWheel HOLD_NONE / HOLD_MOB / HOLD_SHIP. */
	public int holding() {
		if (task == TASK_SHIPHOLD || task == TASK_SHIPSLAM) {
			return LimbTentacleWheel.HOLD_SHIP;
		}
		return heldId != null ? LimbTentacleWheel.HOLD_MOB : LimbTentacleWheel.HOLD_NONE;
	}

	@Nullable
	public UUID heldId() {
		return heldId;
	}

	/** How far the claw is open now (0 closed .. 1 open). */
	public float clawNow() {
		return claw;
	}

	/** The last aim's distance from the target (blocks; NaN: not aiming). */
	public double residual() {
		return residual;
	}

	/**
	 * LIMB-14: a task meant to strike, press or hold on blocks - slam, fling, sting, a ship slam, brace, hang, a crawl's grip:
	 * it goes where it is aimed (no way round over a block). LIMB-14c: its segments are held off blocks all the same
	 * (LimbTentacleClearance) - only the claw block touches.
	 */
	public boolean contact() {
		return task == TASK_SLAM || task == TASK_FLING || task == TASK_STING || task == TASK_SHIPSLAM || task == TASK_BRACE || task == TASK_HANG
				|| task == TASK_GRIP;
	}

	/** Tests / traces: the joint angles the task asks for now (degrees; null before the first tick). */
	@Nullable
	public double[] asked() {
		return values == null ? null : values.clone();
	}

	/** LIMB-14 (tests / traces): the way-round state - ticks held back lately, over the block. */
	public String wayRound() {
		return "stage " + stage + " blocked " + blocked + " detour " + detour + " back " + back + " tries " + tries + " kept " + way.size() + (extracting ? " pulling out" : "")
				+ (Double.isFinite(overY) ? String.format(java.util.Locale.ROOT, " over %.1f", overY) : "");
	}

	/** LIMB-14c (tests / traces): standing by, being pulled out of the blocks it is in. */
	public boolean extracting() {
		return extracting;
	}

	/** LIMB-14c (tests / traces): mob slams landed; how the held ship is lifted (HOLD_*). */
	public int mobSlams() {
		return mobSlams;
	}

	public int holdMode() {
		return holdMode;
	}

	/** The claw's grip point now (world; the joints as they are), null before the first tick. */
	@Nullable
	public Vec3 grip() {
		return grip;
	}

	/** The world point aimed at (null: none). */
	@Nullable
	public Vec3 target() {
		return target;
	}

	/** How far the grip point reaches from the first hinge (blocks, the joints straight). */
	public double reach() {
		return reach;
	}

	@Nullable
	private UUID grabId;
	private ClawPassage passage;
	private Vec3 guided, guidedVelocity=Vec3.ZERO;
	void extract() { passage=new ClawPassage(true); }
	void stagger(int wait) { stageTicks=-Math.min(24,wait); }

	// A continuous world-space pursuit target, damped by load. Start from actual claw position on task changes.
	private Vec3 pursue(Vec3 dest, double cap) {
		if (guided==null || guided.distanceTo(grip)>3) {guided=grip;guidedVelocity=Vec3.ZERO;}
		Vec3 offset=dest.subtract(guided);
		Vec3 wanted=offset.scale(0.46);
		if (wanted.length()>cap) wanted=wanted.normalize().scale(cap);
		Vec3 change=wanted.subtract(guidedVelocity);
		double accel=cap*0.32;
		guidedVelocity=guidedVelocity.add(change.length()>accel?change.normalize().scale(accel):change);
		guided=guided.add(guidedVelocity);
		if (guided.distanceTo(dest)<0.05) { guided=dest;guidedVelocity=Vec3.ZERO; }
		return guided;
	}


	private void start(int t, @Nullable ServerPlayer driver) {
        predator=null;
        dive=null;
        watchArc=false;
        recoverUntil=0;
        if (driver!=null) {
            StalkerUnit.takeOver(this);
            huntTarget=null;
        }
		instinct.cancel();
		handGoal=null;
		handUser=null;
		guided=null;
		passage=null;
		lead = supporting = null;
		spacing = null;
		task = t;
        retry.reset();
        stuck.reset();
		autoHull=-1;
		stage = 0;
		stageTicks = 0;
		blocked = 0;   // a new task: no way round carried over (real client V: a lift's detour raised the next slam 3 blocks)
		detour = false;
		way.clear();
		back = false;
		sighted = false;
		tries = 0;
		overY = Double.NEGATIVE_INFINITY;
		liftLocal = null;
		holdMode = HOLD_ALONE;
		driverId = driver == null ? driverId : driver.getUUID();
	}

	/** One server tick (LimbBaseBlockEntity#tick, before the joints follow): the task, solve, drive, tell the clients. */
	void tick(ServerLevel level, LimbBaseBlockEntity be, CraneRigServo s) {
		lastActive = level.getGameTime();
		be.discoverSlide();
		int[][] h = be.hinges();
		int[] cell = be.footCell();
		if (h.length == 0 || cell == null || s.size()!=2*h.length) {
			return;
		}
		lastLevel = level;
		BlockPos pos = be.getBlockPos();
		int f2 = be.facing().get2DDataValue();
        mountYawDeg = be.mountYawDeg();
		double[] gripRest = LimbTentacleIK.gripRest(f2, cell);
		Object ship = VsPhysics.shipAt(level, pos);
		if (be.slide.sections>0) {
			double[] f=LimbKinematics.forward(f2);
			double before=be.slide.extension();
			gripRest[0]+=f[0]*before; gripRest[2]+=f[2]*before;
			double length=reachOf(f2,h,gripRest)-before;
			reach=length+be.slide.sections;
			Vec3 root=toWorld(ship,pos,LimbKinematics.root(f2,h));
			Vec3 dest=be.lance()?be.emitter.goal():target;
			if (task==TASK_GRAB && grabId!=null && level.getEntity(grabId)!=null) dest=level.getEntity(grabId).getBoundingBox().getCenter();
			if (task==TASK_SHIPGRAB && shipLocal!=null && targetShipNow(level)!=null)
				dest=VsPhysics.pointToWorld(targetShipNow(level),shipLocal,false);
			if (be.lance()) {
                if (!be.emitter.paused()) be.adjustSlide(root==null || dest==null || toolStall>0 ? 0 :
                        Math.min(be.slide.sections, Math.max(0, (root.distanceTo(dest)-length)*.35)));
            } else if (motion!=null && motion.socket && (huntTarget!=null || predator!=null)) {
                // The first 16 blocks point aft and upward. Measuring from the base
                // alone never extends any of the 12 tubes for a target in front.
                be.adjustSlide(be.slide.sections);
            } else be.adjustSlide(root!=null && dest!=null && mode==AIM ? root.distanceTo(dest)/0.92-length : 0);
			h=be.hinges();
			gripRest[0]+=f[0]*(be.slide.extension()-before);
			gripRest[2]+=f[2]*(be.slide.extension()-before);
		} else reach = reachOf(f2,h,gripRest);
		long now = level.getGameTime();
		set = LimbStation.settings(VsPhysics.shipId(ship), now);   // LIMB-11: the ship's station (swing, attack, stand-by pose)
		claw += Math.max(-CLAW_STEP, Math.min(CLAW_STEP, clawWant - claw));
		gripPrev = grip;
		// Inertial response to actual base translation and yaw, including braking.
		Vec3 mount=toWorld(ship,pos,new double[]{0.5,0.5,0.5});
		if (ship!=null && mount!=null) {
			Vec3 v=vel(ship,mount);
			Vec3 impulse=baseVelocity==null ? Vec3.ZERO : baseVelocity.subtract(v);
			baseVelocity=v;
			if (impulse.length()>4) impulse=impulse.normalize().scale(4);
			lagRate=lagRate.scale(0.73).add(impulse.scale(0.12)).subtract(lag.scale(0.095));
			lag=lag.add(lagRate);
			if (lag.length()>1.35) lag=lag.normalize().scale(1.35);
		}
		double[] out;
        double sp;
        if (be.lance()) {
            double[] forward=LimbKinematics.forward(f2);
            double extra=com.yourname.radaraddon.cannon.lance.LanceLayout.MUZZLE_EXIT_FROM_CENTER-LimbTentacleIK.GRIP_AHEAD;
            gripRest[0]+=extra*forward[0];
            gripRest[2]+=extra*forward[2];
            double[] current=s.values();
            gripLocal=LimbTentacleIK.forward(f2,h,current,gripRest,null,null);
            grip=toWorld(ship,pos,gripLocal);
            Vec3 dest=be.emitter.goal();
            Vec3 local=dest==null ? null : ship==null ? dest : VsPhysics.pointToLocal(ship,dest,false);
            double[] gaze=local==null ? null : new double[]{local.x-pos.getX(),local.y-pos.getY(),local.z-pos.getZ()};
            boolean held=LimbTentacleClearance.heldLast(pos)>0;
            toolStall=held?Math.min(20,toolStall+1):0;
            var solid=LimbTentacleClearance.solidFor(level,ship,pos);
            boolean refresh=(now+pos.hashCode())%5==0;
            boolean reroute=toolStall>=3 && now>=nextRoute;
            if (reroute) nextRoute=now+8;
            values=toolPose.solve(f2,h,gripRest,current,gaze,solid,refresh,be.emitter.paused(),reroute);
            be.emitter.routeBlocked(toolPose.blocked());
            sp=dest==null ? SPEED : 280;
            out=values;
            localGoal=gaze;
            toolRest=gripRest;
            be.emitter.unreachable(toolPose.unreachable());
        } else {
            double[] measured=s.values();
            if (motion==null || motion.radius.length!=h.length) {
                motion=new LimbJointMotion(h.length);
                shape=new LimbArmShape(h.length);
            }
            motion.pose.geometry(f2,h,gripRest);
            var samples=shape.update(f2,h,be.boundParts(),motion.radius);
            boolean socket=shape.squarePair() && S50TailSocket.matches(f2,h);
            if (socket) {
                var owner=StalkerCore.bound(VsPhysics.shipId(ship));
                socket=owner!=null && owner.position().offset(5,2,0).equals(pos);
            }
            motion.socket=socket;
            field.begin(level,ship,pos,reach,motion.pose,socket);
            boolean p1On=LimbTentacleConfig.p1();
            double[][] others=null;
            if (p1On) {
                motion.pose.solve(measured);
                others=space.neighbors(level,pos,VsPhysics.shipId(ship),now,2*reach+2,motion.pose.point,motion.radius);
            }
            plan(level,be,s,ship,pos,mount,now,f2,h,gripRest,measured,samples,others,p1On);
            sp=p1On && !strike() ? speed*loadFactor(level) : speed;
            System.arraycopy(values,0,motion.desired,0,values.length);
            instinct.pose(measured,motion.desired,now);
            if (socket && (mode==REST || watchArc) && freeGuide() && !extracting && !instinct.rebounding())
                S50TailSocket.lift(motion.desired);
            int profile=instinct.rebounding() ? LimbJointMotion.REBOUND : instinct.charging() ? LimbJointMotion.CHARGE
                    : strike() ? LimbJointMotion.STRIKE : mode==REST ? LimbJointMotion.IDLE : LimbJointMotion.TRACK;
            double personality=.96+.01*Math.floorMod(pos.hashCode(),9);
            motion.contactTip=diving() || task==TASK_BRACE || task==TASK_HANG || task==TASK_GRIP
                    || task==TASK_STING || task==TASK_SHIPGRAB || task==TASK_SHIPHOLD || task==TASK_SHIPSLAM;
            out=motion.step(now,h,measured,profile,sp,LimbTentacleConfig.stiffness()*personality,
                    LimbTentacleConfig.damping(),field,others);
            field.end();
            waitingForRoom=motion.crowded();
            follow(level);
        }
        be.coreSpeed(sp);
        be.coreDrive(out, now + LimbCoreWalker.HOLD_TICKS);
    }

    /** Only prepares an IK intent. Collision feedback is from the preceding measured step. */
    private void plan(ServerLevel level,LimbBaseBlockEntity be,CraneRigServo s,Object ship,BlockPos pos,
                      Vec3 mount,long now,int f2,int[][] h,double[] gripRest,double[] actual,double[][][] samples,
                      double[][] others,boolean p1On) {
        boolean ik2On=LimbTentacleConfig.ik2();
        gripLocal=LimbTentacleIK.forward(f2,h,actual,gripRest,null,null);
		if(ship!=null && handUser!=null && handGoal!=null){
            var walker=LimbCoreWalkers.walker(VsPhysics.shipId(ship));
            if(walker!=null)walker.assistReach(now,mount,grip,handGoal,LimbCoreWalker.state(ship),reach);
        }
        grip = toWorld(ship, pos, gripLocal);
		anchorKind = 0;
		suspension=null;
		if (values == null || values.length != 2 * h.length) {
			values = actual.clone();
		}
		if (passage!=null && stageTicks==0 && task==TASK_GRAB) {
			// Narrow dimension of the assembled hand, excluding its long axis.
			var parts=be.boundParts();
			var hand=parts.isEmpty()?null:parts.get(parts.size()-1);
			if (hand!=null && hand.getContraption()!=null) {
				int[] lo={Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE}, hi={Integer.MIN_VALUE,Integer.MIN_VALUE,Integer.MIN_VALUE};
				var cells=hand.getContraption().getBlocks().keySet();
				for (BlockPos cellPos:cells) {
					int[] xyz={cellPos.getX(),cellPos.getY(),cellPos.getZ()};
					for (int axis=0;axis<3;axis++) {lo[axis]=Math.min(lo[axis],xyz[axis]);hi[axis]=Math.max(hi[axis],xyz[axis]);}
				}
				if (!cells.isEmpty()) {
					for (int axis=0;axis<3;axis++) hi[axis]-=lo[axis];
					java.util.Arrays.sort(hi);
					passage.radius=0.44+hi[1]*0.5;
				}
			}
		}
		if (handGoal!=null) {
			if (now>=handUntil || ship==null || mount==null || grip==null || task!=TASK_NONE && task!=TASK_HOLD && task!=TASK_SHIPHOLD) {
				endGuide();
			} else if (task==TASK_NONE) {
				claw(true);
				aim(handPoint(mount),null,SPEED);
			}
		}
		runTask(level, be, ship, pos, f2);
		if (motion.socket && (mode==REST || watchArc) && freeGuide() && !instinct.rebounding()) {
            if (extracting || Math.floorMod(now+pos.asLong(),BURIED_EVERY)==0)
                extracting=LimbTentacleClearance.buried(level,ship,pos,f2,h,actual,be.boundParts());
            if (!extracting) {
                Vec3 at=watchArc && target!=null ? VsPhysics.pointToLocal(ship,target,false) : null;
                double[] goal=at==null ? null : new double[]{at.x-pos.getX(),at.y-pos.getY(),at.z-pos.getZ()};
                var solid=samples==null || goal==null ? null : LimbTentacleClearance.solidFor(level,ship,pos);
                residual=S50TailSocket.watch(h,gripRest,actual,values,goal,samples,solid,others);
                publishAnchor(ship,pos);
                publishShipHold(level,pos);
                return;
            }
            mode=REST;
        }
        if (mode == AIM && target != null) {
			Vec3 local = ship == null ? target : VsPhysics.pointToLocal(ship, target, false);
			Vec3 dir = approach == null ? null : ship == null ? approach : VsPhysics.directionToLocal(ship, approach, false);
			if (local != null) {
				double[] t = {local.x - pos.getX(), local.y - pos.getY(), local.z - pos.getZ()};
				// LIMB-14: held back by a block (LimbTentacleClearance) for DETOUR_AFTER ticks - over it: aim DETOUR_UP above the
				// point until the claw is within DETOUR_NEAR of it across, then down (real client V: the straight way ran through
				// the hull's own leg and the arm pushed on it)
				double[] goal = t.clone();
				boolean held = LimbTentacleClearance.heldLast(pos) > 0 || motion.blocked();
				blocked = held ? blocked + 1 : Math.max(0, blocked - 1);
				if (blocked >= DETOUR_AFTER) {
					detour = true;
				}
				// LIMB-14c: the segments steered out of the world's and the own hull's blocks on the way (the IK's avoidance)
				double[][][] cells = samples;
				LimbTentacleSolid solid = cells == null ? null : LimbTentacleClearance.solidFor(level, ship, pos);
				// LIMB-14c: a reach for a mob (nothing held yet) finds its way round - over a block in the straight way from the
				// start; stuck: back the way it came, then over (real client L: the top arm went down the cube's north face for a
				// villager south of it and stuck under the hull, 3.8 short). Not a ship grab: with it the walker of real client V
				// that took the heavier ship was pulled 21 blocks along and the heavier one rose 0.75 (without: 3-6 and 0.00,
				// three runs each) - why is open (card LIMB-14c)
				boolean manual=handGoal!=null && gripLocal!=null && (task==TASK_NONE || task==TASK_HOLD);
				// A lifted VS already has a physical constraint and its own load-dependent
				// pursuit. It must not be mistaken for a wall by the free-hand probes.
				if (manual) handMotion.step(gripLocal,t,loadFactor(level),solid,others,held);
				boolean routed=manual || passage!=null && (task==TASK_GRAB || task==TASK_HOLD);
				boolean probe=p1On && dive==null && !manual && !contact() && !back && heldId==null
                        && (task==TASK_NONE || task==TASK_GRAB) && !stuck.frozen(goal)
                        && retry.guide(t,gripLocal,motion.pose.point[0],held || waitingForRoom,pos.hashCode());
                if (routed || probe) {detour=false;blocked=0;}
				boolean reaching = !routed && heldId == null && task == TASK_GRAB && gripLocal != null;
				if (!reaching) {
					way.clear();
					back = false;
					sighted = false;
					tries = 0;
					overY = Double.NEGATIVE_INFINITY;
				} else if (!probe && !sighted && solid != null) {
					sighted = true;
					if (LimbTentacleWay.blocked(solid, gripLocal, goal)) {
						detour = true;
						overY = LimbTentacleWay.overY(goal, gripLocal, reach, DETOUR_UP);
					}
				}
				if (contact()) {
					detour = false;   // a strike / press goes where it is aimed
				}
				if (back) {
					double[] p = way.back(LimbTentacleWay.BACK_STEP);
					if (p != null && p.length == values.length) {
						System.arraycopy(p, 0, values, 0, values.length);
					}
					if (way.size() == 0) {
						back = false;
						detour = true;
						blocked = 0;
						overY = LimbTentacleWay.overY(goal, gripLocal, reach, DETOUR_UP * tries);
						way.forget();
					}
					residual = Math.sqrt(sq(goal[0] - gripLocal[0]) + sq(goal[1] - gripLocal[1]) + sq(goal[2] - gripLocal[2]));
				} else {
					// LIMB-14c: no let-through any more (user 11-19 「这穿墙是无法解决了吗」) - the IK steers the segments round the blocks
					if (detour && gripLocal != null) {
						if (Math.hypot(t[0] - gripLocal[0], t[2] - gripLocal[2]) < DETOUR_NEAR) {
							detour = false;
							blocked = 0;
							way.forget();
						} else {
							t[1] = Math.max(t[1] + DETOUR_UP, overY);
						}
					}
					double[] a = dir == null || dir.lengthSqr() < 1.0e-9 ? null : new double[] {dir.normalize().x, dir.normalize().y, dir.normalize().z};
					// held back by one last tick, from where the joints really are, a few steps (the asked pose kept near the
					// real one: the way out is found there, not a pose far off the servo cannot reach through the block)
					// a reach, or following something held (a carried mob, a held ship - the hull lifted by the heavier one moves under
					// the claw): from the real joints too, a few more steps, no restart (LimbTentacleWay#ROUNDS; real client Q: a
					// restart while the hull hung on the heavier ship swung the arm through its own hull, 13 blocks in)
					boolean follow = !contact() && (manual || reaching || diving() || heldId != null || task == TASK_SHIPHOLD || task == TASK_PLACE);
					boolean measured = (probe || held || follow) && values.length == s.size();
					if (measured) System.arraycopy(actual, 0, values, 0, values.length);
					if (motion.socket && (dive!=null && task==TASK_GRAB || predator!=null)) {
                        residual=S50TailSocket.track(h,gripRest,actual,values,t,a,cells,solid,others);
                    } else if (p1On && task == TASK_NONE && !manual && stuck.frozen(goal)) {
						System.arraycopy(actual, 0, values, 0, values.length);
						residual = stuck.residual();
					} else if (ik2On) {
						boolean constrained = physical() || strike();
						residual = ik2.motion(f2, h, gripRest, values, t, a, cells, solid,
								constrained ? null : standbyPose(h, set.standby), others, constrained, measured, held, p1On);
					} else {
						residual = measured ? LimbTentacleIK.solve(f2, h, gripRest, values, t, a, cells, solid,
								held ? LimbTentacleIK.ROUNDS_NEAR : LimbTentacleWay.ROUNDS, null)
								: LimbTentacleIK.solveTick(f2, h, gripRest, values, t, a, cells, solid);
					}
					if (p1On && !manual && !contact() && task == TASK_NONE) {   // a plain aim (a crawl grip presses on blocks by design; a grab has its own time-out)
						double actualMiss=Math.sqrt(sq(goal[0]-gripLocal[0])+sq(goal[1]-gripLocal[1])+sq(goal[2]-gripLocal[2]));
                        String said = stuck.tick(goal, actualMiss, motion.pose.point[0], reach, held);
						if (said != null) {
							say(level, said);
						}
					}
					if (reaching && !probe) {
						double miss = Math.sqrt(sq(t[0] - gripLocal[0]) + sq(t[1] - gripLocal[1]) + sq(t[2] - gripLocal[2]));
						if (way.stuck(t, miss, reach) && tries < LimbTentacleWay.TRIES) {
							tries++;
							way.forget();
							if (way.size() > 0) {
								back = true;
							} else {
								detour = true;
								overY = LimbTentacleWay.overY(goal, gripLocal, reach, DETOUR_UP * tries);
							}
						}
						way.push(actual);
					}
				}
			}
		} else {
			detour = false;
			blocked = 0;
			way.clear();
			back = false;
			sighted = false;
			tries = 0;
			overY = Double.NEGATIVE_INFINITY;
			// LIMB-14c: a block centre of the arm in a solid block (real client Q: the hull let go of the heavier ship it hung on
			// fell onto its own arm, and the stand-by pose drove the arm on into the ground, 17 down) - out first: the IK from
			// the real joints toward EXTRACT_UP over the claw (the world's up), steered out of the blocks; then the stand-by
			if ((extracting || Math.floorMod(now + pos.asLong(), BURIED_EVERY) == 0) && values.length == s.size()) {
				extracting = LimbTentacleClearance.buried(level, ship, pos, f2, h, actual, be.boundParts());
			}
			Vec3 up = !extracting || gripLocal == null ? null : ship == null ? new Vec3(0.0, 1.0, 0.0) : VsPhysics.directionToLocal(ship, new Vec3(0.0, 1.0, 0.0), false);
			double[][][] cells = up == null || up.lengthSqr() < 1.0e-9 ? null : samples;
			if (cells != null) {
				// the claw out of the blocks: it stays where it is, only the segments in are pushed out (real client Q: pulled 2 up,
				// the claw under the hull's floor edge was held back by it every tick, 16 joints put back, the arm half in the
				// grass for good); the claw in too: it goes up
				LimbTentacleSolid solid = LimbTentacleClearance.solidFor(level, ship, pos);
				double lift = solid.out(gripLocal[0], gripLocal[1], gripLocal[2]) != null ? EXTRACT_UP : 0.0;
				up = up.normalize();
				double[] t = {gripLocal[0] + up.x * lift, gripLocal[1] + up.y * lift, gripLocal[2] + up.z * lift};
				for (int i = 0; i < values.length; i++) {
					values[i] = s.value(i);
				}
				residual = LimbTentacleIK.solve(f2, h, gripRest, values, t, null, cells, solid, LimbTentacleWay.ROUNDS);
			} else {
				standby(h, values, now / 20.0 + phaseOf(pos), set.standby);
                if (task==TASK_NONE && heldId==null && !extracting)
                    instinct.look(level,ship,pos,mount,f2,h,values,now);
				residual = Double.NaN;
				if (p1On && values.length == s.size()) {
					// LIMB-IK2 P1-B: tentacles side by side stand by turned a little apart; the pose taken where the arm is free -
					// the stand-by grip point reached from the joints as they are, steered off blocks, itself and the other arms
					values[1] = LimbKinematics.clamp(values[1] + STANDBY_SPREAD * (2.0 * Math.floorMod(pos.asLong() * 2654435761L, 1000L) / 1000.0 - 1.0),
							-LimbKinematics.YAW_MAX, LimbKinematics.YAW_MAX);
					double[] want = values.clone();
					double[] tip = LimbTentacleIK.forward(f2, h, want, gripRest, null, null);
					Vec3 sway=ship==null?null:VsPhysics.directionToLocal(ship,lag,false);
					if (sway!=null) {tip[0]+=sway.x;tip[1]+=sway.y;tip[2]+=sway.z;}
					double[][][] sc = samples;
					LimbTentacleSolid sol = sc == null ? null : LimbTentacleClearance.solidFor(level, ship, pos);
					// from the stand-by pose itself: with nothing in the way the solve leaves it exactly as it is
					LimbIkPosture post = new LimbIkPosture(want, values.clone()).space(others);
					LimbTentacleIK.solve(f2, h, gripRest, values, new double[] {tip[0], tip[1], tip[2]}, null, sc, sol, STANDBY_ROUNDS, post);
				}
			}
			if (heldId == null && task == TASK_NONE) {
				clawWant = (float) (0.12 + 0.1 * Math.sin(2.0 * Math.PI * 0.23 * (now / 20.0 + phaseOf(pos))));   // the claw breathing
                if (!extracting) clawWant+=instinct.breath();
			}
		}
		publishAnchor(ship, pos);
		publishShipHold(level, pos);
    }

    // Begin only AFTER the existing raise / low swing / swarm delay. The strike clock
	// starts at 1 after the counter-motion, preserving hit, release and timeout windows.
	private void windUp(BlockPos pos, Vec3 attackDirection) {
		stage = 1;
		stageTicks = -LimbInstinctMotion.windupTicks(pos.hashCode());
        if (huntTarget!=null && lastLevel!=null) {
            stageTicks=-4;
            StalkerSounds.play(lastLevel,grip,StalkerSounds.CHARGE,.83f,1);
        }
		windupTarget = grip.subtract(attackDirection.normalize().scale(LimbInstinctMotion.DRAW_BACK));
	}

	private boolean anticipating() {
		if (!instinct.anticipate(stageTicks)) return false;
		aim(windupTarget, task == TASK_STING ? stingDir : null, SPEED);
		// Flex only. The held UUID / ship anchor stays attached. Close before contact.
		clawWant = stageTicks >= -1 ? 0.0F : task == TASK_STING ? 0.24F : 0.10F;
		return true;
	}

	/** The task's stage for this tick: what to aim at, the claw, letting go. */
	private void runTask(ServerLevel level, LimbBaseBlockEntity be, @Nullable Object ship, BlockPos pos, int f2) {
		stageTicks++;
        if (huntTarget!=null) {
            if (!huntTarget.equals(heldId) && !huntTarget.equals(grabTarget())) huntTarget=null;
            else if (!be.legUsable() || ship==null || !StalkerUnit.active(VsPhysics.shipId(ship))
                    || !(level.getEntity(huntTarget) instanceof LivingEntity prey)
                    || !StalkerPerception.mayHold(level,ship,friendlyHunter,prey)) {
                release();
                return;
            }
        }
        Entity held = heldId == null ? null : level.getEntity(heldId);
		Vec3 putAt = gripPrev != null ? gripPrev : grip;   // follow() put it at last tick's grip; a strike moves the tip several blocks a tick
		if (heldId != null && (held == null || !held.isAlive() || putAt != null && held.distanceToSqr(putAt) > (task==TASK_SLAM ? 400.0 : 64.0))) {
			heldId = null;   // gone, dead or torn away: nothing held
			held = null;
			if (task != TASK_GRAB) {
				boolean finishSwing = task == TASK_SLAM && instinct.rebounding();
				task = TASK_NONE;
				if (finishSwing) standBy();
				else rest();
			}
		}
		switch (task) {
			case TASK_GRAB -> {
				Entity e = grabId == null ? null : level.getEntity(grabId);
				if (e == null || !e.isAlive() || stageTicks > GRAB_TICKS || e.isSpectator()) {
					say(level, "grab_failed");
					claw(false);
					task = TASK_NONE;
					rest();
					return;
				}
				Vec3 c = e.getBoundingBox().getCenter();
				if (grip==null || passage==null) return;
				ServerPlayer operator=driverId==null?null:level.getServer().getPlayerList().getPlayer(driverId);
				if (e.getBbWidth()>4 || e.getBbHeight()>6 || passage.radius>2) { release(); return; }
                if (S50Claw.captures(grip.x-c.x,grip.y-c.y,grip.z-c.z,e.getBbWidth(),e.getBbHeight())
                        && ClawPassage.sweep(level,LimbSpace.near(level,c,4,null),grip,c,.24,.24)==null) {
					if (operator!=null && e instanceof LivingEntity candidate && LimbTentacleOps.cannotGrab(operator,candidate)!=null) {
						release();return;
					}
					if (e.isPassenger()) e.stopRiding();
					stageTicks=0;
					heldId = e.getUUID();
					grabId = null;
					claw(false);
					task = TASK_HOLD;
					level.playSound(null, BlockPos.containing(c), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.0F, 0.6F);
					say(level, "grabbed");
                    aim(grip,null,SPEED);
                    guided=null;
                    return;
				}
                claw(true);
                if (motion.socket && huntTarget!=null) {
                    Vec3 root=toWorld(ship,pos,new double[]{.5,.5,.5});
                    if (root==null || root.distanceTo(c)>reach+2) {
                        release();
                        return;
                    }
                    if (dive==null) dive=new S50Claw();
                    if (!passage.route(level,dive,root,grip,e,reach)) {
                        release();
                        return;
                    }
                    // Route above the deck, then commit directly down. The ordinary solid,
                    // capsule and neighbour sweeps still guard every measured joint step.
                    Vec3 waypoint=new Vec3(dive.x,dive.y,dive.z);
                    aim(waypoint,dive.descending() ? new Vec3(0,-1,0) : null,
                            diving() ? Math.max(210,grabSpeed(grip.distanceTo(c))*2) : SPEED);
                } else {
                    Vec3 aimAt=passage.next(level,ship,pos,operator,grip,e,reach,null);
                    if (passage.failed) {release();say(level,"grab_failed");return;}
                    aim(pursue(aimAt,.82),null,grabSpeed(grip.distanceTo(c)));
                }
			}
			case TASK_HOLD -> {
				if (heldId == null) {
					task = TASK_NONE;
					return;
				}
				if (passage!=null && grip!=null && held!=null) {
					Vec3 liftTo=carryPoint(level,ship,pos,f2);
					if (liftTo==null) {release();return;}
					ServerPlayer owner=driverId==null?null:level.getServer().getPlayerList().getPlayer(driverId);
					Vec3 next=passage.next(level,ship,pos,owner,grip,held,reach,liftTo);
					if (next!=null && (passage.failed || stageTicks>GRAB_TICKS)) {release(); say(level,"grab_failed");return;}
					if (next!=null) {aim(pursue(next,0.82*loadFactor(level)),null,SPEED);return;}
					passage=null;
				}
				if (autoSlam) {
					autoSlam = false;   // pulled out by a formation: straight into a slam (user 11-18 「抓取然后攻击」)
					slam(null, driverId == null ? null : level.getServer().getPlayerList().getPlayer(driverId));
					return;
				}
				// carried up and ahead of the base, swaying with the stand-by wave
				Vec3 carry = carryPoint(level, ship, pos, f2);
				if (carry != null) {
					aim(handGoal!=null ? carry : pursue(carry.add(lag.scale(0.35)),0.96), null, SPEED);
				}
				claw(false);
			}
			case TASK_SLAM -> {
				if (heldId == null || grip == null) {
					task = TASK_NONE;
					rest();
					return;
				}
				if (recovering()) return;
				if (stage == 0) {
					if (top == null) {
						Vec3 base=toWorld(ship,pos,new double[]{0.5,0.5,0.5});
						top=grip.add(0,Math.max(SLAM_RAISE,reach*0.48),0);
						if (base!=null && top.distanceTo(base)>reach*0.92)
							top=base.add(top.subtract(base).normalize().scale(reach*0.92));
					}
					aim(top, null, fast());
					// LIMB-14c: up for SLAM_UP_TICKS at least - a slam again after one is a swing, not a twitch
					if (grip.distanceTo(top) < 1.0 && stageTicks >= SLAM_UP_TICKS || stageTicks > 12) {
						if (point == null) {
							point = groundBelow(level, top);
						}
						windUp(pos, point.subtract(grip));
					}
				} else {
					if (anticipating()) return;
					Vec3 g = point != null ? point : groundBelow(level, grip);
					Vec3 strike = g.add(0.0, held == null ? 0.5 : held.getBbHeight() / 2.0, 0.0);
					aim(strike, null, fast()*1.38);
					boolean landed = held!=null && grip.distanceTo(held.getBoundingBox().getCenter())<1.6
							&& (grip.distanceTo(strike)<1 || held.getY()-groundBelow(level,held.position().add(0,0.1,0)).y<STRIKE_LAND);
					if (!landed && stageTicks > STRIKE_TICKS) {
						say(level, "slam_missed");   // could not bring it down: still held, never dropped from the air
						task = TASK_HOLD;
						stage = 0;
						top = null;
						point = null;
						return;
					}
					if (landed) {
						follow(level);   // to the claw now (a strike can cover 19 blocks in a tick: it was still up where the claw was)
						double v = gripPrev == null ? 0.0 : grip.distanceTo(gripPrev) * 20.0;
						if (held instanceof LivingEntity le) {
							le.invulnerableTime = 0;   // LIMB-14c: each strike counts (one a second at most comes round anyway)
							le.hurt(source(level), (float) ((SLAM_DAMAGE + Math.min(SLAM_SPEED_MAX, v * 0.5)) * set.attackK()));
						}
						mobSlams++;
						instinct.impact(level.getGameTime());
						level.sendParticles(ParticleTypes.EXPLOSION, grip.x, grip.y, grip.z, 2, 0.4, 0.2, 0.4, 0.0);
						level.playSound(null, BlockPos.containing(grip), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.NEUTRAL, 1.4F, 0.7F);
						say(level, "slammed");
						// LIMB-14c (user 11-19 「只能砸一次」): still held - up and down again onto the same ground; it ends when the thing
						// dies or is torn away (runTask's top), on a let-go order or any other order
						stage = 0;
						stageTicks = 0;
						top = null;
					}
				}
			}
			case TASK_FLING -> {
				if (heldId == null || grip == null) {
					task = TASK_NONE;
					rest();
					return;
				}
				Vec3 base = toWorld(ship, pos, new double[] {0.5, 0.5, 0.5});
				Vec3 fwd = dirToWorld(ship, f2);
				if (base == null || fwd == null) {
					return;
				}
				if (stage == 0) {
					// swing low and in toward the base
					aim(base.add(fwd.scale(reach * 0.3)).add(0.0, reach * 0.05, 0.0), null, fast());
					if (stageTicks > 10) {
						windUp(pos, fwd.scale(0.35).add(0.0, 0.7, 0.0));
					}
				} else {
					if (anticipating()) return;
					top = base.add(fwd.scale(reach * 0.35)).add(0.0, reach * 0.7, 0.0);
					aim(top, null, fast());
					if (stageTicks >= 7 || grip.distanceTo(top) < 2.0) {
						Vec3 out = new Vec3(fwd.x, 0.0, fwd.z);
						out = out.lengthSqr() < 1.0e-6 ? Vec3.ZERO : out.normalize().scale(FLING_OUT * set.swingK());
						letGo(new Vec3(out.x, FLING_UP * set.swingK(), out.z));
						level.playSound(null, BlockPos.containing(grip), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 1.4F, 0.6F);
						say(level, "flung");
						task = TASK_NONE;
						rest();
						instinct.impact(level.getGameTime());
					}
				}
			}
			case TASK_BRACE -> {
				if (supporting != null && (!supporting.lifting(level) || ship == null || VsPhysics.linearVelocity(ship).length() > 1.0)) {
					rest();
					return;
				}
				if (point == null || normal == null) {
					task = TASK_NONE;
					return;
				}
                // Keep the real claw at the surface. Store the commanded extension only as spring preload.
                BlockPos support=BlockPos.containing(point.subtract(normal.scale(.05)));
                if (!level.hasChunkAt(support) || level.getBlockState(support).getCollisionShape(level,support).isEmpty()) {
                    rest();
                    return;
                }
                claw(false);
                aim(point,normal.scale(-1),stage==0 ? SPEED : SPEED*.3);
                if (grip!=null && grip.distanceToSqr(point)<BRACE_TOUCH*BRACE_TOUCH) {
                    if (stage==0 || bracePress==null) {
                        if (ship==null) return;
                        bracePress=VsPhysics.pointToLocal(ship,point.subtract(normal.scale(BRACE_PRESS)),false);
                        if (bracePress==null) return;
                        stage=1;
                        stageTicks=0;
                        say(level,"braced");
                    }
                    Vec3 press=ship==null ? null : VsPhysics.pointToWorld(ship,bracePress,false);
                    if (press!=null) {
                        double remaining=point.subtract(press).dot(normal);
                        double gap=grip.subtract(point).dot(normal);
                        braceLoad=Math.min(.85,Math.max(0,remaining+gap))*Math.min(1,(stageTicks+1)/8.0);
                        anchorKind=LimbTentacleAnchor.BRACE;
                    }
                    braceMiss=0;
                } else if (stage==0 ? stageTicks>GRAB_TICKS : ++braceMiss>10) {
                    say(level,"grab_failed");
                    rest();
                }
			}
			case TASK_HANG -> {
				if (point == null || normal == null || holdBlock == null || ship==null || !level.isLoaded(holdBlock) || level.getBlockState(holdBlock).getCollisionShape(level, holdBlock).isEmpty()) {
					say(level, "hang_lost");   // the block is gone: the hull falls
					task = TASK_NONE;
					rest();
					return;
				}
				aim(point, normal.scale(-1.0), SPEED);
				if (stage == 0) {
					claw(true);
					if (grip != null && grip.distanceTo(point) < 0.7) {
						stage = 1;
						stageTicks = 0;
						say(level, "hung");
					} else if (stageTicks > GRAB_TICKS) {
						say(level, "grab_failed");
						task = TASK_NONE;
						rest();
					}
				} else {
					claw(false);
					suspend(level,ship,pos);
				}
			}
			case TASK_GRIP -> {
				if (point == null || normal == null) {
					task = TASK_NONE;
					rest();
					return;
				}
				if (crawlWaypoint != null) {
					aim(crawlWaypoint, null, SPEED);
					clawWant = crawlOpen ? 1.0F : .4F;
					return;
				}
				// the grip point just off the face, the claw any way it gets there (real client LIMB-12 run 3: made to point into
				// the face, a short arm reaching sideways stopped 1.6 short; IK offline: 11 of 86 ground points 2.5 below a
				// 4-joint arm with the pointing, 60 without)
				Vec3 at = point.add(normal.scale(GRIP_OFF));
				aim(at, null, SPEED);
				if (stage == 0) {
					claw(true);
					if (grip != null && grip.distanceTo(at) < GRIP_SHUT) {
						stage = 1;
						stageTicks = 0;
					}
				} else if (grip == null || grip.distanceTo(at) > (crawlBase == null ? GRIP_SHUT : GRIP_SLIP)) {
					stage = 0;   // slipped off (the hull moved faster than the joints): open, reach again
					crawlBase = null;
					stageTicks = 0;
				} else {
					claw(false);
					if (crawlBase != null && crawlShut()) {
						anchorKind = LimbTentacleAnchor.GRIP;
					}
				}
			}
			case TASK_SHIPGRAB, TASK_SHIPHOLD, TASK_SHIPSLAM -> shipTask(level, ship, pos, f2);
			case TASK_STING -> stingTask(level, pos);
			case TASK_PLACE -> {
				if (heldId == null || point == null || grip == null) {
					task = TASK_NONE;
					rest();
					return;
				}
				Vec3 at = point.add(0.0, (held == null ? 0.5 : held.getBbHeight() / 2.0) + 0.1, 0.0);
				aim(at, null, SPEED);
				boolean down = grip.distanceTo(at) < 0.5
						|| held != null && held.getY() - groundBelow(level, held.position().add(0.0, 0.1, 0.0)).y < STRIKE_LAND;
				if (!down && stageTicks > GRAB_TICKS) {
					say(level, "place_missed");   // the point out of reach: still held, not dropped from the air (as the slam)
					task = TASK_HOLD;
					point = null;
					return;
				}
				if (down) {
					follow(level);   // to the claw now, then let go there
					letGo(Vec3.ZERO);
					claw(true);
					say(level, "placed");
					task = TASK_NONE;
					rest();
				}
			}
			default -> {
			}
		}
	}

	/** A repeated attack gets the full raise, pullback and strike windows after recoil. */
	private boolean recovering() {
		if (stage != 0 || !instinct.rebounding()) return false;
		stageTicks = 0;
		aim(grip, null, SPEED);
		return true;
	}

	/** LIMB-10 D: the target ship now (null: gone, or none). */
	@Nullable
	private Object targetShipNow(ServerLevel level) {
		return shipId < 0L ? null : VsPhysics.shipById(level, shipId);
	}

	/** LIMB-10 D: grabbing, holding, slamming a ship. */
	private void shipTask(ServerLevel level, @Nullable Object ship, BlockPos pos, int f2) {
        if (predator!=null && predator.step(level,pos,this,set.attackK())) return;
		Object target = targetShipNow(level);
		Vec3 at = target == null || shipLocal == null ? null : VsPhysics.pointToWorld(target, shipLocal, false);
		if (at == null || grip == null) {
			task = TASK_NONE;
			shipId = -1L;
			rest();
			return;
		}
		if (task == TASK_SHIPGRAB) {
			aim(pursue(at,0.85), null, SPEED);
			claw(true);
			if (grip.distanceTo(at) < 0.9) {
				task = TASK_SHIPHOLD;
				stage = 0;
				stageTicks = 0;
				claw(false);
				level.playSound(null, BlockPos.containing(at), SoundEvents.ANVIL_PLACE, SoundSource.NEUTRAL, 0.8F, 0.6F);
				say(level, "ship_grabbed");
			} else if (stageTicks > GRAB_TICKS) {
				say(level, "grab_failed");
				release();
			}
			return;
		}
		claw(false);
		Vec3 carry = carryPoint(level, ship, pos, f2);
		if (lead != null && task == TASK_SHIPHOLD) {
			if (!lead.lifting(level) || lead.shipId != shipId || lead.grip == null) {
				release();
				return;
			}
			Vec3 delta = VsPhysics.directionToWorld(target, spacing, false);
			if (delta != null) carry = lead.grip.add(delta);
			if (point != null && delta != null) {
				aim(point.add(0,1.5,0).add(delta), null, SPEED * 0.4);
				return;
			}
		}
		if (task == TASK_SHIPHOLD) {
			if (point != null) {
				// putting it down: the claw over the place, a little above; let go once there
				Vec3 down = point.add(0.0, 1.5, 0.0);
				aim(down, null, SPEED * 0.4);
				if (grip.distanceTo(down) < 1.5) {
					point = null;
					say(level, "placed");
					release();
				} else if (stageTicks > GRAB_TICKS) {
					point = null;
					say(level, "place_missed");   // out of reach: still held (not let go in the air)
				}
				return;
			}
			// lifted slowly, or pinned where it was; LIMB-14c: the held ship heavier - the claw stays on it and the hull is the one
			// lifted (publishShipHold)
			holdMode = holdMode(level, ship, target, pos);
			double ratio=VsPhysics.inertiaMassOrNaN(target)/VsPhysics.inertiaMassOrNaN(ship);
			double mobility=Double.isFinite(ratio) && ratio>0 ? 1/(1+Math.min(2,ratio)) : 0.6;
			Vec3 destination=lift && carry!=null && holdMode!=HOLD_LIFTED ? carry.add(lag.scale(0.35)) : at;
			aim(pursue(destination,0.25+0.64*mobility),null,lift ? SPEED*(0.35+0.44*mobility) : SPEED);
			return;
		}
		// slamming: up, then down onto the ground below; each landing damages the target's blocks there
		if (recovering()) return;
		Vec3 base = toWorld(ship, pos, new double[] {0.5, 0.5, 0.5});
		Vec3 fwd = dirToWorld(ship, f2);
		if (base == null || fwd == null) {
			return;
		}
		Vec3 high = base.add(fwd.scale(reach * 0.4)).add(0.0, reach * 0.55, 0.0);
        if (predator!=null) {
            // The S50 socket faces aft. Raise over the attacked side, off the hull.
            if (stage==0 && point==null) point=grip;
            if (stage==0) {
                Vec3 side=point.subtract(base).multiply(1,0,1).normalize();
                high=base.add(side.scale(Math.min(24,reach*.45))).add(0,Math.min(12,reach*.28),0);
                if (!level.hasChunkAt(BlockPos.containing(high))) { release(); return; }
            }
        }
		if (stage == 0) {
			aim(high, null, SPEED);
			if (stageTicks > 24 || grip.distanceTo(high) < 1.5) {
				point = groundBelow(level, high);
				windUp(pos, point.subtract(grip));
			}
		} else {
			if (anticipating()) return;
			Vec3 low = point == null ? groundBelow(level, grip) : point;
			aim(low.add(0.0, 1.0, 0.0), null, fast());
			if (stageTicks > 22 || grip.distanceTo(low) < 2.5) {
                if (predator!=null) {
                    if (grip.distanceTo(low)<2.5) {
                        instinct.impact(level.getGameTime());
                        predator.slam(level,target,low,grip,set.attackK());
                    }
                    slams++;
                    stage=stageTicks=0;
                    point=null;
                    return;
                }
				slams++;
				if (grip.distanceTo(low) < 2.5) instinct.impact(level.getGameTime());
				int hit = damageNear(level, VsPhysics.shipById(level, shipId), low, SLAM_DOSE * set.attackK(), SLAM_CELLS);
				level.sendParticles(ParticleTypes.EXPLOSION, low.x, low.y, low.z, 3, 0.8, 0.3, 0.8, 0.0);
				level.playSound(null, BlockPos.containing(low), SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 1.0F, 0.8F);
				say(level, hit > 0 ? "ship_slammed" : "ship_slam_missed");
				stage = 0;
				stageTicks = 0;
			}
		}
	}

	/** LIMB-10 D: one sting cycle (pull back, thrust, damage, look inside). */
	private void stingTask(ServerLevel level, BlockPos pos) {
        if (predator!=null) { predator.step(level,pos,this,set.attackK()); return; }
		Object target = targetShipNow(level);
		Vec3 at = target == null || shipLocal == null ? null : VsPhysics.pointToWorld(target, shipLocal, false);
		if (at == null || grip == null || stingDir == null) {
			task = TASK_NONE;
			shipId = -1L;
			rest();
			return;
		}
		claw(false);   // the four blades shut: a spike
		if (recovering()) return;
		if (stage == 0) {
			Vec3 backPoint=at.subtract(stingDir.scale(STING_BACK));
			aim(pursue(backPoint,0.95), stingDir, SPEED);
			if (stageTicks>0 && (grip.distanceTo(backPoint)<1.1 || stageTicks>18)) {
				windUp(pos, stingDir);
			}
			return;
		}
		if (anticipating()) return;
		aim(at.add(stingDir.scale(STING_IN)), stingDir, fast());
		if (grip.distanceTo(at)>1.15) {
			if (stageTicks>26) {say(level,"grab_failed"); release();}
			return;
		}
		guided=null;
		if (autoHull>=0 && !LimbStation.enemyAi(level,autoHull,shipId)) {release();return;}
		stings++;
		stage = 0;
		stageTicks = 0;
		// the cells on the way in: damaged; past the broken ones the next sting goes deeper
		Vec3 dirLocal = VsPhysics.directionToLocal(target, stingDir, false);
		boolean struck = false;
		for (int k = 0; k < 3 && dirLocal != null; k++) {
			Vec3 c = shipLocal.add(dirLocal.normalize().scale(0.3 + k));
			BlockPos cell = BlockPos.containing(c);
			if (autoHull>=0 && (!level.isLoaded(cell) || VsPhysics.shipId(VsPhysics.shipAt(level,cell))!=shipId)) {release();return;}
			if (level.getBlockState(cell).isAir()) {
				shipLocal = c;   // open here: in deeper
				continue;
			}
			com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level, cell, STING_DOSE * set.attackK(), true);
			struck = true;
			break;
		}
		level.playSound(null, BlockPos.containing(at), SoundEvents.TRIDENT_HIT, SoundSource.NEUTRAL, 1.2F, 0.7F);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.2);
		if (!struck) {
			say(level, "breach");
		}
		if (autoHull>=0) {
			release();
			instinct.impact(level.getGameTime());
			return;
		}
		instinct.impact(level.getGameTime());
		LivingEntity who = inside(level, target, at);
		if (who != null) {
			shipId = -1L;
			grab(who, driverId == null ? null : level.getServer().getPlayerList().getPlayer(driverId));
			autoSlam = swarm;
			say(level, "pulled_out");
		}
	}

	/**
	 * LIMB-10 D: who the breach shows - a living thing on ship {@code ship} (its middle within the ship's box, in its own
	 * frame) within PULL_OUT of the tip, in clear sight of it (no block of any ship or the world between the tip and its
	 * middle or its eyes), that may be grabbed; a seated player first.
	 */
	@Nullable
	private LivingEntity inside(ServerLevel level, Object ship, Vec3 tip) {
		ServerPlayer d = driverId == null ? null : level.getServer().getPlayerList().getPlayer(driverId);
		net.minecraft.world.phys.AABB box = VsPhysics.localBounds(ship);
		LivingEntity best = null;
		double bestD = Double.POSITIVE_INFINITY;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(tip, tip).inflate(PULL_OUT))) {
			if (!e.isAlive() || e == d || d != null && e.getVehicle() != null && e.getVehicle() == d.getVehicle()) {
				continue;
			}
			if (d != null && LimbTentacleOps.cannotGrab(d, e) != null) {
				continue;
			}
			Vec3 c = e.getBoundingBox().getCenter();
			Vec3 local = VsPhysics.pointToLocal(ship, c, false);
			if (box == null || local == null || !box.inflate(0.5).contains(local)) {
				continue;   // not on that ship
			}
			if (!clear(level, tip, c, e) && !clear(level, tip, e.getEyePosition(), e)) {
				continue;   // a wall between
			}
			double dd = c.distanceTo(tip) - (e instanceof ServerPlayer && e.isPassenger() ? 10.0 : 0.0);
			if (dd < bestD) {
				best = e;
				bestD = dd;
			}
		}
		return best;
	}

	/** No block of any ship or the world between {@code from} and {@code to} (within 0.6 of it). */
	private static boolean clear(ServerLevel level, Vec3 from, Vec3 to, Entity e) {
		net.minecraft.world.phys.BlockHitResult hit = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(level,
				new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, e),
				true, null);
		return hit == null || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceTo(to) <= 0.6;
	}

	/**
	 * LIMB-10 D: up to {@code max} of ship {@code ship}'s blocks nearest world point {@code at} (within 2.5) damaged by
	 * {@code dose} each (WeaponDestructionService: the server's protections apply); how many were struck.
	 */
	static int damageNear(ServerLevel level, @Nullable Object ship, Vec3 at, double dose, int max) {
		if (ship == null) {
			return 0;
		}
		Vec3 local = VsPhysics.pointToLocal(ship, at, false);
		if (local == null) {
			return 0;
		}
		BlockPos c = BlockPos.containing(local);
		java.util.List<BlockPos> cells = new java.util.ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -3, -3), c.offset(3, 3, 3))) {
			if (!level.getBlockState(p).isAir() && Vec3.atCenterOf(p).distanceTo(local) <= 3.5) {
				cells.add(p.immutable());
			}
		}
		cells.sort(java.util.Comparator.comparingDouble(p -> Vec3.atCenterOf(p).distanceTo(local)));
		int n = 0;
		for (BlockPos p : cells) {
			if (n >= max) {
				break;
			}
			if (com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level, p, dose, false)) {
				n++;
			}
		}
		return n;
	}

	/**
	 * LIMB-10 D: the ship it holds pulled toward the claw (a rope on that ship's physics: LimbTentacleAnchor HANG), or let go.
	 * LIMB-14 (user 11-19 「取消抓取vs目标对重力的限制 只不过如果目标重力比本体vs大的话被举起的反而是vs本体」): the rope pulls both ways -
	 * the held ship toward the claw, this hull's claw point toward where it holds the other (key {@link #reactionKey}) - each
	 * with the pair's reduced mass. LIMB-14c (user 11-19: a heavier ship grabbed - 「抓住了目标船」 - and neither moved): the
	 * lighter one is always the one that moves - held the lighter, the rope pulls up to LIFT_LIGHTER of its weight (the 0.4 of
	 * the heavier one held both still within 2.5 times of each other); held the heavier and lifting ({@link #HOLD_LIFTED}),
	 * the claw stays on it and this hull's base is raised LIFT_UP over where it was, held there both ways
	 * (LimbTentacleAnchor#pairLift); slammed or pinned, a heavier one is pulled at PAIR_HEAVIER of its weight, as before.
	 * Each end is told the other end's speed (LimbTentacleAnchor#tvx: user 11-19 「目标VS实体在移动的话 本体VS会鬼畜」). Off a
	 * ship (a tentacle on the ground), or this hull held on the world by another tentacle, the held ship alone is pulled.
	 */
	private void publishShipHold(ServerLevel level, BlockPos pos) {
		boolean holds = (task == TASK_SHIPHOLD || task == TASK_SHIPSLAM) && grip != null && shipLocal != null;
		Object target = shipId < 0L ? null : VsPhysics.shipById(level, shipId);
		Object own = VsPhysics.shipAt(level, pos);
		if (holds && target != null) {
			com.yourname.radaraddon.vs2.VsFootInducer ind = VsPhysics.footController(target);
			if (ind != null) {
				if (task != TASK_SHIPHOLD) {
					holdMode = holdMode(level, own, target, pos);   // a hold's mode: shipTask, this tick
				}
				double mt = VsPhysics.inertiaMassOrNaN(target), mo = own == null ? Double.NaN : VsPhysics.inertiaMassOrNaN(own);
				long now = System.nanoTime();
				heldShip = shipId;
				Vec3 held = VsPhysics.pointToWorld(target, shipLocal, false);
				if (holdMode == HOLD_LIFTED && held != null && liftHull(level, ind, own, target, pos, held, mt, mo, now)) {
					return;
				}
				boolean pair = holdMode != HOLD_ALONE && own != null && Double.isFinite(mt) && Double.isFinite(mo);
				double cap = !pair ? Double.NaN : mt <= mo ? LimbTentacleAnchor.LIFT_LIGHTER * mt : LimbTentacleAnchor.PAIR_HEAVIER * mt;
				Vec3 clawV = vel(own, grip);
				Vec3 clawHere = own == null ? null : VsPhysics.pointToLocal(own, grip, false);
				LimbTentacleAnchor rope = LimbTentacleAnchor.pairHang(shipLocal.x, shipLocal.y, shipLocal.z, grip.x, grip.y, grip.z, 0.2, now,
						pair ? mo / (mt + mo) : 1.0, cap, clawV.x, clawV.y, clawV.z);
				// LIMB-14c: the claw's end read from this hull's own physics step (LimbTentacleAnchor#other)
				ind.putAnchor(pos.asLong(), clawHere == null ? rope : rope.on(VsPhysics.shipId(own), clawHere.x, clawHere.y, clawHere.z, 0, 0, 0));
				com.yourname.radaraddon.vs2.VsFootInducer mine = pair && held != null && clawHere != null ? VsPhysics.footController(own) : null;
				if (mine != null) {
					Vec3 heldV = vel(target, held);
					mine.putAnchor(reactionKey(pos), LimbTentacleAnchor.pairHang(clawHere.x, clawHere.y, clawHere.z, held.x, held.y, held.z, 0.2, now,
							mt / (mt + mo), cap, heldV.x, heldV.y, heldV.z).on(shipId, shipLocal.x, shipLocal.y, shipLocal.z, 0, 0, 0));
					reactionOn = VsPhysics.shipId(own);
				} else {
					dropReaction(level, pos);
				}
				return;
			}
		}
		if (heldShip >= 0L) {
			com.yourname.radaraddon.vs2.VsFootInducer ind = VsPhysics.footControllerIfPresent(VsPhysics.shipById(level, heldShip));
			if (ind != null) {
				ind.putAnchor(pos.asLong(), null);
			}
			heldShip = -1L;
		}
		dropReaction(level, pos);
	}

	/**
	 * LIMB-14c: how the ship held is lifted now (HOLD_*): this hull held on the world by another tentacle (a brace, a hang,
	 * a crawl grip - user 11-19 「如果有其他机械触手是稳定的就不会出现本体vs因为自身过轻而被反作用力了」), off a ship, the ship
	 * its own, or a mass unknown - the held ship alone; lifting a heavier one - this hull lifted; else a rope between both.
	 */
	private int holdMode(ServerLevel level, @Nullable Object own, @Nullable Object target, BlockPos pos) {
		if (own == null || target == null || VsPhysics.shipId(own) == shipId) {
			return HOLD_ALONE;
		}
		com.yourname.radaraddon.vs2.VsFootInducer here = VsPhysics.footControllerIfPresent(own);
		if (here != null && here.worldHolds(pos.asLong()) > 0) {
			return HOLD_ALONE;
		}
		double mt = VsPhysics.inertiaMassOrNaN(target), mo = VsPhysics.inertiaMassOrNaN(own);
		if (!(mt > 0.0) || !(mo > 0.0)) {
			return HOLD_ALONE;
		}
		return task == TASK_SHIPHOLD && lift && point == null && mt > mo ? HOLD_LIFTED : HOLD_ROPE;
	}

	/**
	 * LIMB-14c: this hull lifted by the heavier ship it holds - its base held (both ways) LIFT_UP over where it was when the
	 * lift began (no further than 0.85 of the reach from the hold), that point moving with the held ship; the held ship's
	 * hold pushed back the same way. False when a frame is missing (then the rope, as before).
	 */
	private boolean liftHull(ServerLevel level, com.yourname.radaraddon.vs2.VsFootInducer ind, @Nullable Object own, Object target, BlockPos pos, Vec3 held,
			double mt, double mo, long now) {
		Vec3 base = own == null ? null : toWorld(own, pos, new double[] {0.5, 0.5, 0.5});
		com.yourname.radaraddon.vs2.VsFootInducer mine = own == null ? null : VsPhysics.footController(own);
		if (base == null || mine == null || !(mt > 0.0) || !(mo > 0.0)) {
			return false;
		}
		if (liftLocal == null) {
			Vec3 goal = base.add(0.0, LIFT_UP, 0.0);
			Vec3 off = goal.subtract(held);
			double most = 0.85 * reach;
			if (Double.isFinite(most) && off.length() > most) {
				goal = held.add(off.normalize().scale(most));
			}
			liftLocal = VsPhysics.pointToLocal(target, goal, false);
		}
		Vec3 goal = liftLocal == null ? null : VsPhysics.pointToWorld(target, liftLocal, false);
		if (goal == null) {
			return false;
		}
		double cap = LimbTentacleAnchor.LIFT_LIGHTER * Math.min(mt, mo);
		Vec3 goalV = vel(target, goal), baseV = vel(own, base);
		mine.putAnchor(reactionKey(pos), LimbTentacleAnchor.pairLift(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, goal.x, goal.y, goal.z, now,
				mt / (mt + mo), cap, goalV.x, goalV.y, goalV.z).on(shipId, liftLocal.x, liftLocal.y, liftLocal.z, 0, 0, 0));
		reactionOn = VsPhysics.shipId(own);
		// where the hold would be with the base at its goal: the base (from the hull's physics step) plus hold - goal, a fixed
		// offset in the held ship's frame
		Vec3 want = held.add(base.subtract(goal));
		ind.putAnchor(pos.asLong(), LimbTentacleAnchor.pairLift(shipLocal.x, shipLocal.y, shipLocal.z, want.x, want.y, want.z, now, mo / (mt + mo), cap,
				baseV.x, baseV.y, baseV.z).on(VsPhysics.shipId(own), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, shipLocal.x - liftLocal.x,
						shipLocal.y - liftLocal.y, shipLocal.z - liftLocal.z));
		return true;
	}

	/** World velocity of {@code ship}'s point {@code p} (ZERO: no ship, or unknown). */
	private static Vec3 vel(@Nullable Object ship, @Nullable Vec3 p) {
		Vec3 v = ship == null || p == null ? null : VsPhysics.pointVelocity(ship, p);
		return v == null || !Double.isFinite(v.x) || !Double.isFinite(v.y) || !Double.isFinite(v.z) ? Vec3.ZERO : v;
	}

	/** LIMB-14: the hull's side of a held ship's rope, taken back. */
	private void dropReaction(ServerLevel level, BlockPos pos) {
		if (reactionOn >= 0L) {
			com.yourname.radaraddon.vs2.VsFootInducer ind = VsPhysics.footControllerIfPresent(VsPhysics.shipById(level, reactionOn));
			if (ind != null) {
				ind.putAnchor(reactionKey(pos), null);
			}
			reactionOn = -1L;
		}
	}

	/** LIMB-14: the key of the hull's side of the rope (apart from this base's own brace / hang / grip key). */
	static long reactionKey(BlockPos pos) {
		return ~pos.asLong();
	}

	private long heldShip = -1L;
	private long reactionOn = -1L;
	/** LIMB-14: ticks held back by a block lately (down one a free tick); going over it now. */
	private int blocked;
	private boolean detour;
	/** LIMB-14: held back this many ticks → over the block: aim this far (blocks) above the point until the claw is this near across. */
	public static final int DETOUR_AFTER = 10;
	public static final double DETOUR_UP = 3.0, DETOUR_NEAR = 2.0;
	/** LIMB-14c: a reach's way round (LimbTentacleWay) - the joints so far, going back now, the straight way tested, ways tried. */
	private final LimbTentacleWay way = new LimbTentacleWay();
	private boolean back, sighted;
	private int tries;
	/** LIMB-14c: standing by with a block centre in a solid block: pulled out first (checked every BURIED_EVERY ticks, each tick while out of it). */
	private boolean extracting;
	public static final int BURIED_EVERY = 4;
	/** LIMB-14c: a claw in a block is pulled out toward this far over it (blocks, the world's up). */
	public static final double EXTRACT_UP = 2.0;
	/** LIMB-14c: over a block on a reach's way: at least this high (the limb's frame; -inf: {@link #DETOUR_UP} over the point). */
	private double overY = Double.NEGATIVE_INFINITY;

	private static double sq(double v) {
		return v * v;
	}

	/** LIMB-10 C: the brace / hang to the ship's physics this tick (the claw's point in the shipyard), or taken back. */
	private void publishAnchor(@Nullable Object ship, BlockPos pos) {
		if (suspension!=null && ship!=null) {
			var controller=VsPhysics.footController(ship);
			if (controller!=null) {
				controller.putAnchor(pos.asLong(),suspension);
				anchored=true;
				return;
			}
		}
		if (anchorKind == LimbTentacleAnchor.GRIP && ship != null && crawlBase != null) {
			com.yourname.radaraddon.vs2.VsFootInducer ind = VsPhysics.footController(ship);
			if (ind != null) {   // LIMB-12: the base pulled toward its place on the hull's target pose
				ind.putAnchor(pos.asLong(), LimbTentacleAnchor.gripAnchor(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
						crawlBase.x, crawlBase.y, crawlBase.z, crawlShare, System.nanoTime()));
				anchored = true;
				return;
			}
		}
		if (anchorKind == LimbTentacleAnchor.BRACE && ship != null && gripLocal != null && point != null && normal != null) {
			com.yourname.radaraddon.vs2.VsFootInducer ind = VsPhysics.footController(ship);
			if (ind != null) {
				ind.putAnchor(pos.asLong(), LimbTentacleAnchor.brace(pos.getX() + gripLocal[0], pos.getY() + gripLocal[1], pos.getZ() + gripLocal[2],
						point.x, point.y, point.z, normal.x, normal.y, normal.z, braceLoad, System.nanoTime()));
				anchored = true;
				return;
			}
		}
		if (anchored) {
			com.yourname.radaraddon.vs2.VsFootInducer ind = VsPhysics.footControllerIfPresent(ship);
			if (ind != null) {
				ind.putAnchor(pos.asLong(), null);
			}
			anchored = false;
		}
	}

	/** The held thing at the grip point (its middle), still; called after the joints were driven. */
	private void follow(ServerLevel level) {
		Entity e = heldId == null ? null : level.getEntity(heldId);
		if (e == null || grip == null) {
			return;
		}
		Vec3 at = free(level, e, new Vec3(grip.x, grip.y - e.getBbHeight() / 2.0, grip.z));
		// Subdivide a fast sweep instead of abandoning the passenger on a long stroke.
		if (at!=null && at.distanceToSqr(e.position())>64) at=e.position().add(at.subtract(e.position()).normalize().scale(7.9));
		if (at!=null && ClawPassage.sweep(level,
				LimbSpace.near(level,grip,10,null),e.getBoundingBox().getCenter(),at.add(0,e.getBbHeight()/2,0),
				Math.max(0.1,e.getBbWidth()*0.49),Math.max(0.1,e.getBbHeight()*0.49))!=null) return;
		if (at != null) {   // null: the claw deep in the ground - it stays where it was (real client 11-19: held 5 under, suffocating)
			if (e instanceof ServerPlayer p) {
				p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot());
			} else {
				e.teleportTo(at.x, at.y, at.z);
			}
		}
		e.setDeltaMovement(Vec3.ZERO);
		e.fallDistance = 0.0F;
	}

	/**
	 * Where {@code e} (feet at {@code at}) fits clear of the world's blocks: there, or lifted up to {@link #FREE_LIFT} out
	 * of the ground; null when not even that (the arm's way runs through the ground: blocks, not the arm, would crush it).
	 */
	@Nullable
	static Vec3 free(ServerLevel level, Entity e, Vec3 at) {
		net.minecraft.world.phys.AABB box = e.getBoundingBox().move(at.subtract(e.position()));
		for (double up = 0.0; up <= FREE_LIFT; up += 0.25) {
			if (clearOfBlocks(level, e, box.move(0.0, up, 0.0))) {
				return at.add(0.0, up, 0.0);
			}
		}
		return null;
	}

	/**
	 * No world block in {@code box}. Blocks only: Level#noCollision also counts collidable entities (real client 11-19, the
	 * full run: something collidable at the claw - every lift refused, the villager left on the ground and let go as torn
	 * away).
	 */
	static boolean clearOfBlocks(ServerLevel level, Entity e, net.minecraft.world.phys.AABB box) {
		for (net.minecraft.world.phys.shapes.VoxelShape s : level.getBlockCollisions(e, box)) {
			if (!s.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** How far point {@code p} is from box {@code b} (0 inside). */
	static double boxDistance(net.minecraft.world.phys.AABB b, Vec3 p) {
		double dx = Math.max(Math.max(b.minX - p.x, 0.0), p.x - b.maxX), dy = Math.max(Math.max(b.minY - p.y, 0.0), p.y - b.maxY);
		double dz = Math.max(Math.max(b.minZ - p.z, 0.0), p.z - b.maxZ);
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** A grab's joint speed with the claw {@code d} blocks from the target (deg/s): slower near it (#GRAB_SLOW). */
	static double grabSpeed(double d) {
		return SPEED * Math.max(GRAB_SLOW_MIN, Math.min(1.0, d / GRAB_SLOW));
	}

	/** Lets go of the held thing with velocity {@code v} (blocks/tick). */
	private void letGo(Vec3 v) {
		UUID id = heldId;
		heldId = null;
		if (id == null || lastLevel == null) {
			return;
		}
		Entity e = lastLevel.getEntity(id);
		if (e != null) {
			e.setDeltaMovement(v);
			e.hurtMarked = true;   // a player's client gets the push
		}
	}

	@Nullable
	private ServerLevel lastLevel;

	/** The damage a strike does: the driver's attack when known, else plain. */
	private DamageSource source(ServerLevel level) {
		ServerPlayer d = driverId == null ? null : level.getServer().getPlayerList().getPlayer(driverId);
		return d != null ? level.damageSources().playerAttack(d) : level.damageSources().generic();
	}

	private void say(ServerLevel level, String key) {
		ServerPlayer d = driverId == null ? null : level.getServer().getPlayerList().getPlayer(driverId);
		if (d != null) {
			d.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.radaraddon.limb_tentacle.did." + key), true);
		}
	}

	/** Where a carried thing is held: ahead of and above the base, a third of the reach each way (world). */
	@Nullable
	private Vec3 carryPoint(ServerLevel level, @Nullable Object ship, BlockPos pos, int f2) {
		double[] f = LimbKinematics.rotateYaw(LimbKinematics.forward(f2), mountYawDeg);
		if (handGoal!=null) {
			Vec3 base=toWorld(ship,pos,new double[]{0.5,0.5,0.5});
			if (base!=null) return handPoint(base);
		}
		if (task==TASK_HOLD) {
			Vec3 base=toWorld(ship,pos,new double[]{0.5,0.5,0.5});
			Vec3 forward=dirToWorld(ship,f2);
			if (base!=null && forward!=null) {
				Vec3 horizontal=new Vec3(forward.x,0,forward.z).normalize();
				return base.add(horizontal.scale(reach*0.48)).add(0,reach*0.59,0);
			}
		}
		double k = reach * 0.3, u = reach * 0.35;
		return toWorld(ship, pos, new double[] {0.5 + f[0] * k, 0.5 + u, 0.5 + f[2] * k});
	}

	/** The top of the ground under {@code p} (world; at most 48 blocks down, else 48 down). */
	static Vec3 groundBelow(ServerLevel level, Vec3 p) {
		BlockPos.MutableBlockPos m = BlockPos.containing(p).mutable();
		for (int i = 0; i < 48; i++) {
			if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) {
				return new Vec3(p.x, m.getY() + 1.0, p.z);
			}
			m.move(0, -1, 0);
		}
		return p.add(0.0, -48.0, 0.0);
	}

	/**
	 * Standing by: the scorpion's-tail pose (the first third rising {@link #STANDBY_RISE} in all, the last curling
	 * {@link #STANDBY_CURL}) with a wave running out along it at time {@code t} (s): pitch {@link #WAVE_PITCH} and yaw
	 * {@link #WAVE_YAW} at the tip, a third of that at the base. In place; each joint within its limits.
	 */
	public static void standby(int[][] hinges, double[] values, double t) {
		standby(hinges, values, t, LimbStationRules.STANDBY_SCORPION);
	}

	/**
	 * LIMB-11: the stand-by pose by the station's choice (LimbStationRules): the scorpion's tail; coiled (each joint bent the
	 * same way, a loose spiral by the base); ready (the first joints rising a little, the rest reaching ahead and dipping).
	 * The same wave on each. In place; each joint within its limits.
	 */
	public static void standby(int[][] hinges, double[] values, double t, int style) {
		int n = hinges.length;
		int third = Math.max(1, (int) Math.round(n * 0.35));
		double w = 2.0 * Math.PI * WAVE_HZ;
		for (int j = 0; j < n; j++) {
			double frac = n == 1 ? 1.0 : j / (double) (n - 1);
			double pose = standbyPitch(j, n, third, style);
			double amp = 0.33 + 0.67 * frac;
			double pitch = pose + WAVE_PITCH * amp * Math.sin(w * t - WAVE_STEP * j);
			double yaw = WAVE_YAW * amp * Math.sin(0.7 * w * t - WAVE_STEP * j + 1.3);
			values[2 * j] = LimbKinematics.clamp(pitch, LimbKinematics.pitchMin(hinges[j]), LimbKinematics.pitchMax(hinges[j]));
			values[2 * j + 1] = LimbKinematics.clamp(yaw, -LimbKinematics.YAW_MAX, LimbKinematics.YAW_MAX);
		}
	}

	/** The stand-by pose's pitch of joint {@code j} of {@code n} (style as {@link #standby}), without the wave. */
	static double standbyPitch(int j, int n, int third, int style) {
		return style == LimbStationRules.STANDBY_COIL ? 300.0 / Math.max(1, n)
				: style == LimbStationRules.STANDBY_READY ? (j < third ? 30.0 / third : -12.0 / Math.max(1, n - third))
				: j < third ? STANDBY_RISE / third : j >= n - third ? STANDBY_CURL / third : 0.0;
	}

	/**
	 * LIMB-IK2 P2: what the arm carries slows it - joint speed (and with it the follower's acceleration) times
	 * 1 / (1 + load × lever / LOAD_K): load = a held mob's box volume (m³; a mob is carried at the claw, no physics); lever = the grip
	 * point's distance from the base (blocks). At least {@link #LOAD_MIN}. 1 with nothing held.
	 */
	double loadFactor(ServerLevel level) {
		double load = 0.0;
		if (heldId != null) {
			Entity e = level.getEntity(heldId);
			if (e != null) {
				load = e.getBbWidth() * e.getBbWidth() * e.getBbHeight();
			}
		}
		// a held ship: none here - its weight already acts through the rope (LIMB-14: VS pulls both hulls; container V: slowed
		// once more here, the slam of the held ship landed in the air)
		if (load <= 0.0 || gripLocal == null) {
			return 1.0;
		}
		double lever = Math.sqrt(sq(gripLocal[0] - 0.5) + sq(gripLocal[1] - 0.5) + sq(gripLocal[2] - 0.5));
		return Math.max(LOAD_MIN, 1.0 / (1.0 + load * lever / LOAD_K));
	}

	public static final double LOAD_K = 60.0, LOAD_MIN = 0.45;

	/** LIMB-IK2: the stand-by pose without its wave (the IK's comfortable pose), each joint within its limits. */
	public static double[] standbyPose(int[][] hinges, int style) {
		int n = hinges.length;
		int third = Math.max(1, (int) Math.round(n * 0.35));
		double[] v = new double[2 * n];
		for (int j = 0; j < n; j++) {
			v[2 * j] = LimbKinematics.clamp(standbyPitch(j, n, third, style), LimbKinematics.pitchMin(hinges[j]), LimbKinematics.pitchMax(hinges[j]));
		}
		return v;
	}

	/** Each tentacle's own wave phase (s), from where its base is: tentacles side by side do not sway in step. */
	static double phaseOf(BlockPos p) {
		return Math.floorMod(p.asLong() * 2654435761L, 1000L) / 1000.0 / WAVE_HZ;
	}

	/** The grip point's distance from the first pivot with every joint straight, plus the pivots' spacing (blocks). */
	static double reachOf(int f2, int[][] h, double[] gripRest) {
		double r = 0.0;
		for (int j = 0; j + 1 < h.length; j++) {
			double[] a = LimbKinematics.pivot(f2, h[j]), b = LimbKinematics.pivot(f2, h[j + 1]);
			r += Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
		}
		double[] l = LimbKinematics.pivot(f2, h[h.length - 1]);
		return r + Math.sqrt((l[0] - gripRest[0]) * (l[0] - gripRest[0]) + (l[1] - gripRest[1]) * (l[1] - gripRest[1]) + (l[2] - gripRest[2]) * (l[2] - gripRest[2]));
	}

	/** The limb's forward in the world (its ship's turn). */
	@Nullable
	private Vec3 dirToWorld(@Nullable Object ship, int f2) {
		double[] f = LimbKinematics.rotateYaw(LimbKinematics.forward(f2), mountYawDeg);
		Vec3 v = new Vec3(f[0], f[1], f[2]);
		return ship == null ? v : VsPhysics.directionToWorld(ship, v, false);
	}

	/** A point of the limb's frame (relative to the base block's corner) in the world. */
	@Nullable
	static Vec3 toWorld(@Nullable Object ship, BlockPos base, double[] p) {
		Vec3 local = new Vec3(base.getX() + p[0], base.getY() + p[1], base.getZ() + p[2]);
		return ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
	}

	/** The level it last ticked in (letting go outside a tick: release from an order). */
	void level(ServerLevel l) {
		lastLevel = l;
	}
}
