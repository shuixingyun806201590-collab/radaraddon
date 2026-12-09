package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.guidance.MissileSeekerRuntime;
import com.yourname.radaraddon.guidance.ProportionalNav;
import com.yourname.radaraddon.guidance.ProportionalNavCmd;
import com.yourname.radaraddon.guidance.SeekerBrain;
import com.yourname.radaraddon.guidance.SeekerGLimit;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

/**
 * 纯红外弹（AamKind.IR_FOX2）的唯一制导入口（IR-R1，用户 10-19）：
 * 导引头每 2 tick 采样视场（IrSceneScan）→ IrSeekerLogic 跟踪热点 → 每 tick 比例导引转向；
 * 不读 target_ship，不进 MissileGuidanceSystem 雷达航迹；引信对当前目标（非诱饵）结算。
 * 用户11-05指定的虚拟AI FOX2通过AiIrGuidance使用简化目标跟踪；玩家仍使用完整热源机制。
 */
public final class IrSeekerFlight {
    public static final String NBT_OWNED="radaraddon_irs_owned",NBT_CUE_SHIP="radaraddon_irs_cue_ship",NBT_CUE_ENTITY="radaraddon_irs_cue_ent",
            NBT_CUE_CONTACT="radaraddon_irs_cue_cmp",NBT_CUE_POS="radaraddon_irs_cue_p",NBT_CUE_KEY="radaraddon_irs_cue_key";
    public static final int STEP_TICKS=2;
    /** SL-1：连续无制导 tick 计数 / 是否曾经 TRACK 过。 */
    public static final String NBT_BLIND="radaraddon_irs_blind",NBT_HAD_LOCK="radaraddon_irs_had";
    /** Virtual AI launch without a thermal capture: this is an initial search bearing, never a heat lock. */
    public static final String NBT_SEARCH_ONLY="radaraddon_irs_search_only";
    /** 锁丢后（导引头记忆已用完）1 秒、发射后一直没锁上 2 秒即自毁。 */
    public static final int LOST_DESTRUCT_TICKS=20,SEARCH_DESTRUCT_TICKS=40;
    /** 离轨前不转向（与面包推力爬升段一致）。 */
    public static final int RAIL_TICKS=3;
    private IrSeekerFlight(){}

    public static boolean owns(Entity e){
        if(e==null||e.level().isClientSide())return false;
        if(com.yourname.radaraddon.eo.OpticalWeaponService.owns(e))return false;
        AamKind k=AamKind.fromEntity(e);
        return k==AamKind.IR_FOX2||k==AamKind.AA_IR_RADAR; // 双模弹也由红外导引头决定锁定（IR-R2），雷达只做中制导
    }

    /** 发射捕获（HUD/红石/AI/火控/单兵）→ 只记下初始指向用的热源，不写 target_ship。 */
    public static void cue(Entity e,long shipId){
        if(e==null)return;CompoundTag t=e.getPersistentData();
        t.putBoolean(NBT_OWNED,true);if(shipId!=0)t.putLong(NBT_CUE_SHIP,shipId);
        String living=t.getString("target");if(!living.isEmpty()&&!t.contains(NBT_CUE_ENTITY))t.putString(NBT_CUE_ENTITY,living);
        t.remove("target_ship");t.remove("ai_target_ship");t.putBoolean("radaraddon_guided",false);
        com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContext(e);
    }

    /** 发射前导引头捕获的任意热源（船/生物/战役单位/干扰弹位置）→ 初始指向。 */
    public static void cue(Entity e,IrCue c){
        if(e==null)return;
        e.getPersistentData().remove(NBT_SEARCH_ONLY);
        if(c==null){cue(e,0L);return;}
        CompoundTag t=e.getPersistentData();
        switch(c.kind){
            case IrHeatSource.SHIP->t.putLong(NBT_CUE_SHIP,c.shipId);
            case IrHeatSource.LIVING->{if(c.entity!=null)t.putString(NBT_CUE_ENTITY,c.entity.toString());}
            case IrHeatSource.CAMPAIGN->t.putLong(NBT_CUE_CONTACT,c.contact);
            default->{}
        }
        c.save(t,NBT_CUE_POS);t.putString(NBT_CUE_KEY,c.key());
        cue(e,c.shipOrZero());
    }
    public static void searchCue(Entity e,Vec3 point){
        if(e==null||point==null)return;
        cue(e,new IrCue(IrCue.POS,0,0,null,point));
        e.getPersistentData().putBoolean(NBT_SEARCH_ONLY,true);
    }
    /** 交接回执：这发弹是否已带上这条提示。 */
    public static boolean hasCue(Entity e,IrCue c){return e!=null&&c!=null&&c.key().equals(e.getPersistentData().getString(NBT_CUE_KEY));}

