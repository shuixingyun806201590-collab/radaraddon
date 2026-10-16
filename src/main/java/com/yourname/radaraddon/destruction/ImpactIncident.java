package com.yourname.radaraddon.destruction;

import net.minecraft.world.phys.Vec3;

/**
 * FX-02 choices at the destruction entry, pure so the tests call them directly: the incident direction (the way
 * the projectile was really travelling) and the event centre from the true hit face.
 */
public final class ImpactIncident {
    private ImpactIncident(){}
    /** A snapshot hit farther than this from the submitted point belongs to another event. */
    static final double MAX_CENTER_GAP=2;

    /**
     * Unit incident direction: the fresh snapshot's pre-impact velocity, else the current velocity (no collision
     * happened, so no parent rewrote it), else null. Both are in the frame the projectile flies in.
     */
    public static Vec3 resolve(ImpactSnapshot snap,Vec3 currentDelta,long now){
        if(snap!=null&&snap.freshAt(now)&&usable(snap.velocity()))return snap.velocity().normalize();
        if(usable(currentDelta))return currentDelta.normalize();
        return null;
    }

    /**
     * Event centre STANDOFF outside the snapshot's hit face, in the snapshot's frame; null (use the old
     * {@link ImpactPoint#refine}) without a face or when the hit is more than {@link #MAX_CENTER_GAP} from
     * {@code submitted}, which must already be in the same frame.
     */
    public static Vec3 center(ImpactSnapshot snap,Vec3 submitted){
        if(snap==null||snap.hit()==null||snap.face()==null||submitted==null)return null;
        if(!finite(snap.hit())||!finite(submitted))return null;
        if(snap.hit().subtract(submitted).lengthSqr()>MAX_CENTER_GAP*MAX_CENTER_GAP)return null;
        return ImpactGeometry.standoff(snap.hit(),snap.face());
    }

    /**
     * {@link #center} for a caller whose point may be in another frame than the snapshot: with {@code worldEntry}
     * the world point goes into the snapshot's frame for the check and the centre comes back to world, so the
     * caller gets its own frame back (a shipyard centre for a world entry would rotate its world direction twice).
     */
    public static Vec3 centerFor(ImpactSnapshot snap,Vec3 submitted,boolean worldEntry,
                                 java.util.function.UnaryOperator<Vec3> toSnapshotFrame,
                                 java.util.function.UnaryOperator<Vec3> toWorld){
        // A runtime world entrance still carries the collision-time world point. Compare it to the
        // frozen event anchor BEFORE converting anything with the moving ship's current transform.
        // The local face follows the hull; only its final standoff point uses the current transform.
        if(worldEntry&&snap!=null&&snap.contactWorld()!=null){
            if(submitted==null||!finite(submitted)||!finite(snap.contactWorld())
                ||submitted.subtract(snap.contactWorld()).lengthSqr()>MAX_CENTER_GAP*MAX_CENTER_GAP)return null;
            Vec3 c=center(snap,snap.hit());
            return c==null?null:toWorld.apply(c);
        }
        Vec3 compare=worldEntry?toSnapshotFrame.apply(submitted):submitted;
        if(compare==null)return null;
        Vec3 c=center(snap,compare);
        return c==null||!worldEntry?c:toWorld.apply(c);
    }

    static boolean usable(Vec3 v){
        return v!=null&&finite(v)&&v.lengthSqr()>1e-6;
    }
    static boolean finite(Vec3 v){
        return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);
    }
}
