package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** One owner per campaign save. Orders and stock run on the server thread, once a second. */
final class AirCommand {
    final NodeResponse losses=new NodeResponse();
    final Map<Integer,AirBase> bases=new TreeMap<>();
    private final Map<UUID,Long> grace=new HashMap<>();
    private final Map<Integer,CompoundTag> waves=new TreeMap<>();
    private final long[] cooldown=new long[16];
    private final Set<Integer> unavailable=new HashSet<>();
    private CompletableFuture<AirBase> recovering;
    private int recoveringSlot;
    private long nextWave;
    UUID opening;
    String why="等待机场";
    private long lastSearch;
    final Map<UUID,Long> observing=new HashMap<>();
    final Map<UUID,Long> alarm=new HashMap<>();

    CompoundTag save(){
        var t=new CompoundTag();
        var a=new ListTag(); for(var base:bases.values())a.add(base.save()); t.put("bases",a);
        var w=new ListTag(); for(var wave:waves.values())w.add(wave.copy());t.put("waves",w);
        var g=new ListTag();grace.forEach((id,end)->{var row=new CompoundTag();row.putUUID("p",id);row.putLong("end",end);g.add(row);});
        losses.save(t);
        t.put("grace",g);t.putLongArray("pac",cooldown.clone());t.putLong("next",nextWave);return t;
    }
    void load(CompoundTag t){
        losses.load(t);
        for(var v:t.getList("bases",10)){var b=AirBase.load((CompoundTag)v);if(b!=null)bases.put(b.slot,b);}
        for(var v:t.getList("waves",10)){var w=(CompoundTag)v;int s=w.getInt("town");if(s>=0&&s<64)waves.put(s,w.copy());}
        for(var v:t.getList("grace",10)){var row=(CompoundTag)v;if(row.hasUUID("p"))grace.put(row.getUUID("p"),row.getLong("end"));}
        var a=t.getLongArray("pac");System.arraycopy(a,0,cooldown,0,Math.min(a.length,cooldown.length));nextWave=t.getLong("next");
    }
    void died(CampaignSavedData d,UUID p){
        grace.put(p,d.clock+AirRules.COOLDOWN); d.setDirty();
    }
    boolean protectedPlayer(CampaignSavedData d,ServerPlayer p){
        return !p.isAlive()||CampaignIntel.exempt(d,p)||grace.getOrDefault(p.getUUID(),0L)>d.clock;
    }
    static boolean constructed(CampaignCityData cd,int slot){
        return cd.state[slot]==CampaignCityData.BUILT||CampaignCityBuild.background(cd,slot);
    }
    private void airports(ServerLevel l,CampaignSavedData d,CampaignCityData cd){
        if(recovering!=null&&recovering.isDone()){
            AirBase b=null;
            try{b=recovering.join();}catch(RuntimeException e){
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Airport metadata recovery failed for city {}",recoveringSlot,e);
            }
            recovering=null;
            if(b==null)unavailable.add(recoveringSlot);
            else if(b.seed==cd.seed[b.slot]&&constructed(cd,b.slot)){
                bases.putIfAbsent(b.slot,b);d.setDirty();
            }
        }
        for(int slot=0;slot<cd.state.length;slot++){
            AirBase b=bases.get(slot);
            int state=cd.state[slot];
            if(b!=null&&(cd.seed[slot]!=b.seed||state<CampaignCityData.BUILDING||state==CampaignCityData.UNDONE)){
                bases.remove(slot);b=null;d.setDirty();
            }
            if(!constructed(cd,slot)){unavailable.remove(slot);continue;}
            if(b!=null){if(b.refresh(l,d.clock))d.setDirty();continue;}
            // Old saves contain the original terrain snapshot. Never read or generate remote chunks.
            if(!CityParams.capitalRadius(cd.radius[slot])||unavailable.contains(slot)||recovering!=null||d.clock-lastSearch<200)continue;
            lastSearch=d.clock;
            var plan=CampaignCityBuild.replan(cd,slot);
            if(plan==null){unavailable.add(slot);continue;}
            int id=slot;long seed=cd.seed[slot];
            recoveringSlot=id;recovering=plan.thenApply(p->AirBase.from(id,seed,p.airport));
        }
    }
    void record(CampaignSavedData d,AirBase b){
        if(b!=null){bases.put(b.slot,b);unavailable.remove(b.slot);d.setDirty();}
    }
    private AirBase origin(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int zone){
        for(AirBase b:bases.values()){
            if(cd.seed[b.slot]!=b.seed)continue;
            if(d.zoneCount()>1&&CampaignCityData.zoneOf(b.slot)!=zone)continue;
            if(!constructed(cd,b.slot)){why="机场施工尚未覆盖全部区块";continue;}
            if(CampaignCitySiege.taken(l,b.slot)||b.state==AirRules.TAKEN){why="机场已失守";continue;}
            if(b.ready(d.clock))return b;
            why=b.state>=AirRules.CLOSED?"跑道停用":"机场整备";
        }
        return null;
    }
    static boolean inside(CampaignSavedData d,int zone,Vec3 p){
        if(zone<0||zone>=d.regions.size())return false;
        var r=d.regions.get(zone);
        return AirRules.contains(r.x,r.z,p.x,p.z);
    }
    static Vec3 coarse(Vec3 p){
        return new Vec3(Math.floor(p.x/512)*512+256,Math.max(170,p.y),Math.floor(p.z/512)*512+256);
    }
    static CampaignNode local(CampaignSavedData d,Vec3 pos){
        CampaignNode best=null;double distance=Double.MAX_VALUE;
        for(CampaignNode n:d.nodes.values()){
            if(!CampaignPacCycle.manages(n)||!inside(d,n.zone,pos))continue;
            double r=CampaignFront.flat(pos,n.pos);
            if(r<distance){best=n;distance=r;}
        }
        return best;
    }
    static boolean busy(CampaignSavedData d,UUID target,Vec3 point,CampaignUnit self){
        for(CampaignUnit u:d.units.values())if(u.alive()&&u.air!=null&&u.air.fighter()&&!u.task.equals("RETURN")){
            if(self!=null&&self.air.flight==u.air.flight)continue;
            if(target.equals(u.air.assigned)||target.equals(u.hostile)||point!=null&&CampaignFront.flat(u.air.area,point)<950)return true;
        }
        return false;
    }
    private static int pairs(CampaignSavedData d,int zone){
        long first=0;
        for(CampaignUnit u:d.units.values())if(u.alive()&&u.air!=null&&u.air.fighter()&&u.air.zone==zone&&!u.task.equals("RETURN")&&!u.task.equals("EGRESS")){
            if(first!=0&&first!=u.air.flight)return 2;
            first=u.air.flight;
        }
        return first==0?0:1;
    }
    // Reports steer an idle flight only. They never create a hostile track or debit an airport.
    void report(ServerLevel l,CampaignSavedData d,CampaignNode source,ServerPlayer p,Vec3 pos){
        if(!CampaignPacCycle.manages(source)||protectedPlayer(d,p)||CampaignIntel.playerShip(p)==0||
                !CampaignIntel.airborne(l,p)||!inside(d,source.zone,pos))return;
        CampaignUnit best=null;double distance=Double.MAX_VALUE;
        for(var u:d.units.values()){
            if(!u.alive()||u.air==null||u.air.role!=AirMission.INTERCEPT||u.air.zone!=source.zone||u.task.equals("RETURN"))continue;
            if(p.getUUID().equals(u.hostile))return;
            if(u.hostile!=null||d.clock<u.air.nextRedirect)continue;
            double r=u.pos.distanceToSqr(pos);
            if(r<distance){best=u;distance=r;}
        }
        if(best==null||busy(d,p.getUUID(),null,best))return;
        for(var u:d.units.values())if(u.alive()&&u.air!=null&&u.air.flight==best.air.flight&&u.hostile==null&&!u.task.equals("RETURN")){
            u.air.searchUntil=0;u.air.area=coarse(pos);u.air.assigned=p.getUUID();u.air.nextRedirect=d.clock+200;u.task="INVESTIGATE";
        }
        d.setDirty();
    }
    boolean scramble(ServerLevel l,CampaignSavedData d,CampaignCityData cd,CampaignNode n,ServerPlayer p,int wave){
        var pos=CampaignIntel.playerPos(p);
        if(!AirRules.dispatch(true,pairs(d,n.zone),d.clock,wave==1?cooldown[n.id]:0,busy(d,p.getUUID(),pos,null))){
            why="已有任务、编队上限或节点冷却";return false;
        }
        var b=origin(l,d,cd,n.zone);
        if(b==null)return false;
        boolean ace=wave==2&&b.stock[1]>0;
        if(b.stock[0]<NodeSortie.fighters(wave)-(ace?1:0)||wave==3&&b.stock[2]<1){
            why="等待整队补库";return false;
        }
        long flight=d.allocate();
        var area=coarse(pos);
        int index=0;
        if(wave==3)launch(d,n,b,flight,index++,AirMission.SUPPORT,-1,area,p.getUUID(),CampaignSiege.TRANSPORT,2);
        if(wave==2)launch(d,n,b,flight,index++,AirMission.HIGH,-1,area,p.getUUID(),ace?CampaignAce.BLUEPRINT:"default:noxes-FOX3",ace?1:0);
        launch(d,n,b,flight,index++,AirMission.INTERCEPT,-1,area,p.getUUID(),"default:noxes-FOX3",0);
        launch(d,n,b,flight,index,AirMission.INTERCEPT,-1,area,p.getUUID(),"default:noxes-FOX2",0);
        cooldown[n.id]=d.clock+AirRules.COOLDOWN;
        why="节点响应 第"+wave+"波";d.setDirty();return true;
    }
    boolean pair(int roll,CampaignSavedData d,CampaignNode n,AirBase b,int town,Vec3 goal,UUID player){
        boolean ace=AirRules.ace(b.stock[1],roll);
        if(b.stock[0]<(ace?1:2))return false;
        long id=d.allocate();int role=town<0?AirMission.INTERCEPT:AirMission.ESCORT;
        launch(d,n,b,id,0,role,town,goal,player,"default:noxes-FOX3",0);
        launch(d,n,b,id,1,role,town,goal,player,ace?CampaignAce.BLUEPRINT:"default:noxes-FOX2",ace?1:0);
        return true;
    }
    void launch(CampaignSavedData d,CampaignNode node,AirBase b,long flight,int index,int role,int town,Vec3 goal,UUID assignment,String blueprint,int stock){
        AirMission m=new AirMission();
        m.role=role;m.base=b.slot;m.zone=node.zone;m.flight=flight;m.index=index;m.town=town;m.assigned=assignment;
        m.runway=b.axis();m.area=goal;
        m.departure=Math.max(b.nextLaunch,d.clock);
        b.nextLaunch=m.departure+(b.state==AirRules.DAMAGED?130:65);
        b.spend(stock,d.clock);
        var u=CampaignRuntime.newUnit(d,node,m.fighter()?CampaignKind.FIGHTER:role==AirMission.SUPPORT?CampaignKind.HELI:CampaignKind.BOMBER,b.start());
        u.air=m;u.home=b.start();u.blueprint=blueprint;u.reinforcement=true;
        u.task=role==AirMission.BOMBS?"RAID":"INVESTIGATE";
        u.rotation=CampaignShell.heading(m.runway);
        u.lastKnown=goal;u.lastSeen=d.clock;
        if(role==AirMission.SUPPORT){u.ammo=0;u.loadoutKnown=true;}
        if(role==AirMission.BOMBS){u.ammo=CampaignRaids.BOMBS;u.loadoutKnown=true;}
        if(stock==1){u.ace=true;u.skill=1;}
        d.setDirty();
    }
    void take(ServerLevel l,CampaignSavedData d,int town,int sector,SiegeZone z){
        var w=waves.computeIfAbsent(town,k->new CompoundTag());
        if(w.getInt("count")>=AirRules.MAX_WAVES||w.getBoolean("s"+sector))return;
        w.putInt("town",town); w.putBoolean("s"+sector,true);
        w.putInt("sector",sector);w.putBoolean("pending",true);
        w.putBoolean("air",CampaignCitySiege.airborne(l,town));
        w.putLong("expires",d.clock+5*AirRules.MINUTE);
        CampaignUnit.vector(w,"p",new Vec3(z.x+.5,z.level,z.z+.5));
        d.setDirty();
    }
    void finish(ServerLevel l,CampaignSavedData d,int town){
        waves.remove(town);
        suspend(l,d,town);
    }
    void suspend(ServerLevel l,CampaignSavedData d,int town){
        var wave=waves.get(town);
        if(wave!=null)wave.putBoolean("pending",false);
        for(var u:d.units.values())if(u.air!=null&&u.air.town==town&&u.alive()&&!u.task.equals("EGRESS")&&!u.task.equals("RETURN"))
            AirRoute.recall(l,d,u);
        d.setDirty();
    }
    // Fronts have no siege slot. They share the capital stock, launch queue and
    // cooldown with siege sorties, and pending city waves keep priority.
    void frontWave(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int zone,Vec3 goal){
        if(d.clock<nextWave || !d.enabled || d.paused || CampaignPacTest.active(d)
                || zone<0 || zone>=d.zoneCount() || !CampaignBudget.room())return;
        for(var w:waves.values())if(w.getBoolean("pending") && d.clock<=w.getLong("expires"))return;
        for(var u:d.units.values())if(u.alive() && u.air!=null && !u.air.fighter() && !u.task.equals("RETURN"))return;
        var b=origin(l,d,cd,zone);
        if(b==null || b.stock[2]<3)return;
        for(var n:d.nodes.values())if(n.zone==zone && !n.temporary && !n.disabled && !n.depot()){
            long id=d.allocate();
            for(int j=0;j<3;j++)launch(d,n,b,id,j,AirMission.BOMBS,-1,goal,null,CampaignRuntime.BOMBER_RAID,2);
            nextWave=d.clock+AirRules.COOLDOWN;
            why="前线支援编队出动";d.setDirty();return;
        }
    }
    private void dispatchWave(ServerLevel l,CampaignSavedData d,CampaignCityData cd){
        if(d.clock<nextWave)return;
        for(var u:d.units.values())if(u.alive()&&u.air!=null&&!u.air.fighter()&&!u.task.equals("RETURN"))return;
        for(var w:waves.values()){
            int town=w.getInt("town");
            if(!w.getBoolean("pending")||!CampaignCitySiege.besieged(town))continue;
            if(d.clock>w.getLong("expires")||CampaignCitySiege.holder(town,w.getInt("sector"))!=com.yourname.radaraddon.campaign.siege.SiegeCapture.OURS){
                w.putBoolean("pending",false);d.setDirty();continue;
            }
            int zone=d.zoneCount()==1?0:CampaignCityData.zoneOf(town);
            var b=origin(l,d,cd,zone);if(b==null)continue;
            if(b.stock[2]<3){why="轰炸机库存不足";continue;}
            CampaignNode node=null;
            for(var n:d.nodes.values())if(n.zone==zone){node=n;break;}
            if(node==null)continue;
            Vec3 goal=CampaignUnit.vector(w,"p");
            long id=d.allocate();
            boolean special=w.getBoolean("air")&&w.getInt("count")==0&&b.stock[2]>=4;
            for(int i=0;i<3;i++)launch(d,node,b,id,i,AirMission.BOMBS,town,goal,null,CampaignRuntime.BOMBER_RAID,2);
            if(special)launch(d,node,b,d.allocate(),0,AirMission.ARM,town,goal,null,CampaignSiege.BLUEPRINT[6],2);
            if(CityParams.capitalRadius(cd.radius[town])&&pairs(d,zone)<AirRules.MAX_PAIRS)
                pair(l.random.nextInt(100),d,node,b,town,goal,null);
            w.putInt("count",w.getInt("count")+1);w.putBoolean("pending",false);
            nextWave=d.clock+AirRules.COOLDOWN;
            why="城市空袭出动";d.setDirty();break;
        }
    }
    void tick(ServerLevel l,CampaignSavedData d){
        if(grace.values().removeIf(t->t<=d.clock))d.setDirty();
        boolean testing=CampaignPacTest.active(d);
        if(testing&&!d.pacTestAir){
            why="单节点仅测地面，输入 /campaign test air 联动";
            observing.values().removeIf(end->end<d.clock);
            if(!alarm.isEmpty())AirDisplay.alert(l,d);
            return;
        }
        var cd=CampaignCityData.get(l);
        airports(l,d,cd);
        why=bases.isEmpty()?(recovering!=null?"正在恢复机场位置":"未找到首都机场"):"等红区内飞行载具";
        // Reconcile missing VS handles through the existing grace/ownership rules BEFORE counting flights.
        for(var u:d.units.values())if(u.alive()&&u.air!=null){
            CampaignBodies.reconcileFlight(l,d,u);
            if(u.alive())AirRoute.second(l,d,u);
        }
        if(!testing)dispatchWave(l,d,cd);
        losses.dispatch(l,d,cd);
        AirDisplay.alert(l,d);
    }
    String cooldowns(long now){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<cooldown.length;i++)if(cooldown[i]>now)b.append(" PAC#").append(i).append(" ").append((cooldown[i]-now+19)/20).append("s");
        return b.toString();
    }
}
