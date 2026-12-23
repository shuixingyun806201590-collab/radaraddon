package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.Random;
import java.util.UUID;

public final class TrailRegression {
    private static final Vec3 R = new Vec3(1,0,0), U = new Vec3(0,1,0);
    private static final Matrix4f M = new Matrix4f();
    private static int oldTemps, newTemps, vertices;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void compare(float[] expected, float[] actual) {
        for (int i=0; i<expected.length; i++) {
            check(Math.abs(expected[i]-actual[i]) < 1e-6f, "position, color or UV mismatch");
        }
        vertices++;
    }

    private static MissileTrailSegment segment(Vec3 a, Vec3 b, double age) {
        return new MissileTrailSegment(a,b,R,U,age,age+4,.8,1.1,a.lerp(b,.5).lengthSqr(),91);
    }

    private static void geometry(MissileTrailSegment s, boolean thin, boolean indexed) {
        var before = new BufferBuilder();
        var now = new BufferBuilder();
        int start = Vec3.created;
        OldMissileTrailMesh.smoke(before,M,s,thin,indexed);
        OldMissileTrailMesh.billows(before,M,s,R,U,8,indexed);
        oldTemps += Vec3.created-start;
        start = Vec3.created;
        MissileTrailMesh.smoke(now,M,s,thin,indexed);
        MissileTrailMesh.billows(now,M,s,R,U,8,indexed);
        newTemps += Vec3.created-start;
        check(now.vertices.size()==before.vertices.size(),"smoke size");
        for (int i=0;i<now.vertices.size();i++) compare(before.vertices.get(i),now.vertices.get(i));
        before.vertices.clear();
        now.vertices.clear();
        OldMissileTrailMesh.flame(before,M,s.a(),s.b(),R,.8f,120);
        MissileTrailMesh.flame(now,M,s.a(),s.b(),R,.8f,120,indexed);
        check(before.vertices.size()==90 && now.vertices.size()==(indexed?60:90),"flame size");
        int[] order={0,1,2,0,2,3};
        for(int i=0;i<90;i++) {
            compare(before.vertices.get(i),now.vertices.get(indexed?i/6*4+order[i%6]:i));
        }
    }

    private static void history() {
        UUID id=new UUID(73,99);
        var before=new OldMissileFarTrailTrack(id);
        var now=new MissileFarTrailTrack(id);
        for(int tick=0;tick<9000;tick++) {
            boolean on=tick%37!=0;
            int x=tick%147<35?700:0;
            before.push(x,tick,7,on,tick,tick);
            now.push(x,tick,7,on,tick,tick);
            if(tick%20!=0)continue;
            before.compact(tick);
            now.compact(tick);
            check(before.count==now.count,"history count");
            for(int a=0;a<now.count;a++){
                int i=before.prev(a),j=now.prev(a);
                check(before.position[i].distanceToSqr(now.position[j])==0 &&
                        before.time[i]==now.time[j] && before.joined[i]==now.joined[j],"wrap and disconnect");
                check(now.turbulence[j]==MissileTrailStyle.turbulence(now.time[j],99),"cached turbulence");
                check(now.drifted(a,tick+.2,R).distanceToSqr(before.drifted(a,tick+.2).subtract(R))<1e-15,
                        "drift changed");
            }
        }
    }

    public static void main(String[] args) {
        history();
        var random=new Random(87);
        for(double cap : new double[]{100, Double.POSITIVE_INFINITY}) {
            OldMissileTrailMesh.farCap(cap);
            MissileTrailMesh.farCap(cap);
            for(int i=0;i<128;i++) {
                Vec3 a=new Vec3(random.nextDouble()*500,random.nextDouble()*100,random.nextDouble()*2200);
                geometry(segment(a,a.add(3,4,5),i*11),(i&1)!=0,(i&2)!=0);
            }
        }
        check(oldTemps>0 && newTemps==0,"unexpected Vec3 construction in smoke geometry");
        var a=new Vec3(0,0,12);
        check(MissileTrailStyle.detailCount(segment(a,a.add(0,0,20),10),0)==1,"end-on overlap");
        check(MissileTrailStyle.detailCount(segment(a,a.add(20,0,0),10),2)==8,"fresh segment quality");
        check(MissileTrailStyle.detailCount(segment(a,a.add(20,0,0),40),2)==2,"older pressure cap");
        System.out.printf("PASS 9000 history ticks, %d vertex comparisons, 256 smoke segments Vec3 constructors %d -> %d%n",
                vertices,oldTemps,newTemps);
    }
}
