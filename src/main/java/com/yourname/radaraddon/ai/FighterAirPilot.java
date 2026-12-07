package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmPilot;
import com.yourname.radaraddon.ai.acm.AcmToggle;
import com.yourname.radaraddon.ai.acm.AcmUnits;
import com.yourname.radaraddon.ai.acm.maneuver.AcmVec;
import com.yourname.radaraddon.ai.acm.maneuver.FighterCombatEnvelope;
import com.yourname.radaraddon.ai.acm.maneuver.FighterLegacyEnvelope;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.deadlystrike.DsAgmLock;
import com.yourname.radaraddon.deadlystrike.DsBomberAirframe;
import com.yourname.radaraddon.deadlystrike.DsEngagePolicy;
import com.yourname.radaraddon.deadlystrike.DsFireGate;
import com.yourname.radaraddon.deadlystrike.DsGraphNode;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsGunWindow;
import com.yourname.radaraddon.deadlystrike.DsHeliAirframe;
import com.yourname.radaraddon.deadlystrike.DsGunBfm;
import com.yourname.radaraddon.deadlystrike.DsContactKind;
import com.yourname.radaraddon.deadlystrike.DsGunEnergy;
import com.yourname.radaraddon.deadlystrike.DsHooks;
import com.yourname.radaraddon.deadlystrike.DsNoxesSpar;
import com.yourname.radaraddon.deadlystrike.DsNodeKind;
import com.yourname.radaraddon.deadlystrike.DsIntent;
import com.yourname.radaraddon.deadlystrike.DsIntentKind;
import com.yourname.radaraddon.deadlystrike.DsLoadout;
import com.yourname.radaraddon.deadlystrike.DsLittleBombBallistics;
import com.yourname.radaraddon.deadlystrike.DsLoadoutScan;
import com.yourname.radaraddon.deadlystrike.DsPolicyStore;
import com.yourname.radaraddon.deadlystrike.DsProgram;
import com.yourname.radaraddon.deadlystrike.DsTaovTuneApply;
import com.yourname.radaraddon.deadlystrike.DsRtbRefresh;
import com.yourname.radaraddon.deadlystrike.DsWepClass;
import com.yourname.radaraddon.deadlystrike.DsAirSense;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnLease;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace;
import com.yourname.radaraddon.deadlystrike.DsWorldView;
import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import com.yourname.radaraddon.deadlystrike.v2.DsActionPrereq;
import com.yourname.radaraddon.deadlystrike.v2.DsActionPrereqInput;
import com.yourname.radaraddon.deadlystrike.v2.DsActionProposal;
import com.yourname.radaraddon.deadlystrike.v2.DsActionVerdict;
import com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime;
import com.yourname.radaraddon.deadlystrike.v2.DsExecutionReceipt;
import com.yourname.radaraddon.deadlystrike.v2.DsFanLogic;
import com.yourname.radaraddon.deadlystrike.v2.DsGuidanceHint;
import com.yourname.radaraddon.deadlystrike.v2.DsMineLines;
import com.yourname.radaraddon.deadlystrike.v2.DsSenseExtra;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsTargetRef;
import com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings;
import com.yourname.radaraddon.deadlystrike.v2.DsWeaponStock;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.ship.HeliAirHover;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.radar.SearchEchoQuality;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * 空战脑：远距弹 300–1500 格且通视，近距弹 300–400 格锁 3 秒。贴太近拉开，100 格内机炮。
 * 顶层类，勿写内部 record，勿对枚举做 switch。
 */
public final class FighterAirPilot {

	public static final double CLOSE_RANGE = 400.0;
	public static final int LOCK_TICKS = 60;
	public static final int YOYO_TICKS = 30;
	public static final int CRANK_TICKS = 40;
	public static final int NOTCH_TICKS = 44;
	public static final int FAR_ARM_TICKS = 20;
	public static final double EXTEND_IN = 300.0;
	public static final double EXTEND_OUT = 500.0;
	public static final double MISSILE_MIN = 300.0;
	public static final double MISSILE_MAX = 1500.0;
	public static final double GUN_RANGE = 100.0;
	public static final double TAIL_OUT = 600.0;
	public static final int FOX2_ROUNDS = 6;
	public static final double FOX2_MIN = 85.0;
	public static final double FOX2_PREF = 450.0;
	public static final double FOX2_MAX = 800.0;
	public static final int FOX2_PER_PASS = 2;
	/**
	 * GUN-1 (user 10-26 "近距离不会使用机炮"): inside the nose gun's reach the fighter turns in and shoots instead of running.
	 * Below GUN_BREAK it still breaks off (collision); an IR pass extends only to FOX2_PREF (was 800 m) before re-engaging.
	 */
	public static final double GUN_BREAK = 25.0;
	/** Default program (no graph): closing with the target inside ~45° of the nose presses in to guns instead of extending at EXTEND_IN. */
	public static final double GUN_PRESS_NOSE = 0.7;
	/** 通场约 18°（与 BvrShotWindow 同），狗斗再严一点。 */
	public static final double FOX2_NOSE = 0.95;
	public static final double FOX2_NOSE_NEAR = 0.96;
	private static long LAST_CHAFF_LOG;
	public static final int BVR_FAR_ROUNDS = 6;
	public static final int BVR_FOX_ROUNDS = 2;
	public static final double BVR_FAR_MIN = 800.0;
	public static final double BVR_FAR_PREF = 1600.0;
	public static final double BVR_FAR_MAX = 2200.0;
	public static final int BVR_FAR_PER_PASS = 2;
	public static final double HELI_ORBIT_R = 450.0;
	public static final double HELI_JINK_R = 620.0;
	public static final double HELI_ORBIT_AGL = 60.0;
	public static final double HELI_HOLD = 18.0;
	public static final double HELI_JINK_SPD = 32.0;
	public static final int HELI_JINK_FLIP = 28;
	private static final double BOMBER_AGL = 80.0;
	private static final double PGM_ALT = 350.0;
	private static final double PGM_FIRE_MAX = 800.0;
	private static final double PGM_FIRE_MIN = 40.0;
	private static final double PGM_FIRE_NOSE = 0.72;
	private static final double PGM_REARM_RANGE = 1000.0;
	private static final int PGM_SALVO = 1;
	private static final double TORPEDO_AGL = 12.0;
	private static final double TORPEDO_STAND_IN = 1000.0;
	private static final double TORPEDO_STAND_OUT = 1100.0;
	private static final double TORPEDO_FIRE_MIN = 25.0;
	private static final double TORPEDO_FIRE_MAX = 75.0;
	private static final double TORPEDO_FIRE_NOSE = 0.72;
	private static final double AGM_STAND_IN = 700.0;
	private static final double AGM_STAND_OUT = 900.0;
	private static final double AGM_FIRE_MIN = 650.0;
	private static final double AGM_FIRE_MAX = 1400.0;
	private static final double AGM_FIRE_NOSE = 0.72;
	private static final double BOMBER_YAW_STEP = 5.0;
	private static final double BOMBER_YAW_ALIGN = 12.0;
	private static final int BOMBER_SALVO = 5;
	private static final int BOMBER_SALVO_TICKS = 10;
	private static final int MINE_SALVO = 5;
	private static final int MINE_COOL = 10;
	private static final int ARM_SALVO = 2;
	private static final int ARM_COOL = 20;

	private FighterAirPhase phase = FighterAirPhase.COMMIT;
	private int tickCounter;
	private int lockTicks;
	private int yoyoLeft;
	private int crankLeft;
	private int assessLeft;
	private int notchLeft;
	private int roundsLeft = BvrRadarGate.ROUNDS;
	private int sign = 1;
	private int move = FighterManeuver.LEAD;
	private boolean overshoot;
	private long targetShipId;
	private double tx;
	private double ty;
	private double tz;
	private double lastHoriz = -1.0;
	private BvrRadarShot gate = BvrRadarShot.NONE;
	private final List<BlockPos> chaffPos = new ArrayList<>();
	private int chaffScanLeft;
	private int farArm;
	private int extendLeft;
	private boolean warnOn;
	private int chainLeft;
	private int chainMove;
	private int offsetLeft;
	private boolean offsetDone;
	private int energyLeft;
	private boolean energyDone;
	private int reenterLeft;
	private int defendLeft;
	private int notchFlips;
	private boolean immelmannUsed;
	private boolean fastMerge;
	private double closure;
	private double lastNose = -1.0;
	private boolean roundBusy;
	private int laneDeg;
	private boolean laneClimb;
	private boolean laneBlocked;
	private boolean tailExtend;
	private int tailLeft;
	private boolean jammed;
	private int recover;
	private int blockTicks;
	private int clockLeft;
	private double clockFrom;
	private int dryTicks;
	private int noseDownTicks;
	private int shiftStep;
	private boolean shiftOn;
	private double shiftX;
	private double shiftY;
	private double shiftZ;
	private double shiftFrom;
	private double shiftNeed;
	private int shiftAge;
	private double shiftRange0;
	private DsIntentKind graphKind = DsIntentKind.ENGAGE;
	private boolean graphDriven;
	private int graphArg0;
	private int graphArg1;
	private float graphArgVal;
	private double graphSpeedCap;
	private DsIntentKind stickKind;
	private boolean stickDone;
	private boolean stickHeld;
	private double stickYaw;
	private double stickSpeed;
	private double stickAlt;
	private boolean graphSteer;
	private boolean graphHeliYaw;
	private double graphYawOmega;
	private double graphDx;
	private double graphDy;
	private double graphDz;
	private double graphSpd;
	private double gunAimX;
	private double gunAimY;
	private double gunAimZ;
	private int gunTactic;
	private int gunTacticLeft;
	private double gunEnergy = 1.0;
	private int gunPower;
	private int idleStreak;
	private int chaffLeft = DsGunEnergy.CHAFF;
	private double lastGunRange = -1.0;
	private int tgtKind;
	private int foxKindSticky;
	private boolean shipPass;
	private boolean foxPass;
	private int foxPassShots;
	private boolean foxNearRolled, foxNearPassed;
	private boolean foxSeenStandoff;
	private double tgtTopY;
	private double tgtHullY;
	private double lastGraphRange = -1.0;
	private boolean bomberRun;
	private boolean graphAgm;
	private boolean graphTorpedo;
	private boolean graphMine;
	private boolean graphArm;
	private boolean graphPgm;
	private boolean armRadiating;
	private boolean armGround;
	private BlockPos armEmitter;
	private int wingRole;
	private double seaFloor = 63.0;
	private boolean graphFox2;
	private boolean graphBvr;
	private boolean graphHeli;
	private boolean graphHeliAgm;
	private boolean heliAgmLoaded;
	private boolean heliJinkOn;
	private int heliJinkSign = 1;
	private int heliJinkLeft;
	private boolean heliRun;
	private boolean heliRunOut;
	private double heliRunMin = 1.0e9;
	private int heliOrbitTicks;
	private boolean heliStandoff;
	private int farLeft = BVR_FAR_ROUNDS;
	private int foxLeft = BVR_FOX_ROUNDS;
	private boolean bvrAmmoOn;
	private boolean bvrAmmoLoaded;
	private boolean bvrPass;
	private int bvrPassShots;
	private boolean bvrSeenStandoff;
	private boolean bvrLockOn;
	private boolean graphTailGun;
	private float tailGunRange = 200.0f;
	private int tailGunBurst = 60;
	private int tailGunCool = 100;
	private long composedGroundId;
    private long composedAirId;
    private int bombSalvoLeft;
	private int bombSalvoCool;
	private boolean torpedoInbound;
	private boolean graphInbound;
	private boolean graphFcLock;
	private int crankSide;
	private long lastChaffFireTick;
	private final AiTailGun tailGun = new AiTailGun();
	private final AiNoseGun noseGun = new AiNoseGun();
	/** AiWeaponMode.legacyVirtual for the path flying this tick: own magazine and spawned rounds (before 10-18), else the real mounts. */
	private boolean legacyWeapons;
	private final AiHeliGun heliGun = new AiHeliGun();
	private final AiHeliAgm heliAgm = new AiHeliAgm();
	/** Virtual-mode helicopter weapons (8eb16ce7^ code): 16 laser AGMs, unlimited gun rounds from the taov guns. */
	private final AiHeliGunLegacy heliGunLegacy = new AiHeliGunLegacy();
	private final AiHeliAgmLegacy heliAgmLegacy = new AiHeliAgmLegacy();
	private boolean noseGunPulse;
	private boolean heliGunPulse;
	private long learnShipId;
	private ServerLevel learnLevel;
	private DsLearnLease learnLease;
	private boolean learnRemoved;
	/** PL-008 ACM brain adapter; only exists while /radar_acm is on and this aircraft flies air-to-air. */
	private AcmPilot acm;
	private int acmEligibleAt = Integer.MIN_VALUE;
	private boolean acmEligible;
	private final FighterLegacyEnvelope legacyFlightEnvelope = new FighterLegacyEnvelope();
	/** The hull this pilot last flew: onRemoved gives its stick back to TAOV (S0, TaovPilotOwner.LEGACY never expires on its own). */
	private long taovShipId;
	/** AGGR-1: campaign noxes fighters press instead of holding the BVR standoff (CampaignFighterPress); every other hull: off. */
	private final CampaignFighterPress press = new CampaignFighterPress();
	private boolean pressOn;
	private long pressShip;
	private int pressAct = -1;
	private double pressReach = Double.NaN;

