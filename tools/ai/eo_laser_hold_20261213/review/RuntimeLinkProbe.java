import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.block.entity.*;

/** Review assertions exercise collaborating production classes, not hand-coded bridge state. */
public class RuntimeLinkProbe {
    static final BlockPos RACK=new BlockPos(10,60,10), POD=new BlockPos(12,60,10);
    static final long SHIP=7;
    static int checks;
    static ServerLevel world;
    static ServerPlayer player;
    static LaserTargetingPodBlockEntity pod;
    static EoRackDevice rack;
    static UUID nonce;
    static long seq;
    static void ok(boolean value,String description){checks++;if(!value)throw new AssertionError(description);}
    static EoIntentPacket packet(EoAction action,int mode){return new EoIntentPacket(RACK,nonce,seq++,action,0,0,1,mode,1688,0,null);}
    static void action(EoAction action){EoStations.handle(player,packet(action,0));}
    static OpticalLaserSpot spot(){return OpticalLaserSources.get(world,pod.eo().sourceId(),pod.eo().laserCode());}
    static void setup(){setup((byte)2);}
    static void setup(byte kind){
        world=new ServerLevel();world.time=100;player=new ServerPlayer(world);player.at=Vec3.atCenterOf(RACK);player.seatedShip=SHIP;
        world.ships.put(RACK,SHIP);world.ships.put(POD,SHIP);LaserPodRackScan.SLOTS.clear();LaserPodRackScan.SLOTS.put(RACK,new LaserPodRackScan.Slot(kind,true));
        pod=new LaserTargetingPodBlockEntity(POD,new BlockState());pod.setLevel(world);world.entities.put(POD,pod);EoStations.touch(world,pod);
        nonce=UUID.randomUUID();seq=0;OpticalVisibilityService.reset();OpticalWeaponService.mode=WeaponSeekerMode.LASER;
        OpticalWeaponService.fires=0;OpticalWeaponService.firedContext=null;OpticalWeaponService.failFire=false;
        EoStations.handle(player,packet(EoAction.BEGIN,EoIntentPacket.BEGIN_FLIGHT_SUBVIEW));rack=EoRackStations.get(world,RACK);
        ok(rack!=null&&rack.eo().hasSession(),"flight begin opens actual runtime without recursion");
    }
    static Vec3 hold(){
        action(EoAction.LASER);Vec3 point=rack.eoOrigin().add(rack.computeLookDir(rack.getBlockState()).scale(100));
        OpticalVisibilityService.acquisitionPoint=point;action(EoAction.TRACK);
        ok(point.equals(pod.eo().laserHoldPoint())&&point.equals(rack.eo().laserHoldPoint()),"accepted F immediately pins both real runtime and rack mirror");
        return point;
    }
    static void step(int n,boolean rackFirst){for(int i=0;i<n;i++){
        world.time++;if(rackFirst){rack.eo().tick(world);pod.eo().tick(world);}else{pod.eo().tick(world);rack.eo().tick(world);}
    }}
    static void inventorySync(){
        setup(LaserPodRackScan.KIND_VIKHR);hold();step(8,true);
        ok(rack.eoFireReady(world)&&pod.syncs==0&&pod.refreshes==0,"readiness alone leaves the physical pod inventory untouched");
        OpticalWeaponService.failFire=true;action(EoAction.FIRE);
        ok(OpticalWeaponService.fires==1&&pod.syncs==0&&pod.refreshes==0,"failed Vikhr launch sends no inventory update");
        OpticalWeaponService.failFire=false;action(EoAction.FIRE);
        ok(OpticalWeaponService.fires==2&&pod.eo().sourceId().equals(OpticalWeaponService.firedContext.laserSourceId()),
                "successful retry uses the same authorized physical source");
        ok(pod.refreshes==1&&pod.syncs==1&&pod.syncedRevision==1&&player.getUUID().equals(pod.syncedTo),
                "one refreshed Vikhr inventory reaches the physical pod operator");
        action(EoAction.FIRE);
        ok(OpticalWeaponService.fires==2&&pod.syncs==1&&pod.refreshes==1,"cooldown rejection cannot duplicate the update");
        setup(LaserPodRackScan.KIND_VIKHR);hold();step(8,false);
        OpticalWeaponService.lastTube=true;action(EoAction.FIRE);OpticalWeaponService.lastTube=false;
        ok(!rack.usable()&&pod.refreshes==1&&pod.syncs==1&&player.getUUID().equals(pod.syncedTo),
                "the last release syncs 0/6 to the original pod even though the rack is no longer usable");
        setup((byte)1);hold();step(8,false);action(EoAction.FIRE);
        ok(OpticalWeaponService.fires==1&&pod.syncs==0&&pod.refreshes==0,"another successful laser weapon leaves the inventory alone");
    }
    public static void main(String[] args){
        inventorySync();
        setup();world.entities.remove(POD);action(EoAction.LASER);
        ok("NO POD".equals(LaserLockLedger.find(world,player.getUUID()).reason()),"missing hardware has a separate refusal");
        setup();pod.setUser(UUID.randomUUID());action(EoAction.LASER);
        ok("BUSY".equals(LaserLockLedger.find(world,player.getUUID()).reason()),"occupied pod stays with its operator");
        setup();Vec3 point=hold();step(8,true);
        ok(spot()!=null&&point.equals(spot().point()),"rack-first ticking publishes the exact point through the real pod");
        ok(!rack.isLasing()&&OpticalLaserSources.get(world,rack.eo().sourceId(),rack.eo().laserCode())==null,"real rack runtime cannot publish its own emitter");
        ok(rack.eoFireReady(world),"real runtime context and real bridge permit valid physical-source release");
        rack.eo().send(player);ok(EoNetwork.last.fireReady&&EoNetwork.last.laserEnabled&&point.equals(EoNetwork.last.laserHold),"send/fireReady/delegate interaction returns consistent held state without recursion");
        action(EoAction.UNTRACK);ok(spot()==null&&pod.eo().laserHoldPoint()==null&&rack.eo().laserHoldPoint()==null,"G crosses bridge and clears actual source plus both points immediately");
        ok(!rack.eoFireReady(world),"G revokes cached rack release before another tick");

        setup();point=hold();step(8,false);ok(rack.eoFireReady(world),"physical-first order has same release result");
        pod.canAim=false;world.time++;ok(!rack.eoFireReady(world),"first call in new tick invalidates physical bounds before stale release");
        ok(spot()==null&&!pod.eo().laserEnabled()&&pod.eo().laserHoldPoint()==null,"canFire ticks actual runtime and withdraws source immediately");
        ok("OUT FOV".equals(LaserLockLedger.find(world,player.getUUID()).reason()),"physical gimbal limit reaches HUD");
        rack.eo().tick(world);ok(!rack.eo().laserEnabled()&&rack.eo().laserHoldPoint()==null,"rack mirror is cleared after delegate bounds failure");

        setup();point=hold();step(8,true);action(EoAction.EXIT);
        ok(!rack.eo().hasSession()&&!rack.eoFireReady(world),"EXIT closes real rack launch authority");
        ok(pod.eo().laserEnabled()&&point.equals(pod.eo().laserHoldPoint()),"EXIT preserves established physical fixed mission");
        for(int i=0;i<100;i++){world.time++;pod.eo().tick(world);}
        ok(spot()!=null&&point.equals(spot().point()),"physical hold continues over 60 ticks without rack session");
        nonce=UUID.randomUUID();seq=0;EoStations.handle(player,packet(EoAction.BEGIN,EoIntentPacket.BEGIN_FLIGHT_SUBVIEW));rack=EoRackStations.get(world,RACK);
        ok(point.equals(rack.eo().laserHoldPoint())&&rack.eoLaserDelegate()==pod.eo(),"reopened rack runtime resumes same real mission");
        step(8,true);ok(rack.eoFireReady(world),"reopened flight view rebuilds authorized launch context");
        action(EoAction.LASER);ok(spot()==null&&!pod.eo().laserEnabled()&&!rack.eo().laserEnabled(),"L off clears source and both real interacting runtimes");
        ok(!rack.eoFireReady(world),"L off immediately denies prior release context");
        setup();action(EoAction.LASER);step(8,true);
        ok(spot()!=null&&pod.eo().laserHoldPoint()==null,"free beam has a real, unpinned return");
        Vec3 free=spot().point();
        action(EoAction.EXIT);
        ok(pod.eo().laserEnabled()&&free.equals(pod.eo().laserHoldPoint()),"exit pins the last physical return");
        for(int i=0;i<5;i++){world.time++;pod.eo().tick(world);ok(spot()!=null&&spot().tick()==world.time,"background physical emitter refreshes every tick");}
        OpticalVisibilityService.laserBlocked=true;world.time++;pod.eo().tick(world);
        var blocked=LaserLockLedger.find(world,player.getUUID());
        ok(blocked.active()&&blocked.point()==null&&"BLOCKED".equals(blocked.reason()),"obstruction revokes point but not switch state");
        System.out.println("Independent full-runtime/flight-link review: "+checks+" assertions passed");
    }
}