    /** trail 每 tick 调用；返回 true 表示本弹由红外导引头接管（调用方不要再走旧制导）。 */
    public static boolean tick(ServerLevel l,Entity m){
        if(!owns(m)||!VS2ReflectionHelper.isLiveMinecraftLevel(l))return false;
        CompoundTag t=m.getPersistentData();
        if(!t.getBoolean(NBT_OWNED))adoptLegacyCue(m);
        else if(t.getLong("target_ship")!=0||t.getLong("ai_target_ship")!=0){ // 发射后旧接口补写的船号只算一次指向提示
            if(t.getLong(NBT_CUE_SHIP)==0)t.putLong(NBT_CUE_SHIP,t.getLong("target_ship")!=0?t.getLong("target_ship"):t.getLong("ai_target_ship"));
            t.remove("target_ship");t.remove("ai_target_ship");}
        if(AamDropSafe.inFreefall(m)){IrFlightDiagnostics.waiting(m,"freefall");return true;}
        if(AamDropSafe.isDud(m)){IrFlightDiagnostics.waiting(m,"dud");return true;}
        if(m.tickCount<RAIL_TICKS){IrFlightDiagnostics.waiting(m,"rail");return true;}
        AamKind kind=AamKind.fromEntity(m);
        IrSeekerSpec spec=IrSeekerSpec.forMissile(kind,m.getClass().getName(),t.getBoolean("radaraddon_manpads"),
                com.yourname.radaraddon.radar.AirTargetCheck.airOnly(m))
                .trackScaled(com.yourname.radaraddon.flight.MissileTuning.get(m).speed());
        IrSeekerState s=IrSeekerStore.load(t);
        Vec3 pos=MunitionKinematics.worldPos(m),vel=MunitionKinematics.worldDelta(m);
        Vec3 body=vel.lengthSqr()>1e-8?vel.normalize():AamDropSafe.getLaunchDir(m);
        boolean simpleAi=AiIrGuidance.owns(m);
        if(s.axis==null){
            if(t.getBoolean(NBT_SEARCH_ONLY))IrSeekerLogic.searchCue(s,spec,pos,body,cuePos(l,t));
            else IrSeekerLogic.cue(s,spec,pos,body,cuePos(l,t));
        }
        long now=l.getGameTime();
        // Dual-mode midcourse: while the own fire-control radar still illuminates the cue ship and the IR seeker has nothing,
        // the radar track only points the seeker (and the missile); it never becomes the lock.
        Vec3 midcourse=kind==AamKind.AA_IR_RADAR&&!s.locked?radarMidcourse(l,t):null;
        // Budgeted + staggered: first sample immediately, then every STEP_TICKS on this missile's phase; over budget = reuse last result.
        // A restored old save has no world-space observation. Resample it before steering; rebasing its
        // old relative vector onto today's missile position would invent a moving target.
        boolean first=s.lastStep==Long.MIN_VALUE||(s.outcome==IrSeekerStep.TRACK&&s.samplePoint==null);
        if(first||(now-s.lastStep>=STEP_TICKS&&(IrScanBudget.due(now,m.getUUID(),STEP_TICKS)||now-s.lastStep>STEP_TICKS))&&(simpleAi||IrScanBudget.tryAcquire(l))){
            int dt=first?STEP_TICKS:(int)Math.min(20,now-s.lastStep);
            IrSeekerStep step;
            if(simpleAi)step=AiIrGuidance.sample(l,m,pos,s,spec);
            else{
                double half=s.locked?spec.gateHalfDeg:spec.searchHalfDeg;
                List<IrHeatSource> seen=IrSceneScan.scan(l,m,pos,s.axis==null?body:s.axis,half+spec.trackRateDegPerTick*dt,spec);
                com.yourname.radaraddon.campaign.PlayerAirFuze.discountFlares(l,m,seen);
                step=IrSeekerLogic.step(s,spec,pos,body,seen,dt,midcourse==null?null:midcourse.subtract(pos));
            }
            s.outcome=step.outcome;s.aimDir=step.aimDir;s.aimRange=step.range;s.aimVel=step.aimVel;s.lastStep=now;
            s.samplePoint=step.outcome==IrSeekerStep.TRACK?pos.add(step.aimDir.scale(step.range)):null;
            if(step.outcome==IrSeekerStep.TRACK&&step.primary!=null&&!step.primary.decoy()){
                s.trackPoint=pos.add(step.aimDir.scale(step.range));s.trackAt=now;
                if(fuze(l,m,s,step.primary,pos,spec)){IrSeekerStore.save(t,s);return true;}
            }else if(step.outcome==IrSeekerStep.MEMORY){
                // IR-1: a lock that slipped the gate keeps its fuze (closest approach so far) and keeps measuring the ship it tracked,
                // and the head slews to where the target should be now, so it can reacquire.
                Vec3 guess=memoryPoint(s,now);
                if(guess!=null&&s.axis!=null&&guess.subtract(pos).lengthSqr()>1e-6){s.axis=IrSeekerLogic.rotateToward(s.axis,guess.subtract(pos).normalize(),spec.trackRateDegPerTick*dt);
                    if(IrSeekerLogic.angleDeg(s.axis,body)>spec.gimbalDeg)s.axis=IrSeekerLogic.rotateToward(body,s.axis,spec.gimbalDeg);}
                if(s.fuzeShip!=0&&fuzeShip(l,m,s,s.fuzeShip,pos,spec)){IrSeekerStore.save(t,s);return true;}
            }else{s.minDist=Double.MAX_VALUE;s.minAt=null;s.fuzeShip=0;s.fuzePrev=null;s.fuzeShipAt=null;s.trackPoint=null;}
        }
        campaignContact(l,m,pos,vel);
        if(!m.isAlive()){return true;}
        Vec3 memory=s.outcome==IrSeekerStep.MEMORY?memoryPoint(s,now):null;
        if(s.outcome==IrSeekerStep.TRACK&&s.aimRange>0&&s.samplePoint!=null){
            Vec3 aim=s.samplePoint.add(s.aimVel.scale((now-s.lastStep)/20.0));
            // Logical rounds keep their observation unbiased; their consumer checks coverage every physics tick.
            long target=ircmTargetShip(s);
            if(target!=0&&!com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(m))
                aim=com.yourname.radaraddon.heliircm.HeliIrcmService.offsetAim(l,target,m.getUUID(),pos,aim);
            steer(l,m,pos,vel,aim,s.aimVel);
        }
        else if(memory!=null)steer(l,m,pos,vel,memory,s.aimVel);   // IR-1: MEMORY keeps guiding on the extrapolated track (was: fly straight)
        else if(midcourse!=null)steer(l,m,pos,vel,midcourse,midcourseVel(l,t));
        else FlightPublisher.hold(m);
        boolean guided=s.outcome==IrSeekerStep.TRACK||s.outcome==IrSeekerStep.MEMORY||midcourse!=null;
        if(guided){t.remove(NBT_BLIND);if(s.outcome==IrSeekerStep.TRACK)t.putBoolean(NBT_HAD_LOCK,true);}
        else t.putInt(NBT_BLIND,t.getInt(NBT_BLIND)+1);
        IrFlightDiagnostics.sample(m,s,vel);
        IrSeekerStore.save(t,s);return true;
    }

