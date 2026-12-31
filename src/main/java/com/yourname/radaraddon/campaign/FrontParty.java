package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** One side of one section. A completed survey may have skipped unsafe terrain,
 * so a seal alone never authorizes a spawn. Inspect actual floor, headroom and ownership. */
final class FrontParty {
    final FrontSector area;
    final FrontPlatoon troops;
    final FrontRally rally;
    private int objective, firstPost, waveStep;
    private boolean grouped, enteredTrench, advancingWave;
    private final int side;
    private final FrontEdge e;
    private final Map<Long,Long> done;
    private final FrontEscort escort=new FrontEscort();
    private final int aheadX,aheadZ;
    private int turns,chargeLeft,chargeIndex,planned,chargeWork;
    private final boolean[] assaulting=new boolean[FrontSector.SLOTS];
    private final long[] retryAt=new long[FrontSector.SLOTS];
    private final int[] retries=new int[FrontSector.SLOTS];
    private final BlockPos[] checks=new BlockPos[48];
    private int sweep,guard,patrol;
    private long stationAt,required;
    private boolean complete;
    private FrontParty opposing;
    private long chargeUntil,nextWatch,chargeAt,frontTick;
    private final int[] search=new int[FrontSector.SLOTS];
    int limit;

    FrontParty(FrontSector area,int side,FrontPlatoon troops,Map<Long,Long> done){
        this.area=area;this.side=side;this.troops=troops;this.done=done;e=area.edge();
        rally=new FrontRally(area);
        troops.trench(area,side);
        int u=FrontApproach.rearMajor(e,area.from(),side)-area.from();
        int v=FrontApproach.rearMinor(area,area.from(),side)-area.line(area.from(),side);
        aheadX=-e.x(u,v)/15;aheadZ=-e.z(u,v)/15;
    }
    private boolean built(int k,int lane){
        long mask=done.getOrDefault(e.key(Math.floorDiv(k,32),side,lane),0L);
        if(lane!=0)return (mask&FrontStrip.seal(lane,FrontPlan.firstStage(lane)))!=0;
        int part=Math.floorMod(k,32)/8;
        return (mask&(17L<<part))!=0;
    }
    private BlockPos floor(ServerLevel l,int k,int m,boolean boards){
        int x=e.x(k,m),z=e.z(k,m);
        var c=CampaignVillages.chunk(l,x,z);
        if(c==null)return null;
        int y=CampaignVillages.surface(l,x,z);
        if(y<=l.getMinBuildHeight() || y+1>=l.getMaxBuildHeight())return null;
        BlockPos p=new BlockPos(x,y,z);
        var b=c.getBlockState(p.below());
        if(!b.getFluidState().isEmpty() || b.getCollisionShape(c,p.below()).isEmpty()
                || !FrontSurvey.open(c.getBlockState(p)) || !FrontSurvey.open(c.getBlockState(p.above())))return null;
        if(boards && !b.is(Blocks.SPRUCE_PLANKS) && !b.is(Blocks.DARK_OAK_PLANKS))return null;
        return p;
    }
    private boolean safe(ServerLevel l,CampaignSavedData d,CampaignCityData cd,BlockPos p){
        return safe(l,d,cd,p,side);
    }
    private boolean safe(ServerLevel l,CampaignSavedData d,CampaignCityData cd,BlockPos p,int district){
        if(p==null || !l.getWorldBorder().isWithinBounds(p)
                || !FrontSurvey.inDistrict(d,cd,e,district,p.getX(),p.getZ())
                || (e.drill()?CampaignTerrain.drillProtected(l,p.getX(),p.getZ()):CampaignTerrain.protectedArea(l,p.getX(),p.getZ())))return false;
        for(var player:l.players())if(!player.isSpectator() && player.distanceToSqr(p.getX()+.5,p.getY(),p.getZ()+.5)<36)return false;
        AABB box=new AABB(p.getX()+.15,p.getY(),p.getZ()+.15,p.getX()+.85,p.getY()+1.95,p.getZ()+.85);
        return l.noCollision(box) && l.getEntitiesOfClass(LivingEntity.class,box.inflate(.35)).isEmpty();
    }
    private BlockPos line(ServerLevel l,int k,int lane){
        return built(k,lane)?floor(l,k,FrontPlan.center(e,k,side,lane),true):null;
    }
    boolean trenchAt(ServerLevel l,int k){return line(l,k,0)!=null;}
    boolean preparePost(ServerLevel l,int k){
        // A distant observer may have the grade and slot but not the board's chunk.
        // Only request an already-journalled fighting post, under the normal escort window limit.
        if(!built(k,0))return false;
        int m=area.line(k,side),x=e.x(k,m),z=e.z(k,m);
        if(CampaignVillages.chunk(l,x,z)!=null)return false;
        escort.request(l,x,z,l.getGameTime());
        return true;
    }
    private boolean follow(ServerLevel l,List<BlockPos> path,int from,int to){
        int steps=Math.max(1,(Math.abs(to-from)+6)/7);
        for(int j=1;j<=steps;j++){
            int k=from+(to-from)*j/steps;
            if(!built(k,0))return false;
            BlockPos pos=floor(l,k,area.line(k,side),false);
            if(pos==null)return false;
            path.add(pos);
        }
        return true;
    }
    // First arrivals, physical replacements and re-materialised survivors all
    // enter through the same rear line. Preserve the slot's HP, not a spawn
    // permission at the last casualty, the firing step or no man's land.
    private BlockPos arrive(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int k,BlockPos home,List<BlockPos> path){
        int u=FrontApproach.rearMajor(e,k,side),m=FrontApproach.rearMinor(area,k,side);
        int x=e.x(u,m),z=e.z(u,m);
        BlockPos rear=new BlockPos(x,0,z);
        if(!l.getWorldBorder().isWithinBounds(rear) || !FrontSurvey.inDistrict(d,cd,e,side,x,z))return null;
        if(!l.isPositionEntityTicking(rear)){
            escort.request(l,x,z,l.getGameTime());
            return null;
        }
        BlockPos start=floor(l,u,m,false);
        if(!safe(l,d,cd,start) || !FrontSurvey.soil(CampaignVillages.state(l,start.below())))return null;
        // Keep only XZ waypoints. FrontMarch looks up the current surface
        // immediately before walking a leg, inside its rolling window.
        int goal=e.minor(home.getX(),home.getZ());
        for(int i=1;i<30;i++){
            int a=u+(k-u)*i/30,b=m+(goal-m)*i/30;
            int px=e.x(a,b),pz=e.z(a,b);
            if(!FrontSurvey.inDistrict(d,cd,e,side,px,pz))return null;
            path.add(new BlockPos(px,home.getY(),pz));
        }
        path.add(home);
        return start;
    }
    void close(ServerLevel l){
        troops.close();
        escort.close(l);
    }
    private void escort(ServerLevel l,long now){
        for(int i=0;i<limit;i++){
            var s=troops.at(i);
            if(s==null || !s.isAlive())continue;
            int x=s.getBlockX(),z=s.getBlockZ(),k=e.major(x,z),m=e.minor(x,z);
            // A post at the firing step already uses the normal local simulation.
            if((m-area.line(area.clamp(k),side))*side<=10)continue;
            escort.request(l,x,z,now);
            escort.request(l,x+aheadX,z+aheadZ,now);
        }
    }

