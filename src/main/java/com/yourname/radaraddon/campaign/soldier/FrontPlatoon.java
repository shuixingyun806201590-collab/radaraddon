package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.front.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Transient trench squad register. Never counted in city sectors, owner squads or player command limits. */
public final class FrontPlatoon implements SoldierGroup {
    private static final Set<SoldierMob> FIELD=Collections.newSetFromMap(new WeakHashMap<>());
    private final List<SoldierMob> live=new ArrayList<>();
    private final SoldierMob[] posts=new SoldierMob[FrontSector.SLOTS];
    private final SoldierSquad[] squads=new SoldierSquad[FrontSector.SLOTS/5];
    private final UUID group=UUID.randomUUID();
    private final boolean friendly;
    private final FrontPressure pressure;
    public final FrontRoster roster;
    private long seen=-1000,activeUntil,clock;
    private final int base;
    private FrontSector trench;
    private int side;
    private long nextSignal;
    private ServerLevel fieldLevel;
    public void trench(FrontSector trench,int side){this.trench=trench;this.side=side;}
    boolean posted(SoldierMob m){
        if(trench==null || m.front!=this || m.frontMarch!=null || !m.onFront() || !FIELD.contains(m))return false;
        var edge=trench.edge();
        int k=edge.major(m.getBlockX(),m.getBlockZ());
        if(trench.clamp(k)!=k)return false;
        int minor=edge.minor(m.getBlockX(),m.getBlockZ());
        for(int sign:new int[]{side,-side})
            if(Math.abs(minor-trench.line(k,sign))<=trench.width(k,sign))return true;
        return false;
    }
    public boolean holdingStep(ServerLevel l,SoldierMob m){
        return posted(m) && FieldWorks.onStep(l,m);
    }
    void signalCharge(ServerLevel l,SoldierMob m,long now){
        if(trench==null || now<nextSignal || !valid(now))return;
        nextSignal=now+300;
        var edge=trench.edge();
        Vec3 back=new Vec3(edge.az()-edge.bz(),0,edge.bx()-edge.ax()).normalize();
        Vec3 front=m.position().add(0,1.45,0);
        SiegeAtmosphere.trenchCharge(l,front,front.add(back.scale(18*(edge.alongX()?side:-side))).add(0,1,0));
    }
    private com.yourname.radaraddon.campaign.CityDefense patrol;
    public void patrol(com.yourname.radaraddon.campaign.CityDefense pair){patrol=pair;}
    private int offset(int q){return patrol!=null && q==1?patrol.first.template().size():q*5;}
    private boolean bionic;
    /** The final smoke operator belongs to the second squad, not a third five-man section. */
    public void bionicPatrol() { bionic=true; }
    private int section(int slot) { return patrol!=null?(slot<offset(1)?0:1):bionic && slot==10 ? 1 : slot/5; }
    void spentSmoke(SoldierMob member){roster.smokeSpent |= 1 << (member.squad()-base);}

