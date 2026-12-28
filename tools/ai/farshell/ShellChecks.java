package com.yourname.radaraddon.farshell;

import com.yourname.radaraddon.ai.ground.camp.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class ShellChecks {
    static int n;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);n++;}
    static void verify(int x,int y,int z,BitSet lost,int[] colors,long[] keys){
        ShellMesh m=ShellMesh.bake(x,y,z,keys,colors,lost);
        var cells=new HashMap<Long,Integer>();
        for(int i=0;i<keys.length;i++)if(!lost.get(i))cells.put(keys[i],colors[i]);
        Set<Long> open=new HashSet<>();
        for(int d=0;d<6;d++)for(long k:cells.keySet()){
            if(!cells.containsKey(k+((d&1)==1?1:-1)*ShellMesh.STEP[d/2]))open.add(k*8+d);
        }
        int[] a=m.faces();
        for(int i=0;i<a.length;i+=4){
            int side=a[i+3]>>>16,dir=side/2;
            long origin=ShellMesh.key(a[i],a[i+1]>>>16,a[i+1]&65535);
            for(int u=0;u<(a[i+2]>>>16);u++)for(int v=0;v<(a[i+2]&65535);v++){
                long k=origin+u*ShellMesh.STEP[(dir+1)%3]+v*ShellMesh.STEP[(dir+2)%3];
                check(open.remove(8*k+side),"wrong face or duplicate");
                check(cells.get(k)==(a[i+3]&65535),"wrong camouflage");
            }
        }
        check(open.isEmpty(),"missing faces");
    }
    static void ranges(){
        GroundCampRules rules=new GroundCampRules();rules.liveNear=220;rules.liveFar=Math.nextDown(280d);
        rules.keepAfterHitTicks=rules.farHoldTicks=0;
        boolean[] live={false};
        long[] since={-1};
        double[] d={2000,280,250,220.01,220,150,220,250,279.999,280,400,270,222,219};
        int[] actions={0,0,0,0,1,0,0,0,0,2,0,0,0,1};
        for(int i=0;i<d.length;i++){
            int action=GroundCampPlan.byDistance(rules,80+i,1,new int[]{1},live,new boolean[1],
                    new boolean[1],new long[1],since,new long[1],live[0]?1:0,new double[]{d[i]})[0];
            check(action==actions[i],"distance "+d[i]);
            if(action!=0)live[0]=action==GroundCampPlan.MATERIALIZE;
        }
    }
    public static void main(String[] a){
        ranges();
        var b=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var pose=new FarProxyPosePacket(8000,new Vec3(-29999700,277.25,983),new Quaternionf().rotationX(.7f),new Vec3(-.32,.13,3.4),7);
        FarProxyPosePacket.encode(pose,b);
        check(b.readableBytes()==31,"31 bytes");
        var decoded=FarProxyPosePacket.decode(b);
        check(decoded.point().equals(pose.point())&&decoded.velocity().distanceTo(pose.velocity())<.002,"pose round trip");
        var key=new net.minecraft.resources.ResourceLocation("radaraddon","test");
        var delta=new ShellPacket(ShellPacket.DAMAGE,key);
        delta.token=8000;delta.lost=new BitSet();delta.lost.set(0);delta.lost.set(1);delta.lost.set(599);
        ShellPacket.encode(delta,b);
        var actual=ShellPacket.decode(b);
        check(actual.token==8000&&actual.lost.equals(delta.lost)&&b.readableBytes()==0,"delta");
        var rand=new Random(123);
        int[] colors=new int[2000];long[] keys=new long[2000];
        for(int i=0;i<keys.length;i++)keys[i]=ShellMesh.key(i/100,i/10%10,i%10);
        check(ShellMesh.bake(20,10,10,keys,colors,new BitSet()).count()==6,"solid cube");
        for(int i=0;i<colors.length;i++)colors[i]=((i/300+i/50)%2)*4083;
        int faces=ShellMesh.bake(20,10,10,keys,colors,new BitSet()).count();
        check(faces<=250,"greedy hull");
        var cold=new ShellPacket(ShellPacket.MESH,key);
        cold.mesh=ShellMesh.bake(20,10,10,keys,colors,new BitSet());
        ShellPacket.encode(cold,b);
        check(Arrays.equals(ShellPacket.decode(b).mesh.faces(),cold.mesh.faces()),"mesh round trip");
        b.release();
        for(int r=0;r<12;r++){
            var lost=new BitSet();
            for(int i=0;i<keys.length;i++)if(rand.nextFloat()<.16)lost.set(i);
            verify(20,10,10,lost,colors,keys);
        }
        var q=new Quaternionf().rotateY((float)Math.PI/2);
        var c=new FarContact(53,"T72",2,new Vec3(0,0,1600),q,Vec3.ZERO,5,1,2,0);
        double entry=c.entry(Vec3.ZERO,new Vec3(0,0,2000));
        check(Math.abs(entry-.7975)<1e-5,"rotation");
        check(!Double.isFinite(c.entry(new Vec3(3,0,0),new Vec3(3,0,1800))),"outside rotated OBB");
        check(c.entry(c.center,c.center)==0,"inside parallel");
        for(int i=0;i<200;i++){
            q.rotationYXZ(rand.nextFloat()*6,rand.nextFloat()*6,rand.nextFloat()*6);
            c.move(c.center,q,Vec3.ZERO,1);
            var p=q.transform(new Vector3f(10,0,0));
            check(Math.abs(c.entry(c.center.add(p.x,p.y,p.z),c.center)-.5)<.0001,"obb sweep");
        }
        byte[] roles={1,2,4};float[] armor={1,1,3};
        long[] xyz={0,ShellMesh.key(4,0,0),ShellMesh.key(8,0,0)};
        var template=new ShellShape(BlockPos.ZERO,9,1,1,xyz,new int[3],roles,armor);
        var bits=new BitSet();
        check(template.damage(new Vector3f(-4,0,0),1,bits)==1,"mount");
        check(template.damage(new Vector3f(0,0,0),1,bits)==2,"wheel");
        check(template.damage(new Vector3f(3,0,0),1,bits)==0,"armor");
        check(template.flags(bits)==3&&bits.cardinality()==2,"carry");
        check(template.damage(new Vector3f(4,0,0),3,bits)==4&&bits.cardinality()==3,"core");
        var db=new ShellDamage();
        bits.set(599);db.record(123,45,bits);db.record(123,45,new BitSet());
        var restored=ShellDamage.load(db.save(new net.minecraft.nbt.CompoundTag()));
        check(restored.read(123,45).equals(bits)&&bits.toByteArray().length==75,"saved");
        check(restored.read(123,46).isEmpty(),"different blueprint");
        check(restored.contains(123)&&!restored.contains(124),"pending damage before blueprint load");
        restored.read(123,45).clear();
        check(restored.read(123,45).equals(bits),"failed restoration cannot clear durable holes");
        restored.record(123,45,bits);
        check(restored.read(123,45).equals(bits),"idempotent retry");
        restored.retire(123);
        check(!restored.contains(123),"retire");
        var small=Arrays.copyOf(keys,600);var paint=Arrays.copyOf(colors,600);
        long[] ns=new long[600];int sum=0;
        for(int i=-500;i<ns.length;i++){
            long t=System.nanoTime();sum+=ShellMesh.bake(6,10,10,small,paint,bits).count();
            if(i>=0)ns[i]=System.nanoTime()-t;
        }
        Arrays.sort(ns);
        System.out.printf("OK %d checks, camouflage 2000 cells %d faces, bake600 p50=%dus p95=%dus sum=%d%n",n,faces,ns[300]/1000,ns[570]/1000,sum);
    }
}
