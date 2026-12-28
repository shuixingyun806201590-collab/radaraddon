package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.company.tech.*;
import com.yourname.radaraddon.logistics.lift.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** The manifest holds one reserved transport plus either a commodity or one uniquely identified unit. */
final class DispatchRoutes {
    static SupplyUnit idle(SupplyPost source,String model,SupplyUnit cargo){
        for(var vehicle:source.pool.values())
            if(vehicle!=cargo&&vehicle.parked()&&!vehicle.mercenary&&model.equals(vehicle.model))return vehicle;
        return null;
    }
    private static boolean unload(SupplyPost p,FreightOrder order){
        if(order.unit!=null){
            if(p.sea()&&!carrierAllows(order.unit.model,p.barracks!=null))return false;
            if(p.pool.size()>=MAX_UNITS||p.field&&p.count(order.unit.type())>=cap(order.unit.type()))return false;
            p.pool.put(order.unit.id,order.unit);order.unit=null;
        }else if(order.amount>0){
            if(!p.add(order.item,order.amount))return false;
            order.amount=0;
        }
        return true;
    }
    static String transfer(ServerLevel l,SupplyBook book,SupplyPost from,String key,int count){
        if(key==null||key.length()>200||count<1||count>256)return "请输入有效数量";
        String[] params=key.split("\\|",-1);
        if(params.length==0||params.length>3)return "请重新选择运输目的地";
        var dest=book.owned(from.owner,params[0]);
        String cargo=params.length<2?FUEL:SupplyRules.cargo(params[1]);
        String mode=params.length<3?"auto":params[2];
        return send(l,book,from,dest,cargo,count,mode);
    }
    static String send(ServerLevel l,SupplyBook book,SupplyPost from,SupplyPost to,String key,int count,String mode){
        if(!from.rearReady()||!from.online()||to==null||to==from||!from.owner.equals(to.owner)||!to.online())return "收发基地未就绪";
        if((from.sea()||to.sea())&&!"auto".equals(mode)&&!"heli".equals(mode))return "航母仅支持自动交接或直升机调拨";
        Vec3 a=from.world(l),b=to.world(l);if(a==null||b==null)return "航母位置暂不可用";
        FreightOrder order;
        SupplyUnit unit=Supplies.find(from,key);
        boolean troops=unit!=null&&unit.type()!=2;
        if(from.sea()&&!PostSites.carrierReady(l,from,troops)||to.sea()&&!PostSites.carrierReady(l,to,troops))
            return troops?"请确认同舰军营与甲板在线":"航母或甲板暂不可用";
        if(unit==null){
            if(count<1||from.get(key)<count||to.free(key)<count)return "发货库存或目标仓位不足";
        }else if(count!=1||!unit.parked()||!book.room(to,unit.model,1))return "单位未入库或目标编制已满";
        boolean direct=direct(from.sea(),to.sea(),a.distanceToSqr(b))&&!to.field;
        boolean walk="walk".equals(mode);
        long[] path=new long[0];SupplyUnit carrier=null;
        if(!direct){
            if(book.jobs.size()>=MAX_JOBS)return "在途任务已满";
            if(walk){
                if(unit==null||unit.type()!=0||!to.field||from.sea())return "只有步兵班组可徒步前往前线";
            }else{
                boolean auto="auto".equals(mode);
                if((auto||mode.equals("truck"))&&!from.sea()&&!to.sea()){
                    carrier=idle(from,"truck",unit);
                    if(carrier!=null){
                        path=LogisticRoads.route(l,from.barracks,to.field?to.core:to.barracks,to.field);
                        if(path.length==0)carrier=null;
                    }
                }
                if(carrier==null&&(auto||mode.equals("heli"))&&from.airfield()&&to.airfield())carrier=idle(from,"ch53",unit);
                if(carrier==null&&(auto||mode.equals("plane"))&&!to.field&&!from.sea()&&!to.sea()
                    &&from.airfield()&&to.airfield())carrier=idle(from,"il76",unit);
                if(carrier==null)return "运力不足、公路断联或机场未划区";
                mode=carrier.model;
            }
        }
        order=new FreightOrder(UUID.randomUUID(),from.owner,from.id,to.id,mode,a);
        order.carrier=carrier;order.path=path;order.unit=unit;
        if(unit==null){order.item=key;order.amount=count;}
        if(walk&&!direct&&!LogisticsRoster.start(l,unit.roster,unit.id,from.owner,unit.model,from.point(0),to.point(0)))
            return "步兵暂时无法出发";
        if(direct&&!unload(to,order))return "目标基地无法接收";
        if(unit!=null)from.pool.remove(unit.id);else from.pay(Map.of(key,count));
        if(!direct){
            if(carrier!=null)from.pool.remove(carrier.id);
            book.jobs.put(order.id,order);
        }
        book.setDirty();return "";
    }
    static void restock(ServerLevel l,SupplyBook b,SupplyPost f){
        if(!f.online()||!f.field||f.threshold<=0)return;
        // A stranded road column retains its cargo. Permit one emergency flight
        // until access is restored, never stack orders behind a disabled aircraft.
        var inbound=new HashSet<String>();
        for(var job:b.jobs.values()){
            if(!job.to.equals(f.id)||job.returning)continue;
            if(!job.broken||!job.mode.equals("truck"))return;
            inbound.add(job.item);
        }
        var demand=new LinkedHashMap<String,Integer>();
        for(var u:f.pool.values())if(u.state.equals("WAIT_STOCK")){
            var owed=u.roster.getCompound("returnCost");
            for(var item:owed.getAllKeys())demand.merge(item,owed.getInt(item),Integer::sum);
        }
        var sources=new ArrayList<SupplyPost>();
        for(var p:b.posts.values())if(p.rearReady()&&p.owner.equals(f.owner)&&p.world(l)!=null)sources.add(p);
        Vec3 goal=f.world(l);
        sources.sort(Comparator.comparingDouble(s->s.world(l).distanceToSqr(goal)));
        for(var p:sources){
            var keys=new LinkedHashSet<>(demand.keySet());
            keys.add(FUEL);keys.add(MATERIALS);keys.addAll(p.stock.keySet());
            for(String item:keys){
                int have=f.get(item);
                int need=demand.getOrDefault(item,0);
                int count=shipment(item,have,p.get(item),f.threshold,need);
                if(count<=0)continue;
                if(!inbound.isEmpty()){
                    // Only fly emergency cargo around an existing cut. The stranded
                    // truck keeps its cargo until the road reopens.
                    if(!p.airfield()||idle(p,"ch53",null)==null)break;
                    if(inbound.contains(item)&&have>=need&&have>0)continue;
                }
                if(send(l,b,p,f,item,count,inbound.isEmpty()?"auto":"heli").isEmpty())return;
            }
        }
    }
    static void replenish(ServerLevel l,SupplyBook b,SupplyPost p){
        if(!p.auto||!p.rearReady()||p.deficits.isEmpty())return;
        if(p.sea()&&!PostSites.carrierReady(l,p,false))return;
        for(String model:List.copyOf(p.deficits.keySet())){
            if(!b.room(p,model,1))continue;
            var data=WorldTechSavedData.get(l.getServer());
            String recipeId="unit_"+model;
            if(!WorldTechOps.recipeUnlocked(data,recipeId))continue;
            var recipe=TechCatalog.recipe(data,recipeId);
            if(recipe==null||!model.equals(HeavyRecipes.unitKey(recipeId)))continue;
            var cost=new HashMap<String,Integer>();
            for(var input:recipe.inputs())cost.merge(input.itemId(),input.count(),Integer::sum);
            if(cost.isEmpty()||!p.pay(cost))continue;
            var unit=new SupplyUnit(model,false);
            unit.state="REARM";unit.ready(l.getGameTime()+20L*recipe.seconds(),20*recipe.seconds());
            p.pool.put(unit.id,unit);p.deficits.computeIfPresent(model,(k,v)->v<=1?null:v-1);b.setDirty();
        }
    }
    static boolean dock(SupplyPost home,FreightOrder order){
        if(!order.returning||!order.arrived||!home.id.equals(order.from)||!home.owner.equals(order.owner)
                ||!home.online()||order.carrier==null||home.pool.containsKey(order.carrier.id)
                ||order.unit!=null&&(home.pool.containsKey(order.unit.id)||order.unit.id.equals(order.carrier.id))
                ||home.pool.size()+1+(order.unit==null?0:1)>MAX_UNITS)return false;
        if(!unload(home,order))return false;
        home.pool.put(order.carrier.id,order.carrier);
        return true;
    }
    static void recall(FreightOrder order,boolean truck){
        if(order.returning)return;
        order.returning=true;
        order.road.reset();
        if(truck)order.index=Math.max(0,order.index-1);
        // A reservation that never left its origin can wait for warehouse space there.
        if(!order.motion.contains("deckY"))order.arrived=true;
        else order.motion.putBoolean("redirectHome",true);
    }
    static void tick(ServerLevel l,SupplyBook b){
        if(!b.jobs.isEmpty())b.setDirty();
        java.util.function.LongPredicate passable=point->LogisticRoads.passable(l,point);
        for(var it=b.jobs.values().iterator();it.hasNext();){
            FreightOrder o=it.next();
            if(o.rescue!=null){
                if(RecoveryFlight.tick(l,b,o))it.remove();
                continue;
            }
            SupplyPost src=b.posts.get(o.from),dst=b.posts.get(o.to);
            boolean walk=o.mode.equals("walk"),truck=o.mode.equals("truck");
            if(!walk&&(src==null||!src.owner.equals(o.owner)||o.carrier==null||truck&&o.path.length==0)){
                FreightLift.remove(l,o.leg);
                it.remove();b.loss(o.owner,o.position,l.getGameTime(),o.mode,o.from);continue;
            }
            if(walk){
                if(l.getGameTime()%20!=0)continue;
                if(dst==null||!dst.online()){if(Supplies.cancelMarch(l,b,o))it.remove();continue;}
                Vec3 camp=dst.point(0);
                String state=LogisticsRoster.tick(l,o.unit.roster,camp);
                o.position=LogisticsRoster.position(o.unit.roster);
                if("LOST".equals(state)){it.remove();b.loss(o.owner,o.position,l.getGameTime(),"walk",o.from);}
                else if("RETRY".equals(state)){
                    if(src!=null)src.pool.put(o.unit.id,o.unit);else dst.pool.put(o.unit.id,o.unit);
                    it.remove();
                }
                else if("ARRIVED".equals(state)&&LogisticsRoster.park(l,o.unit.roster,camp)&&unload(dst,o))it.remove();
                b.setDirty();continue;
            }
            if(!o.returning&&(dst==null||dst.hp<=0||!dst.owner.equals(o.owner)))recall(o,truck);
            if(o.arrived){
                if(dock(src,o))it.remove();
                else o.broken=true;
                continue;
            }
            int direction=o.returning?-1:1;
            boolean offline=!src.online()||!truck&&!src.airfield()
                    ||!o.returning&&(!dst.online()||!truck&&!dst.airfield());
            o.broken=offline||truck&&!o.road.open(o.path,o.index,o.returning,l.getGameTime(),passable);
            if(offline&&!o.motion.contains("deckY"))continue;
            boolean last=!truck||o.index==(o.returning?0:o.path.length-1);
            Vec3 start=truck?road(o,o.returning?o.path.length-1:0):offline?o.position:
                    o.returning?(dst!=null&&dst.airfield()?dst.pad():o.position):src.pad();
            Vec3 goal=truck?road(o,o.index):offline?o.position:(o.returning?src:dst).pad();
            var kind=truck?FreightKind.TRUCK:o.mode.equals("ch53")?FreightKind.HELICOPTER:FreightKind.PLANE;
            var step=FreightLift.tick(l,o.leg,o.owner,kind,o.motion,start,goal,last,o.broken?0:truck?.45:o.mode.equals("ch53")?1.35:2.9);
            if(o.motion.contains("deckY"))o.position=step.position();
            if(o.motion.getBoolean("waitingForDock"))o.broken=true;
            if(step.destroyed()){
                b.loss(o.owner,o.position,l.getGameTime(),o.mode,src.id);src.deficits.merge(o.mode,1,Integer::sum);it.remove();continue;
            }
            if(!truck&&!o.broken&&!step.reached()&&!step.physical()&&o.motion.getFloat("structureHp")>0&&l.getGameTime()>=o.nextThreat){
                o.nextThreat=l.getGameTime()+100;
                int risk=LogisticRoads.threat(l,o.position);
                if(risk>0&&l.random.nextInt(1000)<risk*5){o.motion.putFloat("structureHp",0);b.setDirty();}
            }
            if(!step.reached()||o.broken)continue;
            if(!last){o.index+=direction;continue;}
            if(o.returning){
                o.arrived=true;
                if(dock(src,o))it.remove();
                else o.broken=true;
            }else{
                boolean delivered=(!dst.sea()||PostSites.carrierReady(l,dst,o.unit!=null&&o.unit.type()!=2))&&unload(dst,o);
                if(delivered&&!o.item.isEmpty()&&!truck&&dst.field)LogisticFront.airlift(l,o.position.x,o.position.z);
                o.returning=true;o.road.reset();var previous=o.motion;o.motion=new CompoundTag();o.leg=UUID.randomUUID();
                if(previous.contains("structureHp"))o.motion.putFloat("structureHp",previous.getFloat("structureHp"));
            }
            b.setDirty();
        }
    }
    static Vec3 road(FreightOrder o,int i){return Vec3.atBottomCenterOf(BlockPos.of(o.path[i]));}
    private DispatchRoutes(){}
}
