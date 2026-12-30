package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Transient member work. A reservation is valid only while both ends still agree. */
public final class SoldierMotion {
    private UUID route,helper,patient;
    private int stage,targetX,targetZ,version,attempts;
    private long renewed=-1000,issued=-1000,impact=-1000,pauseUntil,nextPause,reacted=-1000;
    private long downUntil,nextFall,kneel,nextMeet,assistUntil,meetRetry,prepareUntil,waitUntil;
    private long advanced,reported,until,observed=-1000,nextGather;
    private long gatheringUntil;
    private double px,pz,destX=Double.NaN,destZ;
    private boolean fast,departed;
    private String reason="";
    private final ArrayDeque<String> history=new ArrayDeque<>(8);
    public boolean active(long now){return route!=null && now-renewed<=15;}
    public int version(){return version;}
    public String reason(long now){return until>=now?reason:"";}
    public String trace(SoldierMob s){
        return "squad="+s.squad()+" member="+s.member()+" route="+route+"/"+stage+" v="+version+
            " goal="+targetX+","+targetZ+" progress="+advanced+" report="+reported+" next="+until+
            " helper="+helper+" patient="+patient+" "+history;
    }
    public void note(String why,long now,int ttl){
        if(!why.equals(reason) || now>until+1){
            if(history.size()==8)history.removeFirst();
            history.addLast(now+" "+why);
        }
        reason=why;until=now+ttl;
    }
    public boolean stalled(long now){return attempts>=3 || active(now) && now-advanced>=100;}
    void result(boolean ok,long now){
        attempts=ok?0:Math.min(10,attempts+1);
        note(ok?(stalled(now)?"通行受阻":"行进"):attempts>=3?"暂不可达":"重新寻路",now,20);
    }
    private void progress(SoldierMob s,long now){
        reported=now;
        if(Math.abs(s.getX()-px)+Math.abs(s.getZ()-pz)>.65){
            advanced=now;px=s.getX();pz=s.getZ();attempts=0;
        }
    }
    private static void stop(SoldierMob s){
        s.getNavigation().stop();
        if(s.getMoveControl() instanceof SoldierMoveControl move)move.stopSlide();
    }
    private static SoldierMob find(SoldierMob s,UUID id){
        return id!=null && s.level() instanceof ServerLevel l && l.getEntity(id) instanceof SoldierMob o?o:null;
    }
    void release(SoldierMob s){
        SoldierMob o=find(s,patient);
        if(o!=null && s.getUUID().equals(o.motion.helper)){
            o.motion.helper=null;
            o.motion.nextMeet=0;
            o.cue(SoldierField.AID_END);
        }
        o=find(s,helper);
        if(o!=null && s.getUUID().equals(o.motion.patient)){
            o.motion.patient=null;
            o.motion.kneel=0;
            o.motion.nextAid=s.level().getGameTime()+30;
            o.cue(SoldierField.AID_END);
            stop(o);o.motion.version++;
        }
        if(patient!=null)nextAid=s.level().getGameTime()+30;
        if(patient!=null || helper!=null || rescuer!=null)s.cue(SoldierField.AID_END);
        rescuer=helper=patient=null;
        kneel=0;
    }
    public void cancel(SoldierMob s){
        if(rollFrom>-1000)s.cue(SoldierField.CANCEL_ROLL);
        rollFrom=-1000;diveUntil=pinnedUntil=0;
        boolean walking=patient!=null || route!=null;
        if(!s.bleedingOut() && patient==null && helper!=null)release(s);
        SoldierPathBudget.release(s.getId());
        if(s instanceof FriendlySoldier f && !f.meetingTransport())f.clearMarch();
        if(walking)stop(s);

        nextGather=gatheringUntil=0;
        route=null;stage=targetX=targetZ=0;issued=-1000;version++;prepareUntil=waitUntil=pauseUntil=0;departed=false;
        attempts=0;destX=Double.NaN;fast=false;reason="";until=0;
    }
    public void order(FriendlySoldier s,UUID id,int step,int x,int z,boolean quick,long now){
        if(!id.equals(route) || stage!=step || x!=targetX || z!=targetZ || fast!=quick){
            cancel(s);stop(s);
            route=id;stage=step;targetX=x;targetZ=z;fast=quick;
            issued=advanced=now;nextGather=now+100;px=s.getX();pz=s.getZ();
            var q=s.squadData;
            if(q!=null){
                q.relay.remove(s.member());
                q.claims.release(s.member());q.leanClaims.release(s.member());
            }
            s.command(SoldierAction.ADVANCE,false);
            note("接令",now,4);
        }
        renewed=now;
    }
    private static boolean free(SoldierMob s){
        return s.isAlive() && !s.bleedingOut() && !s.isPassenger() && !s.grenadeThrowActive() && s.canStand()
            && (!(s instanceof FriendlySoldier f) || f.autonomous() && !f.boarding() && !f.indoors() && !f.inLine());
    }
    void incident(SoldierMob s,long now,int weight){
        incident(s,now,weight,false);
    }
    void incident(SoldierMob s,long now,int weight,boolean area){
        var q=s.group().squad(s);
        if(q==null)return;
        if(s.ashFogWalker() && s.level() instanceof ServerLevel l && s.bionic().filtered(l,s))weight=BionicMask.weight(weight);
        impact=now;
        int others=0,close=0;
        for(var b:s.group().mates(s))if(b!=s && b.squad()==s.squad() && b.mob().isAlive()){
            others++;
            if(b.mob().distanceToSqr(s)<=48*48)close++;
        }
        if(area || others<2 || close>0)q.mind.stress.report(now,s.getUUID(),weight,others==0);
    }
    private long staggerUntil,nextStagger,lastBlow=-1000,riseUntil;
    private double staggerX,staggerZ;
    private float imbalance;
    private int steps;
    private UUID rescuer;
    private long aidStart;
    private int playerHit;

