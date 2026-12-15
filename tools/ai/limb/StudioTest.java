import com.yourname.radaraddon.limb.core.*;
import java.util.*;
public class StudioTest {
    static final double[] origin={2.5,1,4}, dir={0,0,-1};
    static CoreLeg[] legs(int n,int count) {
        CoreLeg[] out=new CoreLeg[n];
        int[][] joints=new int[count][4];
        for(int i=0;i<count;i++)joints[i]=new int[]{1+i*2,0,0,1};
        for(int i=0;i<n;i++)out[i]=new CoreLeg(new double[]{i%2==0?-1:5,1,1+(i/2)*5.0/(n/2-1)},i%2==0?1:3,joints,new int[]{1+count*2,0,0},false);
        return out;
    }
    public static void main(String[] args)throws Exception{
        var a=legs(4,4);
        var p=new CorePlanner(a,origin,new double[0][]);
        var g=GaitProfile.capture(p);
        g.keys[0][0][3]=30;
        var cp=GaitProfile.decode(g.encode());
        assert Math.abs(cp.sample(0,cp.phase[0])[3]-30)<.001;
        assert Arrays.equals(cp.encode(),g.encode());
        var pose=a[0].solve(a[0].neutral(),cp.sample(0,cp.phase[0]));
        System.out.println(Arrays.toString(pose.pitch)+" miss="+pose.miss+" low="+Arrays.toString(a[0].links.low));
        assert pose.pitch.length==4 && pose.points.length==5 && Math.abs(pose.pitch[3])>.1;
        for(int j=0;j<4;j++)assert pose.pitch[j]>=a[0].links.low[j] && pose.pitch[j]<=a[0].links.high[j];
        var other=GaitProfile.capture(new CorePlanner(legs(6,3),origin,new double[0][]));
        assert other.importFrom(cp)==6;
        byte[] invalid=g.encode();invalid[6]=127;invalid[7]=(byte)192;
        try{GaitProfile.decode(invalid);throw new AssertionError();}catch(java.io.IOException expected){}
        var single=new GaitStage(a,origin,dir,5500,0,1,cp);
        var test=single.plan;
        var rest=single.body;
        var hull=new CoreHull(4);
        var cmd=new CoreCommand();
        cmd.manual=true;
        test.plantAll(rest,single);
        for(int i=0;i<4;i++){
            var at=test.anchor[i];
            test.orders.set(i,new double[]{at[0],0,at[2]-.15},false,0);
        }
        test.tick(.05,rest,cmd,single,hull);
        int raised=0;
        for(int i=0;i<4;i++){
            if(test.orders.active[i])raised++;
            System.out.print(test.orders.reason[i]+" ");
        }
        System.out.println("raised="+raised);
        assert raised==1;
        test.orders.cancelAll();
        for(int i=0;i<4;i++)assert test.orders.goal[i]==null;
        for(int i=0;i<8;i++){
            var sim=new GaitStage(a,origin,dir,5500,i,1,cp);
            double early=0;
            for(int k=0;k<100;k++){sim.advance();if(k==25)early=-sim.body.p[2];}
            if(i==7)System.out.println("early="+early+" late="+(-sim.body.p[2])+" mode="+Arrays.toString(sim.plan.mode)+" lying="+sim.plan.lying());
            System.out.printf("scene %d ticks %d travel %.2f tilt %.2f%n",i,sim.tick,-sim.body.p[2],sim.body.tilt());
            assert !sim.stopped && sim.tick==100 && Double.isFinite(sim.body.tilt());
            if(i==7)assert !sim.plan.lying() && -sim.body.p[2]>early+.4;
            if(i==0)assert -sim.body.p[2]>3;
        }
        System.out.println("studio passed");
    }
}