    /**
     * SL-1（用户 11-03 "失导的防空导弹失去制导后改成尽快自毁"）：探针里舰载红外防空弹没锁上（或锁丢了、记忆也过了）
     * 后仍按推力直飞到 1500 格包线才炸，最高爬到 y=652。现在：锁过又丢 ≥ LOST_DESTRUCT_TICKS、从没锁上 ≥ SEARCH_DESTRUCT_TICKS
     * 的连续无制导 tick（TRACK / MEMORY / 双模中制导都算有制导）→ 调用方空中自毁。只数离轨后的 tick；哑弹 / 自由落体不数。
     */
    public static boolean blindTooLong(Entity m){
        if(m==null)return false;CompoundTag t=m.getPersistentData();
        int blind=t.getInt(NBT_BLIND);
        return blind>=(t.getBoolean(NBT_HAD_LOCK)?LOST_DESTRUCT_TICKS:SEARCH_DESTRUCT_TICKS);
    }

    /** Last TRACK target point dead-reckoned to now (aimVel is blocks/second); null when there is none. */
    private static Vec3 memoryPoint(IrSeekerState s,long now){
        if(s.trackPoint==null||now<s.trackAt)return null;
        return s.trackPoint.add(s.aimVel.scale((now-s.trackAt)/20.0));
    }