	public void tick(ServerLevel sl, BlockPos worldPosition, Object ship, long myId) {
		if (sl == null || worldPosition == null || myId == 0L) return;
		taovShipId = myId;
		if (com.yourname.radaraddon.ai.tac.TacRoster.flies(myId)) return; // TAC-1: the tactical AI flies this hull (/radar_ai tac)
        if(com.yourname.radaraddon.campaign.CampaignBodies.holdsPilot(sl,ship,myId))return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (com.yourname.radaraddon.deadlystrike.v2.DsStagingGate.blocks(myId)) return;
		if (DsRtbRefresh.holding(myId)) {
			com.yourname.radaraddon.deadlystrike.learn.DsGameTrainAdapter.rtb(learnLease);
			return;
		}
		tickCounter++;
		if (tickCounter % 20 == 0) {
			AiFarKeep.touch(sl, ship, myId, worldPosition, false); // a TAOV aircraft: tickets only, TAOV's own lifecycle (SP-1)
		}
		if (!noseGunPulse) {
			noseGun.rest();
		}
		noseGunPulse = false;
		if (!heliGunPulse) {
			heliGun.rest();
			heliGunLegacy.rest();
		}
		heliGunPulse = false;
		boolean virtual = AiWeaponMode.legacyVirtual(sl, myId);
		weaponsVirtual(virtual);
		if (DsV2Bindings.engaged(myId) && com.yourname.radaraddon.strike.BomberRaidOps.isMember(myId)) {
            DsBrainRuntime held = DsV2Bindings.get(myId);
            if (held != null) held.trace.add("BLOCKED: external raid controller");
            return;
        }
        if (com.yourname.radaraddon.strike.BomberRaidOps.isMember(myId)) {
			tailGun.tick(sl, ship, worldPosition, myId, 200, 60, 100);
			com.yourname.radaraddon.strike.BomberRaidOps.steer(sl, ship, myId);
			if (com.yourname.radaraddon.strike.BomberRaidOps.canDumpChaff(sl, myId)
					&& (com.yourname.radaraddon.strike.BomberRaidOps.wasHit(sl, myId)
					|| raidInbound(sl, ship, worldPosition, myId))) {
				dumpDecoys(sl, ship, worldPosition);
				com.yourname.radaraddon.strike.BomberRaidOps.markChaff(sl, myId);
			}
			return;
		}
		weaponsVirtual(false); // joint tasks / V2 brains / ACM fly the real mounts (unchanged since 10-18)
		if (tickJoint(sl, ship, worldPosition, myId)) return;
		if (tickComposed(sl, ship, worldPosition, myId)) {
			return;
		}
		if (tickAcm(sl, ship, worldPosition, myId)) {
			return;
		}
		if (com.yourname.radaraddon.bench.BenchAcmGate.watches(myId) && targetShipId != 0L
				&& !benchTargetLive(sl, targetShipId)) {
			targetShipId = 0L;
		}
		refreshAim(sl);
		weaponsVirtual(virtual);
		if (!virtual && !mountedGuns(sl, ship)) {
			// GUN-1: a campaign hull keeps its physical missiles, but with no mount DsMountedGuns can drive (noxes' CBC fixed gun)
			// it fires the spawned CBC AP+flak rounds non-campaign aircraft use instead of never firing.
			noseGun.virtual(true);
			tailGun.virtual(true);
		}
		refreshGraph(sl, worldPosition, myId);
        if (!legacyWeapons) refreshPhysicalStock(sl, myId);
		if (graphHeli) {
			AiHeliRotor.keep(sl, ship, myId);
		}
		if (graphTailGun) {
			tailGun.tick(sl, ship, worldPosition, myId, tailGunRange, tailGunBurst, tailGunCool);
		}
		if (bomberRun && graphDriven) {
			flyBomberGraph(sl, ship, worldPosition, myId);
			return;
		}
		refreshGate(sl, worldPosition);
		noteClosure(sl, worldPosition);
		boolean gun = false;
		// GUN-1: out of missiles is not out of rounds - a dry fighter still guns a target inside nose-gun reach.
		if (roundsLeft <= 0 && (phase == FighterAirPhase.NOTCH || targetShipId == 0L
				|| horiz(sl, worldPosition) > AiNoseGun.FIRE_HORIZ)) {
			phase = FighterAirPhase.DRY;
			move = FighterManeuver.SEPARATE;
		} else if (phase != FighterAirPhase.NOTCH && targetShipId != 0L) {
			double h = horiz(sl, worldPosition);
			Vec3 own = origin(sl, worldPosition);
			refreshLane(sl, own);
			jammed = AiGunStrafe.missilesBlind(sl, own, myId, targetShipId);
			if (jammed) {
				farArm = 0;
				lockTicks = 0;
			}
			if (h <= AiNoseGun.FIRE_HORIZ) {
				gun = true;
				extendLeft = 0;
				tailExtend = false;
				tailLeft = 0;
				move = FighterManeuver.STRAFE;
				farArm = 0;
				lockTicks = 0;
				if (phase == FighterAirPhase.LOCK) phase = FighterAirPhase.COMMIT;
			} else {
				boolean free = phase == FighterAirPhase.COMMIT
						|| phase == FighterAirPhase.LOCK
						|| phase == FighterAirPhase.ASSESS;
				if (tailExtend) {
					if (h >= TAIL_OUT) {
						tailExtend = false;
						phase = FighterAirPhase.COMMIT;
					} else {
						move = FighterManeuver.SEPARATE;
						farArm = 0;
						lockTicks = 0;
					}
				} else if (tailLeft > 0) {
					tailLeft--;
					move = tailLeft > 40 ? FighterManeuver.CRANK : FighterManeuver.LAG;
					farArm = 0;
					lockTicks = 0;
					if (phase == FighterAirPhase.LOCK) phase = FighterAirPhase.COMMIT;
				} else if (free && tailed(sl, ship, own, h)) {
					FighterGeometry geo = geometry(sl, worldPosition);
					if (style(myId) == 1 || geo.slow) {
						tailExtend = true;
						move = FighterManeuver.SEPARATE;
					} else {
						tailLeft = 80;
						move = FighterManeuver.CRANK;
					}
					farArm = 0;
					lockTicks = 0;
				}
				if (!tailExtend && tailLeft <= 0) {
					if (extendLeft > 0) {
						if (h >= EXTEND_OUT) extendLeft = 0;
					} else if (h < EXTEND_IN && horizNose(ship, own) < GUN_PRESS_NOSE) {
						extendLeft = 1;
						phase = FighterAirPhase.COMMIT;
						lockTicks = 0;
						farArm = 0;
					}
					if (extendLeft > 0 && !shiftOn) {
						farArm = 0;
						move = FighterManeuver.SEPARATE;
					} else if (shiftOn) {
						move = FighterManeuver.PURE;
						farArm = 0;
						lockTicks = 0;
					} else if (laneBlocked
							&& phase != FighterAirPhase.YOYO
							&& phase != FighterAirPhase.CRANK) {
						move = laneMove();
						farArm = 0;
						lockTicks = 0;
					}
				}
			}
		}
		boolean lowClimb = false;
		if (shiftOn) extendLeft = 0;
		if (!gun && phase != FighterAirPhase.NOTCH && targetShipId != 0L
				&& !tailExtend && tailLeft <= 0 && extendLeft <= 0) {
			Vec3 own = origin(sl, worldPosition);
			Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
			if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
			boolean lowNow = AiAltitude.low(sl, own, nose);
			noteShift(sl, own, nose, horiz(sl, worldPosition), lowNow, laneBlocked);
			if (shiftOn) {
				move = FighterManeuver.PURE;
				farArm = 0;
				lockTicks = 0;
				extendLeft = 0;
				clockLeft = 0;
			} else if (lowNow && !graphTorpedo) {
				lowClimb = true;
				move = FighterManeuver.CLIMB;
				farArm = 0;
				lockTicks = 0;
				if (phase == FighterAirPhase.LOCK) phase = FighterAirPhase.COMMIT;
			} else if (clockLeft > 0) {
				move = FighterManeuver.PURE;
				farArm = 0;
				lockTicks = 0;
			}
		}
		if (graphDriven && graphKind != null && graphKind.motion()) {
			applyGraphMotion(sl, ship, worldPosition, lowClimb);
		}
		if (graphDriven && graphKind != null && graphKind.explicitFire() && !benchHoldFire(myId)) {
			applyGraphFire(sl, ship, worldPosition, myId);
		}
		if (graphHeli && graphKind == DsIntentKind.HOLD) {
			steerHeli(sl, ship, worldPosition);
		}
		if (graphBvr) {
			tickBvr(sl, worldPosition, myId);
		} else if (graphFox2) {
			tickFox2(sl, worldPosition, myId);
		}
		if (gun && !graphDriven && ship != null && phase != FighterAirPhase.NOTCH
				&& horiz(sl, worldPosition) >= GUN_BREAK) {
			// GUN-1: STRAFE flies 55° off the bearing for RCWS turrets; the nose gun needs the nose on the target (graph FIRE_GUN's BFM).
			gunToward(sl, ship, worldPosition);
		}
		drive(sl, ship, worldPosition);
		if (graphDriven && graphKind == DsIntentKind.RTB) {
			com.yourname.radaraddon.deadlystrike.DsRtbWhy.note(sl, myId, ship, roundsLeft, graphBvr ? "bvr" : graphFox2 ? "fox2" : "air");
			if (DsRtbRefresh.begin(sl, myId, worldPosition, ship, graphArgVal)) {
				return;
			}
			phase = FighterAirPhase.DRY;
			move = FighterManeuver.SEPARATE;
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (graphDriven && graphKind != null && graphKind.motion()) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (graphDriven && graphKind != null && graphKind.explicitFire()) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (graphDriven && graphKind == DsIntentKind.HOLD) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (roundsLeft <= 0 && !gun) {
			TacticalOrder dry = TacticalWing.assess(sl, myId, roundsLeft, lastHoriz);
			if (dry == TacticalOrder.DISENGAGE || dry == TacticalOrder.REGROUP) {
				TacticalWing.release(sl, myId);
				if (phase != FighterAirPhase.NOTCH) enterNotch(myId);
			}
			return;
		}
		if (defendLeft > 0) defendLeft--;
		if ((!graphDriven || graphKind == DsIntentKind.DEFEND) && phase != FighterAirPhase.NOTCH
				&& defendLeft <= 0 && hasInbound(sl, worldPosition, myId)) {
			extendLeft = 0;
			tailExtend = false;
			tailLeft = 0;
			farArm = 0;
			lockTicks = 0;
			enterNotch(myId);
		}
		if ((!graphDriven || graphKind == DsIntentKind.DEFEND) && gun && phase != FighterAirPhase.NOTCH
				&& !benchHoldFire(myId)) {
			if (tickCounter % 10 == 0) {
				AABB yard = ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship);
				AiGunStrafe.fire(sl, yard, new Vec3(tx, ty, tz));
			}
			// GUN-1: the strafe above drives RCWS stations only; the nose gun (noxes etc.) fires through the same gate as graph pilots.
			if (ship != null && targetShipId != 0L) {
				double gh = horiz(sl, worldPosition);
				if (gh <= AiNoseGun.FIRE_HORIZ) pulseNoseGun(sl, ship, myId, AiNoseGun.fireDot(gh));
			}
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if ((tailExtend || tailLeft > 0) && phase != FighterAirPhase.NOTCH) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (lowClimb && phase != FighterAirPhase.NOTCH) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (shiftOn && phase != FighterAirPhase.NOTCH) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (clockLeft > 0 && phase != FighterAirPhase.NOTCH) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (extendLeft > 0 && phase != FighterAirPhase.NOTCH) {
			if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
			return;
		}
		if (phase == FighterAirPhase.COMMIT) tickCommit(sl, worldPosition, myId);
		else if (phase == FighterAirPhase.LOCK) tickLock(sl, worldPosition, myId);
		else if (phase == FighterAirPhase.YOYO) tickYoyo(myId);
		else if (phase == FighterAirPhase.CRANK) tickCrank(myId);
		else if (phase == FighterAirPhase.ASSESS) tickAssess(sl, worldPosition, myId);
		else if (phase == FighterAirPhase.NOTCH) tickNotch(sl, worldPosition, myId);
		else phase = FighterAirPhase.COMMIT;
		if ((tickCounter & 3) == 0) pulse(sl, worldPosition, myId);
	}

	private void tickCommit(ServerLevel sl, BlockPos worldPosition, long myId) {
		TacticalOrder tactical = TacticalWing.assess(sl, myId, roundsLeft, lastHoriz);
		if (tactical == TacticalOrder.DISENGAGE || tactical == TacticalOrder.REGROUP) {
			TacticalWing.release(sl, myId);
			if (phase != FighterAirPhase.NOTCH) enterNotch(myId);
			return;
		}
		if (targetShipId == 0L) {
			if (tickCounter % BvrAirPilot.SCAN_INTERVAL != 0) {
				move = FighterManeuver.LEAD;
				cruiseHold(sl, VS2ReflectionHelper.getShipManagingPos(sl, worldPosition), worldPosition, myId, "no-tgt");
				return;
			}
			long id = pick(sl, worldPosition, myId);
			if (id == 0L) {
				move = FighterManeuver.LEAD;
				cruiseHold(sl, VS2ReflectionHelper.getShipManagingPos(sl, worldPosition), worldPosition, myId, "no-tgt");
				return;
			}
			TacticalWing.claim(sl, myId, id);
			adopt(sl, id);
		} else if (tickCounter % BvrAirPilot.SCAN_INTERVAL == 0 && !shiftOn) {
			long smaller = pick(sl, worldPosition, myId);
			if (smaller != 0L && smaller != targetShipId && closerSmall(sl, worldPosition, smaller)
					&& TacticalWing.claim(sl, myId, smaller) != 0L) {
				adopt(sl, smaller);
			}
		}
		if (targetShipId != 0L && tickCounter % BvrAirPilot.SCAN_INTERVAL == 0 && !still(sl, worldPosition, myId)) {
			targetShipId = 0L;
			farArm = 0;
			move = FighterManeuver.LEAD;
			return;
		}
		if (targetShipId == 0L) return;
		if (chainLeft > 0) {
			move = chainMove;
			chainLeft--;
			if (chainLeft == 0 && chainMove == FighterManeuver.IMMELMANN) sign = -sign;
			farArm = 0;
			return;
		}
		if (reenterLeft > 0) {
			reenterLeft--;
			move = FighterManeuver.OFFSET;
			farArm = 0;
			return;
		}
		double horiz = horiz(sl, worldPosition);
		FighterGeometry geo = geometry(sl, worldPosition);
		if (horiz < MISSILE_MIN) {
			farArm = 0;
			move = FighterManeuver.SEPARATE;
			return;
		}
		if (horiz <= CLOSE_RANGE) {
			farArm = 0;
			if (jammed || laneBlocked) {
				move = laneBlocked ? laneMove() : FighterManeuver.LEAD;
				return;
			}
			phase = FighterAirPhase.LOCK;
			lockTicks = 0;
			move = FighterManeuver.PURE;
			return;
		}
		if (horiz > MISSILE_MAX || jammed || laneBlocked) {
			farArm = 0;
			move = laneBlocked ? laneMove() : FighterManeuver.LEAD;
			return;
		}
		if (geo.slow && geo.aspect == FighterGeometry.COLD && !energyDone) {
			energyDone = true;
			energyLeft = 30;
		}
		if (energyLeft > 0) {
			energyLeft--;
			move = FighterManeuver.SEPARATE;
			farArm = 0;
			return;
		}
		if (!geo.slow) energyDone = false;
		if (geo.climbing && geo.aspect != FighterGeometry.HOT) {
			move = FighterManeuver.HIGH_YOYO;
			farArm = 0;
			return;
		}
		if (!immelmannUsed && geo.altDelta > 18.0 && geo.noseDot > 0.5) {
			immelmannUsed = true;
			chainLeft = 20;
			chainMove = FighterManeuver.IMMELMANN;
			move = FighterManeuver.IMMELMANN;
			farArm = 0;
			return;
		}
		int flown = move;
		if (beaming(sl, worldPosition)) {
			farArm = 0;
			if (offsetLeft > 0) {
				offsetLeft--;
				move = FighterManeuver.OFFSET;
				return;
			}
			if (!offsetDone) {
				offsetDone = true;
				offsetLeft = 20;
				move = FighterManeuver.OFFSET;
				return;
			}
			move = FighterManeuver.PURE;
			return;
		}
		offsetDone = false;
		move = FighterManeuver.PURE;
		boolean stable = flown == FighterManeuver.PURE
				&& noseOn(sl, worldPosition)
				&& horiz >= MISSILE_MIN
				&& horiz <= MISSILE_MAX;
		farArm = BvrShotWindow.step(farArm, stable);
		if (farArm < BvrShotWindow.FAR_STABLE) return;
		if (ownRoundFlying(sl, worldPosition, myId)) return;
		if (graphDriven && graphKind != DsIntentKind.ENGAGE) return;
		if (!fireFar(sl, worldPosition)) return;
		farArm = 0;
		if (roundsLeft <= 0) {
			phase = FighterAirPhase.DRY;
			move = FighterManeuver.SEPARATE;
			return;
		}
		postShot(sl, worldPosition, myId, false);
	}

	private void tickLock(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (!still(sl, worldPosition, myId)) {
			phase = FighterAirPhase.COMMIT;
			lockTicks = 0;
			return;
		}
		double horiz = horiz(sl, worldPosition);
		if (horiz > CLOSE_RANGE || horiz < MISSILE_MIN) {
			lockTicks = 0;
			phase = FighterAirPhase.COMMIT;
			move = horiz < MISSILE_MIN ? FighterManeuver.SEPARATE : FighterManeuver.LEAD;
			return;
		}
		if (jammed || laneBlocked) {
			lockTicks = 0;
			move = laneBlocked ? laneMove() : FighterManeuver.LEAD;
			return;
		}
		FighterGeometry geo = geometry(sl, worldPosition);
		boolean onNose = noseOn(sl, worldPosition);
		if (!onNose && horiz >= EXTEND_IN && geo.aspect == FighterGeometry.BEAM && geo.bothSlow) {
			if (tickCounter % 15 == 0) sign = -sign;
			move = FighterManeuver.SCISSOR;
			lockTicks = 0;
			lastNose = geo.noseDot;
			return;
		}
		if (!onNose && geo.noseDot > lastNose && geo.noseDot > 0.2) {
			lastNose = geo.noseDot;
			move = FighterManeuver.LEAD;
			lockTicks = 0;
			return;
		}
		if (!onNose) {
			lastNose = geo.noseDot;
			move = geo.aspect == FighterGeometry.COLD ? FighterManeuver.LAG : FighterManeuver.LEAD;
			lockTicks = 0;
			return;
		}
		lastNose = geo.noseDot;
		int flown = move;
		move = FighterManeuver.PURE;
		boolean stable = flown == FighterManeuver.PURE
				&& horiz <= CLOSE_RANGE
				&& horiz >= MISSILE_MIN;
		lockTicks = BvrShotWindow.step(lockTicks, stable);
		if (lockTicks < LOCK_TICKS) return;
		if (ownRoundFlying(sl, worldPosition, myId)) return;
		if (graphDriven && graphKind != DsIntentKind.ENGAGE) return;
		if (!fireClose(sl, worldPosition)) return;
		if (roundsLeft <= 0) {
			phase = FighterAirPhase.DRY;
			move = FighterManeuver.SEPARATE;
			return;
		}
		postShot(sl, worldPosition, myId, true);
	}

	private void tickYoyo(long myId) {
		if (move != FighterManeuver.IMMELMANN && move != FighterManeuver.HIGH_YOYO && move != FighterManeuver.LOW_YOYO) {
			move = FighterManeuver.HIGH_YOYO;
		}
		if (yoyoLeft > 0) yoyoLeft--;
		if (yoyoLeft > 0) return;
		if (move == FighterManeuver.IMMELMANN) sign = -sign;
		farArm = 0;
		lockTicks = 0;
		phase = FighterAirPhase.ASSESS;
		move = style(myId) == 0 ? FighterManeuver.LEAD : FighterManeuver.LAG;
	}

	private void tickCrank(long myId) {
		int st = style(myId);
		move = st == 1 || gate.weak ? FighterManeuver.CRANK_WIDE : FighterManeuver.CRANK;
		if (crankLeft > 0) crankLeft--;
		if (assessLeft > 0) assessLeft--;
		if (crankLeft > 0) return;
		farArm = 0;
		lockTicks = 0;
		if (fastMerge) {
			fastMerge = false;
			phase = FighterAirPhase.YOYO;
			yoyoLeft = 40;
			move = FighterManeuver.HIGH_YOYO;
			return;
		}
		phase = FighterAirPhase.ASSESS;
	}

	private void tickAssess(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (laneBlocked) {
			move = laneMove();
			if (assessLeft > 0) assessLeft--;
			if (assessLeft <= 0) phase = FighterAirPhase.COMMIT;
			return;
		}
		int st = style(myId);
		FighterGeometry geo = geometry(sl, worldPosition);
		if (st == 1 && geo.slow) move = FighterManeuver.SEPARATE;
		else if (st == 2) move = FighterManeuver.HIGH_YOYO;
		else if (st == 0) move = FighterManeuver.LEAD;
		else move = gate.weak ? FighterManeuver.CRANK_WIDE : FighterManeuver.LAG;
		if (assessLeft > 0) assessLeft--;
		if (assessLeft > 0) return;
		if (!still(sl, worldPosition, myId)) {
			targetShipId = 0L;
		}
		farArm = 0;
		lockTicks = 0;
		phase = FighterAirPhase.COMMIT;
	}

	private void tickNotch(ServerLevel sl, BlockPos worldPosition, long myId) {
		move = FighterManeuver.NOTCH;
		refreshChaff(sl, worldPosition);
		fireChaff(sl);
		if (notchLeft > 0) notchLeft--;
		if (notchLeft > 0) return;
		farArm = 0;
		lockTicks = 0;
		if (hasInbound(sl, worldPosition, myId) && notchFlips < 1) {
			notchFlips++;
			sign = -sign;
			notchLeft = NOTCH_TICKS;
			return;
		}
		if (hasInbound(sl, worldPosition, myId)) {
			notchFlips = 0;
			defendLeft = 40;
			Vec3 own = origin(sl, worldPosition);
			Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
			Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
			if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
			chainLeft = 40;
			if (AiAltitude.low(sl, own, nose)) {
				chainMove = FighterManeuver.CLIMB;
				move = FighterManeuver.CLIMB;
			} else {
				chainMove = FighterManeuver.BEAM;
				move = FighterManeuver.BEAM;
			}
			phase = FighterAirPhase.COMMIT;
			return;
		}
		notchFlips = 0;
		reenterLeft = 20;
		phase = FighterAirPhase.COMMIT;
		move = FighterManeuver.OFFSET;
	}

	private void postShot(ServerLevel sl, BlockPos worldPosition, long myId, boolean close) {
		farArm = 0;
		lockTicks = 0;
		assessLeft = close ? 8 * 20 : gate.coolTicks;
		fastMerge = closure > 1.2 || overshoot;
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		if (AiAltitude.low(sl, own, nose)) {
			phase = FighterAirPhase.COMMIT;
			chainLeft = 40;
			chainMove = FighterManeuver.CLIMB;
			move = FighterManeuver.CLIMB;
			return;
		}
		recover++;
		dryTicks = 0;
		noseDownTicks = 0;
		blockTicks = 0;
		if (own != null && AiAttackShift.roll(sl.getRandom()) && beginShift(sl, own)) return;
		phase = FighterAirPhase.COMMIT;
		move = FighterManeuver.PURE;
	}

	private void enterCrank(long myId) {
		phase = FighterAirPhase.CRANK;
		crankLeft = CRANK_TICKS;
		if (assessLeft <= 0) assessLeft = gate.coolTicks;
		int st = style(myId);
		move = st == 1 || gate.weak ? FighterManeuver.CRANK_WIDE : FighterManeuver.CRANK;
	}

	private void flyBomberGraph(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		extendLeft = 0;
		tailExtend = false;
		tailLeft = 0;
		shiftOn = false;
		clockLeft = 0;
		defendLeft = 0;
		notchLeft = 0;
		if (phase == FighterAirPhase.NOTCH) {
			phase = FighterAirPhase.COMMIT;
		}
		if (graphKind == DsIntentKind.RTB) {
			com.yourname.radaraddon.deadlystrike.DsRtbWhy.note(sl, myId, ship, roundsLeft, "bomber");
			if (DsRtbRefresh.begin(sl, myId, worldPosition, ship, graphArgVal)) {
				return;
			}
			yawToward(sl, ship, worldPosition, false, 48.0, false);
			drive(sl, ship, worldPosition);
			if ((tickCounter & 3) == 0) {
				pulse(sl, worldPosition, myId);
			}
			return;
		}
		if (graphKind == DsIntentKind.HOLD) {
			if (hasAim()) {
				yawToward(sl, ship, worldPosition, true, 48.0, true);
			}
		} else if (graphKind != null && graphKind.motion()) {
			applyGraphMotion(sl, ship, worldPosition, false);
		}
		if (graphKind != null && graphKind.explicitFire()) {
			applyGraphFire(sl, ship, worldPosition, myId);
		}
		drive(sl, ship, worldPosition);
		if ((tickCounter & 3) == 0) {
			pulse(sl, worldPosition, myId);
		}
	}

	private void enterNotch(long myId) {
		phase = FighterAirPhase.NOTCH;
		farArm = 0;
		lockTicks = 0;
		notchLeft = NOTCH_TICKS;
		notchFlips = 0;
		sign = ((int) (myId ^ targetShipId) & 1) == 0 ? 1 : -1;
		move = FighterManeuver.NOTCH;
	}

	/** Weapons hung around this brain, rescanned once a second: refreshGraph runs every tick and each scan walks the nearby block entities. */
	private long frameScanAt = -20L;
	private boolean frameHeliAgm, frameHeli, frameJdam, frameMine, frameArm, frameTorpedo, frameBvr;

	private void scanAirframe(ServerLevel sl, BlockPos worldPosition) {
		long now = sl.getGameTime();
		if (now >= frameScanAt && now - frameScanAt < 20L) return;
		frameScanAt = now;
		frameHeliAgm = DsHeliAirframe.aroundAgm(sl, worldPosition);
		frameHeli = DsHeliAirframe.around(sl, worldPosition);
		frameJdam = DsBomberAirframe.aroundJdam(sl, worldPosition);
		frameMine = DsBomberAirframe.aroundMine(sl, worldPosition);
		frameArm = DsBomberAirframe.aroundArm(sl, worldPosition);
		frameTorpedo = DsBomberAirframe.aroundTorpedo(sl, worldPosition);
		frameBvr = DsNoxesSpar.aroundBvr(sl, worldPosition);
	}

	private void refreshGraph(ServerLevel sl, BlockPos worldPosition, long myId) {
		pressAct = -1; // AGGR-1: set again below (applyPress) only for a campaign noxes fighter on an air target
		DsProgram prog = DsHooks.programOf(myId);
		scanAirframe(sl, worldPosition);
		graphHeliAgm = frameHeliAgm
				|| (prog instanceof DsGraphProgram && DsGraphProgram.looksLikeHeliAgm((DsGraphProgram) prog));
		graphHeli = graphHeliAgm || frameHeli
				|| (prog instanceof DsGraphProgram && DsGraphProgram.looksLikeHeliGun((DsGraphProgram) prog));
		if (!(prog instanceof DsGraphProgram)) {
			if (graphHeli) {
				refreshHeliGhost(sl, worldPosition, myId);
				return;
			}
			graphDriven = false;
			bomberRun = false;
			graphAgm = false;
			graphTorpedo = false;
			graphMine = false;
			graphArm = false;
			graphPgm = false;
			graphFox2 = false;
			graphBvr = false;
			graphHeli = false;
			graphHeliAgm = false;
			graphTailGun = false;
			graphKind = DsIntentKind.ENGAGE;
			graphSteer = false;
			return;
		}
		graphDriven = true;
		Object host = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		String slug = VS2ReflectionHelper.getShipSlug(host);
		graphPgm = DsGraphProgram.looksLikePgm((DsGraphProgram) prog)
				|| DsBomberAirframe.jdamNamed(slug)
				|| frameJdam;
		if (graphPgm && !DsGraphProgram.looksLikePgm((DsGraphProgram) prog)) {
			DsHooks.setProgram(myId, DsGraphProgram.pgmDefault());
			prog = DsHooks.programOf(myId);
		}
		graphMine = !graphPgm && (DsGraphProgram.looksLikeMine((DsGraphProgram) prog)
				|| DsBomberAirframe.mineNamed(slug)
				|| frameMine);
		graphArm = !graphPgm && !graphMine && (DsGraphProgram.looksLikeArm((DsGraphProgram) prog)
				|| DsBomberAirframe.armNamed(slug)
				|| frameArm);
		graphAgm = !graphPgm && !graphMine && !graphArm && DsGraphProgram.looksLikeAgm((DsGraphProgram) prog);
		graphTorpedo = !graphPgm && !graphAgm && !graphMine && !graphArm && (DsGraphProgram.looksLikeTorpedo((DsGraphProgram) prog)
				|| DsBomberAirframe.torpedoNamed(slug)
				|| frameTorpedo);
		graphBvr = DsGraphProgram.looksLikeBvr((DsGraphProgram) prog);
		graphFox2 = !graphBvr && DsGraphProgram.looksLikeFox2((DsGraphProgram) prog);
		if (!graphBvr && frameBvr) {
			DsHooks.setProgram(myId, DsGraphProgram.bvrDefault());
			prog = DsHooks.programOf(myId);
			graphBvr = true;
			graphFox2 = false;
		}
		if (graphHeli) {
			graphAgm = false;
			graphTorpedo = false;
			graphMine = false;
			graphArm = false;
			graphPgm = false;
			graphBvr = false;
			graphFox2 = false;
			if (graphHeliAgm && !heliAgmLoaded) {
				heliAgmLoaded = true;
				heliAgm.reset();
				heliAgmLegacy.reset();
			}
		}
        if (!legacyWeapons) {
        bvrAmmoOn = graphBvr; // Inventory comes from the real mounts, never from a graph preset.
        } else
		if (graphBvr) {
			if (!bvrAmmoOn) {
				bvrAmmoOn = true;
				if (!bvrAmmoLoaded) {
					farLeft = BVR_FAR_ROUNDS;
					foxLeft = BVR_FOX_ROUNDS;
				}
			}
			if (farLeft > BVR_FAR_ROUNDS) {
				farLeft = BVR_FAR_ROUNDS;
			}
			if (foxLeft > BVR_FOX_ROUNDS) {
				foxLeft = BVR_FOX_ROUNDS;
			}
			roundsLeft = farLeft + foxLeft;
		} else if (graphFox2 && roundsLeft > FOX2_ROUNDS) {
			roundsLeft = FOX2_ROUNDS;
		}

		DsGraphNode gun = DsGraphProgram.tailGunNode((DsGraphProgram) prog);
		graphTailGun = gun != null;
		if (gun != null) {
			tailGunRange = gun.argVal > 1.0f ? gun.argVal : 200.0f;
			tailGunBurst = gun.arg0 > 0 ? gun.arg0 : 60;
			tailGunCool = gun.arg1 > 0 ? gun.arg1 : 100;
		}
		bomberRun = graphPgm || graphAgm || graphTorpedo || graphMine || graphArm || (!graphFox2 && !graphBvr && !graphHeli
				&& DsGraphProgram.looksLikeBomber((DsGraphProgram) prog));
		if (graphMine) {
			applyMineLead(sl);
		}
		if (graphArm) {
			refreshArmTarget(sl, worldPosition, myId);
		}
		if (tickCounter % BvrAirPilot.SCAN_INTERVAL == 0) {
			if (graphArm) {
				if (!armRadiating || (!armGround && targetShipId == 0L)) {
					// re-search with the wide RWR cue (refreshArmTarget picks only RWR-localized emitters)
					armGround = false;
					if (targetShipId == -2L) targetShipId = 0L;
					refreshArmTarget(sl, worldPosition, myId);
				}
			} else if (graphDriven && !bomberRun) {
				Vec3 ownPick = origin(sl, worldPosition);
				long cut = DsGunWindow.cutOffHelper(sl, myId, ownPick, sl.getGameTime());
				long id = pickNearestGun(sl, worldPosition, myId);
				if (cut != 0L) {
					id = cut;
				} else {
					long share = DsGunWindow.sharedEnemy(sl, myId, ownPick, sl.getGameTime());
					if (share != 0L) {
						id = share;
					}
				}
				if (id != 0L) {
					if (id != targetShipId) {
						adopt(sl, id);
					}
					if (ownPick != null) {
						DsGunWindow.publish(myId, id, ownPick.x, ownPick.z,
								Math.hypot(tx - ownPick.x, tz - ownPick.z), tx, tz, sl.getGameTime());
					}
				} else {
					targetShipId = 0L;
					DsGunWindow.forget(myId);
				}
			} else if (targetShipId == 0L || !still(sl, worldPosition, myId)) {
				long id = pick(sl, worldPosition, myId);
				if (id != 0L) {
					adopt(sl, id);
				} else {
					targetShipId = 0L;
				}
			}
		}
		DsLoadout load = DsLoadoutScan.of(sl, myId);
		DsEngagePolicy policy = DsPolicyStore.policy(myId);
		Vec3 own = origin(sl, worldPosition);
		double range = Double.POSITIVE_INFINITY;
		if (hasAim() && own != null) {
			range = Math.hypot(tx - own.x, tz - own.z);
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 vel = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
		double speed = vel == null ? 0.0 : vel.length();
		refreshContactKind(sl, myId, speed);
		if ((graphFox2 || graphBvr) && DsContactKind.ship(tgtKind) && DsContactKind.air(foxKindSticky)) {
			tgtKind = foxKindSticky;
		} else {
			foxKindSticky = tgtKind;
		}
		double noseDot = 0.0;
		double altAbove = Double.NaN;
		if (hasAim()) {
			noseDot = ((bomberRun && !graphAgm) || DsContactKind.ship(tgtKind) || graphArm)
					? horizNose(ship, own) : geometry(sl, worldPosition).noseDot;
			if (own != null) {
				altAbove = graphPgm ? own.y : own.y - ty;
			}
		}
		boolean closing = hasAim() && lastGraphRange > 0.0 && range < lastGraphRange - 0.15;
		lastGraphRange = hasAim() ? range : -1.0;
		BvrRadarShot radar = targetShipId == 0L
				? BvrRadarShot.NONE
				: BvrRadarGate.of(sl, origin(sl, worldPosition), targetShipId);
		int wepKind = Math.round(DsGraphProgram.knobOf(prog, DsNodeKind.CFG_WEPKIND, 4.0f));
		int wepClass = Math.round(DsGraphProgram.knobOf(prog, DsNodeKind.CFG_WEPCLASS,
				DsWepClass.ofKind(wepKind)));
		graphSpeedCap = DsGraphProgram.knobOf(prog, DsNodeKind.CFG_SPEED, 48.0f);
		boolean inbound = hasInbound(sl, worldPosition, myId)
				|| DsAirSense.missileInbound(sl, myId, own);
		boolean fcLock = DsAirSense.fcLocked(sl, myId, own);
		graphInbound = inbound;
		graphFcLock = fcLock;
		if (graphAgm) {
			double noseDeg = Math.toDegrees(Math.acos(net.minecraft.util.Mth.clamp(noseDot, -1.0, 1.0)));
			float lockCone = DsGraphProgram.knobOf(prog, DsNodeKind.CFG_LOCK_CONE, 45.0f);
			float lockSec = DsGraphProgram.knobOf(prog, DsNodeKind.CFG_LOCK_SEC, 3.0f);
			float trackCone = DsGraphProgram.knobOf(prog, DsNodeKind.CFG_TRACK_CONE, 75.0f);
			boolean lockRange = !DsAgmLock.releaseOutOfRange(targetShipId, range);
			if (lockRange) {
				DsAgmLock.tick(myId, targetShipId, noseDeg, radar.quality * 100.0f, radar.quality,
						lockCone, lockSec, trackCone);
			} else {
				DsAgmLock.clear(myId);
			}
		} else {
			DsAgmLock.clear(myId);
		}
		Entity missile = DsAirSense.nearestMissile(sl, myId, own);
		double missileX = missile == null ? Double.NaN : missile.getX();
		double missileZ = missile == null ? Double.NaN : missile.getZ();
		double agl = Double.NaN;
		if (own != null) {
			Vec3 noseAgl = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
			if (noseAgl == null && ship != null) {
				noseAgl = VS2ReflectionHelper.getShipForward(ship);
			}
			double nx = noseAgl == null ? 0.0 : noseAgl.x;
			double nz = noseAgl == null ? 1.0 : noseAgl.z;
			agl = own.y - AiAltitude.floorAhead(sl, own.x, own.z, nx, nz, nx, nz);
		}
		DsWorldView view = new DsWorldView(myId, own, targetShipId,
				load.rackCount(), load.ordinanceCount(), policy,
				roundsLeft > 0, inbound,
				Double.isFinite(range) ? range : 0.0, speed, noseDot, closing, roundsLeft, altAbove,
				bomberRun && targetShipId != 0L ? tx : Double.NaN,
				bomberRun && targetShipId != 0L ? tz : Double.NaN,
				radar.rMax, radar.quality * 100.0, sl.getGameTime(), wepClass,
				fcLock, missileX, missileZ, agl);
		DsIntent intent = prog.tick(view);
		DsIntentKind next = intent == null || intent.kind == null ? DsIntentKind.ENGAGE : intent.kind;
		if (next != stickKind) {
			stickKind = next;
			stickDone = false;
			stickHeld = false;
			stickYaw = 0.0;
			stickSpeed = 0.0;
			stickAlt = 0.0;
			graphArg0 = intent == null ? 0 : intent.arg0;
			graphArg1 = intent == null ? 0 : intent.arg1;
			graphArgVal = intent == null ? 0.0f : intent.argVal;
			if (next != DsIntentKind.FIRE_CLOSE
					&& !(graphTorpedo && torpedoInbound)
					&& !(graphArm && (next == DsIntentKind.FIRE_FAR || next == DsIntentKind.SEPARATE))
					&& !(graphMine && bombSalvoLeft > 0)
					&& !(graphPgm && bombSalvoLeft != 0)) {
				bombSalvoLeft = 0;
				bombSalvoCool = 0;
			}
		}
		graphKind = next;
		if (intent != null) {
			graphArg0 = intent.arg0;
			graphArg1 = intent.arg1;
			graphArgVal = intent.argVal;
		}
		if (own != null && Double.isFinite(agl)) {
			seaFloor = own.y - agl;
		}
		if ((graphAgm || graphArm) && hasAim() && Double.isFinite(range)) {
			if (graphArm && bombSalvoLeft < 0 && range > AGM_STAND_OUT) {
				bombSalvoLeft = 0;
			}
			if (graphArm && !armRadiating) {
				graphKind = DsIntentKind.SEPARATE;
			} else if (graphKind == DsIntentKind.FACE && range < AGM_STAND_IN) {
				graphKind = DsIntentKind.SEPARATE;
			} else if (graphKind == DsIntentKind.SEPARATE && range > AGM_STAND_OUT) {
				graphKind = DsIntentKind.FACE;
			} else if ((graphKind == DsIntentKind.FIRE_FAR || graphKind == DsIntentKind.FIRE_CLOSE)
					&& range < AGM_FIRE_MIN) {
				graphKind = DsIntentKind.SEPARATE;
			}
			if (graphArm && armRadiating && range >= AGM_FIRE_MIN && range <= AGM_FIRE_MAX
					&& noseDot >= AGM_FIRE_NOSE) {
				graphKind = DsIntentKind.FIRE_FAR;
			}
		}
		if (graphPgm && hasAim() && Double.isFinite(range) && own != null) {
			if (bombSalvoLeft < 0 && range > PGM_REARM_RANGE) {
				bombSalvoLeft = 0;
			}
			if (bombSalvoLeft >= 0 && range <= PGM_FIRE_MAX && range >= PGM_FIRE_MIN
					&& noseDot >= PGM_FIRE_NOSE && own.y >= PGM_ALT - 70.0) {
				graphKind = DsIntentKind.FIRE_CLOSE;
			}
		}
		// #region agent log
		if ((graphArm || graphMine) && (tickCounter % 20) == 0) {
			try {
				int emit = 0;
				try {
					emit = -1; // debug only: the AI must not read the world emitter table
				} catch (Throwable ignoredEmit) {
				}
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"A\",\"location\":\"FighterAirPilot.refreshGraph\",\"message\":\"state\",\"data\":{\"arm\":"
								+ graphArm + ",\"mine\":" + graphMine + ",\"agm\":" + graphAgm + ",\"wep\":"
								+ wepKind + ",\"rad\":" + armRadiating + ",\"gnd\":" + armGround + ",\"kind\":\""
								+ graphKind + "\",\"r\":" + (Double.isFinite(range) ? Math.round(range) : -1)
								+ ",\"nose\":" + Math.round(noseDot * 100.0) + ",\"tgt\":" + targetShipId
								+ ",\"emit\":" + emit + "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignored) {
			}
		}
		// #endregion
		if (graphTorpedo && targetShipId != 0L && Double.isFinite(range)) {
			boolean spent = bombSalvoLeft < 0;
			if (spent || range < 20.0) {
				torpedoInbound = false;
				bombSalvoLeft = 0;
				graphKind = DsIntentKind.SEPARATE;
			} else if (!torpedoInbound) {
				if (range < TORPEDO_STAND_IN) {
					graphKind = DsIntentKind.SEPARATE;
				} else if (range >= TORPEDO_STAND_OUT) {
					torpedoInbound = true;
					if (graphKind == DsIntentKind.SEPARATE) {
						graphKind = DsIntentKind.FACE;
					}
				} else {
					graphKind = DsIntentKind.SEPARATE;
				}
			}
		}
		wingRole = 0;
		if (graphDriven && !bomberRun && !graphHeli && !graphBvr && targetShipId != 0L && own != null) {
			wingRole = DsGunWindow.tick(sl, myId, own, targetShipId, range, sl.getGameTime());
			if (wingRole == DsGunWindow.PULLING) {
				graphKind = DsIntentKind.SEPARATE;
			} else if (wingRole == DsGunWindow.BREAK_S) {
				graphKind = DsIntentKind.FACE;
			} else if (wingRole == DsGunWindow.COMMIT) {
				if (graphKind == DsIntentKind.SEPARATE) {
					graphKind = DsIntentKind.FACE;
				}
			}
		}
		if (graphHeli) {
			applyHeliEnvelope(sl, range, myId);
		} else {
			applyShipPass(range);
			applyFox2Envelope(range, myId);
			applyBvrEnvelope(range, myId);
			applyPress(sl, ship, own, range, inbound, missileX, missileZ, radar, myId);
		}
		if (tickCounter % 40 == 0) {
			DsTaovTuneApply.apply(sl, myId, (DsGraphProgram) prog);
		}
	}

	private boolean fireFar(ServerLevel sl, BlockPos worldPosition) {
		if (benchHoldFire(shipIdOf(sl, worldPosition))) {
			return false;
		}
		if (graphBvr) {
			return fireBvrFar(sl, worldPosition);
		}
		return launch(sl, worldPosition, false);
	}

	private boolean fireClose(ServerLevel sl, BlockPos worldPosition) {
		if (graphFox2 || graphBvr) {
			return fireFox2(sl, worldPosition);
		}
		return launch(sl, worldPosition, true);
	}

	private boolean fireBvrFar(ServerLevel sl, BlockPos worldPosition) {
		if (farLeft <= 0 || targetShipId == 0L) {
			return false;
		}
		if (foxPass || bvrPass || bvrPassShots >= BVR_FAR_PER_PASS) {
			return false;
		}
		Vec3 own = origin(sl, worldPosition);
		if (own == null) {
			return false;
		}
		double fireRange = Math.hypot(tx - own.x, tz - own.z);
		if (fireRange < BVR_FAR_MIN || fireRange > BVR_FAR_MAX) {
			return false;
		}
		boolean ok = launch(sl, worldPosition, false, false);
		if (ok) {
			roundBusy = true;
			bvrPassShots++;
			if (bvrPassShots >= BVR_FAR_PER_PASS) {
				bvrPass = true;
			}
		}
		return ok;
	}

	private boolean fireFox2(ServerLevel sl, BlockPos worldPosition) {
		int foxAmmo = graphBvr ? foxLeft : roundsLeft;
		if (foxAmmo <= 0 || targetShipId == 0L) {
			return false;
		}
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (own == null || nose == null || nose.lengthSqr() < 1.0e-8) {
			return false;
		}
		double fireRange = Math.hypot(tx - own.x, tz - own.z);
		if (foxPass || foxPassShots >= FOX2_PER_PASS) {
			return false;
		}
		if (fireRange < FOX2_MIN || fireRange > FOX2_MAX) {
			return false;
		}
		Vec3 to = new Vec3(tx, ty, tz).subtract(own);
		if (to.lengthSqr() < 16.0) {
			return false;
		}
		double dot = nose.normalize().dot(to.normalize());
		boolean near = fireRange < FOX2_PREF;
		double needDot = near ? FOX2_NOSE_NEAR : FOX2_NOSE;
		if (dot < needDot) {
			return false;
		}
		if (near) {
			if (foxNearRolled) {
				return false;
			}
			// 只判一次；通过后保持到真正发射（旧版判定在红外捕获预热完成前就用掉，近距几乎不开火）
			if (!foxNearPassed) {
				if (sl.getRandom().nextFloat() > 0.20f) {
					foxNearRolled = true;
					return false;
				}
				foxNearPassed = true;
			}
		}
		double heat = com.yourname.radaraddon.guidance.aam.IrHeatIndex.heatOfShip(sl, targetShipId);
		boolean airTgt = DsContactKind.air(tgtKind);
		if (!airTgt && !com.yourname.radaraddon.guidance.aam.IrHeatIndex.isHot(heat)) {
			return false;
		}
		boolean ok = launch(sl, worldPosition, true, true);
		if (ok) {
			if (near) {
				foxNearRolled = true;
				foxNearPassed = false;
			}
			roundBusy = true;
			foxPassShots++;
			if (foxPassShots >= FOX2_PER_PASS) {
				foxPass = true;
			}
		}
		return ok;
	}

	private void tickFox2(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (DsContactKind.ship(tgtKind) || targetShipId == 0L || roundsLeft <= 0) {
			return;
		}
		if (foxPass || graphKind == DsIntentKind.SEPARATE
				|| graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.RTB
				|| graphKind == DsIntentKind.CHAFF) {
			return;
		}
		double h = horiz(sl, worldPosition);
		if (!Double.isFinite(h) || h < FOX2_MIN || h > FOX2_MAX) {
			return;
		}
		if (ownRoundFlying(sl, worldPosition, myId) && !fox2Ripple()) {
			return;
		}
		fireClose(sl, worldPosition);
	}

	private void tickBvr(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (pressAct >= 0) {
			tickPress(sl, worldPosition, myId);
			return;
		}
		if (DsContactKind.ship(tgtKind) || targetShipId == 0L) {
			return;
		}
		if (graphKind == DsIntentKind.SEPARATE || graphKind == DsIntentKind.RTB
				|| graphKind == DsIntentKind.CHAFF || graphKind == DsIntentKind.HOLD
				|| graphKind == DsIntentKind.FIRE_GUN) {
			return;
		}
		double h = horiz(sl, worldPosition);
		if (!Double.isFinite(h)) {
			return;
		}
		if (farLeft > 0 && h >= BVR_FAR_MIN && h <= BVR_FAR_MAX && !bvrPass
				&& graphKind != DsIntentKind.FIRE_FAR) {
			if (ownRoundFlying(sl, worldPosition, myId) && !bvrRipple()) {
				return;
			}
			fireFar(sl, worldPosition);
			return;
		}
		if (foxLeft > 0 && h >= FOX2_MIN && h <= FOX2_MAX && !foxPass
				&& graphKind != DsIntentKind.FIRE_CLOSE) {
			if (ownRoundFlying(sl, worldPosition, myId) && !fox2Ripple()) {
				return;
			}
			fireClose(sl, worldPosition);
		}
	}

	private boolean launch(ServerLevel sl, BlockPos worldPosition, boolean close) {
		return launch(sl, worldPosition, close, false);
	}

	private boolean launch(ServerLevel sl, BlockPos worldPosition, boolean close, boolean fox2) {
		if (benchHoldFire(shipIdOf(sl, worldPosition))) {
			return false;
		}
		if (graphBvr) {
			if (close ? foxLeft <= 0 : farLeft <= 0) {
				return false;
			}
		} else if (roundsLeft <= 0) {
			return false;
		}
		Vec3 radarPos = origin(sl, worldPosition);
		Vec3 targetPos = new Vec3(tx, ty, tz);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
        if (legacyWeapons) return launchLegacy(sl, worldPosition, close, fox2, radarPos, targetPos, ship, nose);
        if (!fox2 && !BvrShotWindow.noseOn(radarPos, nose, targetPos)) return false;
        if (!AiMissilePath.clear(sl, radarPos, targetPos)) {
            farArm = 0; lockTicks = 0; move = FighterManeuver.CLIMB; return false;
        }
        if (!DsFireGate.tryAirRackExact(sl, worldPosition, targetShipId, close || fox2)) return false;
        refreshPhysicalStock(sl, shipIdOf(sl, worldPosition));
        dryTicks = 0; noseDownTicks = 0;
        return true;
    }

	/** Non-campaign virtual ammunition: FOX-2 now requires thermal capture before its own missile is spawned. */
	private boolean launchLegacy(ServerLevel sl, BlockPos worldPosition, boolean close, boolean fox2,
			Vec3 radarPos, Vec3 targetPos, Object ship, Vec3 nose) {
		boolean guided = fox2 || (graphBvr && !close);
		if (!fox2 && !BvrShotWindow.noseOn(radarPos, nose, targetPos)) return false;
		if (!AiMissilePath.clear(sl, radarPos, targetPos)) {
			farArm = 0;
			lockTicks = 0;
			move = FighterManeuver.CLIMB;
			return false;
		}
		if (!guided && DsFireGate.tryAirRack(sl, worldPosition, targetShipId, close)) {
			spendRound(close);
			dryTicks = 0;
			noseDownTicks = 0;
			return true;
		}
		ResourceLocation id = close ? BvrAirShot.CLOSE : BvrAirShot.FAR;
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
		if (type == null) return false;
		Entity missile = type.create(sl);
		if (missile == null) return false;
		Vec3 dir;
		if (fox2 && nose != null && nose.lengthSqr() > 1.0e-8) {
			dir = nose.normalize();
		} else {
			dir = BvrShotWindow.launchDir(radarPos, targetPos);
		}
		if (dir == null || dir.lengthSqr() < 1.0e-8) {
			dir = BvrShotWindow.launchDir(radarPos, targetPos);
		} else {
			dir = dir.normalize();
		}
		missile.setPos(radarPos.add(dir.scale(6.0)));
		missile.setDeltaMovement(dir.scale(3.0));
		BvrShotWindow.lookAlong(missile, dir);
		CompoundTag nbt = missile.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
		if (targetShipId != 0L) {
			nbt.putLong("ai_target_ship", targetShipId);
			nbt.putLong("target_ship", targetShipId);
		}
		if (!close) {
			nbt.putInt("ai_missile_mode", AiMissileKind.FAR2.id());
			AamKind.ARH_FOX3_FAR.tag(missile);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, BvrAirShot.he(id));
		} else {
			AamKind.IR_FOX2.tag(missile);
			nbt.putBoolean(BvrBioBurst.TAG, true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, 0.0F);
		}
		nbt.putString("radaraddon_guidance", "PROPORTIONAL");
		if (guided) {
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("radaraddon_owns_steering", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", true);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
			nbt.putInt(BreadMissileVsSafety.NBT_ARM_TICKS, fox2 ? 8 : 12);
		} else {
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", false);
		}
		nbt.putDouble("target_x", targetPos.x);
		nbt.putDouble("target_y", targetPos.y);
		nbt.putDouble("target_z", targetPos.z);
		nbt.putDouble("x_target", targetPos.x);
		nbt.putDouble("y_target", targetPos.y);
		nbt.putDouble("z_target", targetPos.z);
		RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, worldPosition);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		String guide = close ? DsLearnGuide.IR : (guided ? DsLearnGuide.ARH : DsLearnGuide.GPS);
		DsLearnLease lease = learnLease(sl, myId);
		long shot = DsLearnGuide.reserve(lease, sl.getGameTime(), guide, Math.max(0L, targetShipId), "fighter-aam", myId, radarPos.distanceTo(targetPos));
		if (close) {
			com.yourname.radaraddon.guidance.ir.AiIrGuidance.arm(missile, targetShipId);
			nbt.putLong(com.yourname.radaraddon.guidance.aam.IrLaunchCueService.NBT_SHOT,
					com.yourname.radaraddon.guidance.aam.IrLaunchCueService.nextShot());
		}
		boolean added = sl.addFreshEntity(missile);
		if (!added) {
			DsLearnGuide.abandon(shot);
			return false;
		}
		if (shot > 0L && DsLearnGuide.confirm(shot, missile.getUUID())) {
			com.yourname.radaraddon.deadlystrike.DsLearnHits.stamp(missile, shot);
		}
		if (guided && !close && targetShipId != 0L) {
			var owned = DsLearnTrace.of(lease);
			int generation = owned == null ? 0 : owned.generation;
			if (shot <= 0L || DsLearnGuide.support(shot, guide, Math.max(0L, targetShipId), myId, generation, sl.getGameTime())) {
				MissileGuidanceSystem.register(missile, targetShipId);
			}
			nbt.putLong("ai_target_ship", targetShipId);
			nbt.putLong("target_ship", targetShipId);
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("radaraddon_owns_steering", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", true);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
		}
		// #region agent log
		try {
			long now = System.currentTimeMillis();
			String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"G1\",\"location\":\"FighterAirPilot.launch\",\"message\":\"shot\",\"data\":{\"id\":\""
					+ missile.getUUID() + "\",\"fox2\":" + fox2 + ",\"close\":" + close
					+ ",\"guided\":" + guided + ",\"sid\":" + targetShipId + ",\"reg\":"
					+ (guided && targetShipId != 0L) + "},\"timestamp\":" + now
					+ ",\"runId\":\"fox-guide\"}\n";
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.write(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
		// #endregion
		spendRound(close);
		dryTicks = 0;
		noseDownTicks = 0;
		return true;
	}

	private void spendRound(boolean close) {
		if (graphBvr) {
			if (close) {
				foxLeft = Math.max(0, foxLeft - 1);
			} else {
				farLeft = Math.max(0, farLeft - 1);
			}
			roundsLeft = farLeft + foxLeft;
			return;
		}
		roundsLeft--;
	}

	private int heliAgmAmmo(ServerLevel sl, long myId) {
		return legacyWeapons ? heliAgmLegacy.ammo() : heliAgm.ammo(sl, myId);
	}

	private void weaponsVirtual(boolean on) {
		legacyWeapons = on;
		noseGun.virtual(on);
		tailGun.virtual(on);
	}

	private static final long MOUNT_RECHECK_TICKS = 100L;
	private Object mountShip;
	private long mountAt = Long.MIN_VALUE;
	private boolean mountCached;

	/** DsMountedGuns.guns scans the hull's block entities; asked every tick, refreshed every 100. */
	private boolean mountedGuns(ServerLevel sl, Object ship) {
		long now = sl.getGameTime();
		if (ship != mountShip || now < mountAt || now - mountAt >= MOUNT_RECHECK_TICKS) {
			mountCached = ship != null && com.yourname.radaraddon.deadlystrike.DsMountedGuns.guns(sl, ship) > 0;
			mountShip = ship;
			mountAt = now;
		}
		return mountCached;
	}

	private void refreshPhysicalStock(ServerLevel level, long host) {
        int far = 0, close = 0, agm = 0, pgm = 0, arm = 0, torpedo = 0, mine = 0;
        for (var slot : com.yourname.radaraddon.deadlystrike.DsLoadoutScan.of(level, host).slots) {
            if (!slot.loaded || slot.ammunition <= 0) continue;
            int count = slot.ammunition;
            if (slot.farAam()) far += count;
            if (slot.closeAam()) close += count;
            if (slot.agm() || slot.rackKind == 0 || slot.rackKind == 1) agm += count;
            if (slot.pgm()) pgm += count;
            if (slot.arm()) arm += count;
            if (slot.torpedo()) torpedo += count;
            if (slot.airMine() || slot.mineRail()) mine += count;
        }
        farLeft = far; foxLeft = close;
        roundsLeft = graphAgm || graphHeliAgm ? agm : graphPgm ? pgm : graphArm ? arm
                : graphTorpedo ? torpedo : graphMine ? mine : graphFox2 ? close : far + close;
    }

	private void drive(ServerLevel sl, Object ship, BlockPos worldPosition) {
		if (graphSteer) {
			if (graphHeliYaw) {
				TaovAirFlightBridge.tickHoverYaw(sl, ship, graphYawOmega);
				graphHeliYaw = false;
			} else {
				driveLegacyFlight(sl, ship, worldPosition, graphDx, graphDy, graphDz, graphSpd);
			}
			graphSteer = false;
			return;
		}
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		Vec3 vel = Vec3.ZERO;
		if (targetShipId != 0L) {
			var opt = VsShipCache.get(sl, targetShipId);
			if (opt.isPresent() && opt.get().vel() != null) vel = opt.get().vel();
		}
		double floor = AiAltitude.floorAhead(sl, own.x, own.z,
				nose == null ? 0.0 : nose.x, nose == null ? 1.0 : nose.z,
				nose == null ? 0.0 : nose.x, nose == null ? 1.0 : nose.z);
		Vec3 tgt = targetShipId == 0L ? null : new Vec3(tx, ty, tz);
		int fly = move;
		Vec3 aimVel = vel;
		if (shiftOn && horiz(sl, worldPosition) > GUN_RANGE) {
			tgt = new Vec3(shiftX, shiftY, shiftZ);
			fly = FighterManeuver.PURE;
			aimVel = Vec3.ZERO;
		}
		Vec3 dir = FighterManeuver.aim(sl, own, nose, tgt, aimVel, fly, sign, floor, laneDeg);
		driveLegacyFlight(sl, ship, worldPosition, dir.x, dir.y, dir.z, FighterManeuver.speed(move));
	}

	/** Automatic air-to-air flight only. Helicopters, bombers and explicit SPEED graph actions keep their semantics. */
	private void driveLegacyFlight(ServerLevel sl, Object ship, BlockPos worldPosition,
			double dx, double dy, double dz, double legacySpeed) {
		long id = VsPhysics.shipId(ship);
		if (!acmEligible(sl, worldPosition, id) || graphKind == DsIntentKind.SPEED || legacySpeed <= 12.0) {
			TaovAirFlightBridge.tickTakeover(sl, ship, dx, dy, dz, legacySpeed);
			return;
		}
		double throttle = FighterCombatEnvelope.legacyManeuverSpeed(legacySpeed);
		Vec3 own = VsPhysics.worldPos(ship);
		Vec3 velocity = VsPhysics.linearVelocity(ship);
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) nose = VS2ReflectionHelper.getShipForward(ship);
		if (nose == null || own == null) return;
		// A straight pursuit of a fast target must not retain the old cruising throttle.
		if (targetShipId != 0L && (move == FighterManeuver.PURE || move == FighterManeuver.LEAD
				|| move == FighterManeuver.LAG) && own.distanceToSqr(new Vec3(tx, ty, tz)) > 1500.0 * 1500.0) {
			var target = VsShipCache.get(sl, targetShipId);
			if (target.isPresent() && target.get().vel() != null) {
				throttle = Math.max(throttle, FighterCombatEnvelope
						.interceptSpeed(target.get().vel().length()));
			}
		}
		AcmCommand shaped = legacyFlightEnvelope.command(sl.getGameTime(),
				new AcmVec(nose.x, nose.y, nose.z),
				new AcmVec(dx, dy, dz), velocity.length(), throttle);
		TaovAirFlightBridge.tickTakeover(sl, ship, shaped.dx, shaped.dy, shaped.dz, AcmUnits.toTaovSpeed(shaped.speed));
	}

	private void applyGraphMotion(ServerLevel sl, Object ship, BlockPos worldPosition, boolean lowClimb) {
		graphSteer = false;
		graphHeliYaw = false;
		if (graphHeli) {
			steerHeli(sl, ship, worldPosition);
			return;
		}
		if (pressAct == CampaignFighterPress.ACT_EVADE) {
			steerPressEvade(sl, ship, worldPosition);
			return;
		}
		if (graphKind == DsIntentKind.WAIT || graphKind == DsIntentKind.CHAFF) {
			steerDefendLine(sl, ship, worldPosition);
			if (graphInbound) {
				dumpDecoys(sl, ship, worldPosition);
			}
			return;
		}
		if (wingRole == DsGunWindow.BREAK_S) {
			long sid = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
			double ax = DsGunWindow.aimX(sid);
			double az = DsGunWindow.aimZ(sid);
			if (Double.isFinite(ax) && Double.isFinite(az)) {
				double ox = tx;
				double oz = tz;
				tx = ax;
				tz = az;
				gunToward(sl, ship, worldPosition);
				tx = ox;
				tz = oz;
				return;
			}
		}
		if (graphKind == DsIntentKind.FACE || (bomberRun && graphKind == DsIntentKind.CLIMB)) {
			if (graphTorpedo) {
				yawToward(sl, ship, worldPosition, true, 32.0, false);
			} else if (bomberRun) {
				yawToward(sl, ship, worldPosition, true, 48.0, true);
			} else if (DsContactKind.ship(tgtKind)) {
				shipStrafe(sl, ship, worldPosition, true, 48.0);
			} else {
				gunToward(sl, ship, worldPosition);
			}
			return;
		}
		if (graphKind == DsIntentKind.SEPARATE) {
			if (graphTorpedo) {
				yawToward(sl, ship, worldPosition, false, 32.0, false);
			} else if (bomberRun) {
				yawToward(sl, ship, worldPosition, false, 52.0, true);
			} else if (DsContactKind.ship(tgtKind)) {
				shipStrafe(sl, ship, worldPosition, false, 52.0);
			} else {
				gunExtend(sl, ship, worldPosition);
			}
			return;
		}
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		Vec3 vel = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
		double curSpd = vel == null ? 40.0 : Math.max(8.0, vel.length());
		double yaw = Math.toDegrees(Math.atan2(nose.x, nose.z));
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
		if (graphKind == DsIntentKind.TURN) {
			double cap = graphArgVal > 1.0f ? graphArgVal : (graphArg0 == 3 ? 45.0 : 90.0);
			if (graphArg0 == 2) {
				long sid = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
				stickYaw = DsAirSense.notchHeadingDeg(sl, sid, own, yaw, Math.max(5.0, cap));
				stickHeld = true;
				if (graphInbound) {
					dumpDecoys(sl, ship, worldPosition);
				}
			} else if (graphArg0 == 3) {
				crankSide = DsAirSense.crankSide(own, yaw, tx, tz, cap, crankSide);
				stickYaw = DsAirSense.crankHeadingDeg(own, yaw, tx, tz, cap, crankSide);
				stickHeld = true;
			} else if (!stickHeld) {
				stickHeld = true;
				stickYaw = yaw + (graphArg0 < 0 ? -1.0 : 1.0) * Math.max(5.0, cap);
				stickDone = false;
			}
			double diff = wrapDeg(stickYaw - yaw);
			boolean holdLine = graphArg0 == 2 || graphArg0 == 3;
			if (!holdLine && (Math.abs(diff) < 8.0 || stickDone)) {
				stickDone = true;
				steerAlong(nose, steerPitch(own.y, floor, bomberPitch(own.y)),
						FighterManeuver.speed(FighterManeuver.PURE));
				return;
			}
			double yawStep = 6.0;
			if (bomberRun) {
				DsProgram graph = DsHooks.programOf(ship == null ? 0L : VS2ReflectionHelper.getShipId(ship));
				yawStep = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_YAW_RATE, 5.0f);
				if (!(yawStep > 0.2) || !Double.isFinite(yawStep)) {
					yawStep = 5.0;
				}
			}
			double step = Math.copySign(Math.min(yawStep, Math.abs(diff)), diff);
			double next = yaw + step;
			double rad = Math.toRadians(next);
			steerAlong(new Vec3(Math.sin(rad), 0.0, Math.cos(rad)),
					steerPitch(own.y, floor, bomberPitch(own.y)),
					FighterManeuver.speed(graphArg0 == 3 ? FighterManeuver.CRANK : FighterManeuver.BEAM));
			return;
		}
		if (graphKind == DsIntentKind.SPEED) {
			if (!stickHeld) {
				stickHeld = true;
				stickSpeed = curSpd;
				stickDone = false;
			}
			double accel = graphArgVal > 0.2f ? graphArgVal : 8.0;
			if (accel >= 24.0) {
				accel = 8.0;
			}
			double cap = graphSpeedCap > 8.0 ? graphSpeedCap : 48.0;
			double taxi = 4.0;
			if (graphArg0 > 0) {
				stickSpeed = Math.min(cap, stickSpeed + accel / 20.0);
				if (stickSpeed >= cap - 0.4) {
					stickDone = true;
					stickSpeed = cap;
				}
			} else {
				stickSpeed = Math.max(taxi, stickSpeed - accel / 20.0);
				if (stickSpeed <= taxi + 0.4) {
					stickDone = true;
					stickSpeed = taxi;
				}
			}
			steerAlong(nose, steerPitch(own.y, floor, 0.0), stickSpeed);
			return;
		}
		if (graphKind == DsIntentKind.CLIMB || graphKind == DsIntentKind.DIVE) {
			if (lowClimb && graphKind == DsIntentKind.DIVE && graphArg0 <= 0 && !graphTorpedo) {
				move = FighterManeuver.CLIMB;
				return;
			}
			boolean relative = graphArg0 > 0;
			double minAgl = graphTorpedo ? 8.0
					: (relative ? Math.max(1.0, graphArg0) : AiAltitude.PERCH);
			if (graphPgm && !relative) {
				stickHeld = true;
				stickAlt = graphArgVal > 1.0f ? graphArgVal : 350.0;
			} else if (bomberRun && targetShipId != 0L && graphArgVal > 1.0f && !relative) {
				stickHeld = true;
				stickAlt = graphTorpedo ? waterLine() + graphArgVal : ty + graphArgVal;
			} else if (!stickHeld) {
				stickHeld = true;
				if (relative) {
					double delta = Math.max(1.0, graphArgVal);
					stickAlt = graphKind == DsIntentKind.CLIMB ? own.y + delta : own.y - delta;
				} else if (graphArgVal > 1.0f) {
					stickAlt = graphArgVal;
				} else if (graphKind == DsIntentKind.CLIMB) {
					stickAlt = own.y + 40.0;
				} else {
					stickAlt = own.y - 16.0;
				}
				stickDone = false;
			}
			if (stickAlt < floor + minAgl) {
				stickAlt = floor + minAgl;
			}
			double dy;
			if (relative) {
				int hold = graphArg1 > 4 ? graphArg1 : 80;
				double delta = Math.max(1.0, graphArgVal);
				double per = delta / (double) hold;
				if (per > 0.28) {
					per = 0.28;
				}
				if (per < 0.035) {
					per = 0.035;
				}
				dy = graphKind == DsIntentKind.CLIMB ? per : -per;
				if (own.y < floor + minAgl) {
					dy = Math.max(dy, 0.22);
				}
			} else {
				dy = (stickAlt - own.y) * 0.045;
				if (graphKind == DsIntentKind.CLIMB && dy < 0.22) {
					dy = 0.28;
				}
				dy = steerPitch(own.y, floor, dy);
			}
			if (Math.abs(own.y - stickAlt) < 4.0) {
				stickDone = true;
			}
			double spd = graphKind == DsIntentKind.CLIMB
					? FighterManeuver.speed(FighterManeuver.CLIMB)
					: FighterManeuver.speed(FighterManeuver.SEPARATE);
			steerAlong(nose, dy, spd);
			if (graphInbound) {
				dumpDecoys(sl, ship, worldPosition);
			}
			return;
		}
	}

	private void steerAlong(Vec3 nose, double dy, double speed) {
		graphHeliYaw = false;
		double nx = nose.x;
		double nz = nose.z;
		double nh = Math.hypot(nx, nz);
		if (nh < 1.0e-5) {
			nx = 0.0;
			nz = 1.0;
		} else {
			nx /= nh;
			nz /= nh;
		}
		graphDx = nx;
		graphDy = dy;
		graphDz = nz;
		graphSpd = speed;
		graphSteer = true;
	}

	private void steerHoverYaw(double yawOmega) {
		graphHeliYaw = true;
		graphYawOmega = yawOmega;
		graphDx = 0.0;
		graphDy = 0.0;
		graphDz = 1.0;
		graphSpd = 0.0;
		graphSteer = true;
	}

	private void steerDefendLine(ServerLevel sl, Object ship, BlockPos worldPosition) {
		if (graphInbound) {
			steerClockLine(sl, ship, worldPosition, 2, 90.0);
			return;
		}
		if (graphFcLock && targetShipId != 0L) {
			steerClockLine(sl, ship, worldPosition, 3, graphArgVal > 1.0f ? graphArgVal : 45.0);
			return;
		}
		if (targetShipId != 0L) {
			if (bomberRun) {
				yawToward(sl, ship, worldPosition, true, 48.0, true);
			} else {
				levelToward(sl, ship, worldPosition, true, 48.0);
			}
			return;
		}
		keepLevelRun(sl, ship, worldPosition);
	}

	private void steerClockLine(ServerLevel sl, Object ship, BlockPos worldPosition, int mode, double offsetDeg) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double yaw = Math.toDegrees(Math.atan2(nose.x, nose.z));
		double want;
		if (mode == 2) {
			long sid = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
			want = DsAirSense.notchHeadingDeg(sl, sid, own, yaw, Math.max(5.0, offsetDeg));
		} else {
			crankSide = DsAirSense.crankSide(own, yaw, tx, tz, offsetDeg, crankSide);
			want = DsAirSense.crankHeadingDeg(own, yaw, tx, tz, offsetDeg, crankSide);
		}
		double diff = wrapDeg(want - yaw);
		double yawStep = bomberRun ? 5.0 : 6.0;
		if (bomberRun) {
			DsProgram graph = DsHooks.programOf(ship == null ? 0L : VS2ReflectionHelper.getShipId(ship));
			yawStep = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_YAW_RATE, 5.0f);
			if (!(yawStep > 0.2) || !Double.isFinite(yawStep)) {
				yawStep = 5.0;
			}
		}
		double step = Math.copySign(Math.min(yawStep, Math.abs(diff)), diff);
		double rad = Math.toRadians(yaw + step);
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
		steerAlong(new Vec3(Math.sin(rad), 0.0, Math.cos(rad)),
				steerPitch(own.y, floor, bomberPitch(own.y)),
				FighterManeuver.speed(mode == 3 ? FighterManeuver.CRANK : FighterManeuver.BEAM));
	}

