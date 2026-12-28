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
        MissileTrailMesh.texture(now,M,s,8,indexed,0,1,0,1);
        newTemps += Vec3.created-start;
        check(now.vertices.size()==before.vertices.size(),"unchanged smoke budget");
        // The sprite strips and colours intentionally differ from the old discrete puffs.
        // Compare the indexed/triangle paths exactly, plus unchanged backing geometry.
        var alternate = new BufferBuilder();
        MissileTrailMesh.smoke(alternate,M,s,thin,!indexed);
        MissileTrailMesh.texture(alternate,M,s,8,!indexed,0,1,0,1);
        var quads = indexed ? now : alternate;
        var tris = indexed ? alternate : now;
        int[] order={0,1,2,0,2,3};
        for(int i=0;i<tris.vertices.size();i++) {
            compare(tris.vertices.get(i),quads.vertices.get(i/6*4+order[i%6]));
        }
        for (int i=0;i<(thin?2:5)*(indexed?4:6);i++) {
            for(int axis=0;axis<3;axis++)check(before.vertices.get(i)[axis]==now.vertices.get(i)[axis],"backing moved");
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
            check(now.count <= MissileFarTrailTrack.CAP && now.count >= Math.min(tick,100)*.95, "history bound");
            for(int a=0;a<now.count;a++){
                int i=before.prev(a),j=now.prev(a);
                check(now.turbulence[j]==MissileTrailStyle.turbulence(now.time[j],99),"cached turbulence");
                check(now.drifted(a,tick+.2,R).distanceToSqr(now.drifted(a,tick+.2).subtract(R))<1e-15,
                        "drift camera offset");
                if (tick-now.time[j] > 79) continue; // old history decimated beyond the first four seconds
                check(before.position[i].distanceToSqr(now.position[j])==0 &&
                        before.time[i]==now.time[j] && before.joined[i]==now.joined[j],"wrap and disconnect");

            }
        }
    }

    public static void main(String[] args) {
        history();
        var impact = new MissileFarTrailTrack(new UUID(0,1));
        impact.push(0,0,0,true,0,0);
        impact.push(36,0,0,true,2,2);
        impact.impact(54,0,0,3,3);
        impact.push(72,0,0,true,4,4);
        check(!impact.powered && impact.last().x==54 && impact.joined[impact.prev(0)] && impact.taper(0)<impact.taper(1),
                "terminal tapered at impact, late packets ignored");
        var stale = new MissileFarTrailTrack(new UUID(0,2));
        stale.push(0,0,0,true,0,0);
        stale.impact(1000,0,0,2,2);
        check(stale.count==1&&stale.powered,"distant effects cannot drag the wake");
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
