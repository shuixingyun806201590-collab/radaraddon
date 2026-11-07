package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayBody;
import com.yourname.radaraddon.observer.ObserverPose;
import org.joml.Vector3d;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;

/** Place the selected hull in the foreground with a line of sight to the nearest sampled neighbour. */
final class ReplayPairView {
    private Long partnerGroup;
    private final Map<Long,ReplayScreenPose> representatives=new HashMap<>();
    private long anchor;
    private final Vector3d rightHint = new Vector3d();
    void reset() { partnerGroup = null; representatives.clear(); rightHint.zero(); }
    Long nearest(Map<Long, ReplayScreenPose> poses, Map<Long,ReplayBody> bodies, long selected) {
        if (anchor != selected) reset();
        anchor = selected;
        ReplayScreenPose own = poses.get(selected);
        ReplayBody ownBody=bodies.get(selected);
        if (own == null || ownBody==null) { reset(); return null; }
        representatives.clear();
        for(ReplayScreenPose pose:poses.values()){
            ReplayBody other=bodies.get(pose.id());
            if(other==null||other.airframeId()==ownBody.airframeId())continue;
            long group=other.airframeId();
            ReplayScreenPose representative=representatives.get(group);
            // Prefer the observed group root. During a gap choose one stable, sampled member.
            if(representative==null||pose.id()==group||representative.id()!=group&&pose.id()<representative.id())
                representatives.put(group,pose);
        }
        Long nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (var entry : representatives.entrySet()) {
            long group=entry.getKey();
            ReplayScreenPose pose=entry.getValue();
            double distance = own.position().distanceSquared(pose.position());
            if (Double.isFinite(distance) && (distance < best || distance == best && (nearest == null || group < nearest))) {
                nearest = group;
                best = distance;
            }
        }
        // Near a crossing, retain the present partner while the distances differ by under 2%.
        ReplayScreenPose previous=representatives.get(partnerGroup);
        if (nearest!=null && previous!=null && own.position().distanceSquared(previous.position())<=best*1.02*1.02) return previous.id();
        partnerGroup=nearest;
        return nearest==null?null:representatives.get(nearest).id();
    }
    static double radius(ReplayScreenPose pose, ReplayBody body) {
        Vector3f axis = new Vector3f();
        double x = body.sizeX()*pose.axes().getColumn(0,axis).length(), y = body.sizeY()*pose.axes().getColumn(1,axis).length();
        double z = body.sizeZ()*pose.axes().getColumn(2,axis).length();
        return Math.max(1,.5*Math.hypot(Math.hypot(x,y),z));
    }
    ObserverPose camera(Vector3d delta, double ownRadius, double otherRadius, double verticalFov, double aspect, double zoom) {
        double distance = delta.length();
        Vector3d axis = distance > 1e-6 ? new Vector3d(delta).div(distance) : new Vector3d(0,0,1);
        Vector3d right = new Vector3d(axis.z,0,-axis.x);
        if (right.lengthSquared() < .03) {
            if(rightHint.lengthSquared()>0)right.set(rightHint);else right.set(1,0,0);
            right.fma(-right.dot(axis),axis);
            if(right.lengthSquared()<1e-8)right.set(0,0,1).fma(-axis.z,axis);
        }
        right.normalize();
        if(right.dot(rightHint)<0)right.negate();
        rightHint.set(right);
        Vector3d up = new Vector3d(axis).cross(right).normalize();
        double halfAngle = Math.atan(Math.tan(Math.toRadians(verticalFov)*.5)*Math.min(1,aspect));
        double fit = Math.sin(halfAngle*.62);
        double back = Math.max(ownRadius/fit, otherRadius/fit-distance);
        back *= Math.max(1, Math.min(8, zoom+0.25));
        double side = back*Math.tan(halfAngle*.48);
        Vector3d eye = new Vector3d(axis).mul(-back).fma(side,right).fma(side*.36,up);
        Vector3d toOwn = new Vector3d(eye).negate().normalize();
        Vector3d toOther = new Vector3d(delta).sub(eye).normalize();
        Vector3d aim = toOwn.add(toOther).normalize().add(eye);
        return new ObserverPose(eye.x,eye.y,eye.z,aim.x,aim.y,aim.z,0);
    }
}