    private static void halt(SoldierMob s) {
        stop(s);
        s.traverse.stop();
        s.setSprinting(false);
        s.xxa=s.zza=0;
        var velocity=s.getDeltaMovement();
        s.setDeltaMovement(0,velocity.y,0);
    }

    private void interrupt(SoldierMob s) {
        release(s);
        if(rollFrom>-1000)s.cue(SoldierField.CANCEL_ROLL);
        rollFrom=-1000;
        diveUntil=pinnedUntil=pauseUntil=riseUntil=0;
        halt(s);
    }

    boolean stagger(SoldierMob s,long now){
        if(s.bleedingOut() || nextFall>now || s.isPassenger() || s.isInWater() || !s.onGround())return false;
        interrupt(s);
        staggerUntil=0; downUntil=now+45; nextFall=now+200; nextMeet=downUntil;
        s.cue(SoldierField.DIVE);
        s.setSoldierPose(SoldierPose.DOWNED);
        return true;
    }

    void recoil(SoldierMob s,long now,Vec3 from,float amount,boolean shock) {
        if(patient!=null) { release(s); stop(s); version++; }
        if(now<nextStagger || now<downUntil || s.isPassenger() || s.isInWater() ||
                s.isInLava() || SoldierPose.flat(s.pose()) || (!shock && !s.onGround())) return;
        imbalance=(now-lastBlow>16 ? 0 : imbalance)+Math.min(4,amount);
        lastBlow=now;
        if(!shock && amount<5 && imbalance<6)return;
        interrupt(s);
        imbalance=0;
        nextStagger=now+50;
        staggerUntil=now+22;
        steps=0;
        double a=Math.toRadians(s.yBodyRot),sin=Math.sin(a),cos=Math.cos(a);
        double dx=from==null?0:s.getX()-from.x,dz=from==null?0:s.getZ()-from.z;
        double length=Math.hypot(dx,dz);
        staggerX=length>.01?dx/length:sin;
        staggerZ=length>.01?dz/length:-cos;
        double right=-staggerX*cos-staggerZ*sin;
        s.cue(right>.42?SoldierField.STAGGER_RIGHT:right<-.42?SoldierField.STAGGER_LEFT:SoldierField.STAGGER_BACK);
        s.setSoldierPose(SoldierPose.HOLD);
    }

