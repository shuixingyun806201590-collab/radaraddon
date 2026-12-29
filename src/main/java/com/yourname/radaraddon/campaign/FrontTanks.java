package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.world.level.ChunkPos;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One engagement per physical section, including its independent destroyed-vehicle clocks. */
final class FrontTanks {
    final FrontArmor plan=new FrontArmor();
    private final FrontTank[] slots=new FrontTank[FrontArmor.CAP];
    FrontTank member(int slot){return slots[slot];}
    final FrontHull[] parked=new FrontHull[FrontArmor.CAP];
    private boolean retiring;
    // Dispatch owns a seat until the drop has landed or been destroyed. Physical and
    // virtual combat consume the same parked hull and never start a second flight.
    private final int[] offered={-1,-1,-1,-1};
    private final BlockPos[] flight=new BlockPos[FrontArmor.CAP];
    private long sectionKey;
    private int ceiling=FrontArmor.CAP;
    // A physical allocation is transient. Never truncate the persisted four-slot battle ledger.
    private int physicalMask;
    private boolean casOnly;
    int physical(){
        int n=0;
        for(var v:slots)if(v!=null)n++;
        return n;
    }
    boolean allocated(){return physicalMask!=0 && observer!=null;}
    private boolean assigned(int i){return (physicalMask&(1<<i))!=0;}
    boolean admitsCargo(String key){
        if(!allocated() || retiring || !observer.isAlive() || observer.isSpectator())return false;
        for(int i=0;i<slots.length;i++)if(assigned(i) && flight[i]!=null && slots[i]==null
                && CampaignLift.key(sectionKey,i).equals(key))return true;
        return false;
    }
    void allocate(ServerLevel l,FrontSector area,int quota,long now,boolean casOnly){
        this.casOnly=casOnly;
        sectionKey=area.key();
        physicalMask=0;
        if(quota<=0)return;
        pairHeavy(l,area,now,parties[0].troops.count(),parties[1].troops.count(),true);
        if(hasHeavy())ceiling=Math.max(ceiling,quota+1);
        // Preserve live identities, outstanding dispatches and landed stock before new orders.
        for(int priority=0;priority<=9;priority++)for(int i=0;i<slots.length;i++){
            if(i==extra || !plan.ready(i,now))continue;
            int order=slots[i]!=null?0:flight[i]!=null?1:parked[i]!=null?2:offered[i]>=0?3:4;
            if(priority!=order*2+(casOnly && sideOf(i)==0?1:0))continue;
            physicalMask|=1<<i;
            if(--quota==0)return;
        }
    }
    // One vehicle owns the primary slot and an empty, blocked slot for its entire lifetime.
    private int heavy=-1,extra=-1;
    private boolean eligible;
    private CampaignSavedData campaign;
    boolean hasHeavy(){return heavy>=0;}
    void heavyAllowed(ServerLevel level,boolean yes){
        eligible=yes;
        if(!yes && heavy>=0 && slots[heavy]==null && parked[heavy]==null){
            releasePad(level,heavy);
            if(parked[heavy]==null)offered[heavy]=-1;
            heavy=extra=-1;
        }
    }
    private String model(int slot){
        if(slot==heavy)return "n1000";
        if(parked[slot]!=null)return parked[slot].model;
        // An airlift always delivers its own manifest. Drills retain their fixed pair.
        if(flight[slot]!=null || parties==null || parties[0].area.edge().drill())return "n54";
        return FrontArmor.standard(sectionKey,slot);
    }
    private void pairHeavy(ServerLevel level,FrontSector area,long time,int us,int them,boolean watched){
        if(CityHeavy.GLOBAL && (eligible || hasHeavy())){
            campaign=CampaignSavedData.get(level);
            if(!hasHeavy() && !campaign.heavy.free(campaign,0,"n1000"))return;
        }
        if(!eligible || hasHeavy() || area.edge().drill() || retiring)return;
        int first=-1,second=-1,used=0;
        for(int j=0;j<slots.length;j++){
            if(sideOf(j)>=0){used++;continue;}
            if(plan.ready(j,time) && flight[j]==null && pads[j]==null){
                if(first<0)first=j;else if(second<0)second=j;
            }
        }
        if(second<0 || used+2>ceiling)return;
        heavy=first;extra=second;eligible=false;
        offered[first]=FrontArmor.grant(area.key(),first,time/200,us,them,watched);
    }
    void quota(int heat){ceiling=FrontArmor.cap(heat);}
    private int sideOf(int i){
        if(slots[i]!=null)return slots[i].home?0:1;
        return parked[i]!=null?(parked[i].home?0:1):offered[i];
    }
    private int grant(FrontSector sector,int i,int us,int them,boolean watched,long time){
        if(i==extra)return -1;
        if(sideOf(i)!=-1)return sideOf(i);
        int count=0;
        for(int j=0;j<slots.length;j++)if(sideOf(j)!=-1)count++;
        if(count+(extra>=0?1:0)>=ceiling)return -1;
        if(watched && !sector.edge().drill())for(int j=0;j<slots.length;j++){
            if(assigned(j) && sideOf(j)>=0)return offered[i]=1-sideOf(j);
        }
        if(watched && casOnly && !sector.edge().drill())return offered[i]=1;
        // During the initial march use equal representation in the exercise.
        return offered[i]=sector.edge().drill() && i<2?i:FrontArmor.grant(sector.key(),i,time/200,us,them,watched);
    }
    private void loss(int i,long now){
        parked[i]=null;offered[i]=-1;flight[i]=null;pads[i]=null;
        plan.destroyed(i,now);
        if(i==heavy){
            if(CityHeavy.GLOBAL && campaign!=null){
                campaign.heavy.lost(0,"n1000",campaign.clock);
                campaign.setDirty();
            }
            plan.destroyed(extra,now);heavy=extra=-1;
        }
    }
    private void releasePad(ServerLevel l,int i){
        AmmoChunkLeases.release(l,preparing[i]);
        pads[i]=null;flight[i]=null;waitingSince[i]=0;padAt[i]=0;attempts[i]=0;
    }
    // Claim the existing VS hull before consuming any virtual receipt. Finish registration
    // and parking through FrontTank.finished, exactly as for a restored field vehicle.
    private boolean takeLanding(ServerLevel l,FrontSector section,int i){
        var v=CampaignLift.takeFront(l,sectionKey,i);
        if(v==null)return false;
        slots[i]=v;offered[i]=v.home?0:1;
        if(section!=null){
            int k=pads[i]!=null?posts[i]:section.post(i,slots.length);
            approach(l,CampaignSavedData.get(l),CampaignCityData.get(l),section,i,k,v);
        }
        releasePad(l,i);
        return true;
    }
    private boolean delivered(ServerLevel l,FrontSector section,int i,BlockPos p,long time){
        if(parked[i]!=null || section.edge().drill())return true;
        if(i==heavy || "ifv8".equals(model(i))){
            // Ground-only reinforcements never impersonate a tracked airlift receipt.
            String type=model(i);
            parked[i]=new FrontHull(offered[i]==0,p,0);
            parked[i].model=type;
            return true;
        }
        if(flight[i]==null)flight[i]=p;
        sectionKey=section.key();
        if(takeLanding(l,section,i))return false;
        long lostAt=CampaignLift.failedAt(l,sectionKey,i);
        int state=CampaignLift.front(l,sectionKey,i,offered[i]==0,flight[i]);
        if(state<0){
            long delay=lostAt<0?0:Math.max(0,CampaignSavedData.get(l).clock-lostAt);
            releasePad(l,i);
            loss(i,Math.max(0,time-delay));
        }
        if(state<=0)return false;
        parked[i]=new FrontHull(offered[i]==0,flight[i],0);
        flight[i]=null;
        return true;
    }
    private boolean overlaps(int i,BlockPos p){
        for(int j=0;j<slots.length;j++)if(i!=j){
            var other=flight[j]!=null?flight[j]:pads[j];
            if(other!=null && Math.hypot((double)p.getX()-other.getX(),(double)p.getZ()-other.getZ())<24)return true;
        }
        return false;
    }
    void distant(ServerLevel l,FrontSector sector,int us,int them,int y,long time){
        if(retiring || observer!=null)return;
        sectionKey=sector.key();
        if(hasHeavy() && CityHeavy.GLOBAL)campaign=CampaignSavedData.get(l);
        var e=sector.edge();
        for(int i=0;i<slots.length;i++){
            if(slots[i]!=null || parked[i]!=null || !plan.ready(i,time))continue;
            int side=grant(sector,i,us,them,false,time);
            if(side<0)continue;
            if(flight[i]!=null){delivered(l,sector,i,flight[i],time);continue;}
            int sign=side==0?e.home():-e.home();
            int k=sector.post(i,slots.length);
            // A short sector may put two same-side posts just eight blocks apart.
            // Stagger the rear pads, retaining the first assigned point across reloads.
            for(int n=0;n<slots.length;n++){
                int depth=FrontApproach.REAR+((n+1)/2)*(n%2==1?28:-28);
                int a=FrontApproach.rearMajor(e,k,sign,depth),b=FrontApproach.rearMinor(sector,k,sign,depth);
                var p=new BlockPos(e.x(a,b),y,e.z(a,b));
                if(overlaps(i,p) || !l.getWorldBorder().isWithinBounds(p))continue;
                if(n>0 && !FrontSurvey.inDistrict(CampaignSavedData.get(l),CampaignCityData.get(l),e,sign,p.getX(),p.getZ()))continue;
                if(side==1 && !e.drill() && CampaignNuke.gray(CampaignSavedData.get(l),p.getX()+.5,p.getZ()+.5))continue;
                delivered(l,sector,i,p,time);
                break;
            }
        }
        for(int i=0;i<slots.length;i++){
            var v=remote(i);
            if(v==null)continue;
            int sign=v.home?e.home():-e.home();
            int k=sector.clamp(e.major(v.pos.getX(),v.pos.getZ()));
            int m=e.minor(v.pos.getX(),v.pos.getZ());
            int tow=v.service.remote(l.getGameTime());
            v.loss=v.service.loss()*FrontHull.MAX;
            if(tow>0){
                int major=e.major(v.pos.getX(),v.pos.getZ());
                int next=m+sign*tow;
                var rear=new BlockPos(e.x(major,next),v.pos.getY(),e.z(major,next));
                if(l.getWorldBorder().isWithinBounds(rear))v.pos=rear;
            }
            if(v.service.busy() || tow>0)continue;
            int gap=(m-sector.line(k,sign))*sign;
            if(gap<=12)continue;
            int next=m-sign*Math.min(5,gap-12);
            v.pos=new BlockPos(e.x(k,next),v.pos.getY(),e.z(k,next));
        }
    }
    void retire(){retiring=true;java.util.Arrays.fill(parked,null);observe(null,null);}
    FrontHull remote(int i){return slots[i]==null && (observer==null || !assigned(i))?parked[i]:null;}
    void damage(int i,double hit,long now){
        var v=remote(i);
        if(v==null || !(hit>0))return;
        v.loss+=hit;
        if(v.loss<FrontHull.MAX)v.service.hit(v.loss/FrontHull.MAX);
        if(v.loss>=FrontHull.MAX){
            loss(i,now);
        }
    }
    private final BlockPos[] pads=new BlockPos[FrontArmor.CAP];
    private final int[] attempts=new int[FrontArmor.CAP];
    private final UUID[] preparing=new UUID[FrontArmor.CAP];
    private final long[] waitingSince=new long[FrontArmor.CAP];
    private final int[] posts=new int[FrontArmor.CAP];
    private final long[] padAt=new long[FrontArmor.CAP];
    private String waiting="";
    FrontTanks(){
        java.util.Arrays.setAll(preparing,i->UUID.randomUUID());
    }
    String status(ServerLevel l){
        StringBuilder text=new StringBuilder();
        for(int i=0;i<slots.length;i++){
            var v=slots[i];
            if(i==extra)continue;
            if(v!=null && v.present(l)){
                if(i==heavy)text.append(text.length()>0?"，":"").append("N1000 在场 · 占2位");
                String state=v.service.status();
                if(!state.isEmpty())text.append(text.length()>0?"，":"").append(v.home?"我":"敌").append(v.model).append(' ').append(state);
                continue;
            }
            if(text.length()>0)text.append("，");
            if(i==heavy)text.append("N1000 占2位 ");
            text.append(sideOf(i)==0?"我":sideOf(i)==1?"敌":"候补");
            if(v!=null)text.append(v.build==null?"等车体加载":"装配中");
            else if(!plan.ready(i,l.getGameTime()))text.append("战损补车中");
            else if(pads[i]!=null)text.append("落点就绪");
            else if(parked[i]!=null)text.append("恢复原车，寻找安全地面");
            else if(!waiting.isEmpty())text.append(waiting);
            else if(waitingSince[i]!=0)text.append("等待后方250米区块");
            else text.append("查找安全地面 ").append(attempts[i]);
        }
        return text.length()==0?"":"（"+text+"）";
    }
    private long retry;
    private int turn,passTurn;
    private ServerPlayer observer;
    private String team;
    private FrontParty[] parties;

