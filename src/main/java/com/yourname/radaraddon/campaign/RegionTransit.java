package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Predicate;

/** Server thread only. Assign each walker a separate cursor, including the ones left behind. */
final class RegionTransit {
    final RadioBuildings buildings=new RadioBuildings();
    private final RadioGarrison garrison=new RadioGarrison(buildings);
    private final MarchWindow window=new MarchWindow();
    private final Map<String,MarchPath> paths=new HashMap<>();
    private final Map<String,RegionGoal> direct=new HashMap<>();
    private final Map<String,Boarding> rides=new HashMap<>();
    private final Set<String> used=new HashSet<>();
    private GroundRoadGraph roads;
    private long refresh;
    private final Set<UUID> lagging=new HashSet<>();

    private final Map<UUID,List<FriendlySoldier>> passengers=new HashMap<>();
    private final Set<UUID> reserved=new HashSet<>();
    void begin(){garrison.begin();used.clear();window.begin();passengers.clear();reserved.clear();}
    void prepare(ServerLevel l,RegionTask route,Map<String,Participant> units,Predicate<Participant> allowed){
        for(String key:route.individual && route.goal.fast()?route.selected:route.active.keySet()){
            Participant p=units.get(key);
            if(p==null || !p.available() || !route.permits(p) || p.type()!=Participant.FOOT || p.owner()==null || !allowed.test(p))continue;
            var group=RegionSquads.members(l,p);
            for(var s:group)s.motion.order(s,route.id,route.stage,route.goal.x(),route.goal.z(),route.goal.fast(),l.getGameTime());
            if(route.individual)passengers.computeIfAbsent(route.cohort,k->new ArrayList<>()).addAll(group);
        }
    }
    void finish(ServerLevel l) {
        garrison.finish(l.getGameTime());window.finish(l);
        paths.keySet().retainAll(used);
        direct.keySet().retainAll(used);
        rides.entrySet().removeIf(e->{
            if(used.contains(e.getKey()))return false;
            e.getValue().cancel();return true;
        });
        lagging.removeIf(id->!used.contains(id.toString()));
    }
    void clear(ServerLevel l){begin();finish(l);roads=null;}

    boolean enRoute(RegionTask t,Map<String,Participant> pool) {
        return lagging.contains(t.id) || t.active.keySet().stream().map(pool::get).filter(Objects::nonNull)
            .anyMatch(p->!p.air() && t.goal.distance(p.x(),p.z())>56);
    }

    private static int[] from(double x,double z,MarchPath path){
        if(path==null || !path.road)return new int[0];
        int[] line=path.preview(),full=new int[line.length+2];
        full[0]=(int)Math.floor(x);full[1]=(int)Math.floor(z);
        System.arraycopy(line,0,full,2,line.length);
        return full;
    }
    int[] remaining(Participant u){
        return from(u.x(),u.z(),paths.get(u.key()));
    }

    int[] roadPlan(ServerLevel l,double x,double z,RegionGoal goal){
        if(goal.distance(x,z)<(goal.fast()?28:96))return new int[0];
        return from(x,z,new MarchPath(graph(l,l.getGameTime()),x,z,goal,l.getGameTime()));
    }

    boolean forming(ServerLevel l,RegionTask t,Map<String,Participant> pool){
        if(!t.individual)return false;
        Boarding ride=rides.get(t.selected.iterator().next());
        if(ride!=null && ride.occupied())return true;
        if(!t.goal.line() && !t.goal.building() && t.queue.isEmpty())return false;
        Participant p=pool.get(t.selected.iterator().next());
        if(p==null || p.type()!=Participant.FOOT)return false;
        var group=RegionSquads.members(l,p);
        if(group.size()!=p.size())return true;
        if(t.goal.building())return !garrison.settled(l,group,buildings.at(l,t.goal.x(),t.goal.z()));
        if(group.stream().anyMatch(garrison::leaving))return true;
        for(int i=0;i<group.size();i++){
            var s=group.get(i);
            if(s.isPassenger() || RadioMoves.pending(t.goal,i,group.size(),s.getX(),s.getZ()))return true;
        }
        return false;
    }

    private GroundRoadGraph graph(ServerLevel l,long now) {
        if(roads!=null && now<refresh)return roads;
        refresh=now+200;
        roads=new GroundRoadGraph();
        int zones=CampaignSavedData.get(l).zoneCount();
        for(int zone=0;zone<zones;zone++){
            RoadGraph g=CampaignRoadQuery.graph(l,zone);
            if(g==null)continue;
            Map<Integer,Integer> ids=new HashMap<>();
            for(var v:g.vertices)ids.put(v.id,roads.addVertex(v.x+.5,v.z+.5));
            for(RoadEdge e:g.edges) {
                if(e==null || !e.usable() || e.state==RoadEdge.FERRY || e.blockedSections>0 || e.a==e.b
                    || e.px.length<2 || e.px.length!=e.pz.length || !ids.containsKey(e.a) || !ids.containsKey(e.b))continue;
                double[] line=new double[2*e.px.length];
                for(int i=0;i<e.px.length;i++){line[2*i]=e.px[i]+.5;line[2*i+1]=e.pz[i]+.5;}
                roads.addEdge(ids.get(e.a),ids.get(e.b),line);
            }
        }
        return roads;
    }