    /** 旧档在飞的红外弹 / 旧接口写了 target_ship：转成一次性初始指向。 */
    private static void adoptLegacyCue(Entity m){
        CompoundTag t=m.getPersistentData();long ship=t.getLong("target_ship");if(ship==0)ship=t.getLong("ai_target_ship");
        cue(m,ship);
    }
    private static Vec3 cuePos(ServerLevel l,CompoundTag t){
        long ship=t.getLong(NBT_CUE_SHIP);
        // The first flight observation uses the same current loaded pose as the rack and scene scan.
        // A fast hull can already be outside the tracking gate around an older general radar-cache pose.
        if(ship!=0){
            if(com.yourname.radaraddon.campaign.CampaignSavedData.contactId(ship)){
                var c=VsShipCache.get(l,ship);if(c.isPresent())return c.get().pos();
            }else{Vec3 p=IrSceneShips.get(l).position(ship);if(p!=null)return p;}
        }
        String ent=t.getString(NBT_CUE_ENTITY);
        if(!ent.isEmpty())try{Entity e=l.getEntity(UUID.fromString(ent));if(e!=null)return e.position().add(0,e.getBbHeight()*.5,0);}catch(IllegalArgumentException badUuid){t.remove(NBT_CUE_ENTITY);}
        long contact=t.getLong(NBT_CUE_CONTACT);
        if(contact!=0){var u=com.yourname.radaraddon.campaign.CampaignRuntime.unit(l,contact);if(u!=null&&u.alive())return u.pos;}
        IrCue c=IrCue.load(t,NBT_CUE_POS);
        return c==null?null:c.pos;
    }
    /** 双模弹中制导点：本方火控仍在照射提示船时给出该船位置，否则 null。 */
    private static Vec3 radarMidcourse(ServerLevel l,CompoundTag t){
        long ship=t.getLong(NBT_CUE_SHIP);if(ship==0||!com.yourname.radaraddon.guidance.aam.AamSeekerLogic.isStillIlluminated(l,ship))return null;
        var c=VsShipCache.get(l,ship);return c.isPresent()?c.get().pos():null;
    }
    private static Vec3 midcourseVel(ServerLevel l,CompoundTag t){
        var c=VsShipCache.get(l,t.getLong(NBT_CUE_SHIP));return c.isPresent()&&c.get().vel()!=null?c.get().vel():Vec3.ZERO;
    }

    /** A sampled TRACK primary is authoritative. Neither a launch cue nor a remembered fuze target grants protection. */
    public static long ircmTargetShip(IrSeekerState s){
        if(s==null||!s.locked||s.outcome!=IrSeekerStep.TRACK||s.lastStep==Long.MIN_VALUE
                ||s.key==null||!s.key.startsWith("ship:"))return 0;
        try{long id=Long.parseLong(s.key.substring(5));return id>0&&s.key.equals("ship:"+id)?id:0;}
        catch(NumberFormatException invalid){return 0;}
    }

