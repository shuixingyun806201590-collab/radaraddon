package com.yourname.radaraddon.crew.client;

import com.simibubi.create.content.contraptions.ContraptionType;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** One visible rigid section. Create decorations only contribute baked geometry, never interactive rows. */
final class CrewPreviewPart {
    final long hull;
    final BlockPos origin;
    final ControlledContraptionEntity decoration;
    final Vector3d min=new Vector3d(Double.POSITIVE_INFINITY), max=new Vector3d(Double.NEGATIVE_INFINITY);
    int end;

    CrewPreviewPart(long hull, BlockPos origin, ControlledContraptionEntity decoration) {
        this.hull=hull;
        this.origin=origin;
        this.decoration=decoration;
    }
    static long parent(ClientLevel level,ControlledContraptionEntity e) {
        if (e.isRemoved() || e.getClass()!=ControlledContraptionEntity.class) return 0;
        var c=e.getContraption();
        if (c==null || c.anchor==null || !level.hasChunkAt(c.anchor)) return 0;
        var type=c.getType();
        if (type!=ContraptionType.PISTON && type!=ContraptionType.PULLEY && type!=ContraptionType.GANTRY
                && type!=ContraptionType.ELEVATOR && type!=ContraptionType.BEARING && type!=ContraptionType.CLOCKWORK) return 0;
        // Require an actual shipyard anchor. Proximity to the vehicle never establishes membership.
        if (!VsPhysics.isShipyardBlock(level,c.anchor)) return 0;
        return VsPhysics.shipId(VsPhysics.shipAt(level,c.anchor));
    }
    void include(int x,int y,int z) {
        min.x=Math.min(x,min.x); min.y=Math.min(y,min.y); min.z=Math.min(z,min.z);
        max.x=Math.max(x+1,max.x); max.y=Math.max(y+1,max.y); max.z=Math.max(z+1,max.z);
    }
    private Vector3d world(Object ship,int x,int y,int z,float partial,boolean yard) {
        Vec3 p=new Vec3(origin.getX()+x,origin.getY()+y,origin.getZ()+z);
        if (decoration!=null) p=decoration.toGlobalVector(p,partial);
        if (yard) p=VsPhysics.pointToWorld(ship,p,true);
        return p==null ? null : new Vector3d(p.x,p.y,p.z);
    }
    Matrix4d frame(ClientLevel level,Object ship,float partial) {
        if (ship==null) return null;
        boolean yard=true;
        if (decoration!=null) {
            if (parent(level,decoration)!=hull) return null;
            var base=BlockPos.containing(decoration.getAnchorVec());
            yard=VsPhysics.isShipyardBlock(level,base);
            if (yard && VsPhysics.shipId(VsPhysics.shipAt(level,base))!=hull) return null;
        }
        return CrewPreviewMath.basis(world(ship,0,0,0,partial,yard),world(ship,1,0,0,partial,yard),
                world(ship,0,1,0,partial,yard),world(ship,0,0,1,partial,yard));
    }
}
