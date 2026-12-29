package com.yourname.radaraddon.campaign.soldier;

import java.util.Random;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class MobilityCheck {
    static int checks;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("mobility check " + checks);
        checks++;
    }
    public static void main(String[] args) {
        Vec3 start = new Vec3(.5,0,.5);
        var normal = EntityDimensions.scalable(.6f,1.95f);
        var standing = SoldierTraverse.size(SoldierPose.WALK,normal);
        var low = SoldierTraverse.size(SoldierPose.CROUCH_WALK,normal);
        check(standing == normal && standing.height>1.5f);
        check(low.height==1.5f && SoldierTraverse.size(SoldierPose.CROUCH,normal)==low);
        check(SoldierTraverse.size(SoldierPose.PRONE,normal).height==.67f);
        AABB lintel = new AABB(0,1.6,0,2,2,1);
        check(lintel.intersects(SoldierTraverse.clearance(standing,start)));
        check(!lintel.intersects(SoldierTraverse.clearance(low,start).expandTowards(1,0,0)));
        check(!lintel.intersects(SoldierTraverse.clearance(standing,start.add(2,0,0))));
        for(double h:new double[]{1.49,1.5,2,3,4}) {
            AABB body = normal.makeBoundingBox(start);
            AABB wall = new AABB(1,0,0,2,h,1);
            Vec3 delta = new Vec3(1,h,0);
            boolean ok = SoldierTraverse.climbable(body,delta,b -> !b.intersects(wall));
            check(ok == (h>=1.5 && h<=3));
            if(!ok) continue;
            for(var obstacle : new AABB[]{ new AABB(1,h+1.8,0,2,h+2,1), new AABB(0,2,0,1,3,1),
                    new AABB(1,h,0,2,h+1,1) }) {
                check(!SoldierTraverse.climbable(body,delta,b -> !b.intersects(obstacle)));
            }
            Vec3 prev=start;
            for(int i=1; i<=SoldierPose.CLIMB_TICKS; i++) {
                Vec3 p=SoldierTraverse.position(start,start.add(delta),i);
                check(p.y>=prev.y && p.distanceTo(prev)<.5);
                check(!normal.makeBoundingBox(prev).expandTowards(p.subtract(prev)).intersects(wall));
                prev=p;
            }
            check(prev.equals(start.add(delta)));
        }
        var stall = new SoldierStuck();
        stall.update(0,0,100,true);
        check(!stall.stalled(111,12) && stall.stalled(112,12));
        stall.clear();
        check(!stall.stalled(160,12));
        boolean[][] touch={{false,true,false},{true,false,true},{false,true,false}};
        double[] dist={10,35,60};
        check(SoldierObjective.counter(new int[]{-1,-1,1},new int[]{0,1,0},dist,0,0,touch)==1);
        check(SoldierObjective.counter(new int[]{-1,-1,1},new int[]{0,0,0},dist,1,1,touch)==2);
        check(SoldierObjective.counter(new int[]{-1,-1,1},new int[]{0,0,0},dist,1,0,touch)==1);
        var rng = new Random(1234);
        for(int state:new int[]{SoldierBrain.HOLD,SoldierBrain.WAIT,SoldierBrain.RETURN,SoldierBrain.ANGLE}) {
            var b=new SoldierBrain(SoldierKind.RIFLE);
            var sense=new SoldierSense();
            sense.push=sense.goal=sense.posted=sense.peekBlocked=sense.inCover=sense.assault=true;
            b.state=state;
            b.cycle=state==SoldierBrain.WAIT || state==SoldierBrain.RETURN;
            b.waitLen=40;
            b.lost=1;
            int idle=0;
            for (int i=0;i<120;i++) {
                b.step(sense,rng);
                idle = b.go == SoldierBrain.GO_GOAL ? 0 : idle+1;
                check(idle<=SoldierBrain.PUSH_RETURN+SoldierBrain.PUSH_PAUSE+1);
            }
            check(b.state==SoldierBrain.MOVE);
        }
        var b=new SoldierBrain(SoldierKind.RIFLE);
        var sense=new SoldierSense();
        sense.push=sense.assault=sense.target=sense.goal=sense.relayMove=sense.tacticPoint=true;
        sense.shotRay=()->true;
        for(int i=0;i<25;i++) b.step(sense,rng);
        check(b.gun.fired>0 && b.go==SoldierBrain.GO_TACTIC);
        sense.target=false;
        b.step(sense,rng);
        check(b.state==SoldierBrain.ADVANCE);
        sense.yieldTank=true;
        check(b.step(sense,rng).state==SoldierBrain.YIELD);
        var guard=new SoldierSense();
        guard.goal=guard.atGoal=guard.noPatrol=true;
        b=new SoldierBrain(SoldierKind.RIFLE);
        for(int i=0;i<200;i++) check(b.step(guard,rng).state==SoldierBrain.HOLD);
        System.out.println("PASS stance, climb sweeps, stall reset, sector relief, push, guard "+checks);
    }
}