    CompoundTag save(long key){
        CompoundTag t=new CompoundTag();
        t.putLong("section",key);
        if(heavy>=0 && ((slots[heavy]!=null && slots[heavy].death<0) || parked[heavy]!=null)){
            t.putInt("heavy96",heavy);t.putInt("second96",extra);
        }
        long[] due=plan.timers();
        ListTag hulls=new ListTag();
        for(int i=0;i<slots.length;i++)if(slots[i]!=null){
            if(slots[i].death>=0){due[i]=slots[i].death+FrontArmor.RESPAWN;if(i==heavy)due[extra]=due[i];}
            else hulls.add(slots[i].save(i));
        }
        ListTag remote=new ListTag();
        for(int i=0;i<slots.length;i++)if(parked[i]!=null)remote.add(parked[i].save(i));
        t.put("parked80",remote);
        ListTag lifts=new ListTag();
        for(int i=0;i<slots.length;i++)if(flight[i]!=null){
            var dispatch=new CompoundTag();
            dispatch.putInt("slot",i);dispatch.putInt("team",offered[i]);dispatch.putLong("to",flight[i].asLong());
            lifts.add(dispatch);
        }
        t.put("lifts92",lifts);
        // Older march80 entries represented a virtual offset. Never apply it to a new hull.
        t.putLongArray("due",due);
        t.put("hulls",hulls);
        return t;
    }
    static FrontTanks load(CompoundTag t,long now){
        var row=new FrontTanks();
        row.plan.restore(now,t.getLongArray("due"));
        row.sectionKey=t.getLong("section");
        for(Tag raw:t.getList("lifts92",Tag.TAG_COMPOUND)){
            var dispatch=(CompoundTag)raw;
            int i=dispatch.getInt("slot"),team=dispatch.getInt("team");
            if(i<0 || i>=row.slots.length || team<0 || team>1 || !row.plan.ready(i,now))continue;
            row.offered[i]=team;row.flight[i]=BlockPos.of(dispatch.getLong("to"));
        }
        for(Tag raw:t.getList("hulls",Tag.TAG_COMPOUND)){
            var h=(CompoundTag)raw;
            int i=h.getInt("slot");
            if(i>=0 && i<row.slots.length)row.slots[i]=FrontTank.load(h);
        }
        for(Tag raw:t.getList("parked80",Tag.TAG_COMPOUND)){
            var saved=(CompoundTag)raw;
            int i=saved.getInt("slot");
            if(i<0 || i>=row.slots.length || !row.plan.ready(i,now))continue;
            var v=FrontHull.load(saved);
            if(v==null)continue;
            row.parked[i]=v;
        }
        if(t.contains("heavy96") && t.contains("second96")){
            int a=t.getInt("heavy96"),b=t.getInt("second96");
            if(a>=0 && a<row.slots.length && b>=0 && b<row.slots.length && a!=b && row.sideOf(b)<0
                    && (row.parked[a]!=null || row.slots[a]!=null && "n1000".equals(row.slots[a].model))){
                row.heavy=a;row.extra=b;
            }
        }
        return row;
    }
    void markDrill(){
        for(var v:slots)if(v!=null)v.drill=true;
    }
    String remoteStatus(){
        int home=0,away=0;
        for(var v:parked)if(v!=null){if(v.home)home++;else away++;}
        return home+away==0?"":" · 远距装甲 我 "+home+" 敌 "+away;
    }
    boolean occupied(){
        for(var tank:slots)if(tank!=null)return true;
        return false;
    }
    int count(ServerLevel l,boolean home){
        int count=0;
        for(var v:slots)if(v!=null && v.home==home && v.present(l))count++;
        return count;
    }
    void observe(ServerPlayer viewer,FrontParty[] pair){
        if(viewer!=null)retiring=false;
        observer=viewer;parties=pair;
        physicalMask=pair!=null && pair[0].area.edge().drill()?(1<<FrontArmor.CAP)-1:0;
        team=viewer==null?null:TaovFactionBridge.teamKey(viewer);
    }
    boolean maintain(ServerLevel l,long time){
        if(heavy>=0 && CityHeavy.GLOBAL)campaign=CampaignSavedData.get(l);
        boolean watching=observer!=null && observer.isAlive() && !observer.isSpectator() && observer.serverLevel()==l;
        boolean keep=watching;
        for(int i=0;i<slots.length;i++){
            boolean wanted=watching && assigned(i);
            if(flight[i]!=null){
                if(retiring){CampaignLift.cancelFront(l,sectionKey,i);releasePad(l,i);offered[i]=-1;}
                else {
                    // Drain every landed slot together. A road-index delay, another build or
                    // the observer leaving must not strand the second cargo of the flight.
                    if(slots[i]==null && parked[i]==null)takeLanding(l,wanted && parties!=null?parties[0].area:null,i);
                    keep=true;
                }
            }
            var v=slots[i];
            // Returning a hull to the pool must never take a seated player with it.
            boolean aboard=v!=null && !wanted && v.id>0 && v.fielded && CityRoadPatrols.aboard(l,v.id);
            if(v!=null && v.finished(l,wanted || aboard,aboard?v.owner:wanted?observer.getUUID():null,aboard?v.team:team,parked[i])){
                AmmoChunkLeases.release(l,v.token);
                if(v.lost)loss(i,v.death>=0?v.death:time);
                if(v.lost || retiring){
                    parked[i]=null;
                }else if(v.parked!=null){
                    parked[i]=v.parked;attempts[i]=0;
                }
                slots[i]=null;
                retry=time+20;
            }
            if(slots[i]!=null && slots[i].fielded && slots[i].present(l) && parked[i]!=null){
                parked[i]=null;
            }
            if(parked[i]!=null)keep=true;
            if(slots[i]!=null || !plan.ready(i,time))keep=true;
            if(!wanted || slots[i]!=null){
                if(waitingSince[i]!=0 || pads[i]!=null)AmmoChunkLeases.release(l,preparing[i]);
                waitingSince[i]=0;
                if(!wanted && flight[i]==null){
                    pads[i]=null;padAt[i]=0;
                    if(slots[i]==null && parked[i]==null && i!=heavy)offered[i]=-1;
                }
            }else if(pads[i]!=null){
                AmmoChunkLeases.request(l,preparing[i],new ChunkPos(pads[i]),LeasePurpose.OBSERVATION,3);
            }
        }
        if(!watching){
            observe(null,null);java.util.Arrays.fill(pads,null);
            waiting="";
        }
        return keep;
    }