    void update(ServerLevel l,long time,int target){
        frontTick=time;
        limit=area.strength(target);
        if(nextWatch==0)nextWatch=time+100;
        troops.update(l.getGameTime(),time,limit);
        escort(l,l.getGameTime());
    }
    void attack(ServerLevel l,FrontParty other,long time){
        // Simulation distance or incomplete construction can make the planned
        // complement unattainable. Base the wave on actual occupied posts.
        opposing=other;
        sweep(l,other,time);
        if(chargeLeft>0 || troops.roster.secured)return;
        int us=troops.count(),them=other.troops.count();
        boolean contact=troops.contact(l.getGameTime()) || other.troops.contact(l.getGameTime())
                || (us>=10 && them>=10);
        int proposed=troops.roster.sortie(us,them,contact,time,side,area.key());
        chargeLeft=rally.release(proposed,us,them,contact,time);
        if(chargeLeft>0){
            // Plan one route at a time under CampaignBudget but leave together.
            chargeUntil=time+Math.min(240,Math.max(100,chargeLeft*16));
            chargeAt=time+Math.min(100,chargeLeft*7);
            chargeIndex=turns;planned=chargeLeft;chargeWork=0;
            grouped=rally.grouped();
            objective=rally.center();firstPost=rally.post(limit);waveStep=0;
        }
    }
    private void charge(ServerLevel l,long time){
        if(time>chargeUntil){
            // An unloaded corridor must not monopolise the reinforcement scheduler.
            if(planned==chargeLeft)troops.roster.chargeAfter=time+200;
            chargeLeft=0;return;
        }
        // Try the nearest posts on both sides of the joint objective first.
        int j=waveStep++;
        int slot=Math.floorMod(grouped?firstPost+(j%2==0?j/2:-(j+1)/2):chargeIndex++,limit);
        var s=troops.at(slot);
        if(s==null || !s.isAlive() || s.kind()!=SoldierKind.RIFLE)return;
        int here=e.major(s.getBlockX(),s.getBlockZ());
        if(here!=area.clamp(here) || Math.abs(e.minor(s.getBlockX(),s.getBlockZ())-area.line(here,side))>5)return;
        int k=area.exit(here,side),m=area.line(k,side),w=area.width(k,side);
        List<BlockPos> path=new ArrayList<>();
        if(!follow(l,path,here,k))return;
        // Pass the raised step, then fan out towards the opposing parapet.
        // Never submit a truncated route to the old 18–46 block turnaround.
        for(int r=w;r<=w+1;r++){
            var p=floor(l,k,m-side*r,false);
            if(p==null)return;
            path.add(p);
        }
        int lane=rally.destination(k,slot,grouped?objective:k);
        int target=area.line(lane,-side);
        int travel=(m-target)*side-7;
        if(travel<12)return;
        int last=w+1;
        for(int r=5;r<travel;r+=7){
            int reach=grouped?travel:14;
            int u=k+(lane-k)*Math.min(r,reach)/reach;
            var p=floor(l,u,m-side*r,false);
            if(p==null){
                if(r-last>9)return;
                continue;
            }
            if(!l.isPositionEntityTicking(p))return;
            path.add(p);last=r;
        }
        BlockPos finish=null;
        for(int offset=0;offset<5 && finish==null;offset++)finish=floor(l,lane,target+side*(7+offset),false);
        if(finish==null || !l.isPositionEntityTicking(finish))return;
        if((m-e.minor(finish.getX(),finish.getZ()))*side>last)path.add(finish);
        // The next assignment starts at the parapet, even if this short leg is interrupted.
        if(troops.rush(slot,path,l.getGameTime()+Math.max(0,chargeAt-time))){
            assaulting[slot]=true;retries[slot]=0;retryAt[slot]=time+60;
            troops.roster.chargeAfter=time+FrontRoster.CHARGE_REST;
            chargeLeft--;
        }
    }
    private boolean inside(SoldierMob s,int sign,int width){
        int k=e.major(s.getBlockX(),s.getBlockZ());
        return area.clamp(k)==k && Math.abs(e.minor(s.getBlockX(),s.getBlockZ())-area.line(k,sign))<=width;
    }
    // Sample a real walkable plank in every eight-block part. A sealed band may
    // contain rejected terrain or a collapsed ditch. Missing chunks are unknown.
    private void sample(ServerLevel l,FrontParty other){
        required=0;complete=true;
        Arrays.fill(checks,null);
        for(int k=area.from(),i=0;k<area.to() && i<checks.length;k+=8,i++){
            long mask=done.getOrDefault(e.key(Math.floorDiv(k,32),-side,0),0L);
            if((mask&(FrontStrip.seal(1)|FrontStrip.seal(2)|FrontStrip.seal(3)|FrontStrip.seal(4)))==0)complete=false;
            if(!other.built(k,0))continue;
            for(int j=0;j<8;j++){
                int u=k+(j+4)%8,m=area.line(u,-side);
                int x=e.x(u,m),z=e.z(u,m);
                if(CampaignVillages.chunk(l,x,z)==null){complete=false;break;}
                BlockPos p=other.line(l,u,0);
                if(p==null)continue;
                checks[i]=p;required|=1L<<i;break;
            }
        }
        stationAt=l.getGameTime()+80;
    }
    private void sweep(ServerLevel l,FrontParty other,long time){
        boolean advancing=false,occupied=false,opposed=false;
        var roster=troops.roster;
        for(int i=0;i<limit;i++){
            var s=troops.at(i);
            if(s==null || !s.isAlive())continue;
            boolean entered=inside(s,-side,area.width(area.clamp(e.major(s.getBlockX(),s.getBlockZ())),-side));
            if(entered)assaulting[i]=true;
            if(!assaulting[i])continue;
            advancing=true;
            if(!entered || !s.onGround() || s.isInWater())continue;
            int k=e.major(s.getBlockX(),s.getBlockZ());
            var floor=other.line(l,k,0);
            if(floor==null || Math.abs(floor.getY()-s.getY())>1.1)continue;
            occupied=true;
            for(int j=0;j<checks.length;j++)if(checks[j]!=null && checks[j].distSqr(s.blockPosition())<36)
                roster.searched|=1L<<j;
        }
        advancingWave=advancing;enteredTrench=occupied;
        if(!advancing && !roster.secured)return;
        if(l.getGameTime()>=stationAt)sample(l,other);
        for(int i=0;i<other.limit;i++){
            var foe=other.troops.at(i);
            if(foe==null || !foe.isAlive() || !inside(foe,-side,5))continue;
            opposed=true;
            int k=e.major(foe.getBlockX(),foe.getBlockZ());
            for(int j=Math.max(0,(k-area.from())/8-1);j<=Math.min(checks.length-1,(k-area.from())/8+1);j++)
                roster.searched&=~(1L<<j);
        }
        if(roster.secured && opposed && !occupied){
            if(++roster.stable>=8){
                roster.stable=0;roster.secured=false;roster.searched=0;claim(l,other.side);
            }
        }else if(roster.secured)roster.stable=0;
        else if(roster.consolidate(complete?required:0,occupied,opposed)){
            claim(l,side);
            rally.secured();
            chargeLeft=0;
            roster.chargeAfter=time+FrontRoster.CHARGE_REST;
            for(int i=0;i<limit;i++)retryAt[i]=0;
        }
    }
    String formationStatus(){
        return rally.status(troops.roster.secured,enteredTrench,advancingWave || chargeLeft>0,troops.count())
                +rally.waitStatus(frontTick)
                +(chargeLeft>0 && chargeAt>frontTick?" · 集结"+((chargeAt-frontTick+19)/20)+"秒":"")
                +(troops.roster.depleted()?troops.roster.due>frontTick
                    ?" · 下批补员"+((troops.roster.due-frontTick+19)/20)+"秒":" · 补员中":"");
    }
    private void claim(ServerLevel l,int claimant){
        if(e.drill())return;
        for(int k=area.from()+8;k<area.to();k+=24){
            int m=area.line(k,-side);
            CampaignTerritory.claim(l,e.x(k,m),e.z(k,m),claimant==e.home());
        }
    }
    private boolean direct(ServerLevel l,long time){
        if(opposing==null || limit<=0)return false;
        // Keep the sweep moving through a full garrison. Reserve a periodic turn
        // for defenders, with separate cursors so idle posts cannot starve a search.
        for(int pass=0;pass<2;pass++)for(int n=0;n<limit;n++){
            boolean priority=(guard%8!=0)==(pass==0);
            int i=Math.floorMod(priority?sweep++:patrol++,limit);
            if(priority!=(assaulting[i] && !troops.roster.secured))continue;
            var s=troops.at(i);
            if(s==null || !s.isAlive() || retryAt[i]>time || troops.marching(s) || s.grenadeThrowActive())continue;
            retryAt[i]=time+20;
            if(!assaulting[i] || troops.roster.secured){
                // Rotate guarded firing bays. A soldier with a live contact stays with
                // the normal cover, leaning, friend-line and ammunition checks.
                int sign=assaulting[i]?-side:side;
                if(!inside(s,sign,6) || s.recentlyHurt() || troops.holdingStep(l,s))continue;
                int here=e.major(s.getBlockX(),s.getBlockZ());
                int u=area.clamp(here+((i+retries[i]++)%9)-4);
                int m=area.line(u,sign);
                boolean cover=i%5==0 || i%5==4 || troops.contact(l.getGameTime());
                BlockPos post=floor(l,u,m-(cover?side*area.width(u,sign):0),false);
                if(post==null || !l.isPositionEntityTicking(post) || Math.abs(s.getY()-post.getY())>1.1)continue;
                if(troops.movePost(s,post))retryAt[i]=time+80;
                return false;
            }
            int here=area.clamp(e.major(s.getBlockX(),s.getBlockZ()));
            int offset=(e.minor(s.getBlockX(),s.getBlockZ())-area.line(here,-side))*side;
            if(offset>26 || offset< -10){
                if(++retries[i]>=5){assaulting[i]=false;retries[i]=0;}
                continue;
            }
            if(inside(s,-side,area.width(here,-side))){
                int pick=-1;double best=Double.MAX_VALUE;
                int dir=i%2==0?1:-1;
                for(int j=0;j<checks.length;j++){
                    var p=checks[j];
                    if(p==null || (troops.roster.searched&(1L<<j))!=0)continue;
                    int delta=e.major(p.getX(),p.getZ())-here;
                    double score=Math.abs(delta)+(dir*delta<0?15:0);
                    if(score<best){best=score;pick=j;}
                }
                if(pick<0)continue;
                int target=e.major(checks[pick].getX(),checks[pick].getZ());
                int u=here+Math.max(-6,Math.min(6,target-here));
                var next=opposing.line(l,u,0);
                if(next==null)next=checks[pick];
                if(next.distSqr(s.blockPosition())<=144 && Math.abs(s.getY()-next.getY())<=1.2 &&
                        troops.step(s,List.of(next),l.getGameTime()))return true;
                if(troops.movePost(s,checks[pick]))return true;
            }else{
                // Reject flooded, blocked and excessively deep entries. An entrance
                // which fails is not tried repeatedly while others are available.
                int nudge=retries[i]++%21;
                int k=area.clamp(here+(nudge%2==0?nudge/2:-(nudge+1)/2));
                var base=opposing.line(l,k,0);
                if(base==null || !l.isPositionEntityTicking(base))continue;
                int m=area.line(k,-side),w=area.width(k,-side);
                var lip=floor(l,k,m+side*(w+1),false);
                var shelf=floor(l,k,m+side*w,false);
                if(lip==null || shelf==null || lip.getY()-shelf.getY()>3 || lip.getY()-shelf.getY()<0 ||
                        Math.abs(shelf.getY()-base.getY())>1 || !l.isPositionEntityTicking(lip))continue;
                if(troops.step(s,List.of(lip,shelf,base),l.getGameTime()))return true;
            }
        }
        return false;
    }
    void work(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long time){
        if((++guard&1)==0 && direct(l,time))return;
        if(chargeLeft>0 && (troops.count()>=limit || (++chargeWork&3)!=0)){charge(l,time);return;}
        // One lookout at a time may approach the firing step even during a lull.
        // The ordinary sight and weapon checks still decide whether he can engage.
        if(time>=nextWatch && troops.count()>=Math.min(10,limit) && !troops.contact(l.getGameTime())){
            nextWatch=time+100;
            int first=Math.floorMod((int)(time/100),limit);
            for(int i=0;i<limit;i++){
                var s=troops.at((first+i)%limit);
                if(s==null || troops.holdingStep(l,s) || (s.kind()!=SoldierKind.SNIPER && s.kind()!=SoldierKind.LMG))continue;
                int here=e.major(s.getBlockX(),s.getBlockZ());
                if(area.clamp(here)!=here || Math.abs(e.minor(s.getBlockX(),s.getBlockZ())-area.line(here,side))>5)continue;
                int k=area.exit(here,side),m=area.line(k,side);
                List<BlockPos> path=new ArrayList<>();
                if(!follow(l,path,here,k))continue;
                for(int r=area.width(k,side);r<=area.width(k,side)+1;r++){
                    var p=floor(l,k,m-side*r,false);
                    if(p!=null)path.add(p);
                }
                if(path.size()>=3)troops.watch(s,path,l.getGameTime());
                break;
            }
            return;
        }
        if(troops.count()>=limit)return;
        boolean avoidGray=side!=e.home() && !e.drill() && !d.grayZones.isEmpty();
        boolean ready=troops.roster.ready(time,limit);
        for(int n=0;n<limit;n++){
            int i=Math.floorMod(turns++,limit);
            boolean replacement=troops.roster.replacement(i);
            if(troops.at(i)!=null || replacement && !ready)continue;
            float yaw=(float)Math.toDegrees(Math.atan2(-aheadX,aheadZ));
            int center=area.post(i,limit);
            for(int j=0;j<4;j++){
                // Sweep the entire section on subsequent turns, including real
                // districts with discontinuous boards and partly loaded flanks.
                int span=area.to()-area.from();
                int step=search[i]++%span;
                int shift=step%2==0?step/2:-(step+1)/2;
                int k=area.from()+Math.floorMod(center-area.from()+shift,span);
                // A player standing at the rear may have no firing step simulated.
                if(built(k,0)){
                    int m=area.line(k,side),x=e.x(k,m),z=e.z(k,m);
                    if(avoidGray && CampaignNuke.gray(d,x+.5,z+.5))continue;
                    if(!l.isPositionEntityTicking(new BlockPos(x,0,z))){
                        escort.request(l,x,z,l.getGameTime());
                        continue;
                    }
                }
                var home=line(l,k,0);
                if(!safe(l,d,cd,home) || !l.isPositionEntityTicking(home))continue;
                List<BlockPos> path=new ArrayList<>();
                var start=arrive(l,d,cd,k,home,path);
                if(start==null || !l.isPositionEntityTicking(start))continue;
                if(avoidGray && (CampaignNuke.gray(d,start.getX()+.5,start.getZ()+.5)
                        || CampaignNuke.gray(d,home.getX()+.5,home.getZ()+.5)))continue;
                if(troops.spawn(l,i,start,home,yaw,path)){
                    assaulting[i]=false;retries[i]=0;retryAt[i]=0;
                    troops.roster.joined(i,time);
                    search[i]=0;
                }
                else continue;
                break;
            }
            return;
        }
    }
}
