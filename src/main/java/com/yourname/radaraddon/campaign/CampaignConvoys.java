package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.ground.*;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Bounded explicit test director. No natural spawn and no scanning of terrain outside prepared chunks. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignConvoys {
    static final double NEAR=3500,FAR=4500;
    static final long QUIET=5*60*20;
    private CampaignConvoys(){}
    @SubscribeEvent public static void register(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("campaign").requires(s->s.hasPermission(2)).then(Commands.literal("convoy")
            .then(Commands.literal("spawn").executes(c->spawn(c.getSource())))
            .then(Commands.literal("status").executes(c->status(c.getSource())))));
    }
    static int spawn(CommandSourceStack source){
        ServerLevel l=source.getLevel();
        if(!VsPhysics.isLiveLevel(l)||l.dimension()!=Level.OVERWORLD||!CampaignRuntime.enabled(l)){
            source.sendFailure(Component.literal("请先启用主世界战区"));return 0;
        }
        var data=CampaignConvoyData.get(l);var d=CampaignSavedData.get(l);
        if(data.readOnly()){source.sendFailure(Component.literal("车队存档版本较新，保留原记录并停止生成"));return 0;}
        data.convoys.removeIf(c->c.alive()==0&&c.vehicles.stream().allMatch(v->v.unit.shipId==0));
        if(data.convoys.size()>=2){source.sendFailure(Component.literal("测试车队上限2支；幸存车队不会因重复指令被替换"));return 0;}
        CampaignConvoy c=new CampaignConvoy();
        int start=chooseRoute(l,d,c);
        if(start<0){source.sendFailure(Component.literal("暂无可用公路，请查看 /campaign roads status"));return 0;}
        for(int rank=0;rank<3;rank++){
            int sample=start-rank*CampaignConvoyRules.GAP;CampaignUnit u=new CampaignUnit(java.util.UUID.randomUUID(),d.allocate(),0,0,CampaignKind.TRUCK,c.point(sample));
            u.blueprint="radaraddon:truck";u.task="CONVOY";u.ammo=0;u.decoys=0;u.radiating=false;
            c.vehicles.add(new CampaignConvoyVehicle(u,sample));
        }
        data.convoys.add(c);for(var v:c.vehicles)focus(l,c,v);data.setDirty();d.setDirty();Vec3 at=c.point(start);
        source.sendSuccess(()->Component.literal("已建立3辆卡车的公路车队，地图已标注："+Math.round(at.x)+", "+Math.round(at.z)+"。靠近后自动准备公路并实体化；/campaign convoy status 查看状态。"),false);return 1;
    }
    // Prefer a continuous finished window even when the far end of the road is unfinished.
    // Existing convoys may rebind only before the very first materialization.
    static int chooseRoute(ServerLevel l,CampaignSavedData d,CampaignConvoy c){
        var roads=CampaignRoadData.get(l);
        RoadLine selected=null;
        int best=4,start=-1;
        for(int z=0;z<d.zoneCount();z++){
            RoadGraph graph=roads.graphs[z];
            if(graph==null||!roads.build[z]||CampaignRoads.undoing(z))continue;
            for(RoadEdge e:graph.edges){
                if(!e.usable()||e.state==RoadEdge.FERRY||e.blockedSections>0)continue;
                if(!RoadVerifier.started(e)&&(!CampaignRoadVerify.settled(d,e.a)||!CampaignRoadVerify.settled(d,e.b)))continue;
                RoadLine line=CampaignRoads.builder(z).line(e);
                if(line.n<256||line.n>65536)continue;
                int window=CampaignConvoyRules.readyStart(e.done,line.n);
                int grade=window>=0?0:CampaignRoadVerify.allowed(z,e)?1:2;
                if(grade>best||grade==best&&(grade!=2||selected.n<=line.n))continue;
                boolean valid=true;
                for(int i=0;i<line.n;i++)if(!RoadKind.built(line.kind[i])){valid=false;break;}
                if(!valid)continue;
                selected=line;c.zone=z;c.edge=e.id;best=grade;start=window>=0?window:CampaignConvoyRules.LEAD;
                if(best==0)break;
            }
            if(best==0)break;
        }
        if(selected==null)return -1;
        c.x=selected.x.clone();c.y=selected.y.clone();c.z=selected.z.clone();
        return start;
    }

    static void rebindUnbuilt(ServerLevel l,CampaignSavedData d,CampaignConvoy c){
        if(c.vehicles.stream().anyMatch(v->v.anchor!=0||v.build!=null||v.unit.shipId!=0||!v.unit.alive()||!v.phase.equals("VIRTUAL")))return;
        var graph=CampaignRoadData.get(l).graphs[c.zone];
        var edge=graph==null?null:graph.edge(c.edge);
        if(edge!=null&&edge.usable()&&edge.blockedSections==0
                && CampaignConvoyRules.matches(CampaignRoads.builder(c.zone).line(edge),c))return;
        int start=chooseRoute(l,d,c);if(start<0)return;
        for(var v:c.vehicles){
            CampaignConstruction.release(l,v.unit.id);
            v.sample=start;v.unit.pos=c.point(start);start-=CampaignConvoyRules.GAP;
        }
    }
    static int status(CommandSourceStack source){
        if(!VsPhysics.isLiveLevel(source.getLevel())||source.getLevel().dimension()!=Level.OVERWORLD)return 0;
        var data=CampaignConvoyData.get(source.getLevel());
        if(data.convoys.isEmpty())source.sendSuccess(()->Component.literal("尚无测试车队"),false);
        for(var c:data.convoys){source.sendSuccess(()->Component.literal("车队 "+c.id.toString().substring(0,8)+"：存活 "+c.alive()+"/3 · "+c.status),false);
            for(var v:c.vehicles)source.sendSuccess(()->Component.literal("  "+v.phase+" 船="+v.unit.shipId+" HP="+Math.round(v.unit.hp)+" 路线="+v.sample+" · "+v.unit.diagnostic),false);}
        return data.convoys.size();
    }
    public static CampaignUnit unit(ServerLevel l,long id){
        for(var c:CampaignConvoyData.get(l).convoys)for(var v:c.vehicles){if(v.unit.contact==id)return v.unit;if(v.unit.shipId>0&&v.unit.shipId==id&&(v.build!=null||owned(VsPhysics.shipById(l,id),v)))return v.unit;}
        return null;
    }
    static CampaignConvoyVehicle vehicle(ServerLevel l,CampaignUnit u){
        for(var c:CampaignConvoyData.get(l).convoys)for(var v:c.vehicles)if(v.unit==u)return v;return null;
    }
    static boolean owned(Object ship,CampaignConvoyVehicle v){return ship instanceof org.valkyrienskies.core.api.ships.ServerShip s&&("ai_convoy_"+v.unit.id).equals(s.getSlug());}
    public static boolean owns(CampaignUnit u){return u!=null&&u.kind==CampaignKind.TRUCK;}
    static double distance(ServerLevel l,Vec3 pos){double best=Double.POSITIVE_INFINITY;for(ServerPlayer p:l.players())if(!p.isSpectator())best=Math.min(best,CampaignIntel.playerPos(p).distanceTo(pos));return best;}
    static void stop(ServerLevel l,CampaignConvoyVehicle v){GroundNavGoto.stop(v.unit.shipId);GroundPilots.post(v.unit.shipId,GroundDriveIntent.STOP,l.getGameTime());v.goal=-1;}
    static int priorityEdge(ServerLevel l,int zone){
        for(var c:CampaignConvoyData.get(l).convoys)if(c.zone==zone&&c.alive()>0)return c.edge;
        return -1;
    }
    static boolean roadReady(ServerLevel l,CampaignConvoy c,int a,int b){
        var g=CampaignRoadData.get(l).graphs[c.zone];var e=g==null?null:g.edge(c.edge);if(e==null||!e.usable())return false;
        RoadLine line=CampaignRoads.builder(c.zone).line(e);
        if(line.n!=c.x.length)return false;
        for(int i=Math.max(0,a);i<=Math.min(c.x.length-1,b);i++)if(line.x[c.roadIndex(i)]!=c.x[i]||line.y[c.roadIndex(i)]!=c.y[i]||line.z[c.roadIndex(i)]!=c.z[i]||!CampaignRoadBuilder.isDone(e,c.roadIndex(i)/RoadSection.SECTION)||!CampaignRoads.builder(c.zone).built.test(c.x[i],c.z[i]))return false;
        return true;
    }
    static void focus(ServerLevel l,CampaignConvoy c,CampaignConvoyVehicle v){
        Vec3 p=c.point(v.sample),q=c.point(v.sample+128);CampaignConstruction.focus(l,v.unit.contact,p.x,p.z,q.x,q.z);
    }
    // Check the position used by TAOV, including accepted builds that have no VS id yet.
    private static boolean freeSpawn(ServerLevel level,CampaignConvoyVehicle self,Vec3 at){
        for(var convoy:CampaignConvoyData.get(level).convoys)for(var other:convoy.vehicles){
            if(other==self)continue;
            if(other.build!=null)return false;
            if(other.unit.shipId<=0)continue;
            Vec3 occupied=other.unit.pos;
            if(other.unit.shipId>0){
                Object ship=VsPhysics.shipById(level,other.unit.shipId);
                if(ship!=null && owned(ship,other)){
                    Vec3 actual=VsPhysics.worldPos(ship);
                    if(actual!=null && CampaignIntel.inWorld(actual))occupied=actual;
                }
            }
            if(!CampaignConvoyRules.separated(at,occupied))return false;
        }
        return true;
    }

    /** Called from the campaign clock. Lifecycle is checked every second. */
    static void tick(ServerLevel l,CampaignSavedData d){
        var data=CampaignConvoyData.get(l);if(data.convoys.isEmpty()||d.clock%20!=0)return;
        boolean spawned=false;
        for(var c:data.convoys){
            if(c.mission==-1 && d.clock%200==0)rebindUnbuilt(l,d,c);
            if(c.mission>=0)ReliefColumn.delivery(l,d,c);
            c.status=c.alive()==0?"已全灭":"机动中";boolean contact=false;
            CampaignConvoyVehicle leader=null;
            CampaignConvoyVehicle prior=null;
            for(var v:c.vehicles){
                CampaignUnit u=v.unit;
                CampaignConvoyVehicle preceding=prior;
                if(u.alive())prior=v;
                if(!u.alive()){
                    if(v.build!=null){long id=GroundTankSpawner.shipId(v.build);if(id>0)u.shipId=id;if(!GroundTankSpawner.done(v.build))continue;v.build=null;}
                    if(u.shipId>0&&!CampaignBodies.discarding(u.shipId))remove(l,v);v.phase="DESTROYED";CampaignConstruction.release(l,u.id);continue;
                }
                double near=distance(l,u.pos);contact|=near<=FAR||CampaignCombat.engagedNear(l,u.pos,1500);
                if(v.build!=null){
                    long building=GroundTankSpawner.shipId(v.build);if(building>0){u.shipId=building;u.gvBuild=building;}
                    if(!GroundTankSpawner.done(v.build)){CampaignConstruction.prepareBounds(l,u.id,(int)u.pos.x-24,(int)u.pos.z-24,(int)u.pos.x+24,(int)u.pos.z+24);c.status="TAOV造车中";continue;}
                    if(!GroundTankSpawner.ok(v.build)){
                        u.diagnostic=GroundTankSpawner.result(v.build);CampaignConstruction.release(l,u.id);remove(l,v);v.build=null;v.phase="VIRTUAL";v.retryAt=d.clock+200;continue;
                    }
                    u.shipId=GroundTankSpawner.shipId(v.build);v.anchor=GroundTankSpawner.telYard(v.build).asLong();v.build=null;u.gvBuild=0;
                    Object hull=VsPhysics.shipById(l,u.shipId);
                    if(hull instanceof org.valkyrienskies.core.api.ships.ServerShip vs)vs.setSlug("ai_convoy_"+u.id);
                    if(hull==null||!CampaignConvoyHull.restore(l,hull,BlockPos.of(v.anchor),v.hull)){
                        u.diagnostic="损伤恢复失败，保留快照并暂停";v.phase="BLOCKED";if(hull!=null)VsPhysics.setStatic(hull,true);continue;
                    }
                    if(hull instanceof org.valkyrienskies.core.api.ships.ServerShip vs)vs.setSlug("ai_convoy_"+u.id);
                    v.phase="LIVE";u.representation="LIVE";u.hullBlocks=CampaignBodies.countHull(l,hull);v.restored=true;
                    CampaignConstruction.release(l,u.id);GroundPilots.setModel(u.shipId,GroundModel.TRUCK);
                }
                if(v.phase.equals("BUILDING")&&v.build==null&&u.gvBuild>0){v.phase="BLOCKED";u.diagnostic="造车中途重启，保留原车待核对";Object partial=VsPhysics.shipById(l,u.shipId);if(owned(partial,v))VsPhysics.setStatic(partial,true);}
                if(v.phase.equals("BLOCKED")){c.status=u.diagnostic;continue;}
                if(u.shipId>0){
                    Object ship=VsPhysics.shipById(l,u.shipId);
                    if((ship==null||TaovAiBridge.pooled(u.shipId))&&v.phase.equals("SLEEPING")&&!v.hull.isEmpty()){u.shipId=0;v.phase="VIRTUAL";u.representation="VIRTUAL";continue;}
                    if(ship==null||TaovAiBridge.pooled(u.shipId)||!owned(ship,v)){
                        // Never turn an unknown missing hull into a repaired template. May simply be waiting for VS after load.
                        u.diagnostic="等待原车体恢复；不会生成替身";c.status=u.diagnostic;continue;
                    }
                    if(!v.phase.equals("LIVE")){v.phase="LIVE";u.representation="LIVE";}
                    AiFarKeep.keepCampaign(l,ship,u.shipId);Vec3 p=VsPhysics.worldPos(ship);if(p!=null&&CampaignIntel.inWorld(p))u.pos=p;
                    u.vel=VsPhysics.linearVelocity(ship);u.rotation=VsPhysics.rotation(ship);
                    int best=v.sample;double dist=Double.POSITIVE_INFINITY;
                    for(int i=Math.max(0,v.sample-32);i<Math.min(c.x.length,v.sample+65);i++){double ds=c.point(i).distanceToSqr(u.pos);if(ds<dist){dist=ds;best=i;}}
                    v.sample=best;focus(l,c,v);
                    if(c.mission!=-1 && v.sample+64<c.x.length && (leader==null || leader.sample>v.sample+100)
                            && v.goal>=0 && d.clock-u.lastHit>600 && roadReady(l,c,v.sample,v.sample+48)){
                        if(v.progress<0 || Math.abs(v.sample-v.progress)>4){v.progress=v.sample;v.progressAt=d.clock;}
                        else if(d.clock-v.progressAt>=600){
                            v.progressAt=d.clock;
                            Vec3 dest=c.point(v.sample+40);
                            if(owned(ship,v) && freeSpawn(l,v,dest) && ReliefColumn.clear(l,dest)
                                    && VsPhysics.teleportPose(l,ship,dest,u.rotation)){
                                stop(l,v);v.sample+=40;u.pos=dest;continue;
                            }
                        }
                    }else v.progress=-1;
                    v.quietSince=CampaignConvoyRules.quietSince(d.clock,v.quietSince,distance(l,u.pos),CampaignCombat.engagedNear(l,u.pos,1500));
                    if(CampaignConvoyRules.maySleep(d.clock,v.quietSince,u.lastHit)&&!nativeRounds(l,u.pos)){
                        stop(l,v);CompoundTag snapshot=CampaignConvoyHull.capture(l,ship,BlockPos.of(v.anchor));
                        if(snapshot!=null){v.hull=snapshot;v.phase="SLEEPING";data.setDirty();if(remove(l,v)){v.phase="VIRTUAL";u.representation="VIRTUAL";u.vel=Vec3.ZERO;v.quietSince=-1;}continue;}
                        u.diagnostic="等待船坞区块完成损伤保存";
                    }
                    // A heavy car enters final approach at ~21 m. Renew its target before reaching that range.
                    int goal=Math.min(c.x.length-1,v.sample+56);
                    if(!roadReady(l,c,v.sample-8,goal+12))goal=Math.min(c.x.length-1,v.sample+24);
                    boolean close=leader!=null&&leader.unit.pos.distanceToSqr(u.pos)<44*44;
                    if(!CampaignConvoyHull.movable(v.hull)||close||!roadReady(l,c,v.sample-8,goal+12)||v.sample>=c.x.length-8){stop(l,v);u.diagnostic=close?"保持车距":"等待路面或已到达终点";}
                    else if(v.goal<0||Math.abs(goal-v.goal)>=16||!GroundNavGoto.active(u.shipId)){
                        Vec3 q=c.point(goal);String fail=GroundNavGoto.travel(l,u.shipId,q.x,q.z,4);v.goal=fail==null?goal:-1;u.diagnostic=fail==null?"沿公路机动":fail;
                    }
                    leader=v;continue;
                }
                if(v.phase.equals("SLEEPING")&&!v.hull.isEmpty()){v.phase="VIRTUAL";u.representation="VIRTUAL";}
                if(v.phase.equals("BUILDING")){v.phase="BLOCKED";u.diagnostic="造车中途重启，待核对原车体；不会重复造车";continue;}
                focus(l,c,v);
                if(near>NEAR&&!CampaignCombat.engagedNear(l,u.pos,1500)){boolean movable=CampaignConvoyHull.movable(v.hull)&&roadReady(l,c,v.sample-16,v.sample+52);int proposed=CampaignConvoyRules.advance(v.sample,c.x.length,movable);
                    v.sample=preceding==null?proposed:CampaignConvoyRules.follow(v.sample,proposed,preceding.sample);if(movable)u.pos=c.point(v.sample);u.vel=Vec3.ZERO;v.phase="VIRTUAL";continue;}
                c.status="准备路面/实体化";
                boolean movable=CampaignConvoyHull.movable(v.hull);
                // Old compressed saves can relocate an unbuilt template, never a surviving hull.
                if(movable && v.anchor==0 && v.hull.isEmpty() && preceding!=null){
                    int target=Math.max(16,Math.min(v.sample,preceding.sample-CampaignConvoyRules.GAP));
                    if(target<v.sample){
                        CampaignConstruction.release(l,u.id);
                        v.sample=target;u.pos=c.point(target);data.setDirty();focus(l,c,v);
                    }
                }
                if(!roadReady(l,c,v.sample-16,v.sample+48)){var graph=CampaignRoadData.get(l).graphs[c.zone];
                    var route=graph==null?null:graph.edge(c.edge);
                    u.diagnostic=route==null||!route.usable()?"原公路已改线":!CampaignRoadVerify.settled(d,route.a)||!CampaignRoadVerify.settled(d,route.b)?"等待校验 e"+c.edge+" "+CampaignRoadVerify.status(c.zone):"优先施工 e"+c.edge+" #"+v.sample/RoadSection.SECTION+" "+CampaignRoads.builder(c.zone).status();continue;}
                Vec3 at=movable?c.point(v.sample):u.pos;
                if(!freeSpawn(l,v,at)){
                    CampaignConstruction.release(l,u.id);
                    u.diagnostic="等待其他车辆完成生成或移出出生范围";continue;
                }
                int x=(int)at.x,z=(int)at.z;
                if(spawned || d.clock<v.retryAt)continue;
                if(!CampaignConstruction.prepareBounds(l,u.id,x-24,z-24,x+24,z+24)||!CampaignConstruction.hasBudget(l))continue;
                Vec3 direction=c.point(v.sample+8).subtract(c.point(v.sample));double yaw=Math.toDegrees(Math.atan2(-direction.x,direction.z));
                v.build=GroundTankSpawner.request(l,"truck",at,yaw);
                if(v.build!=null){
                    u.pos=at;
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Convoy truck reserved {} sample {} at {}",u.id,v.sample,at);
                    v.phase="BUILDING";spawned=true;
                }else{CampaignConstruction.release(l,u.id);v.retryAt=d.clock+200;u.diagnostic="等待TAOV生成名额";}
            }
            if(c.summaryPending&&(c.alive()==0||!contact&&d.clock-c.lastCombat>=1200)){
                java.util.Set<java.util.UUID> players=new java.util.HashSet<>();for(var v:c.vehicles)players.addAll(v.unit.damage.keySet());
                for(var id:players){var player=l.getServer().getPlayerList().getPlayer(id);if(player!=null)player.sendSystemMessage(Component.literal("车队战果：累计击毁 "+(3-c.alive())+"/3，幸存 "+c.alive()+" 辆继续存在。奖励已按击毁结算，可再次攻击。"));}
                c.summaryPending=false;
            }
        }
        data.setDirty();
    }
    static boolean remove(ServerLevel l,CampaignConvoyVehicle v){
        long id=v.unit.shipId;if(id<=0)return true;
        Object hull=VsPhysics.shipById(l,id);if(hull!=null&&!owned(hull,v)&&v.build==null&&!TaovAiBridge.pooled(id)){v.unit.diagnostic="船号已被其他载具使用，停止接管";v.phase="BLOCKED";return false;}
        stop(l,v);CampaignConstruction.forget(v.unit.contact);
        v.unit.shipId=0;v.unit.representation="VIRTUAL"; // detach identity before TAOV's pool callbacks
        AiFarKeep.release(l,id);AiCombatMass.discardAi(l,id);
        if(!TaovAiBridge.pooled(id)&&VsPhysics.shipById(l,id)!=null)VS2ShipOps.deleteShipById(l,id);
        if(!TaovAiBridge.pooled(id)&&VsPhysics.shipById(l,id)!=null){v.unit.shipId=id;v.unit.representation="LIVE";v.phase="LIVE";v.unit.diagnostic="等待车体回收完成";return false;}
        return true;
    }
    static void damage(ServerLevel l,CampaignUnit u,double amount,java.util.UUID owner){
        var d=CampaignSavedData.get(l);double dealt=Math.min(u.hp,amount);u.hp-=dealt;u.lastHit=d.clock;
        if(owner!=null)u.damage.merge(owner,dealt,Double::sum);
        for(var c:CampaignConvoyData.get(l).convoys)for(var v:c.vehicles)if(v.unit==u){c.lastCombat=d.clock;c.summaryPending=true;}
        if(u.hp<=0){CampaignRewards.destroyed(l,d,u);}
        CampaignConvoyData.get(l).setDirty();
    }
    static boolean nativeRounds(ServerLevel l,Vec3 p){
        return !l.getEntities((net.minecraft.world.entity.Entity)null,new net.minecraft.world.phys.AABB(p,p).inflate(512),e->e instanceof net.minecraft.world.entity.projectile.Projectile||e.getClass().getName().startsWith("rbasamoyai.createbigcannons.munitions.")).isEmpty();
    }
    static void hold(ServerLevel l,boolean held){
        for(var c:CampaignConvoyData.get(l).convoys)for(var v:c.vehicles)if(v.unit.shipId>0){
            Object ship=VsPhysics.shipById(l,v.unit.shipId);if(!owned(ship,v))continue;
            boolean freeze=held||v.phase.equals("BLOCKED");if(v.unit.pausedHeld!=freeze&&ship!=null){VsPhysics.setStatic(ship,freeze);v.unit.pausedHeld=freeze;CampaignConvoyData.get(l).setDirty();if(freeze)stop(l,v);}
        }
    }
    static ListTag markers(ServerLevel l){ListTag result=new ListTag();for(var c:CampaignConvoyData.get(l).convoys){
        CompoundTag t=new CompoundTag();t.putUUID("id",c.id);t.putInt("alive",c.alive());t.putString("status",c.status);
        var v=c.vehicles.stream().filter(a->a.unit.alive()).findFirst().orElse(c.vehicles.get(0));t.putDouble("x",v.unit.pos.x);t.putDouble("z",v.unit.pos.z);result.add(t);
    }return result;}
}
