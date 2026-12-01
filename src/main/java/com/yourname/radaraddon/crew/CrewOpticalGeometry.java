package com.yourname.radaraddon.crew;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Shared client/server geometry of the exact carried cell; no nearby entity or unloaded-block search. */
public final class CrewOpticalGeometry {
    private CrewOpticalGeometry() {}
    public static CrewOpticalFrame frame(Level level,BlockPos original,AbstractContraptionEntity entity,BlockPos local,BlockState state,float partial,boolean render) {
        if(level==null || original==null || state==null || state.isAir()
            || entity!=null && (entity.level()!=level || entity.isRemoved() || entity.getContraption()==null || local==null)) return null;
        Direction face=RackVsLaunch.facing(state);BlockPos cell=entity==null?original:local;
        Vec3 forward=Vec3.atLowerCornerOf(face.getNormal());
        Vec3 point=new Vec3(cell.getX()+.5,cell.getY()-1,cell.getZ()+.5).add(forward.scale(2.6));
        if(state.getBlock() instanceof FleetLauncherBlock f && f.kind==FleetLauncherKind.KH38MT_RACK)
            point=Kh38Mount.seekerOrigin(cell,face);
        return frameAt(level,original,entity,local,state,point,partial,render);
    }
    /** A selected composite rail supplies its own local aperture, in the same exact source frame. */
    public static CrewOpticalFrame frameAt(Level level,BlockPos original,AbstractContraptionEntity entity,BlockPos local,BlockState state,Vec3 point,float partial,boolean render) {
        if(level==null||original==null||state==null||state.isAir()||!finite(point)
            ||entity!=null&&(entity.level()!=level||entity.isRemoved()||entity.getContraption()==null||local==null))return null;
        Direction face=RackVsLaunch.facing(state);
        Vec3 forward=Vec3.atLowerCornerOf(face.getNormal());
        Vec3 up=face.getAxis()==Direction.Axis.Y?new Vec3(0,0,-face.getStepY()):new Vec3(0,1,0);
        Vec3 origin=world(level,original,entity,point,partial,render);
        Vec3 f=world(level,original,entity,point.add(forward),partial,render);
        Vec3 u=world(level,original,entity,point.add(up),partial,render);
        if(!finite(origin)||!finite(f)||!finite(u)) return null;
        f=f.subtract(origin);u=u.subtract(origin);
        if(f.lengthSqr()<1e-10 || u.lengthSqr()<1e-10 || f.cross(u).lengthSqr()<1e-10) return null;
        f=f.normalize();u=f.cross(u).cross(f).normalize();
        return new CrewOpticalFrame(origin,f,u);
    }
    private static Vec3 world(Level level,BlockPos original,AbstractContraptionEntity entity,Vec3 point,float partial,boolean render) {
        if(entity!=null) {
            Vec3 moved=entity.toGlobalVector(point,partial);
            if(!finite(moved))return null;
            // Create may already supply a world point. Magnitude alone does not identify VS shipyard coordinates.
            Vec3 anchor=entity.toGlobalVector(Vec3.ZERO,partial);if(!finite(anchor))return null;
            if(!VsPhysics.isShipyardBlock(level,BlockPos.containing(anchor)))return moved;
            Object ship=VsPhysics.shipAt(level,original);return ship==null?null:VsPhysics.pointToWorld(ship,moved,render);
        }
        Object ship=VsPhysics.shipAt(level,original);return ship==null?point:VsPhysics.pointToWorld(ship,point,render);
    }
    private static boolean finite(Vec3 v) { return v!=null&&Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z); }
}
