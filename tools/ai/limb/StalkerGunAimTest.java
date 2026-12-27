package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryBallistics;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

/** Standalone checks with the actual HMG barrel and CBC gravity/drag and lead math. */
public final class StalkerGunAimTest {
    private static int checks;
    private static double worst;
    private static final double SPEED=8, AHEAD=.2;

    private static void check(boolean ok,String why) {
        if (!ok) throw new AssertionError(why);
        checks++;
    }

    private static Vec3d axis(float face,double yaw,double pitch) {
        double[] d=BreadHmgRules.dir(face,yaw,pitch);
        return new Vec3d(d[0],d[1],d[2]);
    }

    private static Vec3d muzzle(float face,double yaw,double pitch) {
        double[] m=BreadHmgRules.muzzleBuilt(0,face,yaw,pitch);
        return new Vec3d(m[0],m[1]-.5,m[2]);
    }

    private static void track(float face,Vec3d target,Vec3d velocity,Vec3d own) {
        Vec3d dir=target.normalize();
        for (int i=0;i<3;i++) {
            double[] aim=BreadHmgRules.relAim(dir.x(),dir.y(),dir.z(),face);
            Vec3d bore=axis(face,aim[0],aim[1]);
            Vec3d spawn=muzzle(face,aim[0],aim[1]).add(bore.scale(AHEAD));
            var aimPoint=GroundSecondaryBallistics.hmg(spawn,target,velocity,own,SPEED,StalkerGunAim.FLIGHT_TICKS);
            check(aimPoint!=null,"no intercept");
            double dot=aimPoint.direction().dot(bore);
            if (i<2 && dot<.9999995) {
                dir=StalkerGunAim.correct(bore,aimPoint.direction(),SPEED*aimPoint.ticks(),spawn.dot(bore));
                continue;
            }
            check(StalkerGunAim.inside(aim[0],aim[1]),"lost clear shot");
            check(dot>=Math.cos(Math.toRadians(.75)),"alignment");
            Vec3d hit=GunPodBallistics.position(spawn,bore.scale(SPEED).add(own),aimPoint.ticks());
            double miss=hit.distanceTo(target.add(velocity.scale(aimPoint.ticks())));
            worst=Math.max(miss,worst);
            check(miss<.10,"excessive miss "+miss);
            return;
        }
        throw new AssertionError("did not converge");
    }

    public static void main(String[] args) {
        check(StalkerGunAim.inside(-60,-32) && StalkerGunAim.inside(60,40),"native arc edges");
        check(!StalkerGunAim.inside(60.001,0) && !StalkerGunAim.inside(-60.001,0),"yaw stop");
        check(!StalkerGunAim.inside(0,40.001) && !StalkerGunAim.inside(0,-32.001),"pitch stop");
        check(StalkerGunAim.needsDepression(-60,-32.001) && !StalkerGunAim.needsDepression(0,-32)
                && !StalkerGunAim.needsDepression(60.1,-50),"pitch feedback");
        check(StalkerGunAim.belowArc(4,-5,1) && !StalkerGunAim.belowArc(4,-5,.99)
                && !StalkerGunAim.belowArc(4,-5,-2) && !StalkerGunAim.belowArc(4,-1,2),"steep bow shot");
        check(StalkerGunAim.clearOfBelly(6,0) && !StalkerGunAim.clearOfBelly(-4,4),"horizontal blind spot");
        check(StalkerGunAim.inRange(6,0,56*56,56*56),"prior range still valid");
        check(!StalkerGunAim.inRange(5.9,0,80,56*56),"armour underfoot");
        check(!StalkerGunAim.inRange(8,0,23*23,22*22),"narrower caller limit");
        check(!StalkerGunAim.inRange(7,0,Double.NaN,56*56),"invalid armour range");
        check(StalkerGunAim.RANGE==200,"fixed 200 block gun acquisition");
        check(StalkerGunAim.inRange(10,0,200*200,200*200),"include exact maximum");
        check(!StalkerGunAim.inRange(10,0,40000.01,200*200),"exclude beyond maximum");
        check(!StalkerGunAim.inRange(10,0,201*201,201*201),"armour range cap");
        check(!StalkerGunAim.inside(Double.NaN,0) && !StalkerGunAim.inside(0,Double.NaN),"bad pose");
        for (float face:new float[]{90,180,0}) {
            Vec3d front=axis(face,0,0);
            check(!StalkerGunAim.possible(10,0,0,10*front.x()),"rear blind spot");
            for (int y=-60;y<=60;y+=5) for (int p=-32;p<=40;p+=4) {
                Vec3d d=axis(face,y,p).scale(20);
                check(StalkerGunAim.possible(d.x(),d.y(),d.z(),d.dot(front)),"broad phase erased arc");
                Vec3d exit=muzzle(face,y,p).scale(StalkerGunAim.exit(face,y,p));
                double extent=Math.max(Math.abs(exit.x()),Math.max(Math.abs(exit.y()),Math.abs(exit.z())));
                check(Math.abs(extent-.501)<1e-9,"barrel begins in mount or skips neighbour");
            }
            for (int y=-45;y<=45;y+=15) for (int p=-24;p<=32;p+=8) for (int r:new int[]{3,5,10,22,40,56,100,160,200}) {
                Vec3d target=axis(face,y,p).scale(r);
                track(face,target,Vec3d.ZERO,Vec3d.ZERO);
                track(face,target,new Vec3d(.13,0,-.16),new Vec3d(-.15,.01,.08));
            }
        }
        System.out.println(checks+" S50 HMG checks passed, worst miss before spread "+worst);
    }
}
