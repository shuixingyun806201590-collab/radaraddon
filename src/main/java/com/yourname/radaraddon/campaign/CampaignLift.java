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
    private static CampaignLift get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(CampaignLift::load,CampaignLift::new,"radaraddon_campaign_airlift");
    }
    private static String key(long section,int slot){return "F"+section+"/"+slot;}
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
        int result=receipt(c.state);
        if(result!=0)service.cancel(l,id);
        return result;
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
        var c=booked.remove(id);
        if(c==null)return;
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
        if(d.clock%10==0)for(var u:d.units.values())if(u.awaitingLift && u.alive() && CampaignGroundTanks.owns(d,u)){
            String id="U"+u.id;
            if(service.booked.containsKey(id))continue;
            Vec3 pad=u.pos;
            if(CampaignChunks.loaded(l,BlockPos.containing(u.pos))){
                if(checkedPad)continue;
                checkedPad=true;
                pad=CampaignGroundTanks.liftPad(l,u);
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
                if(service.advance(l,d,c)){
                    c.removeBodies();
                    cargo.remove();service.booked.remove(c.key);
                }
            }
            if(f.cargo.isEmpty() && f.plane==null){f.unload(l);it.remove();}
        }
        service.setDirty();
    }
    private boolean advance(ServerLevel l,CampaignSavedData d,LiftCargo c){
        CampaignUnit u=c.unit==null?null:d.units.get(c.unit);
        if(c.unit!=null && (u==null || !u.awaitingLift || !u.alive()))return true;
        if(c.state==FALLING){
            if(d.clock>=c.landing)c.state=LANDED;
            else {
                if(c.people>0)OperationBoard.get(l).reinforcement(c.town,"正在伞降 "+c.waiting()+" 人");
                LiftLoadEntity.watch(l,c,d.clock);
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
