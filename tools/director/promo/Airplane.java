package field92probe;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.compat.taov.TaovBuildScope;
import com.yourname.radaraddon.vs2.KinematicShipVelocity;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Quaterniond;

/** One native TAOV airframe. Keep the hull in range for the entire take and both exports. */
final class Airplane {
    private static final String KEY="default:noxes-FOX2";
    private static final int IN=242, OUT=441;
    private static long id;
    private static int spawned;
    private static boolean ready;
    private static Object original;
    private static Vec3 previous;
    private static BlockPos managerAt;

    static boolean ready(){return ready;}
    static long id(){return id;}

    // Constant pass speed of 22.4 blocks/s between the in- and out-ramps.
    // The centre clears the line at r=325. The aircraft climbs out behind the wide camera.
    private static Vec3 path(double t){
        t=Math.max(IN,Math.min(OUT,t));
        double x=6-1.12*(t-325);
        if(t<254)x-=1.12*(254-t)*(254-t)/24;
        if(t>389)x+=1.12*(t-389)*(t-389)/104;
        double climb=Math.max(0,Math.min(1,(-x-56)/37));
        double y=18+.0023*(x-6)*(x-6)+40*climb*climb*(3-2*climb);
        return new Vec3(Stage.X+x,Stage.Y+y,Stage.Z-3);
    }

    private static void spawn(ServerLevel level,int age){
        var template=CampaignBodies.find(KEY);
        if(template==null || !TaovAiBridge.isSchematicLoaded(template.namespace+"-"+template.name))
            throw new IllegalStateException("Missing TAOV aircraft "+KEY);
        Vec3 at=path(IN);
        if(!level.hasChunkAt(BlockPos.containing(at)) || !TaovAiBridge.ensurePoolSlot(level))
            throw new IllegalStateException("No aircraft staging slot");
        var board=AIVehicleBlackboard.getDefault();
        board.namespace=template.namespace;
        board.name=template.name;
        board.type=template.vehicleType;
        board.profession=template.profession;
        board.strength=template.strengthReference;
        board.team="gv_ground";
        board.maxTime=-1;
        board.isInBattle=false;
        board.dropLoots=false;
        board.generateDistance=4000;
        board.targetingType=AITargetingTypes.NORMAL;
        AISpawnResult result;
        TaovBuildScope.enter(level);
        try{result=TaovAISpawningUtils.spawnVehicleFromUnit(template,at,level,board);}
        finally{TaovBuildScope.exit(level);}
        if(result==null || result.status!=AISpawnResult.Status.SUCCESS || result.id<=0)
            throw new IllegalStateException("Aircraft spawn rejected "+KEY);
        id=result.id;
        spawned=age;
        original=AIServer.MANAGER.getShipOf(id).orElse(null);
        if(id==Walker.id() || original==null || !VsPhysics.isShipInDimension(level,original)
                || !VsPhysics.setStatic(original,true))
            throw new IllegalStateException("Aircraft identity or hold failed "+id);
        Board.note("fighter "+KEY+" ship="+id+" staged at "+at);
    }

    // The FOX2 schematic has its own manager lifetime (141 evaluations).
    // TAOV checks this independently of AI_INFO.maxTime. Keep only the
    // isolated airframe alive, leaving damage and the pool checks intact.
    private static void maintain(ServerLevel world,Object ship,int age,boolean first){
        var yard=VsPhysics.shipLevel(world,ship);
        if(!(ExistingBlockEntities.get(yard,managerAt) instanceof AIManagerBlockEntity manager)
                || VsPhysics.shipId(VsPhysics.shipAt(yard,managerAt))!=id)
            throw new IllegalStateException("Aircraft manager identity changed "+id);
        var info=manager.aiNetwork().map(n->n.getAttachedData().get(TaovAISpawningUtils.AI_INFO)).orElse(null);
        if(info==null || !KEY.equals(info.namespace+":"+info.name))
            throw new IllegalStateException("Aircraft blueprint identity changed "+id);
        int before=manager.lifetime();
        int max=info.maxTime;
        if(before!=-1)manager.setLifetime(-1);
        if(max!=-1)info.maxTime=-1;
        if(manager.lifetime()!=-1 || info.maxTime!=-1)
            throw new IllegalStateException("Aircraft timeout settings rejected "+id);
        if(first){
            Stage.metric("fighterInitialLifetime",before);
            Stage.metric("fighterLifetime",manager.lifetime());
            Stage.metric("fighterMaxTime",info.maxTime);
        }
        if(first || before!=-1 || max!=-1 || age%900==0)
            Board.note("fighter #"+id+" manager="+managerAt+" lifetime="+before+" -> "+manager.lifetime()
                    +" maxTime="+max+" -> "+info.maxTime);
    }