    // One candidate per construction slice, only over the already simulated terrain.
    private boolean advance(ServerLevel l,FrontSector area,FrontTank v){
        // FrontTank.nextOrder and searchAt are world ticks, unlike the front's
        // paused reinforcement clock. Mixing clocks stranded old saves after a retry.
        long time=l.getGameTime();
        if(v==null || !v.present(l) || v.service.busy() || v.goal!=null || time<v.searchAt)return false;
        if(parties!=null && parties[v.home?0:1].rally.hold(v.id,v.crossed,time))return false;
        var ship=VsPhysics.loadedShipById(l,v.id);
        var bp=GroundTankSpawner.blueprint(l,v.model);
        if(ship==null || bp==null)return false;
        var p=VsPhysics.worldPos(ship);
        if(!CampaignIntel.inWorld(p))return false;
        var edge=area.edge();
        int side=v.home?edge.home():-edge.home();
        int base=edge.major((int)Math.floor(p.x),(int)Math.floor(p.z));
        if(parties!=null)base=parties[v.home?0:1].rally.lane(v.id,base,v.attempt);
        int half=width(bp)+1;
        int k=FrontPass.candidate(base,v.attempt++,area.from(),area.to(),half);
        v.searchAt=time+5;
        if(v.attempt>18){v.attempt=0;v.searchAt=time+120;}
        // A flank can be just outside a short edge. Anchor its depth inside the actual boundary.
        int anchor=Math.max(edge.lo(),Math.min(edge.hi()-1,k));
        int start=area.line(anchor,side)+side*18,end=edge.at(anchor);
        int minor=edge.minor((int)Math.floor(p.x),(int)Math.floor(p.z));
        if(v.crossed){
            // Probe towards the opposing lip, not back towards the rally point.
            start=minor;
            end=area.line(anchor,-side)+side*16;
            if((minor-end)*side>28)end=minor-side*28;
            if((minor-end)*side<8){
                v.searchAt=time+120;
                return true;
            }
        }
        var q=new BlockPos.MutableBlockPos();
        var route=com.yourname.radaraddon.ai.ground.GroundTerrainLevel.of(l);
        if(route==null)return false;
        boolean giant="n1000".equals(v.model);
        route.tracked(giant?20:10);
        FrontPass.Floor surface=(major,m)->{
            int x=edge.x(major,m),z=edge.z(major,m);
            if(!l.isPositionEntityTicking(q.set(x,0,z)) || !l.getWorldBorder().isWithinBounds(q))return FrontPass.UNKNOWN;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)return FrontPass.UNKNOWN;
            int kind=route.cellClass(x,z);
            if(kind==com.yourname.radaraddon.ai.ground.nav.GroundCell.TREE
                    || giant && com.yourname.radaraddon.ai.ground.nav.GroundCell.hard(kind))return FrontPass.UNKNOWN;
            if(kind==com.yourname.radaraddon.ai.ground.nav.GroundCell.OPEN ||
                    kind==com.yourname.radaraddon.ai.ground.nav.GroundCell.CRUSH)return (int)Math.round(route.height(x,z))-1;
            int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
            if(y<=l.getMinBuildHeight() || y+bp.size.getY()>=l.getMaxBuildHeight())return FrontPass.UNKNOWN;
            var floor=chunk.getBlockState(q.set(x,y,z));
            return floor.getFluidState().isEmpty() && floor.isFaceSturdy(chunk,q,net.minecraft.core.Direction.UP)
                    ?y:FrontPass.UNKNOWN;
        };
        if(giant ? FrontPass.clearGiant(k,start,end,half,surface) : FrontPass.clear(k,start,end,half,surface)){
            v.attempt=0;
            var dest=new BlockPos(edge.x(k,end),0,edge.z(k,end));
            v.goal=v.crossed?dest:new BlockPos(edge.x(k,start),0,edge.z(k,start));
            v.crossing=v.crossed?null:dest;
        }
        return true;
    }
    boolean work(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long time){
        return work(l,d,cd,time,true);
    }
    boolean work(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long time,boolean room){
        if(observer==null || time<retry || !observer.isAlive()
                || observer.serverLevel()!=l || observer.isSpectator())return false;
        if(team==null || team.isBlank()){waiting="等待阵营";return false;}
        waiting="";
        var section=parties[0].area;
        int ours=parties[0].troops.count(),theirs=parties[1].troops.count();
        for(var v:slots)if(v!=null && v.build!=null && !GroundTankSpawner.done(v.build))return false;
        // Rotate probes and reserve alternate grants for deployment and replacements.
        if((passTurn++&1)==0){
            int first=Math.floorMod(passTurn/2,slots.length);
            for(int j=0;j<slots.length;j++){
                int slot=(first+j)%slots.length;
                if(assigned(slot) && advance(l,section,slots[slot]))return true;
            }
        }
        if(!room)return false;
        for(int n=0;n<slots.length;n++){
            int i=Math.floorMod(turn++,slots.length);
            if(!assigned(i) || slots[i]!=null || !plan.ready(i,time))continue;
            int side=grant(section,i,ours,theirs,true,time);
            if(side<0)continue;
            if(flight[i]!=null && !delivered(l,section,i,flight[i],time))continue;
            if(!section.edge().drill() && !CampaignRoadQuery.planningReady(l)){
                waiting="等路网";return false;
            }
            var bp=GroundTankSpawner.blueprint(l,model(i));
            FriendlyArmor.frontIndex(l);
            if(bp==null || !bp.guardTank() && !"ifv8".equals(bp.name)){
                waiting="等蓝图或阵营索引";retry=time+100;return true;
            }
            int opponent=-1;
            for(int j=0;j<slots.length;j++)if(assigned(j) && sideOf(j)==1-side){
                opponent=j;if(slots[j]!=null)break;
            }
            BlockPos target=opponent<0?null:pads[opponent];
            var enemy=opponent<0?null:slots[opponent];
            if(enemy!=null){
                // An unloaded hull in the other sector is not a blocker. Its
                // last world box still participates in the collision check.
                var ship=VsPhysics.shipById(l,enemy.id);
                if(ship!=null){
                    Vec3 pos=VsPhysics.worldPos(ship);
                    if(CampaignIntel.inWorld(pos) && Double.isFinite(pos.y))target=BlockPos.containing(pos);
                }
            }
            if(pads[i]==null){
                var party=parties[side];
                var edge=section.edge();
                int sign=side==0?edge.home():-edge.home();
                int r=radius(bp);
                // A bad column must not cost an entire scheduling turn, but
                // never open several async windows or queue two hulls at once.
                long start=System.nanoTime();
                for(int probe=0;probe<FrontTankPad.BATCH;probe++){
                    if(probe>0 && System.nanoTime()-start>=300_000L)break;
                    int attempt=attempts[i];
                    int k=FrontTankPad.column(section,i,attempt);
                    int distance=FrontTankPad.depth(section,attempt);
                    int u=FrontApproach.rearMajor(edge,k,sign,distance);
                    int m=FrontApproach.rearMinor(section,k,sign,distance);
                    int x=edge.x(u,m),z=edge.z(u,m);
                    if(side==1 && !edge.drill() && CampaignNuke.gray(d,x+.5,z+.5)){
                        attempts[i]++;waitingSince[i]=0;continue;
                    }
                    // A CAS observer can be well beyond normal simulation distance.
                    if(party.preparePost(l,k)){
                        if(waitingSince[i]==0)waitingSince[i]=time+1;
                        if(time+1-waitingSince[i]>=100){attempts[i]++;waitingSince[i]=0;}
                        return true;
                    }
                    // No post, no rear pad ticket. Never shift the spawn to the trench.
                    if(!(party.trenchAt(l,k) || party.trenchAt(l,section.clamp(k-7))
                            || party.trenchAt(l,section.clamp(k+7)))
                            || !FrontSurvey.inDistrict(d,cd,edge,sign,x,z)
                            || !l.getWorldBorder().isWithinBounds(new BlockPos(x,0,z))){
                        attempts[i]++;waitingSince[i]=0;continue;
                    }
                    if(!ready(l,x,z,r)){
                        AmmoChunkLeases.request(l,preparing[i],new ChunkPos(x>>4,z>>4),LeasePurpose.OBSERVATION,3);
                        if(waitingSince[i]==0)waitingSince[i]=time+1;
                        if(time+1-waitingSince[i]>=100){attempts[i]++;waitingSince[i]=0;}
                        return true;
                    }
                    waitingSince[i]=0;
                    attempts[i]++;
                    var candidate=locate(l,d,cd,bp,party,side,i,attempt);
                    if(candidate!=null && FrontTankPad.paired(target,candidate)){
                        if(overlaps(i,candidate))continue;
                        AmmoChunkLeases.request(l,preparing[i],new ChunkPos(candidate),LeasePurpose.OBSERVATION,3);
                        pads[i]=candidate;padAt[i]=time;posts[i]=k;
                        break;
                    }
                }
                return true;
            }
            if(!FrontTankMarch.canDeploy(opponent<0 || enemy!=null || pads[opponent]!=null || !plan.ready(opponent,time),
                    padAt[i],time))continue;
            var p=pads[i];
            // A real lift that was already dispatched keeps its receipt. Never erase an in-flight hull.
            if(side==1 && !section.edge().drill() && flight[i]==null && CampaignNuke.gray(d,p.getX()+.5,p.getZ()+.5)){
                releasePad(l,i);
                continue;
            }
            if(!delivered(l,section,i,p,time))continue;
            if(!section.edge().drill() && (CampaignBudget.catchingUp()
                    || d.clock<d.spawnPace.coolUntil() || !d.encounters.admitArmor()))return false;
            pads[i]=null;
            int sign=side==0?section.edge().home():-section.edge().home();
            if(!FrontTankPad.paired(target,p) || !clear(l,d,cd,bp,section,sign,p))return true;
            var v=new FrontTank(parked[i]==null?UUID.randomUUID():parked[i].token,side==0,observer.getUUID(),team);
            v.model=model(i);
            v.drill=section.edge().drill();
            approach(l,d,cd,section,i,posts[i],v);
            double yaw=Math.toDegrees(Math.atan2(p.getX()-v.goal.getX(),v.goal.getZ()-p.getZ()));
            var at=new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);
            v.build=GroundTankSpawner.front(l,at,yaw,v.home?team:null,v.token,v.model);
            if(v.build!=null){
                v.assembly=p;
                AmmoChunkLeases.request(l,v.token,new ChunkPos(p),LeasePurpose.OBSERVATION,3);
                AmmoChunkLeases.release(l,preparing[i]);
                attempts[i]=0;
                slots[i]=v;
                v.build.streetCheck(()->assigned(i) && observer!=null && observer.isAlive() && !observer.isSpectator()
                        && (v.drill || d.enabled && !d.paused && CampaignRoadQuery.planningReady(l)) && clear(l,d,cd,bp,section,sign,p));
            }else waiting="等装配队列";
            retry=time+10;
            return true;
        }
        return false;
    }

    private static void approach(ServerLevel l,CampaignSavedData d,CampaignCityData cd,
                                 FrontSector section,int i,int k,FrontTank v){
        int sign=v.home?section.edge().home():-section.edge().home();
        int m=section.line(k,sign)+sign*18;
        // A straight march from the new rear pads runs into the second
        // and third trenches before the old crossing search even starts.
        // Let the track-aware planner choose the approach. A flank is only a fallback.
        v.goal=new BlockPos(section.edge().x(k,m),0,section.edge().z(k,m));
        v.flankEnd=null;
    }

    private static boolean ready(ServerLevel l,int x,int z,int r){
        for(int i=(x-r)>>4;i<=(x+r)>>4;i++)for(int j=(z-r)>>4;j<=(z+r)>>4;j++)
            if(!l.isPositionEntityTicking(new BlockPos(i<<4,0,j<<4)) || l.getChunkSource().getChunkNow(i,j)==null)return false;
        return true;
    }
    private static BlockPos locate(ServerLevel l,CampaignSavedData d,CampaignCityData cd,GroundBlueprint bp,
                                   FrontParty party,int which,int slot,int attempt){
        int r=radius(bp),w=width(bp);
        var p=FrontTankPad.locate(l,d,cd,party,which,slot,attempt,r,w,bp.size.getY()+3);
        return p!=null && !GroundTankSpawner.reserved(l,bp,p.getX()+.5,p.getZ()+.5)
                && free(l,p,r,bp.size.getY()+3)?p:null;
    }
    private static int radius(GroundBlueprint bp){
        if("n1000".equals(bp.name))return 19;
        return Math.max(Math.max(bp.tel.getX(),bp.size.getX()-1-bp.tel.getX()),
                       Math.max(bp.tel.getZ(),bp.size.getZ()-1-bp.tel.getZ()))+1;
    }
    private static int width(GroundBlueprint bp){
        if("n1000".equals(bp.name))return 11;
        return Math.min(Math.max(bp.tel.getX(),bp.size.getX()-1-bp.tel.getX()),
                       Math.max(bp.tel.getZ(),bp.size.getZ()-1-bp.tel.getZ()))+1;
    }
    private static boolean clear(ServerLevel l,CampaignSavedData d,CampaignCityData cd,GroundBlueprint bp,
                                 FrontSector area,int sign,BlockPos p){
        int r=radius(bp),h=bp.size.getY()+3;
        return free(l,p,r,h) && p.equals(FrontTankPad.check(l,d,cd,area,sign,p,r,width(bp),h));
    }
    private static boolean free(ServerLevel l,BlockPos p,int r,int h){
        for(var player:l.players()){
            if(!player.isAlive() || player.isSpectator())continue;
            var at=CampaignIntel.playerPos(player);
            if(at!=null && Math.hypot(at.x-p.getX()-.5,at.z-p.getZ()-.5)<32)return false;
        }
        AABB box=new AABB(p).inflate(r,0,r).expandTowards(0,h,0);
        if(!l.getEntitiesOfClass(LivingEntity.class,box.inflate(2),v->v.isAlive() && !v.isSpectator()).isEmpty())return false;
        AABB expanded=box.inflate(1);
        for(Object ship:VsPhysics.allShips(l)){
            AABB bounds=VsPhysics.worldBounds(ship);
            if(bounds!=null && bounds.intersects(expanded))return false;
        }
        return true;
    }
}
