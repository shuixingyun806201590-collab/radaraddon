package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.ai.tac.HeliDriver;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.shipyard.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

final class Supplies {
    static String charge(ServerPlayer p,int cost){
        if(cost<=0)return "该编制暂无报价";
        var yard=ShipYardSavedData.get(p.server);
        var account=yard.profile(p.getUUID());
        if(!ChequeCurrency.pay(account,p,cost))return ChequeCurrency.shortfall(account,p,cost);
        yard.setDirty();return "";
    }
    static int remaining(ServerLevel level,SupplyPost post,boolean vehicle){
        int seconds=vehicle?VEHICLE_SECONDS:INFANTRY_SECONDS;
        long due=vehicle?post.nextOffer:post.nextInfantry;
        long left=FastCd.get(level).millisDeadline(due,seconds*1000L)-System.currentTimeMillis();
        return (int)Math.min(seconds,Math.max(0,(left+999)/1000));
    }
    static void hired(SupplyPost p,boolean vehicle,long now){
        if(vehicle){p.nextOffer=now+VEHICLE_SECONDS*1000L;p.cycle++;}
        else {p.nextInfantry=now+INFANTRY_SECONDS*1000L;p.infantryCycle++;}
    }
    static String hire(ServerPlayer player,SupplyBook book,SupplyPost p,boolean vehicle){
        if(!PostSites.groundReady(player.serverLevel(),p))return "请确认军营或前线基地在线";
        if(remaining(player.serverLevel(),p,vehicle)>0)return "该类编制仍在招募冷却中";
        String model=vehicle?p.offer():"infantry";
        if(!book.room(p,model,1))return "没有空闲指挥位";
        String error=charge(player,price(model));
        if(!error.isEmpty())return error;
        SupplyUnit u=new SupplyUnit(model,true);
        if(!vehicle)u.roster.putInt("squadLot",p.squadLot());
        p.pool.put(u.id,u);
        hired(p,vehicle,System.currentTimeMillis());
        book.setDirty();return "";
    }
    static String buy(ServerPlayer player,SupplyBook book,SupplyPost p,String model){
        if(p.sea()&&(!carrierAllows(model)||!PostSites.liftReady(player.serverLevel(),p)))return "航母只可补购运输直升机，请确认甲板在线";
        if(!p.rearReady()||!book.room(p,model,1))return "请在合法后方基地补购可用运力";
        String error=charge(player,price(model));
        if(!error.isEmpty())return error;
        var u=new SupplyUnit(model,false);p.pool.put(u.id,u);
        p.deficits.computeIfPresent(model,(k,v)->v<=1?null:v-1);
        book.setDirty();return "";
    }
    static SupplyUnit find(SupplyPost p,String key){
        if(key==null)return null;
        try{return p.pool.get(UUID.fromString(key));}catch(IllegalArgumentException bad){return null;}
    }
    static String order(ServerPlayer player,SupplyBook b,SupplyPost p,String action,String key){
        SupplyUnit u=find(p,key);
        if(!p.online()||u==null)return "该编制当前不可用";
        ServerLevel l=player.serverLevel();
        if("force_recall".equals(action))return FootRecovery.force(player,b,p,u);
        Vec3 from=p.world(l,p.point(u.type()));
        if(from==null||!Double.isFinite(from.lengthSqr()))return "基地坐标不可用";
        if(action.equals("fill")){
            if(!u.parked()||u.mercenary||p.sea()||u.model.equals("il76"))return "只可调拨已入库的陆地常规编制";
            int town=LogisticRoads.town(l,from.x,from.z);
            if(!LogisticFront.assign(l,town,strength(u.type())))return "附近无可接收兵力的已占领战区";
            p.pool.remove(u.id);
        }else if(action.equals("deploy")){
            if(!u.parked()||u.model.equals("il76"))return "该编制正在执行任务或专用于物流";
            if(p.sea()&&u.type()!=2)return SeaLanding.manual(player,b,p,key);
            Vec3 target=u.target.equals(Vec3.ZERO)?from.add(player.getLookAngle().multiply(1,0,1).normalize().scale(36)):u.target;
            if(!launch(l,p,u,from,target))return "未找到安全出营点，或缺少同网电台";
        }else if(action.equals("recall")||action.equals("service")){
            if(u.type()==2&&action.equals("recall")&&!u.stay&&
                    (u.state.equals("REARM")||u.state.equals("WAIT_STOCK"))){
                // Cancel automatic redeployment without waiving an outstanding bill or cooldown.
                u.stay=true;b.setDirty();return "";
            }
            if(!u.state.equals("ACTIVE"))return "该单位尚未出营或正在整备";
            if(u.type()==0)return FootRecovery.begin(player,b,p,u,action.equals("service"));
            if(p.sea() && u.type()!=2 && SeaLanding.deployed(u.roster)){
                Vec3 beach=SeaLanding.pickup(p,u);
                if(!player.getUUID().equals(p.owner)||beach==null||!PostSites.groundReady(l,p)
                        ||!LogisticsRoster.recall(l,u.roster,beach))return "请确认原航母军营和滩头集合点可用";
                // Never relaunch a ground unit onto a moving runway. Only the next legal wave may reissue it.
                u.stay=true;u.state="RECALL";b.setDirty();return "";
            }
            if(u.type()==2){
                if(!p.airfield())return "无合法停机坪";
                Vec3 at=airPosition(l,p,u);
                if(!AirSupportOps.requestReturn(l,p.owner,u.id,p.id))return "请先在战术地图指令航空器返回机场";
                clearAirPayment(u);
                if(at!=null&&Double.isFinite(at.lengthSqr()))u.target=at;
            }else{
                Vec3 last=LogisticsRoster.position(u.roster);
                if(last==null||!player.getUUID().equals(p.owner)||!u.roster.hasUUID("owner")
                        ||!p.owner.equals(u.roster.getUUID("owner")))return "无法确认单位归属与位置";
                var destination=b.nearestGround(p.owner,u,last,p,null,true);
                if(!p.sea()&&p.barracks!=null&&(destination==null||last.distanceToSqr(from)<=last.distanceToSqr(destination.point(1))))destination=p;
                if(destination==null||!LogisticsRoster.recall(l,u.roster,destination.point(u.type())))return "附近没有可接收该编制的基地";
                u.target=last;
                if(destination!=p){
                    p.pool.remove(u.id);
                    destination.pool.put(u.id,u);
                }
            }
            u.stay=!action.equals("service");u.state="RECALL";
        }else return "未知指令";
        b.setDirty();return "";
    }
    static String move(ServerPlayer player,SupplyBook book,SupplyPost p,String key){
        String[] parts=key.split("\\|",-1);
        if(parts.length!=3)return "请选择目标坐标";
        var u=find(p,parts[0]);var l=player.serverLevel();
        if(u==null||!p.online()||"il76".equals(u.model))return "当前编制不可调动";
        if(p.sea()&&u.parked()&&u.type()!=2)return SeaLanding.manual(player,book,p,key);
        int x,z;
        try{x=Integer.parseInt(parts[1]);z=Integer.parseInt(parts[2]);}
        catch(NumberFormatException ex){return "目标坐标无效";}
        var at=new net.minecraft.core.BlockPos(x,0,z);
        if(!l.getWorldBorder().isWithinBounds(at)||!l.hasChunkAt(at)||VsPhysics.isShipyardBlock(l,at))return "目标区域未加载或越界";
        var goal=new Vec3(x+.5,l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),z+.5);
        if(u.parked()){
            var from=p.world(l,p.point(u.type()));
            if(from==null||!launch(l,p,u,from,goal))return "出营点或目标不可用";
        }else{
            if(!"ACTIVE".equals(u.state)||u.type()==2)return "仅可移动已出战的地面单位";
            if(!u.roster.hasUUID("owner")||!p.owner.equals(u.roster.getUUID("owner"))
                    ||!LogisticsRoster.recall(l,u.roster,goal))return "编制无法接收命令";
            u.target=goal;
        }
        book.setDirty();return "";
    }
    static boolean launch(ServerLevel l,SupplyPost p,SupplyUnit u,Vec3 from,Vec3 target){
        if(u.type()==2){
            var player=l.getServer().getPlayerList().getPlayer(p.owner);
            if(!p.airfield()||player==null||p.sea()&&(!carrierAllows(u.model)||!PostSites.carrierReady(l,p,false)))return false;
            var radio=RadioNetOps.findNear(player);
            if(radio==null||radio.iff<=0)return false;
            long sortie=AirSupportOps.launch(l,p.owner,u.id,u.model,from,target,radio.iff);
            if(sortie<=0)return false;
            bindFlight(l,p,u,sortie);
        }else if(!PostSites.groundReady(l,p)||!LogisticsRoster.start(l,u.roster,u.id,p.owner,u.model,from,target))return false;
        RadioInfantry.launched(u);
        u.target=target;u.state="ACTIVE";return true;
    }
    static void bindFlight(ServerLevel l,SupplyPost p,SupplyUnit u,long sortie){
        AirSlot.clear(u);
        u.roster.putLong("sortie",sortie);
        u.roster.putLong("airHull",AirSupportOps.hull(l,p.owner,u.id));
        u.roster.remove("lastReceipt");u.roster.remove("handoff");
        clearAirPayment(u);
        u.roster.remove("absent");
        u.readyAt=0;
    }
    static Vec3 airPosition(ServerLevel l,SupplyPost p,SupplyUnit u){
        long hull=AirSupportOps.hull(l,p.owner,u.id);
        Object ship=hull<=0?null:VsPhysics.shipById(l,hull);
        return ship==null?null:VsPhysics.worldPos(ship);
    }
    // A paid helicopter can change hull during repair. Bind the receipt to the
    // persistent unit and its receiving base instead of the disposable ship id.
    static void clearAirPayment(SupplyUnit u){
        u.roster.remove("paidBase");u.roster.remove("paidUntil");
    }
    static boolean airPending(SupplyUnit u,UUID base){
        return u!=null&&u.type()==2&&u.state.equals("RECALL")&&u.roster.getLong("paidUntil")>0
            &&u.roster.hasUUID("paidBase")&&u.roster.getUUID("paidBase").equals(base);
    }
    static void airPaid(SupplyUnit u,UUID base,long until){
        if(u==null||u.type()!=2||!u.state.equals("RECALL")||base==null||until<=0||airPending(u,base))return;
        u.roster.putUUID("paidBase",base);u.roster.putLong("paidUntil",until);
    }
    static void airDenied(SupplyUnit u){
        if(u==null||u.type()!=2||!u.state.equals("RECALL"))return;
        clearAirPayment(u);
        u.state="ACTIVE";u.stay=true;u.readyAt=0;
    }
    // Fixed-wing aircraft and CH-53 leave the scene before their stores are
    // replenished. Only the sortie controller can report a safe departure.
    static boolean returned(ServerLevel l,UUID owner,UUID unit,UUID base,long shipId,String model,
                            Map<String,Integer> ammo,boolean repair){
        if(!PostSites.live(l)||!l.getServer().isSameThread()||owner==null||unit==null||shipId<=0
                ||!("ch53".equals(model)||"attack".equals(model)||"fighter".equals(model)))return false;
        SupplyBook book=SupplyBook.get(l);
        if(book.locked())return false;
        // The controller reports the original runway even after an in-flight diversion.
        AirSlot slot=AirReceipts.verified(l,owner,unit,shipId);
        if(slot==null)return false;
        SupplyUnit u=slot.pool().get(unit);
        if(!u.model.equals(model)||!slot.accepts(book,u,base))return false;
        var cost=kit(ammo,1,repair);
        if(cost==null||!recordDeparture(u,slot.id(),cost))return false;
        book.setDirty();return true;
    }
    static boolean recordDeparture(SupplyUnit u,UUID base,Map<String,Integer> cost){
        if(!("ch53".equals(u.model)||"attack".equals(u.model)||"fighter".equals(u.model))
                ||base==null||cost.getOrDefault(FUEL,0)!=1||
                !u.state.equals("RECALL")&&!u.state.equals("ACTIVE"))return false;
        if(u.state.equals("ACTIVE"))u.stay=true; // Automatic RTB, not a player-requested turnaround.
        var debt=new CompoundTag();
        cost.forEach(debt::putInt);
        clearAirPayment(u);
        u.roster.remove("absent");
        u.roster.putUUID("returnBase",base);u.roster.put("returnCost",debt);
        u.state="WAIT_STOCK";u.readyAt=0;
        return true;
    }
    static boolean settleDeparture(SupplyPost p,SupplyUnit u,long now){
        if(p.pool.get(u.id)!=u||!u.state.equals("WAIT_STOCK")||u.type()!=2||!u.roster.hasUUID("returnBase")
                ||!p.id.equals(u.roster.getUUID("returnBase")))return false;
        var debt=u.roster.getCompound("returnCost");
        boolean prepaid=u.roster.getBoolean("returnPrepaid");
        if(debt.isEmpty()||debt.getInt(FUEL)!=(prepaid?0:1))return false;
        var cost=new TreeMap<String,Integer>();
        for(String key:debt.getAllKeys())cost.put(key,debt.getInt(key));
        if(!p.pay(cost))return false;
        u.roster.remove("returnCost");u.roster.remove("returnBase");
        u.roster.remove("returnPrepaid");
        u.state="REARM";u.ready(prepaid?Math.max(now,u.readyAt):now+REARM,REARM);
        return true;
    }
    static Map<String,Integer> kit(Map<String,Integer> ammo,int fuel,boolean repair){
        if(ammo==null||ammo.size()>64)return null;
        Map<String,Integer> cost=new TreeMap<>();
        for(var entry:ammo.entrySet()){
            var n=entry.getValue();
            if(!Warehouse.munition(entry.getKey())||n==null||n<0||n>STOCK)return null;
            if(n>0)cost.put(entry.getKey(),n);
        }
        if(fuel>0)cost.put(FUEL,fuel);
        if(repair)cost.put(MATERIALS,1);
        return cost;
    }
    static boolean has(SupplyPost p,Map<String,Integer> cost){
        return cost!=null&&cost.entrySet().stream().allMatch(e->p.get(e.getKey())>=e.getValue());
    }
    static void finishService(ServerLevel level,SupplyBook book,SupplyPost p,SupplyUnit u,long now){
        Vec3 point=p.world(level,p.point(u.type()));if(point==null)return;
        u.state="PARK";
        if(!u.stay&&!launch(level,p,u,point,u.target)){
            // Keep the paid return pending without another debit.
            u.state="REARM";u.ready(now+100,100);
        }
        book.setDirty();
    }
    static void upkeep(ServerLevel level,SupplyBook book,SupplyPost p){
        if(!p.online())return;
        for(var it=p.pool.values().iterator();it.hasNext();){
            SupplyUnit u=it.next();if(u.parked()||u.state.equals("AIRLIFT"))continue;
            long now=level.getGameTime();
            if(u.type()==0&&("RECALL".equals(u.state)||"WAIT_STOCK".equals(u.state))){
                if(FootRecovery.upkeep(level,book,p,u))it.remove();
                continue;
            }
            if(u.state.equals("REARM")){
                var clock=FastCd.get(level);
                long due=u.readyAt(clock);
                if(now>=due)finishService(level,book,p,u,now);
                else if(clock.enabled())book.nextServiceTick=Math.min(book.nextServiceTick,due);
                continue;
            }
            Vec3 point=p.world(level,p.point(u.type()));if(point==null)continue;
            book.setDirty();
            boolean recall=u.state.equals("RECALL");
            if(u.type()==2){
                if(u.state.equals("WAIT_STOCK")){
                    if(p.airfield())settleDeparture(p,u,now);
                    continue;
                }
                long hull=AirSupportOps.hull(level,p.owner,u.id);
                // A missing controller during logout, restart or hull replacement is not a loss report.
                if(hull<=0)continue;
                u.roster.remove("absent");
                if(!recall||!u.model.startsWith("rseji")||!AirSupportOps.airborne(level,p.owner,u.id))continue;
                var pilot=HeliDriver.pilot(hull);
                if(pilot==null)continue;
                // A rejected order or loss of its pad sends the pilot back to STATION.
                // A newly rebuilt pilot instead arrives directly in PARK on a different hull.
                if(!pilot.parked()&&!pilot.servicing(p.id)){airDenied(u);continue;}
                if(!pilot.parked()||!p.airfield()||!airPending(u,p.id))continue;
                long paid=u.roster.getLong("paidUntil");
                if(now<FastCd.deadline(level,paid,REARM))continue;
                Object ship=VsPhysics.shipById(level,hull);
                Vec3 at=ship==null?null:VsPhysics.worldPos(ship);
                if(at==null||!Double.isFinite(point.lengthSqr()+at.lengthSqr()))continue;
                if(at.distanceToSqr(point)>24*24){
                    // PARK stops following the moving deck. Only re-vector an
                    // already serviced, crew-free aircraft, never skip INBOUND.
                    AirSupportOps.requestReturn(level,p.owner,u.id,point);
                    continue;
                }
                // Crew or a moving pad may delay parking indefinitely. A paid service
                // does not expire, but damage sustained since it finished is not free.
                boolean damaged=pilot.needsRepair(ship);
                if(damaged&&p.get(MATERIALS)<1)continue;
                if(!AirSupportOps.park(level,p.owner,u.id,point))continue;
                if(damaged)p.pay(Map.of(MATERIALS,1));
                clearAirPayment(u);u.ready(paid,REARM);
            }else{
                Vec3 pickup=SeaLanding.pickup(p,u);
                if(pickup!=null)point=pickup;
                String result=LogisticsRoster.tick(level,u.roster,recall?point:null);
                if(result.equals("LOST")){
                    var at=LogisticsRoster.position(u.roster);
                    book.loss(p.owner,at==null?point:at,now,u.model,p.id);it.remove();continue;
                }
                if(result.equals("RETRY")){
                    if(!u.stay&&u.readyAt>0){u.state="REARM";u.ready(now+100,100);}
                    else u.state="PARK";
                    continue;
                }
                if(!recall){
                    // Release the ordered waypoint once reached. An ACTIVE move never parks the unit.
                    if("ARRIVED".equals(result)&&u.roster.getBoolean("recall")){
                        u.roster.remove("recall");u.roster.remove("destination");
                    }
                    continue;
                }
                if(!"ARRIVED".equals(result))continue;
                if(pickup!=null&&!PostSites.groundReady(level,p))continue;
                var cost=kit(LogisticsRoster.ammo(level,u.roster),u.type()==1?1:0,
                    u.type()==1||LogisticsRoster.damaged(level,u.roster));
                if(!has(p,cost)||!LogisticsRoster.park(level,u.roster,point,true))continue;
                p.pay(cost);u.ready(now+REARM,REARM);
            }
            u.state="REARM";
        }
        // A rescue may reserve a helicopter from this pool. Never mutate its membership during iteration.
        if(p.sea())FootRecovery.dispatch(level,book,p);
    }
    static void orphan(ServerLevel l,SupplyBook b,SupplyPost p){
        // Base loss wipes stored units, not survivors fighting outside. Reassign their command records.
        for(var u:p.pool.values()){
            if(!u.state.equals("ACTIVE")&&!u.state.equals("RECALL"))continue;
            if(u.type()==0&&!u.roster.hasUUID("lease"))continue;
            if(u.type()==0||u.type()==1){
                var at=LogisticsRoster.position(u.roster);
                if(at==null||!u.roster.hasUUID("owner")||!p.owner.equals(u.roster.getUUID("owner")))continue;
                if(!reassign(l,b,p.owner,u,at,p)){
                    if(u.state.equals("RECALL"))LogisticsRoster.recall(l,u.roster,at);
                    b.stranded.put(u.id,u);
                    b.setDirty();
                }
                continue;
            }
            AirSlot.evacuate(b,p,u);
        }
    }
    private static boolean reassign(ServerLevel level, SupplyBook book, UUID owner, SupplyUnit unit,
                                    Vec3 at, SupplyPost destroyed) {
        var candidate = book.nearestGround(owner,unit,at,null,destroyed,true);
        if (candidate == null) return false;
        if (unit.state.equals("RECALL") && !LogisticsRoster.recall(level,unit.roster,candidate.point(unit.type()))) return false;
        candidate.pool.put(unit.id,unit);
        book.setDirty();
        return true;
    }

    /** An active field command survives losing the last FOB. No parked units or
     * supplies from the destroyed installation can enter this list. */
    static void rehome(ServerLevel level, SupplyBook book) {
        for (var it=book.stranded.values().iterator(); it.hasNext();) {
            var unit = it.next();
            UUID owner = unit.roster.getUUID("owner");
            if(unit.type()==2){
                var nearest=book.posts.values().stream().filter(o->o.owner.equals(owner)&&o.airfield()
                        &&book.room(o,unit.model,1)&&o.world(level)!=null)
                    .min(Comparator.comparingDouble(o->o.world(level).distanceToSqr(unit.target))).orElse(null);
                if(nearest!=null){
                    AirSlot.adopt(nearest,unit);
                    it.remove();
                    book.setDirty();
                }
                continue;
            }
            String status = LogisticsRoster.tick(level,unit.roster,null);
            Vec3 at = LogisticsRoster.position(unit.roster);
            if ("LOST".equals(status) || "RETRY".equals(status)) {
                book.loss(owner,at == null ? unit.target : at,level.getGameTime(),unit.model);
                it.remove();
            } else if (reassign(level,book,owner,unit,at,null)) it.remove();
            book.setDirty();
        }
    }

    /** Destination disappeared while walking. Keep walking or wait in the field.
     * Returning true releases the freight record only after death or a verified park. */
    static boolean cancelMarch(ServerLevel level, SupplyBook book, FreightOrder order) {
        if (!"walk".equals(order.mode) || order.unit == null) return false;
        SupplyUnit unit = order.unit;
        Vec3 at = LogisticsRoster.position(unit.roster);
        if (at == null || unit.type()!=0 || !unit.roster.hasUUID("owner")
                || !order.owner.equals(unit.roster.getUUID("owner"))) return false;
        SupplyPost camp = book.nearestGround(order.owner,unit,at,null,null,true);
        if (camp == null) camp = book.nearestGround(order.owner,unit,at,null,null,false);
        Vec3 point = camp == null ? at : camp.point(0);
        if (!order.broken || camp != null) LogisticsRoster.recall(level,unit.roster,point);
        order.broken = camp == null;
        String phase = LogisticsRoster.tick(level,unit.roster,camp == null ? null : point);
        order.position = LogisticsRoster.position(unit.roster);
        book.setDirty();
        if ("LOST".equals(phase)) {
            book.loss(order.owner,order.position,level.getGameTime(),order.mode,order.from);
            return true;
        }
        if (camp == null || !"ARRIVED".equals(phase) || !LogisticsRoster.park(level,unit.roster,point)) return false;
        camp.pool.put(unit.id,unit);
        order.unit = null;
        return true;
    }
    private Supplies(){}
}
