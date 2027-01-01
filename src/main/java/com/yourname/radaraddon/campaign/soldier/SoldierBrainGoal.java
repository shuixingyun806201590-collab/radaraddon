package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.campaign.CampaignCiws;
import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.CampaignGepardGun;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.eo.OpticalChannel;
import com.yourname.radaraddon.eo.OpticalObscurants;
import com.yourname.radaraddon.guidance.ir.IrCue;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * PL-016 S8: the soldier's one goal. Each tick it fills SoldierSense, steps SoldierBrain and carries out the result: the pose
 * (entity data), a path (vanilla GroundPathNavigation through streets, doors, stairs and steps; water and drops avoided by the
 * soldier's path maluses), the look, and the shot (SoldierFire). Expensive looks - target pick with line-of-sight rays, the
 * friendly-in-line check, cover search - run on SoldierPathBudget's distance cadence; path searches take from its per-tick budget;
 * a soldier far from every player does nothing. Top-level class (tick path); server thread.
 */
public final class SoldierBrainGoal extends Goal {
    /** A squad member counts as "at its point" this close (blocks, horizontal). */
    static final double AT_GOAL = 4.0;
    /** A goal farther than this is walked to through waypoints (the path search covers about the follow range). */
    static final double LEG = 40.0;
    static final double WALK = 1.15, RUN = 1.50;
    /** SOLDIER-2: flank offset beside the target, and how far ahead to look for the next cover when moving up. */
    static final double FLANK = 10, AHEAD = 6;

    /** SOLDIER-4D1: the soldier as body (side, squad, group) and its mob (navigation, looks, position). */
    private final SoldierBody body;
    private final net.minecraft.world.entity.PathfinderMob s;
    private SoldierBrain brain;
    private final SoldierSense sense = new SoldierSense();
    private Random rng;
    private final InfantryMoveState urban=new InfantryMoveState();
    private SoldierWorld world;
    private long nextLook, nextPath;
    private int lastGo = -1;
    // target as of the last look
    private UUID person, supportToken;
    /** SOLDIER-4D2a: the target is another side's soldier (its UUID; never the town's memory). */
    private UUID npc;
    private final SoldierMob[] closeCandidates=new SoldierMob[3];
    private long closeUntil, nextSidestep, nextFireReport;
    private String shotBlock;
    private long ship;
    private Vec3 aim, lastSeen, shipRef;
    /** SOLDIER-2: a spot to move up to under fire, the current patrol spot, a detour around a jam (until detourUntil). */
    private Vec3 tactic, patrol, detour;
    /** SOLDIER-2b: where to look for a lost player - its own last sighting, else a cell of the town's search (SoldierSearch). */
    private Vec3 hunt;
    private long detourUntil;
    private final SoldierStuck stuck = new SoldierStuck();
    private int lastState = -1;
    /** SOLDIER-3 (CS2 duels): ticks stood still, the chosen peek's spot and where it started, the sighting before the last. */
    private int stopTicks, lastPeek;
    /** User 11-09: an RPG soldier's chosen spot to shell (a player's last seen spot) and until when it tries. */
    private Vec3 shellAt;
    private long shellUntil;
    private Vec3 peekSpot, peekOrigin, seenPrev, shipVel;
    private long seenPrevAt, seenAt;
    private Vec3 lastHunt;
    private int[] cover, window, rejected;
    private Vec3 windowWatch;
    private long nextWindow, windowUntil;
    private boolean posted;
    private long pathRetry, lastReport = -100, nextCoverProbe;
    private boolean failedPath, retreatPath, crawl, deploy;
    private long nextLowCheck, settleUntil;
    private String pathStatus = "idle";
    private IrCue cue;
    /** SOLDIER-4A: own sighting (not a trade's killer spot); hand-sign until; the squad duck this soldier follows (serial) and its own timers. */
    private boolean seenOwn;
    private long signalUntil, duckStart;
    private int duckSerial = -1, duckIgnore = -1, proneLen;
    private Vec3 duckSpot;
    private boolean duckSearched, inPosition;
    /** SOLDIER-4A-S: the pose last written and for how many ticks (SoldierPose.settle). */
    private int poseNow = SoldierPose.HOLD, poseHeld;
    /** During the shared windup and follow-through, stop firing and face the reserved landing point. */
    private boolean throwing;
    private double budgetDistance = Double.POSITIVE_INFINITY;
    private boolean rays(long tick,int count){return SoldierPathBudget.ray(tick,count,budgetDistance);}
    private boolean coverBudget(long tick){return SoldierPathBudget.cover(tick,budgetDistance);}
    private boolean mayBound(SoldierSquad squad, boolean retreating, long now) {
        if (squad == null || squad.relay.mayStart(body.member(),brain.kind == SoldierKind.LMG,retreating,now)) return true;
        // A surviving rifleman cannot wait forever for a covering partner.
        return !retreating && sense.push && !sense.atGoal && brain.kind == SoldierKind.RIFLE
                && brain.engageT >= 36 && squad.relay.unsupported(now);
    }
    private boolean assault(){
        return brain.kind==SoldierKind.RIFLE && ((body.member()&1)!=0 || s instanceof SoldierMob actor && (actor.kit()==1 || actor.kit()==2));
    }
    private SoldierGrenadeAttack grenades;
    private boolean surging;
    private Vec3 throwTo;
    /** SOLDIER-4B1: fan search for a move-up / fall-back spot: 8 blocks out to at most 12. */
    static final double FAN_MIN = 8, FAN_MAX = 12;
    /**
     * SOLDIER-4B3: the lost soldier's spot was this soldier's (or a trade on a soldier) - its hunt is a firing position near it
     * (soldierHunt, looked for once when the target was lost: huntPending until the cover budget allows); a watch from cover
     * (shoulder looks out now and then, crouched waiting); the burst sums; the debug lines' clocks.
     */
    private boolean seenSoldier, watchPeeking, coverFire, atPeekLast;
    private final SoldierChaseTrack<Vec3> track = new SoldierChaseTrack<>();
    /**
     * SOLDIER-ANIM-P (riflemen): the next peek's side (+1 / -1) as duel computed it and the side of the running one; whether this
     * peek slides (a straight run) or walks its path; the trace clock (debug) - when it started, came home, its side count.
     */
    private int nextSide, peekSide, sideCount;
    private boolean slideMode, traceOut, traceAt, traceSeen, traceHome;
    private long peekStart = Long.MIN_VALUE / 2, homeAt = Long.MIN_VALUE / 2;
    /** The trade (squad tradeAt) already written as this soldier's last seen spot: not written again (review S1). */
    private long tradeTaken = Long.MIN_VALUE / 2;
    private long nextWatch, blockedLogAt = Long.MIN_VALUE / 2, standoffLogAt = Long.MIN_VALUE / 2;
    private int crouchFor, noSight;
    /** SOLDIER-4B3: a squad's watch lasts this long after its last contact (ticks); a known threat this long; a soldier's own hunt arrives within. */
    static final int WATCH_CONTACT = 600, WATCH_THREAT = 600, CROUCH_HYST = 10;
    static final double SOLDIER_AT_HUNT = 1.0, FIREPOS_NEAR = 8, HUNT_MIN = 2, HUNT_MAX = 8, FLANK_MIN = 6;

    public SoldierBrainGoal(SoldierBody body) {
        this.body = body;
        this.s = body.mob();
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return s.isAlive() && !s.level().isClientSide && body.group().mayThink(body);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void stop() {
        if (s instanceof SoldierMob actor) actor.traverse.stop();
        stuck.clear();
        SoldierPathBudget.release(s.getId());
        var q=squadOf();
        if(q!=null)q.relay.remove(body.member());
        if (grenades != null) grenades.cancel(s.level().getGameTime());
        body.setSoldierPose(SoldierPose.HOLD);
        poseNow = SoldierPose.HOLD;
        poseHeld = 0;
        s.getNavigation().stop();
        if (s.getMoveControl() instanceof SoldierMoveControl control) control.stopSlide();
        super.stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!SoldierMob.DEBUG) { run(); return; }
        long t0 = System.nanoTime();
        run();
        SoldierCost.goal(s.level().getGameTime(), System.nanoTime() - t0);
    }

    private boolean waitingPath;
    private final int[] ownTrail=new int[24];
    private boolean followTrail(SoldierSquad squad,long now,boolean surge){
        int y=s.getBlockY();
        int n=squad.trace(now,body.goalX(),body.goalZ(),s.getBlockX(),y,s.getBlockZ(),world,ownTrail);
        if(n<3)return false;
        var nodes=new java.util.ArrayList<net.minecraft.world.level.pathfinder.Node>(n);
        for(int i=0;i<n;i++){
            int x=ownTrail[i*2],z=ownTrail[i*2+1];
            // The translated route has not been checked by vanilla's danger evaluator.
            // Let vanilla search if it crosses anything other than an ordinary clear floor.
            var at=new BlockPos(x,y,z);
            if(!s.level().isEmptyBlock(at) || !s.level().isEmptyBlock(at.above())
                    || s.level().getBlockState(at.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))return false;
            var node=new net.minecraft.world.level.pathfinder.Node(x,y,z);
            node.type=net.minecraft.world.level.pathfinder.BlockPathTypes.WALKABLE;
            nodes.add(node);
        }
        var last=new BlockPos(ownTrail[2*n-2],y,ownTrail[2*n-1]);
        if(!s.getNavigation().moveTo(new Path(nodes,last,true),surge?1.75:RUN))return false;
        SoldierPathBudget.share(now);
        SoldierPathBudget.release(s.getId());
        waitingPath=false;
        pathResult(true,now);
        return true;
    }
    private void publishTrail(SoldierSquad squad,long now){
        Path route=s.getNavigation().getPath();
        squad.lead(now,body.goalX(),body.goalZ());
        if(route==null)return;
        for(int i=Math.max(0,route.getNextNodeIndex()-1);i<route.getNodeCount();i++){
            var p=route.getNodePos(i);
            if(!squad.waypoint(p.getX(),p.getY(),p.getZ()))break;
        }
    }
    private int movementVersion;
    private long lastMotionReport=-1000;
    void interruptFlash(long now) {
        if (grenades != null) grenades.cancel(now);
        if (brain != null) {
            brain.fire = brain.suppress = brain.aiming = false;
            brain.gun.raised = brain.gun.burstLeft = 0;
            brain.onTarget = brain.lockT = 0;
            brain.lost = 1;
        }
        aim = lastSeen = shellAt = throwTo = null;
        ship = 0;
        person = npc = supportToken = null;
        cue = null;
        throwing = surging = false;
        nextLook = nextMarch = nextPath = pathRetry = 0;
        lastGo = -1;
        stuck.clear();
        SoldierPathBudget.release(s.getId());
        waitingPath = failedPath = false;
        var team = squadOf();
        if (window != null) leaveWindow(team, now);
        interruptMove(team, now, SoldierPose.flat(poseNow) ? SoldierPose.PRONE : SoldierPose.CROUCH);
    }

    private void interruptMove(SoldierSquad q,long now,int pose){
        if(q!=null)q.relay.interrupt(body.member(),now);
        if(s.getMoveControl() instanceof SoldierMoveControl mc && mc.sliding())mc.stopSlide();
        if(poseNow!=pose){poseHeld=0;poseNow=pose;}else poseHeld++;
        body.setSoldierPose(pose);
    }
    private boolean request(long now,boolean follow){
        waitingPath=!SoldierPathBudget.request(now,body.squad(),s.getId(),follow,budgetDistance);
        if(waitingPath && s instanceof SoldierMob m)m.motion.note("寻路排队",now,2);
        return !waitingPath;
    }
    private void pathResult(boolean ok,long now){
        if(s instanceof SoldierMob m)m.motion.result(ok,now);
    }
    private long nextCross, nextCover, nextBound, nextPlatform;
    /** Only redirect an existing suppressive round. Trace the lift and the
     * raised line, never spawn the round past cover or behind a ceiling. */
    private Vec3 blindMuzzle(ServerLevel level,Vec3 at,long now){
        if(!brain.suppress || !sense.seenFresh || sense.moving || !s.onGround() || deploy
                || poseNow!=SoldierPose.AIM || ship!=0 || !(s instanceof SoldierMob soldier)
                || SoldierKind.launcher(brain.kind) || now-seenAt>80)return null;
        Vec3 d=at.subtract(s.position()).multiply(1,0,1).normalize();
        Vec3 ahead=s.position().add(d.scale(.95));
        if(!SoldierGrenadeWorld.loaded(level,s.position(),ahead,1))return null;
        BlockPos block=BlockPos.containing(ahead);
        if(level.getBlockState(block).getCollisionShape(level,block).isEmpty())return null;
        boolean high=!level.getBlockState(block.above()).getCollisionShape(level,block.above()).isEmpty();
        Vec3 up=s.position().add(0,high?2.18:1.51,0);
        if(!SoldierGrenadeWorld.loaded(level,up,at,.3) || !rays(now,2))return null;
        // A short vertical ray cannot use the normal target's endpoint tolerance.
        WorldShipRayHit lift=WorldShipRayClip.clip(level,s.getEyePosition(),up,0);
        if(lift==null || !lift.miss() || !clear(level,up,at,0)
                || body.group().friendInLine(body,up,at))return null;
        soldier.cue(high?SoldierField.BLIND_HIGH:SoldierField.BLIND);
        return up;
    }

    private void run() {
        if (!(s.level() instanceof ServerLevel l) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
        if (brain == null) {
            brain = new SoldierBrain(body.kind());
            if(SoldierKind.antiArmor(brain.kind) && s instanceof SoldierMob m && m.roundReady>l.getGameTime()){
                brain.gun.rounds=0;
                brain.gun.reloadLeft=(int)Math.min(SoldierRocket.reload(m.kit()),m.roundReady-l.getGameTime());
            }
            rng = new Random(s.getUUID().getLeastSignificantBits() ^ s.getUUID().getMostSignificantBits());
            world = new SoldierWorld(l);
            // launchers cast no shot ray (the missile / rocket flies on its own); gunners' hitscan casts one per round
            sense.shotRay = SoldierKind.launcher(brain.kind) ? () -> {
                if(SoldierKind.antiArmor(brain.kind) && s instanceof SoldierMob m){
                    long tick=l.getGameTime();
                    var team=squadOf();
                    if(m.roundReady>tick || (team!=null && ship!=0 && team.armorTarget==ship && team.armorWait>tick))return false;
                    if(ship==0)return urban.fire!=null && aim==null?InfantryMoveState.safe(m,urban.fire) && rays(tick,1) && sees(l,s.getEyePosition(),urban.fire,0):shellAt!=null && sees(l,s.getEyePosition(),shellAt,0);
                    if(aim==null || !rays(tick,1) || !sees(l,s.getEyePosition(),aim,ship))return false;
                    for(ServerPlayer p:SoldierPlayers.of(l))if(CampaignIntel.playerShip(p)==ship &&
                            CampaignIntel.exempt(CampaignSavedData.get(l),p))return false;
                }
                if (supportToken == null || ship == 0) return true;
                if (!supportToken.equals(com.yourname.radaraddon.campaign.FriendlyArmor.campaignToken(l,ship))) {
                    nextLook = l.getGameTime();
                    return false;
                }
                for (ServerPlayer p : SoldierPlayers.of(l)) if (CampaignIntel.playerShip(p) == ship
                        && CampaignIntel.exempt(CampaignSavedData.get(l),p)) return false;
                return aim != null && sees(l,s.getEyePosition(),aim,ship);
            } : () -> {
                long tick = l.getGameTime();
                if (tick < settleUntil || crawl) {shotBlock="stance";return false;}
                if (brain.movingFire || brain.answering || sense.closeContact) {
                    if(aim==null || !sense.seen){shotBlock="lostSight";return false;}
                    Vec3 eye=s.getEyePosition();
                    if(!(sense.closeContact?SoldierPathBudget.closeRay(tick,2,true):rays(tick,2))){
                        shotBlock="rayBudget";return false;
                    }
                    if(body.group().friendInLine(body,eye,aim)){
                        sense.friendlyInLine=true;
                        shotBlock="friendlyInLine";return false;
                    }
                    if(!sees(l,eye,aim,ship)){
                        nextLook=tick+1;closeUntil=0;
                        shotBlock="lostSight";return false;
                    }
                    return true;
                }
                if (!deploy) {
                    if(rays(tick,1))return true;
                    shotBlock="rayBudget";return false;
                }
                Vec3 at = aim != null ? aim : lastSeen;
                if(at==null || !rays(tick,2)){shotBlock=at==null?"lostSight":"rayBudget";return false;}
                if(!sees(l,s.position().add(0,.31,0),at,ship)){shotBlock="lostSight";return false;}
                if(body.group().friendInLine(body,s.getEyePosition(),at)){shotBlock="friendlyInLine";return false;}
                return true;
            };
        }
        long now = l.getGameTime();
        if(com.yourname.radaraddon.campaign.FilmMode.hidden(person)){
            person=null;aim=null;lastSeen=null;seenPrev=null;seenOwn=false;
            nextLook=now;
            if(grenades!=null)grenades.cancel(now);
        }
        // SOLDIER-4B3: a due burst sum lands before the sleep check; the shooter killed back by it does nothing more this tick
        if (s instanceof SoldierMob m && !SoldierFire.settle(l, m, burstOver())) return;
        if (s instanceof SoldierMob stunned && now < stunned.dazedUntil) {
            s.getNavigation().stop();
            interruptMove(squadOf(), now, stunned.canStand() ? SoldierPose.CROUCH : SoldierPose.PRONE);
            return;
        }
        if (s instanceof SoldierMob actor) {
            int response=actor.motion.response(actor,now);
            if(response>=0){
                if(grenades!=null)grenades.cancel(now);
                if(window!=null)leaveWindow(squadOf(),now);
                nextMarch=nextPath=pathRetry=0;
                lastGo=-1;
                interruptMove(squadOf(),now,response);
                return;
            }
        }
        throwStep();
        if (s instanceof SoldierMob actor && actor.traverse.active()) {
            if (!s.isPassenger() && !throwing && !actor.grenadeThrowActive()) {
                interruptMove(squadOf(),now,actor.traverse.arm(now));
                return;
            }
            actor.traverse.stop();
        }
        FrontMarch front=s instanceof SoldierMob marcher?marcher.frontMarch:null;
        boolean arrived=front!=null && front.arrived(s.getX(),s.getY(),s.getZ());
        if(arrived && s instanceof SoldierMob marcher){
            marcher.frontMarch=null;
            front=null;
            s.getNavigation().stop();
            nextLook=nextPath=0;
        }else if(front!=null && front.checkLook(now,s.getX(),s.getZ()))nextLook=now;
        double near = body.group().referenceDistance(body, l);
        budgetDistance=near;
        SoldierSquad team=squadOf();
        boolean closeLook=!s.isPassenger() && !(s instanceof FriendlySoldier f && f.boarding())
                && !SoldierKind.launcher(brain.kind) && (((now+s.getId())&3)==0 || body.hitDirectlySince(1))
                && SoldierBodies.urban(body) && acquireClose(l,team,now);
        boolean urgent=npc!=null && now<closeUntil;
        int frontAction=-1;
        if(s instanceof SoldierMob actor){
            if(actor.ashFogWalker())actor.bionic().filtered(l,actor);
            int action=actor.motion.update(actor,team,now);
            if(SoldierMob.DEBUG && now-lastMotionReport>=100 && (actor.motion.active(now) || action>=0)){
                lastMotionReport=now;
                RadarAddonMod.LOGGER.info("[Soldier] {}",actor.motion.trace(actor));
            }
            if(actor.motion.version()!=movementVersion){
                movementVersion=actor.motion.version();
                nextMarch=nextPath=pathRetry=0;lastGo=-1;detour=null;tactic=null;cover=null;
                failedPath=false;slideMode=false;peekSpot=peekOrigin=null;
                if(window!=null)leaveWindow(team,now);
            }
            // A nearby attacker interrupts assembly and pin pauses. Leave a dive or roll intact.
            if(front!=null)frontAction=action;
            else if(action>=0 && !(urgent && (action==SoldierPose.HOLD || action==SoldierPose.CROUCH))){
                if(grenades!=null)grenades.cancel(now);
                interruptMove(team,now,action);
                return;
            }
        }
        boolean remote=SoldierPathBudget.asleep(near);
        boolean awake=front!=null || urgent || team!=null && (team.relay.group()>=0
                || team.inContact(now) || team.skipPick(now) || now-team.mind.stress.lastEvent()<=60);
        // A sleeping squad still gets staggered, ray-budgeted sight checks. No remote path search on a miss.
        boolean scouted=false;
        if(remote && !awake && near<=512 && !s.isPassenger()
                && !(s instanceof FriendlySoldier boarding && boarding.boarding())){
            if(aim==null && now>=nextLook && Math.floorMod(now+s.getId(),24)==0 && rays(now,lookRays(l))){
                nextLook=now+SoldierPathBudget.look(near);
                look(l,team,now,!SoldierKind.antiArmor(brain.kind));
                scouted=true;
            }
            awake=aim!=null;
        }
        boolean transit=s instanceof FriendlySoldier f && f.marching();
        if(s.isPassenger() || s instanceof FriendlySoldier walker && walker.boarding() || remote && !awake){
            if(grenades!=null)grenades.cancel(now);
            boolean travel=transit || body.hasGoal() && Math.hypot(body.goalX()-s.getX(),body.goalZ()-s.getZ())>2;
            if(!s.isPassenger() && travel){
                if(transit || waitingPath || (now+s.getId())%5==0)march(l,now);
            }else s.getNavigation().stop();
            interruptMove(team,now,marchPose());
            return;
        }
        if (s.isInWater() && rng.nextFloat() < 0.8f) s.getJumpControl().jump();
        // Reserve the basic look first. Individual sight checks and the shot draw from the remaining budget.
        // SOLDIER-ANIM-P: a rifleman peeking in its cycle looks every tick (target and line of sight only)
        boolean peekLook = brain.tempo && brain.state == SoldierBrain.PEEK;   // (review S6: watch looks too)
        boolean lookNow = now >= nextLook || peekLook;
        if (closeLook) {
            nextLook=now+4;
        } else if (scouted || lookNow && rays(now, lookRays(l))) {
            nextLook = now + SoldierPathBudget.look(near);
            if(!scouted)look(l, team, now, peekLook);
            // SOLDIER-4B3 (review M3): a watch look comes back only after a look from the lean-out cell
            if (watchPeeking && atPeekLast) sense.peekLook = 0;
        } else {
            if (peekLook) SoldierCost.peekDenied(now);
            follow(l);
        }
        if(frontAction>=0 && !(aim!=null && (frontAction==SoldierPose.HOLD || frontAction==SoldierPose.CROUCH))){
            if(grenades!=null)grenades.cancel(now);
            interruptMove(team,now,frontAction);
            return;
        }
        boolean anti = SoldierKind.antiAir(brain.kind);
        if (anti && aim != null && brain.state == SoldierBrain.ENGAGE && brain.gun.shouldered() && now % 2 == 0) cue = SoldierFire.seek(l, body, aim, ship);
        if (aim == null) cue = null;

        if (SoldierKind.antiArmor(brain.kind)) shell(l, now);
        sense.closeContact=aim!=null && npc!=null && now<closeUntil;
        if(s instanceof SoldierMob unit)urban.update(l,unit,team,world,now,aim,aim!=null && (person!=null || ship!=0 || sense.closeContact),kitRange(brain.kind));
        Vec3 fireAt = aim != null ? aim : urban.fire!=null?urban.fire:shellAt;
        if(!sense.closeContact && s instanceof FriendlySoldier walker && (walker.passingDoor() || walker.windowMoving() ||
                fireAt==null && (walker.inLine() || walker.indoors()))){
            march(l,now);
            interruptMove(team,now,marchPose());
            return;
        }
        sense.target = fireAt != null;
        sense.seen = aim != null;
        sense.targetDist = fireAt == null ? 0 : s.getEyePosition().distanceTo(fireAt);
        sense.locked = cue != null;
        sense.goal = body.hasGoal();
        // A four-block arrival radius originally swallowed every slot of a five-person formation.
        double arrival=s instanceof FriendlySoldier f && (f.objective!=null || f.attack!=null || f.following) ? 1.35 : AT_GOAL;
        sense.atGoal = body.hasGoal() && Math.hypot(s.getX() - body.goalX(), s.getZ() - body.goalZ()) <= arrival;
        sense.hurt = body.recentlyHurt();
        sense.newHit = body.hitDirectlySince(2);   // SOLDIER-ANIM-P: hit this tick (or late in the last)
        sense.coverNear = cover != null;
        Vec3 threat = coverThreat(fireAt,now);
        sense.inCover = threat != null && SoldierCover.covered(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), threat.x, threat.z);
        double[] aside = body.group().aside(body);
        sense.yieldTank = aside != null;
        sense.moving = !s.getNavigation().isDone();
        // SOLDIER-2: the squad's bounding turn, hunting the last seen spot, the patrol spot
        SoldierSquad squad = body.group().squad(body);
        if (squad != null && aim != null && now == seenAt) squad.sawEnemy(now, npc != null);   // SOLDIER-4B3: of a soldier or not
        // SOLDIER-4B1: falling back / holding the point (no hunt, angle, peek, patrol); on the way back every kind bounds
        boolean fallback = squad != null && squad.skipPick(now), retreating = squad != null && squad.retreating(now);
        sense.fallback = fallback;
        sense.retreating = retreating;
        sense.breakContact = retreating && (now - squad.retreatSince >= SoldierRetreat.MAX_RUN - 120
                || now - squad.retreatSince >= 25 && squad.relay.unsupported(now));
        sense.throwing = throwing;
        sense.relayMove = squad != null;
        sense.assault = assault();
        sense.push = !fallback && !retreating && sense.goal && !body.followPriority()
                && (s instanceof FriendlySoldier ally
                    ? !ally.following && ally.hold == null && !ally.logisticsRecall
                      && (ally.objective != null || ally.attack != null || ally.onFront())
                    : squad != null && squad.town >= 0 && squad.objective >= 0 &&
                      (com.yourname.radaraddon.campaign.CampaignCitySiege.holder(squad.town,squad.objective)
                            != com.yourname.radaraddon.campaign.siege.SiegeCapture.FOE
                       || !com.yourname.radaraddon.campaign.CampaignCitySiege.quietSector(squad.town,squad.objective)));
        // An arrived field squad may walk its assigned arc until contact or a new order.
        boolean localWatch=squad!=null && squad.route!=null && !squad.inContact(now) && aim==null
                && !retreating && !fallback && !squad.searching
                && (s instanceof FriendlySoldier ally ? ally.postGroup!=null && ally.homeSector>=SiegePosts.FIELD_BASE
                    && ally.autonomous() && ally.attack==null : squad.town>=0
                    && com.yourname.radaraddon.campaign.CampaignCitySiege.battle(squad.town)!=null);
        if(localWatch)sense.push=false;
        if(front!=null && !fallback){sense.push=true;sense.atGoal=false;tactic=null;}
        sense.supporting = squad != null && squad.relay.supporting(body.member(), now);
        sense.mayMove = mayBound(squad,retreating,now);
        if (brain.state == SoldierBrain.ADVANCE && retreatPath != retreating) tactic = null;
        if (now >= pathRetry) failedPath = false;
        if (tactic != null && squad != null && !squad.claims.free(tactic.x, tactic.y, tactic.z, body.member(), now)) tactic = null;
        if (cover != null && squad != null && !squad.claims.free(cover[0]+.5, cover[1], cover[2]+.5, body.member(), now)) cover = null;
        windows(l, squad, now);
        sense.floorMove = window != null;
        sense.posted = posted;
        sense.coverNear = cover != null;
        sense.committedCover = brain.state == SoldierBrain.COVER && cover != null;
        sense.arrived = brain.state == SoldierBrain.ADVANCE ? tactic != null && reached(tactic)
                : cover != null && reached(new Vec3(cover[0]+.5, cover[1], cover[2]+.5));
        sense.sprint = cover != null && !sense.inCover && !sense.arrived;
        sense.proactive = (coverFire && sense.sprint || window != null && !posted) && !sense.fallback && !body.followPriority()
                && !sense.committedCover && brain.state != SoldierBrain.ADVANCE && !brain.cycle && !failedPath;
        if (cover == null) sense.firePosNear = false;
        sense.tacticPoint = tactic != null;
        // SOLDIER-4B3 (B3 3): a lost soldier is hunted only to a firing position near its spot (none: stay; SoldierChase)
        if(front==null)chase(l, now, squad);
        boolean chaseSoldier = seenSoldier && lastSeen != null;
        hunt = SoldierChase.hunt(aim != null || fallback, chaseSoldier, lastSeen, track.hunt(), now % 20 == s.getId() % 20, () -> body.group().searchSpot(body, now), hunt);
        sense.searchPoint = hunt != null;
        sense.atSearch = hunt != null && (!chaseSoldier || Math.abs(hunt.y-s.getY()) < 1) && Math.hypot(s.getX() - hunt.x, s.getZ() - hunt.z) <= (chaseSoldier ? SOLDIER_AT_HUNT : 3);
        sense.lastKnown = SoldierChase.lastKnown(seenSoldier, lastSeen != null);
        sense.weak = s.getHealth() < s.getMaxHealth() * 0.5f;   // SOLDIER-4B3 (B3 1): no move up under half health
        // (SOLDIER-ANIM-P: not while peeking from it - a wide swing goes over 3 blocks out and the home cell stays claimed)
        // review M3 / M6: only a rifleman's peek and way back (waiting it stands in its cell: refresh renews the claim)
        boolean peeking = brain.tempo && (brain.state == SoldierBrain.PEEK || brain.state == SoldierBrain.RETURN);
        if (squad != null && !peeking && (now + s.getId()) % 20 == 0) squad.claims.refresh(body.member(), s.getX(), s.getY(), s.getZ(), now);
        // SOLDIER-2b: walking the squad's patrol loop counts as holding the objective (no running back to its seed)
        double[] wp = squad != null && !sense.push && !fallback && !squad.inContact(now) && !squad.searching ? squad.waypoint() : null;
        if (wp != null && Math.hypot(s.getX() - body.goalX(), s.getZ() - body.goalZ()) < 60) {
            sense.atGoal = true;
            Vec3 want = patrolAt(l, wp);
            if (patrol == null || want != null && patrol.distanceToSqr(want) > 9) patrol = want;
        }
        sense.atPatrol = patrol != null && Math.hypot(s.getX() - patrol.x, s.getZ() - patrol.z) <= 2.5;
        // SOLDIER-3: counter-strafe (stood still), peeks from cover (shoulder / wide swing), trades when a squad mate fell
        var dm = s.getDeltaMovement();
        stopTicks = dm.x * dm.x + dm.z * dm.z < 0.0004 ? stopTicks + 1 : 0;
        sense.stoppedTicks = stopTicks;
        // SOLDIER-4B3: a watch from cover - no target, a way to watch (a fresh threat, else the body's watch point), the squad in a
        // fight within 30 s; after a soldier contact it does not patrol
        Vec3 watchAt = null;
        if (aim == null && !SoldierKind.launcher(brain.kind) && squad != null && now - squad.lastContact <= WATCH_CONTACT) {
            Vec3 t = body.threat();
            watchAt = t != null && now - body.threatAt() <= WATCH_THREAT ? t : body.watchPoint(l);
        }
        boolean watch = watchAt != null && SoldierCover.covered(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), watchAt.x, watchAt.z);
        sense.noPatrol = SoldierChase.noPatrol(watch, squad != null && squad.lastContactSoldier && !localWatch);
        if(front!=null && !fallback){
            long target=aim==null?0:SoldierTargets.keepId(person!=null?bits(person):0,npc!=null?bits(npc):0,ship);
            front.guide(sense,brain,squad,body.member(),now,target);
        }
        // crouched while waiting, and through a watch look's way back (review S7: no stand-up flicker between looks)
        boolean wantCrouch = watch && (brain.state == SoldierBrain.HOLD && !sense.moving || brain.watchCycle);
        if (wantCrouch == sense.crouchWait || brain.watchCycle) crouchFor = 0;   // review S11: no flip during a watch look
        else if (++crouchFor >= CROUCH_HYST) { sense.crouchWait = wantCrouch; crouchFor = 0; }
        duel(l, now, squad, watch ? watchAt : null);
        duck(l, now, squad);
        if (s instanceof SoldierMob mob) {
            if (grenades == null) grenades = new SoldierGrenadeAttack(mob);
            // Only actual, current own sight: follow() and trades can update aim/lastSeen without another sight ray.
            if (seenOwn && seenAt == now && body.threatAt() == now && ship == 0)
                grenades.observe(npc != null ? npc : person, body.threat(), now);
            boolean permitted = !urban.mute && mob.pose() != SoldierPose.PRONE && s.isAlive() && s.onGround() && !s.isPassenger() && !s.isInWater() && !s.isInLava()
                    && !sense.yieldTank && !sense.retreating && sense.duck == SoldierThreats.NONE && !sense.duckProne
                    && !sense.newHit && (!brain.gun.reloading() || SoldierKind.antiArmor(mob.kind())) && body.group().mayThink(body);
            grenades.reloading(brain.gun.reloading() || mob.roundReady>now);
            grenades.tick(l, squad, now, permitted, throwing || mob.smokeReserved);
            sense.throwing |= mob.grenadeThrowActive();
        }
        // SOLDIER-4A #3 (after duel: a trade's killer spot is not an own sighting): a squad mate of the other team is moving up
        // right now while this one covers; own sighting within 100 ticks; nobody of ours on the line to that spot
        sense.overwatch = sense.supporting || squad != null && squad.overwatch(body.member(), now);
        sense.seenFresh = lastSeen != null && seenOwn && now - seenAt <= 100;
        // Re-check the last firing lane for both kinds of suppressive fire.
        if (aim == null && lastSeen != null && (brain.kind == SoldierKind.RIFLE || brain.kind == SoldierKind.LMG)) sense.friendlyInLine = body.group().friendInLine(body, s.getEyePosition(), lastSeen);
        if(aim==null && urban.fire!=null)sense.friendlyInLine=body.group().friendInLine(body,s.getEyePosition(),urban.fire);
        if(urban.mute && !sense.closeContact)brain.gun.cooldown=Math.max(brain.gun.cooldown,2);
        if(s instanceof SoldierMob actor && !sense.throwing){
            if(sense.friendlyInLine && now>=nextCross){
                actor.cue(SoldierField.CROSS);nextCross=now+14;
            }
            if(sense.inCover && now>=nextCover){
                actor.cue(SoldierField.COVER);nextCover=now+16;
            }
            if(sense.overwatch && !sense.moving && now>=nextBound){
                actor.cue(SoldierField.BOUND);nextBound=now+18;
            }
        }
        boolean trenchPost=squad!=null && s instanceof SoldierMob sentry && FieldWorks.trenchPost(sentry,squad);
        if(now>=nextPlatform && (trenchPost || stopTicks>=3 && !sense.moving) && !sense.throwing && !sense.retreating
                && !sense.yieldTank && !sense.fallback && !crawl && !deploy && !SoldierPose.flat(poseNow)
                && (trenchPost || sense.inCover || poseNow==SoldierPose.AIM || brain.state==SoldierBrain.ENGAGE
                    || brain.state==SoldierBrain.COVER || brain.state==SoldierBrain.WAIT)
                && s instanceof SoldierMob actor && (trenchPost || InfantryMoveState.active(actor,squad))){
            var plan=SquadTactics.of(squad);
            Vec3 contact=fireAt!=null?fireAt:sense.seenFresh?lastSeen:plan.mark!=null?plan.mark.position():watchAt;
            if(trenchPost && contact==null)contact=body.threat()!=null?body.threat():body.watchPoint(l);
            if(contact!=null){
                nextPlatform=now+20+(s.getId()&7);
                if(plan.works.platform(l,actor,SquadTactics.slot(squad,actor),contact,now,budgetDistance)){
                    nextPlatform=now+200;
                    nextLook=now+1;
                    settleUntil=now+2;
                    return;
                }
            }
        }
        lowStance(l, now);
        int before = brain.state;
        int kit=s instanceof SoldierMob fitted?fitted.kit():0;
        if(kit>=4 && s instanceof SoldierMob crew){
            crew.setup(now,stopTicks>=3 && aim!=null && !sense.retreating && !s.isPassenger());
            if(crew.mountTime()<=0 || now-crew.mountTime()<40 || (crew.swapTime()>0 && now-crew.swapTime()<(kit==4?160:80)))
                brain.gun.cooldown=Math.max(brain.gun.cooldown,2);
        }
        shotBlock=null;
        brain.step(sense, rng);
        if(brain.fire && kit!=0 && s instanceof SoldierMob operator){
            brain.gun.cooldown=Math.max(brain.gun.cooldown,switch(kit){case 1->5;case 2->19;case 3->6;default->2;});
            if(kit==5 && brain.gun.rounds==0){
                operator.swap(now);
                brain.gun.reloadLeft=SoldierKind.kitReload(brain.kind,kit);
            }
        }
        // Accelerate an already approved move. Stop, retreat, cover and player overrides keep priority.
        boolean surge = squad!=null && now<squad.rushUntil && s instanceof SoldierMob runner
                && SoldierOutfit.mobile(runner.outfit()) && brain.state==SoldierBrain.MOVE
                && brain.go==SoldierBrain.GO_GOAL && sense.goal && !sense.atGoal && !sense.retreating
                && !sense.throwing && !sense.yieldTank && !sense.newHit && !body.followPriority()
                && sense.duck==SoldierThreats.NONE && !sense.duckProne && now>=signalUntil;
        if (surge) sense.sprint=true;
        if (squad != null) {
            int member = body.member();
            if(front!=null && brain.go==SoldierBrain.GO_GOAL && squad.inContact(now))squad.bounding(member,now);
            if (brain.state == SoldierBrain.ADVANCE) {
                retreatPath = retreating;
                squad.relay.moving(member, retreating, now);
            } else if (before == SoldierBrain.ADVANCE) {
                squad.relay.finish(member, arrived || (front!=null && !fallback ? sense.arrived : tactic!=null && reached(tactic)));
            }
            boolean steady = (brain.state == SoldierBrain.ENGAGE || brain.state == SoldierBrain.PEEK && sense.peekReady)
                    && sense.seenFresh && aim != null && now - seenAt <= 20 && !sense.friendlyInLine
                    && !sense.throwing && !brain.gun.reloading() && brain.gun.shouldered()
                    && !SoldierKind.launcher(brain.kind) && stopTicks >= 3 && now >= settleUntil;
            squad.relay.report(member, now, steady);
        }
        if (before == SoldierBrain.COVER && brain.state != before) {
            if (window != null && !posted) leaveWindow(squad, now);
            coverFire = false;
            cover = null;
            sense.firePosNear = false;
        }
        calls(now, squad, before);
        peekTrace(now, squad);
        if (brain.state == SoldierBrain.PEEK && lastState != SoldierBrain.PEEK) {
            peekOrigin = s.position();
            // SOLDIER-4B3: a watch look does not count in the bait-then-swing sequence; it stays out until after the next look
            watchPeeking = sense.watchPeek;
            if (!watchPeeking) lastPeek = brain.peekType;
            sense.peekLook = watchPeeking ? Integer.MAX_VALUE / 2 : 0;   // a watch look stays out until a look from the cell (PEEK_RUN caps it)
        }
        if (brain.state != SoldierBrain.PEEK) { sense.peekLook = 0; watchPeeking = false; }
        // SOLDIER-4B3 (review M3): first tick at the lean-out cell of a watch look: look at once (ray budget permitting)
        if (watchPeeking && sense.atPeek && !atPeekLast) nextLook = now;
        atPeekLast = brain.state == SoldierBrain.PEEK && sense.atPeek;
        // SOLDIER-4B3 (review M2): a cell is claimed when the soldier commits to it - a bound's spot, a cover run's cell
        if (squad != null && brain.state == SoldierBrain.ADVANCE && tactic != null) squad.claims.claim(tactic.x, tactic.y, tactic.z, body.member(), now);
        if (squad != null && brain.go == SoldierBrain.GO_COVER && cover != null) squad.claims.claim(cover[0] + .5, cover[1], cover[2] + .5, body.member(), now);
        if (brain.state == SoldierBrain.WAIT && lastState != SoldierBrain.WAIT) {
            // SOLDIER-ANIM-P (card N3): home - a look at once; until it, the target follow() kept is not trusted
            nextLook = now;
            aim = null;
            npc = null;
            person = null;
            ship = 0;
            if (squad != null) squad.leanClaims.release(body.member());
        }
        if (aim != null) lastPeek = SoldierDuel.NONE;   // a fight resets the bait-then-swing sequence
        if (brain.state != SoldierBrain.PEEK && brain.state != SoldierBrain.RETURN && lastState == SoldierBrain.RETURN) peekOrigin = null;
        boolean inCycle = brain.state == SoldierBrain.PEEK || brain.state == SoldierBrain.RETURN || brain.state == SoldierBrain.WAIT;
        if (squad != null && !inCycle) squad.leanClaims.release(body.member());
        if (lastState == SoldierBrain.HUNT && brain.state != SoldierBrain.HUNT && aim == null) forget();   // looked there: done
        if (brain.state == SoldierBrain.PATROL && lastState != SoldierBrain.PATROL && wp == null) patrol = patrolSpot(l);
        if (lastState == SoldierBrain.HUNT && brain.state == SoldierBrain.HUNT && sense.atSearch) body.group().visited(body);
        if (brain.state == SoldierBrain.ENGAGE && lastState != SoldierBrain.ENGAGE) tactic = null;
        lastState = brain.state;
        boolean onRoute=front!=null && !fallback && (brain.go==SoldierBrain.GO_GOAL || brain.go==SoldierBrain.GO_TACTIC);
        if(onRoute){stuck.clear();detour=null;lastGo=-1;waitingPath=false;}
        else if (unstick(l, now)) return;

        // SOLDIER-4A-S: a walk is not stopped before it has lasted SoldierPose.DWELL ticks (no walk-stop-walk flicker)
        int want = surge ? SoldierPose.RUSH : SoldierBrain.shownPose(brain.pose, brain.state, now < signalUntil);
        if(onRoute)want=front.assault || brain.state==SoldierBrain.ADVANCE?SoldierPose.RUSH:SoldierPose.WALK;
        if (want == SoldierPose.WALK && (sense.sprint || brain.go == SoldierBrain.GO_TACTIC)) want = SoldierPose.RUSH;
        crawl = !sense.throwing && brain.state == SoldierBrain.COVER && cover != null && !sense.floorMove && s.onGround()
                && !s.isInWater() && Math.abs(cover[1] - s.getY()) < .4
                && Math.hypot(cover[0]+.5-s.getX(), cover[2]+.5-s.getZ()) <= 3.5
                && (poseNow == SoldierPose.PRONE || sense.hurt && brain.kind == SoldierKind.LMG);
        if (crawl || deploy && brain.state == SoldierBrain.ENGAGE && !sense.throwing) want = SoldierPose.PRONE;
        boolean special=urban.dest!=null && !sense.closeContact && !brain.answering && !sense.throwing && !sense.yieldTank && !sense.retreating
            && sense.duck==SoldierThreats.NONE && !sense.duckProne && !body.followPriority() && !crawl && !deploy;
        if(special && s instanceof SoldierMob unit && !brain.fire)want=urban.pose(unit,want);
        if (poseNow == SoldierPose.PRONE && want != SoldierPose.PRONE) {
            if (s instanceof SoldierMob m && !m.canStand())
                want = m.fits(SoldierTraverse.CROUCHED) ? SoldierPose.CROUCH_WALK : SoldierPose.PRONE;
            else { settleUntil = now + 8; nextLowCheck = now + 35; }
        }
        int next = SoldierPose.settle(poseNow, want, poseHeld);
        if (next == poseNow) poseHeld++;
        else { poseNow = next; poseHeld = 0; }
        body.setSoldierPose(next);
        if(onRoute && s instanceof SoldierMob marcher){
            if(s.getMoveControl() instanceof SoldierMoveControl mc && mc.sliding())mc.stopSlide();
            front.step(l,marcher,now,near);
            if(marcher.traverse.active()){beginTraverse(marcher,now);return;}
        }else if(special && l.hasChunkAt(BlockPos.containing(urban.dest))){
            if(s.distanceToSqr(urban.dest)<.42)s.getNavigation().stop();
            else if(now>=urban.moveAt && request(now,false)){
                Vec3 at=urban.dest;
                boolean ok=s.getNavigation().moveTo(at.x,at.y,at.z,urban.rush?1.75:RUN);
                pathResult(ok,now);
                urban.moveAt=now+(ok?7:12);
                if(!ok)urban.dest=null;
            }
        }else move(l, now, near, aside, surge);
        if(sense.closeContact && sense.friendlyInLine && brain.state==SoldierBrain.ENGAGE && now>=nextSidestep)
            sidestep(l,now);
        if(!special && ((now+s.getId())&3)==0 && aside==null && !posted && !crawl && !deploy && !sense.throwing
                && poseNow!=SoldierPose.PRONE && brain.go!=SoldierBrain.GO_PEEK && brain.go!=SoldierBrain.GO_RETURN)
            separateMates(l);
        Vec3 grenadeFace = s instanceof SoldierMob mob && mob.grenadeThrowActive() && grenades != null ? grenades.facing() : null;
        face(grenadeFace != null ? grenadeFace : sense.throwing && throwTo != null ? throwTo : aim==null && urban.watch!=null?urban.watch:threat != null ? threat : posted ? windowWatch : watchAt, watch || posted);
        diagnostics(now);
        if (brain.fire && s instanceof SoldierMob m && !SoldierFire.settle(l, m, false)) return;   // SOLDIER-4B3: before the shot
        if (brain.fire) {
            Vec3 at = brain.suppress ? lastSeen : fireAt;
            if (at != null) {
                if (anti) {
                    if (!SoldierFire.launch(l, body, at, cue)) brain.gun.reload();
                    cue = null;
                } else if (SoldierKind.antiArmor(brain.kind)) {
                    boolean onSpot = aim == null;   // shelling a last seen spot: no lead
                    if(SoldierFire.rocket(l,body,at,onSpot?Vec3.ZERO:shipVel,rng,onSpot?0:ship)){
                    if(onSpot && urban.fire!=null && squad!=null){SquadTactics.of(squad).rocket=now+400;urban.fire=null;}
                        if(s instanceof SoldierMob member){
                            member.obstructed=0;
                            if(kit==4)member.swap(now);
                            brain.gun.reloadLeft=SoldierRocket.reload(kit);
                        }
                        if(!onSpot && squad!=null){
                            squad.armorTarget=ship;
                            squad.armorWait=now+Math.min(18,Math.max(4,(long)(at.distanceTo(s.position())/6)));
                        }
                    }else{
                        // The gun state reserves a round before committing the entity.
                        // A blocked muzzle or failed spawn never spends that round.
                        brain.gun.rounds=1;brain.gun.reloadLeft=0;brain.gun.cooldown=12;
                        brain.gun.fired=Math.max(0,brain.gun.fired-1);
                        if(s instanceof SoldierMob member){member.obstructed++;member.nextArmorMove=now+10;}
                        nextLook=now+1;
                    }
                    if (onSpot) {
                        RadarAddonMod.LOGGER.debug("[Siege] RPG soldier {} shelled a player's last seen spot {}", s.getId(), at);
                        shellAt = null;
                    }
                } else {
                    // SOLDIER-ANIM-P: "walking" keeps its meaning with the slide (a path, a slide, or moving at all)
                    boolean walking = brain.movingFire || sense.moving || brain.tempo && slideActive();
                    Vec3 raised=blindMuzzle(l,at,now);
                    if(raised==null)SoldierFire.shoot(l, body, at, walking, brain.onTarget, rng);
                    else SoldierFire.shoot(l,body,at,true,brain.onTarget,rng,raised);
                    if (brain.state == SoldierBrain.PEEK) trace("shot");
                }
            }
        }
        openDoor(l);
    }

    /**
     * SOLDIER-3: what the brain needs for CS2-style duels. A squad mate fell close by within 3 s: his killer's spot becomes the
     * last seen spot and the peek is a wide swing (trade). Otherwise from cover with a last seen spot: SoldierDuel.choose - a
     * player last seen standing still is probably holding an angle (swing wide more often). The spot is the first side that has
     * a standable cell; kept while the peek runs.
     */
    private void duel(ServerLevel l, long now, SoldierSquad squad, Vec3 watchAt) {
        boolean trade = false;
        sense.watchPeek = false;
        if (aim == null && squad != null && now - squad.tradeAt <= 60 && Math.hypot(squad.tradeX - s.getX(), squad.tradeZ - s.getZ()) <= 24) {
            trade = true;
            // review N1: only a soldier's kill is written once; a player's is rewritten as before (its hunt unchanged)
            if ((lastSeen == null || seenAt < squad.tradeAt) && !(squad.tradeSoldier && tradeTaken == squad.tradeAt)) {
                lastSeen = new Vec3(squad.tradeX, squad.tradeY, squad.tradeZ);
                seenAt = squad.tradeAt;
                seenOwn = false;
                tradeTaken = squad.tradeAt;   // SOLDIER-4B3 (review S1): written once per kill
                seenSoldier = squad.tradeSoldier;   // SOLDIER-4B3: a soldier's kill is hunted to a firing position (offset per member)
                track.trade(seenSoldier);
            }
        }
        if (brain.state == SoldierBrain.PEEK || brain.state == SoldierBrain.RETURN) {
            // SOLDIER-4B3 (review of ANIM-P, N1): in the cell, not within a radius - a lean-out cell is exactly 1 block from the
            // cover cell, so "within 1.0" counted the soldier home while still out (it stayed exposed); navigation ends in the cell
            sense.atPeek = peekSpot != null && sameCell(peekSpot);
            sense.atOrigin = peekOrigin == null || sameCell(peekOrigin);
            if (brain.tempo && slideMode && peekOrigin != null) sense.atOrigin &= Math.hypot(s.getX() - peekOrigin.x, s.getZ() - peekOrigin.z) <= 0.1;
            // SOLDIER-ANIM-P: settled at the spot - sliding: within 0.3 and slow; on a path: in the cell and stopped
            var dv = s.getDeltaMovement();
            sense.peekReady = peekSpot != null && (slideMode ? Math.hypot(s.getX() - peekSpot.x, s.getZ() - peekSpot.z) <= 0.3 && dv.x * dv.x + dv.z * dv.z < 0.01
                    : sense.atPeek && SoldierDuel.mayFire(stopTicks));
            return;
        }
        sense.peekReady = false;
        sense.atPeek = false;
        sense.atOrigin = true;
        sense.peek = SoldierDuel.NONE;
        peekSpot = null;
        if (aim != null || lastSeen == null || SoldierKind.launcher(brain.kind)) { watchLook(now, watchAt); return; }
        boolean holding = seenPrev != null && seenAt - seenPrevAt >= 10 && seenPrev.distanceTo(lastSeen) <= SoldierDuel.STILL;
        if (brain.tempo) { nextPeek(l, now, squad, trade, holding, watchAt); return; }
        int type = SoldierDuel.choose(sense.inCover, true, trade, holding, lastPeek, rng.nextDouble());
        if (type == SoldierDuel.NONE) { watchLook(now, watchAt); return; }
        // SOLDIER-4B3: on a firing position the peek is its lean-out cell (round the wall's end), not the 1.3-block side step
        int[] lean = sense.inCover && type == SoldierDuel.SHOULDER ? SoldierFirePos.side(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), lastSeen.x, lastSeen.z) : null;
        if (lean != null) {
            peekSpot = new Vec3(lean[0] + .5, lean[1], lean[2] + .5);
            sense.peek = type;
            return;
        }
        int first = rng.nextBoolean() ? 1 : -1;
        for (int side : new int[]{first, -first}) {
            double[] p = SoldierDuel.peekPoint(s.getX(), s.getZ(), lastSeen.x, lastSeen.z, type, side);
            double y = groundY(l, p[0], p[1]);
            if (Math.abs(y - s.getY()) > 1.5 || !world.standable(Mth.floor(p[0]), Mth.floor(y), Mth.floor(p[1]))) continue;
            peekSpot = new Vec3(p[0], y, p[1]);
            sense.peek = type;
            return;
        }
    }

    /**
     * SOLDIER-ANIM-P (card 3.2-6): a rifleman's next peek, computed every tick while it is not peeking (so while waiting too) and
     * locked when the peek starts: on a firing position its lean-out cells (both sides, SoldierFirePos.sides), else the 1.3-block
     * side steps; a wide swing only to a side whose straight run is open; the side by SoldierDuel.next (the other one when both
     * are open); a lean-out cell a squad mate is peeking from is not open.
     */
    private void nextPeek(ServerLevel l, long now, SoldierSquad squad, boolean trade, boolean holding, Vec3 watchAt) {
        int bx = s.getBlockX(), by = s.getBlockY(), bz = s.getBlockZ();
        int[][] lean = sense.inCover ? SoldierFirePos.sides(world, bx, by, bz, lastSeen.x, lastSeen.z) : new int[2][];
        boolean onFirePos = lean[0] != null || lean[1] != null;
        Vec3[] sh = new Vec3[2], wd = new Vec3[2];
        boolean taken = false;
        for (int k = 0; k < 2; k++) {
            int side = k == 0 ? -1 : 1;
            if (onFirePos) {
                if (lean[k] != null) sh[k] = new Vec3(lean[k][0] + .5, lean[k][1], lean[k][2] + .5);
            } else {
                double[] p = SoldierDuel.peekPoint(s.getX(), s.getZ(), lastSeen.x, lastSeen.z, SoldierDuel.SHOULDER, side);
                double y = groundY(l, p[0], p[1]);
                if (Math.abs(y - s.getY()) <= 1.5 && world.standable(Mth.floor(p[0]), Mth.floor(y), Mth.floor(p[1]))) sh[k] = new Vec3(p[0], y, p[1]);
            }
            if (sh[k] != null && squad != null && !squad.leanClaims.free(sh[k].x, sh[k].y, sh[k].z, body.member(), now)) { sh[k] = null; taken = true; }
            double[] w = SoldierDuel.peekPoint(s.getX(), s.getZ(), lastSeen.x, lastSeen.z, SoldierDuel.WIDE, side);
            if (SoldierSlide.passable(world, by, s.getX(), s.getZ(), w[0], w[1])
                    && (squad == null || squad.leanClaims.free(w[0], s.getY(), w[1], body.member(), now))) wd[k] = new Vec3(w[0], s.getY(), w[1]);   // review S8
        }
        sense.oneSide = (sh[0] == null) != (sh[1] == null);
        sense.peekBlocked = taken && sh[0] == null && sh[1] == null;   // review M4: both taken by mates - wait for the next round
        int[] nx = SoldierDuel.next(sense.inCover, trade, holding, lastPeek, peekSide, sh[0] != null, sh[1] != null, wd[0] != null, wd[1] != null, rng.nextDouble());
        if (nx[0] == SoldierDuel.NONE) { watchLook(now, watchAt); return; }
        int k = nx[1] < 0 ? 0 : 1;
        peekSpot = nx[0] == SoldierDuel.WIDE ? wd[k] : sh[k];
        sense.peek = nx[0];
        nextSide = nx[1];
    }

    /** SOLDIER-ANIM-P: a slide toward the peek spot or back home is running. */
    private boolean slideActive() {
        return s.getMoveControl() instanceof SoldierMoveControl m && m.sliding() && m.lastStep() > 0;
    }

    /**
     * SOLDIER-ANIM-P (card 3.5, debug): one line per event of a rifleman's peek - start (side, type, same-side count), out (left
     * the cover cell), at (at the spot), seen, shot, back (RETURN), home (in the cover cell again), wait (the wait before it).
     * Also locks the peek's side, slide mode and lean-out claim when it starts.
     */
    private void peekTrace(long now, SoldierSquad squad) {
        if (!brain.tempo) return;
        sense.peekBlocked &= brain.state == SoldierBrain.WAIT;
        int st = brain.state;
        if (st == SoldierBrain.PEEK && lastState != SoldierBrain.PEEK) {
            if (SoldierMob.DEBUG && homeAt > Long.MIN_VALUE / 2 && lastState == SoldierBrain.WAIT) trace("wait " + (now - homeAt));
            sideCount = nextSide == peekSide ? sideCount + 1 : 1;
            peekSide = nextSide;
            peekStart = now;
            traceOut = traceAt = traceSeen = traceHome = false;
            slideMode = peekSpot != null && Math.abs(peekSpot.y - s.getY()) < 0.5 && SoldierSlide.passable(world, s.getBlockY(), s.getX(), s.getZ(), peekSpot.x, peekSpot.z);
            if (squad != null && peekSpot != null) squad.leanClaims.claim(peekSpot.x, peekSpot.y, peekSpot.z, body.member(), now);
            if (SoldierMob.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] peek {} start side {} type {} n {} slide {}", s.getId(), peekSide,
                    brain.peekType == SoldierDuel.WIDE ? "W" : "S", sideCount, slideMode);
            return;
        }
        if (!SoldierMob.DEBUG || peekOrigin == null) return;
        boolean home = sameCell(peekOrigin);
        if (st == SoldierBrain.PEEK && !traceOut && !home) { traceOut = true; trace("out"); }
        if (st == SoldierBrain.PEEK && !traceAt && sense.atPeek) { traceAt = true; trace("at"); }
        if (st == SoldierBrain.PEEK && !traceSeen && sense.target) { traceSeen = true; trace("seen"); }
        if (st == SoldierBrain.RETURN && lastState == SoldierBrain.PEEK) trace("back");
        if ((st == SoldierBrain.RETURN || st == SoldierBrain.WAIT) && traceOut && !traceHome && home) { traceHome = true; homeAt = now; trace("home"); }
    }

    private void trace(String ev) {
        if (SoldierMob.DEBUG && s.level() instanceof ServerLevel l)
            RadarAddonMod.LOGGER.info("[Soldier] peek {} {} +{}", s.getId(), ev, l.getGameTime() - peekStart);
    }

    /** The soldier stands in the block cell (x, z) of this point. */
    private boolean sameCell(Vec3 p) {
        return s.getBlockX() == Mth.floor(p.x) && s.getBlockZ() == Mth.floor(p.z);
    }

    /** SOLDIER-4B3: a watch's shoulder look - every 60-100 ticks from HOLD, to the lean-out cell of this cover against watchAt. */
    private void watchLook(long now, Vec3 watchAt) {
        if (watchAt == null || brain.state != SoldierBrain.HOLD || now < nextWatch) return;
        nextWatch = now + 60 + rng.nextInt(41);
        int[] c = SoldierFirePos.side(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), watchAt.x, watchAt.z);
        if (c == null) return;
        peekSpot = new Vec3(c[0] + .5, c[1], c[2] + .5);
        sense.watchPeek = true;
    }

    /** SOLDIER-4B3: the last seen spot and what it was are done with. */
    private void forget() {
        lastSeen = null;
        seenSoldier = false;
        track.clear();
    }

    /**
     * SOLDIER-4B3 (B3 3): the hunt after a lost soldier - looked for once when the target is lost (or a soldier's kill is to be
     * traded): a firing position HUNT_MIN..HUNT_MAX toward its spot (a trade: toward the spot shifted across the line by this
     * member's offset), claimed; none: no hunt, the spot kept for the angle / peeks / suppression until the peek window ends or
     * the soldier is back to holding.
     */
    private void chase(ServerLevel l, long now, SoldierSquad squad) {
        if (aim != null) { track.aim(); return; }
        track.noAim(seenSoldier, lastSeen != null);
        if (!seenSoldier || lastSeen == null) return;
        int st = brain.state;
        boolean idle = st == SoldierBrain.HOLD || st == SoldierBrain.MOVE || st == SoldierBrain.PATROL;
        // the spot is done with PEEK_WINDOW after it was seen (a trade: after the kill), or back to holding with nothing to go to
        if (track.forget(now - seenAt, idle)) { forget(); return; }
        if (window != null || !track.pending() || !coverBudget(now)) return;
        double dx = lastSeen.x - s.getX(), dz = lastSeen.z - s.getZ(), d = Math.max(1e-3, Math.hypot(dx, dz));
        double ux = dx / d, uz = dz / d, mid = (HUNT_MIN + HUNT_MAX) / 2, dirX = ux * mid, dirZ = uz * mid;
        if (squad != null && squad.tradeSoldier && seenAt == squad.tradeAt) {
            // review S2: the member's offset moves the fan's ideal spot itself across the line (not a point far off)
            int[] ra = rank();
            double off = SoldierChase.offset(ra[0], ra[1]);
            dirX += -uz * off;
            dirZ += ux * off;
        }
        int[] used = new int[1];
        int[] c = SoldierFirePos.fan(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), dirX, dirZ, HUNT_MIN, HUNT_MAX,
                lastSeen.x, lastSeen.z, squad == null ? null : squad.claims, body.member(), now, used);
        SoldierCost.cells(now, used[0]);
        track.found(c == null ? null : new Vec3(c[0] + .5, c[1], c[2] + .5));
        if (c != null && squad != null) squad.claims.claim(c[0] + .5, c[1], c[2] + .5, body.member(), now);
    }

    /** {this soldier's rank among its squad's living members (by member number), how many live}. */
    private int[] rank() {
        int below = 0, alive = 1;
        for (SoldierBody o : body.group().mates(body)) {
            if (o == body || !o.mob().isAlive() || o.squad() != body.squad()) continue;
            alive++;
            if (o.member() < body.member()) below++;
        }
        return new int[]{below, alive};
    }

    /** SOLDIER-4B3: the gun's burst is over (its rounds out, a reload, or out of the shooting states) - a hitscan sum lands. */
    private boolean burstOver() {
        return brain.gun.burstLeft <= 0 || brain.gun.reloading() || !brain.aiming;
    }

    /** SOLDIER-4B3 (card 3.7): the stand-off line (debug), at most every 2 s a soldier. */
    private void leaveWindow(SoldierSquad squad, long now) {
        if (squad != null) squad.claims.release(body.member());
        rejected = window;
        window = cover = null;
        windowWatch = null;
        posted = coverFire = false;
        nextWindow = now + 40;
    }

    private void windows(ServerLevel l, SoldierSquad squad, long now) {
        if (sense.push && !sense.atGoal && (sense.assault || aim == null)
                || s instanceof FriendlySoldier ordered && ordered.indoors() || squad == null || SoldierKind.launcher(brain.kind) || sense.fallback || body.followPriority()
                || s instanceof FriendlySoldier f && f.following
                || sense.yieldTank || now < pathRetry) {
            if (window != null) leaveWindow(squad, now);
            return;
        }
        if (aim != null && seenOwn && now == seenAt) {
            var house = com.yourname.radaraddon.campaign.CampaignCitySiege.houseAt(Mth.floor(aim.x), Mth.floor(aim.z));
            if (house != null) squad.district.contest(SoldierDistrict.key(house.doorX,house.doorZ),now);
        }
        Vec3 watch = window != null ? windowWatch : lastSeen != null && now - seenAt <= 160 ? lastSeen
                : s instanceof FriendlySoldier auto && auto.objective != null && auto.objective.distanceToSqr(s.position()) > 81
                    ? new Vec3(auto.objective.x,s.getY()+1.4,auto.objective.z)
                : s instanceof FriendlySoldier friend && friend.attack != null ? friend.attack.add(0,1.4,0) : body.watchPoint(l);
        if (watch == null && body.hasGoal() && Math.hypot(body.goalX()-s.getX(), body.goalZ()-s.getZ()) > 9)
            watch = new Vec3(body.goalX(), s.getY()+1.4, body.goalZ());
        if (window != null) {
            if (now >= windowUntil || !squad.claims.free(window[0]+.5,window[1],window[2]+.5,body.member(),now)
                    || (now % 10 == 0 || !posted && reached(SoldierWindows.point(window))) && !SoldierWindows.valid(l, world, window) || posted && !reached(SoldierWindows.point(window))) {
                leaveWindow(squad, now);
                return;
            }
            if (reached(SoldierWindows.point(window))) {
                if (!posted) {
                    if (!rays(now,1)) return;
                    if (!SoldierWindows.sight(l, window, windowWatch) || !SoldierWindows.open(l,s,window)) {
                        leaveWindow(squad, now);
                        return;
                    }
                    posted = true;
                    cover = null;
                    nextLook = now;
                    pathStatus = SoldierWindows.interior(window) ? "inside" : "window";
                    windowUntil = now + 300;
                }
                squad.district.arrived(body.member(),window[0],window[2],SoldierWindows.building(window),now);
                if (!squad.district.hold(body.member(),now) && aim == null && body.hasGoal()
                        && Math.hypot(s.getX()-body.goalX(),s.getZ()-body.goalZ()) > 8) leaveWindow(squad, now);
            }
            return;
        }
        if (watch == null || !s.onGround() || sense.supporting || coverFire && cover != null || sense.hurt || brain.cycle
                || brain.gun.reloading() || brain.state == SoldierBrain.ADVANCE || brain.state == SoldierBrain.COVER
                || brain.state == SoldierBrain.PEEK || brain.state == SoldierBrain.RETURN || sense.throwing) return;
        SoldierWindows.survey(l, world, squad.district, s, now);
        if (now < nextWindow || squad.district.windows.isEmpty() || (now + s.getId()) % 13 != 0 || !rays(now, 1)) return;
        nextWindow = now + 25;
        int[] candidate = SoldierWindows.choose(l, world, body, squad, watch, rejected, now);
        if (candidate == null) return;
        if (!SoldierWindows.sight(l,candidate,watch)) { rejected = candidate; return; }
        window = candidate;
        windowWatch = watch;
        windowUntil = now + 190;
        cover = window;
        tactic = null;
        squad.claims.claim(window[0]+.5,window[1],window[2]+.5,body.member(),now);
    }

    private void lowStance(ServerLevel level, long now) {
        boolean wasLow = poseNow == SoldierPose.PRONE;
        boolean eligible = brain.kind == SoldierKind.LMG && brain.state == SoldierBrain.ENGAGE && !sense.closeContact
                && s.onGround() && !s.isInWater() && !sense.throwing && !sense.retreating
                && !sense.yieldTank && !sense.proactive && !brain.gun.reloading() && stopTicks >= 6
                && (aim != null && sense.targetDist > 9 || wasLow && aim == null && now - seenAt < 20);
        deploy = eligible && wasLow;
        if (eligible && !wasLow && now >= nextLowCheck && rays(now, 1)) {
            nextLowCheck = now + 30;
            Vec3 from = s.position().add(0, .31, 0);
            Vec3 along = aim.subtract(from).multiply(1, 0, 1).normalize().scale(.82);
            deploy = SoldierGrenadeWorld.loaded(level, from.subtract(along), from.add(along), 1)
                    && level.noCollision(s, new net.minecraft.world.phys.AABB(from.subtract(along), from.add(along)).inflate(.28, .29, .28))
                    && sees(level, from, aim, ship);
            if (deploy) settleUntil = now + 12;
        }
        if (wasLow && !deploy) settleUntil = now + 8;
    }

    private boolean reached(Vec3 spot) {
        return sameCell(spot) && Math.abs(spot.y - s.getY()) < .75;
    }

    private void diagnostics(long now) {
        if(SoldierMob.DEBUG && npc!=null && aim!=null && seenOwn && now-seenAt<=5 && !brain.fire && now>=nextFireReport){
            nextFireReport=now+40;
            String reason=shotBlock!=null?shotBlock:brain.noFireReason(sense);
            RadarAddonMod.LOGGER.info("[Soldier] unit={} npc={} dist={} state={} noFire={} stoppedTicks={} react={}/{} cooldown={}",
                    s.getId(),npc,Math.round(sense.targetDist),brain.stateName(),reason,stopTicks,brain.onTarget,brain.react,brain.gun.cooldown);
        }
        if (SoldierMob.DEBUG && now - lastReport >= 60 && (lastSeen != null || failedPath)) {
            lastReport = now;
            SoldierSquad q = squadOf();
            RadarAddonMod.LOGGER.info("[Soldier] unit={} state={} nav={} destination={} group={} swaps={} failures={}",
                    s.getId(), brain.stateName(), pathStatus, tactic != null ? tactic : java.util.Arrays.toString(cover),
                    q == null ? -1 : q.relay.group(), q == null ? 0 : q.relay.handoffs(), q == null ? 0 : q.relay.failures());
        }
        noSight = aim != null ? 0 : noSight + 1;
        if (!SoldierMob.DEBUG || lastSeen == null || now - standoffLogAt < 40) return;
        double d = Math.hypot(lastSeen.x - s.getX(), lastSeen.z - s.getZ());
        if (!SoldierDuel.standoff(brain.lost, d, noSight)) return;
        standoffLogAt = now;
        RadarAddonMod.LOGGER.info("[Soldier] standoff {} lost {} dist {} state {}", s.getId(), brain.lost, Math.round(d * 10) / 10.0, brain.state);
    }

    /**
     * User 11-09: with no vehicle in sight and a loaded rocket, every SoldierRocket.SHELL_EVERY ticks the RPG soldier may pick the
     * town's last sighting of a player (SoldierSearch, seen by a soldier) as a spot to shell (SoldierRocket.shell: fresh, in range,
     * clear line, no soldier near it, small chance); it tries for SHELL_HOLD ticks.
     */
    private void shell(ServerLevel l, long now) {
        if (aim != null) { shellAt = null; return; }
        if (shellAt != null && now > shellUntil) shellAt = null;
        if (shellAt != null || brain.gun.reloading() || brain.gun.rounds <= 0) return;
        if ((now + s.getId()) % SoldierRocket.SHELL_EVERY != 0) return;
        SoldierSearch m = body.group().searchOf(body);
        if (m == null) return;
        int bx = Mth.floor(m.x), bz = Mth.floor(m.z);
        Vec3 spot = new Vec3(m.x, groundY(l, m.x, m.z) + 1.0, m.z);
        Vec3 eye = s.getEyePosition();
        double dist = eye.distanceTo(spot);
        boolean near = false;
        for (SoldierBody o : body.group().mates(body)) if (o.mob().isAlive() && o.mob().position().distanceToSqr(spot) <= SoldierRocket.SHELL_CLEAR * SoldierRocket.SHELL_CLEAR) { near = true; break; }
        boolean fresh = m.seen && l.getChunkSource().getChunkNow(bx >> 4, bz >> 4) != null;
        if (SoldierRocket.shell(fresh, now - m.at, dist, kitRange(brain.kind), fresh && clear(l, eye, spot, 0L), near, rng.nextDouble())) {
            shellAt = spot;
            shellUntil = now + SoldierRocket.SHELL_HOLD;
        }
    }

    // ---------------- looking ----------------

    /** A nearby infantry threat must not wait for the player / vehicle scan to be funded. */
    private boolean acquireClose(ServerLevel l,SoldierSquad squad,long now){
        int n=SoldierBodies.close(l,body,closeCandidates);
        if(n==0)return false;
        Vec3 eye=s.getEyePosition();
        try {
            for(int i=0;i<n;i++){
                SoldierMob enemy=closeCandidates[i];
                if(!SoldierPathBudget.closeRay(now,1,false))break;
                Vec3 chest=enemy.position().add(0,enemy.getBbHeight()*.62,0);
                if(!sees(l,eye,chest,0))continue;
                supportToken=person=null;
                ship=0;
                npc=enemy.getUUID();
                aim=lastSeen=chest;
                seenAt=now;
                seenOwn=seenSoldier=true;
                closeUntil=now+4;
                sense.friendlyInLine=body.group().friendInLine(body,eye,aim);
                body.ownSighting(aim,now);
                body.group().sighted(body,aim,null,0,l,now);
                if(squad!=null && squad.freshContact(now) && say(squad,SoldierShout.CONTACT,now))
                    signalUntil=now+(long)SoldierPose.SIGNAL_LEN;
                return true;
            }
            return false;
        } finally {
            java.util.Arrays.fill(closeCandidates,null);
        }
    }

    /** Target pick (SoldierTargets), friendly-in-line and cover, on the look cadence. SOLDIER-4D2a: by side. */
    private void look(ServerLevel l, SoldierSquad squad, long tickNow, boolean lite) {
        lookLite = lite;
        if (body.side() == SoldierSide.FRIENDLY) lookFriendly(l, squad, tickNow);
        else lookEnemy(l, squad, tickNow);
        closeUntil=npc!=null && l.getEntity(npc) instanceof SoldierMob enemy && s.distanceToSqr(enemy)<=144
                && SoldierBodies.ready(enemy) && SoldierBodies.urban(body)?tickNow+4:0;
        if(aim!=null && (!lite || tickNow%10==0) && s instanceof SoldierMob actor && InfantryMoveState.active(actor,squad))
            SquadTactics.of(squad).see(l,actor,aim,person,npc,ship,tickNow);
    }

    /** SOLDIER-ANIM-P: this look is a peek's per-tick one - target, line of sight and friendly-in-line only. */
    private boolean lookLite;

    /** The campaign's soldier: players, their vehicles and aircraft (as before) and the nearest of the player's soldiers. */
    private double kitRange(int kind){
        int kit=s instanceof SoldierMob member?member.kit():0;
        return SoldierKind.kitRange(kind,kit);
    }
    private void lookEnemy(ServerLevel l, SoldierSquad squad, long tickNow) {
        int kind = brain.kind;
        double range = kitRange(kind);
        Vec3 eye = s.getEyePosition();
        CampaignSavedData d = CampaignSavedData.get(l);
        List<SoldierContact> contacts = new ArrayList<>();
        List<Object> refs = new ArrayList<>();
        List<Vec3> points = new ArrayList<>();
        long keep = SoldierTargets.keepId(person != null ? bits(person) : 0, npc != null ? bits(npc) : 0, ship);
        if (SoldierKind.antiArmor(kind)) {
            // The first sight check is in lookRays. Charge extra candidates to the same world budget.
            int checked = 0;
            for (var a : CampaignCiws.infantryGround(l,eye,ship,range)) {
                if (a.dist() < SoldierRocket.MIN_RANGE) continue;
                if (checked >= 4 || checked > 0 && !rays(tickNow,1)) break;
                checked++;
                var point=SoldierFire.visibleHull(l,eye,a.shipId(),a.pos(),body.member());
                if(point==null || !sees(l,eye,point,a.shipId()))continue;
                add(contacts,refs,points,new SoldierContact(SoldierContact.GROUND,a.shipId(),eye.distanceTo(point),true,false),a.shipId(),point);
                break;
            }
        } else if (SoldierKind.antiAir(kind)) {
            CiwsVsTargeting.Aim a = CampaignCiws.pickAir(l, eye, ship, range);
            if (a != null) add(contacts, refs, points, new SoldierContact(SoldierContact.AIR, a.shipId(), a.dist(), sees(l, eye, a.pos(), a.shipId()), false), a.shipId(), a.pos());
        } else {
            for (ServerPlayer p : SoldierPlayers.of(l)) {
                if (!p.isAlive() || p.isSpectator() || com.yourname.radaraddon.campaign.FilmMode.hidden(p) || CampaignIntel.playerShip(p) != 0) continue;
                Vec3 chest = chest(p);
                double dist = eye.distanceTo(chest);
                if (dist > range) continue;
                boolean prot = CampaignIntel.exempt(d, p) || s instanceof SoldierMob actor
                        && actor.bionicKit() && !BionicSignals.enemy(l,p,false);
                add(contacts, refs, points, new SoldierContact(SoldierContact.PERSON, bits(p.getUUID()), dist, !prot && sees(l, eye, chest, 0L), prot), p.getUUID(), chest);
            }
            // (review S5: a peek's per-tick look keeps the vehicle it had, no new vehicle scan)
            CiwsVsTargeting.Aim a = lookLite && ship == 0 ? null : CampaignCiws.pickGround(l, eye, ship, range * SoldierTargets.VEHICLE_SHARE);
            if (a != null) add(contacts, refs, points, new SoldierContact(SoldierContact.GROUND, a.shipId(), a.dist(), sees(l, eye, a.pos(), a.shipId()), false), a.shipId(), a.pos());
            addSoldiers(l, eye, range, contacts, refs, points);   // SOLDIER-4D2a: the nearest of the player's soldiers
        }
        int pick = chooseTarget(kind,contacts,refs,keep,range);
        supportToken = null;
        person = null;
        npc = null;
        ship = 0;
        aim = null;
        if (pick >= 0) {
            Object ref = refs.get(pick);
            aim = points.get(pick);
            if (lastSeen != null && (!brain.tempo || seenAt - seenPrevAt >= 10)) { seenPrev = lastSeen; seenPrevAt = seenAt; }   // ANIM-P: >= 10 apart (riflemen)
            lastSeen = aim;
            seenAt = l.getGameTime();
            seenOwn = true;
            body.ownSighting(aim, seenAt);   // SOLDIER-4B1: the squad's fall-back direction
            // SOLDIER-4A #5: the squad's first sighting after a quiet spell - "contact!" with a hand sign
            if (squad != null && squad.freshContact(tickNow) && say(squad, SoldierShout.CONTACT, tickNow)) signalUntil = tickNow + (long) SoldierPose.SIGNAL_LEN;
            seenSoldier = ref instanceof SoldierMob;   // SOLDIER-4B3: a lost soldier is hunted to a firing position only
            if (ref instanceof SoldierMob m) npc = m.getUUID();   // SOLDIER-4D2a: another side's soldier (not a person: no town memory)
            else if (ref instanceof UUID u) person = u;
            else {
                ship = (Long) ref;
                if (SoldierKind.antiArmor(kind))
                    supportToken = com.yourname.radaraddon.campaign.FriendlyArmor.campaignToken(l,ship);
                var c = VsShipCache.get(l, ship);
                shipVel = c.isPresent() && c.get().vel() != null ? c.get().vel().scale(.05) : Vec3.ZERO;
                shipRef = c.isPresent() ? c.get().pos() : null;
            }
        }
        sense.friendlyInLine = aim != null && (body.group().friendInLine(body, eye, aim)
                || (ship>0 || !SoldierBodies.urban(body))
                && CampaignGepardGun.friendlyInLine(l, eye, aim, ship>0?ship:-1L, s instanceof FriendlySoldier));
        // SOLDIER-2b / GV-21: what this soldier sees goes to its group (the town's memory and shared vision; SiegeGroup.sighted)
        bionicContact(l,squad);
        if (aim != null) {
            body.group().sighted(body, aim, person, ship, l, l.getGameTime());
            if(!SoldierKind.antiAir(brain.kind) && !sense.friendlyInLine)
                com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.spotted(l,s,ship,person!=null?person:npc);
        }
        body.group().visited(body);
        Vec3 threat = coverThreat(aim,tickNow);
        boolean needCover = threat != null && !SoldierKind.antiAir(kind) && (body.recentlyHurt() || brain.gun.reloading());
        long now = l.getGameTime();
        // SOLDIER-2: a fire fight from one spot also looks for the next cover (repositioning); searches share a per-tick budget
        needCover |= threat != null && !SoldierKind.antiAir(kind) && brain.state == SoldierBrain.ENGAGE && brain.engageT >= brain.repositionAt - 20;
        if (lookLite) return;   // SOLDIER-ANIM-P: a peek's per-tick look
        pickCover(squad, threat, needCover, !SoldierKind.antiAir(kind), now);
        blocked(contacts, refs, now);
        tactic = nextTactic(l, squad, tickNow, kind);
    }

    private void bionicContact(ServerLevel l,SoldierSquad squad) {
        if(aim!=null && s instanceof SoldierMob operator){
            // Only the current, ray-confirmed pick can mark. Never use follow(), a trade or a stale search cell.
            // Friendly muzzle clearance governs gunfire. The radio needs sight and the smoke has its own swept arc.
            if(BionicSignals.spotter(operator) && (person!=null || npc!=null))
                SquadSmoke.signals(l).mark(l,operator,person!=null?person:npc);
            if(operator.smokeOperator()){
                operator.bionic().screen(l,operator,squad,aim);
                throwStep();
            }
        }
    }

    /**
     * SOLDIER-4D2a: the player's soldier sees the campaign's soldiers only (the nearest NPC_CANDIDATES within range) - no players,
     * no vehicles, no aircraft; then the same pick, call-out, line-of-fire, cover and move-up as the campaign's.
     */
    private void lookFriendly(ServerLevel l, SoldierSquad squad, long tickNow) {
        int kind = brain.kind;
        double range = kitRange(kind);
        Vec3 eye = s.getEyePosition();
        List<SoldierContact> contacts = new ArrayList<>();
        List<Object> refs = new ArrayList<>();
        List<Vec3> points = new ArrayList<>();
        long keep = SoldierTargets.keepId(0, npc != null ? bits(npc) : 0, 0);
        String squadKey="F"+((SoldierMob)s).squad();
        long marked=com.yourname.radaraddon.campaign.RegionOrders.focusShip(l,squadKey);
        if (!SoldierKind.launcher(kind)) addSoldiers(l, eye, range, contacts, refs, points);
        else if(SoldierKind.antiArmor(kind)){
            int checked=0;
            for(var a:com.yourname.radaraddon.campaign.FriendlyArmor.infantryTargets(l,eye,marked>0?marked:ship,range)){
                if(checked>=4 || checked>0 && !rays(tickNow,1))break;
                checked++;
                var point=SoldierFire.visibleHull(l,eye,a.shipId(),a.pos(),body.member());
                if(point==null || !sees(l,eye,point,a.shipId()))continue;
                add(contacts,refs,points,new SoldierContact(SoldierContact.GROUND,a.shipId(),eye.distanceTo(point),true,false),a.shipId(),point);
                break;
            }
        }else{
            boolean air=SoldierKind.antiAir(kind);
            var target=com.yourname.radaraddon.campaign.FriendlyArmor.opposing(l,eye,true,air,range);
            if(target!=null && sees(l,eye,target.pos(),target.shipId()))
                add(contacts,refs,points,new SoldierContact(air?SoldierContact.AIR:SoldierContact.GROUND,
                    target.shipId(),target.dist(),true,false),target.shipId(),target.pos());
        }
        Integer focus=com.yourname.radaraddon.campaign.RegionOrders.focusId(l,squadKey);
        if(focus!=null)for(int i=0;i<refs.size();i++)
            if(refs.get(i) instanceof SoldierMob foe && foe.squad()==focus && contacts.get(i).visible){keep=contacts.get(i).id;break;}
        int pick = chooseTarget(kind,contacts,refs,keep,range);
        supportToken = null;
        person = null;
        npc = null;
        ship = 0;
        aim = null;
        if (pick >= 0) {
            aim = points.get(pick);
            if (lastSeen != null && (!brain.tempo || seenAt - seenPrevAt >= 10)) { seenPrev = lastSeen; seenPrevAt = seenAt; }   // ANIM-P: >= 10 apart (riflemen)
            lastSeen = aim;
            seenAt = l.getGameTime();
            seenOwn = true;
            body.ownSighting(aim, seenAt);   // SOLDIER-4B3: the player's soldier keeps its own too (its watch's way)
            seenSoldier = true;
            if (squad != null && squad.freshContact(tickNow) && say(squad, SoldierShout.CONTACT, tickNow)) signalUntil = tickNow + (long) SoldierPose.SIGNAL_LEN;
            if (refs.get(pick) instanceof SoldierMob m) npc = m.getUUID();
            else if(refs.get(pick) instanceof Long id){
                ship=id;shipRef=VsShipCache.get(l,id).map(info->info.pos()).orElse(aim);seenSoldier=false;
                shipVel=VsShipCache.get(l,id).map(info->info.vel()==null?Vec3.ZERO:info.vel().scale(.05)).orElse(Vec3.ZERO);
            }
        }
        sense.friendlyInLine = aim != null && body.group().friendInLine(body, eye, aim);
        bionicContact(l,squad);
        if (aim != null) body.group().sighted(body, aim, null, 0L, l, l.getGameTime());
        body.group().visited(body);
        Vec3 threat = coverThreat(aim,tickNow);
        boolean needCover = threat != null && (body.recentlyHurt() || brain.gun.reloading());
        long now = l.getGameTime();
        needCover |= threat != null && brain.state == SoldierBrain.ENGAGE && brain.engageT >= brain.repositionAt - 20;
        if (lookLite) return;   // SOLDIER-ANIM-P: a peek's per-tick look
        pickCover(squad, threat, needCover, true, now);
        blocked(contacts, refs, now);
        tactic = nextTactic(l, squad, tickNow, kind);
    }

    private Vec3 incoming(long now){
        return s instanceof SoldierMob m && m.frontMarch!=null?m.frontMarch.danger(now):null;
    }

    private Vec3 coverThreat(Vec3 direct,long now){
        if(direct!=null)return direct;
        Vec3 source=incoming(now);
        return source!=null?source:lastSeen;
    }

    /**
     * The look's cover (SOLDIER-2: hit, reloading or repositioning - the nearest cover, cover budget) and SOLDIER-4B3's firing
     * position: fighting in the open a while (ENGAGE, a target in sight, not in cover) - the nearest firing position all round
     * within FIREPOS_NEAR (SoldierFirePos.near, cover budget), only when no cover of the first kind is wanted. Both skip squad
     * mates' claims and claim what they pick; a firing position is kept while the soldier runs there (COVER).
     */
    private void pickCover(SoldierSquad squad, Vec3 threat, boolean needCover, boolean mayFire, long now) {
        int bx = s.getBlockX(), by = s.getBlockY(), bz = s.getBlockZ();
        boolean underFire=mayFire && incoming(now)!=null;
        if (window != null || (brain.state == SoldierBrain.COVER || brain.answering) && cover != null
                || brain.state == SoldierBrain.ADVANCE && !underFire) return;
        needCover |= underFire;
        if (now < pathRetry) return;
        failedPath = false;
        SoldierGround g = squad == null ? world : squad.claims.view(world, body.member(), now);
        boolean search = needCover && coverBudget(now);
        cover = search ? SoldierCover.find(g, bx, by, bz, threat.x, threat.z, body.hasGoal(), body.goalX(), body.goalZ()) : needCover ? cover : null;
        if (search) SoldierCost.cells(now, SoldierCover.MAX_CELLS);   // its cap (find does not count)
        coverFire = false;
        sense.firePosNear = false;
        boolean exposed = !needCover && mayFire && threat != null && (aim != null || seenOwn && now - seenAt < 30)
                && now >= nextCoverProbe && brain.coverRest == 0 && !brain.cycle && !body.followPriority()
                && (squad == null || !squad.relay.supporting(body.member(), now))
                && (brain.kind != SoldierKind.LMG || brain.engageT >= 12 || aim == null)
                && !SoldierCover.covered(world, bx, by, bz, threat.x, threat.z);
        if (exposed && (squad == null || !squad.skipPick(now)) && coverBudget(now)) {
            int[] used = new int[1];
            nextCoverProbe = now + 18 + Math.floorMod(s.getId(), 9);
            int[] c = SoldierFirePos.near(world, bx, by, bz, threat.x, threat.z, (int) FIREPOS_NEAR, squad == null ? null : squad.claims, body.member(), now, used);
            SoldierCost.cells(now, used[0]);
            if (c != null) { cover = c; coverFire = true; sense.firePosNear = true; }
        }
        if(cover!=null && !withinWatch(squad,cover[0],cover[2])){
            cover=null;
            coverFire=sense.firePosNear=false;
        }
    }

    /** SOLDIER-4B3 (card 3.7, debug): the nearest enemy within 30 blocks not seen (the look's own rays, none cast here), every 2 s. */
    private void blocked(List<SoldierContact> contacts, List<Object> refs, long now) {
        if (!SoldierMob.DEBUG || aim != null || now - blockedLogAt < 40) return;
        int best = -1;
        for (int i = 0; i < contacts.size(); i++) {
            SoldierContact c = contacts.get(i);
            if ((c.type == SoldierContact.SOLDIER || c.type == SoldierContact.PERSON) && !c.protectedSide && c.dist <= 30 && (best < 0 || c.dist < contacts.get(best).dist)) best = i;
        }
        if (best < 0 || contacts.get(best).visible) return;
        blockedLogAt = now;
        RadarAddonMod.LOGGER.info("[Soldier] blocked {} -> {} {}", s.getId(), refs.get(best) instanceof SoldierMob m ? m.getId() : -1, Math.round(contacts.get(best).dist * 10) / 10.0);
    }

    private int chooseTarget(int kind,List<SoldierContact> contacts,List<Object> refs,long keep,double range) {
        if (SoldierKind.antiArmor(kind)) return SoldierTargets.pick(kind,contacts,keep,range);
        if(!SoldierKind.launcher(kind) && SoldierBodies.urban(body)){
            int close=-1;
            double nearest=144;
            for(int i=0;i<refs.size();i++){
                if(!(refs.get(i) instanceof SoldierMob other) || !SoldierBodies.ready(other)
                        || !contacts.get(i).visible || contacts.get(i).protectedSide)continue;
                double dist=s.distanceToSqr(other);
                if(dist<=nearest){nearest=dist;close=i;}
            }
            if(close>=0)return close;
        }
        int pick=SoldierTargets.pick(kind,contacts,keep);
        if (pick<0 || !(refs.get(pick) instanceof SoldierMob hit) || !hit.bleedingOut()) return pick;
        // A visible combatant takes precedence even over a retained casualty.
        double best=Double.POSITIVE_INFINITY;
        for(int i=0;i<contacts.size();i++){
            SoldierContact c=contacts.get(i);
            if (refs.get(i) instanceof SoldierMob other && other.bleedingOut()) continue;
            if ((c.type==SoldierContact.SOLDIER || c.type==SoldierContact.PERSON) &&
                    c.visible && !c.protectedSide && c.dist<=range && c.dist<best) {
                pick=i;
                best=c.dist;
            }
        }
        return pick;
    }

    /** SOLDIER-4D2a: the other side's nearest soldiers (SoldierBodies) as contacts; the ref is the entity, the point its chest. */
    private void addSoldiers(ServerLevel l, Vec3 eye, double range, List<SoldierContact> contacts, List<Object> refs, List<Vec3> points) {
        SoldierMob cue=s instanceof FriendlySoldier f && f.windowContact()!=null &&
                l.getEntity(f.windowContact()) instanceof SoldierMob seen?seen:null;
        var nearby=SoldierBodies.hostiles(l,body,eye,range,cue);
        SoldierBodies.scan(nearby,l.getGameTime(),budgetDistance,o->{
            Vec3 chest=o.position().add(0,o.getBbHeight()*.62,0);
            if(!sees(l,eye,chest,0L))return false;
            add(contacts,refs,points,new SoldierContact(SoldierContact.SOLDIER,bits(o.getUUID()),eye.distanceTo(chest),true,false),o,chest);
            return true;
        });
    }

    /**
     * SOLDIER-2: where to move up to under fire. Odd members: the target's flank - 10 blocks to one side of it across the line
     * from the soldier (the side by member, so a squad's flankers split); even members: the nearest cover 6 blocks ahead toward
     * the target. Null when nothing fits (the soldier keeps fighting where it is).
     */
    private Vec3 tacticSpot(ServerLevel l, Vec3 target) {
        double dx = target.x - s.getX(), dz = target.z - s.getZ(), d = Math.max(1e-3, Math.hypot(dx, dz));
        double ux = dx / d, uz = dz / d;
        long now = l.getGameTime();
        SoldierSquad squad = squadOf();
        SoldierClaims claims = squad == null ? null : squad.claims;
        int[] used = new int[1], c;
        if (assault() || body.member() % 2 == 1) {
            double side = (body.member() / 2) % 2 == 0 ? 1 : -1;
            double fx = target.x - uz * side * FLANK - ux * 4, fz = target.z + ux * side * FLANK - uz * 4;
            // SOLDIER-4B3 (B3 2): a firing position on the target 6..12 blocks toward the flank spot (cover budget); none: no flank
            if (!coverBudget(now)) return null;
            c = SoldierFirePos.fan(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), fx - s.getX(), fz - s.getZ(), FLANK_MIN, FAN_MAX, target.x, target.z, claims, body.member(), now, used);
        } else {
            if (d < AHEAD + 4 || !coverBudget(now)) return null;
            // SOLDIER-4B3 (B3 2): a firing position 8..min(12, d - 4) blocks out within 45 degrees of the target; none: no move up
            c = SoldierFirePos.fan(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), ux, uz, FAN_MIN, Math.min(FAN_MAX, d - 4), target.x, target.z, claims, body.member(), now, used);
        }
        SoldierCost.cells(now, used[0]);
        // No wall in the cone. Only a healthy assault element with a covering partner may cross the open flank.
        if(c==null && d>=(sense.push?7:16) && squad!=null && !sense.weak && !squad.retreating(now)
                && (assault() || sense.push && brain.kind==SoldierKind.RIFLE)) {
            double side=(body.member()/2)%2==0 ? 1 : -1;
            double advance=Math.min(9,d-3);
            for (int attempt=0; attempt<(sense.push?2:1); attempt++,side=-side) {
                int x=Mth.floor(s.getX()+ux*advance-uz*side*5), z=Mth.floor(s.getZ()+uz*advance+ux*side*5);
                int y=s.getBlockY();
                if(world.standable(x,y,z) && claims.free(x+.5,y,z+.5,body.member(),now))
                    return new Vec3(x+.5,y,z+.5);
            }
        }
        return c == null ? null : new Vec3(c[0] + .5, c[1], c[2] + .5);
    }

    /**
     * SOLDIER-4B1: the spot for the next bound - kept while a bound runs (not looked for again on its way); falling back: away
     * from the threat (every kind); otherwise SOLDIER-2's (never the MG, never a launcher).
     */
    private Vec3 nextTactic(ServerLevel l, SoldierSquad squad, long now, int kind) {
        if(s instanceof SoldierMob m && m.frontMarch!=null && !sense.retreating)return null;
        if (window != null) return null;
        if (brain.state == SoldierBrain.ADVANCE) return tactic;
        if(SoldierKind.antiArmor(kind) && aim!=null && s instanceof SoldierMob crew &&
                (crew.obstructed>0 || sense.friendlyInLine) && now>=crew.nextArmorMove &&
                !body.followPriority() && !sense.retreating && coverBudget(now)){
            crew.nextArmorMove=now+(crew.kit()==4?60:25);
            int[] used={0};
            int[] point=SoldierFirePos.near(world,s.getBlockX(),s.getBlockY(),s.getBlockZ(),aim.x,aim.z,8,
                    squad==null?null:squad.claims,body.member(),now,used);
            SoldierCost.cells(now,used[0]);
            if(point!=null){
                crew.obstructed=0;
                return new Vec3(point[0]+.5,point[1],point[2]+.5);
            }
        }
        boolean withdrawing = squad != null && squad.retreating(now);
        if (now < pathRetry || brain.advanceRest > 0 || brain.state == SoldierBrain.COVER || coverFire && !withdrawing && !assault()
                || !withdrawing && (brain.engageT < SoldierBrain.ENGAGE_MIN - 10 || aim == null || body.followPriority())
                || !mayBound(squad,withdrawing,now)) return null;
        if (withdrawing && aim == null) return lastSeen == null ? null : retreatSpot(l, lastSeen, squad);
        if(!withdrawing && aim!=null && ship!=0 && SoldierKind.antiArmor(kind) && s instanceof SoldierMob m && m.kit()!=4){
            Vec3 toward=aim.subtract(s.position()).multiply(1,0,1).normalize();
            if(aim.distanceTo(s.position())<=16 || !coverBudget(now))return null;
            for(var mate:l.getEntitiesOfClass(SoldierMob.class,s.getBoundingBox().inflate(28,6,28))){
                if(mate==s || !mate.isAlive() || mate.side()!=m.side() || mate.squad()!=m.squad())continue;
                var delta=mate.position().subtract(s.position());
                double flank=toward.x*delta.z-toward.z*delta.x;
                if(Math.abs(flank)<4 || delta.dot(toward)<-2)continue;
                double side=Math.signum(flank);
                int[] used={0};
                int[] spot=SoldierFirePos.fan(world,s.getBlockX(),s.getBlockY(),s.getBlockZ(),
                        toward.x*.35-toward.z*side,toward.z*.35+toward.x*side,FLANK_MIN,FAN_MAX,
                        aim.x,aim.z,squad==null?null:squad.claims,body.member(),now,used);
                SoldierCost.cells(now,used[0]);
                if(spot!=null)return new Vec3(spot[0]+.5,spot[1],spot[2]+.5);
            }
            return null;
        }
        if (kind == SoldierKind.LMG && squad != null && !withdrawing) return tacticSpot(l, aim);
        int mode = SoldierRetreat.tacticMode(brain.state == SoldierBrain.ADVANCE, tactic != null, squad != null && squad.retreating(now),
                kind == SoldierKind.LMG || SoldierKind.launcher(kind));
        return switch (mode) {
            case SoldierRetreat.TACTIC_KEEP -> tactic;
            case SoldierRetreat.TACTIC_BACK -> retreatSpot(l, aim, squad);
            case SoldierRetreat.TACTIC_FORWARD -> tacticSpot(l, aim);
            default -> null;
        };
    }

    /**
     * SOLDIER-4B1: a bound while falling back - the best cover 8..12 blocks away from the threat within 45 degrees (else the old
     * search 6 blocks back); none: a standable cell toward the squad's fall-back point, 8 blocks at most.
     */
    private Vec3 retreatSpot(ServerLevel l, Vec3 threat, SoldierSquad squad) {
        double dx = s.getX() - threat.x, dz = s.getZ() - threat.z, d = Math.max(1e-3, Math.hypot(dx, dz));
        double ux = dx / d, uz = dz / d;
        if (coverBudget(l.getGameTime())) {
            int ax = Mth.floor(s.getX() + ux * AHEAD), az = Mth.floor(s.getZ() + uz * AHEAD);
            long now = l.getGameTime();
            SoldierGround g = squad == null ? world : squad.claims.view(world, body.member(), now);   // SOLDIER-4B3: mates' claims skipped
            int[] used = new int[1];
            int[] c = SoldierCover.ahead(g, s.getBlockX(), s.getBlockY(), s.getBlockZ(), ux, uz, FAN_MIN, FAN_MAX, threat.x, threat.z, ax, az, used);
            SoldierCost.cells(now, used[0]);
            if (c != null) return new Vec3(c[0] + .5, c[1], c[2] + .5);
        }
        double rx = squad.retreatX - s.getX(), rz = squad.retreatZ - s.getZ(), rd = Math.hypot(rx, rz);
        if (rd < 1) return null;
        for (double k = Math.min(FAN_MIN, rd); k >= 2; k -= 2) {
            double x = s.getX() + rx / rd * k, z = s.getZ() + rz / rd * k, y = groundY(l, x, z);
            if (world.standable(Mth.floor(x), Mth.floor(y), Mth.floor(z))) return new Vec3(Mth.floor(x) + .5, y, Mth.floor(z) + .5);
        }
        return null;
    }

    /** SOLDIER-2b: this member's spot at the squad's patrol point (formation offset), on a standable cell; null if none. */
    private boolean withinWatch(SoldierSquad group,double x,double z){
        if(group==null || group.objective<0 || group.route==null)return true;
        int town=group.town;
        if(s instanceof FriendlySoldier ally){
            if(ally.postGroup==null || ally.homeSector<SiegePosts.FIELD_BASE || !ally.autonomous())return true;
            town=ally.homeTown;
        }
        if(CampaignCitySiege.battle(town)==null)return true;
        return CampaignCitySiege.sectorsOf(town).withinWatch(group.objective,Mth.floor(x)+.5,Mth.floor(z)+.5);
    }

    private Vec3 patrolAt(ServerLevel l, double[] wp) {
        SoldierSquad group=body.group().squad(body);
        double[] off = SoldierSquads.offset(body.member(), group==null?SoldierSquads.MAX:Math.max(SoldierSquads.MAX,group.size));
        double x = wp[0] + off[0], z = wp[1] + off[1];
        for (int t = 0; t < 3; t++) {
            double y = groundY(l, x, z);
            if (withinWatch(group,x,z) && world.standable(Mth.floor(x), Mth.floor(y), Mth.floor(z)))
                return new Vec3(Mth.floor(x) + .5, y, Mth.floor(z) + .5);
            x = wp[0] + (rng.nextDouble() - .5) * 6;
            z = wp[1] + (rng.nextDouble() - .5) * 6;
        }
        return null;
    }

    /** SOLDIER-2: a spot within 10 blocks of the squad's point to move to while holding (no standing about). */
    private Vec3 patrolSpot(ServerLevel l) {
        double cx = body.hasGoal() ? body.goalX() : s.getX(), cz = body.hasGoal() ? body.goalZ() : s.getZ();
        for (int t = 0; t < 6; t++) {
            double a = rng.nextDouble() * Math.PI * 2, r = 3 + rng.nextDouble() * 7;
            double x = cx + Math.cos(a) * r, z = cz + Math.sin(a) * r;
            if(!withinWatch(squadOf(),x,z))continue;
            double y = groundY(l, x, z);
            if (world.standable(Mth.floor(x), Mth.floor(y), Mth.floor(z))) return new Vec3(Mth.floor(x) + .5, y, Mth.floor(z) + .5);
        }
        return null;
    }

    /**
     * SOLDIER-2 (user 11-09 "卡住检测"): no headway while wanting to move -> a detour to a spot 3-6 blocks to the side for 3 s;
     * three in 30 s -> if the soldier cannot walk out into the open from where it stands (SoldierReach), it is placed again in its
     * sector (its group's relocate); else another detour.
     */
    private void beginTraverse(SoldierMob actor, long now) {
        stuck.clear();
        actor.motion.result(true,now);
        SoldierPathBudget.release(s.getId());
        waitingPath=failedPath=false;
        detour=null;
        nextPath=nextMarch=pathRetry=nextLook=0;
        lastGo=-1;
        interruptMove(squadOf(),now,actor.traverse.arm(now));
    }

    private boolean unstick(ServerLevel l, long now) {
        int go = brain.go;
        int r = stuck.update(s.getX(), s.getZ(), now, go != SoldierBrain.GO_NONE);
        if (s instanceof SoldierMob actor && !sense.throwing && !sense.yieldTank && !waitingPath
                && (s.horizontalCollision || stuck.stalled(now,12) || r != SoldierStuck.OK || SoldierPose.crouching(actor.pose()))) {
            Vec3 toward = switch (go) {
                case SoldierBrain.GO_GOAL -> new Vec3(body.goalX(),s.getY(),body.goalZ());
                case SoldierBrain.GO_TACTIC -> tactic;
                case SoldierBrain.GO_COVER -> cover == null ? null : new Vec3(cover[0]+.5,cover[1],cover[2]+.5);
                case SoldierBrain.GO_SEARCH -> hunt;
                case SoldierBrain.GO_PATROL -> patrol;
                default -> null;
            };
            if (toward!=null && actor.traverse.begin(l,actor,now,toward.x,toward.z)) {
                beginTraverse(actor,now);
                return true;
            }
            if (toward!=null && detour==null && stuck.stalled(now,28)) {
                // The wall is too tall or guarded. Split by fireteam, using the ordinary path budget.
                Vec3 dir=toward.subtract(s.position()).multiply(1,0,1).normalize();
                int side=(body.member()&1)==0 ? 5 : -5;
                Vec3 flank=s.position().add(-dir.z*side,0,dir.x*side);
                if (world.standable(Mth.floor(flank.x),s.getBlockY(),Mth.floor(flank.z))) {
                    detour=flank; detourUntil=now+26; lastGo=-1;
                }
            }
        }
        if (r == SoldierStuck.OK) return false;
        if (r == SoldierStuck.RESCUE) {
            int[] used = new int[1];
            int budget = SoldierPathBudget.flood(now, SoldierReach.MAX_NODES);
            int res = budget > 0 ? SoldierReach.check(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), budget, used) : SoldierReach.BUDGET;
            SoldierPathBudget.usedFlood(now, used[0]);
            if (res == SoldierReach.SEALED || res == SoldierReach.TOO_SMALL) {
                if (body.group().relocate(l, body)) { detour = null; s.getNavigation().stop(); return false; }
            }
        }
        double a = rng.nextDouble() * Math.PI * 2, d = 3 + rng.nextDouble() * 3;
        double x = s.getX() + Math.cos(a) * d, z = s.getZ() + Math.sin(a) * d;
        detour = new Vec3(x, groundY(l, x, z), z);
        detourUntil = now + 30;
        lastGo = -1;
        return false;
    }

    private static void add(List<SoldierContact> contacts, List<Object> refs, List<Vec3> points, SoldierContact c, Object ref, Vec3 at) {
        contacts.add(c);
        refs.add(ref);
        points.add(at);
    }

    /** Between looks: keep the chosen target's aim point current (a person who died or left, a hull gone, is dropped). */
    private void follow(ServerLevel l) {
        if (ship > 0) {
            var c = VsShipCache.get(l, ship);
            if (c.isEmpty() || c.get().pos() == null) { ship = 0; aim = null; return; }
            // keep the offset from the hull centre the look chose (closest point for a vehicle, centre for an aircraft)
            Vec3 now = c.get().pos();
            shipVel = c.get().vel() == null ? Vec3.ZERO : c.get().vel().scale(1.0 / 20.0);
            if (shipRef != null && aim != null) aim = aim.add(now.subtract(shipRef));
            shipRef = now;
            lastSeen = aim;
            return;
        }
        if (npc != null) {
            // SOLDIER-4D2a: another side's soldier - followed by its UUID in this level; gone, dead or elsewhere drops it
            net.minecraft.world.entity.Entity e = l.getEntity(npc);
            if (!(e instanceof SoldierMob m) || !m.isAlive() || m.level() != l
                    || closeUntil>l.getGameTime() && !SoldierBodies.ready(m)) {
                npc=null;aim=null;closeUntil=0;
                return;
            }
            if(s.distanceToSqr(m)>144)closeUntil=0;
            aim = m.position().add(0, m.getBbHeight() * 0.62, 0);
            lastSeen = aim;
            return;
        }
        if (person == null) return;
        ServerPlayer p = l.getServer().getPlayerList().getPlayer(person);
        if (p == null || !p.isAlive() || com.yourname.radaraddon.campaign.FilmMode.hidden(p) || p.level() != l || CampaignIntel.playerShip(p) != 0
                || s instanceof SoldierMob actor && actor.bionicKit() && !BionicSignals.enemy(l,p,false)) { person = null; aim = null; return; }
        aim = chest(p);
        lastSeen = aim;
    }

    private SoldierSquad squadOf() {
        return body.group().squad(body);
    }

    /** Only reserve the player, vehicle and line-of-fire checks here. */
    private int lookRays(ServerLevel l) {
        if (SoldierKind.launcher(brain.kind)) return 2;
        double r = kitRange(brain.kind);
        int n = 0;
        // SOLDIER-4D2a: the player's soldiers look at NPCs only; the campaign's at players and the nearest NPCs
        if (body.side() != SoldierSide.FRIENDLY) for (ServerPlayer p : SoldierPlayers.of(l)) if (p.distanceToSqr(s) <= r * r) n++;
        return Math.min(n + 2, SoldierPathBudget.RAYS_PER_TICK);
    }

    /** SOLDIER-4A: the squad calls a line through this soldier (rate-checked by the squad). */
    private boolean say(SoldierSquad squad, int line, long now) {
        if (squad == null || !squad.shout(line, now)) return false;
        body.shout(line, now);
        return true;
    }

    /**
     * SOLDIER-4A #1 #5 #9: call-outs on state changes. Moving up: an even member "moving!" and the nearest covering mate of the
     * other team answers "covering!"; an odd member (the flank) "flanking!" and "in position" when it gets there. A reload with a
     * mate within 8 blocks. The first round of a rifle suppression.
     */
    private void calls(long now, SoldierSquad squad, int before) {
        if (squad == null) return;
        int st = brain.state;
        if (st == SoldierBrain.ADVANCE) squad.bounding(body.member(), now);
        if (st == SoldierBrain.ADVANCE && before != SoldierBrain.ADVANCE) inPosition = false;
        boolean reload = st == SoldierBrain.RELOAD && before != SoldierBrain.RELOAD;
        // Player-led squads wait for an explicit order. Other squads may screen an exposed advance.
        SoldierBody smokeBy = st == SoldierBrain.ADVANCE && before != SoldierBrain.ADVANCE && now-squad.smokeAt>=SoldierSmoke.SQUAD_GAP && s instanceof SoldierMob mobile && SquadSmoke.autonomous(mobile)
                && !squad.retreating(now) && tactic != null && aim != null && s.level() instanceof ServerLevel l ? planSmoke(l, now, squad) : null;
        int line = SoldierShout.forState(before, st, body.member(), reload && nearestMate(SoldierShout.RELOAD_MATE, false) != null, smokeBy != null);
        if(smokeBy!=null){brain.go=SoldierBrain.GO_NONE; s.getNavigation().stop();}
        if (smokeBy != null && squad.shout(SoldierShout.SMOKE, now)) smokeBy.shout(SoldierShout.SMOKE, now);
        if (line != SoldierShout.NONE && say(squad, line, now)) {
            int answer = SoldierShout.answer(line);
            SoldierBody mate = answer == SoldierShout.NONE ? null : nearestMate(24, true);
            if (mate != null && squad.shout(answer, now)) mate.shout(answer, now);
        }
        if (st == SoldierBrain.ADVANCE && !inPosition && tactic != null
                && SoldierShout.inPosition(body.member(), Math.hypot(s.getX() - tactic.x, s.getZ() - tactic.z))) {
            inPosition = true;
            say(squad, SoldierShout.IN_POSITION, now);
        }
        if (brain.suppressStart) say(squad, SoldierShout.SUPPRESS, now);
    }

    private SoldierBody planSmoke(ServerLevel level, long now, SoldierSquad squad) {
        if (!(s instanceof SoldierMob actor) || squad.grenades.busy(now) || actor.smokeSpent || actor.smoking()) return null;
        int bx = s.getBlockX(), bz = s.getBlockZ(), tx = Mth.floor(tactic.x), tz = Mth.floor(tactic.z);
        int cells = Math.max(Math.abs(tx - bx), Math.abs(tz - bz));
        int exposed = sense.push && sense.hurt ? 4 : SoldierSmoke.OPEN_RUN;
        if (cells < exposed || cells > 64 || SoldierPathBudget.flood(now, cells) < cells) return null;
        int open = SoldierSmoke.openRun(world, bx, s.getBlockY(), bz, tx, tz);
        SoldierPathBudget.usedFlood(now, cells);
        if (open < exposed || aim.distanceToSqr(s.position()) > SoldierSmoke.WATCH * SoldierSmoke.WATCH) return null;
        return SquadSmoke.command(level, List.of(actor), aim).startsWith("§a") ? body : null;
    }

    private void throwStep() {
        throwing = s instanceof SoldierMob actor && actor.smoking();
        throwTo = throwing ? ((SoldierMob)s).smokeAim : null;
    }

    /** Preview from the exterior face only, without requesting any new chunk. */
    public static boolean windowVisible(ServerLevel l,Vec3 from,Vec3 to){
        if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(l))return false;
        int x0=Mth.floor(Math.min(from.x,to.x))>>4,x1=Mth.floor(Math.max(from.x,to.x))>>4;
        int z0=Mth.floor(Math.min(from.z,to.z))>>4,z1=Mth.floor(Math.max(from.z,to.z))>>4;
        if(x1-x0>10 || z1-z0>10)return false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
            if(l.getChunkSource().getChunkNow(x,z)==null)return false;
        return SoldierSmoke.sees(clear(l,from,to,0),()->OpticalObscurants.transmission(l,from,to,OpticalChannel.TV));
    }
    private boolean sees(ServerLevel l, Vec3 from, Vec3 to, long skipShip) {
        if(!clear(l,from,to,skipShip))return false;
        boolean filtered=s instanceof SoldierMob actor && actor.ashFogWalker() && actor.bionic().filtered(l,actor);
        return !SoldierSmoke.blocks(OpticalObscurants.transmission(l,from,to,filtered?OpticalChannel.THERMAL:OpticalChannel.TV));
    }

    /** The nearest living squad mate within range (otherTeam: of the other fireteam only), or null. */
    private SoldierBody nearestMate(double range, boolean otherTeam) {
        SoldierBody best = null;
        double bd = range;
        for (SoldierBody o : body.group().mates(body)) {
            if (o == body || !o.mob().isAlive() || o.squad() != body.squad()) continue;
            if (otherTeam && SoldierSquad.team(o.member()) == SoldierSquad.team(body.member())) continue;
            double d = o.mob().distanceTo(s);
            if (d <= bd) { bd = d; best = o; }
        }
        return best;
    }

    /**
     * SOLDIER-4A #14 #15: follows the squad's duck. A fresh duck (new serial) restarts this soldier's timers. Blast: flat for
     * SoldierThreats.PRONE ticks, then one cover search away from the blast (cover budget; a spent budget retries next tick),
     * run there for at most SoldierThreats.RUN ticks. Aircraft: one roof / tree search (flood budget), the spot claimed apart from
     * the squad mates'. The shoulder SAM does not duck for aircraft; a soldier hit directly (not by a blast) leaves this duck.
     */
    private void duck(ServerLevel l, long now, SoldierSquad squad) {
        sense.duck = SoldierThreats.NONE;
        sense.duckProne = false;
        sense.duckSpot = false;
        sense.atDuckSpot = false;
        SoldierDuck d = squad == null ? null : squad.duck;
        if (d == null || !d.active(now)) { duckSerial = -1; duckSpot = null; return; }
        if (d.serial != duckSerial) {
            duckSerial = d.serial;
            duckStart = now;
            proneLen = d.kind == SoldierThreats.BLAST ? SoldierThreats.prone(rng) : 0;
            duckSpot = null;
            duckSearched = false;
        }
        if (body.hitDirectlySince(2)) duckIgnore = d.serial;
        if (!SoldierThreats.follows(d.kind, SoldierKind.antiAir(brain.kind), duckIgnore == d.serial)) return;
        sense.duck = d.kind;
        int phase = d.kind == SoldierThreats.BLAST ? SoldierThreats.phase(now - duckStart, proneLen) : SoldierThreats.PHASE_RUN;
        sense.duckProne = phase == SoldierThreats.PHASE_PRONE;
        if (!sense.duckProne && !duckSearched) {
            if (d.kind == SoldierThreats.BLAST) {
                if (coverBudget(now)) {
                    int[] c = SoldierCover.find(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), d.x, d.z, false, 0, 0);
                    duckSpot = c == null ? null : new Vec3(c[0] + .5, c[1], c[2] + .5);
                    duckSearched = true;
                }
            } else {
                int budget = SoldierPathBudget.flood(now, SoldierThreats.ROOF_NODES);
                if (budget >= SoldierThreats.ROOF_NODES) {
                    int[] used = new int[1];
                    int[] c = SoldierRoof.find(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), budget, (x, z) -> squad.takeDuckSpot(x + .5, z + .5), used);
                    SoldierPathBudget.usedFlood(now, used[0]);
                    duckSpot = c == null ? null : new Vec3(c[0] + .5, c[1], c[2] + .5);
                    duckSearched = true;
                }
            }
        }
        sense.duckSpot = duckSpot != null && phase != SoldierThreats.PHASE_STAY;
        sense.atDuckSpot = duckSpot != null && Math.hypot(s.getX() - duckSpot.x, s.getZ() - duckSpot.z) <= 1.2;
    }

    private static Vec3 chest(ServerPlayer p) {
        return p.position().add(0, p.getBbHeight() * 0.62, 0);
    }

    private static long bits(UUID u) {
        long b = u.getMostSignificantBits() ^ u.getLeastSignificantBits();
        return b == 0 ? 1 : b;
    }

    /** Clear line from eye to point: blocks and other hulls in between block it (the target's own hull does not). */
    private static boolean clear(ServerLevel l, Vec3 from, Vec3 to, long skipShip) {
        WorldShipRayHit hit = WorldShipRayClip.clip(l, from, to, skipShip);
        return hit == null || hit.miss() || hit.location() == null || hit.location().distanceToSqr(from) >= from.distanceToSqr(to) - 0.25;
    }

    // ---------------- moving ----------------

    /** Try a short lateral step without moving the muzzle through a friendly body. */
    private void sidestep(ServerLevel level,long now){
        nextSidestep=now+10;
        if(aim==null || !s.onGround() || s.isInWater() || sense.throwing || sense.fallback || body.followPriority()
                || s instanceof FriendlySoldier f && (f.hold!=null || f.following || f.indoors() || f.inLine()))return;
        Vec3 across=aim.subtract(s.position()).multiply(1,0,1).normalize().yRot((float)Math.PI/2);
        if(across.lengthSqr()<.5)return;
        for(int i=0;i<2;i++){
            Vec3 offset=across.scale(((i+s.getId())&1)==0?.8:-.8);
            BlockPos at=BlockPos.containing(s.position().add(offset));
            if(!level.getWorldBorder().isWithinBounds(at) || !world.standable(at.getX(),at.getY(),at.getZ())
                    || !level.noCollision(s,s.getBoundingBox().expandTowards(offset))
                    || body.group().friendInLine(body,s.getEyePosition().add(offset),aim))continue;
            s.push(offset.x*.25,0,offset.z*.25);
            nextLook=now+1;
            break;
        }
    }

    /** Reuse the group's loaded roster; never open a second path search or query an unloaded block. */
    private void separateMates(ServerLevel level){
        if(!s.onGround()||s.isInWater()||s.isPassenger()||s.isVehicle()
                ||s instanceof FriendlySoldier f && (f.busyTransport()||f.inLine()||f.indoors())
                ||s instanceof SoldierMob m && m.front!=null)return;
        int x=s.getBlockX(),y=s.getBlockY(),z=s.getBlockZ();
        double preferred=0,ax=0,az=0;
        for(var mate:body.group().mates(body)){
            var other=mate.mob();
            if(other==s||!other.isAlive()||other.isPassenger()||Math.abs(other.getY()-s.getY())>1.1)continue;
            double dx=s.getX()-other.getX(),dz=s.getZ()-other.getZ(),d2=dx*dx+dz*dz;
            if(d2>=9)continue;
            if(preferred==0){
                int sides=(world.standable(x-1,y,z)?1:0)+(world.standable(x+1,y,z)?1:0)
                        +(world.standable(x,y,z-1)?1:0)+(world.standable(x,y,z+1)?1:0);
                preferred=SoldierYield.spacing(sense.inCover||brain.go==SoldierBrain.GO_COVER,sides);
            }
            if(d2>=preferred*preferred)continue;
            double d=Math.sqrt(d2);
            if(d<1e-4){
                double a=(s.getId()^other.getId())*2.39996,sign=s.getId()>other.getId()?1:-1;
                dx=Math.cos(a)*sign;dz=Math.sin(a)*sign;
            }else{dx/=d;dz/=d;}
            double force=SoldierYield.push(d,preferred);
            ax+=dx*force;az+=dz*force;
        }
        double strength=Math.hypot(ax,az);
        if(strength<.003)return;
        int px=(int)Math.floor(s.getX()+ax*.85/strength),pz=(int)Math.floor(s.getZ()+az*.85/strength);
        if(!world.standable(px,y,pz)||!level.getWorldBorder().isWithinBounds(new BlockPos(px,y,pz)))return;
        double factor=Math.min(1,.12/strength);
        if(level.noCollision(s,s.getBoundingBox().move(ax*factor,0,az*factor)))s.push(ax*factor,0,az*factor);
    }

    private void move(ServerLevel l, long now, double near, double[] aside, boolean surgeOnOrder) {
        if(s instanceof FriendlySoldier f && f.windowContact()!=null){
            s.getNavigation().stop();
            if(s.getMoveControl() instanceof SoldierMoveControl mc && mc.sliding())mc.stopSlide();
            return;
        }
        int go = brain.go;
        if(s instanceof SoldierMob guard && guard.front!=null && go==SoldierBrain.GO_PATROL){
            if(Math.hypot(body.goalX()-s.getX(),body.goalZ()-s.getZ())<3){s.getNavigation().stop();return;}
            go=SoldierBrain.GO_GOAL;
        }
        if (detour != null && now < detourUntil && go != SoldierBrain.GO_NONE) {
            if (lastGo != -2 && request(now,false)) { s.getNavigation().moveTo(detour.x, detour.y, detour.z, RUN); lastGo = -2; }
            return;
        }
        if (detour != null && now >= detourUntil) { detour = null; lastGo = -1; }
        // SOLDIER-ANIM-P: a rifleman's peek and its way back slide straight (no path search, no budget, the facing kept); the
        // first peek tick writes only the pose (the client starts the raise), the slide starts on the second
        SoldierMoveControl mc = s.getMoveControl() instanceof SoldierMoveControl m ? m : null;
        if (mc != null && brain.tempo && slideMode && (go == SoldierBrain.GO_PEEK || go == SoldierBrain.GO_RETURN)) {
            Vec3 to = go == SoldierBrain.GO_PEEK ? peekSpot : peekOrigin;
            if (to != null) {
                if (!s.getNavigation().isDone()) s.getNavigation().stop();
                if (go == SoldierBrain.GO_PEEK && brain.peekT <= 1) { lastGo = go; return; }
                mc.slideTo(to.x, to.z, go == SoldierBrain.GO_PEEK ? SoldierSlide.PEEK_SPEED : SoldierSlide.RETURN_SPEED);
                lastGo = go;
                return;
            }
        }
        if (mc != null && mc.sliding()) mc.stopSlide();
        if (go == SoldierBrain.GO_NONE) {
            if(waitingPath){SoldierPathBudget.release(s.getId());waitingPath=false;}
            if (!s.getNavigation().isDone()) s.getNavigation().stop();
            lastGo = go;
            return;
        }
        if (poseNow == SoldierPose.PRONE && !crawl) { s.getNavigation().stop(); lastGo = -1; return; }
        if (crawl) s.getNavigation().setSpeedModifier(.43);
        else if (go==SoldierBrain.GO_GOAL && !s.getNavigation().isDone() && (surging || surgeOnOrder)) {
            double dist=Math.hypot(body.goalX()-s.getX(),body.goalZ()-s.getZ());
            s.getNavigation().setSpeedModifier(surgeOnOrder || sense.retreating || sense.sprint ? 1.75 : dist>LEG ? RUN : WALK);
        }
        surging=surgeOnOrder;
        boolean fresh = go != lastGo;
        if (fresh && !s.getNavigation().isDone()) s.getNavigation().stop();
        if (!fresh && now < nextPath && !s.getNavigation().isDone()) return;
        if(fresh)streetAttempt=0;
        if(go==SoldierBrain.GO_GOAL && streetAttempt>0 && now<nextPath
                && Math.hypot(body.goalX()-s.getX(),body.goalZ()-s.getZ())>SoldierStreetRelay.FAR)return;
        // SOLDIER-4D2a (PL-022: follow first): a player's soldier catching up with its owner takes the tick's follow slot first
        SoldierSquad route=go==SoldierBrain.GO_GOAL && s.onGround() && !sense.retreating && !body.followPriority()
                && !s.isInWater() && now>=pathRetry ? squadOf() : null;
        if(route!=null && body.member()>0 && followTrail(route,now,surgeOnOrder)){
            lastGo=go;
            nextPath=now+SoldierPathBudget.repath(near);
            return;
        }
        if(!request(now,body.followPriority() && brain.go==SoldierBrain.GO_GOAL))return;
        if((go==SoldierBrain.GO_GOAL || go==SoldierBrain.GO_PATROL) && aim==null && !sense.retreating
                && s instanceof SoldierMob scout && BionicSignals.spotter(scout)
                && scout.bionic().climb(l,scout,world,squadOf(),now)){
            lastGo=go;
            nextPath=now+100;
            return;
        }
        double tx, ty, tz, speed;
        switch (go) {
            case SoldierBrain.GO_ASIDE:
                tx = aside[0]; tz = aside[1]; ty = s.getY(); speed = RUN;
                break;
            case SoldierBrain.GO_COVER:
                if (cover == null) { lastGo = -1; return; }
                tx = cover[0] + .5; ty = cover[1]; tz = cover[2] + .5; speed = RUN;
                break;
            case SoldierBrain.GO_TACTIC:
                if (tactic == null) { lastGo = -1; return; }
                tx = tactic.x; ty = tactic.y; tz = tactic.z; speed = RUN;
                break;
            case SoldierBrain.GO_SEARCH:
                if (hunt == null) { lastGo = -1; return; }
                tx = hunt.x; tz = hunt.z; ty = seenSoldier ? hunt.y : groundY(l, tx, tz); speed = WALK;
                if (hunt != lastHunt) { lastHunt = hunt; lastGo = -1; }
                break;
            case SoldierBrain.GO_PEEK:
                if (peekSpot == null) { lastGo = -1; return; }
                tx = peekSpot.x; ty = peekSpot.y; tz = peekSpot.z; speed = RUN;
                break;
            case SoldierBrain.GO_RETURN:
                if (peekOrigin == null) { lastGo = -1; return; }
                tx = peekOrigin.x; ty = peekOrigin.y; tz = peekOrigin.z; speed = RUN;
                break;
            case SoldierBrain.GO_DUCK:
                if (duckSpot == null) { lastGo = -1; return; }
                tx = duckSpot.x; ty = duckSpot.y; tz = duckSpot.z; speed = RUN;
                break;
            case SoldierBrain.GO_PATROL:
                if (patrol == null) { lastGo = -1; return; }
                tx = patrol.x; ty = patrol.y; tz = patrol.z; speed = WALK;
                break;
            default: {
                double dx = body.goalX() - s.getX(), dz = body.goalZ() - s.getZ(), dist = Math.hypot(dx, dz);
                if(go==SoldierBrain.GO_GOAL && dist>SoldierStreetRelay.FAR){
                    boolean moved=streetLeg(l,crawl?.43:sense.retreating || surgeOnOrder?1.75:RUN);
                    if(moved && route!=null && body.member()==0)publishTrail(route,now);
                    streetAttempt=moved?0:streetAttempt+1;
                    nextPath=now+(moved?SoldierPathBudget.repath(near):10);
                    lastGo=go;
                    pathResult(moved,now);
                    return;
                }
                streetAttempt=0;
                double f = dist > LEG ? LEG / dist : 1;
                tx = s.getX() + dx * f; tz = s.getZ() + dz * f;
                ty = groundY(l, tx, tz);
                speed = sense.retreating || surgeOnOrder ? 1.75 : dist > LEG ? RUN : WALK;
            }
        }
        nextPath = now + SoldierPathBudget.repath(near);
        lastGo = go;
        if (go == SoldierBrain.GO_COVER || go == SoldierBrain.GO_TACTIC) {
            BlockPos goal = BlockPos.containing(tx, ty, tz);
            Path path = world.standable(goal.getX(), goal.getY(), goal.getZ()) ? s.getNavigation().createPath(goal, 0) : null;
            if (path != null && path.canReach() && s.getNavigation().moveTo(path, crawl ? .43 : sense.sprint || go == SoldierBrain.GO_TACTIC ? 1.75 : speed)) {
                pathStatus = "moving";
                return;
            }
            s.getNavigation().stop();
            if (window != null) leaveWindow(squadOf(),now);
            pathStatus = "unreachable";
            pathRetry = now + 35;
            failedPath = true;
            tactic = null;
            cover = null;
            coverFire = false;
            SoldierSquad q = squadOf();
            if (q != null) q.claims.release(body.member());
            return;
        }
        if (go == SoldierBrain.GO_PEEK || go == SoldierBrain.GO_RETURN) {
            // SOLDIER-4B3 (review V1): a peek is often one block - moveTo's path takes "within 1" as there already (the soldier
            // never stepped out; 31 % of the batch's peeks moved under 0.3); the cell itself (accuracy 0)
            Path exact = s.getNavigation().createPath(BlockPos.containing(tx, ty, tz), 0);
            if (exact != null && s.getNavigation().moveTo(exact, speed)) return;
            if(!SoldierPathBudget.retry(now,budgetDistance)){pathResult(false,now);return;}
        }
        boolean moved=s.getNavigation().moveTo(tx, ty, tz, speed);
        if(moved && route!=null && body.member()==0)publishTrail(route,now);
        pathResult(moved,now);
    }

    private int streetAttempt;
    private boolean streetLeg(ServerLevel level,double speed){
        int range=SoldierStreetRelay.range(world,s.getBlockX(),s.getBlockZ());
        if(range==0)return false;
        int town=s instanceof FriendlySoldier f?f.homeTown:
                s instanceof SiegeSoldier soldier && soldier.front==null?soldier.town():-1;
        int[] point=SoldierStreetRelay.pick(world,s.getX(),s.getBlockY(),s.getZ(),body.goalX(),body.goalZ(),
                range,streetAttempt,(x,z)->{
                    if(town<0)return SoldierStreetRelay.UNKNOWN;
                    if(com.yourname.radaraddon.campaign.CampaignCitySiege.houseAt(x,z)!=null)
                        return SoldierStreetRelay.BLOCKED;
                    return com.yourname.radaraddon.campaign.CampaignCitySiege.infantryStreet(
                            level,town,x,z,SoldierStreetRelay.UNKNOWN);
                },(x,z)->{
                    var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                    if(chunk==null)return SoldierStreetRelay.BLOCKED;
                    int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
                    BlockPos feet=new BlockPos(x,y,z);
                    return level.getWorldBorder().isWithinBounds(feet) && level.isPositionEntityTicking(feet)
                            ?y:SoldierStreetRelay.BLOCKED;
                });
        if(point==null)return false;
        var nav=s.getNavigation();
        Path path=nav.createPath(new BlockPos(point[0],point[1],point[2]),0,range);
        return marchReady(level,path) && nav.moveTo(path,speed);
    }

    /** Ground under a point if its chunk is loaded and it is not a roof well above the soldier; else the soldier's own height. */
    private int marchPose(){
        if(s instanceof SoldierMob actor && actor.traverse.active()) return actor.traverse.arm(s.level().getGameTime());
        if(s instanceof FriendlySoldier f && f.roomStep()!=null){
            if(f.underLintel())return SoldierPose.PRONE;
            if(f.atWindow())return SoldierPose.AIM;
            return s.distanceToSqr(f.goalX(),f.indoorY(),f.goalZ())<.09?SoldierPose.HOLD:SoldierPose.WALK;
        }
        return s.getNavigation().isDone()?SoldierPose.HOLD:SoldierPose.WALK;
    }
    private void roomMove(ServerLevel l,FriendlySoldier walker,RoomStep step){
        s.getNavigation().stop();
        BlockPos feet=new BlockPos(step.x(),step.y(),step.z());
        if(!l.hasChunkAt(feet))return;
        double x=step.x()+.5,z=step.z()+.5;
        double d=Math.hypot(s.getX()-x,s.getZ()-z);
        if(d<.16 && Math.abs(s.getY()-step.y())<.55){
            walker.turnToLine();
            if(walker.atWindow()){
                int[] w=step.spot();
                s.getLookControl().setLookAt(x+w[3]*4,s.getEyeY(),z+w[4]*4);
            }
            return;
        }
        if(d>1.85 || Math.abs(s.getY()-step.y())>1.65)return;
        if(d<=1.5)openWood(l,feet);
        // Vanilla collision steps onto both halves. Asking MoveControl for +1 would jump into the ceiling.
        // At the foot of some flights a wall leaves only a side approach. The high
        // half there can require vanilla's normal one-block jump.
        boolean side=step.stair() && ((step.surface()-HouseRooms.STAIR)%2==0
            ? s.getBlockX()!=step.x() : s.getBlockZ()!=step.z());
        double y=step.stair() && !side?s.getY():step.y();
        boolean ledge=walker.windowMoving() && step.previous()==null && step.window()>=0;
        s.getMoveControl().setWantedPosition(x,y,z,d<.48?.55:ledge?.65:WALK);
    }
    private double marchX=Double.NaN,marchY=Double.NaN,marchZ;
    private long nextMarch;
    private static final int[] MARCH_TURNS={0,35,-35,70,-70};
    private int marchChoice;
    private Vec3 marchFrom;

    // Probe columns only. A failed search resumes at the next choice on the next budget grant.
    private BlockPos marchPoint(ServerLevel l,double dx,double dz,double d,long now){
        int choices=MARCH_TURNS.length*3;
        boolean waiting=false;
        for(int i=0;i<choices;i++){
            int choice=(marchChoice+i)%choices;
            int leg=16>>(choice%3);
            if(leg<16 && d<=leg)continue; // the longer leg already tested the destination
            double a=Math.toRadians(MARCH_TURNS[choice/3]);
            double step=Math.min(1,leg/d),cos=Math.cos(a)*step,sin=Math.sin(a)*step;
            int x=Mth.floor(s.getX()+dx*cos-dz*sin),z=Mth.floor(s.getZ()+dz*cos+dx*sin);
            BlockPos column=new BlockPos(x,s.getBlockY(),z);
            if(!l.getWorldBorder().isWithinBounds(column))continue;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null || !l.isPositionEntityTicking(column)){waiting=true;continue;}
            int y=com.yourname.radaraddon.campaign.CampaignRoadQuery.deckY(l,x,z);
            if(y==com.yourname.radaraddon.campaign.road.RoadDeck.NONE){
                // Use street level, not a rooftop or the top of a wall. Built decks can change grade.
                y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
                int grade=s.getBlockY();
                if(s instanceof SiegeSoldier unit && unit.town()>=0 && unit.front==null)
                    grade=com.yourname.radaraddon.campaign.CampaignCitySiege.infantryStreet(l,unit.town(),x,z,grade-1)+1;
                if(Math.abs(y-grade)>1)continue;
            }
            if(!world.standable(x,y,z))continue;
            marchChoice=(choice+1)%choices;
            return new BlockPos(x,y,z);
        }
        if(waiting && s instanceof SoldierMob m)m.motion.note("等待区块",now,16);
        else pathResult(false,now);
        return null;
    }

    private boolean marchReady(ServerLevel l,Path path){
        if(path==null || !path.canReach())return false;
        // Even a loaded destination can have a detour outside the ticking area.
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            BlockPos p=path.getNodePos(i);
            if(!world.loaded(p.getX(),p.getZ()) || !l.isPositionEntityTicking(p))return false;
        }
        return true;
    }

    private void march(ServerLevel l,long now) {
        if(s instanceof FriendlySoldier walker && walker.roomStep()!=null){
            marchX=Double.NaN;
            roomMove(l,walker,walker.roomStep());
            return;
        }
        double targetY=s instanceof FriendlySoldier f && f.indoors()?f.indoorY():Double.NEGATIVE_INFINITY;
        if(Double.isNaN(marchX) || marchY!=targetY || Math.hypot(marchX-body.goalX(),marchZ-body.goalZ())>.55){
            marchY=targetY;
            nextMarch=0;marchX=body.goalX();marchZ=body.goalZ();s.getNavigation().stop();
        }
        openDoor(l);
        if(s instanceof FriendlySoldier walker && walker.indoors()){
            if(s.distanceToSqr(body.goalX(),walker.indoorY(),body.goalZ())<.16){
                s.getNavigation().stop();
            }else if(now>=nextMarch && request(now,false)){
                var to=BlockPos.containing(body.goalX(),walker.indoorY(),body.goalZ());
                if(!l.hasChunkAt(to)){walker.motion.note("等待区块",now,10);nextMarch=now+8;return;}
                var path=s.getNavigation().createPath(to,0);
                boolean ok=path!=null && s.getNavigation().moveTo(path,RUN);
                pathResult(ok && path.canReach(),now);
                var team=squadOf();
                nextMarch=now+(ok && team!=null?team.mind.profile.keepTicks:10);
            }
            return;
        }
        if(s.isInWater())s.getJumpControl().jump();
        double dx=body.goalX()-s.getX(),dz=body.goalZ()-s.getZ(),d=Math.hypot(dx,dz);
        if(d<.8){
            s.getNavigation().stop();
            if(s instanceof FriendlySoldier walker)walker.turnToLine();
            return;
        }
        if (s instanceof SoldierMob actor && !actor.isPassenger() && (s.horizontalCollision || s.getNavigation().isDone())
                && now >= nextMarch && actor.traverse.begin(l,actor,now,body.goalX(),body.goalZ())) {
            beginTraverse(actor,now);
            return;
        }
        if(now<nextMarch || !request(now,false))return;
        boolean stalled=nextMarch!=0 && marchFrom!=null && Math.hypot(s.getX()-marchFrom.x,s.getZ()-marchFrom.z)<.65;
        if(nextMarch==0 || marchFrom!=null && !stalled)marchChoice=0;
        nextMarch=now+15;
        var nav=s.getNavigation();
        if(stalled)nav.stop();
        BlockPos point=marchPoint(l,dx,dz,d,now);
        if(point==null){
            marchFrom=null;
            nav.stop();return;
        }
        Path path=nav.createPath(point,0,24);
        boolean moved=marchReady(l,path) && nav.moveTo(path,RUN);
        if(!moved)nav.stop();
        marchFrom=moved?s.position():null;
        pathResult(moved && !stalled,now);
    }

    private double groundY(ServerLevel l, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (l.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return s.getY();
        int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        return y > s.getY() + 6 ? s.getY() : y;
    }

    /** Turn the body to the threat while fighting (the art bakes the aim into the body; there is no separate head turn). */
    private void face(Vec3 threat, boolean watch) {
        boolean fighting = sense.throwing || brain.aiming
                || brain.state == SoldierBrain.RELOAD && threat != null && !sense.moving
                || urban.watch!=null || watch && brain.state == SoldierBrain.HOLD   // SOLDIER-4B3: watching from cover faces the way watched
                || brain.tempo && (brain.state == SoldierBrain.RETURN || brain.state == SoldierBrain.WAIT);   // SOLDIER-ANIM-P
        if (!fighting || threat == null) return;
        s.getLookControl().setLookAt(threat.x, threat.y, threat.z, 30f, 30f);
        float yaw = (float) (Mth.atan2(threat.z - s.getZ(), threat.x - s.getX()) * Mth.RAD_TO_DEG) - 90f;
        boolean quick = brain.tempo && (brain.state == SoldierBrain.PEEK || brain.state == SoldierBrain.RETURN);   // SOLDIER-ANIM-P: 45 a tick
        s.setYRot(Mth.approachDegrees(s.getYRot(), yaw, quick ? 45f : 20f));
        s.yBodyRot = s.getYRot();
        s.yHeadRot = s.getYRot();
    }

    /** Opens a wooden door on the next path node (the path's door nodes; iron doors stay shut). */
    private void openDoor(ServerLevel l) {
        Path path = s.getNavigation().getPath();
        if (path == null || path.isDone()) return;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2); i++) {
            Node n = path.getNode(i);
            BlockPos at = new BlockPos(n.x, n.y + 1, n.z);
            if (s.distanceToSqr(at.getX() + .5, s.getY(), at.getZ() + .5) > 2.25) continue;
            openWood(l,at.below());
            openWood(l,at);
        }
    }
    private void openWood(ServerLevel l,BlockPos p){
        if(!l.hasChunkAt(p))return;
        BlockState st=l.getBlockState(p);
        if(st.getBlock() instanceof DoorBlock door && DoorBlock.isWoodenDoor(st) && !st.getValue(DoorBlock.OPEN))
            door.setOpen(s,l,st,p,true);
    }
}