    public FrontPlatoon(boolean friendly,long key,FrontPressure pressure,FrontRoster roster){
        this.friendly=friendly;this.pressure=pressure;this.roster=roster;
        base=100000+(int)Math.floorMod(FrontEdge.mix(key),100000000L)*16;
    }
    static int opponents(ServerLevel l,SoldierBody me,List<SoldierMob> into){
        int n=0;
        for(SoldierMob o:FIELD)if(o.level()==l && o.isAlive() && SoldierSide.hostile(me.side(),o.side())){
            if(into!=null)into.add(o);
            n++;
        }
        return n;
    }
    public SoldierMob at(int i){return posts[i];}
    public int count(){return live.size();}
    static Collection<SoldierMob> field(){return FIELD;}
    public static SoldierMob nearestOpponent(ServerLevel l,Vec3 point,boolean allied,double maxSq){
        SoldierMob best=null;
        for(var o:FIELD)if(o.level()==l && o.isAlive() && (o instanceof FriendlySoldier)!=allied){
            double d=o.distanceToSqr(point);
            if(d<maxSq && d>64){best=o;maxSq=d;}
        }
        return best;
    }
    public boolean contact(long now){return now-seen<=300;}
    boolean valid(long now){return now<=activeUntil;}
    public void remember(){
        for(int i=0;i<posts.length;i++){
            var s=posts[i];
            if(s!=null && s.isAlive()){roster.watch.health(i,s.getHealth());roster.watch.position(i,s.getBlockX(),s.getBlockY(),s.getBlockZ());}
        }
    }
    public void update(long now,long time,int limit){
        remember();
        activeUntil=now+40;clock=time;
        for(int i=0;i<posts.length;i++){
            var s=posts[i];
            if(s==null)continue;
            if(s.isAlive() && i<limit){
                if(s.recentlyHurt())seen=now;
                continue;
            }
            if(!s.isRemoved() && s.isAlive())s.discard();
            FIELD.remove(s);live.remove(s);posts[i]=null;
            squads[section(i)].size--;
        }
    }
    public void close(){
        remember();
        if(fieldLevel!=null && trench!=null)FieldWorks.finishTrench(fieldLevel,base,squads.length);
        fieldLevel=null;
        for(var s:live){FIELD.remove(s);if(s.isAlive())s.discard();}
        live.clear();Arrays.fill(posts,null);activeUntil=-1;
    }
    void hit(SoldierMob victim,Vec3 source,long now){
        // Notify the nearby members of this section once per impact, without scanning the world.
        for(var mate:live)if(mate.frontMarch!=null && mate.squad()==victim.squad()
                && mate.isAlive() && mate.distanceToSqr(victim)<=24*24){
            mate.frontMarch.hit(now,source);
            squad(mate).sawEnemy(now);
        }
    }
    void down(SoldierMob s,DamageSource source){
        if(!FIELD.remove(s))return;
        seen=s.level().getGameTime();
        int i=offset(s.squad()-base)+s.member();
        roster.lost(i,clock);
        if(friendly || source==null || !valid(seen))return;
        var attacker=source.getEntity();
        if(attacker==null && source.getDirectEntity() instanceof Projectile p)attacker=p.getOwner();
        if(attacker instanceof ServerPlayer player && !player.isSpectator()
                && !com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(player)){
            pressure.kill(clock);
        }
    }
    public boolean spawn(ServerLevel l,int i,BlockPos start,BlockPos home,float yaw,List<BlockPos> path){
        if(posts[i]!=null || SoldierContent.SOLDIER==null || SoldierContent.FRIENDLY==null)return false;
        SoldierMob s=friendly?SoldierContent.FRIENDLY.create(l):SoldierContent.SOLDIER.create(l);
        if(s==null)return false;
        int q=section(i),member=i-offset(q),id=base+q;
        if(squads[q]==null)squads[q]=new SoldierSquad(id,-1,-1,home.getX()+.5,home.getZ()+.5);
        s.front=this;
        if(s instanceof FriendlySoldier ally){
            ally.owner=ally.postGroup=group;ally.squadData=squads[q];ally.squad=id;ally.member=member;
            ally.goalX=home.getX()+.5;ally.goalZ=home.getZ()+.5;ally.hasGoal=true;ally.holdYaw=yaw;
        }else if(s instanceof SiegeSoldier foe){
            foe.squad=id;foe.member=member;foe.goalX=home.getX()+.5;foe.goalZ=home.getZ()+.5;foe.hasGoal=true;
        }
        if (patrol!=null || bionic) {
            var corps=patrol==null?com.yourname.radaraddon.campaign.CityCorps.BIONIC:q==0?patrol.first:patrol.second;
            var template=patrol!=null?corps.template():q==0 ? SquadTemplate.SPIDER_HERDER : SquadTemplate.ASH_FOG_WALKER;
            s.setKind(template.roster(0)[member]);
            s.equip(template,member);
            s.dress(member,false,false);
            if (s instanceof SiegeSoldier foe) {
                foe.corps=corps;
                foe.rosterOrder=template.order;
            }
        } else if (trench!=null) {
            TrenchRole role=TrenchRole.at(q,member);
            s.setKind(role.kind());
            if (role.equipped()) s.equip(role.template(),member);
            s.dress(member,false,false);
            s.setCustomName(net.minecraft.network.chat.Component.literal(role.label(member)));
            if (s instanceof SiegeSoldier foe) foe.rosterOrder=role.template().order;
        } else s.setKind(i%5==0?SoldierKind.LMG:i%15==4?SoldierKind.SNIPER:SoldierKind.RIFLE);
        s.moveTo(start.getX()+.5,start.getY(),start.getZ()+.5,yaw,0);
        if(!path.isEmpty())s.frontMarch=new FrontMarch(path,false,l.getGameTime());
        s.smokeSpent = (roster.smokeSpent & (1 << q)) != 0;
        s.setHealth(roster.watch.health(i));
        if(!l.addFreshEntity(s))return false;
        fieldLevel=l;FIELD.add(s);live.add(s);posts[i]=s;squads[q].size++;
        return true;
    }
    public void watch(SoldierMob s,List<BlockPos> path,long now){
        if(s.front==this && s.isAlive() && s.frontMarch==null && !s.grenadeThrowActive())
            s.frontMarch=new FrontMarch(path,true,now);
    }
    public boolean marching(SoldierMob s){return s.frontMarch!=null;}
    public boolean movePost(SoldierMob s,BlockPos p){
        if(s.front!=this || s.frontMarch!=null || !s.isAlive() || s.grenadeThrowActive())return false;
        double x=p.getX()+.5,z=p.getZ()+.5;
        if(s instanceof FriendlySoldier a){a.goalX=x;a.goalZ=z;a.hasGoal=true;}
        else if(s instanceof SiegeSoldier b){b.goalX=x;b.goalZ=z;b.hasGoal=true;}
        return true;
    }
    public boolean step(SoldierMob s,List<BlockPos> path,long now){
        if(path.isEmpty() || !movePost(s,path.get(path.size()-1)))return false;
        s.frontMarch=new FrontMarch(path,true,now);
        return true;
    }
    public boolean rush(int i,List<BlockPos> path,long now){
        var s=posts[i];
        if(s==null || !s.isAlive() || s.frontMarch!=null || s.grenadeThrowActive()
                || s.kind()!=SoldierKind.RIFLE || path.size()<3)return false;
        // The normal brain keeps the new post after finishing the route.
        // Never hand it the old home coordinate after an assault.
        var destination=path.get(path.size()-1);
        double x=destination.getX()+.5,z=destination.getZ()+.5;
        if(s instanceof FriendlySoldier ally){ally.goalX=x;ally.goalZ=z;}
        else if(s instanceof SiegeSoldier foe){foe.goalX=x;foe.goalZ=z;}
        s.frontMarch=new FrontMarch(path,true,now);
        s.frontMarch.charge=true;
        return true;
    }
    public SoldierSquad squad(SoldierBody b){return squads[b.squad()-base];}
    public Collection<? extends SoldierBody> mates(SoldierBody b){return live;}
    public double[] aside(SoldierBody b){return null;}
    public Vec3 searchSpot(SoldierBody b,long now){return null;}
    public void visited(SoldierBody b){}
    public SoldierSearch searchOf(SoldierBody b){return null;}
    public boolean relocate(ServerLevel l,SoldierBody b){return false;}
    public void sighted(SoldierBody b,Vec3 aim,UUID person,long ship,ServerLevel l,long now){
        seen=now;squad(b).sawEnemy(now);
    }
    public boolean friendInLine(SoldierBody b,Vec3 eye,Vec3 aim){
        Vec3 ray=aim.subtract(eye);
        double len=ray.length();
        if(len<1)return false;
        Vec3 unit=ray.scale(1/len);
        for(var mate:live)if(mate!=b && mate.isAlive()){
            Vec3 delta=mate.position().add(0,1,0).subtract(eye);
            double along=delta.dot(unit);
            if(along>.5 && along<len && delta.lengthSqr()-along*along<1)return true;
        }
        return false;
    }
    public double referenceDistance(SoldierBody b,ServerLevel l){
        return SoldierPlayers.distanceXZ(l,b.mob().position());
    }
}