    /** Re-evaluate a temporary game aim through the existing steering limits, without observing, fuzing or advancing flight. */
    public static Vec3 ircmDirection(Entity m,Vec3 pos,Vec3 vel,Vec3 aim,Vec3 aimVelBps){
        double dist=pos.distanceTo(aim),speed=Math.max(.05,vel.length());
        boolean terminal=dist<=MissileSeekerRuntime.TERMINAL_RANGE;
        MissileFlightProfile flight=MissileFlightProfiles.forEntity(m);
        if(flight==null)return null;
        Vec3 intercept=MissileGuidanceSystem.computeInterceptPoint(pos,Math.max(15.0,speed*20.0),aim,aimVelBps);
        CompoundTag t=m.getPersistentData();
        Vec3 prev=t.contains("radaraddon_irs_pvx")?new Vec3(t.getDouble("radaraddon_irs_pvx"),t.getDouble("radaraddon_irs_pvy"),t.getDouble("radaraddon_irs_pvz")):null;
        ProportionalNavCmd cmd=ProportionalNav.compute(pos,vel,aim,aimVelBps,prev,false,intercept);
        double gMax=MissileDynamics.availableG(m,flight,speed,terminal,SeekerGLimit.isAi(m));
        return SeekerGLimit.clamp(cmd,speed,gMax).desiredDir();
    }

    private static void steer(ServerLevel l,Entity m,Vec3 pos,Vec3 vel,Vec3 aim,Vec3 aimVelBps){
        double dist=pos.distanceTo(aim),speed=Math.max(.05,vel.length());boolean terminal=dist<=MissileSeekerRuntime.TERMINAL_RANGE;
        if(!terminal&&dist>=Math.max(speed*2.0,8.0))FlightPublisher.applyPending(m);
        MissileFlightProfile flight=MissileFlightProfiles.forEntity(m);
        Vec3 intercept=MissileGuidanceSystem.computeInterceptPoint(pos,Math.max(15.0,speed*20.0),aim,aimVelBps);
        CompoundTag t=m.getPersistentData();Vec3 prev=t.contains("radaraddon_irs_pvx")?new Vec3(t.getDouble("radaraddon_irs_pvx"),t.getDouble("radaraddon_irs_pvy"),t.getDouble("radaraddon_irs_pvz")):null;
        ProportionalNavCmd cmd=ProportionalNav.compute(pos,vel,aim,aimVelBps,prev,false,intercept);
        double gMax=MissileDynamics.availableG(m,flight,speed,terminal,SeekerGLimit.isAi(m));
        boolean saturated=SeekerGLimit.saturated(cmd,gMax);cmd=SeekerGLimit.clamp(cmd,speed,gMax);SeekerBrain.markG(m,saturated);
        t.putDouble("radaraddon_irs_pvx",aimVelBps.x);t.putDouble("radaraddon_irs_pvy",aimVelBps.y);t.putDouble("radaraddon_irs_pvz",aimVelBps.z);
        Vec3 desired=cmd.desiredDir();
        if(desired==null||desired.lengthSqr()<1e-8||!FlightPublisher.steer(m,desired,flight,terminal,dist))FlightPublisher.hold(m);
    }

