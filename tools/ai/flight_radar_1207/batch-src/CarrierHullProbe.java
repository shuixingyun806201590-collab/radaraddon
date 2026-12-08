package flightbench;

import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.world.ChunkFreeWeapons;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Real rack release while the original F15 control session continues; no projectile motion writes. */
@Mod.EventBusSubscriber(modid="hsebenchprobe")
public final class CarrierHullProbe {
    static BlockPos rack;
    static Entity round;
    static boolean capturing, prepared, fired;
    public static boolean passed;
    static int fireTick;
    static Vec3 birth;
    static void log(String s) { FlightRadarProbe.log("CARRIER " + s); }
    public static void prepare(ServerLevel level, Object carrier) {
        if (prepared) return;
        var bounds = VsPhysics.localBounds(carrier);
        rack = new BlockPos((int)Math.floor((bounds.f_82288_+bounds.f_82291_)/2),
                (int)Math.ceil(bounds.f_82292_)+4, (int)Math.floor((bounds.f_82290_+bounds.f_82293_)/2));
        if (level.m_7726_().m_7131_(rack.m_123341_()>>4,rack.m_123343_()>>4)==null)
            throw new IllegalStateException("rack storage chunk is not already loaded");
        var block = FleetRegistry.LAUNCHERS.get(FleetLauncherKind.KH31P_RACK).get();
        if (!level.m_46597_(rack, block.m_49966_())) throw new IllegalStateException("rack placement failed");
        var launcher = (FleetLauncherBlockEntity) level.getExistingBlockEntity(rack);
        if (launcher == null || !launcher.reload()) throw new IllegalStateException("rack loading failed");
        if (VsPhysics.shipId(VsPhysics.shipAt(level,rack)) != VsPhysics.shipId(carrier))
            throw new IllegalStateException("rack is not on actual F15");
        prepared = true;
        log("MOUNT rack="+rack+" carrier="+VsPhysics.shipId(carrier)+" ammo="+launcher.ammo());
    }
    public static void tick(ServerLevel level, ServerPlayer player, Object carrier, int tick, double speed) {
        if (!prepared) return;
        if (!fired && tick>=950 && tick<1150 && speed>=200) {
            Vec3 at=VsPhysics.pointToWorld(carrier,Vec3.m_82512_(rack),false);
            BlockPos cell=BlockPos.m_274446_(at);
            if(level.m_7726_().m_7131_(cell.m_123341_()>>4,cell.m_123343_()>>4)!=null
                    || level.m_143340_(cell)) return;
            Vec3 local=VsPhysics.directionToLocal(carrier,VsPhysics.linearVelocity(carrier),false);
            Direction facing=Math.abs(local.f_82479_)>Math.abs(local.f_82481_)
                    ? (local.f_82479_>0?Direction.EAST:Direction.WEST)
                    : (local.f_82481_>0?Direction.SOUTH:Direction.NORTH);
            Vec3 direction=switch(facing){case EAST->new Vec3(1,0,0);case WEST->new Vec3(-1,0,0);
                case SOUTH->new Vec3(0,0,1);default->new Vec3(0,0,-1);};
            direction=VsPhysics.directionToWorld(carrier,direction,false).m_82541_();
            var state=level.m_8055_(rack).m_61124_(FleetLauncherBlock.FACING,facing);
            level.m_46597_(rack,state);
            Object target=VsPhysics.shipById(level,FlightRadarProbe.targetShip);
            Vec3 aim=at.m_82549_(direction.m_82490_(800));
            var rotation=new org.joml.Quaterniond().rotationTo(new org.joml.Vector3d(0,0,1),
                    new org.joml.Vector3d(direction.f_82479_,direction.f_82480_,direction.f_82481_));
            if(target==null||!VsPhysics.teleportPose(level,target,aim,rotation))
                throw new IllegalStateException("target placement failed: target="+target+" aim="+aim+" reasonable="+VS2ShipOps.isReasonableWorldPos(aim));
            // This is an isolated aerial hull collision case, not a ground-attack guidance claim.
            var launcher=(FleetLauncherBlockEntity)level.getExistingBlockEntity(rack);
            launcher.getPersistentData().m_128362_("NavalLoader",player.m_20148_());
            fired=true;fireTick=tick;capturing=true;
            boolean accepted;
            try{accepted=com.yourname.radaraddon.LaserPodRackScan.fire(level,rack);}finally{capturing=false;}
            log("FIRE t="+tick+" accepted="+accepted+" joined="+(round!=null)+" mps="+speed
                    +" full=false ticking=false rackWorld="+at+" target="+aim+" targetShip="+FlightRadarProbe.targetShip);
            if(!accepted||round==null)throw new IllegalStateException("real rack release failed");
        }
        if(!fired&&tick==1150)log("INCOMPLETE no qualified unloaded high-speed release window");
        if(round==null)return;
        int dt=tick-fireTick;
        if(dt<=20||dt%20==0&&dt<=200)log("ROUND dt="+dt+" uuid="+round.m_20148_()+" pos="+round.m_20182_()
                +" delta="+round.m_20182_().m_82554_(birth)+" removed="+round.m_213877_()+" carrierMps="+speed
                +" launchShip="+com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(round)+" "+ChunkFreeWeapons.report(level));
        if(dt==80||dt==160){
            int destroyed=0,unknown=0;
            for(BlockPos b:FlightRadarProbe.targetBlocks){
                var chunk=level.m_7726_().m_7131_(b.m_123341_()>>4,b.m_123343_()>>4);
                if(chunk==null)unknown++;else if(chunk.m_8055_(b).m_60795_())destroyed++;
            }
            boolean terminal=round.getPersistentData().m_128471_("radaraddon_destruction_terminal");
            passed |= terminal && destroyed>0;
            log("RESULT dt="+dt+" terminal="+terminal+" destroyed="+destroyed+"/"+FlightRadarProbe.targetBlocks.size()
                    +" unavailable="+unknown+" passed="+passed);
        }
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if(!capturing||!"radaraddon:kh31p_missile".equals(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(event.getEntity().m_6095_()))))return;
        if(round!=null)throw new IllegalStateException("duplicate rack spawn");
        round=event.getEntity();birth=round.m_20182_();
        log("BIRTH uuid="+round.m_20148_()+" pos="+birth+" age="+round.f_19797_+" launchShip="+com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(round));
    }
}
