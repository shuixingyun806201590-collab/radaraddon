package field92probe;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.damage.LimbArmor;
import com.yourname.radaraddon.limb.damage.LimbDebrisEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackArmor;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/**
 * One isolated damage trial, not a combat take. Launches an AP shot at a real moving hinge. For the tank, injects
 * one point of CBC block damage into the actual AI core, not an impact event. No state edits or synthetic effects.
 */
public final class BreakCheck {
    private static int start=-1, broken=-1, attempts, lastShot=-100;
    // Leave the large hull in range for a full incremental scan on the software-rendered client.
    private static final int INTERVAL=124;
    private static long hits;
    private static boolean done;
    private static UUID shot, turret, hull;
    private static Vec3 center;
    private BreakCheck() {}

    /** Once per server tick after both hulls have been assembled. Earlier setup ticks are immaterial. */
    public static boolean tick(ServerLevel level,ServerPlayer player,int age,long walkerId,long tankId) {
        if(done)return true;
        if(!level.getServer().isSameThread() || player.serverLevel()!=level || walkerId<=0 || tankId<=0 || walkerId==tankId)
            throw failure("expected distinct live hulls and a server-thread observer");
        if(start<0) {
            start=age;
            hits=LimbArmor.hits;
            RadarAddonMod.LOGGER.info("[BreakCheck] controlled damage only, walker={} tank={} start={}",walkerId,tankId,age);
        }
        if(age-start>INTERVAL+100)throw failure("deadline, AP attempts="+attempts+" break="+broken+" turret="+turret+" hull="+hull);
        if(age-start<20)return false;
        if(broken<0) {
            Object ship=VsPhysics.loadedShipById(level,walkerId);
            if(ship==null)throw failure("walker gone before AP test");
            List<LimbBaseBlockEntity> bases=new ArrayList<>();
            CrewShipScan.forEach(level,ship,be->{if(be instanceof LimbBaseBlockEntity leg && leg.assembled())bases.add(leg);});
            for(var leg:bases) {
                int at=leg.damage().core().broken();
                if(at<0)continue;
                if(shot==null || LimbArmor.hits<=hits || leg.damage().core().hp(at)>0)
                    throw failure("unrelated or pre-existing broken joint "+((BlockEntity)leg).getBlockPos());
                var debris=level.getEntitiesOfClass(LimbDebrisEntity.class,
                        new AABB(VsPhysics.worldPos(ship),VsPhysics.worldPos(ship)).inflate(64),
                        e->((Entity)e).tickCount<=4 && !((Entity)e).isRemoved() && !e.states().isEmpty());
                if(debris.isEmpty())throw failure("broken joint without native debris");
                broken=age;
                RadarAddonMod.LOGGER.info("[BreakCheck] AP clip age={} tick={} ship={} base={} part={} hp={} debris={} latestTestShot={}",
                        age,level.getGameTime(),walkerId,((BlockEntity)leg).getBlockPos(),at,leg.damage().core().hp(at),
                        ((Entity)debris.get(0)).getUUID(),shot);
                return false;
            }
            if(age-lastShot>=8 && attempts<6 && !bases.isEmpty())launch(level,ship,bases,age);
            if(attempts==6 && age-lastShot>8)throw failure("AP missed all hinges");
            return false;
        }
        int elapsed=age-broken;
        if(elapsed<INTERVAL)return false;
        if(center==null) {
            if(elapsed>INTERVAL+10)throw failure("missed casualty window");
            Object tank=VsPhysics.loadedShipById(level,tankId);
            if(tank==null)throw failure("tank already gone before damage trial");
            var cores=new ArrayList<GroundCoreBlockEntity>();
            CrewShipScan.forEach(level,tank,be->{if(be instanceof GroundCoreBlockEntity core)cores.add(core);});
            if(cores.size()!=1)throw failure("ground core count="+cores.size());
            BlockEntity core=cores.get(0);
            if(core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD))throw failure("tank already dead");
            center=VsPhysics.worldPos(tank);
            RadarAddonMod.LOGGER.info("[BreakCheck] controlled CBC BLOCK_DAMAGE 1 (direct core, not fired) age={} tick={} ship={} pos={}",
                    age,level.getGameTime(),tankId,core.getBlockPos());
            CreateBigCannons.BLOCK_DAMAGE.damageBlock(core.getBlockPos(),1,core.getBlockState(),level);
            if(!core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD))throw failure("no native catastrophic latch");
        }
        // A new entity can be pending insertion for the remainder of the current server tick.
        var pieces=level.getEntitiesOfClass(ThrownTurretEntity.class,new AABB(center,center).inflate(96),
                e->e.sourceShipId()==tankId && !((Entity)e).isRemoved() && e.snapshot()!=null && !e.snapshot().parts().isEmpty());
        for(var e:pieces) {
            if(e.sourceGunId()!=null && e.hullSmokeUntil()==0)turret=((Entity)e).getUUID();
            if(e.sourceGunId()==null && e.hullSmokeUntil()>level.getGameTime())hull=((Entity)e).getUUID();
        }
        if(elapsed<INTERVAL+10)return false;
        if(turret==null || hull==null || turret.equals(hull))throw failure("handover missing turret="+turret+" smoking hull="+hull);
        RadarAddonMod.LOGGER.info("[BreakCheck] PASS damage only age={} tank={} turret={} smokingHull={} interval={}",
                age,tankId,turret,hull,INTERVAL);
        done=true;
        return true;
    }

    private static void launch(ServerLevel level,Object ship,List<LimbBaseBlockEntity> legs,int age) {
        Vec3 origin=VsPhysics.worldPos(ship), aim=null;
        double best=0;
        // Prefer an exposed, non-terminal hinge. Use the same live part transform as the damage system.
        for(var leg:legs) {
            var parts=leg.boundParts();
            for(int i=0;i<parts.size();i++) {
                var part=parts.get(i);
                if(part==null || ((Entity)part).isRemoved() || part.getContraption()==null)continue;
                for(var cell:part.getContraption().getBlocks().entrySet()) {
                    if(!LimbArmor.joint(cell.getValue().state()))continue;
                    Vec3 p=VsPhysics.pointToWorld(ship,part.toGlobalVector(Vec3.atCenterOf(cell.getKey()),1),false);
                    if(p==null || !Double.isFinite(p.lengthSqr()))continue;
                    double score=p.subtract(origin).horizontalDistance()+(i+1<parts.size()?12:0)+(leg.tentacle()?0:8);
                    if(score>best){best=score;aim=p;}
                }
            }
        }
        if(aim==null)return;
        Vec3 out=aim.subtract(origin).multiply(1,0,1).normalize().add(0,.45+.24*attempts,0).normalize();
        Vec3 from=aim.add(out.scale(10));
        if(!level.hasChunkAt(BlockPos.containing(from)))throw failure("AP launch outside loaded area");
        var type=BuiltInRegistries.ENTITY_TYPE.get(new ResourceLocation("createbigcannons","ap_shot"));
        if(!(type.create(level) instanceof AbstractBigCannonProjectile ap) || TrackArmor.roundOf(ap,true)!=0)
            throw failure("CBC AP shot type unavailable");
        // Keep inherited Minecraft members on their mapped owners for the standalone Forge renamer.
        Projectile round=ap;
        round.setPos(from);
        ap.setChargePower(12);
        round.shoot(-out.x,-out.y,-out.z,12,0);
        if(!level.addFreshEntity(round) || round.isRemoved())throw failure("CBC AP insertion rejected");
        shot=round.getUUID();attempts++;lastShot=age;
        RadarAddonMod.LOGGER.info("[BreakCheck] launch native CBC AP test projectile={} age={} tick={} from={} hinge={} attempt={}",
                shot,age,level.getGameTime(),from,aim,attempts);
    }

    private static IllegalStateException failure(String what) {
        return new IllegalStateException("[BreakCheck] "+what);
    }
}