    // Inspect the installed blocks, never the template or a substitute mesh.
    private static boolean assembled(ServerLevel world,Object ship){
        var box=VsPhysics.localBounds(ship);
        if(box==null || box.getXsize()<5 || box.getZsize()<8)return false;
        int[] totals=new int[3];
        ExistingBlockEntities.forEach(VsPhysics.shipLevel(world,ship),BlockPos.containing(box.getCenter()),12,7,15,be->{
            var key=ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(be.getType());
            if(key==null)return;
            totals[0]++;
            if(be instanceof AIManagerBlockEntity)managerAt=be.getBlockPos().immutable();
            if(key.getPath().equals("far_missile_1rack"))totals[1]++;
            if(key.getPath().equals("fixed_cannon_mount"))totals[2]++;
        });
        if(totals[0]<12 || totals[1]+totals[2]==0 || managerAt==null)return false;
        maintain(world,ship,spawned,true);
        Stage.metric("fighterShipId",id);
        Stage.metric("fighterBlockEntities",totals[0]);
        Stage.metric("fighterMissileRacks",totals[1]);
        Stage.metric("fighterCannonMounts",totals[2]);
        Board.note("fighter ready "+KEY+" ship="+id+" yard="+box+" BE="+totals[0]+
                " racks="+totals[1]+" mounts="+totals[2]);
        return true;
    }

    static void tick(MinecraftServer srv,int age,int rec){
        if(!Board.enabled || !Walker.ready() || !Tanks.ready())return;
        ServerLevel level=srv.overworld();
        if(id==0)spawn(level,age);
        var pool=AIServer.MANAGER;
        if(pool.isInPool(id) || pool.getShipOf(id).orElse(null)!=original || pool.getLevelOf(id).orElse(null)!=level)
            throw new IllegalStateException("Aircraft was pooled or replaced "+id);
        Object ship=VsPhysics.loadedShipById(level,id);
        if(ship==null){
            if(ready || age-spawned>100)throw new IllegalStateException("Aircraft not resident "+id);
            return;
        }
        if(ready && age%30==0)maintain(level,ship,age,false);
        if(ready && (rec<IN || rec>OUT) && age%30!=0)return;
        if(!VsPhysics.isStaticHeld(id) || !VsPhysics.isStaticNow(ship))VsPhysics.setStatic(ship,true);
        Vec3 p=path(rec);
        Vec3 velocity=rec<=IN || rec>=OUT?Vec3.ZERO:path(rec+.5).subtract(path(rec-.5)).scale(20);
        double pitch=Math.atan2(velocity.y,Math.max(.001,velocity.horizontalDistance()));
        double bank=Math.toRadians(10)*Math.sin((rec-325)*.041)*Math.min(1,velocity.horizontalDistance()/22.4);
        // The blueprint nose is +Z in the shipyard. Use the same VS kinematic flight API as AcePilot.
        Quaterniond rotation=new Quaterniond().rotationY(-Math.PI/2).rotateX(-pitch).rotateZ(bank);
        if(!VS2ShipOps.teleportKinematic(level,ship,p,rotation,velocity))
            throw new IllegalStateException("Aircraft pose refused "+id);
        if(velocity==Vec3.ZERO)KinematicShipVelocity.remove(id);
        else KinematicShipVelocity.put(id,velocity);
        if(!ready && age-spawned>=12){
            ready=assembled(level,ship);
            if(!ready && age-spawned>100)throw new IllegalStateException("Aircraft blueprint incomplete "+id);
        }
        Vec3 measured=VsPhysics.worldPos(ship);
        if(measured==null || !Double.isFinite(measured.lengthSqr()))throw new IllegalStateException("Invalid aircraft position");
        if(rec>=245 && rec<=389){
            Vec3 delta=previous==null?Vec3.ZERO:measured.subtract(previous);
            if(measured.distanceToSqr(p)>9)throw new IllegalStateException("Aircraft diverged "+measured+" target="+p);
            Stage.event(rec,"AIR_PASS","fighter",id,"air_01",measured,delta,KEY);
            if(rec==245 || rec==307 || rec==325 || rec==345 || rec==389)
                Board.note("fighter #"+id+" r="+rec+" xyz="+measured+" delta="+delta);
        }
        previous=measured;
    }
}
