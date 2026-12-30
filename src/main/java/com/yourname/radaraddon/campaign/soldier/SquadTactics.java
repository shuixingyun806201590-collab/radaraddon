package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.campaign.SquadThreatMemory.*;
import com.yourname.radaraddon.campaign.city.CityPlan.House;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

final class SquadTactics {
    private static final Map<SoldierSquad,SquadTactics> LIVE=new WeakHashMap<>();
    static SquadTactics of(SoldierSquad squad){return LIVE.computeIfAbsent(squad,k->new SquadTactics());}
    enum Mode { SAFE_TRANSIT, AMBUSH_REACT, COVER_ENGAGE, ADVANCE }
    Mode mode=Mode.ADVANCE;
    final BuildingBreachCoordinator breach=new BuildingBreachCoordinator();
    final FieldWorks works=new FieldWorks();
    Contact mark;
    Vec3 danger,road,goal,front;
    long damage=-1000,contact=-1000,alert=-1000,next,flank,rocket;
    private long buildingCheck,quiet,openFire,leave,finish,probe;
    private int strength;
    private House post,avoid;
    private HouseRooms interior;
    private List<BlockPos> walls=List.of();
    private final List<RoomStep> windows=new ArrayList<>();
    private RoomStep stair;
    private boolean guard;
    private int town=-1;

