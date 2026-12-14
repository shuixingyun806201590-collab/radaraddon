package com.yourname.radaraddon.limb.art;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Vector3d;

public final class HingeFacesCheck {
    public static void main(String[] args) throws Exception {
        var kinds = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/radaraddon/limb/hinge_art.json")))
                .getAsJsonObject().getAsJsonObject("kinds");
        for (String kind : new String[]{"std","wide"}) {
            var art = LimbHingeArt.parse(kinds.getAsJsonObject(kind));
            int tested=0, skipped=0, rejected=0;
            var clip = new org.joml.Matrix4f().perspective(1.1f,1.7f,0.05f,512);
            if (!LimbFaceRuns.perspective(clip)
                    || LimbFaceRuns.perspective(new org.joml.Matrix4f().ortho(-1,1,-1,1,0.5f,1f))
                    || LimbFaceRuns.perspective(new org.joml.Matrix4f().m23(Float.NaN)))
                throw new AssertionError("projection gate");
            double[] body=new double[16];
            for (var qs : art.bodies) {
                var runs=new LimbFaceRuns(qs);
                if (runs.outside(0,0,0) || runs.outside(Double.NaN,0,0)) throw new AssertionError();
                for (int a=0; a<72; a++) {
                    LimbHingePose.mulInto(LimbHingePose.translate(new double[]{a-36,0,-12}),LimbHingePose.rotY(a),body);
                    if(!runs.visible(clip,body)) {
                        rejected++;
                        for(var q:qs) for(int k=0;k<12;k+=3) {
                            double[] v=q.pos;
                            var pt=LimbHingePose.apply(body,v[k],v[k+1],v[k+2]);
                            if(clip.testPoint((float)pt[0],(float)pt[1],(float)pt[2])) throw new AssertionError("visible corner");
                        }
                    }
                    double x=16*Math.cos(a), y=9*Math.sin(a*0.7), z=16*Math.sin(a);
                    if (!runs.outside(x,y,z)) throw new AssertionError();
                    for (int i=0; i<qs.size();) {
                        int end=runs.end[i];
                        if (end<=i) throw new AssertionError();
                        double[] n=qs.get(i).normal;
                        boolean hidden=runs.behind(i,(float)n[0],(float)n[1],(float)n[2],x,y,z);
                        for (;i<end;i++) {
                            var v=qs.get(i).pos;
                            Vector3d origin=new Vector3d(v[0],v[1],v[2]);
                            var cross=new Vector3d(v[3],v[4],v[5]).sub(origin).cross(new Vector3d(v[9],v[10],v[11]).sub(origin));
                            double side=cross.dot(new Vector3d(x,y,z).sub(origin));
                            if (hidden && side>1e-10) throw new AssertionError(kind+" "+i+" "+side);
                            tested++;
                            if(hidden) skipped++;
                        }
                    }
                }
            }
            if (rejected==0 || skipped<tested*0.4) throw new AssertionError();
            System.out.println(kind+" skipped="+skipped+" tested="+tested+" rejected="+rejected);
        }
    }
}