	private void dumpDecoys(ServerLevel sl, Object ship, BlockPos worldPosition) {
		if (legacyWeapons) {
			dumpChaffLegacy(sl, ship, worldPosition);
		} else {
			dumpChaff(sl, ship, worldPosition);
		}
	}

	private void dumpChaff(ServerLevel sl, Object ship, BlockPos worldPosition) {
        dumpRackDecoys(sl, worldPosition);
	}

	/** Before 10-18 (8eb16ce7^ dumpChaff, verbatim): the ship's dispensers, else the AI's own decoy cloud. */
	private void dumpChaffLegacy(ServerLevel sl, Object ship, BlockPos worldPosition) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (chaffLeft <= 0) {
			return;
		}
		long now = sl.getGameTime();
		if (now - lastChaffFireTick < 8L) {
			return;
		}
		chaffScanLeft = 0;
		refreshChaff(sl, worldPosition);
		int used = 0;
		for (BlockPos p : chaffPos) {
			if (used >= chaffLeft) {
				break;
			}
			if (CountermeasureLauncherOps.tryFireCommanded(sl, p)) {
				used++;
			}
		}
		if (used == 0) {
			int n = Math.min(4, chaffLeft);
			if (spawnFallbackChaff(sl, ship, worldPosition, n)) {
				used = n;
			}
		}
		if (used <= 0) {
			return;
		}
		chaffLeft = Math.max(0, chaffLeft - used);
		lastChaffFireTick = now;
	}

	private boolean spawnFallbackChaff(ServerLevel sl, Object ship, BlockPos worldPosition, int n) {
		Vec3 own = origin(sl, worldPosition);
		if (own == null) {
			return false;
		}
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double nh = Math.hypot(nose.x, nose.z);
		double nx = nh < 1.0e-4 ? 0.0 : nose.x / nh;
		double nz = nh < 1.0e-4 ? 1.0 : nose.z / nh;
		Vec3 right = new Vec3(-nz, 0.0, nx);
		Vec3 sv = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
		if (sv == null) {
			sv = Vec3.ZERO;
		}
		long sid = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		int shots = n < 1 ? 1 : (n > 4 ? 4 : n);
		for (int i = 0; i < shots; i++) {
			double side = i < 2 ? -1.0 : 1.0;
			double lat = side * (3.5 + (i % 2) * 2.2);
			Vec3 at = own.add(right.scale(lat)).add(-nx * 1.6, 0.4 + (i % 2) * 0.6, -nz * 1.6);
			Vec3 kick = right.scale(side * 2.4).add(-nx * 0.5, 1.1, -nz * 0.5);
			Vec3 vel = sv.scale(1.0 / 20.0).add(DecoyCloudIndex.shootVel(sl, kick, 2.4f, 6.0f));
			DecoyCloudIndex.spawn(sl, at, vel, CountermeasureCloud.TYPE_BOTH, sid);
			sl.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 3, 0.4, 0.3, 0.4, 0.08);
			sl.sendParticles(MianbaosModernwarfareModParticleTypes.SPARK.get(),
					at.x, at.y, at.z, 2, 0.3, 0.3, 0.3, 0.12);
		}
		sl.playSound(null, own.x, own.y, own.z,
				MianbaosModernwarfareModSounds.COUNTERMEASURE_LAUNCHER.get(),
				SoundSource.BLOCKS, 4.5F, 0.85F);
		return true;
	}

	private void keepLevelRun(ServerLevel sl, Object ship, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
		steerAlong(nose, steerPitch(own.y, floor, bomberPitch(own.y)), 48.0);
	}

	/** 拉机头打提前量：瞄准点 = 目标 + 目标速度 × 飞行秒。炮弹沿机头直飞、不继承本机速度。 */
	private void gunToward(ServerLevel sl, Object ship, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		if (own != null && !liveCombatAlt(own)) {
			keepLevelRun(sl, ship, worldPosition);
			return;
		}
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double ax = tx;
		double ay = ty;
		double az = tz;
		double tSec = 0.0;
		double ovx = 0.0;
		double ovz = 0.0;
		double tvx = 0.0;
		double tvy = 0.0;
		double tvz = 0.0;
		Vec3 tv = Vec3.ZERO;
		int tactic = DsGunBfm.LEAD;
		int aspect = FighterGeometry.BEAM;
		double noseDotNow = 0.0;
		if (own != null && targetShipId != 0L) {
			Object him = VS2ReflectionHelper.getShipById(sl, targetShipId);
			Vec3 live = him == null ? null : VS2ReflectionHelper.getRawPositionInWorld(him);
			if (live != null && liveCombatAlt(live)) {
				tx = live.x;
				ty = live.y;
				tz = live.z;
				ax = tx;
				ay = ty;
				az = tz;
			}
			Vec3 ov = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
			if (ov == null) {
				ov = Vec3.ZERO;
			}
			ovx = ov.x;
			ovz = ov.z;
			Vec3 liveTv = him == null ? null : VS2ReflectionHelper.getShipVelocity(him);
			if (liveTv != null) {
				tv = liveTv;
			} else {
				var opt = VsShipCache.get(sl, targetShipId);
				if (opt.isPresent() && opt.get().vel() != null) {
					tv = opt.get().vel();
				}
			}
			tvx = tv.x;
			tvy = tv.y;
			tvz = tv.z;
			FighterGeometry geo = geometry(sl, worldPosition);
			aspect = geo.aspect;
			noseDotNow = geo.noseDot;
			double rangeH = Math.hypot(tx - own.x, tz - own.z);
			double floor0 = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
			double agl = own.y - floor0;
			boolean opening = lastGunRange > 0.0 && rangeH > lastGunRange + 1.2 && rangeH < 110.0;
			boolean circling = rangeH > 55.0 && rangeH < 130.0
					&& Math.abs(geo.noseDot) < 0.40 && Math.abs(geo.altDelta) < 14.0 && !opening;
			if (gunTacticLeft > 0) {
				gunTacticLeft--;
			}
			tactic = DsGunBfm.pick(rangeH, geo.aspect, geo.noseDot, geo.altDelta,
					opening, circling, agl, sign, gunTactic, gunTacticLeft);
			if (graphKind == DsIntentKind.FIRE_GUN && tactic != DsGunBfm.YOYO) {
				tactic = DsGunBfm.LEAD;
			}
			if (tactic != gunTactic) {
				gunTactic = tactic;
				gunTacticLeft = DsGunBfm.sticky(tactic) ? 12 : 4;
			}
			lastGunRange = rangeH;
			if (tactic == DsGunBfm.LAG) {
				ax = tx - tv.x * 0.8;
				ay = ty;
				az = tz - tv.z * 0.8;
			} else if (tactic == DsGunBfm.YOYO) {
				ax = tx - tv.x * 0.4;
				ay = Math.min(ty + 18.0, floor0 + AiAltitude.PERCH + 48.0);
				az = tz - tv.z * 0.4;
			} else if (tactic == DsGunBfm.BREAK || tactic == DsGunBfm.REVERSE) {
				ax = tx;
				ay = ty;
				az = tz;
			} else if (tactic == DsGunBfm.PURE) {
				ax = tx;
				ay = ty;
				az = tz;
			} else if (tactic == DsGunBfm.LOW) {
				ax = tx + tv.x * 0.5;
				ay = ty - 8.0;
				az = tz + tv.z * 0.5;
			} else if (tactic == DsGunBfm.OFFSET) {
				double lx = tx - own.x;
				double lz = tz - own.z;
				ax = tx - lz * 0.22 * sign;
				ay = ty;
				az = tz + lx * 0.22 * sign;
			}
			if (graphKind == DsIntentKind.FIRE_GUN || tactic == DsGunBfm.LEAD) {
				Vec3 pip = AiNoseGun.intercept(own, new Vec3(tx, ty, tz), tv);
				ax = pip.x;
				ay = pip.y;
				az = pip.z;
				tSec = AiNoseGun.tofSec(own, pip);
			}
			double floorAim = floor0 + 8.0;
			if (ay < floorAim) {
				ay = floorAim;
			}
		}
		gunAimX = ax;
		gunAimY = ay;
		gunAimZ = az;
		double hx = nose.x;
		double hz = nose.z;
		if (own != null && targetShipId != 0L) {
			hx = ax - own.x;
			hz = az - own.z;
			if (Math.hypot(hx, hz) < 8.0) {
				hx = -nose.z;
				hz = nose.x;
				if (Math.hypot(hx, hz) < 1.0e-4) {
					hx = 1.0;
					hz = 0.0;
				}
			}
		}
		double want = Math.toDegrees(Math.atan2(hx, hz));
		double cur = Math.toDegrees(Math.atan2(nose.x, nose.z));
		double diff = wrapDeg(want - cur);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		DsProgram graph = DsHooks.programOf(myId);
		double mil = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_SPEED, 52.0f);
		if (!(mil > 0.0) || !Double.isFinite(mil)) {
			mil = 52.0;
		}
		double rangeHNow = own == null ? 0.0 : Math.hypot(tx - own.x, tz - own.z);
		double aglNow = 80.0;
		if (own != null) {
			double fl0 = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
			aglNow = own.y - fl0;
		}
		gunPower = DsGunEnergy.pick(tactic, rangeHNow, noseDotNow, gunEnergy, aglNow);
		if (gunPower == DsGunEnergy.IDLE) {
			idleStreak++;
		} else {
			idleStreak = 0;
		}
		gunEnergy = DsGunEnergy.tick(gunEnergy, gunPower, idleStreak);
		double turn = DsGunEnergy.turnMul(gunPower, gunEnergy);
		Vec3 blended = DsGunEnergy.blendHeading(nose, hx, hz, turn);
		hx = blended.x;
		hz = blended.z;
		diff = wrapDeg(Math.toDegrees(Math.atan2(hx, hz)) - cur);
		double speed = mil * DsGunEnergy.speedMul(gunPower, gunEnergy);
		Vec3 dir = new Vec3(hx, 0.0, hz);
		if (own == null) {
			steerAlong(dir, 0.0, speed);
			return;
		}
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, dir.x, dir.z, nose.x, nose.z);
		double minY = floor + AiAltitude.PERCH;
		if (own.y < minY + 16.0 && gunPower == DsGunEnergy.IDLE) {
			gunPower = DsGunEnergy.MIL;
			idleStreak = 0;
			speed = mil * DsGunEnergy.speedMul(gunPower, gunEnergy);
		}
		double dy = 0.0;
		if (targetShipId != 0L) {
			double horiz = Math.hypot(hx, hz);
			if (horiz < 8.0) {
				horiz = 8.0;
			}
			dy = (ay - own.y) / horiz;
			double dyCap = (tactic == DsGunBfm.YOYO ? 0.50 : 0.32) * Math.max(0.45, turn);
			if (dy > dyCap) {
				dy = dyCap;
			}
			if (dy < -dyCap) {
				dy = -dyCap;
			}
		}
		if (tactic == DsGunBfm.YOYO && own.y < minY + 36.0) {
			dy = Math.max(dy, 0.16);
		}
		if (own.y < floor + 24.0) {
			dy = Math.max(dy, 0.50);
		} else if (own.y < minY) {
			dy = Math.max(dy, 0.22);
		}
		if (own.y <= minY && dy < 0.0) {
			dy = 0.0;
		}
		if (own.y < minY + 16.0) {
			speed = Math.max(speed, mil);
		}
		steerAlong(dir, dy, speed);
	}

	/** 机炮拉开：只在水平面离开，机头朝天时不用 -nose（几乎是 0）。 */
	private void gunExtend(ServerLevel sl, Object ship, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double hx = 1.0;
		double hz = 0.0;
		if (own != null && targetShipId != 0L) {
			hx = own.x - tx;
			hz = own.z - tz;
			if (Math.hypot(hx, hz) < 8.0) {
				hx = -nose.z;
				hz = nose.x;
				if (Math.hypot(hx, hz) < 1.0e-4) {
					hx = 1.0;
					hz = 0.0;
				}
			}
		}
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		DsProgram graph = DsHooks.programOf(myId);
		double mil = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_SPEED, 52.0f);
		if (!(mil > 0.0) || !Double.isFinite(mil)) {
			mil = 52.0;
		}
		double rangeH = own == null || targetShipId == 0L ? 80.0 : Math.hypot(tx - own.x, tz - own.z);
		double aglNow = 80.0;
		if (own != null) {
			aglNow = own.y - AiAltitude.floorAhead(sl, own.x, own.z, hx, hz, nose.x, nose.z);
		}
		gunPower = DsGunEnergy.pick(DsGunBfm.EXTEND, rangeH, 0.0, gunEnergy, aglNow);
		if (gunPower == DsGunEnergy.IDLE) {
			idleStreak++;
		} else {
			idleStreak = 0;
		}
		gunEnergy = DsGunEnergy.tick(gunEnergy, gunPower, idleStreak);
		double turn = DsGunEnergy.turnMul(gunPower, gunEnergy);
		Vec3 blended = DsGunEnergy.blendHeading(nose, hx, hz, turn);
		hx = blended.x;
		hz = blended.z;
		double speed = mil * DsGunEnergy.speedMul(gunPower, gunEnergy);
		if (own == null) {
			steerAlong(new Vec3(hx, 0.0, hz), 0.0, speed);
			gunTactic = DsGunBfm.EXTEND;
			gunTacticLeft = 20;
			return;
		}
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, hx, hz, nose.x, nose.z);
		double minY = floor + AiAltitude.PERCH;
		double dy = 0.0;
		if (own.y < floor + 24.0) {
			dy = 0.50;
		} else if (own.y < minY) {
			dy = 0.22;
		} else if (own.y > minY + 48.0) {
			dy = -0.08;
		}
		if (own.y < minY + 16.0) {
			speed = Math.max(speed, mil);
		}
		steerAlong(new Vec3(hx, 0.0, hz), dy, speed);
		gunTactic = DsGunBfm.EXTEND;
		gunTacticLeft = 20;
	}

	private void levelToward(ServerLevel sl, Object ship, BlockPos worldPosition, boolean inbound, double speed) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		Vec3 dir = nose;
		if (hasAim() && own != null) {
			double hx = inbound ? (tx - own.x) : (own.x - tx);
			double hz = inbound ? (tz - own.z) : (own.z - tz);
			if (Math.hypot(hx, hz) >= 8.0) {
				dir = new Vec3(hx, 0.0, hz);
			} else if (!inbound) {
				dir = new Vec3(-nose.x, 0.0, -nose.z);
			}
		}
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, dir.x, dir.z, nose.x, nose.z);
		steerAlong(dir, steerPitch(own.y, floor, bomberPitch(own.y)), speed);
	}

	private void yawToward(ServerLevel sl, Object ship, BlockPos worldPosition, boolean inbound, double speed,
			boolean holdAlt) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double hx = nose.x;
		double hz = nose.z;
		if (hasAim() && own != null) {
			hx = inbound ? (tx - own.x) : (own.x - tx);
			hz = inbound ? (tz - own.z) : (own.z - tz);
			if (Math.hypot(hx, hz) < 8.0) {
				hx = inbound ? nose.x : -nose.x;
				hz = inbound ? nose.z : -nose.z;
			}
		}
		double want = Math.toDegrees(Math.atan2(hx, hz));
		double cur = Math.toDegrees(Math.atan2(nose.x, nose.z));
		double diff = wrapDeg(want - cur);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		DsProgram graph = DsHooks.programOf(myId);
		double yawStep = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_YAW_RATE, (float) BOMBER_YAW_STEP);
		if (!(yawStep > 0.0) || !Double.isFinite(yawStep)) {
			yawStep = BOMBER_YAW_STEP;
		}
		double pitchRate = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_PITCH_RATE, 0.0f);
		double speedCap = DsGraphProgram.knobOf(graph, DsNodeKind.CFG_SPEED, (float) speed);
		if (speedCap > 0.0 && Double.isFinite(speedCap)) {
			speed = speedCap;
		}
		double step = Math.copySign(Math.min(yawStep, Math.abs(diff)), diff);
		double rad = Math.toRadians(cur + step);
		Vec3 dir = new Vec3(Math.sin(rad), 0.0, Math.cos(rad));
		double pit = 0.0;
		if (graphPgm && own != null) {
			pit = bomberPitch(own.y);
		} else if (holdAlt && own != null && Math.abs(diff) < BOMBER_YAW_ALIGN) {
			pit = bomberPitch(own.y);
		} else if (pitchRate > 0.01 && own != null) {
			double wantPit = bomberPitch(own.y);
			pit = Math.copySign(Math.min(pitchRate, Math.abs(wantPit)), wantPit);
		}
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, dir.x, dir.z, nose.x, nose.z);
		steerAlong(dir, steerPitch(own.y, floor, pit), speed);
	}

	private double bomberPitch(double ownY) {
		if (!bomberRun || targetShipId == 0L) {
			return 0.0;
		}
		if (graphTorpedo) {
			return (waterLine() + TORPEDO_AGL - ownY) * 0.16;
		}
		if (graphPgm) {
			return (PGM_ALT - ownY) * 0.045;
		}
		return (ty + BOMBER_AGL - ownY) * 0.045;
	}

	private double waterLine() {
		return BvrAirSteer.SEA;
	}

	private double steerPitch(double ownY, double floor, double wantDy) {
		if (graphTorpedo) {
			return AiAltitude.pitchSea(ownY, BvrAirSteer.SEA, wantDy);
		}
		if (graphPgm) {
			return AiAltitude.pitchCruise(ownY, floor, wantDy, PGM_ALT);
		}
		return AiAltitude.pitch(ownY, floor, wantDy);
	}

	private double horizNose(Object ship, Vec3 own) {
		if (own == null || !hasAim()) {
			return 0.0;
		}
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			return 0.0;
		}
		double hx = tx - own.x;
		double hz = tz - own.z;
		double th = Math.hypot(hx, hz);
		double nh = Math.hypot(nose.x, nose.z);
		if (th < 1.0e-4 || nh < 1.0e-4) {
			return 0.0;
		}
		return (nose.x * hx + nose.z * hz) / (nh * th);
	}

	private static double wrapDeg(double a) {
		while (a > 180.0) {
			a -= 360.0;
		}
		while (a < -180.0) {
			a += 360.0;
		}
		return a;
	}

	private void refreshContactKind(ServerLevel sl, long myId, double ownSpd) {
		if (targetShipId == 0L) {
			tgtKind = 0;
			return;
		}
		Object him = VS2ReflectionHelper.getShipById(sl, targetShipId);
		Vec3 pos = him == null ? null : VS2ReflectionHelper.getRawPositionInWorld(him);
		if (pos == null && him != null) {
			pos = VS2ReflectionHelper.getShipPos(him);
		}
		tgtKind = DsContactKind.of(sl, myId, targetShipId, him, pos, ownSpd);
	}

	private void refreshHeliGhost(ServerLevel sl, BlockPos worldPosition, long myId) {
		graphDriven = true;
		graphAgm = false;
		graphTorpedo = false;
		graphMine = false;
		graphArm = false;
		graphPgm = false;
		graphFox2 = false;
		graphBvr = false;
		graphHeliAgm = DsHeliAirframe.aroundAgm(sl, worldPosition);
		if (graphHeliAgm && !heliAgmLoaded) {
			heliAgmLoaded = true;
			heliAgm.reset();
			heliAgmLegacy.reset();
		}
		bomberRun = false;
		graphTailGun = false;
		graphSteer = false;
		if (tickCounter % BvrAirPilot.SCAN_INTERVAL == 0) {
			long id = pickNearestGun(sl, worldPosition, myId);
			if (id != 0L) {
				if (id != targetShipId) {
					adopt(sl, id);
				}
			} else {
				targetShipId = 0L;
			}
		}
		Vec3 own = origin(sl, worldPosition);
		double range = Double.POSITIVE_INFINITY;
		if (targetShipId != 0L && own != null) {
			range = Math.hypot(tx - own.x, tz - own.z);
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 vel = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
		double speed = vel == null ? 0.0 : vel.length();
		refreshContactKind(sl, myId, speed);
		applyHeliEnvelope(sl, range, myId);
	}

	private void applyHeliEnvelope(ServerLevel sl, double range, long myId) {
		if (targetShipId == 0L || !Double.isFinite(range)) {
			heliRun = false;
			heliRunOut = false;
			heliRunMin = 1.0e9;
			heliStandoff = false;
			graphKind = DsIntentKind.HOLD;
			return;
		}
		if (heliRun && !DsContactKind.ship(tgtKind)) {
			heliRun = false;
			heliRunOut = false;
			heliRunMin = 1.0e9;
		}
		if (graphHeliAgm && heliAgmAmmo(sl, myId) > 0) {
			heliRun = false;
			heliRunOut = false;
			heliRunMin = 1.0e9;
			graphKind = DsIntentKind.FIRE_FAR;
			return;
		}
		if (heliRun) {
			if (range < heliRunMin) {
				heliRunMin = range;
			}
			boolean passed = heliRunOut || range < 55.0
					|| (heliRunMin < 200.0 && range > heliRunMin + 32.0);
			if (passed) {
				heliRunOut = true;
				if (range >= HELI_ORBIT_R - HELI_HOLD) {
					heliRun = false;
					heliRunOut = false;
					heliRunMin = 1.0e9;
					heliOrbitTicks = 0;
					graphKind = DsIntentKind.FIRE_GUN;
					return;
				}
				graphKind = DsIntentKind.SEPARATE;
				return;
			}
			if (range > 220.0) {
				graphKind = DsIntentKind.FACE;
				return;
			}
			graphKind = DsIntentKind.FIRE_GUN;
			return;
		}
		heliOrbitTicks++;
		if (heliOrbitTicks > 400) {
			heliOrbitTicks = 0;
			int roll = (int) ((myId ^ (tickCounter * 1103515245L)) & 7L);
			if (roll == 0 && DsContactKind.ship(tgtKind) && range > 80.0 && range < 700.0) {
				heliRun = true;
				heliRunOut = false;
				heliRunMin = range;
				heliStandoff = false;
				graphKind = DsIntentKind.FACE;
				return;
			}
		}
		graphKind = DsIntentKind.FIRE_GUN;
	}

	private void steerHeli(ServerLevel sl, Object ship, BlockPos worldPosition) {
		heliJinkOn = false;
		long sid = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		HeliAirHover.pulse(sid);
		if (heliRun) {
			boolean inbound = graphKind != DsIntentKind.SEPARATE;
			shipStrafe(sl, ship, worldPosition, inbound, inbound ? 36.0 : 42.0);
			return;
		}
		heliOrbit(sl, ship, worldPosition);
	}

	private void heliOrbit(ServerLevel sl, Object ship, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double wantY = BvrAirSteer.SEA + HELI_ORBIT_AGL;
		double floor = AiAltitude.floorAhead(sl, own == null ? 0.0 : own.x, own == null ? 0.0 : own.z,
				nose.x, nose.z, nose.x, nose.z);
		if (floor + 20.0 > wantY) {
			wantY = floor + 20.0;
		}
		double y = own == null ? wantY : own.y;
		if (targetShipId == 0L || own == null) {
			double dy0 = y <= BvrAirSteer.SEA + 18.0 ? 0.45 : 0.0;
			steerAlong(nose, dy0, 12.0);
			return;
		}
		double fx = tx - own.x;
		double fz = tz - own.z;
		double fh = Math.hypot(fx, fz);
		if (fh < 1.0e-5) {
			fx = nose.x;
			fz = nose.z;
			fh = Math.hypot(fx, fz);
		}
		if (fh < 1.0e-5) {
			fx = 0.0;
			fz = 1.0;
		} else {
			fx /= fh;
			fz /= fh;
		}
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		boolean threat = heliShellInbound(sl, ship, worldPosition, myId);
		heliJinkOn = threat;
		double hold = threat ? HELI_JINK_R : HELI_ORBIT_R;
		double r = Math.hypot(own.x - tx, own.z - tz);
		if (r < 12.0) {
			r = 12.0;
		}
		double err = r - hold;
		if (err >= -HELI_HOLD) {
			heliStandoff = true;
		}
		double nd = horizNose(ship, own);
		double hx;
		double hz;
		double move;
		double dy = 0.0;
		double yawOmega = 0.0;
		String mode;
		if (y <= BvrAirSteer.SEA + 12.0) {
			hx = fx;
			hz = fz;
			move = 0.0;
			dy = 0.55;
			mode = "climb";
		} else if (!heliStandoff && err < -HELI_HOLD) {
			hx = -fx;
			hz = -fz;
			move = (-err) / 16.0;
			if (move > 22.0) {
				move = 22.0;
			}
			mode = "extend";
		} else if (nd < 0.90) {
			double want = Math.toDegrees(Math.atan2(fx, fz));
			double cur = Math.toDegrees(Math.atan2(nose.x, nose.z));
			double diff = wrapDeg(want - cur);
			yawOmega = Math.copySign(Math.min(1.0, Math.abs(diff) / 18.0), diff);
			hx = fx;
			hz = fz;
			move = 0.0;
			mode = "hoverYaw";
		} else if (err > HELI_HOLD) {
			hx = fx;
			hz = fz;
			move = err / 18.0;
			if (move > 28.0) {
				move = 28.0;
			}
			if (y < wantY - 8.0) {
				dy = 0.18;
			}
			mode = "close";
		} else {
			hx = fx;
			hz = fz;
			move = 0.0;
			mode = "yaw";
		}
		gunPower = DsGunEnergy.MIL;
		if (threat && !"climb".equals(mode) && !"extend".equals(mode) && !"hoverYaw".equals(mode)) {
			if (heliJinkLeft <= 0) {
				heliJinkSign = heliJinkSign < 0 ? 1 : -1;
				heliJinkLeft = HELI_JINK_FLIP;
			} else {
				heliJinkLeft--;
			}
			double rx = -fz;
			double rz = fx;
			hx = fx * 0.22 + rx * heliJinkSign;
			hz = fz * 0.22 + rz * heliJinkSign;
			move = HELI_JINK_SPD;
			mode = "jink";
		} else {
			heliJinkLeft = 0;
		}
		if ("hoverYaw".equals(mode)) {
			steerHoverYaw(yawOmega);
		} else {
			steerAlong(new Vec3(hx, 0.0, hz), dy, move);
		}
	}

	private void applyShipPass(double range) {
		if (bomberRun || !DsContactKind.ship(tgtKind) || targetShipId == 0L) {
			return;
		}
		if (graphKind == DsIntentKind.CHAFF || graphKind == DsIntentKind.TURN
				|| graphKind == DsIntentKind.WAIT || graphKind == DsIntentKind.RTB
				|| graphKind == DsIntentKind.HOLD) {
			return;
		}
		if (!Double.isFinite(range)) {
			return;
		}
		if (shipPass) {
			if (range > 220.0) {
				shipPass = false;
			} else {
				graphKind = DsIntentKind.SEPARATE;
			}
			return;
		}
		if (range < 55.0) {
			shipPass = true;
			graphKind = DsIntentKind.SEPARATE;
			return;
		}
		if (range > 220.0) {
			graphKind = DsIntentKind.FACE;
			return;
		}
		graphKind = DsIntentKind.FIRE_GUN;
	}

	private boolean fox2Ripple() {
		return (graphFox2 || graphBvr) && foxPassShots > 0 && foxPassShots < FOX2_PER_PASS
				&& (!graphBvr || foxLeft > 0);
	}

	private boolean bvrRipple() {
		return graphBvr && bvrPassShots > 0 && bvrPassShots < BVR_FAR_PER_PASS && farLeft > 0;
	}

	private void applyFox2Envelope(double range, long myId) {
		if (!graphFox2 || DsContactKind.ship(tgtKind) || targetShipId == 0L) {
			return;
		}
		if (graphKind == DsIntentKind.CHAFF || graphKind == DsIntentKind.TURN
				|| graphKind == DsIntentKind.WAIT || graphKind == DsIntentKind.RTB
				|| graphKind == DsIntentKind.HOLD) {
			return;
		}
		if (!Double.isFinite(range)) {
			return;
		}
		boolean bench = com.yourname.radaraddon.bench.BenchAcmGate.armed()
				&& com.yourname.radaraddon.bench.BenchAcmGate.watches(myId);
		if (bench) {
			foxSeenStandoff = true;
			if (foxPass && foxPassShots == 0 && range >= FOX2_MIN) {
				foxPass = false;
			}
		}
		if (range >= FOX2_PREF) {
			foxNearRolled = false;
			foxNearPassed = false;
			foxSeenStandoff = true;
		}
		if (range > FOX2_MAX) {
			foxPass = false;
			foxPassShots = 0;
			foxNearRolled = false;
			foxNearPassed = false;
			graphKind = DsIntentKind.FACE;
		} else if (range < GUN_BREAK) {
			graphKind = DsIntentKind.SEPARATE;
		} else if (range <= AiNoseGun.FIRE_HORIZ) {
			graphKind = DsIntentKind.FIRE_GUN;
		} else if (foxPass) {
			if (range > FOX2_PREF) {
				foxPass = false;
				foxPassShots = 0;
				foxNearRolled = false;
				foxNearPassed = false;
				graphKind = DsIntentKind.FACE;
			} else {
				graphKind = DsIntentKind.SEPARATE;
			}
		} else if (foxPassShots >= FOX2_PER_PASS) {
			foxPass = true;
			graphKind = DsIntentKind.SEPARATE;
		} else if (range >= FOX2_PREF && graphKind == DsIntentKind.FIRE_GUN) {
			graphKind = DsIntentKind.FACE;
		}
		// #region agent log
		if (bench && (tickCounter % 40) == 0) {
			try {
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-fox-extend\""
								+ ",\"location\":\"FighterAirPilot.applyFox2Envelope\",\"message\":\"fox2\""
								+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
								+ "\"myId\":" + myId + ",\"range\":" + Math.round(range)
								+ ",\"kind\":\"" + graphKind + "\",\"pass\":" + foxPass
								+ ",\"seen\":" + foxSeenStandoff + ",\"shots\":" + foxPassShots
								+ "}}\n",
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Exception ignored) {
			}
		}
		// #endregion
	}

	private void applyBvrEnvelope(double range, long myId) {
		if (!graphBvr || DsContactKind.ship(tgtKind) || targetShipId == 0L) {
			bvrLockOn = false;
			return;
		}
		if (graphKind == DsIntentKind.CHAFF || graphKind == DsIntentKind.TURN
				|| graphKind == DsIntentKind.WAIT || graphKind == DsIntentKind.RTB
				|| graphKind == DsIntentKind.HOLD) {
			bvrLockOn = false;
			return;
		}
		if (!Double.isFinite(range)) {
			bvrLockOn = false;
			return;
		}
		if (farLeft <= 0) {
			bvrPass = false;
			bvrPassShots = 0;
		}
		boolean bench = com.yourname.radaraddon.bench.BenchAcmGate.armed()
				&& com.yourname.radaraddon.bench.BenchAcmGate.watches(myId);
		if (bench) {
			bvrSeenStandoff = true;
		}
		if (range >= BVR_FAR_PREF) {
			bvrSeenStandoff = true;
		}
		if (range > BVR_FAR_MAX) {
			bvrPass = false;
			bvrPassShots = 0;
			foxPass = false;
			foxPassShots = 0;
			graphKind = DsIntentKind.FACE;
		} else if (range < GUN_BREAK) {
			graphKind = DsIntentKind.SEPARATE;
		} else if (range <= AiNoseGun.FIRE_HORIZ) {
			graphKind = DsIntentKind.FIRE_GUN;
		} else if (bvrPass && farLeft > 0) {
			if (range > BVR_FAR_MAX - 1.0) {
				bvrPass = false;
				bvrPassShots = 0;
				graphKind = DsIntentKind.FACE;
			} else {
				graphKind = DsIntentKind.SEPARATE;
			}
		} else if (farLeft > 0 && bvrPassShots >= BVR_FAR_PER_PASS) {
			bvrPass = true;
			graphKind = DsIntentKind.SEPARATE;
		} else if (farLeft > 0 && range < BVR_FAR_PREF && !bvrSeenStandoff) {
			graphKind = DsIntentKind.SEPARATE;
		} else if (foxPass) {
			if (range > FOX2_PREF) {
				foxPass = false;
				foxPassShots = 0;
				graphKind = DsIntentKind.FACE;
			} else {
				graphKind = DsIntentKind.SEPARATE;
			}
		} else if (farLeft > 0 && range >= BVR_FAR_MIN && graphKind == DsIntentKind.FIRE_GUN) {
			graphKind = DsIntentKind.FACE;
		} else if (farLeft <= 0 && graphKind == DsIntentKind.FIRE_FAR) {
			graphKind = DsIntentKind.FACE;
		} else if (foxLeft <= 0 && graphKind == DsIntentKind.FIRE_CLOSE && range >= FOX2_PREF) {
			graphKind = DsIntentKind.FIRE_GUN;
		}
		bvrLockOn = farLeft > 0 && range >= BVR_FAR_MIN && range <= BVR_FAR_MAX
				&& graphKind != DsIntentKind.SEPARATE && graphKind != DsIntentKind.FIRE_GUN
				&& graphKind != DsIntentKind.CHAFF;
		// #region agent log
		if (bench && (tickCounter % 40) == 0) {
			try {
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-bvr-extend\""
								+ ",\"location\":\"FighterAirPilot.applyBvrEnvelope\",\"message\":\"bvr\""
								+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
								+ "\"myId\":" + myId + ",\"range\":" + Math.round(range)
								+ ",\"kind\":\"" + graphKind + "\",\"pass\":" + bvrPass
								+ ",\"seen\":" + bvrSeenStandoff + ",\"far\":" + farLeft
								+ ",\"fox\":" + foxLeft + ",\"shots\":" + bvrPassShots
								+ ",\"lock\":" + bvrLockOn + "}}\n",
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Exception ignored) {
			}
		}
		// #endregion
	}

	/**
	 * AGGR-1: a campaign noxes fighter's decision for this tick (CampaignFighterPress), over what the BVR graph and applyBvrEnvelope
	 * chose: close in (FACE), gun inside reach, beam an inbound missile a bounded number of times, break only to avoid collision. Air
	 * targets only; RTB / HOLD from the graph stand. pressAct stays -1 for every other hull, so nothing below changes for them.
	 */
	private void applyPress(ServerLevel sl, Object ship, Vec3 own, double range, boolean inbound, double mx, double mz,
			BvrRadarShot radar, long myId) {
		if (pressShip != myId || tickCounter % 20 == 0) {
			pressShip = myId;
			pressOn = pressWanted(sl, myId);
		}
		pressAct = -1;
		if (!pressOn || DsContactKind.ship(tgtKind) || targetShipId == 0L || own == null || !Double.isFinite(range)) {
			return;
		}
		if (graphKind == DsIntentKind.RTB || graphKind == DsIntentKind.HOLD) {
			return;
		}
		press.target(targetShipId);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		double yaw = nose == null ? 0.0 : Math.toDegrees(Math.atan2(nose.x, nose.z));
		pressAct = press.step(sl.getGameTime(), range, inbound, own.x, own.z, tx, tz, mx, mz, yaw);
		pressReach = radar != null && radar.hasRing ? radar.rMax : Double.NaN;
		if (pressAct == CampaignFighterPress.ACT_BREAK) {
			graphKind = DsIntentKind.SEPARATE;
		} else if (pressAct == CampaignFighterPress.ACT_EVADE) {
			graphKind = DsIntentKind.TURN;
		} else if (pressAct == CampaignFighterPress.ACT_GUN) {
			graphKind = DsIntentKind.FIRE_GUN;
		} else {
			graphKind = DsIntentKind.FACE;
		}
	}

	/** AGGR-1: a live campaign FIGHTER unit (not the ace) on a noxes blueprint, flying the graph BVR program. */
	private boolean pressWanted(ServerLevel sl, long myId) {
		if (!CampaignFighterPress.ON || !graphBvr) {
			return false;
		}
		com.yourname.radaraddon.campaign.CampaignUnit u = com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl, myId);
		return u != null && CampaignFighterPress.eligible(true, true,
				u.kind == com.yourname.radaraddon.campaign.CampaignKind.FIGHTER, u.ace, u.blueprint, graphBvr);
	}

	/** AGGR-1: missiles with no range band (CampaignFighterPress.weapon), decoys while a missile is inbound. */
	private void tickPress(ServerLevel sl, BlockPos worldPosition, long myId) {
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		if (graphInbound) {
			dumpDecoys(sl, ship, worldPosition);
		}
		if (targetShipId == 0L || benchHoldFire(myId)) {
			return;
		}
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (own == null || nose == null || nose.lengthSqr() < 1.0e-8) {
			return;
		}
		Vec3 to = new Vec3(tx, ty, tz).subtract(own);
		if (to.lengthSqr() < 16.0) {
			return;
		}
		double range = Math.hypot(to.x, to.z);
		double dot = nose.normalize().dot(to.normalize());
		boolean flying = ownRoundFlying(sl, worldPosition, myId);
		int w = press.weapon(sl.getGameTime(), pressAct, range, dot, pressReach, foxLeft, farLeft, flying);
		if (w == CampaignFighterPress.WPN_IR) {
			double heat = com.yourname.radaraddon.guidance.aam.IrHeatIndex.heatOfShip(sl, targetShipId);
			if (!DsContactKind.air(tgtKind) && !com.yourname.radaraddon.guidance.aam.IrHeatIndex.isHot(heat)) {
				w = farLeft > 0 && dot >= CampaignFighterPress.RADAR_NOSE ? CampaignFighterPress.WPN_RADAR : CampaignFighterPress.WPN_NONE;
			}
		}
		if (w == CampaignFighterPress.WPN_NONE) {
			return;
		}
		boolean ir = w == CampaignFighterPress.WPN_IR;
		if (launch(sl, worldPosition, ir, ir)) {
			roundBusy = true;
			press.fired(sl.getGameTime(), range);
		}
	}

	/** AGGR-1: the beam turn (三九) CampaignFighterPress picked, at most 6 degrees a tick, decoys while the missile is inbound. */
	private void steerPressEvade(ServerLevel sl, Object ship, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double yaw = Math.toDegrees(Math.atan2(nose.x, nose.z));
		double floor = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
		double diff = wrapDeg(press.evadeYaw() - yaw);
		double rad = Math.toRadians(yaw + Math.copySign(Math.min(6.0, Math.abs(diff)), diff));
		steerAlong(new Vec3(Math.sin(rad), 0.0, Math.cos(rad)), steerPitch(own.y, floor, 0.0),
				FighterManeuver.speed(FighterManeuver.BEAM));
		if (graphInbound) {
			dumpDecoys(sl, ship, worldPosition);
		}
	}

	private void fillGunAim(ServerLevel sl, Object ship, BlockPos worldPosition) {
		refreshShipDeck(sl);
		gunAimX = tx;
		gunAimY = tgtHullY;
		gunAimZ = tz;
		Vec3 own = origin(sl, worldPosition);
		if (own == null) {
			return;
		}
		Object him = VS2ReflectionHelper.getShipById(sl, targetShipId);
		Vec3 tv = him == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(him);
		if (tv == null) {
			tv = Vec3.ZERO;
		}
		double dist = own.distanceTo(new Vec3(gunAimX, gunAimY, gunAimZ));
		double tSec = dist / (AiNoseGun.MUZZLE * 20.0);
		if (tSec > 0.6) {
			tSec = 0.6;
		}
		gunAimX += tv.x * tSec;
		gunAimY += tv.y * tSec + 2.0 * tSec * tSec;
		gunAimZ += tv.z * tSec;
	}

	private void refreshShipDeck(ServerLevel sl) {
		tgtTopY = ty + 4.0;
		tgtHullY = ty + 3.0;
		if (targetShipId == 0L) {
			return;
		}
		Object him = VS2ReflectionHelper.getShipById(sl, targetShipId);
		AABB box = him == null ? null : VS2ReflectionHelper.getShipAABB(him);
		if (box == null || !(box.maxY > box.minY + 2.0)) {
			return;
		}
		double keel = box.minY;
		double mast = box.maxY;
		double span = mast - keel;
		tgtTopY = mast - 1.5;
		double hull = keel + Math.min(16.0, span * 0.62);
		if (span > 32.0) {
			hull = keel + 16.0;
		}
		if (hull > mast - 8.0) {
			hull = keel + span * 0.52;
		}
		if (hull < BvrAirSteer.SEA + 4.0) {
			hull = BvrAirSteer.SEA + 6.0;
		}
		tgtHullY = hull;
	}

	private void shipStrafe(ServerLevel sl, Object ship, BlockPos worldPosition, boolean inbound, double speed) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			nose = new Vec3(0.0, 0.0, 1.0);
		}
		double hx = nose.x;
		double hz = nose.z;
		if (targetShipId != 0L && own != null) {
			hx = inbound ? (tx - own.x) : (own.x - tx);
			hz = inbound ? (tz - own.z) : (own.z - tz);
			if (Math.hypot(hx, hz) < 8.0) {
				hx = inbound ? nose.x : -nose.x;
				hz = inbound ? nose.z : -nose.z;
			}
		}
		double want = Math.toDegrees(Math.atan2(hx, hz));
		double cur = Math.toDegrees(Math.atan2(nose.x, nose.z));
		double diff = wrapDeg(want - cur);
		boolean fire = inbound && graphKind == DsIntentKind.FIRE_GUN;
		double yawStep = fire ? 10.0 : 5.0;
		double step = Math.copySign(Math.min(yawStep, Math.abs(diff)), diff);
		double rad = Math.toRadians(cur + step);
		Vec3 dir = new Vec3(Math.sin(rad), 0.0, Math.cos(rad));
		double mil = speed > 8.0 ? speed : 48.0;
		int pwr = DsGunEnergy.AB;
		if (inbound && fire && !noseGun.cooling()
				&& (noseGun.bursting() || Math.abs(diff) < 22.0)) {
			pwr = DsGunEnergy.IDLE;
		}
		gunPower = pwr;
		if (pwr == DsGunEnergy.IDLE) {
			idleStreak++;
		} else {
			idleStreak = 0;
		}
		gunEnergy = DsGunEnergy.tick(gunEnergy, pwr, idleStreak);
		speed = mil * DsGunEnergy.speedMul(pwr, gunEnergy);
		if (own == null) {
			steerAlong(dir, 0.0, speed);
			return;
		}
		refreshShipDeck(sl);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		double deck = shipGunDeck(sl, myId, own.x, own.z, dir.x, dir.z);
		double horiz = Math.max(8.0, Math.hypot(tx - own.x, tz - own.z));
		double hullHold = Math.max(deck, tgtHullY);
		double mastHold = Math.max(deck, tgtTopY);
		double aimY = inbound && horiz < 70.0 ? mastHold : hullHold;
		double dy = 0.0;
		if (own.y < deck) {
			dy = 0.22;
		} else if (!inbound) {
			double outY = Math.max(deck + AiAltitude.LOW, BvrAirSteer.MIN_FLOOR + 8.0);
			if (own.y < outY - 4.0) {
				dy = 0.16;
			} else if (own.y > outY + 12.0) {
				dy = -0.06;
			}
		} else {
			double los = (aimY - own.y) / horiz;
			if (los > 0.14) {
				los = 0.14;
			}
			double diveCap = fire ? -0.32 : -0.22;
			if (los < diveCap) {
				los = diveCap;
			}
			dy = los;
		}
		steerAlong(dir, dy, speed);
	}

	private double shipGunDeck(ServerLevel sl, long myId, double x, double z, double hx, double hz) {
		double deck = BvrAirSteer.SEA + 10.0;
		if (sl == null) {
			return deck;
		}
		double nh = Math.hypot(hx, hz);
		double nx = nh < 1.0e-4 ? 0.0 : hx / nh;
		double nz = nh < 1.0e-4 ? 1.0 : hz / nh;
		int[] dist = {0, 32, 72, 120, 180, 260};
		double[] ang = {-26.0, 0.0, 26.0};
		for (int i = 0; i < ang.length; i++) {
			double a = Math.toRadians(ang[i]);
			double c = Math.cos(a);
			double s = Math.sin(a);
			double rx = nx * c - nz * s;
			double rz = nx * s + nz * c;
			for (int d : dist) {
				double col = columnTop(sl, x + rx * d, z + rz * d);
				double top = col <= BvrAirSteer.SEA + 1.5 ? BvrAirSteer.SEA + 8.0 : col + 12.0;
				if (top > deck) {
					deck = top;
				}
			}
		}
		int n = 0;
		for (VsShipCache.CachedShip c : VsShipCache.all(sl)) {
			if (c == null || c.id() == myId || c.id() == targetShipId) {
				continue;
			}
			if (++n > 24) {
				break;
			}
			Object other = VS2ReflectionHelper.getShipById(sl, c.id());
			AABB box = other == null ? null : VS2ReflectionHelper.getShipAABB(other);
			if (box == null) {
				continue;
			}
			double cx = (box.minX + box.maxX) * 0.5;
			double cz = (box.minZ + box.maxZ) * 0.5;
			double dx = cx - x;
			double dz = cz - z;
			double along = dx * nx + dz * nz;
			if (along < 8.0 || along > 280.0) {
				continue;
			}
			double side = Math.abs(dx * nz - dz * nx);
			double rad = 0.5 * Math.hypot(box.getXsize(), box.getZsize()) + 12.0;
			if (side > rad) {
				continue;
			}
			double top = box.maxY + 10.0;
			if (top > deck) {
				deck = top;
			}
		}
		return deck;
	}

	private static double columnTop(ServerLevel sl, double x, double z) {
		int gx = Mth.floor(x);
		int gz = Mth.floor(z);
		var chunk = sl.getChunkSource().getChunkNow(gx >> 4, gz >> 4);
		if (chunk == null) {
			// VSPEED-2: a hull too fast for chunks asks for none over land never saved, yet its physics has the generator's
			// ground there: read that where it is known (NaN otherwise: not greater than anything)
			double known = com.yourname.radaraddon.vs2.VsPhysics.groundAhead(sl, x, z);
			return known > BvrAirSteer.SEA ? known : BvrAirSteer.SEA;
		}
		int h = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, gx & 15, gz & 15);
		if (h < (int) BvrAirSteer.SEA) {
			return BvrAirSteer.SEA;
		}
		return h;
	}

	private void pulseNoseGun(ServerLevel sl, Object ship, long myId,
			double minDot) {
		Vec3 target = liveComposedPosition(sl, targetShipId);
		if (target != null && DsContactKind.ship(tgtKind)) target = new Vec3(target.x, tgtHullY, target.z);
		Object him = VS2ReflectionHelper.getLoadedShipById(sl, targetShipId);
		Vec3 velocity = him == null ? null : VS2ReflectionHelper.getShipVelocity(him);
		DsLearnLease lease = learnLease(sl, myId);
		int spawned = noseGun.fireLearned(lease, sl, ship, myId, target, velocity, minDot);
		if (spawned >= 0) {
			noseGunPulse = true;
		} else if (lease != null && noseGun.lastHold() != null) {
			gunWhy(sl, myId, noseGun.lastHold());
		}
	}

	/**
	 * GUN-1: the lease gates every nose-gun shot. It used to be attached once and kept: when another module (shot receipts, decision
	 * audit, joint tasks, queued weapons) had attached this hull first, or ShipLostEvent retired it, or the brain saw a new hull id,
	 * fireLearned refused every shot for the rest of the hull's life. Now an existing lease is adopted, a retired one is dropped and
	 * re-attached, and a new hull id gets its own lease.
	 */
	private DsLearnLease learnLease(ServerLevel sl, long myId) {
		if (learnRemoved || sl == null || myId <= 0L) return null;
		if (learnLevel != null && (learnLevel != sl || learnShipId != myId)) {
			DsLearnPilot.retire(learnLease, learnLevel.getGameTime());
			learnLease = null;
		}
		learnLevel = sl;
		learnShipId = myId;
		if (learnLease != null && !DsLearnPilot.owns(learnLease, sl, myId)) learnLease = null;
		if (learnLease == null) {
			DsLearnLease held = DsLearnPilot.lease(sl, myId);
			learnLease = held != null ? held : DsLearnPilot.attach(sl, myId, sl.getGameTime());
			if (learnLease == null) gunWhy(sl, myId, "no learn lease");
		}
		return learnLease;
	}

	private long gunWhyAt = Long.MIN_VALUE;

	/** Why the nose gun did not fire, at most once per 10 s per aircraft (latest.log, [AiGun]). */
	private void gunWhy(ServerLevel sl, long myId, String why) {
		long now = sl.getGameTime();
		if (now >= gunWhyAt && now - gunWhyAt < 200L) return;
		gunWhyAt = now;
		com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[AiGun] ship={} hold: {} virtual={}", myId, why, legacyWeapons);
	}

	private void applyGraphFire(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		if (graphKind == DsIntentKind.CHAFF) {
			dumpDecoys(sl, ship, worldPosition);
			return;
		}
		if (graphHeli) {
			steerHeli(sl, ship, worldPosition);
			if (targetShipId == 0L) {
				return;
			}
			refreshShipDeck(sl);
			Vec3 own = origin(sl, worldPosition);
			double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
			double nose = horizNose(ship, own);
			if (graphHeliAgm && heliAgmAmmo(sl, myId) > 0) {
				boolean shoot = (graphKind == DsIntentKind.FIRE_FAR || graphKind == DsIntentKind.FIRE_GUN)
						&& nose >= 0.0
						&& horiz >= AiHeliAgm.MIN_HORIZ && horiz <= AiHeliAgm.MAX_HORIZ;
				if (shoot) {
					if (legacyWeapons) heliAgmLegacy.tick(sl, ship, worldPosition, myId, targetShipId, tx, tgtHullY, tz);
					else heliAgm.tick(sl, ship, worldPosition, myId, targetShipId, tx, tgtHullY, tz);
				}
				return;
			}
			boolean shoot = graphKind == DsIntentKind.FIRE_GUN
					|| (heliRun && graphKind != DsIntentKind.SEPARATE && horiz <= 220.0);
			if (shoot && !heliJinkOn && nose >= 0.0 && horiz <= (legacyWeapons ? AiHeliGunLegacy.FIRE_HORIZ : AiHeliGun.FIRE_HORIZ)) {
				Object him = VS2ReflectionHelper.getShipById(sl, targetShipId);
				Vec3 tv = him == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(him);
				if (legacyWeapons) heliGunLegacy.tick(sl, ship, myId, him, tv, tx, tgtHullY, tz);
				else heliGun.tick(sl, ship, myId, him, tv, tx, tgtHullY, tz);
				heliGunPulse = true;
			}
			return;
		}
		if (!graphFox2 && !graphBvr && (graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.FIRE_FAR)) {
			keepLevelRun(sl, ship, worldPosition);
		}
		if (graphArm && (graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.FIRE_FAR)) {
			fireArm(sl, worldPosition, myId);
			return;
		}
		if (graphAgm && (graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.FIRE_FAR)) {
			fireAgm(sl, worldPosition, myId);
			return;
		}
		if (graphTorpedo && targetShipId != 0L) {
			Vec3 ownDrop = origin(sl, worldPosition);
			double dropR = ownDrop == null ? 999.0 : Math.hypot(tx - ownDrop.x, tz - ownDrop.z);
			double dropNose = horizNose(ship, ownDrop);
			double dropAgl = ownDrop == null ? 999.0 : ownDrop.y - waterLine();
			boolean window = torpedoInbound
					&& dropNose >= TORPEDO_FIRE_NOSE
					&& dropAgl < 28.0
					&& dropR > TORPEDO_FIRE_MIN && dropR < TORPEDO_FIRE_MAX
					&& (graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.FACE
							|| graphKind == DsIntentKind.DIVE);
			if (window) {
				dropTorpedoes(sl, worldPosition);
			}
			return;
		}
		if (graphMine && (graphKind == DsIntentKind.FIRE_CLOSE || bombSalvoLeft > 0)) {
			dropMines(sl, worldPosition);
			return;
		}
		if (graphPgm && (graphKind == DsIntentKind.FIRE_CLOSE || bombSalvoLeft > 0)) {
			dropPgms(sl, worldPosition);
			return;
		}
		if (bomberRun && graphKind == DsIntentKind.FIRE_CLOSE) {
			dropBombs(sl, worldPosition);
			return;
		}
		if (graphBvr && (graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.FIRE_FAR
				|| graphKind == DsIntentKind.FIRE_GUN)) {
			if (targetShipId == 0L) {
				return;
			}
			if (DsContactKind.ship(tgtKind)) {
				fillGunAim(sl, ship, worldPosition);
				shipStrafe(sl, ship, worldPosition, true, 48.0);
				Vec3 own = origin(sl, worldPosition);
				double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
				if (horiz <= 210.0) {
					pulseNoseGun(sl, ship, myId, 0.90);
				}
			} else {
				gunToward(sl, ship, worldPosition);
				Vec3 own = origin(sl, worldPosition);
				double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
				if (horiz <= AiNoseGun.FIRE_HORIZ
						&& (farLeft + foxLeft <= 0 || horiz < FOX2_PREF || graphKind == DsIntentKind.FIRE_GUN)) {
					pulseNoseGun(sl, ship, myId, AiNoseGun.fireDot(horiz));
				}
			}
			if (graphKind == DsIntentKind.FIRE_FAR && farLeft > 0
					&& (!ownRoundFlying(sl, worldPosition, myId) || bvrRipple())) {
				fireFar(sl, worldPosition);
			}
			if (graphKind == DsIntentKind.FIRE_CLOSE && foxLeft > 0
					&& (!ownRoundFlying(sl, worldPosition, myId) || fox2Ripple())) {
				fireClose(sl, worldPosition);
			}
			return;
		}
		if (graphFox2 && (graphKind == DsIntentKind.FIRE_CLOSE || graphKind == DsIntentKind.FIRE_GUN)) {
			if (targetShipId == 0L) {
				return;
			}
			if (DsContactKind.ship(tgtKind)) {
				fillGunAim(sl, ship, worldPosition);
				shipStrafe(sl, ship, worldPosition, true, 48.0);
				Vec3 own = origin(sl, worldPosition);
				double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
				if (horiz <= 210.0) {
					pulseNoseGun(sl, ship, myId, 0.90);
				}
			} else {
				gunToward(sl, ship, worldPosition);
				Vec3 own = origin(sl, worldPosition);
				double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
				if (horiz <= AiNoseGun.FIRE_HORIZ
						&& (roundsLeft <= 0 || horiz < FOX2_PREF || graphKind == DsIntentKind.FIRE_GUN)) {
					pulseNoseGun(sl, ship, myId, AiNoseGun.fireDot(horiz));
				}
			}
			if (graphKind == DsIntentKind.FIRE_CLOSE && roundsLeft > 0
					&& (!ownRoundFlying(sl, worldPosition, myId) || fox2Ripple())) {
				fireClose(sl, worldPosition);
			}
			return;
		}
		if (graphKind == DsIntentKind.FIRE_GUN) {
			if (targetShipId == 0L) {
				return;
			}
			if (DsContactKind.ship(tgtKind)) {
				fillGunAim(sl, ship, worldPosition);
				shipStrafe(sl, ship, worldPosition, true, 48.0);
				Vec3 own = origin(sl, worldPosition);
				double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
				if (horiz <= 210.0) {
					pulseNoseGun(sl, ship, myId, 0.90);
				}
			} else {
				gunToward(sl, ship, worldPosition);
				Vec3 own = origin(sl, worldPosition);
				double horiz = own == null ? 999.0 : Math.hypot(tx - own.x, tz - own.z);
				if (horiz <= AiNoseGun.FIRE_HORIZ) {
					pulseNoseGun(sl, ship, myId, AiNoseGun.fireDot(horiz));
				}
			}
			return;
		}
		if (roundsLeft <= 0 || targetShipId == 0L) {
			return;
		}
		if (ownRoundFlying(sl, worldPosition, myId)) {
			return;
		}
		if (graphKind == DsIntentKind.FIRE_CLOSE) {
			fireClose(sl, worldPosition);
			return;
		}
		if (graphKind == DsIntentKind.FIRE_FAR) {
			fireFar(sl, worldPosition);
		}
	}

	private void fireAgm(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (targetShipId == 0L || !DsAgmLock.held(myId)) {
			return;
		}
		if (roundsLeft <= 0) {
			return;
		}
		Vec3 ownFire = origin(sl, worldPosition);
		Object fireShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		double fireR = ownFire == null ? 0.0 : Math.hypot(tx - ownFire.x, tz - ownFire.z);
		double fireNose = horizNose(fireShip, ownFire);
		if (fireR < AGM_FIRE_MIN || fireR > AGM_FIRE_MAX || fireNose < AGM_FIRE_NOSE) {
			return;
		}
		if (DsFireGate.tryAgm(sl, worldPosition, targetShipId) || legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.agm(sl, worldPosition, targetShipId)) {
			if (legacyWeapons) roundsLeft--;
			else refreshPhysicalStock(sl, myId);
			dryTicks = 0;
			noseDownTicks = 0;
		}
	}

	private boolean hasAim() {
		return Double.isFinite(tx) && Double.isFinite(tz) && (targetShipId != 0L || armGround || graphMine);
	}

	private void applyMineLead(ServerLevel sl) {
		if (sl == null || targetShipId == 0L) {
			return;
		}
		Object him = VS2ReflectionHelper.getShipById(sl, targetShipId);
		if (him == null) {
			him = VS2ReflectionHelper.getLoadedShipById(sl, targetShipId);
		}
		Vec3 pos = him == null ? null : VS2ReflectionHelper.getShipPos(him);
		if (pos == null || !Double.isFinite(pos.x)) {
			return;
		}
		Vec3 vel = him == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(him);
		if (vel == null) {
			vel = Vec3.ZERO;
		}
		double spd = vel.length();
		double hx = vel.x;
		double hz = vel.z;
		if (spd < 0.35) {
			Vec3 nose = VS2ReflectionHelper.getShipNose(him);
			if (nose == null) {
				nose = VS2ReflectionHelper.getShipForward(him);
			}
			if (nose != null && Math.hypot(nose.x, nose.z) > 1.0e-4) {
				hx = nose.x;
				hz = nose.z;
			} else {
				hx = 0.0;
				hz = 1.0;
			}
			spd = 8.0;
		}
		double h = Math.hypot(hx, hz);
		if (h < 1.0e-4) {
			return;
		}
		hx /= h;
		hz /= h;
		double lead = Math.max(48.0, Math.min(220.0, spd * 6.0));
		tx = pos.x + hx * lead;
		tz = pos.z + hz * lead;
	}

	/** RWR cue width while hunting for an emitter, and while holding one already chosen. */
	private static final float ARM_SEARCH_CUE_DEG = 90f;
	private static final float ARM_HOLD_CUE_DEG = 30f;

	/**
	 * ARM target from this aircraft's own RWR only (fairness red line): {@link AiRwrSense#armCue} — the same
	 * direction-finding dwell a player pod gets. No world-wide emitter table.
	 */
	private void refreshArmTarget(ServerLevel sl, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		boolean holding = targetShipId != 0L || armGround;
		AiArmCue cue = own == null ? null
				: AiRwrSense.armCue(sl, myId, own, holding ? ARM_HOLD_CUE_DEG : ARM_SEARCH_CUE_DEG);
		if (cue == null || !cue.localized()) {
			armRadiating = false;
			if (!holding && (tickCounter % 10) == 0 && cue != null && Double.isFinite(cue.bearingDeg()) && own != null) {
				// heard but not localized yet: steer along the bearing so the dwell can finish
				double r = Math.toRadians(cue.bearingDeg());
				tx = own.x + Math.cos(r) * 400.0;
				tz = own.z + Math.sin(r) * 400.0;
			}
			return;
		}
		long ship = cue.emitterShipId();
		if (ship != 0L) {
			if (ship == myId || IffRegistry.isFriend(sl, myId, ship) || TaovAllyIff.isSameTeamOrAlly(sl, myId, ship)) {
				armRadiating = false;
				return;
			}
			armRadiating = true;
			armGround = false;
			armEmitter = null;
			if (ship != targetShipId) {
				adopt(sl, ship);
			}
			return;
		}
		Vec3 guess = cue.guess();
		if (guess == null || !Double.isFinite(guess.x)) {
			armRadiating = false;
			return;
		}
		armRadiating = true;
		armGround = true;
		armEmitter = BlockPos.containing(guess);
		targetShipId = -2L;
		tx = guess.x;
		ty = guess.y;
		tz = guess.z;
	}

	private void fireArm(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (!armRadiating) {
			// #region agent log
			if ((tickCounter % 20) == 0) {
				try {
					if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
							"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"B\",\"location\":\"FighterAirPilot.fireArm\",\"message\":\"loiter\",\"data\":{\"ship\":"
									+ myId + ",\"tgt\":" + targetShipId + "},\"timestamp\":"
									+ System.currentTimeMillis() + "}\n",
							java.nio.charset.StandardCharsets.UTF_8,
							java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
				} catch (Throwable ignored) {
				}
			}
			// #endregion
			return;
		}
		if (bombSalvoLeft < 0) {
			// #region agent log
			if ((tickCounter % 20) == 0) {
				try {
					if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
							"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"C\",\"location\":\"FighterAirPilot.fireArm\",\"message\":\"spent\",\"data\":{\"ship\":"
									+ myId + "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
							java.nio.charset.StandardCharsets.UTF_8,
							java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
				} catch (Throwable ignored) {
				}
			}
			// #endregion
			return;
		}
		if (bombSalvoCool > 0) {
			bombSalvoCool--;
			return;
		}
		Vec3 ownFire = origin(sl, worldPosition);
		Object fireShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		double fireR = ownFire == null ? 0.0 : Math.hypot(tx - ownFire.x, tz - ownFire.z);
		double fireNose = horizNose(fireShip, ownFire);
		if (fireR < AGM_FIRE_MIN || fireR > AGM_FIRE_MAX || fireNose < AGM_FIRE_NOSE) {
			// #region agent log
			if ((tickCounter % 20) == 0) {
				try {
					if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
							"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"C\",\"location\":\"FighterAirPilot.fireArm\",\"message\":\"geom\",\"data\":{\"r\":"
									+ Math.round(fireR) + ",\"nose\":" + Math.round(fireNose * 100.0)
									+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
							java.nio.charset.StandardCharsets.UTF_8,
							java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
				} catch (Throwable ignored) {
				}
			}
			// #endregion
			return;
		}
		if (!DsFireGate.tryAiArm(sl, worldPosition, targetShipId > 0L ? targetShipId : 0L, armEmitter)
				&& !(legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.arm(sl, worldPosition, targetShipId > 0L ? targetShipId : 0L, armEmitter))) {
			// #region agent log
			try {
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"D\",\"location\":\"FighterAirPilot.fireArm\",\"message\":\"spawnFail\",\"data\":{\"tgt\":"
								+ targetShipId + "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignored) {
			}
			// #endregion
			return;
		}
		if (bombSalvoLeft == 0) {
			bombSalvoLeft = ARM_SALVO;
		}
		bombSalvoLeft--;
		bombSalvoCool = ARM_COOL;
		if (bombSalvoLeft <= 0) {
			bombSalvoLeft = -1;
		}
		dryTicks = 0;
		noseDownTicks = 0;
	}

	private void dropMines(ServerLevel sl, BlockPos worldPosition) {
		if (!hasAim()) {
			return;
		}
		if (bombSalvoLeft < 0) {
			return;
		}
		if (bombSalvoCool > 0) {
			bombSalvoCool--;
			return;
		}
		Vec3 own = origin(sl, worldPosition);
		Object dropShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 spawn = DsLittleBombBallistics.spawnBelow(own);
		boolean starting = bombSalvoLeft == 0;
		if (starting && !DsLittleBombBallistics.shouldRelease(sl, dropShip, spawn, tx, sl.getSeaLevel(), tz)) {
			// #region agent log
			if ((tickCounter % 20) == 0) {
				try {
					if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
							"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"P2\",\"runId\":\"from-plane\",\"location\":\"FighterAirPilot.dropMines\",\"message\":\"ballistic-wait\",\"data\":{\"r\":"
									+ Math.round(own == null ? -1.0 : Math.hypot(tx - own.x, tz - own.z))
									+ ",\"left\":" + bombSalvoLeft
									+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
							java.nio.charset.StandardCharsets.UTF_8,
							java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
				} catch (Throwable ignored) {
				}
			}
			// #endregion
			return;
		}
		double ox = tx;
		double oz = tz;
		if (bombSalvoLeft > 0 && bombSalvoLeft < MINE_SALVO) {
			int step = MINE_SALVO - bombSalvoLeft;
			ox += 12.0 * step;
		}
		if (!DsFireGate.tryAiAirMine(sl, worldPosition, ox, oz, targetShipId)
				&& !(legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.airMine(sl, worldPosition, ox, oz, targetShipId))) {
			return;
		}
		if (bombSalvoLeft == 0) {
			bombSalvoLeft = MINE_SALVO;
		}
		bombSalvoLeft--;
		bombSalvoCool = MINE_COOL;
		if (bombSalvoLeft <= 0) {
			bombSalvoLeft = -1;
		}
	}

    private boolean tickJoint(ServerLevel sl, Object ship, BlockPos pos, long id) {
        if (com.yourname.radaraddon.bench.BenchAcmGate.watches(id)
                || DsV2Bindings.engaged(id) && !DsV2Bindings.auto(id)) return false;
        // ACM 接管的战斗机不进联合任务：否则 tickAcm 永不运行、acm.release() 不调，TAOV omega 一直被限。
        if (AcmToggle.enabled(sl, id) && acmEligible(sl, pos, id)) return false;
        if (tickCounter != 1 && tickCounter % 10 != 0
                && !com.yourname.radaraddon.deadlystrike.DsJointTasks.owns(sl, id)) return false;
        Vec3 own = origin(sl, pos);
        DsSituationSnapshot snap = senseComposed(sl, ship, pos, id);
        var unit = com.yourname.radaraddon.deadlystrike.DsJointTasks.publish(sl, id, ship, own, true,
                DsHeliAirframe.around(sl, pos), snap);
        var call = com.yourname.radaraddon.deadlystrike.DsJointTasks.update(sl, unit);
        if (call == null || call.joint.terminal()) return false;
        if (unit.heli) AiHeliRotor.keep(sl, ship, id);
        var adapter = com.yourname.radaraddon.deadlystrike.DsDecisionAudit.wrapTask(sl, id, "JOINT_RULE_V1", call.id, call.joint.member(id).role,
                (proposal, view) -> applyComposed(sl, ship, pos, id, proposal, view));
        for (DsActionProposal p : com.yourname.radaraddon.deadlystrike.v2.DsActionArbiter.grant(
                com.yourname.radaraddon.deadlystrike.DsJointTasks.propose(sl, unit, call)).granted) {
            DsSituationSnapshot view = "joint".equals(p.targetId)
                    ? com.yourname.radaraddon.deadlystrike.DsJointTasks.movementPicture(sl, unit, call) : snap;
            DsExecutionReceipt receipt = adapter.apply(p, view);
            com.yourname.radaraddon.deadlystrike.DsJointTasks.receipt(sl, unit, call, p, receipt);
        }
        return true;
    }

	private boolean tickComposed(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		DsV2Bindings.poll(myId);
		if (!DsV2Bindings.engaged(myId)) {
			return false;
		}
		DsBrainRuntime runtime = DsV2Bindings.get(myId);
		if (runtime == null) {
			return true;
		}
		DsSituationSnapshot picture = senseComposed(sl, ship, worldPosition, myId);
		DsV2Bindings.situation(myId, picture);
		com.yourname.radaraddon.deadlystrike.DsMountMemory.ensure(sl, myId);
		learnLease(sl, myId);
		com.yourname.radaraddon.deadlystrike.v2.DsUnitController.tick(myId, runtime, picture,
				com.yourname.radaraddon.deadlystrike.DsDecisionAudit.wrap(sl, myId, runtime.compiled.contentHash,
						(proposal, unused) -> applyComposed(sl, ship, worldPosition, myId, proposal, picture)));
		com.yourname.radaraddon.deadlystrike.DsMountMemory.store(sl, myId);
		return true;
	}

    private ServerLevel composedSenseWorld;
    private DsSituationSnapshot composedSense;
    private DsSituationSnapshot senseComposed(ServerLevel sl, Object ship, BlockPos pos, long myId) {
        long now = sl.getGameTime();
        if (composedSenseWorld == sl && composedSense != null && composedSense.gameTime == now) return composedSense;
        long oldGround = composedGroundId;
        if (!composedLegal(sl, ship, pos, myId, composedGroundId, false)) composedGroundId = 0;
        if (!composedLegal(sl, ship, pos, myId, composedAirId, true)) composedAirId = 0;
        if (tickCounter % 20 == 0 || tickCounter == 1) {
            double nearestAir = Double.MAX_VALUE;
            double nearestGround = Double.MAX_VALUE;
            long air = 0, ground = 0;
            Vec3 own = origin(sl, pos);
            if (own != null) for (Object candidate : VS2ReflectionHelper.getAllShips(sl)) {
                long id = VS2ReflectionHelper.getShipId(candidate);
                Vec3 at = liveComposedPosition(sl, id);
                if (at == null) continue;
                double distance = own.distanceToSqr(at);
                if (composedLegal(sl, ship, pos, myId, id, true) && distance < nearestAir) {
                    air = id; nearestAir = distance;
                } else if (composedGroundId == 0 && composedLegal(sl, ship, pos, myId, id, false) && distance < nearestGround) {
                    ground = id; nearestGround = distance;
                }
            }
            composedAirId = air;
            if (composedGroundId == 0) composedGroundId = ground;
        }
        if (oldGround != composedGroundId) { bombSalvoLeft = 0; bombSalvoCool = 0; }
        if (bombSalvoCool > 0) bombSalvoCool--;
        String dim = sl.dimension().location().toString();
        DsTargetRef ground = composedGroundId == 0 ? null : new DsTargetRef(dim, "SURFACE", "g" + composedGroundId, now, true, false);
        DsTargetRef air = composedAirId == 0 ? null : new DsTargetRef(dim, "AIR", Long.toString(composedAirId), now, true, false);
        Vec3 at = liveComposedPosition(sl, composedGroundId);
        Vec3 own = origin(sl, pos);
        boolean release = at != null && own != null && bombSalvoLeft >= 0 && bombSalvoCool == 0
                && (bombSalvoLeft > 0 || DsLittleBombBallistics.shouldRelease(sl, ship, DsLittleBombBallistics.spawnBelow(own), at.x, at.y, at.z));
        Vec3 ownAlt = own;
        Vec3 focus = liveComposedPosition(sl, composedAirId);
        if (focus == null) focus = at;
        double range = ownAlt != null && focus != null ? Math.sqrt(ownAlt.distanceToSqr(focus)) : Double.NaN;
        boolean inbound = hasInbound(sl, pos, myId) || DsAirSense.missileInbound(sl, myId, ownAlt);
        Vec3 ownVel = VS2ReflectionHelper.getShipVelocity(ship);
        AiRwrPicture rwr = ownAlt == null ? AiRwrPicture.none(now)
                : AiRwrSense.sense(sl, myId, ownAlt, ownVel == null ? Vec3.ZERO : ownVel, now);
        int rwrCode = rwr.kind() == AiRwrKind.FCR ? 2 : rwr.kind() == AiRwrKind.SEARCH ? 1 : 0;
        Vec3 selfNose = VS2ReflectionHelper.getShipNose(ship);
        if (selfNose == null) selfNose = VS2ReflectionHelper.getShipForward(ship);
        DsSituationSnapshot snap = new DsSituationSnapshot(now, dim, ground, air, bombSalvoLeft > 0 || release, release, false,
                composedAligned(sl, ship, pos, composedAirId), true, com.yourname.radaraddon.deadlystrike.DsMountedGuns.ammunition(sl, ship),
                at == null ? Double.NaN : at.x, at == null ? Double.NaN : at.y, at == null ? Double.NaN : at.z,
                inbound, range, ownAlt == null ? Double.NaN : ownAlt.y, DsAgmLock.held(myId), DsAirSense.fcLocked(sl, myId, ownAlt),
                rwr.threatLevel(), rwrCode, rwr.sector8(), rwr.localized(), rwr.emitterShipId());
        snap = snap.withJoint(com.yourname.radaraddon.deadlystrike.DsJointSense.picture(sl, myId, ship, ownAlt, selfNose, now, snap));
        composedSenseWorld = sl;
        composedSense = snap.withExtra(strikeExtra(sl, ship, myId, ownAlt, selfNose, snap, rwr));
        return composedSense;
    }

    private static DsSenseExtra strikeExtra(ServerLevel sl, Object ship, long myId, Vec3 own, Vec3 nose,
            DsSituationSnapshot snap, AiRwrPicture rwr) {
        double rel = Double.NaN;
        if (rwr != null && rwr.kind() != AiRwrKind.NONE) {
            double bear = Double.isFinite(rwr.bearingDeg()) ? rwr.bearingDeg()
                    : rwr.sector8() >= 0 ? rwr.sector8() * 45.0 : Double.NaN;
            if (Double.isFinite(bear) && nose != null && Math.hypot(nose.x, nose.z) > 1.0e-6) {
                rel = DsFanLogic.wrapDeg(bear - Math.toDegrees(Math.atan2(nose.z, nose.x)));
            }
        }
        boolean empty = true;
        boolean tube = false;
        if (sl != null && myId > 0L) {
            for (com.yourname.radaraddon.deadlystrike.DsWeaponSlot slot :
                    com.yourname.radaraddon.deadlystrike.DsLoadoutScan.of(sl, myId).slots) {
                if (slot.airMine() || slot.mineRail()) {
                    if (slot.loaded) empty = false;
                }
                if (slot.torpedo()) tube = true;
            }
        }
        // The envelope walks up to 41 columns x altitude blocks; only a torpedo carrier pays for it.
        boolean env = tube && own != null && ship != null
                && com.yourname.radaraddon.torpedo.TorpedoOps.envelopeOk(sl, ship, own);
        boolean fan = false;
        if (own != null && nose != null && Double.isFinite(snap.aimX) && Double.isFinite(snap.aimZ)) {
            fan = DsFanLogic.bearingOk(nose.x, nose.z, snap.aimX - own.x, snap.aimZ - own.z,
                    snap.joint.teamOrdinal, snap.joint.teamSize(), DsFanLogic.SPAN_DEG);
        }
        int line = own == null || snap.joint.teamKey.isBlank() ? 0
                : DsMineLines.occupying(snap.joint.teamKey, own.x, own.z);
        return new DsSenseExtra(rel, env, empty, line > 0 ? line : Double.NaN, fan);
    }

    private Vec3 liveComposedPosition(ServerLevel sl, long id) {
        if (id <= 0) return null;
        Object target = VS2ReflectionHelper.getLoadedShipById(sl, id);
        if (target == null) return null;
        Vec3 at = VS2ReflectionHelper.getRawPositionInWorld(target);
        if (at == null) at = VS2ReflectionHelper.getShipPos(target);
        return at != null && Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z) ? at : null;
    }

    private boolean composedLegal(ServerLevel sl, Object ownShip, BlockPos pos, long myId, long id, boolean air) {
        if (id <= 0 || id == myId) return false;
        if (!DsNoxesSpar.rivals(sl, myId, id) && (IffRegistry.isFriend(sl, myId, id) || TaovAllyIff.isSameTeamOrAlly(sl, myId, id))) return false;
        Vec3 at = liveComposedPosition(sl, id), own = origin(sl, pos);
        if (at == null || own == null || own.distanceTo(at) > (air ? 800.0 : BvrRadarGate.SCAN_RANGE)) return false;
        Object target = VS2ReflectionHelper.getLoadedShipById(sl, id);
        Vec3 velocity = VS2ReflectionHelper.getShipVelocity(ownShip);
        int kind = DsContactKind.of(sl, myId, id, target, at, velocity == null ? 48 : velocity.length());
        return DsContactKind.air(kind) == air
                && own.distanceTo(at) <= com.yourname.radaraddon.ai.acm.AcmPerception.VISUAL_RANGE
                && com.yourname.radaraddon.ai.acm.AcmSense.clearLos(sl, own, at, myId, id);
    }

    private static boolean composedHostile(ServerLevel sl, long myId, long id) {
        if (id <= 0 || id == myId) return false;
        return DsNoxesSpar.rivals(sl, myId, id) || !(IffRegistry.isFriend(sl, myId, id) || TaovAllyIff.isSameTeamOrAlly(sl, myId, id));
    }

    private boolean composedAligned(ServerLevel sl, Object ship, BlockPos pos, long id) {
        Vec3 at = liveComposedPosition(sl, id), own = origin(sl, pos);
        Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
        if (nose == null) nose = VS2ReflectionHelper.getShipForward(ship);
        if (own == null || at == null || nose == null) return false;
        Vec3 toward = at.subtract(own);
        return nose.lengthSqr() > 1.0e-8 && toward.lengthSqr() > 1.0e-8 && nose.normalize().dot(toward.normalize()) >= 0.96;
    }

    private DsExecutionReceipt applyComposed(ServerLevel sl, Object ship, BlockPos pos, long myId,
            DsActionProposal proposal, DsSituationSnapshot snap) {
        boolean ground = proposal.targetId.startsWith("g") || proposal.kind == DsActionKind.PGM_RELEASE
                || proposal.kind == DsActionKind.TORPEDO_RELEASE;
        long id = shipOfTarget(proposal.targetId);
        boolean skipLegal = proposal.kind == DsActionKind.ARM_FIRE || proposal.kind == DsActionKind.MINE_DROP
                || (proposal.targetId != null && proposal.targetId.startsWith("LINE:"));
        // face_rwr names the RWR-localized emitter: often a surface radar or beyond the 800 m air gate,
        // so only refuse self/friends there; the air/ground classifier would block every SEAD turn-in.
        boolean rwrTarget = id > 0 && snap.rwrLocalized && id == snap.rwrEmitterShip;
        if (id > 0 && !skipLegal && !(rwrTarget ? composedHostile(sl, myId, id) : composedLegal(sl, ship, pos, myId, id, !ground)))
            return DsExecutionReceipt.blocked(proposal, "invalid target");
        Vec3 target = id == 0 ? null : liveComposedPosition(sl, id);
        if (proposal.instanceId.startsWith("$joint:") && "joint".equals(proposal.targetId)
                && Double.isFinite(snap.aimX) && Double.isFinite(snap.aimY) && Double.isFinite(snap.aimZ))
            target = new Vec3(snap.aimX, snap.aimY, snap.aimZ);
        if (proposal.resources.contains("LOCOMOTION") && !steerComposed(sl, ship, pos, myId, proposal, target, ground, snap))
            return DsExecutionReceipt.blocked(proposal, "flight unavailable");
        if (proposal.kind == DsActionKind.FLIGHT_MANEUVER
                || proposal.kind == DsActionKind.SALVO_WAIT
                || proposal.kind == DsActionKind.SALVO_OPEN) {
            return DsExecutionReceipt.accepted(proposal);
        }
        if (proposal.kind == DsActionKind.ARM_FIRE) {
            DsExecutionReceipt gate = strikePrereq(proposal, snap, sl, ship, pos, myId, DsGuidanceHint.NONE, true, snap.extra.envelopeOk);
            if (gate != null) return gate;
            return DsFireGate.tryArm(sl, pos, id) ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "launch rejected");
        }
        if (proposal.kind == DsActionKind.PGM_RELEASE) {
            DsGuidanceHint hint = proposal.maneuverArg >= 2.5 ? DsGuidanceHint.TV
                    : proposal.maneuverArg >= 1.5 ? DsGuidanceHint.LASER : DsGuidanceHint.GPS;
            boolean fix = snap.ground != null && snap.ground.usable(snap.dimension, snap.gameTime)
                    && Double.isFinite(snap.aimX);
            DsExecutionReceipt gate = strikePrereq(proposal, snap, sl, ship, pos, myId, hint, snap.extra.envelopeOk, fix);
            if (gate != null) return gate;
            Vec3 gps = hint == DsGuidanceHint.GPS ? new Vec3(snap.aimX, snap.aimY, snap.aimZ) : null;
            return DsFireGate.tryPgm(sl, pos, id, gps, hint) ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "launch rejected");
        }
        if (proposal.kind == DsActionKind.TORPEDO_RELEASE) {
            DsExecutionReceipt gate = strikePrereq(proposal, snap, sl, ship, pos, myId, DsGuidanceHint.NONE, snap.extra.envelopeOk, true);
            if (gate != null) return gate;
            return DsFireGate.tryTorpedo(sl, pos) ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "launch rejected");
        }
        if (proposal.kind == DsActionKind.MINE_DROP) {
            Vec3 own = origin(sl, pos);
            int line = 1;
            if (proposal.targetId != null && proposal.targetId.startsWith("LINE:")) {
                try { line = Math.max(1, Integer.parseInt(proposal.targetId.substring(5))); } catch (NumberFormatException ignored) {}
            }
            double spacing = proposal.maneuverArg > 1 ? proposal.maneuverArg : 24;
            if (own == null || !DsMineLines.spacingOk(snap.joint.teamKey, line, own.x, own.z, spacing)) {
                return DsExecutionReceipt.blocked(proposal, "spacing");
            }
            if (DsFireGate.tryAirMine(sl, pos)) {
                DsMineLines.markDrop(snap.joint.teamKey, line, own.x, own.z);
                return DsExecutionReceipt.fired(proposal, 1);
            }
            return DsExecutionReceipt.blocked(proposal, "launch rejected");
        }
        if (proposal.kind == DsActionKind.NOSE_GUN_BURST) {
            if (ground || id == 0 || target == null || !composedAligned(sl, ship, pos, id)) return DsExecutionReceipt.blocked(proposal, "not aligned");
            Object enemy = VS2ReflectionHelper.getLoadedShipById(sl, id);
            Vec3 velocity = enemy == null ? null : VS2ReflectionHelper.getShipVelocity(enemy);
            int spawned = noseGun.fireLearned(learnLease(sl, myId), sl, ship, myId, target, velocity, 0.96);
            if (spawned < 0) return DsExecutionReceipt.blocked(proposal, "rule held");
            noseGunPulse = true;
            return spawned > 0 ? DsExecutionReceipt.fired(proposal, spawned) : DsExecutionReceipt.blocked(proposal, "no round");
        }
        if (proposal.kind == DsActionKind.BOMB_RELEASE) {
            if (!ground || id == 0 || bombSalvoLeft < 0 || bombSalvoCool > 0) return DsExecutionReceipt.blocked(proposal, "not ready");
            if (!DsFireGate.tryLittleBomb(sl, pos, id)) return DsExecutionReceipt.blocked(proposal, "launch rejected");
            if (bombSalvoLeft == 0) bombSalvoLeft = BOMBER_SALVO;
            bombSalvoLeft--;
            if (bombSalvoLeft == 0) bombSalvoLeft = -1;
            bombSalvoCool = BOMBER_SALVO_TICKS;
            return DsExecutionReceipt.fired(proposal, 1);
        }
        if (proposal.kind == DsActionKind.AAM_CLOSE || proposal.kind == DsActionKind.AAM_FAR) {
            if (ground || id == 0) return DsExecutionReceipt.blocked(proposal, "no air target");
            boolean close = proposal.kind == DsActionKind.AAM_CLOSE;
            return DsFireGate.tryAirRackExact(sl, pos, id, close)
                    ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "launch rejected");
        }
        if (proposal.kind == DsActionKind.AGM_FIRE) {
            if (!ground || id == 0) return DsExecutionReceipt.blocked(proposal, "no ground target");
            return DsFireGate.tryAgmMounted(sl, pos, id)
                    ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "launch rejected");
        }
        if (proposal.kind == DsActionKind.TAIL_GUN_BURST) {
            if (ground || id == 0 || target == null) return DsExecutionReceipt.blocked(proposal, "no air target");
            tailGun.tickTarget(sl, ship, pos, myId, tailGunRange, tailGunBurst, tailGunCool, id);
            int spawned = tailGun.takeSpawned();
            return spawned > 0 ? DsExecutionReceipt.fired(proposal, spawned) : DsExecutionReceipt.blocked(proposal, "no round");
        }
        if (proposal.kind == DsActionKind.HELI_GUN_BURST) {
            if (ground || id == 0 || target == null) return DsExecutionReceipt.blocked(proposal, "no air target");
            Object enemy = VS2ReflectionHelper.getLoadedShipById(sl, id);
            Vec3 velocity = enemy == null ? null : VS2ReflectionHelper.getShipVelocity(enemy);
            heliGun.tick(sl, ship, myId, enemy, velocity, target.x, target.y, target.z);
            heliGunPulse = true;
            int spawned = heliGun.takeSpawned();
            return spawned > 0 ? DsExecutionReceipt.fired(proposal, spawned) : DsExecutionReceipt.blocked(proposal, "no round");
        }
        if (proposal.kind.name().startsWith("GRAPH_")) {
            return DsExecutionReceipt.accepted(proposal);
        }
        if (proposal.kind == DsActionKind.COUNTERMEASURE) {
            long before = lastChaffFireTick;
            dumpDecoys(sl, ship, pos);
            return lastChaffFireTick == sl.getGameTime() && lastChaffFireTick != before
                    ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "no chaff");
        }
        return DsExecutionReceipt.blocked(proposal, "unsupported");
    }

    private DsExecutionReceipt strikePrereq(DsActionProposal proposal, DsSituationSnapshot snap, ServerLevel sl,
            Object ship, BlockPos pos, long myId, DsGuidanceHint hint, boolean envelope, boolean fix) {
        boolean cue = false;
        Vec3 own = origin(sl, pos);
        if (proposal.kind == DsActionKind.ARM_FIRE && own != null) {
            AiArmCue arm = AiRwrSense.armCue(sl, myId, own, 30f);
            cue = arm != null && (arm.localized() || (Double.isFinite(snap.extra.rwrRelDeg)
                    && Math.abs(snap.extra.rwrRelDeg) < 30));
        }
        DsWeaponStock stock = com.yourname.radaraddon.deadlystrike.DsWeaponFacts.stock(sl, myId, proposal.kind, hint);
        DsActionVerdict v = DsActionPrereq.check(new DsActionPrereqInput(proposal.kind, stock, hint, fix,
                com.yourname.radaraddon.deadlystrike.DsWeaponFacts.laserReady(sl, myId, shipOfTarget(proposal.targetId)),
                snap.agmLock, cue, envelope, snap.inbound));
        return v == DsActionVerdict.OK ? null : DsExecutionReceipt.blocked(proposal, v.name());
    }

    private boolean steerComposed(ServerLevel sl, Object ship, BlockPos pos, long id, DsActionProposal proposal, Vec3 target, boolean ground, DsSituationSnapshot snap) {
        DsBrainRuntime runtime = DsV2Bindings.get(id);
        Vec3 own = origin(sl, pos);
        Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
        if (nose == null) nose = VS2ReflectionHelper.getShipForward(ship);
        if ((runtime == null && !proposal.instanceId.startsWith("$joint:")) || own == null || nose == null) return false;
        double floor = AiAltitude.floorAhead(sl, own.x, own.z, nose.x, nose.z, nose.x, nose.z);
        Vec3 aim = ground && target != null ? new Vec3(target.x, Math.max(own.y, floor + 30), target.z) : target;
        if (proposal.targetId != null && proposal.targetId.startsWith("LINE:")) {
            int line = 1;
            try { line = Math.max(1, Integer.parseInt(proposal.targetId.substring(5))); } catch (NumberFormatException ignored) {}
            double hx = nose.x;
            double hz = nose.z;
            if (target != null) {
                hx = target.x - own.x;
                hz = target.z - own.z;
            }
            DsMineLines.freeze(snap.joint.teamKey, line, own.x, own.z, hx, hz);
            double[] at = DsMineLines.aim(snap.joint.teamKey, line, own.x, own.z);
            if (at == null) return false;
            aim = new Vec3(at[0], own.y, at[1]);
        } else if (target == null && snap.rwrKind > 0 && ("rwr".equals(proposal.targetId)
                || (snap.rwrLocalized && Long.toString(snap.rwrEmitterShip).equals(proposal.targetId)))) {
            double bear = snap.rwrSector >= 0 ? snap.rwrSector * 45.0 : 0;
            double rad = Math.toRadians(bear);
            aim = own.add(Math.cos(rad) * 40.0, 0, Math.sin(rad) * 40.0);
        } else if (aim != null && (proposal.kind == DsActionKind.FLIGHT_MANEUVER || proposal.kind == DsActionKind.GRAPH_FACE
                || proposal.kind == DsActionKind.GRAPH_ENGAGE)
                && runtime != null && DsFanLogic.wanted(runtime.compiled.spec, proposal.instanceId)) {
            double[] fan = DsFanLogic.aim(own.x, own.z, aim.x, aim.y, aim.z, snap.joint.teamOrdinal, snap.joint.teamSize(),
                    DsFanLogic.SPAN_DEG);
            aim = new Vec3(fan[0], fan[1], fan[2]);
        }
        int move = FighterManeuver.PURE;
        int sign = 1;
        double maxSpeed = runtime == null ? 48 : runtime.compiled.spec.airframe.maxSpeedMps;
        boolean fastFighter = runtime != null && runtime.compiled.spec.airframe.fighter() && maxSpeed > 120;
        double cruiseSpeed = runtime == null ? 48 : runtime.compiled.spec.airframe.cruiseSpeedMps();
        double speed = Math.min(maxSpeed, proposal.speedMps <= 0 ? cruiseSpeed : proposal.speedMps);
        if (fastFighter && !ground && target != null && own.distanceToSqr(target) > 1500.0 * 1500.0
                && (proposal.kind == DsActionKind.FLIGHT_MANEUVER || proposal.kind == DsActionKind.GRAPH_ENGAGE)) {
            speed = Math.min(maxSpeed, FighterCombatEnvelope.MAX);
        }
        if (proposal.kind == DsActionKind.GRAPH_TURN) {
            double rad = Math.toRadians(proposal.maneuverArg);
            double nx = nose.x;
            double nz = nose.z;
            double nh = Math.hypot(nx, nz);
            if (nh < 1.0e-5) {
                nx = 0;
                nz = 1;
            } else {
                nx /= nh;
                nz /= nh;
            }
            Vec3 turned = new Vec3(nx * Math.cos(rad) - nz * Math.sin(rad), 0, nx * Math.sin(rad) + nz * Math.cos(rad));
            aim = own.add(turned.x * 40.0, 0, turned.z * 40.0);
            sign = proposal.maneuverArg < 0 ? -1 : 1;
            move = FighterManeuver.BEAM;
        } else if (proposal.kind == DsActionKind.GRAPH_CLIMB) {
            move = FighterManeuver.CLIMB;
        } else if (proposal.kind == DsActionKind.GRAPH_DIVE) {
            move = FighterManeuver.SPLIT_S;
        } else if (proposal.kind == DsActionKind.GRAPH_SPEED) {
            speed = proposal.maneuverArg < 0 ? speed * 0.65 : Math.min(maxSpeed, speed * 1.15);
        } else if (proposal.kind == DsActionKind.GRAPH_SEPARATE || proposal.kind == DsActionKind.GRAPH_RTB) {
            move = FighterManeuver.SEPARATE;
        } else if (proposal.kind == DsActionKind.GRAPH_DEFEND) {
            move = FighterManeuver.NOTCH;
        } else if (proposal.kind == DsActionKind.GRAPH_WAIT) {
            move = FighterManeuver.BEAM;
            speed = Math.min(speed, fastFighter ? FighterCombatEnvelope.TURN : 32);
        }
        Vec3 dir = FighterManeuver.aim(sl, own, nose, aim, Vec3.ZERO, move, sign, floor, 0);
        if (dir == null || !Double.isFinite(dir.x) || !Double.isFinite(dir.y) || !Double.isFinite(dir.z)) return false;
        double horizontal = Math.hypot(dir.x, dir.z);
        double pitchLimit = Math.tan(Math.toRadians(Math.min(85, runtime == null ? 65 : runtime.compiled.spec.airframe.maxPitchDeg))) * horizontal;
        double dy = Math.max(-pitchLimit, Math.min(pitchLimit, dir.y));
        if (fastFighter) {
            Vec3 velocity = VsPhysics.linearVelocity(ship);
            AcmCommand shaped = legacyFlightEnvelope.command(sl.getGameTime(),
                    new AcmVec(nose.x, nose.y, nose.z), new AcmVec(dir.x, dy, dir.z), velocity.length(), speed);
            return TaovAirFlightBridge.tickTakeover(sl, ship, shaped.dx, shaped.dy, shaped.dz,
                    Math.min(maxSpeed, AcmUnits.toTaovSpeed(shaped.speed)));
        }
        return TaovAirFlightBridge.tickTakeover(sl, ship, dir.x, dy, dir.z, speed);
    }

	private void dropBombs(ServerLevel sl, BlockPos worldPosition) {
		dropBombsAt(sl, worldPosition, targetShipId, tx, ty, tz);
	}

	private void dropPgms(ServerLevel sl, BlockPos worldPosition) {
		if (targetShipId <= 0L) {
			return;
		}
		if (bombSalvoLeft < 0) {
			return;
		}
		if (bombSalvoCool > 0) {
			bombSalvoCool--;
			return;
		}
		boolean starting = bombSalvoLeft == 0;
		Vec3 aim = new Vec3(tx, ty, tz);
		Object him = VS2ReflectionHelper.getLoadedShipById(sl, targetShipId);
		Vec3 shipPos = him == null ? null : VS2ReflectionHelper.getShipPos(him);
		if (shipPos != null) {
			aim = shipPos;
		}
		if (!DsFireGate.tryAiJdam(sl, worldPosition, targetShipId, aim)
				&& !(legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.jdam(sl, worldPosition, targetShipId, aim))) {
			return;
		}
		if (starting) {
			bombSalvoLeft = PGM_SALVO;
		}
		bombSalvoLeft--;
		int gap = graphArg1 > 0 ? graphArg1 : 10;
		bombSalvoCool = Math.max(1, gap);
		if (bombSalvoLeft <= 0) {
			bombSalvoLeft = -1;
		}
	}

	private void dropTorpedoes(ServerLevel sl, BlockPos worldPosition) {
		if (targetShipId <= 0L) {
			return;
		}
		if (bombSalvoLeft < 0) {
			return;
		}
		if (bombSalvoCool > 0) {
			bombSalvoCool--;
			return;
		}
		if (!DsFireGate.tryAirTorpedo(sl, worldPosition, targetShipId)
				&& !(legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.airTorpedo(sl, worldPosition, targetShipId))) {
			return;
		}
		if (bombSalvoLeft == 0) {
			bombSalvoLeft = 3;
		}
		bombSalvoLeft--;
		bombSalvoCool = 8;
		if (bombSalvoLeft <= 0) {
			bombSalvoLeft = -1;
		}
	}

	private void dropBombsAt(ServerLevel sl, BlockPos worldPosition, long bombTarget, double ax, double ay, double az) {
		if (bombTarget <= 0L) {
			return;
		}
		if (bombSalvoLeft < 0) {
			return;
		}
		if (bombSalvoCool > 0) {
			bombSalvoCool--;
			return;
		}
		boolean starting = bombSalvoLeft == 0;
		if (starting) {
			Vec3 own = origin(sl, worldPosition);
			if (own == null) {
				return;
			}
			Object dropShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
			if (!DsLittleBombBallistics.shouldRelease(sl, dropShip, DsLittleBombBallistics.spawnBelow(own), ax, ay, az)) {
				return;
			}
		}
		if (!DsFireGate.tryLittleBomb(sl, worldPosition, bombTarget)
				&& !(legacyWeapons && com.yourname.radaraddon.deadlystrike.DsFireGateLegacy.littleBomb(sl, worldPosition))) {
			return;
		}
		if (starting) {
			int n = Math.round(graphArgVal);
			bombSalvoLeft = n >= 2 ? n : BOMBER_SALVO;
		}
		bombSalvoLeft--;
		int gap = graphArg0 > 0 ? graphArg0 : BOMBER_SALVO_TICKS;
		bombSalvoCool = Math.max(1, gap);
		if (bombSalvoLeft <= 0) {
			bombSalvoLeft = -1;
		}
	}

	private boolean aimedAt(String targetId) {
		return targetShipId > 0L && (Long.toString(targetShipId).equals(targetId) || ("g" + targetShipId).equals(targetId));
	}

	private static long shipOfTarget(String targetId) {
		if (targetId == null || targetId.isBlank() || targetId.startsWith("LINE") || "rwr".equals(targetId)) {
			return 0L;
		}
		String raw = targetId.startsWith("g") ? targetId.substring(1) : targetId;
		try {
			return Long.parseLong(raw);
		} catch (NumberFormatException ex) {
			return 0L;
		}
	}

	private long pick(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (bomberRun) {
			return pickSurface(sl, worldPosition, myId);
		}
		long bandId = 0L;
		double bandSpan = Double.MAX_VALUE;
		double bandDist = Double.MAX_VALUE;
		long nearId = 0L;
		double nearDist = Double.MAX_VALUE;
		Vec3 own = origin(sl, worldPosition);
		double minRange = BvrAirPilot.MIN_RANGE;
		for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == myId) {
				continue;
			}
			if (!AiMissileTargeting.stillLegalBvr(sl, worldPosition, myId, id, minRange, BvrRadarGate.SCAN_RANGE)) {
				continue;
			}
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null || own == null) continue;
			if (longest(ship) < 6.0) continue;
			double dist = pos.distanceToSqr(own);
			if (dist < nearDist) {
				nearDist = dist;
				nearId = id;
			}
			if (dist > MISSILE_MAX * MISSILE_MAX) continue;
			double span = span(ship);
			boolean take = bandId == 0L || span < bandSpan * 0.85 || (span <= bandSpan && dist < bandDist);
			if (take) {
				bandId = id;
				bandSpan = span;
				bandDist = dist;
			}
		}
		return bandId != 0L ? bandId : nearId;
	}

	/** 机炮格斗：水平最近的敌船；有飞机则优先飞机，已锁的不轻易换。 */
	private long pickNearestGun(ServerLevel sl, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		long bestId = 0L;
		double best = Double.MAX_VALUE;
		long airId = 0L;
		double airBest = Double.MAX_VALUE;
		long rivalId = 0L;
		double rivalBest = Double.MAX_VALUE;
		int seen = 0;
		int friendN = 0;
		double prevDist = Double.MAX_VALUE;
		int prevCls = 0;
		double ownSpd = 52.0;
		Object self = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 ov = self == null ? null : VS2ReflectionHelper.getShipVelocity(self);
		if (ov != null) {
			ownSpd = ov.length();
		}
		for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == 0L || id == myId) {
				continue;
			}
			seen++;
			boolean rival = DsNoxesSpar.rivals(sl, myId, id);
			if (!rival && (IffRegistry.isFriend(sl, myId, id)
					|| TaovAllyIff.isSameTeamOrAlly(sl, myId, id))) {
				friendN++;
				DsNoxesSpar.dbgPick(sl, myId, id, false, "iff");
				continue;
			}
			DsNoxesSpar.dbgPick(sl, myId, id, rival, rival ? "rival" : "open");
			Vec3 pos = VS2ReflectionHelper.getRawPositionInWorld(ship);
			if (pos == null) {
				pos = VS2ReflectionHelper.getShipPos(ship);
			}
			if (pos == null || own == null) {
				continue;
			}
			if (longest(ship) < 6.0) {
				continue;
			}
			if (!rival && !liveCombatAlt(pos)) {
				continue;
			}
			if (rival && (pos.y < -20.0 || pos.y > 5000.0)) {
				continue;
			}
			double dist = Math.hypot(pos.x - own.x, pos.z - own.z);
			if (dist > BvrRadarGate.SCAN_RANGE) {
				continue;
			}
			if (id == targetShipId) {
				prevDist = dist;
			}
			if (dist < best) {
				best = dist;
				bestId = id;
			}
			int cls = DsContactKind.of(sl, myId, id, ship, pos, ownSpd);
			if (id == targetShipId) {
				prevCls = cls;
			}
			if (DsContactKind.air(cls) && dist < airBest) {
				airBest = dist;
				airId = id;
			}
			if (rival && dist < rivalBest) {
				rivalBest = dist;
				rivalId = id;
			}
		}
		if (rivalId != 0L) {
			bestId = rivalId;
			best = rivalBest;
		} else if (airId != 0L && airBest <= (graphBvr ? BVR_FAR_MAX : 800.0)) {
			bestId = airId;
			best = airBest;
			if (targetShipId != 0L && targetShipId != bestId && prevDist < (graphBvr ? BVR_FAR_MAX : 400.0)
					&& prevDist < best * 1.4 && targetShipId == airId) {
				bestId = targetShipId;
				best = prevDist;
			}
		} else if (targetShipId != 0L && targetShipId != bestId && prevDist < 400.0
				&& prevDist < best * 1.4) {
			bestId = targetShipId;
			best = prevDist;
		}
		boolean keepAir = graphBvr && farLeft > 0 && targetShipId != 0L
				&& prevDist <= BVR_FAR_MAX && prevDist < Double.MAX_VALUE
				&& (DsContactKind.air(tgtKind) || DsContactKind.air(foxKindSticky)
				|| DsContactKind.air(prevCls));
		if (keepAir) {
			bestId = targetShipId;
			best = prevDist;
		}
		return bestId;
	}

	private long pickSurface(ServerLevel sl, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		long bestId = 0L;
		double bestScore = Double.NEGATIVE_INFINITY;
		double ownSpd = 52.0;
		Object self = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 ov = self == null ? null : VS2ReflectionHelper.getShipVelocity(self);
		if (ov != null) {
			ownSpd = ov.length();
		}
		for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == 0L || id == myId) {
				continue;
			}
			Vec3 pos = VS2ReflectionHelper.getRawPositionInWorld(ship);
			if (pos == null) {
				pos = VS2ReflectionHelper.getShipPos(ship);
			}
			if (pos == null || own == null) {
				continue;
			}
			if (DsContactKind.air(DsContactKind.of(sl, myId, id, ship, pos, ownSpd))) {
				continue;
			}
			if (!surfaceLegal(sl, worldPosition, myId, id)) {
				continue;
			}
			double len = longest(ship);
			if (len < 8.0) {
				continue;
			}
			double dist = Math.hypot(pos.x - own.x, pos.z - own.z);
			double score = len * 8.0 - dist * 0.02 - Math.max(0.0, pos.y - 72.0) * 0.8;
			if (score > bestScore) {
				bestScore = score;
				bestId = id;
			}
		}
		return bestId;
	}

	private boolean closerSmall(ServerLevel sl, BlockPos worldPosition, long id) {
		if (spanOf(sl, id) >= spanOf(sl, targetShipId) * 0.72) return false;
		Vec3 own = origin(sl, worldPosition);
		if (own == null) return false;
		double next = flat(own, shipPos(sl, id));
		double now = flat(own, shipPos(sl, targetShipId));
		if (next > MISSILE_MAX) return false;
		return now > MISSILE_MAX || next <= now + 350.0;
	}

	private static double flat(Vec3 own, Vec3 pos) {
		if (own == null || pos == null) return Double.MAX_VALUE;
		return Math.hypot(pos.x - own.x, pos.z - own.z);
	}

	private static Vec3 shipPos(ServerLevel sl, long id) {
		var opt = VsShipCache.get(sl, id);
		if (opt.isPresent() && opt.get().pos() != null) return opt.get().pos();
		Object ship = VS2ReflectionHelper.getShipById(sl, id);
		return ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
	}

	private static double spanOf(ServerLevel sl, long id) {
		return span(VS2ReflectionHelper.getShipById(sl, id));
	}

	private static double longest(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		if (box == null) return 0.0;
		double dx = box.maxX - box.minX;
		double dy = box.maxY - box.minY;
		double dz = box.maxZ - box.minZ;
		return Math.max(dx, Math.max(dy, dz));
	}

	private static double span(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		if (box == null) return 1.0e6;
		double dx = box.maxX - box.minX;
		double dy = box.maxY - box.minY;
		double dz = box.maxZ - box.minZ;
		if (dx < 1.0) dx = 1.0;
		if (dy < 1.0) dy = 1.0;
		if (dz < 1.0) dz = 1.0;
		return dx * dy * dz;
	}

	private boolean still(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (targetShipId == 0L) return false;
		if (bomberRun || (graphDriven && !graphAgm)) {
			return surfaceLegal(sl, worldPosition, myId, targetShipId);
		}
		return AiMissileTargeting.stillLegalBvr(sl, worldPosition, myId, targetShipId,
				0.0, BvrRadarGate.SCAN_RANGE);
	}

	private boolean surfaceLegal(ServerLevel sl, BlockPos worldPosition, long myId, long id) {
		if (id <= 0L || id == myId) {
			return false;
		}
		if (!DsNoxesSpar.rivals(sl, myId, id)) {
			if (IffRegistry.isFriend(sl, myId, id)) {
				return false;
			}
			if (TaovAllyIff.isSameTeamOrAlly(sl, myId, id)) {
				return false;
			}
		}
		Vec3 own = origin(sl, worldPosition);
		Vec3 pos = shipPos(sl, id);
		if (own == null || pos == null) {
			return false;
		}
		return own.distanceTo(pos) <= BvrRadarGate.SCAN_RANGE;
	}

	private boolean beaming(ServerLevel sl, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 vel = Vec3.ZERO;
		var opt = VsShipCache.get(sl, targetShipId);
		if (opt.isPresent() && opt.get().vel() != null) vel = opt.get().vel();
		double dist = horiz(sl, worldPosition);
		ShipScanResult ship = new ShipScanResult(targetShipId, new Vec3(tx, ty, tz), vel, 8, 4, 16, dist);
		return SearchEchoQuality.of(own, ship, sl, RadarBand.X, Math.max(gate.rMax, dist)).beam();
	}

	private void adopt(ServerLevel sl, long id) {
		targetShipId = id;
		farArm = 0;
		immelmannUsed = false;
		offsetDone = false;
		energyDone = false;
		energyLeft = 0;
		chainLeft = 0;
		tailExtend = false;
		tailLeft = 0;
		laneBlocked = false;
		blockTicks = 0;
		clockLeft = 0;
		shiftOn = false;
		dryTicks = 0;
		noseDownTicks = 0;
		sign = ((int) (id) & 1) == 0 ? 1 : -1;
		shipPass = false;
		foxPass = false;
		foxPassShots = 0;
		foxNearRolled = false;
			foxNearPassed = false;
		foxSeenStandoff = false;
		foxKindSticky = 0;
		refreshAim(sl);
		lastHoriz = -1.0;
	}

	private void refreshAim(ServerLevel sl) {
		if (targetShipId == 0L || armGround) {
			return;
		}
		Object ship = VS2ReflectionHelper.getShipById(sl, targetShipId);
		Vec3 p = ship == null ? null : VS2ReflectionHelper.getRawPositionInWorld(ship);
		if (p == null) {
			p = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		}
		if (p == null || !liveCombatAlt(p)) {
			if (graphDriven && !bomberRun) {
				return;
			}
			var opt = VsShipCache.get(sl, targetShipId);
			p = opt.isPresent() ? opt.get().pos() : p;
		}
		if (p != null) {
			tx = p.x;
			ty = p.y;
			tz = p.z;
		}
	}

	private static boolean liveCombatAlt(Vec3 p) {
		return p != null && Double.isFinite(p.y) && p.y > -8.0 && p.y < 900.0;
	}

	private static boolean benchHoldFire(long myId) {
		return com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(myId);
	}

	private void noteAcmGate(long myId, boolean on, boolean elig, boolean took, String why) {
		if ((tickCounter % 40) != 0 || !com.yourname.radaraddon.bench.BenchAcmGate.watches(myId)) return;
		try {
			Boolean ov = com.yourname.radaraddon.ai.acm.AcmGenomes.acmOverride(myId);
			String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"acm-on\",\"hypothesisId\":\"H-acm-off\""
					+ ",\"location\":\"FighterAirPilot.tickAcm\",\"message\":\"acm path\""
					+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
					+ "\"myId\":" + myId + ",\"on\":" + on + ",\"elig\":" + elig + ",\"took\":" + took
					+ ",\"ov\":" + (ov == null ? "\"null\"" : String.valueOf(ov.booleanValue()))
					+ ",\"hold\":" + benchHoldFire(myId)
					+ ",\"why\":\"" + (why == null ? "" : why.replace('\"', '\'')) + "\"}}\n";
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}

	private static long shipIdOf(ServerLevel sl, BlockPos worldPosition) {
		Object ship = sl == null || worldPosition == null ? null : VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
	}

	private static boolean benchTargetLive(ServerLevel sl, long id) {
		if (sl == null || id == 0L) return false;
		Object ship = VS2ReflectionHelper.getShipById(sl, id);
		Vec3 p = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		if (p == null || !Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)) return false;
		if (Math.abs(p.x) > 1.0e6 || Math.abs(p.z) > 1.0e6 || Math.abs(p.y) > 4096.0) return false;
		return Math.hypot(p.x, p.z) >= 8.0 || p.y >= 4.0;
	}

	private void cruiseHold(ServerLevel sl, Object ship, BlockPos worldPosition, long myId, String why) {
		if (origin(sl, worldPosition) == null) {
			return;
		}
		keepLevelRun(sl, ship, worldPosition);
		if (graphSteer) {
			driveLegacyFlight(sl, ship, worldPosition, graphDx, graphDy, graphDz, graphSpd);
			graphSteer = false;
		}
		// #region agent log
		if ((tickCounter % 40) == 0) {
			try {
				Vec3 own = origin(sl, worldPosition);
				String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-winner\""
						+ ",\"location\":\"FighterAirPilot.cruiseHold\",\"message\":\"cruise\""
						+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
						+ "\"myId\":" + myId + ",\"why\":\"" + why + "\",\"tgt\":" + targetShipId
						+ ",\"hold\":" + benchHoldFire(myId)
						+ ",\"x\":" + (own == null ? 0 : own.x) + ",\"y\":" + (own == null ? 0 : own.y)
						+ ",\"z\":" + (own == null ? 0 : own.z) + "}}\n";
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignored) {
			}
		}
		// #endregion
	}

	private void refreshGate(ServerLevel sl, BlockPos worldPosition) {
		if (targetShipId == 0L) {
			gate = BvrRadarShot.NONE;
			return;
		}
		gate = BvrRadarGate.of(sl, origin(sl, worldPosition), targetShipId);
	}

	private void noteClosure(ServerLevel sl, BlockPos worldPosition) {
		double horiz = horiz(sl, worldPosition);
		if (lastHoriz >= 0.0) {
			closure = lastHoriz - horiz;
			overshoot = horiz < 250.0 && closure > 2.0;
		} else {
			closure = 0.0;
		}
		lastHoriz = horiz;
	}

	private static int style(long myId) {
		int m = (int) (myId % 3L);
		if (m < 0) m += 3;
		return m;
	}

	private void refreshLane(ServerLevel sl, Vec3 own) {
		if (own == null || targetShipId == 0L) {
			laneBlocked = false;
			return;
		}
		if ((tickCounter % BvrAirPilot.SCAN_INTERVAL) != 1) return;
		AiAttackLane lane = AiAttackLane.choose(sl, own, new Vec3(tx, ty, tz));
		laneBlocked = lane.blocked;
		laneClimb = lane.climb;
		laneDeg = lane.deg;
	}

	private int laneMove() {
		if (laneDeg == 0) laneDeg = 50 * (sign >= 0 ? 1 : -1);
		return FighterManeuver.LANE;
	}

	private void noteShift(ServerLevel sl, Vec3 own, Vec3 nose, double horiz, boolean low, boolean blocked) {
		if (own == null || targetShipId == 0L) return;
		if (shiftOn) {
			shiftAge++;
			double nowR = Math.hypot(own.x - tx, own.z - tz);
			if (AiAttackShift.arrived(own, shiftX, shiftZ, shiftFrom, tx, tz, shiftNeed)
					|| AiAttackShift.giveUp(shiftAge, nowR, shiftRange0)) {
				shiftOn = false;
				farArm = 0;
				lockTicks = 0;
				phase = FighterAirPhase.COMMIT;
				move = FighterManeuver.PURE;
			}
			return;
		}
		boolean trying = phase == FighterAirPhase.COMMIT || phase == FighterAirPhase.LOCK;
		if (trying && nose != null && nose.y < -0.15) noseDownTicks++;
		else noseDownTicks = 0;
		boolean band = horiz >= MISSILE_MIN && horiz <= MISSILE_MAX && !low && trying;
		if (band) dryTicks++;
		else dryTicks = 0;
		if (blocked && !low && trying) blockTicks++;
		else blockTicks = 0;
		boolean want = noseDownTicks >= AiAttackShift.NOSE_DOWN_TICKS
				|| (band && dryTicks >= AiAttackShift.DRY_TICKS)
				|| blockTicks >= 100;
		if (!want) return;
		if (!AiAttackShift.roll(sl.getRandom()) || !beginShift(sl, own)) {
			dryTicks = 0;
			noseDownTicks = 0;
			blockTicks = 0;
		}
	}

	private boolean beginShift(ServerLevel sl, Vec3 own) {
		if (own == null || sl == null) return false;
		double horizNow = Math.hypot(own.x - tx, own.z - tz);
		if (horizNow > 1300.0) return false;
		double deg = AiAttackShift.rollDeg(sl.getRandom());
		if (deg < 12.0) return false;
		sign = -sign;
		double cruise = own.y;
		if (cruise < BvrAirSteer.MIN_FLOOR + BvrAirSteer.CRUISE_ABOVE) {
			cruise = BvrAirSteer.MIN_FLOOR + BvrAirSteer.CRUISE_ABOVE;
		}
		Vec3 spot = AiAttackShift.point(own, tx, tz, cruise, deg, sign);
		shiftX = spot.x;
		shiftY = spot.y;
		shiftZ = spot.z;
		shiftFrom = AiAttackLane.bearing(own.x, own.z, tx, tz);
		shiftNeed = deg;
		shiftAge = 0;
		shiftRange0 = horizNow;
		shiftOn = true;
		dryTicks = 0;
		noseDownTicks = 0;
		blockTicks = 0;
		clockLeft = 0;
		farArm = 0;
		lockTicks = 0;
		extendLeft = 0;
		phase = FighterAirPhase.COMMIT;
		move = FighterManeuver.PURE;
		return true;
	}

	private boolean tailed(ServerLevel sl, Object ship, Vec3 own, double horiz) {
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		Vec3 tvel = Vec3.ZERO;
		if (targetShipId != 0L) {
			var opt = VsShipCache.get(sl, targetShipId);
			if (opt.isPresent() && opt.get().vel() != null) tvel = opt.get().vel();
		}
		return AiTailRead.behind(own, nose, new Vec3(tx, ty, tz), tvel, horiz);
	}

	private FighterGeometry geometry(ServerLevel sl, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		Vec3 ownVel = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
		Vec3 tvel = Vec3.ZERO;
		if (targetShipId != 0L) {
			var opt = VsShipCache.get(sl, targetShipId);
			if (opt.isPresent() && opt.get().vel() != null) tvel = opt.get().vel();
		}
		return FighterGeometry.of(own, nose, new Vec3(tx, ty, tz), tvel, ownVel, closure);
	}

	private boolean ownRoundFlying(ServerLevel sl, BlockPos worldPosition, long myId) {
		if ((tickCounter % BvrAirPilot.SCAN_INTERVAL) != 0) return roundBusy;
		roundBusy = false;
		if (targetShipId == 0L) return false;
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		AABB world = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		AABB box = world != null
				? world.inflate(BvrAirPilot.INBOUND_RANGE)
				: new AABB(own, own).inflate(BvrAirPilot.INBOUND_RANGE);
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(sl, box, null);
		for (Entity e : list) {
			if (e == null || !e.isAlive() || e.tickCount >= 80) continue;
			if (e.getPersistentData().getLong("ai_target_ship") != targetShipId) continue;
			long launch = IncomingMunitionFilter.resolveLaunchShip(sl, e);
			long host = e.getPersistentData().getLong("radaraddon_host_ship");
			if (launch != myId && host != myId) continue;
			roundBusy = true;
			return true;
		}
		return false;
	}

	private boolean noseOn(ServerLevel sl, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		return BvrShotWindow.noseOn(own, nose, new Vec3(tx, ty, tz));
	}

	private double horiz(ServerLevel sl, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		if (own == null) {
			return Double.POSITIVE_INFINITY;
		}
		return Math.hypot(tx - own.x, tz - own.z);
	}

	private static Vec3 origin(ServerLevel sl, BlockPos worldPosition) {
		return VsShipCache.getRadarWorldPos(sl, worldPosition);
	}

	private void refreshChaff(ServerLevel sl, BlockPos worldPosition) {
		if (chaffScanLeft > 0) {
			chaffScanLeft--;
			return;
		}
		chaffScanLeft = BvrAirPilot.CHAFF_SCAN;
		chaffPos.clear();
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		if (ship == null) return;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) return;
		BvrAirChaffScan.collect(sl, yard, chaffPos);
	}

	private void fireChaff(ServerLevel sl) {
		if (!chaffPos.isEmpty()) {
			// #region agent log
			try {
				long now = System.currentTimeMillis();
				if (now - LAST_CHAFF_LOG > 1500L) {
					LAST_CHAFF_LOG = now;
					String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"G2\",\"location\":\"FighterAirPilot.fireChaff\",\"message\":\"drop\",\"data\":{\"n\":"
							+ chaffPos.size() + ",\"left\":" + chaffLeft
							+ "},\"timestamp\":" + now + ",\"runId\":\"fox-guide\"}\n";
					if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.write(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
							line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
							java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
				}
			} catch (Throwable ignored) {
			}
			// #endregion
		}
		for (BlockPos p : chaffPos) {
			CountermeasureLauncherOps.tryFireCommanded(sl, p);
		}
	}

	private boolean heliShellInbound(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		if (own == null) {
			return false;
		}
		AABB world = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		double range = 640.0;
		AABB box = world != null ? world.inflate(range) : new AABB(own, own).inflate(range);
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(sl, box, null);
		for (Entity e : list) {
			if (e == null || !e.isAlive()) {
				continue;
			}
			if (!heliIncomingShell(e)) {
				continue;
			}
			long launch = IncomingMunitionFilter.resolveLaunchShip(sl, e);
			long host = e.getPersistentData().getLong("radaraddon_host_ship");
			if ((launch != 0L && launch == myId) || (host != 0L && host == myId)) {
				continue;
			}
			Vec3 vel = e.getDeltaMovement();
			if (vel.lengthSqr() < 0.01) {
				continue;
			}
			Vec3 toUs = own.subtract(e.position());
			if (toUs.lengthSqr() > 1.0e-8 && vel.normalize().dot(toUs.normalize()) < 0.08) {
				continue;
			}
			return true;
		}
		return false;
	}

	private static boolean heliIncomingShell(Entity e) {
		String n = e.getClass().getName().toLowerCase();
		if (n.contains("contraption") || n.contains("minecart") || n.contains("boat")
				|| n.contains("player") || n.contains("armorstand")) {
			return false;
		}
		if (e instanceof net.minecraft.world.entity.player.Player) {
			return false;
		}
		if (e instanceof Projectile) {
			return true;
		}
		return n.contains("autocannon") || n.contains("cannon") || n.contains("shell")
				|| n.contains("shot") || n.contains("bullet") || n.contains("projectile")
				|| n.contains("cbc") || AamKind.isAamClassName(e.getClass().getName());
	}

	private boolean raidInbound(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		AABB world = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		double range = 480.0;
		AABB box = world != null
				? world.inflate(range)
				: new AABB(own, own).inflate(range);
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(sl, box, null);
		for (Entity e : list) {
			if (e == null || !e.isAlive()) {
				continue;
			}
			if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, myId, own, e)) {
				continue;
			}
			boolean munition = e instanceof Projectile
					|| AamKind.fromEntity(e).isAam()
					|| AamKind.isAamClassName(e.getClass().getName());
			if (!munition) {
				continue;
			}
			Vec3 vel = e.getDeltaMovement();
			if (vel.lengthSqr() > 1.0e-8) {
				Vec3 toUs = own.subtract(e.position());
				if (toUs.lengthSqr() > 1.0e-8 && vel.normalize().dot(toUs.normalize()) < 0.12) {
					continue;
				}
			}
			return true;
		}
		return false;
	}

	private boolean hasInbound(ServerLevel sl, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		AABB world = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		AABB box = world != null
				? world.inflate(BvrAirPilot.INBOUND_RANGE)
				: new AABB(own, own).inflate(BvrAirPilot.INBOUND_RANGE);
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(sl, box, null);
		for (Entity e : list) {
			if (e == null || !e.isAlive()) continue;
			if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, myId, own, e)) continue;
			long launch = IncomingMunitionFilter.resolveLaunchShip(sl, e);
			if (launch != 0L && TaovAllyIff.isSameTeamOrAlly(sl, myId, launch)) continue;
			AamKind kind = AamKind.fromEntity(e);
			if (!kind.isAam() && !AamKind.isAamClassName(e.getClass().getName())) continue;
			Vec3 vel = e.getDeltaMovement();
			if (vel.lengthSqr() > 1.0e-8) {
				Vec3 toUs = own.subtract(e.position());
				if (toUs.lengthSqr() > 1.0e-8 && vel.normalize().dot(toUs.normalize()) < 0.12) continue;
			}
			return true;
		}
		return false;
	}

	private void pulse(ServerLevel sl, BlockPos worldPosition, long myId) {
		boolean arming = targetShipId != 0L && (
				(roundsLeft > 0 && (phase == FighterAirPhase.LOCK || farArm > 0))
				|| (graphBvr && bvrLockOn && farLeft > 0 && !DsContactKind.ship(tgtKind)));
		if (!arming) {
			if (warnOn) {
				AiLockWarnServer.pulse(sl, worldPosition, myId, targetShipId, null, 0, 1, false);
				warnOn = false;
			}
			return;
		}
		int left;
		int total;
		if (graphBvr && bvrLockOn) {
			left = 1;
			total = LOCK_TICKS;
		} else if (phase == FighterAirPhase.LOCK) {
			left = Math.max(1, LOCK_TICKS - lockTicks);
			total = LOCK_TICKS;
		} else {
			left = Math.max(1, FAR_ARM_TICKS - farArm);
			total = FAR_ARM_TICKS;
		}
		AiLockWarnServer.pulse(sl, worldPosition, myId, targetShipId, new Vec3(tx, ty, tz), left, total, true);
		warnOn = true;
	}

	/**
	 * PL-008 ACM hook (the only one). Off (default) or not an air-to-air airframe: returns false and the old
	 * paths below run unchanged. On: fair perception + envelope fire control + missile defense decide, and this
	 * class only applies the command (TAOV takeover, rack launch inside AcmPilot, dispensers, nose gun).
	 */
	private boolean tickAcm(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		// 先短路开关：关 ACM 时不跑 acmEligible（它每 20 拍扫一次直升机机体）。
		if (!AcmToggle.enabled(sl, myId) || !acmEligible(sl, worldPosition, myId)) {
			if (acm != null) {
				acm.release(sl, worldPosition);
				acm = null;
			}
			return false;
		}
		if (acm == null) {
			acm = new AcmPilot(myId);
			if (warnOn) {
				AiLockWarnServer.pulse(sl, worldPosition, myId, targetShipId, null, 0, 1, false);
				warnOn = false;
			}
		}
		DsProgram prog = DsHooks.programOf(myId);
		if (prog instanceof DsGraphProgram && tickCounter % 40 == 0) {
			DsTaovTuneApply.apply(sl, myId, (DsGraphProgram) prog);
		}
		AcmCommand cmd = acm.tick(sl, worldPosition, ship, tickCounter, noseGun.ammoAvailable(sl, ship));
		if (cmd == null || !cmd.finite()) {
			// #region agent log
			noteAcmGate(myId, true, true, true, "acm-null");
			// #endregion
			cruiseHold(sl, ship, worldPosition, myId, "acm-null");
			return true;
		}
		// Actuator boundary: AcmCommand.speed is blocks/tick (AcmUnits), TAOV takes blocks/second.
		TaovAirFlightBridge.tickTakeover(sl, ship, cmd.dx, cmd.dy, cmd.dz, AcmUnits.toTaovSpeed(cmd.speed));
		if (cmd.decoy != AcmCommand.DECOY_NONE) {
			dumpRackDecoys(sl, worldPosition);
			// #region agent log
			try {
				String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"m39\",\"hypothesisId\":\"H2\""
						+ ",\"location\":\"FighterAirPilot.tickAcm\",\"message\":\"decoy\""
						+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{\"ship\":" + myId
						+ ",\"decoy\":" + cmd.decoy + ",\"mode\":\""
						+ (cmd.mode == null ? "" : cmd.mode.replace('\"', '\'')) + "\"}}\n";
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignored) {
			}
			// #endregion
		}
		if (!benchHoldFire(myId) && acm.gunTarget() != 0L) {
			double[] g = acm.gunAim();
			Vec3 aim = new Vec3(g[0], g[1], g[2]);
			noseGun.fireLearned(learnLease(sl, myId), sl, ship, myId, aim,
					new Vec3(g[3] * 20.0, g[4] * 20.0, g[5] * 20.0), AiNoseGun.MIN_DOT);
			noseGunPulse = true;
			if (tickCounter % 10 == 0) {
				AiGunStrafe.fire(sl, VS2ReflectionHelper.getShipyardAABB(ship), aim);
			}
		}
		// #region agent log
		noteAcmGate(myId, true, true, true, cmd.mode == null ? "acm" : cmd.mode);
		// #endregion
		return true;
	}

	/**
	 * ACM decoys: only the aircraft's real rack dispensers (CountermeasureLauncherOps). No dispenser -> no decoys;
	 * all AI modes share the physical dispenser; no synthetic decoy fallback.
	 */
	private void dumpRackDecoys(ServerLevel sl, BlockPos worldPosition) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		long now = sl.getGameTime();
		if (now - lastChaffFireTick < 8L) {
			return;
		}
		chaffScanLeft = 0;
		refreshChaff(sl, worldPosition);
		boolean fired = false;
		for (BlockPos p : chaffPos) {
			if (CountermeasureLauncherOps.tryFireCommanded(sl, p)) {
				fired = true;
			}
		}
		if (fired) {
			lastChaffFireTick = now;
		}
	}

	/** Air-to-air airframes only: not helicopters, AGM/heli graphs or pure bomber graphs. Cached 1 s. */
	private boolean acmEligible(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (acmEligibleAt != Integer.MIN_VALUE && tickCounter - acmEligibleAt < 20 && tickCounter >= acmEligibleAt) {
			return acmEligible;
		}
		acmEligibleAt = tickCounter;
		boolean ok = !DsHeliAirframe.around(sl, worldPosition) && !DsHeliAirframe.aroundAgm(sl, worldPosition);
		DsProgram prog = DsHooks.programOf(myId);
		if (ok && prog instanceof DsGraphProgram) {
			DsGraphProgram g = (DsGraphProgram) prog;
			boolean air = DsGraphProgram.looksLikeBvr(g) || DsGraphProgram.looksLikeFox2(g);
			if (DsGraphProgram.looksLikeHeliAgm(g) || DsGraphProgram.looksLikeHeliGun(g) || DsGraphProgram.looksLikeAgm(g)) {
				ok = false;
			} else if (!air && DsGraphProgram.looksLikeBomber(g)) {
				ok = false;
			}
		}
		acmEligible = ok;
		return ok;
	}

	public void onRemoved(ServerLevel sl, BlockPos worldPosition) {
		if (acm != null) {
			acm.release(sl, worldPosition);
			acm = null;
		}
		// S0 (TK-006): the brain is gone (broken, unloaded, ghost dropped): TAOV flies the hull again instead of the last direction we
		// wrote. Only our own LEGACY lease: a campaign / ace holder keeps it.
		if (sl != null && taovShipId > 0L && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			Object hull = VS2ReflectionHelper.getLoadedShipById(sl, taovShipId);
			if (hull != null) TaovAirFlightBridge.release(sl, hull, com.yourname.radaraddon.compat.taov.TaovPilotOwner.LEGACY);
		}
		learnRemoved = true;
		DsLearnPilot.retire(learnLease, learnLevel == null ? 0 : learnLevel.getGameTime());
		if (sl != null && worldPosition != null) {
			if (warnOn) {
				AiLockWarnServer.pulse(sl, worldPosition, 0L, targetShipId, null, 0, 1, false);
				warnOn = false;
			}
			RadarRegistry.unregisterTracking(sl, worldPosition);
		}
	}

	public void save(CompoundTag tag) {
		if (tag == null) return;
		tag.putLong("dsV2Ground", composedGroundId);
        tag.putLong("dsV2Air", composedAirId);
        tag.putInt("dsV2BombLeft", bombSalvoLeft);
        tag.putInt("dsV2BombCool", bombSalvoCool);
        tag.putString("ftr_phase", phase.name());
		tag.putInt("ftr_left", roundsLeft);
		tag.putInt("ftr_lock", lockTicks);
		tag.putInt("ftr_assess", assessLeft);
		tag.putInt("ftr_sign", sign);
		tag.putLong("ftr_tgt", targetShipId);
		tag.putDouble("ftr_tx", tx);
		tag.putDouble("ftr_ty", ty);
		tag.putDouble("ftr_tz", tz);
		tag.putDouble("ftr_en", gunEnergy);
		tag.putInt("ftr_chaff", chaffLeft);
		tag.putInt("ftr_far", farLeft);
		tag.putInt("ftr_foxn", foxLeft);
	}

	public void load(CompoundTag tag) {
		if (tag == null) return;
        composedGroundId = tag.getLong("dsV2Ground");
        composedAirId = tag.getLong("dsV2Air");
        bombSalvoLeft = tag.getInt("dsV2BombLeft");
        bombSalvoCool = Math.max(0, tag.getInt("dsV2BombCool"));
		phase = parse(tag.getString("ftr_phase"));
		if (tag.contains("ftr_left")) {
			roundsLeft = Math.max(0, Math.min(BvrRadarGate.ROUNDS, tag.getInt("ftr_left")));
		} else {
			roundsLeft = BvrRadarGate.ROUNDS;
		}
		lockTicks = Math.max(0, tag.getInt("ftr_lock"));
		assessLeft = Math.max(0, tag.getInt("ftr_assess"));
		sign = tag.getInt("ftr_sign") < 0 ? -1 : 1;
		targetShipId = tag.getLong("ftr_tgt");
		if (tag.contains("ftr_en")) {
			gunEnergy = tag.getDouble("ftr_en");
			if (gunEnergy < 0.0) {
				gunEnergy = 0.0;
			}
			if (gunEnergy > 1.0) {
				gunEnergy = 1.0;
			}
		} else {
			gunEnergy = 1.0;
		}
		if (tag.contains("ftr_chaff")) {
			chaffLeft = Math.max(0, Math.min(DsGunEnergy.CHAFF, tag.getInt("ftr_chaff")));
		} else {
			chaffLeft = DsGunEnergy.CHAFF;
		}
		if (tag.contains("ftr_far") || tag.contains("ftr_foxn")) {
			farLeft = Math.max(0, Math.min(BVR_FAR_ROUNDS, tag.getInt("ftr_far")));
			foxLeft = Math.max(0, Math.min(BVR_FOX_ROUNDS, tag.getInt("ftr_foxn")));
			bvrAmmoOn = true;
			bvrAmmoLoaded = true;
		}
		tx = tag.getDouble("ftr_tx");
		ty = tag.getDouble("ftr_ty");
		tz = tag.getDouble("ftr_tz");
	}

	private static FighterAirPhase parse(String name) {
		if ("LOCK".equals(name)) return FighterAirPhase.LOCK;
		if ("YOYO".equals(name)) return FighterAirPhase.YOYO;
		if ("CRANK".equals(name)) return FighterAirPhase.CRANK;
		if ("ASSESS".equals(name)) return FighterAirPhase.ASSESS;
		if ("NOTCH".equals(name)) return FighterAirPhase.NOTCH;
		if ("DRY".equals(name)) return FighterAirPhase.DRY;
		return FighterAirPhase.COMMIT;
	}
}
