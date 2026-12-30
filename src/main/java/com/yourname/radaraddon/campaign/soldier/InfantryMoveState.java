package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.city.CityPlan.House;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

final class InfantryMoveState {
    private Vec3 cover,peek;
    private long plan,alarm,probe,phase;
    private boolean low;
    private House turned;
    Vec3 dest,watch,fire;
    long moveAt;
    boolean rush,mute;
    static boolean active(SoldierMob m,SoldierSquad squad){
        return squad!=null && CampaignCitySiege.besieged(SquadTactics.slot(squad,m))
            && !m.followPriority() && !(m instanceof FriendlySoldier f && (f.following || f.hold!=null || f.logisticsRecall));
    }
    void update(ServerLevel l,SoldierMob m,SoldierSquad squad,SoldierWorld world,long now,Vec3 direct,boolean primary,double range){
        if(!active(m,squad)){
            dest=watch=fire=cover=peek=null;mute=false;return;
        }
        SquadTactics t=SquadTactics.of(squad);
        t.update(l,m,squad,now);
        mute=!primary && t.silent(now);
        if(primary){fire=null;watch=null;mute=false;if(!reacting(t))dest=null;}
        long stage=t.breach.transition(now);
        if(now<plan && alarm==t.alert && phase==stage)return;
        if(phase!=stage){phase=stage;moveAt=0;}
        plan=now+10;
        dest=watch=fire=null;low=rush=false;
        if(alarm!=t.alert){alarm=t.alert;cover=peek=null;moveAt=0;probe=0;}
        if(primary && !reacting(t))return;
        if(!primary && t.retreat()){dest=t.station(m,now);rush=true;return;}
        if(!primary && t.works.working(m)){dest=m.position();return;}
        boolean entry=!primary && t.clearing(m);
        if(entry && t.breach.near(m)){
            dest=t.breach.travel(m,now);watch=t.breach.watch(m);
            low=t.breach.hold(now);rush=!low;return;
        }
        Vec3 threat=direct!=null?direct:t.danger;
        boolean alert=reacting(t);
        if(alert && threat!=null && CampaignCitySiege.houseAt(m.getBlockX(),m.getBlockZ())==null){
            if(cover==null && SoldierPathBudget.cover(now)){
                int[] pos=SoldierCover.find(world,m.getBlockX(),m.getBlockY(),m.getBlockZ(),threat.x,threat.z,false,0,0);
                if(pos!=null && squad.claims.free(pos[0]+.5,pos[1],pos[2]+.5,m.member(),now)){
                    cover=new Vec3(pos[0]+.5,pos[1],pos[2]+.5);
                    squad.claims.claim(cover.x,cover.y,cover.z,m.member(),now);
                }
            }
            if(cover!=null && (now<t.alert+40 || now>=t.flank)){
                dest=cover;rush=m.distanceToSqr(cover)>1;
                if(!rush || peek!=null){
                    watch=threat;
                    if(now>=probe && SoldierPathBudget.ray(now,3)){
                        probe=now+30;
                        peek=sight(l,world,threat,m.member());
                        if(peek==null)t.flank=now+80;
                    }
                    if(peek!=null && Math.floorMod(now+m.member()*10L,48)<28)dest=peek;
                    else low=true;
                    rush=false;
                }
                if(rush || low)return;
            }
        }else cover=peek=null;
        if(primary)return;
        var c=t.mark;
        boolean gun=SoldierKind.antiArmor(m.kind());
        if(direct==null && !mute && !SoldierKind.antiAir(m.kind())){
            Vec3 spot=null;
            if(c!=null && c.house()!=null && c.confidence(now)>=.5 && !entry)
                spot=Vec3.atCenterOf(c.aperturePos());
            if(gun && now>=t.rocket){
                var bag=FieldWorks.obstruction(l,m,t.front,true);
                if(bag!=null)spot=Vec3.atCenterOf(bag);
            }
            if(spot!=null && m.distanceToSqr(spot)<range*range && SoldierPathBudget.ray(now,1)){
                Vec3 edge=spot.add(m.getEyePosition().subtract(spot).normalize().scale(.8));
                if(SoldierBrainGoal.windowVisible(l,m.getEyePosition(),edge)
                    && (!gun || now>=t.rocket && safe(m,spot)))fire=edge;
            }
        }
        if(dest!=null)return;
        if(entry){
            House h=t.breach.target;
            if(turned!=h && m.distanceToSqr(h.doorX,h.doorY,h.doorZ)>49){
                Vec3 side=alley(m,world,h);
                if(side!=null && m.distanceToSqr(side)>4){dest=side;rush=true;return;}
                turned=h;
            }
            dest=t.breach.travel(m,now);rush=true;
        }else if((dest=t.station(m,now))!=null){
            watch=t.front;rush=m.distanceToSqr(dest)>9;
        }else if(direct==null && t.road!=null && fire==null){
            Vec3 dir=t.road.subtract(m.position()).multiply(1,0,1).normalize();
            double offset=(m.member()%3-1)*1.5;
            Vec3 lane=t.road.add(-dir.z*offset,0,dir.x*offset);
            dest=stand(world,lane);if(dest==null)dest=stand(world,t.road);
            rush=true;
        }else if((now<t.flank || gun && c!=null && fire==null && now>=t.rocket) && threat!=null && direct==null){
            Vec3 axis=threat.subtract(m.position()).multiply(1,0,1).normalize();
            double side=(m.member()%2==0?1:-1)*7;
            dest=stand(world,m.position().add(axis.scale(gun?0:5)).add(-axis.z*side,0,axis.x*side));
            rush=true;
        }
        if(direct==null && m.kind()==SoldierKind.RIFLE && m.hasGoal())FieldWorks.obstruction(l,m,dest==null?t.goal:dest,false);
    }
    private static boolean reacting(SquadTactics t){
        return t.mode==SquadTactics.Mode.AMBUSH_REACT || t.mode==SquadTactics.Mode.COVER_ENGAGE;
    }
    static boolean safe(SoldierMob m,Vec3 point){
        if(m.distanceToSqr(point)<SoldierRocket.MIN_RANGE*SoldierRocket.MIN_RANGE)return false;
        for(var mate:m.group().mates(m))if(mate.mob().isAlive() &&
            mate.mob().distanceToSqr(point)<=SoldierRocket.SHELL_CLEAR*SoldierRocket.SHELL_CLEAR)return false;
        return true;
    }
    private Vec3 sight(ServerLevel l,SoldierWorld w,Vec3 target,int member){
        if(SoldierBrainGoal.windowVisible(l,cover.add(0,1.62,0),target))return cover;
        Vec3 d=target.subtract(cover);
        double x=Math.abs(d.z)>Math.abs(d.x)?1:0;
        for(int i=0;i<2;i++){
            int sign=(i+member)%2==0?1:-1;
            Vec3 p=stand(w,cover.add(sign*x,0,sign*(1-x)));
            if(p!=null && SoldierBrainGoal.windowVisible(l,p.add(0,1.5,0),target))return p;
        }
        return null;
    }
    private static Vec3 alley(SoldierMob m,SoldierWorld w,House h){
        int[] r=h.rect;
        int side=(m.member()/2%2==0?1:-1);
        for(int i=0;i<2;i++,side=-side){
            int x=h.outX,z=h.outZ;
            if(h.facing%2==0)x=side<0?r[0]-2:r[2]+2;
            else z=side<0?r[1]-2:r[3]+2;
            Vec3 spot=stand(w,new Vec3(x+.5,h.doorY,z+.5));
            if(spot!=null)return spot;
        }
        return null;
    }
    private static Vec3 stand(SoldierWorld w,Vec3 pos){
        BlockPos p=BlockPos.containing(pos);
        for(int i=0;i<3;i++){
            int y=p.getY()+(i==0?0:i==1?1:-1);
            if(w.standable(p.getX(),y,p.getZ()))return new Vec3(p.getX()+.5,y,p.getZ()+.5);
        }
        return null;
    }
    int pose(SoldierMob m,int fallback){
        if(low)return SoldierPose.CROUCH;
        if(dest!=null && rush && m.distanceToSqr(dest)>.7)return SoldierPose.RUSH;
        return fallback;
    }
}
