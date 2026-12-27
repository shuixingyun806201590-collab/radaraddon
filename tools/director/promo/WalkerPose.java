package field92probe;

import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbKinematics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

/**
 * One exercise, one client, one bounded take. Source angles belong to the same
 * client ticks as the director's rigid hull track. Offline export can take many
 * real-time ticks per frame. It must not read that later clock for the joints.
 */
final class WalkerPose {
    private static final int LIMIT=2048, LEGS=24, AXES=54, WIDTH=AXES+2;
    private static final double[][] raw=new double[LIMIT][], fit=new double[LIMIT][];
    private static final double[] values=new double[WIDTH];
    private static final int[] weights={1,6,15,20,15,6,1};
    private static final WalkerPose[] chains=new WalkerPose[5];
    private static BlockPos gunPos;
    private static HeavymachinegunBlockEntity gun;
    private static double oldYaw,oldPitch,yaw,pitch;
    private static int samples, first=-1, last=-1;
    private static boolean prepared;

    private final BlockPos pos;
    private final int offset;
    private final double[] angles, previous, current, targets, stalls;
    private final int[] directions;
    private final Vec3[] oldAt, at;
    private final double[][] oldRot, rot;
    private final CranePartEntity[] moved;
    private int n;
    private CraneRigServo servo;

    private WalkerPose(BlockPos pos,int index) {
        this.pos=pos;
        offset=index*6;
        int joints=index==4?15:3;
        angles=new double[2*joints];
        previous=new double[angles.length];
        current=previous.clone();
        targets=previous.clone();
        stalls=previous.clone();
        directions=new int[angles.length];
        moved=new CranePartEntity[joints];
        oldAt=new Vec3[joints];
        at=oldAt.clone();
        oldRot=new double[joints][];
        rot=oldRot.clone();
    }

    static void capture(BlockPos core,int tick) {
        if(tick>=LIMIT)throw new IllegalStateException("S50 exceeds bounded recording");
        if(tick<=last)return;
        if(chains[0]==null){
            gunPos=core.offset(-3,0,0);
            chains[0]=new WalkerPose(core.offset(1,-2,-3),0);
            chains[1]=new WalkerPose(core.offset(1,-2,3),1);
            chains[2]=new WalkerPose(core.offset(12,-2,-4),2);
            chains[3]=new WalkerPose(core.offset(12,-2,4),3);
            chains[4]=new WalkerPose(core.offset(5,2,0),4);
        }
        Level world=Minecraft.getInstance().level;
        if(!(ExistingBlockEntities.get(world,gunPos) instanceof HeavymachinegunBlockEntity hmg))return;
        for(var chain:chains){
            if(!(ExistingBlockEntities.get(world,chain.pos) instanceof LimbBaseBlockEntity base))return;
            CraneRigServo current=base.servo();
            if(!base.assembled() || current==null || current.size()!=chain.angles.length)return;
            for(int j=0;j<current.size();j++)values[chain.offset+j]=current.value(j);
        }
        values[AXES]=hmg.aimYaw();
        values[AXES+1]=hmg.aimPitch();
        for(double v:values)if(!Double.isFinite(v))throw new IllegalStateException("non-finite S50 joint");
        if(first<0)first=tick;
        if(last>=0 && tick-last>1) {
            for(int t=last+1;t<tick;t++){
                double u=(t-last)/(double)(tick-last);
                raw[t]=new double[WIDTH];
                for(int k=0;k<WIDTH;k++)raw[t][k]=raw[last][k]+u*(values[k]-raw[last][k]);
            }
        }
        raw[tick]=values.clone();
        last=tick;
        samples++;
    }

