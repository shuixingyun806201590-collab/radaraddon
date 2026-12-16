import com.yourname.radaraddon.limb.core.*;
import java.util.*;
public class LegShapeTest {
    public static void main(String[] args)throws Exception{
        for(int n:new int[]{2,3,4})for(int form=0;form<5;form++){
            var legs=StudioTest.legs(4,n);
            var plan=new CorePlanner(legs,StudioTest.origin,new double[0][]);
            plan.setDirection(StudioTest.origin,StudioTest.dir);
            var profile=GaitProfile.capture(plan);
            var l=legs[0];
            var q=LegShape.preset(l.links,form);
            var shape=LegShape.outline(l,q);
            for(int j=1;j<=n;j++){
                double[] moved=LegShape.pull(l.links,q,j,.6,-.9);
                for(int k=0;k<n;k++)assert moved[k]==l.links.clamp(k,moved[k]);
                var p=LegShape.outline(l,moved);
                for(int k=0;k<n;k++){
                    var a=p.points[k];var b=p.points[k+1];
                    assert Math.abs(Math.hypot(Math.hypot(a[0]-b[0],a[2]-b[2]),a[1]-b[1])-Math.hypot(l.links.dx[k],l.links.dy[k]))<1e-6;
                }
            }
            var same=l.solve(shape.foot,q,true);
            assert same.miss<.001 && Arrays.equals(q,same.pitch);
            for(int i=0;i<4;i++)LegShape.save(plan,profile,i,q);
            var restored=GaitProfile.decode(profile.encode());
            assert restored.shaped[0] && restored.shaped[3];
            var sim=new GaitStage(legs,StudioTest.origin,StudioTest.dir,5500,0,0,restored);
            int matches=0;
            for(int i=0;i<80;i++){
                sim.advance();
                var pose=sim.plan.poses[0];
                if(pose!=null && Math.signum(pose.pitch[1])==Math.signum(q[1]))matches++;
            }
            System.out.printf("links %d form %d time %d travel %.2f bend %d/80 %s%n",n,form,sim.tick,-sim.body.p[2],matches,Arrays.toString(q));
            assert !sim.stopped && Double.isFinite(sim.body.tilt()) && -sim.body.p[2]>2;
            assert matches>=76 : "knee reversed "+matches;
        }
    }
}