    void collapse(SoldierMob s,long now,Vec3 from) {
        interrupt(s);
        staggerUntil=downUntil=0;
        s.setSoldierPose(SoldierPose.DOWNED);
        var q=s.group().squad(s);
        if(q!=null) {
            invite(s,now);
            if(helper!=null && (from!=null || q.inContact(now)) &&
                    now-q.smokeAt>=SoldierSmoke.SQUAD_GAP && !q.grenades.busy(now)
                    && s.level() instanceof ServerLevel l) {
                var other=find(s,helper);
                if(other!=null && !other.smokeSpent && !other.smokeReserved && !other.smoking()){
                    Vec3 screen=s.position();
                    if(from!=null)screen=screen.add(new Vec3(from.x-screen.x,0,from.z-screen.z).normalize().scale(3));
                    if(SquadSmoke.command(l,List.of(other),screen).startsWith("§a"))q.smokeAt=now;
                }
            }
        }
    }

    void rise(SoldierMob s,long now) {
        release(s);
        riseUntil=now+7;
        s.setSoldierPose(SoldierPose.CROUCH);
        version++;
    }

    private static void face(SoldierMob s,net.minecraft.world.entity.Entity other) {
        double dx=other.getX()-s.getX(),dz=other.getZ()-s.getZ();
        if(dx*dx+dz*dz<.001)return;
        float target=(float)Math.toDegrees(Math.atan2(-dx,dz));
        float head=s.yHeadRot+net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(target-s.yHeadRot),-12f,12f);
        s.setYHeadRot(head);
        s.getLookControl().setLookAt(other,12,20);
    }

    private static void aidProgress(ServerPlayer player,long elapsed) {
        int filled=(int)Math.max(0,Math.min(10,elapsed*10/AID_TICKS));
        player.displayClientMessage(Component.literal("正在拉起战友… §a"+"▌".repeat(filled)
                +"§8"+"▌".repeat(10-filled)+" §f"+elapsed*100/AID_TICKS+"%"),true);
    }

    void startAid(SoldierMob s,ServerPlayer player,long now) {
        if(!s.bleedingOut() || now>=s.bleedUntil || rescuer!=null || s.level()!=player.level()) return;
        release(s);
        rescuer=player.getUUID();
        aidStart=now;
        playerHit=player.getLastHurtByMobTimestamp();
        s.cue(SoldierField.PULLED);
        aidProgress(player,0);
    }

    // Runs independently of goal selection and distance throttling.
    void physicalTick(SoldierMob s,long now) {
        if(s.bleedingOut()){
            halt(s);
            if(rescuer!=null) {
                var p=s.level().getPlayerByUUID(rescuer);
                if(!(p instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                        || player.distanceToSqr(s)>2.56 || !player.hasLineOfSight(s)
                        || player.getLastHurtByMobTimestamp()!=playerHit) {
                    release(s);
                    nextMeet=now;
                } else {
                    face(s,player);
                    long elapsed=now-aidStart;
                    if(elapsed>=AID_TICKS) {
                        s.revive(now);
                        player.displayClientMessage(Component.literal("战友已起身"),true);
                    } else if(elapsed%5==0)
                        aidProgress(player,elapsed);
                    return;
                }
            }
            if(helper!=null){
                var o=find(s,helper);
                if(o==null || !o.isAlive() || !s.getUUID().equals(o.motion.patient) || now>=o.motion.assistUntil) {
                    release(s);
                    nextMeet=now;
                } else face(s,o);
            }
            if(helper==null && now>=nextMeet && s.bleedUntil-now>AID_TICKS) {
                var q=s.group().squad(s);
                if(q!=null)invite(s,now);
                else nextMeet=now+10;
            }
        } else if(now<downUntil) {
            halt(s);
            s.setSoldierPose(now>=downUntil-5?SoldierPose.CROUCH:SoldierPose.DOWNED);
        } else if(now<staggerUntil-8) {
            halt(s);
            if(steps<10) {
                double d=(10-steps++)/55.;
                if(room(s,staggerX*d,staggerZ*d,false))step(s,staggerX*d,staggerZ*d);
            }
        } else if((riseUntil!=0 && now>=riseUntil) || (downUntil!=0 && now>=downUntil)) {
            riseUntil=downUntil=0;
            s.setSoldierPose(SoldierPose.HOLD);
        }
    }

    int response(SoldierMob s,long now) {
        if(s.bleedingOut())return SoldierPose.DOWNED;
        if(now<downUntil)return now>=downUntil-5?SoldierPose.CROUCH:SoldierPose.DOWNED;
        if(now<riseUntil)return SoldierPose.CROUCH;
        if(now<staggerUntil-8)return SoldierPose.HOLD;
        if(patient!=null && !s.grenadeThrowActive())return aid(s,now);
        return -1;
    }

    private long proneSince=-1, lastPass=-1000, lastPin=-1000, lastBlast=-1000, pinnedUntil, diveUntil, nextDodge, rollFrom=-1000;
    private int passes;
    private long nextAid;
    private double rollX,rollZ;
    void incoming(SoldierMob s,long now){
        if(now-lastPass<3 || !s.isAlive() || s.isPassenger())return;
        passes=now-lastPass>24?1:Math.min(4,passes+1);
        lastPass=now;
        if(passes==1){s.cue(SoldierField.WHIZ);return;}
        if(now-lastPin>=14){
            lastPin=now;
            s.cue(SoldierField.PIN);
            incident(s,now,9);
        }
        pinnedUntil=now+26;
    }
    void blast(SoldierMob s,long now){
        if(now-lastBlast<12)return;
        lastBlast=now;s.cue(SoldierField.BLAST);
    }

    // Short translations use swept collision checks and block support at the
    // destination. No teleports, new paths, terrain tickets or vertical snaps.
    private static boolean room(SoldierMob s,double dx,double dz,boolean rolling){
        if(!s.onGround() || s.isInWater() || s.isInLava() || !Double.isFinite(dx+dz))return false;
        var level=s.level();
        var to=s.position().add(dx,0,dz);
        if(!SoldierGrenadeWorld.loaded(level,s.position(),to,1))return false;
        var box=s.getBoundingBox().expandTowards(dx,0,dz).deflate(.001);
        if(rolling)box=box.inflate(.10,.0,.10).expandTowards(0,.35,0);
        if(!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(s,box)
                || level.containsAnyLiquid(box))return false;
        var floor=net.minecraft.core.BlockPos.containing(to.x,to.y-.06,to.z);
        var support=level.getBlockState(floor);
        return support.isFaceSturdy(level,floor,net.minecraft.core.Direction.UP)
            && support.getFluidState().isEmpty() && Math.abs(floor.getY()+1-to.y)<.08;
    }
    private static void step(SoldierMob s,double dx,double dz){
        var old=s.getDeltaMovement();
        s.setDeltaMovement(0,old.y,0);
        s.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(dx,0,dz));
    }
    private int evade(SoldierMob s,long now){
        if(s.pose()!=SoldierPose.PRONE)proneSince=-1;
        else if(proneSince<0)proneSince=now;
        if(now<rollFrom+14){
            int n=(int)(now-rollFrom);
            double amount=SoldierField.rollStep(n);
            if(s.pose()!=SoldierPose.PRONE || !room(s,rollX*amount,rollZ*amount,true)){
                rollFrom=-1000;s.cue(SoldierField.CANCEL_ROLL);
            }else{
                stop(s);step(s,rollX*amount,rollZ*amount);
                note("侧滚避弹",now,2);return SoldierPose.PRONE;
            }
        }
        rollFrom=-1000;
        if(now<diveUntil)return pause(s,"紧急卧倒",now,SoldierPose.PRONE);
        if(now>=pinnedUntil || now<nextDodge || passes<3 || s.isPassenger() || s.pose()==SoldierPose.RELOAD
                || s.pose()==SoldierPose.THROW || !s.onGround() || s.isInWater() || s.isInLava())return -1;
        if(s.pose()==SoldierPose.PRONE){
            if(now-proneSince<12)return -1;
            nextDodge=now+70;
            double a=Math.toRadians(s.yBodyRot);
            for(int dir:new int[]{(s.getId()&1)==0?1:-1,(s.getId()&1)==0?-1:1}){
                double x=-dir*Math.cos(a),z=-dir*Math.sin(a);
                if(!room(s,x*.62,z*.62,true) || !room(s,x*1.24,z*1.24,true))continue;
                rollX=x;rollZ=z;rollFrom=now;
                s.cue(dir>0?SoldierField.ROLL_R:SoldierField.ROLL_L);
                stop(s);return SoldierPose.PRONE;
            }
        }else if(s.pose()==SoldierPose.RUSH || s.pose()==SoldierPose.WALK){
            if(!room(s,0,0,false))return -1;
            nextDodge=now+70;
            s.cue(SoldierField.DIVE);diveUntil=now+26;
            return pause(s,"紧急卧倒",now,SoldierPose.PRONE);
        }
        return -1;
    }

    private static final int AID_TICKS=50;

    private void invite(SoldierMob s,long now){
        nextMeet=now+10;
        if(s.squad()<0 || !s.bleedingOut() || rescuer!=null || helper!=null)return;
        SoldierMob best=null;
        double score=Double.POSITIVE_INFINITY;
        for(var b:s.group().mates(s)){
            if(b==s || b.squad()!=s.squad() || b.side()!=s.side() || !(b instanceof SoldierMob o)
                    || o.level()!=s.level() || !o.isAlive() || o.bleedingOut() || o.isPassenger()
                    || o.isNoAi() || o.grenadeThrowActive() || o.traverse.active() || o.dazedUntil>now
                    || o instanceof FriendlySoldier f && (f.boarding() || f.meetingTransport()))continue;
            var m=o.motion;
            double distance=o.distanceToSqr(s);
            if(distance>24*24 || m.patient!=null || m.helper!=null || m.downUntil>now || m.riseUntil>now
                    || m.staggerUntil>now || m.nextAid>now)continue;
            double cost=distance+(o.recentlyHurt()?225:0)+(o.pose()==SoldierPose.AIM?144:0)
                    +(m.fast || m.route!=null || o.frontMarch!=null?100:0)+(o.getNavigation().isDone()?0:36);
            if(cost<score){best=o;score=cost;}
        }
        if(best==null)return;
        helper=best.getUUID();
        best.motion.patient=s.getUUID();
        best.motion.assistUntil=Math.min(s.bleedUntil,now+160);
        best.motion.kneel=0;
        best.motion.meetRetry=0;
        stop(best);
        face(s,best);
    }

    private int aid(SoldierMob s,long now){
        var o=find(s,patient);
        if(o==null || !o.isAlive() || !o.bleedingOut() || o.squad()!=s.squad() || o.side()!=s.side()
                || s.isPassenger() || s.dazedUntil>now || !s.getUUID().equals(o.motion.helper)
                || now>=assistUntil || now>=o.bleedUntil || o.distanceToSqr(s)>28*28){
            release(s);stop(s);version++;return -1;
        }
        face(s,o);
        if(s.distanceToSqr(o)>2.56 || !s.hasLineOfSight(o)){
            if(kneel>0){
                s.cue(SoldierField.AID_END);
                o.cue(SoldierField.AID_END);
            }
            kneel=0;
            note("赶往伤员",now,3);
            if(now>=meetRetry && SoldierPathBudget.request(now,s.squad(),s.getId(),false)){
                meetRetry=now+10;
                s.getNavigation().moveTo(o,1.65);
            }
            return SoldierPose.RUSH;
        }
        halt(s);
        if(kneel==0){
            kneel=now+1;
            assistUntil=Math.min(o.bleedUntil,now+AID_TICKS+2);
            s.cue(SoldierField.AID);
            o.cue(SoldierField.PULLED);
        }
        note("扶起同伴",now,3);
        if(now+1-kneel>=AID_TICKS)o.revive(now);
        return SoldierPose.CROUCH;
    }
    private boolean lag(SoldierMob s){
        double own=Math.hypot(s.getX()-destX,s.getZ()-destZ);
        for(var b:s.group().mates(s))if(b!=s && b.squad()==s.squad() && b instanceof SoldierMob o && free(o)
            && Objects.equals(route,o.motion.route) && stage==o.motion.stage && o.motion.patient==null
            && s.distanceToSqr(o)<48*48 && Math.hypot(o.getX()-destX,o.getZ()-destZ)>own+7)return true;
        return false;
    }
    private int pause(SoldierMob s,String why,long now,int pose){
        note(why,now,2);stop(s);return pose;
    }
    int update(SoldierMob s,SoldierSquad q,long now){
        progress(s,now);
        if(route!=null && !active(now))cancel(s);
        if(q==null || s.bleedingOut() || patient!=null)return -1;
        var mind=q.mind;var profile=mind.profile;
        mind.stress.tick(now);
        if(!free(s) || q.skipPick(now)){
            if(helper!=null)release(s);
            if(rollFrom>-1000)s.cue(SoldierField.CANCEL_ROLL);
            rollFrom=-1000;diveUntil=0;proneSince=-1;
            downUntil=pauseUntil=0;
            if(s instanceof FriendlySoldier f && (f.indoors() || f.boarding() || f.inLine()))departed=true;
            return -1;
        }
        int dodge=evade(s,now);
        if(dodge>=0)return dodge;
        if(mind.stress.mood()==SquadMood.PINNED && now-impact<=23 && impact>=issued
            && impact>reacted && now>=nextPause){
            reacted=impact;pauseUntil=now+(fast?5:14)+Math.floorMod(s.getId(),7);nextPause=now+60;
        }
        if(now<pauseUntil)return pause(s,"短暂停步",now,SoldierPose.CROUCH);
        if(mind.stress.mood()==SquadMood.NERVOUS && now-impact<15){
            double a=Math.toRadians(s.yBodyRot+(s.member()%2==0?45:-45));
            s.getLookControl().setLookAt(s.getX()-Math.sin(a)*3,s.getEyeY(),s.getZ()+Math.cos(a)*3,25,15);
        }else if(mind.shared(s.getUUID(),now) && mind.observationAt>observed && now-observed>=25 && now-s.threatAt()>40){
            observed=now;s.getLookControl().setLookAt(mind.observedX,s.getEyeY(),mind.observedZ,20,15);
        }
        if(!s.hasGoal() || fast || q.inContact(now) || mind.stress.mood()!=SquadMood.CALM || q.relay.group()>=0)return -1;
        double x=route!=null?targetX+.5:s.goalX(),z=route!=null?targetZ+.5:s.goalZ();
        if(Double.isNaN(destX) || route==null && Math.hypot(x-destX,z-destZ)>12 && now>waitUntil+40){
            destX=x;destZ=z;
            if(Math.hypot(x-s.getX(),z-s.getZ())>5){
                prepareUntil=now+profile.prepare+s.member()%3;waitUntil=prepareUntil+profile.waitTicks;
                if(route==null)departed=false;
            }
        }
        if(!departed && now<prepareUntil){
            s.getLookControl().setLookAt(x,s.getEyeY(),z,25,15);
            return pause(s,"准备移动",now,SoldierPose.HOLD);
        }
        if(!departed && now<waitUntil && lag(s))return pause(s,"等待同伴",now,SoldierPose.HOLD);
        if(departed && route!=null && profile==SquadProfile.COOPERATIVE && now>=nextGather){
            nextGather=now+120;
            if(lag(s))gatheringUntil=now+profile.waitTicks;
        }
        if(now<gatheringUntil && lag(s))return pause(s,"等待归队",now,SoldierPose.HOLD);
        gatheringUntil=0;departed=true;return -1;
    }
}