    private Assignment leg(ServerLevel l,String key,double x,double z,RegionGoal goal) {
        used.add(key);
        long now=l.getGameTime();
        MarchPath path=paths.get(key);
        if(path==null || !path.destination.equals(goal) || path.stalled(now)) {
            boolean bypass=path!=null && path.destination.equals(goal) && path.road;
            path=new MarchPath(bypass || goal.distance(x,z)<(goal.fast()?28:96)?null:graph(l,now),x,z,goal,now);
            paths.put(key,path);
        }
        boolean vehicle=key.startsWith("T");
        RegionGoal next=vehicle?path.driveLeg(x,z,now):path.leg(x,z,now);
        boolean ok=window.request(l,x,z) & window.request(l,next.x()+.5,next.z()+.5);
        if(vehicle && next.distance(x,z)>30)ok &= window.request(l,(x+next.x()+.5)*.5,(z+next.z()+.5)*.5);
        if(!ok){path.waitForLoad(now);return new Assignment(next,true,"预载前路");}
        return new Assignment(next,false,path.road?"沿公路机动":goal.fast()?"直接机动":"分段转移");
    }

    void apply(ServerLevel l,RegionTask t,Map<String,Participant> units,Set<UUID> flying,Predicate<Participant> allowed) {
        List<Participant> groups=t.active.keySet().stream().map(units::get)
            .filter(p->p!=null && !p.air() && allowed.test(p)).toList();
        if(groups.isEmpty())return;
        used.add(t.id.toString());
        lagging.remove(t.id);
        Map<String,List<FriendlySoldier>> squads=new LinkedHashMap<>();
        List<FriendlySoldier> all=new ArrayList<>();
        for(Participant p:groups)if(p.type()==Participant.FOOT){
            var members=RegionSquads.members(l,p);
            // Off-screen squads march via the saved roster, without live tickets.
            if(members.isEmpty()){
                var a=t.active.get(p.key());
                if(a!=null && a.waiting() && a.state().equals("等待区块")){
                    boolean near=t.goal.distance(p.x(),p.z())<24;
                    if(near)window.request(l,t.goal.x(),t.goal.z());
                    t.active.put(p.key(),new Assignment(t.goal,near,near?"等待现场":"远程行军"));
                }
                continue;
            }
            squads.put(p.key(),members);all.addAll(members);
        }
        if(t.individual)all=passengers.getOrDefault(t.cohort,List.of());
        reserved.addAll(flying);
        boolean local=CampaignChunks.loaded(l,new BlockPos(t.goal.x(),0,t.goal.z()));
        String status=null;
        for(Participant p:groups)if(p.type()==Participant.VEHICLE){
            String key=p.key();
            FriendlyTank tank=FriendlyArmor.transport(l,key,p.owner());
            if(tank==null)continue;
            if(tank.service.busy()){
                t.active.put(key,new Assignment(t.goal,true,tank.service.status()));
                paths.remove(key);direct.remove(key);continue;
            }
            if(tank.ride!=null && tank.ride.busy()){t.active.put(key,new Assignment(t.goal,true,tank.ride.status()));continue;}
            double d=t.goal.distance(p.x(),p.z());
            Boarding ride=rides.get(key);
            if(ride==null && tank.ride==null && MarchPath.pickup(t.goal,d,0) && !all.isEmpty()){
                ride=new Boarding(tank,t.goal,l.getGameTime());
                rides.put(key,ride);
            }
            if(ride!=null){
                used.add(key);
                String stop=ride.update(t.goal,d,all,reserved);
                if(stop!=null){
                    window.request(l,p.x(),p.z());FriendlyArmor.stop(tank);
                    t.active.put(key,new Assignment(t.goal,true,stop));
                    paths.remove(key);status=stop;continue;
                }
            }
            if(t.goal.fast()?(!local || d>18):!MarchPath.directApproach(d,local,t.goal.equals(direct.get(key)))){
                direct.remove(key);
                Assignment a=leg(l,key,p.x(),p.z(),t.goal);
                t.active.put(key,a);if(status==null)status=a.state();
            }else{
                direct.put(key,t.goal);
                used.add(key);
                paths.remove(key);
                if(d>12){
                    window.request(l,p.x(),p.z());window.request(l,t.goal.x(),t.goal.z());
                }
            }
        }
        for(var e:squads.entrySet()){
            Assignment report=null;
            int aboard=0,waiting=0;
            double far=-1;
            Assignment original=t.active.get(e.getKey());
            boolean split=e.getValue().stream().anyMatch(s->s.isPassenger() || t.goal.distance(s.getX(),s.getZ())>56);
            var house=t.goal.building()?buildings.at(l,t.goal.x(),t.goal.z()):null;
            boolean blocked=false,leaving=false,near=false;
            int slot=-1;
            for(FriendlySoldier s:e.getValue()){
                slot++;
                if(s.getVehicle() instanceof DeckSeat){aboard++;continue;}
                if(reserved.contains(s.getUUID())){waiting++;window.request(l,s.getX(),s.getZ());continue;}
                double d=t.goal.distance(s.getX(),s.getZ());
                if(d>56)lagging.add(t.id);
                if(t.goal.building() && house==null && local && d<=36){
                    near=true;
                    window.request(l,s.getX(),s.getZ());
                    s.throughDoor(s.position(),l.getGameTime()+12);
                    continue;
                }
                if(garrison.exit(l,s,house)){
                    window.request(l,s.getX(),s.getZ());leaving=true;
                    if(!garrison.reason(s).isEmpty())s.motion.note(garrison.reason(s),l.getGameTime(),10);
                    continue;
                }
                if(t.goal.building() && local && (d<=36 || garrison.leaving(s))){
                    near=true;
                    window.request(l,s.getX(),s.getZ());
                    window.request(l,house.doorX,house.doorZ);
                    window.request(l,house.outX,house.outZ);
                    if(!garrison.enter(l,s,house))blocked=true;
                    String why=garrison.reason(s);
                    if(!why.isEmpty())s.motion.note(why,l.getGameTime(),10);
                    else if(s.motion.stalled(l.getGameTime()) && !garrison.arrived(l,s,house))blocked=true;
                    continue;
                }
                if(local && t.goal.line() && d<=42){
                    int count=e.getValue().size();
                    double sx=t.goal.slotX(slot,count),sz=t.goal.slotZ(slot,count);
                    if(window.request(l,sx,sz)){
                        s.lineUp(new Vec3(sx,s.getY(),sz),l.getGameTime()+12,
                            (float)Math.toDegrees(Math.atan2(-t.goal.stepZ(),-t.goal.stepX())));
                    }else s.march(s.position(),l.getGameTime()+10,false);
                    continue;
                }
                if(local && d<=12){
                    if(!split && d>2 && s.level().getNearestPlayer(s,160)==null)
                        s.march(new Vec3(t.goal.x()+.5,s.getY(),t.goal.z()+.5),l.getGameTime()+10,false);
                    if(split){
                        s.march(s.position(),l.getGameTime()+10,false);
                        window.request(l,s.getX(),s.getZ());
                    }
                    continue;
                }
                // A dismounted member may be hundreds of blocks ahead of its walking squadmates.
                RegionGoal end=split || original.goal().town()!=t.goal.town() || original.goal().distance(t.goal.x(),t.goal.z())>20
                    ?t.goal:original.goal();
                if(end.fast())end=new RegionGoal(end.x(),end.z(),-1,-1);
                Assignment a=leg(l,"W"+s.getUUID(),s.getX(),s.getZ(),end);
                if(a.waiting())s.motion.note("等待区块",l.getGameTime(),10);
                Vec3 at=a.waiting()?s.position():new Vec3(a.goal().x()+.5,s.getY(),a.goal().z()+.5);
                if(split || !local || d>28 || s.level().getNearestPlayer(s,160)==null)
                    s.march(at,l.getGameTime()+10,false);
                if(d>far){far=d;report=a;}
            }
            if(leaving || near){
                status=leaving?"正在出楼":garrison.state(l,e.getValue(),house,blocked);
                t.active.put(e.getKey(),new Assignment(t.goal,false,status));
            }else if(waiting>0 || aboard>0){
                if(e.getValue().stream().anyMatch(s->flying.contains(s.getUUID()))){
                    lagging.add(t.id);
                    t.active.put(e.getKey(),new Assignment(t.goal,true,"空运 "+aboard+" · 等候 "+waiting));
                    continue;
                }
                String label=waiting>0?"正在登车":report==null?"搭乘中":"搭乘 "+aboard+" · 步行 "+(e.getValue().size()-aboard);
                t.active.put(e.getKey(),new Assignment(report==null?t.goal:report.goal(),report==null || report.waiting(),label));
                if(status==null)status=label;
            }else if(report!=null && (far>56 || !local)){
                t.active.put(e.getKey(),report);if(status==null)status=report.state();
            }
        }
        if(status!=null)t.phase=status;
    }
}
