package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.FriendGroup;
import com.yourname.radaraddon.campaign.soldier.RegionSquads;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.LivingEntity;

/** Move, pickup and landing share one per-aircraft queue. Players walk on the VS deck, only infantry use seats. */
public final class AirTaxi {
    private final AirSupportSortie sortie;
    private final AirLift cabin;
    private final MarchWindow window=new MarchWindow();
    private final Map<UUID,DeckSeat> riders=new LinkedHashMap<>();
    private final Map<UUID,DeckSpot> waiting=new LinkedHashMap<>();
    private final Map<UUID,Vec3> remaining=new LinkedHashMap<>();
    private final Deque<ShuttleOrder> orders=new ArrayDeque<>();
    private TacV drop;
    private long checking=-1,chosen,released,lastProgress,deployedAt;
    private double closest;
    private boolean ropeFailed,ropeReady,announced,playerOnLine;
    private final long[] nextLane=new long[2];
    private boolean singleLift;
    private boolean collecting,moving,finished,expanded,ropes;
    private TacV goal,pad;
    private long id=Long.MIN_VALUE/2,search,started,boardedAt=-1;
    private int insideTicks,outsideTicks;
    private boolean notified,departed,hover,unloading;

    private AirTaxi(AirSupportSortie s){sortie=s;cabin=new AirLift(s.shipId);}
    private void resetBoarding(){
        waiting.clear();boardedAt=-1;insideTicks=outsideTicks=0;
    }
    private void destination(double x,double z,long now){
        resetBoarding();cabin.resetSearch();
        ropeFailed=ropeReady=announced=false;
        goal=new TacV(x,0,z);pad=null;search=started=now;notified=hover=moving=expanded=false;checking=-1;id++;
    }
    public static boolean aboard(ServerPlayer player){
        return aboard(player,AirSupportOps.transport(player));
    }
    public static boolean aboard(ServerPlayer player,AirSupportSortie s){
        if(s==null || !"ch53-lift".equals(s.blueprint) || !s.dim.equals(player.serverLevel().dimension()))return false;
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        if(pilot==null || pilot.taxi==null || pilot.taxi.cabin.origin==null)return false;
        Object body=VsPhysics.loadedShipById(player.serverLevel(),s.shipId);
        return body!=null && pilot.taxi.cabin.inCabin(body,player,false);
    }
    public static String command(ServerPlayer player,int op,double x,double z){
        if(op==0)return land(player,player.getX(),player.getZ(),"");
        if(op==1)return land(player,x,z,"");
        if(op!=4)return "§e请从侧舱门自由上下机";
        AirSupportSortie s=AirSupportOps.transport(player);
        if(s==null || !"ch53-lift".equals(s.blueprint) || !s.dim.equals(player.serverLevel().dimension()))return "§e未找到运输机";
        HeliPilot p=HeliDriver.pilot(s.shipId);
        if(p==null)return "§e运输机暂不可用";
        if(p.carrying || p.taxi!=null && p.taxi.committed() ||
                RegionOrders.remoteGroups(player.serverLevel()).hasCargo("R"+s.id,player.getUUID()))return "§e请等乘员下机";
        if(p.taxi!=null)p.taxi.close(player.serverLevel(),p);
        return "§a已交还区域指挥";
    }
    public static String land(ServerPlayer player,double x,double z,String groups){
        // Compatibility for the wheel and the existing point-and-summon packet.
        return dispatch(player,AirSupportOps.transport(player),"unload",x,z,
            groups.isEmpty()?Set.of():new LinkedHashSet<>(Arrays.asList(groups.split(","))),false);
    }
    static String dispatch(ServerPlayer player,AirSupportSortie s,String op,double x,double z,Set<String> groups,boolean append){
        if(s==null || !player.getUUID().equals(s.owner) || !s.dim.equals(player.serverLevel().dimension()))
            return "§e请先召唤 CH-53";
        var service=RegionOrders.get(player.serverLevel());
        String key="R"+s.id;
        if(service.outside.hasCargo(key,s.owner)){
            if(op.equals("cancel")){
                String result=navigate(player,s,op,x,z,groups,append);
                if(result.startsWith("§a") && service.outside.cancelLift(player.serverLevel(),s.owner,key))service.setDirty();
                return result;
            }
            if(!op.equals("unload") || !groups.isEmpty())return "§e接送中，请单独指定卸载位置或取消";
            var result=service.outside.transport(player,key,op,groups,x,z,append);
            if(result==null)return "§e接送任务已变化";
            if(result.startsWith("§a"))service.setDirty();
            return result;
        }
        return navigate(player,s,op,x,z,groups,append);
    }
    static String navigate(ServerPlayer player,AirSupportSortie s,String op,double x,double z,Set<String> groups,boolean append){
        if(!player.isAlive() || player.isSpectator())return "§e当前无法指挥";
        ServerLevel l=player.serverLevel();
        if(s==null || !player.getUUID().equals(s.owner) || !"ch53-lift".equals(s.blueprint) ||
           !s.dim.equals(l.dimension()))return "§e请先召唤 CH-53";
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        if(pilot==null || !pilot.transport() || s.state!=AirSupportSortie.LOITER)return "§e运输机暂不可用";
        AirTaxi t=pilot.taxi;
        if(op.equals("pop")){
            if(t==null || t.orders.pollLast()==null)return "§e没有后续指令";
            return "§a已撤销末条指令";
        }
        if(op.equals("cancel")){
            if(t==null)return "§e暂无接送任务";
            if(t.busyCabin())return "§e正在上下机";
            t.orders.clear();t.remaining.clear();t.drop=null;t.collecting=false;
            if(!pilot.carrying)t.close(l,pilot);
            else{
                Vec3 pos=VsPhysics.worldPos(VsPhysics.loadedShipById(l,s.shipId));
                if(pos!=null){t.departed=true;t.destination(pos.x,pos.z,l.getGameTime());}
            }
            return "§a已取消后续任务，有乘员时就近卸载";
        }
        if(!Double.isFinite(x) || !Double.isFinite(z) || Math.hypot(x-player.getX(),z-player.getZ())>8192 ||
           !l.getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z)))return "§e落点超出范围";
        long now=l.getGameTime();
        boolean delivery=op.equals("unload");
        boolean board=op.equals("board") || op.equals("embark");
        if(now>=s.untilTick && (t==null || !t.committed() || !delivery || !groups.isEmpty() || append))
            return "§e留空时间已到，仅可调整本次卸载点";
        if(t==null && pilot.carrying)return "§e请先等步兵下机";
        if(t!=null && !append && delivery && groups.isEmpty() && t.departed && t.unloading &&
            !t.exiting() && !t.playerOnLine && now-t.released>=60){
            t.stow(l,VsPhysics.loadedShipById(l,s.shipId));t.unloading=false;
        }
        if(t!=null && !append && t.busyCabin() && !(delivery && t.collecting && groups.isEmpty()))
            return "§e正在上下机，请等乘员就绪";
        if(t!=null && !append && !groups.isEmpty() && (t.committed() || pilot.carrying))
            return "§e已接到乘员，请单独指定卸载点";
        Map<UUID,Vec3> list=new LinkedHashMap<>();
        for(var soldier:RegionSquads.manifest(l,s.owner,groups)){
            if(op.equals("embark") && (FriendlyArmor.riding(soldier) || soldier.busyTransport()))return "§e步兵已在接送中";
            list.put(soldier.getUUID(),soldier.position());
        }
        if(!groups.isEmpty() && list.isEmpty())return "§e没有可登机的步兵";
        if(t==null){t=new AirTaxi(s);pilot.taxi=t;}
        ShuttleOrder order=new ShuttleOrder(op,new TacV(x,0,z),list);
        if(append && !t.finished && !t.hover && t.goal!=null){
            if(t.orders.size()>=12)return "§e队列已满";
            t.orders.addLast(order);
            return "§a已追加 CH-53 指令";
        }
        if(!append)t.orders.clear();
        t.start(l,order,now);
        return board?"§aCH-53 正在接人":delivery?"§aCH-53 已接收降落指令":"§aCH-53 前往指定位置悬停";
    }
    /** Remote passengers that materialized before pickup already have a server-validated order.
     * Use the exact surviving UUIDs, even before FriendGroup has refreshed its roster. */
    public static boolean resume(ServerLevel l,AirSupportSortie s,Set<UUID> members,Vec3 drop){
        if(s==null || s.owner==null || !s.dim.equals(l.dimension()) || !"ch53-lift".equals(s.blueprint)
                || members.isEmpty() || members.size()>6 || s.state!=AirSupportSortie.LOITER
                || l.getGameTime()>=s.untilTick || extending(s))return false;
        HeliPilot pilot=HeliDriver.pilot(s.shipId);
        if(pilot==null || !pilot.transport() || pilot.taxi==null || pilot.taxi.busyCabin())return false;
        Map<UUID,Vec3> people=new LinkedHashMap<>();
        for(UUID id:members){
            if(!(l.getEntity(id) instanceof FriendlySoldier soldier) || !s.owner.equals(soldier.owner())
                    || !soldier.isAlive() || soldier.isPassenger() || soldier.busyTransport())return false;
            people.put(id,soldier.position());
        }
        Vec3 p=drop==null?people.values().iterator().next():drop;
        pilot.taxi.start(l,new ShuttleOrder(drop==null?"board":"unload",new TacV(p.x,0,p.z),people),l.getGameTime());
        return true;
    }
    private boolean busyCabin(){
        return unloading || ropes || boardedAt>=0 || insideTicks>0 ||
            riders.values().stream().anyMatch(seat->!seat.seated() || seat.onLine() || seat.descending());
    }
    private boolean committed(){
        return collecting || !remaining.isEmpty() || departed || !riders.isEmpty() || unloading || insideTicks>0;
    }
    public static boolean extending(AirSupportSortie s){
        if(!"ch53-lift".equals(s.blueprint))return false;
        HeliPilot p=HeliDriver.pilot(s.shipId);
        return p!=null && (p.carrying || p.taxi!=null && p.taxi.committed());
    }
    private void start(ServerLevel l,ShuttleOrder order,long now){
        finished=false;
        TacV point=order.target();
        if(!order.people().isEmpty()){
            remaining.clear();remaining.putAll(order.people());
            singleLift=order.action().equals("embark");
            drop=singleLift || order.action().equals("board")?null:point;
            pickup(l,now);
        }else if(order.action().equals("unload")){
            if(collecting){drop=point;return;}
            if(departed || !remaining.isEmpty() || !riders.isEmpty())drop=point;
            destination(point.x,point.z,now);
        }else{
            if(collecting && riders.isEmpty())remaining.clear();
            collecting=false;drop=null;
            destination(point.x,point.z,now);moving=true;
        }
    }
    private void pickup(ServerLevel l,long now){
        collecting=true;departed=false;
        UUID first=remaining.keySet().iterator().next();
        Vec3 origin=l.getEntity(first) instanceof FriendlySoldier s?s.position():remaining.get(first);
        destination(origin.x,origin.z,now);
    }
    private boolean next(ServerLevel l,long now){
        while(!orders.isEmpty()){
            ShuttleOrder order=orders.removeFirst();
            if(now>=sortie.untilTick && (!order.people().isEmpty() || !committed()))continue;
            start(l,order,now);
            return true;
        }
        return false;
    }
    void describe(CompoundTag row){
        if(goal==null)return;
        row.putBoolean("active",!finished);
        String phase=finished?(moving?"到位":"待命"):moving?"转移":hover?"悬停":
            unloading?(cabin.ropeStop?(ropeReady?"绳降 ":"验绳 "):"下机 ")+riders.size():
            departed && notified?"等玩家离舱":collecting?"接人 "+riders.size()+"/6":notified?"等登机":departed?"送达":"降落";
        if(!moving && pad==null && checking>=0)phase=ropeFailed?"另寻平地":(expanded?"扩搜 ":"搜索 ")+cabin.radius()+"m";
        row.putString("state",phase);
        CompoundTag route=mark(goal);
        ListTag queue=new ListTag();
        if(collecting && drop!=null)queue.add(mark(drop));
        for(var order:orders)queue.add(mark(order.target()));
        route.put("queue",queue);row.put("route",route);
        if(pad!=null && !hover)row.put("stop",mark(pad));
        row.putBoolean("canPop",!orders.isEmpty());
    }
    private static CompoundTag mark(TacV v){
        CompoundTag tag=new CompoundTag();
        tag.putInt("x",(int)Math.floor(v.x));tag.putInt("z",(int)Math.floor(v.z));return tag;
    }

    /** Never book a seat that overlaps a player or another rider. */
    private boolean free(ServerLevel l,Object body,DeckSpot spot){
        if(spot==null || riders.values().stream().anyMatch(r->r.occupies(spot)))return false;
        Vec3 top=spot.top(body);
        return CampaignIntel.inWorld(top) && l.getEntities((net.minecraft.world.entity.Entity)null,DeckSpot.space(top),
            e->e instanceof DeckSeat || e instanceof ServerPlayer).isEmpty();
    }
    private DeckSpot available(ServerLevel l,Object body,FriendlySoldier soldier){
        for(int i=0;i<6;i++){
            DeckSpot spot=cabin.seat(l,body,i);
            if(waiting.containsValue(spot) || !free(l,body,spot))continue;
            if(AirLift.step(l,spot.top(body),spot.normal(body),soldier,false)!=null)return spot;
        }
        return null;
    }
    private void boardInfantry(ServerLevel l,Object body,ServerPlayer owner,long now){
        if(boardedAt<0){
            boardedAt=now;
            List<FriendlySoldier> people=new ArrayList<>();
            if(collecting){
                Vec3 here=VsPhysics.worldPos(body);
                for(UUID id:remaining.keySet())if(l.getEntity(id) instanceof FriendlySoldier soldier &&
                    soldier.distanceToSqr(here)<=64*64)people.add(soldier);
            }else people.addAll(RegionSquads.passengers(l,sortie.owner,Set.of(),owner.position()));
            for(var soldier:people){
                DeckSpot spot=available(l,body,soldier);
                if(spot==null)break;
                waiting.put(soldier.getUUID(),spot);
            }
            if(!waiting.isEmpty() && !collecting)message(l,"等候步兵登机 ×"+waiting.size());
        }
        if(now-boardedAt>=400 && !waiting.isEmpty()){
            if(!collecting)message(l,waiting.size()+" 名步兵未赶到，留在原地");
            waiting.clear();
        }
        if((now-boardedAt)%4!=0)return;
        for(var it=waiting.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(!(l.getEntity(e.getKey()) instanceof FriendlySoldier soldier) ||
                !RegionSquads.eligibleForPickup(soldier,sortie.owner)){it.remove();continue;}
            DeckSpot spot=e.getValue();
            if(!spot.equals(cabin.seat(l,body,cabin.origin.getZ()-spot.base().getZ()-1)) || !free(l,body,spot)){
                spot=available(l,body,soldier);
                if(spot==null){it.remove();continue;}
                e.setValue(spot);
            }
            Vec3 step=AirLift.step(l,spot.top(body),spot.normal(body),soldier,false);
            if(step==null)continue;
            soldier.meetTransport(step,now+12);
            if(soldier.distanceToSqr(step)>2.25)continue;
            DeckSeat seat=DeckSeat.boardCabin(l,sortie.shipId,spot,soldier,step);
            if(seat!=null){riders.put(e.getKey(),seat);remaining.remove(e.getKey());it.remove();}
        }
    }
    private void onGround(ServerLevel l,Object body,boolean inside,boolean occupied,ServerPlayer owner,long now){
        if(!notified){
            notified=true;
            if(!departed)message(l,collecting?"CH-53 正在接人":"CH-53 已落稳，从侧门走入机舱即可");
            if(departed){
                unloading=true;released=now;
                if(!cabin.ropeStop && !announced){
                    message(l,"CH-53 已落稳，可自由下机");announced=true;
                }
            }
        }
        if(departed){
            if(unloading && cabin.ropeStop && !lower(l,body,now))return;
            if(!riders.isEmpty()){
                outsideTicks=0;
                if(now-released>160 && !exiting() && !playerOnLine)failedStop(l,body,now);
                return;
            }
            unloading=false;
            if(occupied){outsideTicks=0;return;}
            // A missing rider for a single tick (seat transfer/chunk transition) isn't an empty cabin.
            if(++outsideTicks<20)return;
            stow(l,body);
            departed=false;resetBoarding();
            if(!remaining.isEmpty()){pickup(l,now);return;}
            drop=null;
            if(!next(l,now)){
                finished=true;
                if(cabin.ropeStop){
                    // End at a normal hover, not an active landing lease above the rope site.
                    goal=pad.flat();pad=null;moving=true;id++;
                }
            }
            return;
        }
        if(!collecting){
            if(!inside){
                insideTicks=0;
                if(boardedAt>=0 && ++outsideTicks>=10){
                    resetBoarding();unloading=!riders.isEmpty();departed=unloading;released=now;
                }
                return;
            }
            finished=false;
            outsideTicks=0;
            if(++insideTicks<10)return;
        }
        boardInfantry(l,body,owner,now);
        if(!waiting.isEmpty() || riders.values().stream().anyMatch(seat->!seat.seated()))return;
        if(collecting && riders.isEmpty() && !occupied){
            if(remaining.isEmpty()){
                collecting=false;resetBoarding();
                if(!next(l,now))finished=true;
            }else if(now-boardedAt>100){
                // Retry from another position if this door is obstructed.
                retry(l,body,now);
            }
            return;
        }
        if(collecting && singleLift){
            int split=FriendGroup.splitPassengers(l,sortie.owner,riders.keySet());
            if(!remaining.isEmpty())message(l,"CH-53 留下 "+remaining.size()+" 人"+(split>0?" · 已另编小队":""));
            remaining.clear();singleLift=false;
            RegionOrders.get(l).urgent=true;
        }
        resetBoarding();departed=true;collecting=false;
        if(drop!=null){destination(drop.x,drop.z,now);return;}
        if(next(l,now))return;
        hover=true;pad=pad.add(new TacV(0,18,0));id++;
        message(l,"CH-53 起飞悬停 · 按 U 指定卸载点");
    }
    private boolean exiting(){
        return riders.values().stream().anyMatch(s->s.onLine() || s.descending());
    }
    private boolean lower(ServerLevel l,Object body,long now){
        if(!ropes){
            CabinRopes.deploy(l,body,cabin.origin,true);
            ropes=true;deployedAt=now;
            Arrays.fill(nextLane,now);
        }
        if(now-deployedAt<12)return false;
        // A deployed block flag is not evidence that a usable rope reaches the ground.
        boolean valid=false;
        for(int lane=0;lane<2;lane++){
            var line=CabinRopes.line(l,body,CabinRopes.anchor(cabin.origin,lane));
            if(CabinRopes.feet(l,line,null)!=null)valid=true;
        }
        if(!valid){
            if(exiting() || playerOnLine)return false;
            if(now-released>=60)failedStop(l,body,now);
            return false;
        }
        ropeReady=true;
        if(!announced){message(l,"CH-53 绳降通道就绪，可自行下机");announced=true;}
        for(DeckSeat seat:riders.values()){
            if(seat.onLine() || seat.descending() || !(seat.getFirstPassenger() instanceof LivingEntity s))continue;
            int lane=seat.lane(cabin.origin);
            for(int attempt=0;attempt<2;attempt++,lane=1-lane){
                BlockPos anchor=CabinRopes.anchor(cabin.origin,lane);
                if(CabinRopes.feet(l,CabinRopes.line(l,body,anchor),s)==null)continue;
                long start=Math.max(now,nextLane[lane]);
                seat.rappel(anchor,start);
                nextLane[lane]=start+24;
                break;
            }
        }
        return true;
    }
    private void failedStop(ServerLevel l,Object body,long now){
        if(cabin.ropeStop){
            ropeFailed=true;
            message(l,"CH-53 绳降不通，改找可降落的空地");
        }
        retry(l,body,now);
    }
    private void stow(ServerLevel l,Object ship){
        if(ropes && ship!=null)CabinRopes.deploy(l,ship,cabin.origin,false);
        ropes=ropeReady=false;
    }
    private void retry(ServerLevel l,Object ship,long now){
        stow(l,ship);resetBoarding();
        unloading=notified=false;pad=null;search=now;id++;
    }
    public void close(ServerLevel l,HeliPilot p){
        stow(l,VsPhysics.loadedShipById(l,sortie.shipId));
        window.begin();window.finish(l);
        riders.values().forEach(DeckSeat::release);
        riders.clear();p.occupied(false);p.assign(null);p.taxi=null;
    }
    private void keepPassengers(ServerLevel l,long now){
        if(remaining.isEmpty())return;
        int tickets=0;
        for(var it=remaining.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            Vec3 at=entry.getValue();
            if(l.getEntity(entry.getKey()) instanceof FriendlySoldier soldier){
                if(!RegionSquads.eligibleForPickup(soldier,sortie.owner)){it.remove();continue;}
                if(!waiting.containsKey(entry.getKey()))soldier.meetTransport(soldier.position(),now+12);
            }else if(CampaignChunks.loaded(l,BlockPos.containing(at)) && now-started>100){
                it.remove();continue;
            }
            if(tickets++<16)window.request(l,at.x,at.z);
        }
    }
    public void tick(ServerLevel l,Object ship,HeliPilot p){
        long now=l.getGameTime();
        int previous=riders.size();
        riders.entrySet().removeIf(e->!e.getValue().isAlive() || !e.getValue().isVehicle());
        if(departed && (now%10==0 || previous!=riders.size())){
            // Reconcile runtime seat references before deciding whether to leave this stop.
            CabinRopes.reconcile(l,ship,sortie.shipId,riders);
        }
        if(riders.size()!=previous && unloading)released=now;
        if(cabin.origin==null){
            BlockPos flight=TaovAirFlightBridge.flightBlock(l,ship);
            if(flight==null)return;
            cabin.origin=flight.north(5);
        }
        Vec3 pos=VsPhysics.worldPos(ship);
        if(pos==null)return;
        ServerPlayer owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner!=null && owner.serverLevel()!=l)owner=null;
        boolean inside=cabin.inCabin(ship,owner,true);
        boolean occupied=false;playerOnLine=false;
        for(ServerPlayer player:l.players()){
            if(player.position().distanceToSqr(pos)>3600)continue;
            if(ropes && CabinRopes.descending(l,ship,cabin.origin,player))playerOnLine=true;
            occupied|=playerOnLine || cabin.inCabin(ship,player,false);
        }
        if(now>=sortie.untilTick && !committed() && !occupied){close(l,p);return;}
        if(now%5==0){
            window.begin();
            TacV here=new TacV(pos.x,0,pos.z),to=(pad==null?goal:pad).sub(here).flat();
            for(int d=0;d<=96;d+=32){
                TacV q=here.add(to.unit().scale(Math.min(to.len(),d)));
                window.request(l,q.x,q.z);if(d>=to.len())break;
            }
            keepPassengers(l,now);
            if(pad!=null && !notified && !moving && !hover && Math.hypot(pos.x-pad.x,pos.z-pad.z)<9){
                Vec3 deck=VsPhysics.pointToWorld(ship,Vec3.atBottomCenterOf(cabin.origin),false);
                if(deck!=null && !cabin.tailClear(l,ship,pos,(int)Math.floor(pad.x),(int)Math.floor(pad.z),pad.y+deck.y-pos.y))
                    retry(l,ship,now);
            }
            if(!moving && pad==null && now>=search && (checking>=0 || goal.sub(here).flat().len()<85)){
                if(checking<0)checking=now;
                expanded=now-checking>=600;
                pad=cabin.findStop(l,ship,goal,departed && !ropeFailed,window,now);
                search=now+5;
                if(pad!=null){id++;chosen=lastProgress=now;closest=Double.POSITIVE_INFINITY;}
            }
            window.finish(l);
        }
        p.assign(new HeliOrder(id,pad==null?goal:pad,moving?"转移":"接送",0,1,0,pad==null?Double.NaN:pad.y,26,now+35));
        boolean down=!hover && pad!=null && p.settled(id);
        if(moving && p.settled(id)){
            if(!next(l,now))finished=true;
        }else if(down){
            lastProgress=now;
            onGround(l,ship,inside,occupied,owner,now);
        }
        else if(!hover && pad!=null && !finished && !exiting() && !playerOnLine){
            double error=Math.hypot(Math.hypot(pos.x-pad.x,pos.z-pad.z),pos.y-pad.y);
            if(error+1<closest){closest=error;lastProgress=now;}
            if(now-lastProgress>200 && (!notified || unloading || collecting)){
                if(unloading)failedStop(l,ship,now);else retry(l,ship,now);
            }else if(!notified && now-chosen>500 && error<12)retry(l,ship,now);
        }
        for(var seat:riders.values()){
            if(unloading && down && !cabin.ropeStop || seat.descending())seat.release();else seat.renew();
        }
        p.occupied(inside || departed || !riders.isEmpty());
    }
    private void message(ServerLevel l,String text){
        var owner=l.getServer().getPlayerList().getPlayer(sortie.owner);
        if(owner!=null)owner.displayClientMessage(Component.literal(text),false);
    }
}