    /** 近炸：主热源（非诱饵）进入引信半径，或已逼近后开始远离（掠过）即起爆。 */
    private static boolean fuze(ServerLevel l,Entity m,IrSeekerState s,IrHeatSource h,Vec3 pos,IrSeekerSpec spec){
        if(!h.key.equals(s.fuzeKey)){s.fuzeKey=h.key;s.minDist=Double.MAX_VALUE;s.minAt=null;s.fuzePrev=null;s.fuzeShipAt=null;}
        s.fuzeShip=h.kind==IrHeatSource.SHIP?h.shipId:0;
        if(h.kind==IrHeatSource.SHIP)return fuzeShip(l,m,s,h.shipId,pos,spec);
        double d=surfaceDistance(l,h,pos);
        boolean pass=s.minDist<=spec.fuseRadius*3&&d>s.minDist+1.0;
        s.minDist=Math.min(s.minDist,d);
        if(d>spec.fuseRadius&&!pass)return false;
        if(h.kind==IrHeatSource.CAMPAIGN)hitCampaign(l,m,h.contact);
        IrFlightDiagnostics.result(m,pass?"source_pass":"source_radius",s,
                h.kind==IrHeatSource.CAMPAIGN?h.contact:0L,Double.NaN);
        MissileGuidanceSystem.explodeNow(m,l);return true;
    }
    /**
     * MF-1 (user 10-25 "ai的导弹总是提前引爆 导致伤害不了玩家载具"): against a VS hull the fuze used the ship's world AABB and a "pass" rule
     * armed anywhere within 3 fuse radii of it, so a lagging turn or a banking target (its AABB re-shapes) burst the round up to 15 blocks
     * off the box, further off the blocks, beyond its 16-power warhead. Now: direct voxel contact, else the range to the real hull
     * (ShipHullRange) within the fuse radius; a pass only counts after coming within 1.6 fuse radii of the blocks, and the round then
     * goes off where it was closest.
     * IR-1 (user 10-26 "红外弹很弱 老打不中"): seeker steps are 2 ticks apart, 26-33 blocks at 2.5x speed, so a 4-6 block pass often had
     * no sample near the hull and flew through. The closest approach between the previous fuze sample and now is swept in the ship's
     * frame (both endpoints relative to the ship centre at their own time) and measured to the hull, as the radar fuze does.
     */
    private static boolean fuzeShip(ServerLevel l,Entity m,IrSeekerState s,long shipId,Vec3 pos,IrSeekerSpec spec){
        // TC-2 rule 2: a heat source on the launch ship / its group never fuzes the round.
        if(!com.yourname.radaraddon.BreadMissileVsSafety.fuzeTargetOk(m,shipId))return false;
        if(com.yourname.radaraddon.vs2.ShipAimContact.placeAtDirectContact(l,m,shipId)){
            IrFlightDiagnostics.result(m,"direct_voxel",s,shipId,0);
            MissileGuidanceSystem.explodeNow(m,l);return true;
        }
        Object hull=VsPhysics.shipById(l,shipId);Vec3 shipNow=hull==null?null:VsPhysics.worldPos(hull);   // same centre ShipHullRange looks toward
        Vec3 prev=s.fuzePrev,prevShip=s.fuzeShipAt;s.fuzePrev=pos;s.fuzeShipAt=shipNow;
        if(prev!=null&&prevShip!=null&&shipNow!=null){
            Vec3 at=sweptClosest(prev.subtract(prevShip),pos.subtract(shipNow));
            if(at!=null){
                Vec3 p=shipNow.add(at);
                if(boxDistance(l,shipId,p)<=spec.fuseRadius*3){
                    double d=com.yourname.radaraddon.vs2.ShipHullRange.toHull(l,shipId,p,spec.fuseRadius*4);
                    if(d<s.minDist){s.minDist=d;s.minAt=p;}
                    if(d<=spec.fuseRadius){
                        m.setPos(p.x,p.y,p.z);
                        IrFlightDiagnostics.result(m,"swept_hull",s,shipId,d);
                        MissileGuidanceSystem.explodeNow(m,l);return true;
                    }
                }
            }
        }
        double box=boxDistance(l,shipId,pos);
        if(box>spec.fuseRadius*3){   // far from the hull's box: nothing to measure, unless a close pass happened between seeker steps
            if(s.minAt==null||s.minDist>spec.fuseRadius*1.6)return false;
            m.setPos(s.minAt.x,s.minAt.y,s.minAt.z);
            IrFlightDiagnostics.result(m,"pass_after_near_hull",s,shipId,s.minDist);
            MissileGuidanceSystem.explodeNow(m,l);return true;
        }
        double d=com.yourname.radaraddon.vs2.ShipHullRange.toHull(l,shipId,pos,box+spec.fuseRadius*4);
        boolean pass=s.minDist<=spec.fuseRadius*1.6&&d>s.minDist+1.0&&s.minAt!=null;
        if(d<s.minDist){s.minDist=d;s.minAt=pos;}
        if(d<=spec.fuseRadius){
            IrFlightDiagnostics.result(m,"hull_radius",s,shipId,d);
            MissileGuidanceSystem.explodeNow(m,l);return true;
        }
        if(!pass)return false;
        m.setPos(s.minAt.x,s.minAt.y,s.minAt.z);   // closest approach of the pass
        IrFlightDiagnostics.result(m,"closest_pass",s,shipId,s.minDist);
        MissileGuidanceSystem.explodeNow(m,l);return true;
    }
    /**
     * Closest point to the ship centre on the relative segment a -> b (ship frame), only when it lies strictly between the two
     * samples (an endpoint is measured by the sample itself); null otherwise.
     */
    static Vec3 sweptClosest(Vec3 a,Vec3 b){
        Vec3 ab=b.subtract(a);double len2=ab.lengthSqr();
        if(len2<1e-6)return null;
        double k=-a.dot(ab)/len2;
        if(!(k>0.0&&k<1.0))return null;
        return a.add(ab.scale(k));
    }
    private static double boxDistance(ServerLevel l,long shipId,Vec3 pos){
        Object ship=VsPhysics.shipById(l,shipId);AABB box=ship==null?null:VsPhysics.worldBounds(ship);
        if(box==null)return Double.MAX_VALUE;
        double dx=Math.max(0,Math.max(box.minX-pos.x,pos.x-box.maxX)),dy=Math.max(0,Math.max(box.minY-pos.y,pos.y-box.maxY)),dz=Math.max(0,Math.max(box.minZ-pos.z,pos.z-box.maxZ));
        return Math.sqrt(dx*dx+dy*dy+dz*dz);
    }
    private static double surfaceDistance(ServerLevel l,IrHeatSource h,Vec3 pos){
        AABB box=null;
        if(h.kind==IrHeatSource.SHIP){Object ship=VsPhysics.shipById(l,h.shipId);box=ship==null?null:VsPhysics.worldBounds(ship);}
        else if(h.kind==IrHeatSource.LIVING&&h.entity!=null){Entity e=l.getEntity(h.entity);box=e==null?null:e.getBoundingBox();}
        else if(h.kind==IrHeatSource.CAMPAIGN){var u=com.yourname.radaraddon.campaign.CampaignRuntime.unit(l,h.contact);if(u!=null)box=AABB.ofSize(u.pos,u.kind.dx,u.kind.dy,u.kind.dz);}
        if(box==null)return pos.distanceTo(h.pos);
        double x=Math.max(box.minX,Math.min(pos.x,box.maxX)),y=Math.max(box.minY,Math.min(pos.y,box.maxY)),z=Math.max(box.minZ,Math.min(pos.z,box.maxZ));
        return pos.distanceTo(new Vec3(x,y,z));
    }
    /** 战役虚拟单位没有实体：飞行线段穿过其包围盒即命中。 */
    private static void campaignContact(ServerLevel l,Entity m,Vec3 pos,Vec3 vel){
        if(!m.isAlive()||vel.lengthSqr()<1e-8)return;
        var hit=com.yourname.radaraddon.campaign.CampaignCollision.trace(l,pos,pos.add(vel));
        if(hit==null)return;hitCampaign(l,m,hit.unit().contact);
        IrFlightDiagnostics.result(m,"campaign_contact",null,hit.unit().contact,Double.NaN);
        MissileGuidanceSystem.explodeNow(m,l);
    }
    private static void hitCampaign(ServerLevel l,Entity m,long contact){
        var u=com.yourname.radaraddon.campaign.CampaignRuntime.unit(l,contact);if(u==null||!u.alive()||u.live())return;
        com.yourname.radaraddon.campaign.CampaignCollision.commit(l,m.getUUID(),u,CAMPAIGN_DAMAGE,com.yourname.radaraddon.campaign.CampaignCombat.owner(m));
    }
    /** 与战役逻辑弹的默认弹头一致（威力 6 × 12）。 */
    public static final double CAMPAIGN_DAMAGE=72;
}