    private static int bound(int i){return Math.max(first,Math.min(last,i));}
    private static double rms(double[][] source){
        double sum=0;
        for(int i=first+1;i<last;i++)for(int k=0;k<LEGS;k++){
            double d=source[i-1][k]-2*source[i][k]+source[i+1][k];
            sum+=d*d;
        }
        return Math.sqrt(sum/Math.max(1,LEGS*(last-first-1)));
    }
    static void finish() {
        Stage.metric("s50JointSamples",samples);
        if(samples<3)throw new IllegalStateException("S50 insufficient native joint data "+samples);
        // Symmetric seven-tap binomial filter, zero phase. Filter angles first,
        // then run the real rig solver so that adjacent links share one pivot.
        for(int i=first;i<=last;i++){
            double[] row=fit[i]=new double[WIDTH];
            for(int d=-3;d<=3;d++){
                double[] sample=raw[bound(i+d)];
                for(int k=0;k<WIDTH;k++)row[k]+=weights[d+3]*sample[k]/64.;
            }
        }
        int moving=0;
        for(int leg=0;leg<4;leg++){
            double range=0;
            for(int k=6*leg;k<6*leg+6;k++){
                double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
                for(int i=first;i<=last;i++){
                    lo=Math.min(lo,fit[i][k]);
                    hi=Math.max(hi,fit[i][k]);
                }
                range=Math.max(range,hi-lo);
            }
            Stage.metric("s50Leg"+leg+"SpanDeg",range);
            if(range>1.0)moving++;
        }
        Stage.metric("s50MovingLegs",moving);
        Stage.metric("s50RawJitter",rms(raw));
        Stage.metric("s50SmoothJitter",rms(fit));
        Stage.metric("s50FirstPoseTick",first);
        Stage.metric("s50LastPoseTick",last);
        try(BufferedWriter out=Files.newBufferedWriter(Board.root.resolve("s50_gait.csv"))){
            out.write("tick");
            for(String name:new String[]{"raw","filtered"})for(int i=0;i<WIDTH;i++)out.write(","+name+"_"+i);
            out.newLine();
            for(int i=first;i<=last;i++){
                out.write(Integer.toString(i));
                for(double v:raw[i])out.write(","+v);
                for(double v:fit[i])out.write(","+v);
                out.newLine();
            }
        }catch(IOException ex){throw new IllegalStateException("S50 gait trace",ex);}
        Board.note("S50 sampled "+samples+" client ticks "+first+".."+last+" active legs="+moving+
                " joint second difference RMS before="+rms(raw)+" after="+rms(fit));
        prepared=true;
    }

    static void apply(BlockPos core,double tick){
        if(!prepared || !Double.isFinite(tick))throw new IllegalStateException("Unprepared S50 pose");
        restore();
        int i=(int)Math.floor(tick);
        double f=tick-i;
        double[] a=fit[bound(i)],b=fit[bound(i+1)];
        for(int k=0;k<WIDTH;k++)values[k]=a[k]+f*(b[k]-a[k]);
        Level world=Minecraft.getInstance().level;
        try{
            if(!core.offset(-3,0,0).equals(gunPos) ||
                    !(ExistingBlockEntities.get(world, gunPos) instanceof HeavymachinegunBlockEntity hmg))
                throw new IllegalStateException("S50 gun identity changed");
            oldYaw=hmg.prevYaw();
            oldPitch=hmg.prevPitch();
            yaw=hmg.aimYaw();
            pitch=hmg.aimPitch();
            gun=hmg;
            hmg.setAim(values[AXES],values[AXES+1]);
            hmg.setAim(values[AXES],values[AXES+1]);
            for(var chain:chains)chain.show(world);
        }catch(RuntimeException ex){restore();throw ex;}
    }
    private void show(Level world){
        if(!(ExistingBlockEntities.get(world,pos) instanceof LimbBaseBlockEntity base))
            throw new IllegalStateException("S50 base unavailable "+pos);
        var live=base.servo();
        List<CranePartEntity> parts=base.boundParts();
        if(live==null || live.size()!=angles.length || parts.size()!=moved.length)
            throw new IllegalStateException("S50 topology changed "+pos);
        for(int k=0;k<angles.length;k++){
            previous[k]=live.value(k,0);
            current[k]=live.value(k);
            targets[k]=live.target(k);
            stalls[k]=live.stallAt(k);
            directions[k]=live.stallDir(k);
            angles[k]=values[offset+k];
        }
        servo=live;
        for(int k=0;k<angles.length;k++)live.snapTo(k,angles[k]);
        double[][] pose=LimbKinematics.solve(base.facing().get2DDataValue(),base.hinges(),angles);
        for(int k=0;k<parts.size();k++){
            CranePartEntity part=parts.get(k);
            Entity entity=part;
            if(part==null || !pos.equals(part.owner()) || entity.level()!=world || !entity.isAlive())
                throw new IllegalStateException("S50 joint unavailable "+pos+" #"+k);
            oldAt[k]=new Vec3(entity.xo,entity.yo,entity.zo);
            at[k]=entity.position();
            oldRot[k]=part.rotation(0);
            rot[k]=part.rotation();
            moved[k]=part;
            n=k+1;
            double[] p=pose[k];
            part.snapPose(Vec3.atLowerCornerOf(pos).add(p[0],p[1],p[2]),new double[]{p[3],p[4],p[5],p[6]});
        }
    }
    static void restore(){
        if(chains[0]==null)return;
        for(var chain:chains)chain.reset();
        if(gun!=null){
            gun.setAim(oldYaw,oldPitch);
            gun.setAim(yaw,pitch);
            gun=null;
        }
    }
    private void reset(){
        if(servo==null)return;
        for(int k=0;k<angles.length;k++){
            servo.snapTo(k,previous[k]);
            servo.revert(k,current[k]);
            servo.setTarget(k,targets[k]);
            servo.loadStall(k,stalls[k],directions[k]);
        }
        for(int i=0;i<n;i++){
            moved[i].snapPose(oldAt[i],oldRot[i]);
            moved[i].setPose(at[i],rot[i]);
            moved[i]=null;
        }
        n=0;
        servo=null;
    }
}
