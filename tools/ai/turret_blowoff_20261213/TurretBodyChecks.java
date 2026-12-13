import com.yourname.radaraddon.ai.ground.debris.TurretDebrisBody;
import com.yourname.radaraddon.vehicle.wheel.WheelHeightProbe;

/** Runs the complete production solver, with analytical terrain replacing only the loaded-world probe. */
public final class TurretBodyChecks {
    private static int checks;
    private static void ok(boolean value,String reason){checks++;if(!value)throw new AssertionError(reason);}
    private static double[] box(){
        double[] p=new double[24];
        for(int i=0;i<8;i++){p[i*3]=(i&1)==0?-2:2;p[i*3+1]=(i&2)==0?-.75:.75;p[i*3+2]=(i&4)==0?-1.25:1.25;}
        return p;
    }
    private static TurretDebrisBody body(double height){var b=new TurretDebrisBody(box());b.launch(0,height,0,3,10,1,1.05,.35,.65);return b;}
    private static void eq(double[] a,double[] b,String reason){ok(a.length==b.length,reason+" length");for(int i=0;i<a.length;i++)ok(Math.abs(a[i]-b[i])<1e-9,reason+" "+i);}
    private static double bottom(TurretDebrisBody b){
        double[] q=b.quaternion(),p=box();double low=Double.POSITIVE_INFINITY;
        for(int i=0;i<p.length;i+=3){
            double y=2*(q[1]*q[2]+q[0]*q[3])*p[i]+(1-2*(q[1]*q[1]+q[3]*q[3]))*p[i+1]+2*(q[2]*q[3]-q[0]*q[1])*p[i+2];
            low=Math.min(low,b.y()+y);
        }
        return low;
    }
    public static void main(String[] args){
        WheelHeightProbe air=(x,z,top,bottom)->Double.NaN;
        WheelHeightProbe flat=(x,z,top,bottom)->bottom<=0&&top>=0?0:Double.NaN;
        var ballistic=body(10);
        for(int i=0;i<20;i++)ballistic.step(air);
        ok(Math.abs(ballistic.x()-3)<1e-9,"one-second linear travel");
        ok(Math.abs(ballistic.y()-(20-9.81*.5))<.04,"gravity and upward blast");
        ok(Math.abs(ballistic.z()-1)<1e-9,"lateral travel");
        double[] q=ballistic.quaternion();double norm=0;for(double v:q)norm+=v*v;
        ok(Math.abs(norm-1)<1e-12,"rotation normalized");ok(Math.abs(q[0])<.99,"turret tumbles");
        var copy=body(0);ok(copy.load(ballistic.save()),"moving state loads");
        ballistic.step(air);copy.step(air);eq(ballistic.save(),copy.save(),"save reload continues same trajectory");
        var falling=body(4);double peak=4,impact=0;
        for(int i=0;i<600;i++){impact=Math.max(impact,falling.step(flat));peak=Math.max(peak,falling.y());ok(bottom(falling)>-.015,"no terrain penetration tick "+i);}
        ok(peak>8,"detached turret rises before falling");ok(impact>2,"landing impulse exists");
        ok(falling.asleep(),"landed turret sleeps");ok(falling.speed()==0,"sleep linear velocity zero");
        double[] rest=falling.save();for(int i=0;i<30;i++)falling.step(flat);eq(rest,falling.save(),"sleep has no drift");
        for(int i=0;i<20;i++)falling.step(air);
        ok(!falling.asleep(),"removed floor wakes wreck");ok(falling.y()<rest[1]-.01,"unsupported wreck falls again");
        var slope=body(5);slope.launch(0,5,0,0,0,0,0,0,.3);
        WheelHeightProbe incline=(x,z,top,bottom)->.2*x;
        for(int i=0;i<700;i++)slope.step(incline);
        ok(slope.asleep(),"friction settles on mild slope");ok(Double.isFinite(slope.x()),"slope remains finite");
        var bad=body(0);double[] state=bad.save();state[6]=Double.NaN;ok(!bad.load(state),"NaN rotation rejected");
        state=bad.save();state[6]=state[7]=state[8]=state[9]=0;ok(!bad.load(state),"zero quaternion rejected");
        state=bad.save();state[3]=101;ok(!bad.load(state),"unbounded saved velocity rejected");
        ok(!bad.load(new double[1024]),"unbounded saved body rejected");
        boolean oversized=false;try{new TurretDebrisBody(new double[512*24+3]);}catch(IllegalArgumentException expected){oversized=true;}
        ok(oversized,"bounded support geometry");
        long[] queries={0};var bounded=body(0);bounded.launch(0,2,0,0,0,0,0,0,0);
        bounded.step((x,z,top,bottom)->{queries[0]++;return 0;});
        ok(queries[0]<=8L*2*8*45,"bounded point queries");ok(bounded.contacts()<=TurretDebrisBody.MAX_CONTACTS,"bounded contact solve");
        System.out.println("TurretBodyChecks: "+checks+" assertions passed");
    }
}
