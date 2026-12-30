package com.yourname.radaraddon.server;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.network.VesselSnapshot;
import com.yourname.radaraddon.vessel.VesselPose;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.Ship;

final class VesselPart {
    final VesselSnapshot data;
    AbstractContraptionEntity entity;
    private final Quaternionf q=new Quaternionf();
    private final Vector3d point=new Vector3d();
    private final Matrix3f basis=new Matrix3f();
    private static final Vec3 X=new Vec3(1,0,0), Y=new Vec3(0,1,0), Z=new Vec3(0,0,1);
    VesselPose pose;
    private VesselPose last;
    private boolean moving;
    int lights;
    boolean refresh;
    VesselPart(VesselSnapshot data,AbstractContraptionEntity entity) {
        this.data=data;
        this.entity=entity;
    }
    boolean sample(Ship ship) {
        if (data.part()==0) {
            var t=ship.getTransform();
            t.getShipToWorld().transformPosition(data.x(),data.y(),data.z(),point);
            q.set(t.getShipToWorldRotation());
        } else {
            // Unloaded hulls retain frozen local transforms, never live child entities.
            if(entity==null)return false;
            // Create rotates about the centre of local block zero. Include that pivot in the translation.
            var origin=entity.toGlobalVector(Vec3.ZERO,1);
            point.set(origin.x-data.x(),origin.y-data.y(),origin.z-data.z());
            var x=entity.applyRotation(X,1);
            var y=entity.applyRotation(Y,1);
            var z=entity.applyRotation(Z,1);
            basis.set((float)x.x,(float)x.y,(float)x.z,(float)y.x,(float)y.y,(float)y.z,
                    (float)z.x,(float)z.y,(float)z.z);
            q.setFromUnnormalized(basis).normalize();
        }
        if (!point.isFinite() || !q.isFinite()) return false;
        var next=VesselPose.of(point.x,point.y,point.z,q);
        // One stationary endpoint after movement stops the client's extrapolation.
        if (next.equals(last)) {
            if (!moving && !refresh) return false;
            moving=false;
        } else {
            moving=last!=null;
            last=next;
            if (!refresh && !next.changed(pose)) return false;
        }
        refresh=false;
        pose=next;
        return true;
    }
}
