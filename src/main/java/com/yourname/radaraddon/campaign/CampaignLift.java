package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.yourname.radaraddon.campaign.LiftRules.*;

/** One campaign manifest per overworld. The saved receipt owns a trench slot until its caller
 * consumes it. Cargo already under canopy is independent of carrier loss and player presence. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignLift extends SavedData {
    private final Map<Long,LiftFlight> flights=new LinkedHashMap<>();
    private final Map<String,LiftCargo> booked=new HashMap<>();
    private final Map<Integer,Long> nextWave=new HashMap<>();
    private final Map<UUID,Long> locks=new HashMap<>(),since=new HashMap<>();
    private long clock=-1;
    private transient boolean held;
    static CampaignLift get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(CampaignLift::load,CampaignLift::new,"radaraddon_campaign_airlift");
    }
    static String key(long section,int slot){return "F"+section+"/"+slot;}
    static int frontBodies(ServerLevel l){return get(l).frontBodies();}
    int frontBodies(){
        int count=0;
        for(var cargo:booked.values())if(cargo.armor!=null && cargo.armor.front)count++;
        return count;
    }
    int carriedBodies(){
        int count=0;
        for(var cargo:booked.values())if(cargo.armor!=null && !cargo.armor.front)count++;
        return count;
    }
    int carriers(){
        int count=0;
        for(var flight:flights.values())if(flight.plane!=null)count++;
        return count;
    }
    static boolean fieldable(ServerLevel l,CampaignSavedData d,LiftCargo cargo){
        if(cargo.people>0)return true;
        if(cargo.unit==null && !CampaignSiegeData.get(l).fronts.battle.admitsCargo(cargo.key))return false;
        return d.encounters.admitArmor();
    }
    public static long failedAt(ServerLevel l,long section,int slot){
        var c=get(l).booked.get(key(section,slot));
        return c!=null && c.state==LOST?c.landing:-1;
    }
    public static int front(ServerLevel l,long section,int slot,boolean friendly,BlockPos pad){
        if(slot<0 || slot>=4 || pad==null)return 0;
        var service=get(l);
        String id=key(section,slot);
        LiftCargo c=service.booked.get(id);
        if(c==null){
            service.order(CampaignSavedData.get(l),new LiftCargo(id,Vec3.atBottomCenterOf(pad)),friendly?-1:4);
            return 0;
        }
        if(c.armor!=null && c.state==LANDED)return 0;
        int result=receipt(c.state);
        if(result!=0)service.cancel(l,id);
        return result;
    }
    static FrontTank takeFront(ServerLevel l,long section,int slot){
        var service=get(l);
        String id=key(section,slot);
        var c=service.booked.get(id);
        if(c==null || c.state!=LANDED || c.armor==null)return null;
        var v=c.armor.takeFront(l,c.owner);
        if(v!=null){
            c.armor=null; // The front now owns the same hull, core and lease.
            service.cancel(l,id);
        }
        return v;
    }
    public static void cancelFront(ServerLevel l,long section,int slot){get(l).cancel(l,key(section,slot));}
    public static void reinforce(ServerLevel l,int town,UUID owner,Vec3 target,int count,long interval){
        if(town<0 || count<1 || owner==null || !CampaignIntel.inWorld(target) || !Double.isFinite(target.y))return;
        var d=CampaignSavedData.get(l);
        var service=get(l);
        if(!d.enabled || d.paused || service.nextWave.getOrDefault(town,0L)>d.clock)return;
        String id="P"+town;
        if(service.booked.containsKey(id))return;
        Vec3 pad=landing(l,target);
        if(pad==null)return;
        var c=new LiftCargo(id,pad);
        c.town=town;c.owner=owner;c.people=Math.min(count,12);
        service.order(d,c,-1);
        OperationBoard.get(l).reinforcement(town,"空运途中 "+c.people+" 人");
        service.nextWave.put(town,d.clock+Math.max(20,interval));
    }
    private static Vec3 landing(ServerLevel l,Vec3 target){
        for(int i=0;i<10;i++){
            double a=l.random.nextDouble()*Math.PI*2;
            Vec3 p=target.add(Math.sin(a)*(12+i*3),0,Math.cos(a)*(12+i*3));
            BlockPos b=BlockPos.containing(p);
            if(!l.getWorldBorder().isWithinBounds(b))continue;
            var chunk=l.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);
            if(chunk==null){
                if(CampaignTerrain.dry(l,p.x,p.z))
                    return new Vec3(p.x,CampaignTerrain.surfaceGen(l,b.getX(),b.getZ()),p.z);
                continue;
            }
            int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,b.getX(),b.getZ())+1;
            var ground=chunk.getBlockState(new BlockPos(b.getX(),y-1,b.getZ()));
            if(ground.isAir() || !ground.getFluidState().isEmpty())continue;
            return new Vec3(p.x,y,p.z);
        }
        return null;
    }
    public static void endTown(ServerLevel l,int town){
        var s=get(l);
        if(s.nextWave.remove(town)!=null)s.setDirty();
        s.cancel(l,"P"+town);
    }
    private void order(CampaignSavedData d,LiftCargo c,int side){
        if(booked.putIfAbsent(c.key,c)!=null)return;
        LiftFlight trip=null;
        for(var f:flights.values())if(f.accepts(c,side,d.clock)){trip=f;break;}
        if(trip==null){
            trip=new LiftFlight(d.allocate(),UUID.randomUUID(),d.clock,side);
            flights.put(trip.contact,trip);
            d.setDirty();
        }
        trip.cargo.add(c);
        setDirty();
    }
    private void cancel(ServerLevel l,String id){
        var c=booked.get(id);
        if(c==null)return;
        if(c.armor!=null && c.state!=LOST && !c.armor.dispose(l)){setDirty();return;}
        booked.remove(id);
        c.removeBodies();
        for(var it=flights.values().iterator();it.hasNext();){
            var trip=it.next();
            if(!trip.cargo.remove(c))continue;
            if(trip.cargo.isEmpty() && trip.plane==null){trip.unload(l);it.remove();}
            break;
        }
        setDirty();
    }
    static LiftFlight track(ServerLevel l,long contact){
        if(!CampaignSavedData.contactId(contact))return null;
        LiftFlight f=get(l).flights.get(contact);
        return f!=null && f.active()?f:null;
    }
    static LiftFlight target(ServerLevel l,Vec3 eye,double radius,long keep){
        double range=radius*radius;
        LiftFlight best=null;
        for(var f:get(l).flights.values()){
            if(!f.active() || !f.friendly())continue;
            double dd=eye.distanceToSqr(f.position);
            if(dd>radius*radius)continue;
            if(f.contact==keep)return f;
            if(dd<range){best=f;range=dd;}
        }
        return best;
    }
    /** Reuse campaign missiles, lock time, ammunition and the per-shooter fire gate. Native
     * close-in fighters already have a TAOV pilot and must not get a second logical magazine. */
    private void intercept(ServerLevel l,CampaignSavedData d){
        if(flights.values().stream().noneMatch(f->f.active() && f.friendly())){locks.clear();since.clear();return;}
        Set<UUID> tracking=new HashSet<>();
        for(var u:d.units.values()){
            if(!u.alive() || u.kind!=CampaignKind.FIGHTER || !u.radiating || (u.live() && !u.shell)
                    || !u.blueprint.contains("FOX3") || u.ammo<=0 || u.bvr>=CampaignShell.AAM_ROUNDS
                    || u.hostile!=null || u.pos.y<=l.getSeaLevel()+10)continue;
            var f=target(l,u.pos,d.config.get("shell_far"),locks.getOrDefault(u.id,0L));
            if(f==null)continue;
            tracking.add(u.id);
            if(!Objects.equals(locks.put(u.id,f.contact),f.contact))since.put(u.id,d.clock);
            if(d.clock-since.get(u.id)<CampaignShell.LOCK_LEAD || d.clock<u.restartAfter)continue;
            if(CampaignCombat.shots(l).stream().anyMatch(s->s.source==u.contact && !s.ended))continue;
            CampaignShell.launchAir(l,d,u,f.contact,f.position);
        }
        locks.keySet().retainAll(tracking);since.keySet().retainAll(tracking);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension()!=Level.OVERWORLD
                || !VsPhysics.isLiveLevel(l))return;
        var d=CampaignSavedData.get(l);
        var service=get(l);
        if(!d.enabled || d.paused || d.clock==service.clock || CampaignPacTest.active(d)){
            if(!service.held)service.hold(l);
            return;
        }
        service.held=false;
        service.clock=d.clock;
        boolean checkedPad=false;
        if(d.clock%10==0)for(var u:d.units.values())if(u.awaitingLift && u.alive()){
            String id="U"+u.id;
            if(service.booked.containsKey(id))continue;
            if(CampaignSiegeTanks.siege(u) || overdue(d.clock,u.born)){
                u.awaitingLift=false;
                d.setDirty();
                com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[CampaignLift] ground handoff unit={} pad={} reason={}",
                        u.id,u.pos,CampaignSiegeTanks.siege(u)?"town_defender":"booking_timeout");
                continue;
            }
            if(!CampaignGroundTanks.owns(d,u))continue;
            // An earlier in-progress save may still have a generic aircraft key on a tank.
            if(!armorModel(CampaignGroundTanks.hullModel(u))){u.blueprint=CityDefense.N90;d.setDirty();}
            Vec3 pad=u.pos;
            if(CampaignChunks.loaded(l,BlockPos.containing(u.pos))){
                if(checkedPad)continue;
                checkedPad=true;
                pad=CampaignGroundTanks.liftPad(l,u);
                if(pad==null)continue;
            }
            var c=new LiftCargo(id,pad);c.unit=u.id;
            service.order(d,c,u.faction);
        }
        if(d.clock%20==0)service.intercept(l,d);
        if(service.flights.isEmpty())return;
        boolean stage=true;
        for(var it=service.flights.values().iterator();it.hasNext();){
            var f=it.next();
            if(f.tick(l,d,stage))stage=false;
            for(var cargo=f.cargo.iterator();cargo.hasNext();){
                var c=cargo.next();
                if(service.advance(l,d,c,f.plane==null?0L:f.plane.id())){
                    c.removeBodies();
                    cargo.remove();service.booked.remove(c.key);
                }
            }
            if(f.cargo.isEmpty() && f.plane==null){f.unload(l);it.remove();}
        }
        service.setDirty();
    }
    static net.minecraft.server.level.ServerPlayer observer(ServerLevel l,Vec3 pad){
        net.minecraft.server.level.ServerPlayer best=null;
        double limit=640;
        for(var p:l.players()){
            if(!p.isAlive() || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer)continue;
            Vec3 pos=CampaignIntel.playerPos(p);
            double distance=Math.hypot(pos.x-pad.x,pos.z-pad.z);
            if(distance<limit){limit=distance;best=p;}
        }
        return best;
    }
    static boolean materialize(ServerLevel l,CampaignSavedData d,LiftCargo c,net.minecraft.server.level.ServerPlayer viewer,
                               Vec3 ramp,double yaw,long transportId){
        // Check both first release and a late observer joining a previously virtual parachute.
        if(!fieldable(l,d,c) || CampaignBudget.catchingUp() || d.clock<d.spawnPace.coolUntil())return false;
        var u=c.unit==null?null:d.units.get(c.unit);
        if(c.unit!=null && (u==null || !u.alive() || !u.awaitingLift))return false;
        if(u!=null && !armorModel(CampaignGroundTanks.hullModel(u))){u.blueprint=CityDefense.N90;d.setDirty();}
        boolean front=u==null;
        String model=front?"n54":CampaignGroundTanks.hullModel(u);
        String team=null;
        if(front){
            c.owner=viewer.getUUID();
            if(c.home){
                team=com.yourname.radaraddon.compat.taov.TaovFactionBridge.teamKey(viewer);
                if(team==null || team.isBlank())return false;
            }
        }
        return LiftArmor.start(l,c,ramp,model,team,front,yaw,d.clock,transportId);
    }

    boolean advance(ServerLevel l,CampaignSavedData d,LiftCargo c,long transportId){
        CampaignUnit u=c.unit==null?null:d.units.get(c.unit);
        if(c.armor!=null && c.armor.cancelled)return c.armor.dispose(l);
        if(c.unit!=null && (u==null || !u.awaitingLift || !u.alive()))
            return c.armor==null || c.armor.dispose(l);
        if(c.armor!=null){
            if(c.state==FALLING)LiftArmor.tick(l,c,d.clock);
            if(c.armor!=null && c.state==LANDED){
                if(u!=null && c.armor.handoff(l,d,u))return true;
                // The trench owner may be between scheduling ticks, or its chunk still loading.
                if(d.clock%10==0)c.armor.keep(l);
                if(d.clock-c.landing<400)return false;
                if(!c.armor.intact(l))c.armor.lose(l,c,d.clock);
                else if(u==null && c.owner!=null && c.armor.front)return false;
                else c.armor.fallback(l,c,d.clock,"handoff_timeout");
            }
        }else if(c.state==FALLING){
            if(d.clock>=c.landing)c.state=LANDED;
            else {
                if(c.people>0)OperationBoard.get(l).reinforcement(c.town,"正在伞降 "+c.waiting()+" 人");
                if(c.people>0)LiftLoadEntity.watch(l,c,d.clock);
                else if(d.clock%5==0 && d.clock<c.landing-80){
                    // An observer joined after a remote release. Resume at the current altitude.
                    var watcher=observer(l,c.pad);
                    if(watcher!=null)materialize(l,d,c,watcher,c.at(d.clock,0),0,transportId);
                }
            }
        }
        if(c.state==ABOARD || c.state==FALLING)return false;
        c.removeBodies();
        if(c.unit!=null){
            u.awaitingLift=false;
            if(c.state==LOST){
                u.hp=0;u.destroyed=true;u.settled=true;u.lastHit=d.clock;u.endedAt=d.clock;
                u.diagnostic="airlift_lost";
            }else u.pos=c.pad;
            d.setDirty();
            return true;
        }
        if(c.people>0){
            if(c.state==LANDED && OperationBoard.get(l).active()==c.town){
                if(d.clock<c.retry)return false;
                var town=CampaignCityData.get(l);
                Vec3 goal=town.vertex(c.town)?new Vec3(town.x[c.town],c.pad.y,town.z[c.town]):c.pad;
                // Capacity can shrink during the approach. Keep undelivered survivors on the
                // manifest and hold the next wave until this transfer is fully acknowledged.
                boolean done=c.delivered(RegionOrders.deploy(l,c.town,c.owner,c.pad,goal,c.waiting()),d.clock);
                OperationBoard.get(l).reinforcement(c.town,done?"伞兵已到位 "+c.delivered+" 人":"待编入 "+c.waiting()+" 人");
                return done;
            }
            if(c.state==LOST)OperationBoard.get(l).reinforcement(c.town,c.released>0?"伞兵全部损失":"运输机被拦截");
            return true;
        }
        if(c.state==LOST && (c.landing==0 || c.landing>d.clock))c.landing=d.clock;
        return false;
    }
    private void hold(ServerLevel l){
        held=true;
        for(var f:flights.values()){
            f.unload(l);
            for(var c:f.cargo)c.removeBodies();
        }
        if(!flights.isEmpty())setDirty();
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent e){
        var l=e.getServer().overworld();
        if(l!=null)get(l).hold(l);
    }
    @Override public CompoundTag save(CompoundTag t){
        ListTag list=new ListTag();
        for(var f:flights.values())if(!f.cargo.isEmpty())list.add(f.tag());
        t.put("flights",list);
        var waves=new ListTag();
        nextWave.forEach((town,time)->{
            var tag=new CompoundTag();tag.putInt("town",town);tag.putLong("time",time);waves.add(tag);
        });
        t.put("waves",waves);
        return t;
    }
    private static CampaignLift load(CompoundTag t){
        var service=new CampaignLift();
        for(Tag a:t.getList("flights",Tag.TAG_COMPOUND)){
            var f=LiftFlight.load((CompoundTag)a);
            if(f==null || service.flights.containsKey(f.contact))continue;
            f.cargo.removeIf(c->service.booked.putIfAbsent(c.key,c)!=null);
            if(!f.cargo.isEmpty())service.flights.put(f.contact,f);
        }
        for(Tag a:t.getList("waves",Tag.TAG_COMPOUND)){
            var w=(CompoundTag)a;service.nextWave.put(w.getInt("town"),w.getLong("time"));
        }
        return service;
    }
}
