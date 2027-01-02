package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Parallel captures share the build origin. Only cells accepted by the glue search can move. */
final class PitchParts {
    private final Map<PitchGroup,TurretContraption> children=new LinkedHashMap<>();

    PitchParts(ServerLevel level,BlockPos origin,List<PitchGroup> groups,List<BlockPos> taken,List<BlockPos> live){
        for(var g:groups){
            List<BlockPos> blocks=new ArrayList<>();
            taken.removeIf(pos->{
                if(!g.cells.contains(pos.subtract(origin)) || level.getBlockState(pos).getBlock() instanceof TurretRotorBlock)return false;
                blocks.add(pos);
                return true;
            });
            var child=new TurretContraption();
            child.fillFromWorld(level,origin,blocks);
            for(var p:live)if(g.cells.contains(p.subtract(origin)))child.addStandIn(p,level.getBlockState(p));
            if(!child.getBlocks().isEmpty()){
                child.fitBounds();
                children.put(g,child);
            }
        }
    }

    boolean empty(){return children.isEmpty();}

    void spawn(ServerLevel level,BlockPos ring,Vec3 anchor,double[] orientation,List<BlockPos> live){
        for(var entry:children.entrySet()){
            var group=entry.getKey();
            var body=entry.getValue();
            // Stand-ins stay live at their original positions.
            var keep=new HashMap<BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo>();
            for(var p:live){
                var local=p.subtract(body.anchor);
                var info=body.getBlocks().remove(local);
                if(info!=null)keep.put(local,info);
            }
            body.removeBlocksFromWorld(level,BlockPos.ZERO);
            body.getBlocks().putAll(keep);
            var part=CranePartEntity.create(level,body,anchor);
            part.getPersistentData().putBoolean("RingPitchChild",true);
            group.partId=part.getUUID();
            group.part=part;
            part.setOwner(ring);
            part.setPose(anchor,orientation);
            level.addFreshEntity(part);
        }
    }

    static void pose(TurretRingBlockEntity ring,double yaw){
        for(var g:ring.groups()){
            if(g.partId==null)continue;
            if((g.part==null || !g.part.isAlive()) && ring.getLevel() instanceof ServerLevel sl &&
               sl.getEntity(g.partId) instanceof CranePartEntity p && ring.getBlockPos().equals(p.owner()))g.part=p;
            if(g.part==null || !g.part.isAlive())continue;
            var offset=g.turn(Vec3.ZERO);
            double[] parent=ring.partRotation(yaw);
            double[] d=CraneRigMath.rotate(parent,offset.x,offset.y,offset.z);
            g.part.beforePose();
            g.part.setPose(ring.partAnchor(yaw).add(d[0],d[1],d[2]),CraneRigMath.mul(parent,g.rotation()));
        }
    }

    static boolean canRestore(ServerLevel level,BlockPos ring,BlockPos origin,CranePartEntity parent,List<PitchGroup> groups){
        for(var g:groups)if(g.partId!=null){
            if(parent==null || !parent.isAlive() || parent.getContraption()==null ||
                    !(level.getEntity(g.partId) instanceof CranePartEntity p) || p==parent || !p.isAlive()
                    || !ring.equals(p.owner()) || p.getContraption()==null)return false;
            for(var cell:p.getContraption().getBlocks().keySet())
                if(!level.hasChunkAt(origin.offset(cell)))return false;
        }
        return true;
    }

    static boolean restore(ServerLevel level,BlockPos ring,BlockPos origin,CranePartEntity parent,List<PitchGroup> groups){
        if(!canRestore(level,ring,origin,parent,groups))return false;
        recover(level,ring,origin,parent,groups);
        return true;
    }

    static void recover(ServerLevel level,BlockPos ring,BlockPos origin,CranePartEntity parent,List<PitchGroup> groups){
        for(var g:groups){
            if(g.partId!=null){
                if(!(level.getEntity(g.partId) instanceof CranePartEntity child) || !child.isAlive()
                        || !ring.equals(child.owner()) || child==parent || child.getContraption()==null)continue;
                if(parent!=null && parent.isAlive() && parent.getContraption()!=null){
                    var c=parent.getContraption();
                    TurretStorageDrops.transfer(child.getContraption(),c);
                    c.getBlocks().putAll(child.getContraption().getBlocks());
                    c.invalidateColliders();
                    if(c instanceof TurretContraption tower)tower.fitBounds();
                    child.setOwner(null);
                    child.discard();
                }else{
                    child.snapPose(Vec3.atLowerCornerOf(origin),CraneRigMath.IDENTITY);
                    child.setOwner(null);
                    child.disassemble();
                }
            }
            g.partId=null;
            g.part=null;
            g.angle=g.prevAngle=0;
        }
    }
}