    static int slot(SoldierSquad team,SoldierMob m){
        return team.town>=0?team.town:m instanceof FriendlySoldier f?f.homeTown:-1;
    }
    static Threat role(Entity attacker){
        if(attacker instanceof Player)return Threat.PLAYER_HOSTILE;
        if(attacker instanceof SoldierMob m){
            if(m.kind()==SoldierKind.SNIPER)return Threat.SNIPER;
            if(SoldierKind.antiArmor(m.kind()))return Threat.AT_LAUNCHER;
        }
        return Threat.INFANTRY_SQUAD;
    }
    static void hurt(SoldierMob m,ServerLevel l,Entity attacker,Vec3 origin){
        var team=m.group().squad(m);
        if(team==null || !CampaignCitySiege.besieged(slot(team,m)))return;
        SquadTactics t=of(team);
        long now=l.getGameTime();
        t.damage=now;t.alarm(now,origin);
        if(attacker==m || attacker instanceof SoldierMob a && a.side()==m.side()
            || attacker instanceof Player && m.side()==SoldierSide.FRIENDLY)return;
        Vec3 source=attacker instanceof net.minecraft.world.entity.LivingEntity?attacker.getEyePosition():origin;
        if(source!=null && source.distanceToSqr(m.position())>2)
            SquadThreatMemory.of(l,m.side()==SoldierSide.FRIENDLY).report(l,attacker==null?"fire:"+BlockPos.containing(source).asLong()
                :attacker.getUUID().toString(),role(attacker),m.getEyePosition(),source,true);
    }
    void alarm(long now,Vec3 aim){
        if(now-alert>55){alert=now;next=now;}
        if(aim!=null)danger=aim;
        mode=Mode.AMBUSH_REACT;works.stop();openFire=now+200;
    }
    void see(ServerLevel l,SoldierMob m,Vec3 aim,UUID player,UUID npc,long ship,long now){
        boolean friendly=m.side()==SoldierSide.FRIENDLY;
        if(m.distanceToSqr(aim)<48*48){
            contact=now;
            if(!guard || post==null || m.distanceToSqr(aim)<32*32)alarm(now,aim);
        }
        Threat type=player!=null || ship>0 && !friendly && FriendlyArmor.campaignToken(l,ship)==null
            ?Threat.PLAYER_HOSTILE:ship>0?Threat.ARMOR:role(npc==null?null:l.getEntity(npc));
        SquadThreatMemory.of(l,friendly).report(l,ship>0?"ship:"+ship:String.valueOf(player!=null?player:npc),
            type,m.getEyePosition(),aim,false);
    }
    boolean clearing(SoldierMob m){
        return breach.target!=null && BuildingBreachCoordinator.eligible(m) && !guard && finish==0;
    }
    boolean silent(long now){
        return guard && post!=null && now>openFire && now-damage>200 && finish==0;
    }
    boolean retreat(){return finish!=0;}
    void update(ServerLevel l,SoldierMob m,SoldierSquad team,long now){
        if(now<next)return;
        next=now+10;
        town=slot(team,m);
        boolean friend=m.side()==SoldierSide.FRIENDLY;
        var city=CampaignCitySiege.battle(town);
        Vec3 pos=m.position();
        goal=m.hasGoal()?new Vec3(m.goalX(),pos.y,m.goalZ()):pos;
        mark=SquadThreatMemory.of(l,friend).best(pos,now,125,false);
        front=mark!=null?mark.position():city==null?goal:new Vec3(friend?city.enemyHqX:city.friendlyHqX,
            pos.y,friend?city.enemyHqZ:city.friendlyHqZ);
        if(mark!=null)danger=mark.position();
        else if(danger==null || now-alert>200)danger=front;
        boolean high=mark!=null && (mark.urgent() || mark.priority()<=1 || pos.distanceToSqr(front)<48*48);
        long stress=team.mind.stress.lastEvent();
        if(stress>=0 && now-stress<20 && stress>alert)alarm(now,danger);
        if(high && mode==Mode.SAFE_TRANSIT && (!guard || post==null || mark.urgent()))alarm(now,danger);
        mode=now-alert<40?Mode.AMBUSH_REACT:now-alert<100?Mode.COVER_ENGAGE:
            !high && now-damage>=200 && now-contact>=200?Mode.SAFE_TRANSIT:Mode.ADVANCE;
        road=mode==Mode.SAFE_TRANSIT && pos.distanceToSqr(goal)>22*22?TacticalBuildingScorer.run(l,town,pos,goal):null;
        List<SoldierMob> members=new ArrayList<>();
        members.add(m);
        for(var mate:m.group().mates(m))if(mate.mob() instanceof SoldierMob a && a!=m && a.isAlive() && !a.bleedingOut()
                && a.side()==m.side() && a.squad()==m.squad() && !a.isPassenger())members.add(a);
        members.sort(Comparator.comparingInt(SoldierMob::member));
        int sector=team.objective>=0?team.objective:m instanceof FriendlySoldier f?f.homeSector:-1;
        boolean defending=sector>=0 && CampaignCitySiege.holder(town,sector)==(friend?SiegeCapture.OURS:SiegeCapture.FOE);
        boolean ambush=mark!=null && mark.house()!=null && pos.distanceToSqr(front)>18*18;
        if(finish>0 && now>=finish){
            avoid=post;post=null;interior=null;guard=false;finish=0;probe=now+180;
            team.forcePick=true;team.lastPick=Long.MIN_VALUE/2;
        }
        if(post==null){
            guard=defending && pos.distanceToSqr(goal)<40*40;
            if((guard || ambush) && now>=probe && SoldierPathBudget.ray(now,9)){
                probe=now+180;
                post=TacticalBuildingScorer.choose(l,town,guard?goal:pos,front,ambush?mark.house():avoid);
                if(post!=null){
                    interior=TacticalBuildingScorer.rooms(l,town,post);
                    strength=members.size();buildingCheck=now+200;quiet=now;
                    walls=TacticalBuildingScorer.walls(l,post);
                    windows.clear();stair=null;
                }
            }
        }
        if(!guard && finish==0)breach.update(l,town,members,mark,now);
        if(post!=null && interior!=null && !interior.ready()){
            interior.advance(48);
            if(interior.ready()){
                if(interior.entrance()==null || interior.floorCells().isEmpty()){post=null;interior=null;}
                else assign(l);
            }
        }
        if(post!=null && finish==0){
            if(mark!=null && now-mark.lastObservedTick()<20 && mark.position().distanceToSqr(post.doorX,post.doorY,post.doorZ)<8100)quiet=now;
            if(now>=buildingCheck){
                buildingCheck=now+200;
                int intact=0;
                for(var b:walls)if(!l.hasChunkAt(b) || l.getBlockState(b).isSolidRender(l,b))intact++;
                Vec3 door=new Vec3(post.doorX+.5,post.doorY,post.doorZ+.5);
                boolean lost=members.size()<strength*.4 && mark!=null && mark.position().distanceToSqr(stair==null?door:BuildingBreachCoordinator.at(stair))<36;
                if(intact<walls.size()*.4 || lost || now-quiet>=1000 && (goal.distanceToSqr(door)>48*48 || !defending)){
                    boolean smoke=SquadSmoke.command(l,members,mark==null?door:front).startsWith("§a");
                    leave=now+(smoke?SoldierGrenadePose.RELEASE+SoldierSmokeThrow.FUSE:0);finish=leave+180;
                }
            }
        }
        if(mode!=Mode.SAFE_TRANSIT || !guard || post!=null || high){works.stop();return;}
        for(var worker:members)if(worker.kind()==SoldierKind.RIFLE && worker.distanceToSqr(goal)<12*12){
            works.build(l,worker,town,front,now);break;
        }
    }
    private void assign(ServerLevel l){
        int tested=0;
        for(int[] v:interior.posts()){
            RoomStep r=interior.get(v);
            if(r==null || r.window()<0)continue;
            int[] spot=r.spot();
            Vec3 out=BuildingBreachCoordinator.at(r).add(2*spot[3],1.45,2*spot[4]);
            if(tested++<5 && SoldierPathBudget.ray(l.getGameTime(),1) && SoldierBrainGoal.windowVisible(l,out,front))
                windows.add(0,r);
            else windows.add(r);
            if(windows.size()>=10)break;
        }
        stair=interior.entrance();
        for(RoomStep r:interior.floorCells())if(r.y()>post.doorY+1){
            for(RoomStep p=r;p!=null;p=p.previous())if(p.stair() && p.y()<=post.doorY+1){stair=p;return;}
        }
    }
    Vec3 station(SoldierMob m,long now){
        if(post==null || interior==null || !interior.ready())return null;
        if(finish!=0){
            if(now<leave)return m.position();
            if(BuildingBreachCoordinator.here(interior,m)!=null && m.distanceToSqr(post.doorX+.5,post.doorY,post.doorZ+.5)>2)
                return BuildingBreachCoordinator.step(interior,m,interior.entrance());
            Vec3 door=new Vec3(post.outX+.5,post.doorY,post.outZ+.5);
            return door.add(door.subtract(front).multiply(1,0,1).normalize().scale(10));
        }
        if(!guard && BuildingBreachCoordinator.eligible(m) || SoldierKind.launcher(m.kind()))return null;
        RoomStep at=!windows.isEmpty() && (!BuildingBreachCoordinator.eligible(m) || m.kind()!=SoldierKind.RIFLE)
            ?windows.get(Math.floorMod(m.member(),Math.min(4,windows.size()))):m.member()%2==0?stair:interior.entrance();
        if(at.window()>=0 && m.distanceToSqr(BuildingBreachCoordinator.at(at))<1.5)
            SoldierWindows.open((ServerLevel)m.level(),m,at.spot());
        return BuildingBreachCoordinator.step(interior,m,at);
    }
}
