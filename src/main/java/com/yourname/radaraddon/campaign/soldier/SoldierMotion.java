package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import net.minecraft.server.level.ServerLevel;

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
    private void release(SoldierMob s){
        SoldierMob o=find(s,patient);
        if(o!=null && s.getUUID().equals(o.motion.helper))o.motion.helper=null;
        o=find(s,helper);
        if(o!=null && s.getUUID().equals(o.motion.patient)){
            o.motion.patient=null;stop(o);o.motion.version++;
        }
        helper=patient=null;kneel=0;pullTicks=0;pulled=false;
    }
    public void cancel(SoldierMob s){
        if(rollFrom>-1000)s.cue(SoldierField.CANCEL_ROLL);
        rollFrom=-1000;diveUntil=pinnedUntil=0;
        boolean walking=patient!=null || route!=null;
        release(s);
        SoldierPathBudget.release(s.getId());
        if(s instanceof FriendlySoldier f && !f.meetingTransport())f.clearMarch();
        if(walking)stop(s);
        if(downUntil>0)nextMeet=downUntil;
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
        return s.isAlive() && !s.isPassenger() && !s.grenadeThrowActive() && s.canStand()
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
    boolean stagger(SoldierMob s,long now){
        if(s.group().squad(s)==null || !free(s) || nextFall>now || s.isInWater() || !s.onGround())return false;
        release(s);downUntil=now+55;nextFall=now+200;nextMeet=now+4;
        return true;
    }
    private long proneSince=-1, lastPass=-1000, lastPin=-1000, lastBlast=-1000, pinnedUntil, diveUntil, nextDodge, rollFrom=-1000;
    private int passes, pullTicks;
    private double rollX,rollZ;
    private boolean pulled;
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

    private boolean pull(SoldierMob s,SoldierMob o,long now){
        if(pulled || now>=assistUntil-6 || o.motion.downUntil<=now+6)return false;
        double dx=s.getX()-o.getX(), dz=s.getZ()-o.getZ(),gap=Math.hypot(dx,dz);
        if(gap<.75 || gap>1.8 || Math.abs(s.getY()-o.getY())>.18)return false;
        dx/=gap;dz/=gap;
        double len=.084;
        if(!room(s,len*dx,len*dz,false) || !room(o,len*dx,len*dz,false))return false;
        float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
        o.setYRot(yaw);o.setYBodyRot(yaw);o.setYHeadRot(yaw);
        s.setYRot(yaw+180);s.setYBodyRot(yaw+180);s.setYHeadRot(yaw+180);
        step(s,len*dx,len*dz);
        step(o,len*dx,len*dz);
        if(pullTicks++==0)o.cue(SoldierField.PULLED);
        if(pullTicks>=14)pulled=true;
        note("拖离伤员",now,2);
        return true;
    }

    private void invite(SoldierMob s,SoldierSquad q,long now){
        nextMeet=now+10;
        if(q.mind.stress.mood()==SquadMood.PINNED || fast || now-issued<5)return;
        SoldierMob best=null;
        double range=q.mind.profile.assistRange,dist=range*range;
        for(var b:s.group().mates(s)){
            if(b==s || b.squad()!=s.squad() || !(b instanceof SoldierMob o) || !free(o))continue;
            var m=o.motion;
            if(m.patient!=null || m.helper!=null || m.downUntil>now || m.pauseUntil>now || m.fast
                || now-m.issued<5 || !Objects.equals(route,m.route) || stage!=m.stage || o.distanceToSqr(s)>dist)continue;
            best=o;dist=o.distanceToSqr(s);
        }
        if(best==null)return;
        helper=best.getUUID();best.motion.patient=s.getUUID();
        best.motion.assistUntil=Math.min(downUntil,now+36);
        best.motion.kneel=0;best.motion.meetRetry=0;best.motion.pullTicks=0;best.motion.pulled=false;
        stop(best);
    }
    private int aid(SoldierMob s,long now){
        var o=find(s,patient);
        if(o==null || o.squad()!=s.squad() || !free(o) || !s.getUUID().equals(o.motion.helper)
            || now>=assistUntil || now>=o.motion.downUntil || o.distanceToSqr(s)>225){
            release(s);stop(s);version++;return -1;
        }
        s.getLookControl().setLookAt(o,30,25);
        if(s.distanceToSqr(o)>3.24 || !s.hasLineOfSight(o)){
            kneel=0;note("会合同伴",now,3);
            if(now>=meetRetry && SoldierPathBudget.request(now,s.squad(),s.getId(),false)){
                meetRetry=now+10;s.getNavigation().moveTo(o,1.05);
            }
            return SoldierPose.WALK;
        }
        stop(s);
        if(kneel>=3 && pull(s,o,now))return SoldierPose.DRAG;
        if(kneel>=3)pulled=true;
        if(kneel==0 || kneel==3)s.cue(SoldierField.AID);
        note("扶起同伴",now,3);
        if(++kneel>=10)o.motion.downUntil=Math.min(o.motion.downUntil,now+4);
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
        if(q==null)return -1;
        var mind=q.mind;var profile=mind.profile;
        mind.stress.tick(now);
        if(!free(s) || q.skipPick(now)){
            if(patient!=null){stop(s);version++;}
            if(helper!=null || patient!=null)release(s);
            if(rollFrom>-1000)s.cue(SoldierField.CANCEL_ROLL);
            rollFrom=-1000;diveUntil=0;proneSince=-1;
            downUntil=pauseUntil=0;
            if(s instanceof FriendlySoldier f && (f.indoors() || f.boarding() || f.inLine()))departed=true;
            return -1;
        }
        if(now<downUntil){
            if(helper!=null && find(s,helper)==null)helper=null;
            if(helper==null && now>=nextMeet && downUntil-now>14)invite(s,q,now);
            proneSince=-1;
            return pause(s,helper==null?"起身中":"同伴协助",now,downUntil-now<=5?SoldierPose.CROUCH:SoldierPose.DOWNED);
        }
        if(helper!=null)release(s);
        if(patient!=null)return aid(s,now);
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
