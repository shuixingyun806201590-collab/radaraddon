package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.linecharge.LineChargeBudget;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeLaunchPose;
import com.yourname.radaraddon.linecharge.LineChargeLevelWorld;
import com.yourname.radaraddon.linecharge.LineChargeLine;
import com.yourname.radaraddon.linecharge.LineChargeRun;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A read-only native deployment preview. No line is admitted, advanced to a blast, or replaced with direct damage. */
public final class GroundUr77Corridor {
    private GroundUr77Corridor() {}

    public static boolean clear(ServerLevel level,LineChargeLaunchPose pose,Vec3 target,Vec3 velocity,long now) {
        if(pose==null||!GroundSecondaryLine.finite(target)||!GroundSecondaryLine.finite(velocity)
                ||pose.range()<LineChargeGeometry.CHARGE_START+1)return false;
        Vec3 exit=pose.exit(),axis=pose.axis();
        LineChargeLine line=LineChargeLine.create(new UUID(0,0),"",now,exit.x,exit.y,exit.z,axis.x,axis.z,Math.floor(pose.base().y+1e-6));
        line.launchShip=pose.shipId();line.climb=pose.climb();line.range=pose.range();
        // Reject an out-of-corridor contact before any terrain work. A line charge cannot slew like a machine gun.
        Vec3 predicted=target.add(velocity.scale(LineChargeGeometry.DETONATE_TICKS/20.0));
        if(!inPlan(line,target)||!inPlan(line,predicted))return false;
        LineChargeLevelWorld world=new LineChargeLevelWorld(level);
        LineChargeBudget preview=new LineChargeBudget();
        // At most two native 128-probe allowances (the physical hose is 200 m); both run at fire time, before release.
        for(int pass=0;pass<2&&!line.probed;pass++){
            preview.begin(pass);
            LineChargeRun.step(line,world,preview,now);
        }
        if(!line.probed||line.cut==LineChargeLine.CUT_UNKNOWN||!contains(line,target)||!contains(line,predicted))return false;
        double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(int i=0;i<line.points;i++){low=Math.min(low,line.py[i]);high=Math.max(high,line.py[i]);}
        double[] b=line.bounds();
        AABB box=new AABB(b[0],low-LineChargeGeometry.BELOW-2,b[1],b[2],high+LineChargeGeometry.ABOVE+2,b[3]);
        var friends=new ArrayList<SiegeSoldier>();
        level.getEntities(EntityTypeTest.forClass(SiegeSoldier.class),box,s->s.isAlive()&&!s.isRemoved(),friends,129);
        if(friends.size()>128)return false;
        for(SiegeSoldier friend:friends){
            AABB body=friend.getBoundingBox().inflate(1);
            if(intersects(line,body))return false;
            // A known ally moving toward the hose is also part of the admission decision for the delayed blast.
            if(intersects(line,body.move(friend.getDeltaMovement().scale(LineChargeGeometry.DETONATE_TICKS))))return false;
        }
        // This adapter serves an observed FOOT contact. Another ship anywhere in the charged corridor vetoes the shot.
        for(var ship:world.ships(box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ)){
            if(ship.id==line.launchShip)continue;
            if(!Double.isNaN(LineChargeGeometry.nearestToBox(line,ship.minX,ship.minY,ship.minZ,ship.maxX,ship.maxY,ship.maxZ)))return false;
        }
        return true;
    }

    private static boolean intersects(LineChargeLine line,AABB box){
        return !Double.isNaN(LineChargeGeometry.nearestToBox(line,box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ));
    }

    private static boolean inPlan(LineChargeLine line,Vec3 point){
        double along=LineChargeGeometry.along(line.ox,line.oz,line.dx,line.dz,point.x,point.z);
        return GroundSecondaryLine.finite(point)&&along>=LineChargeGeometry.CHARGE_START+1&&along<=line.range-1
                &&LineChargeGeometry.lateral(line.ox,line.oz,line.dx,line.dz,point.x,point.z)<=LineChargeGeometry.HALF_WIDTH-.5;
    }

    private static boolean contains(LineChargeLine line,Vec3 point){
        if(!inPlan(line,point))return false;
        double along=LineChargeGeometry.along(line.ox,line.oz,line.dx,line.dz,point.x,point.z);
        if(along>line.end-1)return false;
        double height=point.y-line.ropeY(along);
        return Double.isFinite(height)&&height>=-LineChargeGeometry.BELOW&&height<=LineChargeGeometry.ABOVE;
    }
}
