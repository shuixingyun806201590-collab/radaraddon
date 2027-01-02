package com.yourname.radaraddon.tank;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.MountedAircraftCannonContraption;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** All camera candidates are tested in world space, including carried blocks. */
final class TankOptics {
    private final Map<AbstractContraptionEntity,TankPartExtent> parts=new IdentityHashMap<>();
    private ServerLevel level;
    private Object ship;
    private AABB bounds;
    private Vec3 lens;
    private long refresh;
    Vec3 pivot,axis,origin;
    float radius;
    int cooling;

    Vec3 choose(ServerLevel level,Object ship,TankTopology rig,TurretRingBlockEntity ring,
                BlockEntity mount,String selected,Vec3 centre,Vec3 forward,Vec3 up) {
        this.level=level;
        this.ship=ship;
        long now=level.getGameTime();
        if(now>=refresh){parts.clear();refresh=now+20;}
        for(var p:parts.values())p.active=false;
        bounds=null;
        lens=axis=origin=null;
        cooling=0;
        if(ring!=null){
            include(ring.part());
            for(var group:ring.groups())include(group.child());
            boolean found=false;
            for(var rc:ring.mountedCannonsView()){
                var gun=rc.entity();
                if(gun==null || !gun.isAlive() || gun.getContraption()==null)continue;
                include(gun);
                if(gun.getContraption() instanceof MountedAircraftCannonContraption ac)
                    cooling=Math.max(cooling,ac.coolingPercent());
                if(!found && (axis==null || selected.equals(TurretWeaponCatalog.key(ring,rc)))){
                    aim(gun);
                    found=selected.equals(TurretWeaponCatalog.key(ring,rc));
                }
            }
        }else if(mount!=null){
            var bank=rig.bank(mount);
            if(bank!=null){
                include(bank.shell());
                for(var other:bank.mounts())include(CannonScopeAim.contraptionOf(other));
            }
            var gun=CannonScopeAim.contraptionOf(mount);
            include(gun);
            if(gun!=null && gun.isAlive() && gun.getContraption()!=null)aim(gun);
        }
        parts.values().removeIf(p->!p.active);
        if(bounds==null)bounds=new AABB(centre,centre).inflate(.75);
        pivot=bounds.getCenter().add(0,bounds.getYsize()*.5+.75,0);
        radius=(float)Math.min(24,Math.hypot(bounds.getXsize(),bounds.getZsize())*.5);
        Vec3 bore=axis==null?forward:axis;
        if(lens!=null){
            Vec3 result=probe(lens.add(bore.scale(.65)),bore,3);
            if(result!=null)return result;
        }
        Vec3 right=bore.cross(up).normalize();
        Vec3 base=(origin==null?centre:origin).add(up.scale(.63)).add(bore.scale(.8));
        for(int sign=1;sign>=-1;sign-=2){
            Vec3 result=probe(base.add(right.scale(sign*1.12)),bore,12);
            if(result!=null)return result;
        }
        Vec3 roof=probe(pivot,up,12);
        return roof==null?pivot:roof;
    }

    private void aim(PitchOrientedContraptionEntity gun){
        Vec3 look=CannonScopeAim.worldLookFromPoce(gun,1,ship);
        if(look==null || look.lengthSqr()<.5)return;
        axis=look.normalize();
        origin=world(gun, new Vec3(.5,.5,.5));
    }

    private Vec3 world(AbstractContraptionEntity e,Vec3 local){
        Vec3 p=e.toGlobalVector(local,1);
        var part=parts.get(e);
        return part!=null && part.yard ? VsPhysics.pointToWorld(ship,p,false):p;
    }

    private void include(AbstractContraptionEntity e){
        if(e==null || !e.isAlive() || e.getContraption()==null)return;
        var part=parts.get(e);
        if(part==null){
            part=new TankPartExtent();
            part.yard=ship!=null && VsPhysics.isShipyardBlock(level,e.blockPosition());
            for(var entry:e.getContraption().getBlocks().entrySet()){
                var state=entry.getValue().state();
                if(state.isAir())continue;
                var id=ForgeRegistries.BLOCKS.getKey(state.getBlock());
                if(id!=null){
                    String path=id.getPath();
                    if(path.contains("sight") || path.contains("scope") || path.contains("periscope")
                            || path.contains("targeting_pod") || path.contains("optic"))part.lens=entry.getKey();
                }
                AABB cell=new AABB(entry.getKey());
                part.box=part.box==null?cell:part.box.minmax(cell);
            }
            parts.put(e,part);
        }
        part.active=true;
        if(lens==null && part.lens!=null)lens=world(e,Vec3.atCenterOf(part.lens));
        var b=part.box;
        if(b==null)return;
        for(int i=0;i<8;i++){
            Vec3 p=world(e,new Vec3((i&1)==0?b.minX:b.maxX,(i&2)==0?b.minY:b.maxY,(i&4)==0?b.minZ:b.maxZ));
            if(p!=null)bounds=bounds==null?new AABB(p,p):bounds.minmax(new AABB(p,p));
        }
    }

    private Vec3 probe(Vec3 start,Vec3 step,int count){
        for(int i=0;i<=count;i++){
            Vec3 p=start.add(step.scale(.35*i));
            if(clear(p) && clear(p.add(step.scale(.35))) && clear(p.add(step.scale(.8))))return p;
        }
        return null;
    }

    private boolean clear(Vec3 point){
        Vec3 local=ship==null?point:VsPhysics.pointToLocal(ship,point,false);
        if(local==null || solid(point) || ship!=null && solid(local))return false;
        for(var entry:parts.entrySet()){
            var part=entry.getValue();
            if(part.box==null)continue;
            var entity=entry.getKey();
            Vec3 cell=entity.toLocalVector(part.yard?local:point,1);
            if(!part.box.contains(cell))continue;
            var info=entity.getContraption().getBlocks().get(BlockPos.containing(cell));
            if(info!=null && !info.state().isAir())return false;
        }
        return true;
    }

    private boolean solid(Vec3 p){
        BlockPos at=BlockPos.containing(p);
        if(!level.hasChunkAt(at))return true;
        var state=level.getBlockState(at);
        return !state.isAir() && !state.getCollisionShape(level,at).isEmpty();
    }
}
