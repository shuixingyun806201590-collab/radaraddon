package hsebench;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import com.yourname.radaraddon.arena.*;
import com.yourname.radaraddon.arena.ai.*;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.network.*;
/** Separate, unscored live counterexample: native AI aircraft, hostile VS hull, radar and a normal client fire request. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class EnemyCase {
    static final boolean ON=Boolean.getBoolean("chunk.groundCase");
    static AirborneRadarBlockEntity radar;
    static volatile BlockPos radarPos;
    static final List<Long> ships=new java.util.concurrent.CopyOnWriteArrayList<>();
    static final List<String> serverRows=new ArrayList<>(),clientRows=new ArrayList<>();
    static final Map<Integer,Long> phases=new HashMap<>();
    static final Map<Integer,Long> preparedAircraft=new HashMap<>();
    static final Map<Long,Integer> shipPhases=new HashMap<>();
    static final Map<Long,Vec3> pendingHullPlacements=new HashMap<>();
    static final Set<String> photos=new HashSet<>(),fired=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static volatile long lastRequestNano;
    static final Map<Long,Long> firstClientSeen=new HashMap<>();
    static final List<net.minecraft.world.entity.Entity> rounds=new ArrayList<>();
    static volatile List<BlockPos> racks=List.of();
    static boolean failed,saved,hudAttempted;
    static void put(BlockPos pos,String id){
        var state=ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)).m_49966_();
        var f=state.m_60734_().m_49965_().m_61081_("facing");
        if(f!=null)state=state.m_61124_((net.minecraft.world.level.block.state.properties.Property)f,(Comparable)f.m_6215_("north").orElseThrow());
        TransitionFlight.world.m_7731_(pos,state,18);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void server(TickEvent.ServerTickEvent e){
        if(!ON||e.phase!=TickEvent.Phase.END||TransitionFlight.latest==null||TransitionFlight.done||failed)return;
        try{
            var t=TransitionFlight.latest;var level=TransitionFlight.world;var player=level.m_6907_().get(0);
            if(radar==null){
                radarPos=Airframe.seat.m_7918_(-1,1,0);var antenna=radarPos.m_7918_(0,0,-1);
                put(radarPos,"radaraddon:airborne_radar");put(antenna,"radaraddon:aesa_array");
                radar=(AirborneRadarBlockEntity)level.getExistingBlockEntity(radarPos);
                Airframe.require(radar!=null,"airborne radar missing");
                radar.setAntennaBind(antenna,true);radar.setPowered(true);radar.setSelectedWeapon(0);
                radar.setScanVolume(10,15,level);radar.setScrScan(-90,0,level);radar.setScanAuto(false,level);
                radar.setHeadTrackEnabled(true,player.m_20148_());
                level.m_8055_(radarPos).m_60664_(level,player,net.minecraft.world.InteractionHand.MAIN_HAND,
                        new net.minecraft.world.phys.BlockHitResult(Vec3.m_82512_(radarPos),net.minecraft.core.Direction.UP,radarPos,false));
                ArenaTeamRegistry.bindShip(Airframe.shipId,ArenaSide.BLUE);ArenaTeamRegistry.bindPlayer(player.m_20148_(),ArenaSide.BLUE);
                serverRows.add("SETUP native TAOV AI plus hostile static VS test hull; no recurring teleport or client target injection");
            }
            if(preparedAircraft.isEmpty()){
                String key=TaovAiBridge.listLoadedKeys().stream().filter(k->k.endsWith("-noxes")).findFirst().orElseThrow(()->new IllegalStateException("No native noxes blueprint: "+TaovAiBridge.listLoadedKeys()));
                for(int phase:new int[]{2,4}){
                String[] why={""};
                double lead=phase==4?900:600;
                double north=Route.START+Route.DOWN+(phase==4?Route.LOW+Route.UP:0);
                double x=Airframe.start.m_123341_(), y=phase==4?1100:330, z=Airframe.start.m_123343_()-north-lead;
                long aircraft=TaovAiBridge.spawn(level,key,new Vec3(x+35,y,z),why);
                Airframe.require(aircraft>0,"native AI spawn: "+why[0]);
                TaovAiBridge.tagArenaSide(aircraft,ArenaSide.BLUE);ArenaTeamRegistry.bindShip(aircraft,ArenaSide.BLUE);
                TaovAiBridge.setShipStatic(aircraft,true);ships.add(aircraft);shipPhases.put(aircraft,phase);preparedAircraft.put(phase,aircraft);
                long hull=PvpAiBridge.spawn(level,PvpAiCatalog.SURFACE_CHASER,new Vec3(x+48+(phase==4?32:0),232,Airframe.start.m_123343_()),ArenaSide.RED,new UUID(0,100+phase),why);
                Airframe.require(hull>0,"VS hull spawn: "+why[0]);
                pendingHullPlacements.put(hull,new Vec3(x-35,y,z+16));shipPhases.put(hull,phase);
                serverRows.add("PREPARED phase="+TransitionFlight.stage(phase)+" aircraft="+aircraft+" key="+key+" staticHull="+hull+" lead="+lead+" fixedNorth="+north);
                }
            }
            if((t.phase()==2||t.phase()==4) && !phases.containsKey(t.phase())){
                phases.put(t.phase(),t.worldTick());long aircraft=preparedAircraft.get(t.phase());
                TaovAiBridge.tagArenaSide(aircraft,ArenaSide.RED);ArenaTeamRegistry.bindShip(aircraft,ArenaSide.RED);
                TaovAiBridge.setShipStatic(aircraft,false);
                serverRows.add("ACTIVATE phase="+TransitionFlight.stage(t.phase())+" tick="+t.worldTick()+" aircraft="+aircraft+" carrierMps="+t.actual());
            }
            var pending=pendingHullPlacements.entrySet().iterator();
            while(pending.hasNext()){
                var entry=pending.next();Object body=VsPhysics.loadedShipById(level,entry.getKey());
                if(body!=null && VS2ShipOps.teleportShip(level,body,entry.getValue())){
                    ships.add(entry.getKey());serverRows.add("HULL_PLACED tick="+t.worldTick()+" id="+entry.getKey());pending.remove();
                }
            }
            if(t.worldTick()%10==0){
                List<BlockPos> availableRacks=new ArrayList<>();
                for(var slot:com.yourname.radaraddon.LaserPodRackScan.scan(level,radarPos,com.yourname.radaraddon.LaserPodRackScan.FCR_MAX_SLOTS))
                    if(slot.loaded()&&slot.kind()==17)availableRacks.add(slot.pos());
                racks=List.copyOf(availableRacks);
                boolean chose=false;
                for(long id:ships){
                    var body=VsPhysics.loadedShipById(level,id);var at=body==null?null:VsPhysics.pointToWorld(body,VsPhysics.centerOfMassInShip(body),false);
                    boolean hit=radar.getSearchResults().stream().anyMatch(x->x.shipId()==id);
                    double distance=at==null?-1:Math.hypot(at.f_82479_-t.x(),at.f_82481_-t.z());
                    if(!chose && shipPhases.getOrDefault(id,0)==t.phase() && hit && distance>(t.phase()==2?128:96) && distance<1200 && !fired.contains(TransitionFlight.stage(t.phase())+"-"+id)){
                        chose=true;
                        if(radar.getPrimaryLockedShipId()!=id && System.nanoTime()-lastRequestNano>1_000_000_000L){radar.unlockAll(level);radar.lock(id,level,player);}
                    }
                    serverRows.add("TRACK tick="+t.worldTick()+" phase="+TransitionFlight.stage(t.phase())+" id="+id+" distance="+distance+" loaded="+(body!=null)+" radar="+hit+" locked="+radar.getLockedShipIds().contains(id));
                }
                radar.notePictureViewer(player,radarPos);radar.syncToPlayer(player,radarPos);
                for(var round:rounds)serverRows.add("ROUND tick="+t.worldTick()+" id="+round.m_20148_()+" type="+ForgeRegistries.ENTITY_TYPES.getKey(round.m_6095_())+" target="+round.getPersistentData().m_128454_("target_ship")+" age="+round.f_19797_+" removed="+round.m_213877_());
            }
        }catch(Throwable ex){failed=true;serverRows.add("ERROR "+ex);ex.printStackTrace();}
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent e){
        if(ON&&e.getLevel()==TransitionFlight.world&&e.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile)rounds.add(e.getEntity());
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void save(TickEvent.ClientTickEvent e)throws Exception{
        if(ON&&e.phase==TickEvent.Phase.END&&TransitionFlight.done&&!saved){saved=true;Files.write(TransitionFlight.OUT.resolve("enemy-server.txt"),serverRows);Files.write(TransitionFlight.OUT.resolve("enemy-client.txt"),clientRows);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void frame(TickEvent.RenderTickEvent e)throws Exception{
        if(!ON||e.phase!=TickEvent.Phase.END||TransitionFlight.latest==null)return;
        if(TransitionFlight.done)return;
        var mc=Minecraft.m_91087_();var t=TransitionFlight.latest;var feed=radarPos==null?null:SensorFeedCache.getAirborne(radarPos);
        if(radarPos!=null && !hudAttempted && mc.f_91080_!=null){
            for(var child:mc.f_91080_.m_6702_())if(child instanceof net.minecraft.client.gui.components.AbstractButton button && "HMD".equals(button.m_6035_().getString())){
                hudAttempted=true;button.m_5691_();clientRows.add("UI_HMD_CLICK: native cockpit HMD button; target feed remains native");
                if(mc.f_91074_!=null)mc.f_91074_.m_6915_();break;
            }
        }
        if(mc.f_91073_==null||(t.phase()!=2&&t.phase()!=4))return;
        for(long id:ships){
            var body=VsPhysics.loadedShipById(mc.f_91073_,id);if(body==null)continue;
            long seen=firstClientSeen.computeIfAbsent(id,k->System.nanoTime());
            var bounds=VsPhysics.localBounds(body);
            if(bounds==null||mc.f_91073_.m_7726_().m_7131_((int)Math.floor(bounds.f_82288_/16),(int)Math.floor(bounds.f_82290_/16))==null||System.nanoTime()-seen<200_000_000L)continue;
            var center=new Vec3((bounds.f_82288_+bounds.f_82291_)*.5,(bounds.f_82289_+bounds.f_82292_)*.5,(bounds.f_82290_+bounds.f_82293_)*.5);
            var at=VsPhysics.pointToWorld(body,center,true);if(at==null)continue;
            double distance=Math.hypot(at.f_82479_-t.x(),at.f_82481_-t.z());
            int outside=t.phase()==2?128:96; // beyond the effective radius including native padding
            if(distance<=outside||distance>1200)continue;
            boolean hit=feed!=null&&feed.targets.stream().anyMatch(x->x.shipId()==id);
            String key=TransitionFlight.stage(t.phase())+"-"+id+"-radar"+hit+(distance>400?"-far":"-near");
            if(photos.add(key)){
                Path dir=TransitionFlight.OUT.resolve("enemy-photos");Files.createDirectories(dir);
                try(var im=net.minecraft.client.Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(dir.resolve(key+".png"));}
                clientRows.add("SCREEN "+key+" tick="+t.worldTick()+" nano="+System.nanoTime()+" distance="+distance+" nativeClientShip=true radar="+hit);
            }
            if(feed!=null&&feed.primaryLockedId==id&&!racks.isEmpty()&&fired.add(TransitionFlight.stage(t.phase())+"-"+id)){
                BlockPos rack=racks.get(Math.min(racks.size()-1,fired.size()-1));
                lastRequestNano=System.nanoTime();
                RadarAddonNetwork.INSTANCE.sendToServer(new AirborneRackFirePacket(radarPos,rack,id));
                clientRows.add("FIRE_REQUEST phase="+TransitionFlight.stage(t.phase())+" tick="+t.worldTick()+" target="+id+" distance="+distance+" rack="+rack);
            }
        }
    }
}
