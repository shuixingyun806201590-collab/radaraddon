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
    private final Map<Integer,Long> cooldown=new TreeMap<>();
    private final Map<Long,UUID> sorties=new TreeMap<>();
    private final Map<UUID,Airspace> sectors=new HashMap<>();
    private long sectorTick=-1, nextDefense;
    final AirActivityCycle cycle=new AirActivityCycle();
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
        var pac=new ListTag();
        cooldown.forEach((id,end)->{var row=new CompoundTag();row.putInt("node",id);row.putLong("end",end);pac.add(row);});
        var orders=new ListTag();
        sorties.forEach((flight,id)->{var row=new CompoundTag();row.putLong("flight",flight);row.putUUID("p",id);orders.add(row);});
        t.put("grace",g);t.put("nodeCooldowns",pac);t.put("sortieOwners",orders);
        t.put("cycle",cycle.save());t.putLong("nextDefense",nextDefense);t.putLong("next",nextWave);return t;
    }
    void load(CompoundTag t){
        bases.clear();waves.clear();grace.clear();cooldown.clear();sorties.clear();sectors.clear();
        losses.load(t);
        cycle.load(t.getCompound("cycle"));nextDefense=t.getLong("nextDefense");
        for(var v:t.getList("bases",10)){var b=AirBase.load((CompoundTag)v);if(b!=null)bases.put(b.slot,b);}
        for(var v:t.getList("waves",10)){var w=(CompoundTag)v;int s=w.getInt("town");if(s>=0&&s<64)waves.put(s,w.copy());}
        for(var v:t.getList("grace",10)){var row=(CompoundTag)v;if(row.hasUUID("p"))grace.put(row.getUUID("p"),row.getLong("end"));}
        var a=t.getLongArray("pac");
        for(int id=0;id<a.length;id++)reserve(id,a[id]);
        for(var v:t.getList("nodeCooldowns",10)){
            var row=(CompoundTag)v;
            if(row.contains("node",3))reserve(row.getInt("node"),row.getLong("end"));
        }
        for(var v:t.getList("sortieOwners",10)){
            var row=(CompoundTag)v;
            if(row.hasUUID("p")&&row.getLong("flight")>0)sorties.put(row.getLong("flight"),row.getUUID("p"));
        }
        nextWave=t.getLong("next");
    }
    void reserve(int node,long end){
        if(node>=0&&end>0)cooldown.merge(node,end,Math::max);
    }
    long readyAt(int node){return cooldown.getOrDefault(node,0L);}
    boolean resting(UUID p,long now){return grace.getOrDefault(p,0L)>now;}
    void died(CampaignSavedData d,UUID p){
        grace.merge(p,d.clock+d.config.ticks("air_respawn_grace"),Math::max);
        d.setDirty();
    }
    // The owner survives a downed lead, cleared target fields, pruning and save/reload.
    // Charge the respite once, when the last aircraft withdraws or is destroyed.
    void settle(CampaignSavedData d){
        var engaged=new HashSet<Long>();
        for(var u:d.units.values())if(u.air!=null&&u.air.intercept()&&u.alive()&&!"RETURN".equals(u.task)
                &&!"EGRESS".equals(u.task)){
            engaged.add(u.air.flight);
            if(u.air.assigned!=null)sorties.putIfAbsent(u.air.flight,u.air.assigned);
        }
        for(var it=sorties.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            if(engaged.contains(entry.getKey()))continue;
            died(d,entry.getValue());it.remove();
        }
    }
    boolean protectedPlayer(CampaignSavedData d,ServerPlayer p){
        return !p.isAlive()||CampaignIntel.exempt(d,p)||resting(p.getUUID(),d.clock);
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
        for(CampaignUnit u:d.units.values())if(u.alive()&&u.kind==CampaignKind.FIGHTER&&!u.task.equals("RETURN")&&!u.task.equals("EGRESS")){
            if(u.air==null){if(target.equals(u.hostile))return true;continue;}
            if(self!=null&&self.air.flight==u.air.flight)continue;
            if(target.equals(u.air.assigned)||target.equals(u.hostile)||point!=null&&CampaignFront.flat(u.air.spacingPoint(),point)<950)return true;
        }
        return false;
    }
    private static boolean activeFighter(CampaignUnit u){
        return u.alive()&&u.air!=null&&u.air.fighter()&&!"RETURN".equals(u.task)&&!"EGRESS".equals(u.task);
    }
    static int activeFlights(CampaignSavedData d){
        return (int)d.units.values().stream().filter(AirCommand::activeFighter).mapToLong(u->u.air.flight).distinct().count();
    }
    private static int pairs(CampaignSavedData d,int zone){
        // A surviving wingman still occupies one seat, but no longer fills a whole pair.
        var seen=new HashSet<Long>();
        int pairs=0;
        for(var u:d.units.values())if(activeFighter(u)&&u.air.zone==zone&&!seen.add(u.air.flight))pairs++;
        return pairs;
    }
    Airspace space(ServerLevel l,CampaignSavedData d,ServerPlayer p){
        // The same report can be consumed by both wingmen, the director and the weapon gate.
        // Throw away transient observations after the next ground-radar update.
        if(sectorTick!=d.clock/20){sectors.clear();sectorTick=d.clock/20;}
        return sectors.computeIfAbsent(p.getUUID(),id->Airspace.assess(l,d,p));
    }
    static boolean airspace(CampaignSavedData d,int zone,ServerPlayer p){
        return inside(d,zone,CampaignIntel.playerPos(p))||
                d.encounters.cap(p.getUUID())&&d.encounters.zone(p.getUUID())==zone;
    }
    static boolean localDefense(AirBase b,Vec3 pos){
        return b!=null&&b.state<AirRules.CLOSED&&CampaignFront.flat(b.start(),pos)<=1000;
    }
    boolean fighterPermitted(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer p){
        if(p==null||p.serverLevel()!=l||protectedPlayer(d,p))return false;
        if(u!=null){
            if("RETURN".equals(u.task)||"EGRESS".equals(u.task)||u.air!=null&&u.air.holding)return false;
            var m=u.air;
            if(m!=null&&m.intercept()&&m.assigned!=null&&!m.assigned.equals(p.getUUID()))return false;
            if(m!=null&&m.defense){
                if(!localDefense(bases.get(m.base),CampaignIntel.playerPos(p)))return false;
            }else if(!cycle.active())return false;
            int zone=m==null?CampaignRuntime.zoneOf(d,u.node):m.zone;
            if(!airspace(d,zone,p))return false;
        }else if(!cycle.active())return false;
        var sector=space(l,d,p);
        return !sector.safe()&&!sector.covered();
    }
    private boolean assignedCrew(ServerLevel l,CampaignSavedData d,long ship){
        for(var u:d.units.values())if(u.kind==CampaignKind.FIGHTER&&u.alive()&&!"RETURN".equals(u.task)&&!"EGRESS".equals(u.task)){
            UUID id=u.hostile!=null?u.hostile:u.air==null?null:u.air.assigned;
            ServerPlayer other=id==null?null:l.getServer().getPlayerList().getPlayer(id);
            if(other!=null&&other.serverLevel()==l&&CampaignIntel.playerShip(other)==ship)return true;
        }
        return false;
    }
    static int free(CampaignSavedData d){
        return CampaignRuntime.room(d,CampaignKind.FIGHTER);
    }
    boolean canScramble(ServerLevel l,CampaignSavedData d,ServerPlayer p,int zone){
        if(!cycle.active()||!CampaignRuntime.observer(l,p)||p.serverLevel()!=l
                ||protectedPlayer(d,p)||!airspace(d,zone,p))return false;
        long ship=CampaignIntel.playerShip(p);
        if(ship<=0||!CampaignIntel.airborne(l,p)||assignedCrew(l,d,ship))return false;
        var sector=space(l,d,p);
        double agl=d.encounters.agl(p.getUUID());
        if(CampaignPacTest.active(d)&&d.pacTestAir)agl=200;
        return AirRules.cap(cycle.active(),agl,sector.safe(),sector.covered(),free(d));
    }
    CampaignNode anchor(CampaignSavedData d,int zone,Vec3 at){
        CampaignNode nearest=null,ready=null;
        double best=Double.POSITIVE_INFINITY,available=Double.POSITIVE_INFINITY;
        for(var n:d.nodes.values()){
            if(n.zone!=zone||n.id<0||n.temporary||n.depot()||n.occupied>=0)continue;
            double dist=CampaignFront.flat(n.pos,at);
            if(dist<best){best=dist;nearest=n;}
            if(dist<available&&d.clock>=readyAt(n.id)){available=dist;ready=n;}
        }
        return ready!=null?ready:nearest;
    }
    private void patrol(ServerLevel l,CampaignSavedData d,CampaignCityData cd){
        if(free(d)<(cycle.active()?2:1)||!cycle.active()&&d.clock<nextDefense)return;
        for(var pilot:l.players()){
            if(!CampaignRuntime.observer(l,pilot)||protectedPlayer(d,pilot)
                    ||CampaignIntel.playerShip(pilot)<=0||!CampaignIntel.airborne(l,pilot))continue;
            Vec3 at=CampaignIntel.playerPos(pilot);
            if(busy(d,pilot.getUUID(),at,null))continue;
            int zone=d.encounters.zone(pilot.getUUID());
            if(!d.encounters.cap(pilot.getUUID())){
                zone=-1;
                for(var r:d.regions)if(inside(d,r.id,at)){zone=r.id;break;}
            }
            if(zone<0)continue;
            var n=anchor(d,zone,at);
            if(n==null)continue;
            if(cycle.active()){
                if(scramble(l,d,cd,n,pilot,1))return;
            }else{
                var b=origin(l,d,cd,zone);
                if(!localDefense(b,at)||!CampaignCitySiege.capital(cd,b.slot)||b.stock[0]<1
                        ||assignedCrew(l,d,CampaignIntel.playerShip(pilot)))continue;
                var s=space(l,d,pilot);
                if(s.safe()||s.covered()||d.clock<readyAt(n.id))continue;
                var u=launch(d,n,b,d.allocate(),0,AirMission.INTERCEPT,-1,at,pilot.getUUID(),"default:noxes-FOX2",0);
                u.air.defense=true;
                nextDefense=d.clock+20*AirRules.MINUTE;
                reserve(n.id,d.clock+AirRules.COOLDOWN);
                why="首都机场近距自卫";return;
            }
        }
    }
    // Reports steer an idle flight only. They never create a hostile track or debit an airport.
    void report(ServerLevel l,CampaignSavedData d,CampaignNode source,ServerPlayer p,Vec3 pos){
        if(!cycle.active()||!CampaignPacCycle.manages(source)||protectedPlayer(d,p)||CampaignIntel.playerShip(p)==0||
                !CampaignIntel.airborne(l,p)||!airspace(d,source.zone,p))return;
        CampaignUnit best=null;double distance=Double.MAX_VALUE;
        for(var u:d.units.values()){
            if(!u.alive()||u.air==null||u.air.role!=AirMission.INTERCEPT||u.air.zone!=source.zone||u.task.equals("RETURN"))continue;
            if(p.getUUID().equals(u.hostile))return;
            if(u.hostile!=null||u.air.defense||u.air.holding||u.air.assigned!=null&&!u.air.assigned.equals(p.getUUID())
                    ||d.clock<u.air.nextRedirect)continue;
            double r=u.pos.distanceToSqr(pos);
            if(r<distance){best=u;distance=r;}
        }
        if(best==null||busy(d,p.getUUID(),null,best)||!fighterPermitted(l,d,best,p))return;
        sorties.putIfAbsent(best.air.flight,p.getUUID());
        for(var u:d.units.values())if(u.alive()&&u.air!=null&&u.air.flight==best.air.flight&&u.hostile==null&&!u.task.equals("RETURN")){
            u.air.searchUntil=0;u.air.dispatchPoint=pos;u.air.area=coarse(pos);u.air.assigned=p.getUUID();u.air.nextRedirect=d.clock+200;u.task="INVESTIGATE";
        }
        d.setDirty();
    }
    boolean scramble(ServerLevel l,CampaignSavedData d,CampaignCityData cd,CampaignNode n,ServerPlayer p,int wave){
        var pos=CampaignIntel.playerPos(p);
        if(n.id<0||!canScramble(l,d,p,n.zone))return false;
        if(wave==1&&d.clock<readyAt(n.id)){
            var alternative=anchor(d,n.zone,pos);
            if(alternative!=null)n=alternative;
        }
        if(!AirRules.dispatch(true,pairs(d,n.zone),d.clock,readyAt(n.id),busy(d,p.getUUID(),pos,null))){
            why="已有任务、编队上限或节点冷却";return false;
        }
        var b=origin(l,d,cd,n.zone);
        if(b==null)return false;
        if(!intercept(d,n,b,pos,p.getUUID(),wave,l.random.nextInt(100))){
            why="等待整队补库";return false;
        }
        why="节点响应 第"+wave+"波";return true;
    }
    boolean intercept(CampaignSavedData d,CampaignNode n,AirBase b,Vec3 area,UUID player,int wave,int roll){
        if(player==null||n.id<0||!cycle.active()||resting(player,d.clock)||!b.ready(d.clock)||free(d)<2||
                !AirRules.dispatch(true,pairs(d,n.zone),d.clock,readyAt(n.id),busy(d,player,area,null)))return false;
        boolean ace=AirRules.ace(b.stock[1],roll);
        if(b.stock[0]<(ace?1:2)||wave==3&&(b.stock[2]<1||CampaignRuntime.room(d,CampaignKind.HELI)<1))return false;
        long flight=d.allocate();
        launch(d,n,b,flight,0,AirMission.INTERCEPT,-1,area,player,"default:noxes-FOX3",0);
        // The ace flies the same close-combat fit. Rank, skill, manoeuvres and stock are independent of the rack.
        launch(d,n,b,flight,1,AirMission.INTERCEPT,-1,area,player,"default:noxes-FOX2",ace?1:0);
        if(wave==3)launch(d,n,b,flight,2,AirMission.SUPPORT,-1,coarse(area),player,CampaignSiege.TRANSPORT,2);
        reserve(n.id,d.clock+AirRules.COOLDOWN);d.setDirty();return true;
    }
    boolean pair(int roll,CampaignSavedData d,CampaignNode n,AirBase b,int town,Vec3 goal,UUID player){
        boolean ace=AirRules.ace(b.stock[1],roll);
        if(free(d)<2||pairs(d,n.zone)>=AirRules.MAX_PAIRS||b.stock[0]<(ace?1:2))return false;
        long id=d.allocate();int role=town<0?AirMission.INTERCEPT:AirMission.ESCORT;
        launch(d,n,b,id,0,role,town,goal,player,"default:noxes-FOX3",0);
        launch(d,n,b,id,1,role,town,goal,player,ace?CampaignAce.BLUEPRINT:"default:noxes-FOX2",ace?1:0);
        return true;
    }
    CampaignUnit launch(CampaignSavedData d,CampaignNode node,AirBase b,long flight,int index,int role,int town,Vec3 goal,UUID assignment,String blueprint,int stock){
        AirMission m=new AirMission();
        m.role=role;m.base=b.slot;m.zone=node.zone;m.flight=flight;m.index=index;m.town=town;m.assigned=assignment;
        if(m.intercept()){m.dispatchPoint=goal;goal=coarse(goal);}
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
        if(assignment!=null&&m.intercept())sorties.put(flight,assignment);
        d.setDirty();return u;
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
    static int bomberSeats(CampaignSavedData d,AirBase b){
        return Math.min(CampaignRuntime.room(d,CampaignKind.BOMBER),b.stock[2]);
    }
    // Fronts have no siege slot. They share the capital stock, launch queue and
    // cooldown with siege sorties, and pending city waves keep priority.
    void frontWave(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int zone,Vec3 goal){
        if(d.clock<nextWave || !d.enabled || d.paused || CampaignPacTest.active(d)
                || zone<0 || zone>=d.zoneCount() || !CampaignBudget.room())return;
        for(var w:waves.values())if(w.getBoolean("pending") && d.clock<=w.getLong("expires"))return;
        for(var u:d.units.values())if(u.alive() && u.air!=null && u.air.raid() && !u.task.equals("RETURN"))return;
        var b=origin(l,d,cd,zone);
        if(b==null)return;
        int count=Math.min(3,bomberSeats(d,b));
        if(count<1)return;
        for(var n:d.nodes.values())if(n.zone==zone && !n.temporary && !n.disabled && !n.depot()){
            long id=d.allocate();
            for(int j=0;j<count;j++)launch(d,n,b,id,j,AirMission.BOMBS,-1,goal,null,CampaignRuntime.BOMBER_RAID,2);
            nextWave=d.clock+AirRules.COOLDOWN;
            why="前线支援编队出动";d.setDirty();return;
        }
    }
    private void dispatchWave(ServerLevel l,CampaignSavedData d,CampaignCityData cd){
        if(d.clock<nextWave)return;
        for(var u:d.units.values())if(u.alive()&&u.air!=null&&u.air.raid()&&!u.task.equals("RETURN"))return;
        for(var w:waves.values()){
            int town=w.getInt("town");
            if(!w.getBoolean("pending")||!CampaignCitySiege.besieged(town))continue;
            if(d.clock>w.getLong("expires")||CampaignCitySiege.holder(town,w.getInt("sector"))!=com.yourname.radaraddon.campaign.siege.SiegeCapture.OURS){
                w.putBoolean("pending",false);d.setDirty();continue;
            }
            int zone=d.zoneCount()==1?0:CampaignCityData.zoneOf(town);
            var b=origin(l,d,cd,zone);if(b==null)continue;
            int seats=bomberSeats(d,b);
            if(seats<1){why="轰炸机编制或库存不足";continue;}
            CampaignNode node=null;
            for(var n:d.nodes.values())if(n.zone==zone){node=n;break;}
            if(node==null)continue;
            Vec3 goal=CampaignUnit.vector(w,"p");
            long id=d.allocate();
            boolean special=w.getBoolean("air")&&w.getInt("count")==0&&seats>=2;
            int count=Math.min(3,seats-(special?1:0));
            for(int i=0;i<count;i++)launch(d,node,b,id,i,AirMission.BOMBS,town,goal,null,CampaignRuntime.BOMBER_RAID,2);
            if(special)launch(d,node,b,d.allocate(),0,AirMission.ARM,town,goal,null,CampaignSiege.BLUEPRINT[6],2);
            if(cycle.active()&&CityParams.capitalRadius(cd.radius[town]))
                pair(l.random.nextInt(100),d,node,b,town,goal,null);
            w.putInt("count",w.getInt("count")+1);w.putBoolean("pending",false);
            nextWave=d.clock+AirRules.COOLDOWN;
            why="城市空袭出动";d.setDirty();break;
        }
    }
    private static void notice(ServerLevel l,String text){
        l.getServer().getPlayerList().broadcastSystemMessage(
                net.minecraft.network.chat.Component.literal("§e[战役] "+text),false);
    }
    void setDuty(ServerLevel l,CampaignSavedData d,boolean active){
        String message=cycle.change(active,d.clock,d.config);
        if(d.enabled){
            notice(l,message);
            if(!active)for(var u:d.units.values())if(u.alive()&&u.air!=null&&u.air.fighter()
                    &&!u.air.defense&&!"RETURN".equals(u.task))AirRoute.recall(l,d,u);
        }
        d.setDirty();
    }
    void tick(ServerLevel l,CampaignSavedData d){
        sectors.clear();
        var message=cycle.advance(d.clock,d.config);
        if(message!=null){notice(l,message);d.setDirty();}
        if(cooldown.values().removeIf(t->t<=d.clock))d.setDirty();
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
        why=!cycle.active()?"前线空军休整":bases.isEmpty()?(recovering!=null?"正在恢复机场位置":"未找到首都机场"):"等战区或前缘空中目标";
        // Reconcile missing VS handles through the existing grace/ownership rules BEFORE counting flights.
        for(var u:d.units.values())if(u.alive()&&u.air!=null){
            CampaignBodies.reconcileFlight(l,d,u);
            if(u.alive())AirRoute.second(l,d,u);
        }
        for(var u:d.units.values())if(u.alive()&&u.kind==CampaignKind.FIGHTER&&u.air==null&&u.supportTown<0 && !CampaignCitySiege.directedFlight(u)
                &&!"RETURN".equals(u.task)&&!"EGRESS".equals(u.task)&&!"RAID".equals(u.task)){
            ServerPlayer p=u.hostile==null?null:l.getServer().getPlayerList().getPlayer(u.hostile);
            if(!CampaignFront.nukeBomber(d,u)&&(!cycle.active()||u.hostile!=null&&!fighterPermitted(l,d,u,p))){
                u.hostile=null;u.task="RETURN";d.setDirty();
            }
        }
        settle(d);
        if(!testing)dispatchWave(l,d,cd);
        losses.dispatch(l,d,cd);
        if(!testing)patrol(l,d,cd);
        AirDisplay.alert(l,d);
    }
    String cooldowns(long now){
        StringBuilder b=new StringBuilder();
        cooldown.forEach((id,end)->{if(end>now)b.append(" 节点#").append(id).append(" ").append((end-now+19)/20).append("s");});
        return b.toString();
    }
}
