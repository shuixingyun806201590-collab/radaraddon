package com.yourname.radaraddon.client;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.Random;
public final class TrailWindowCheck {
    public static void main(String[] args) {
        var rng=new Random(8905);
        var window=new TrailWindow();
        var projection=new Matrix4f().perspective(1.3f,1.8f,.05f,256f);
        var model=new Matrix4f();
        var pose=new Matrix4f();
        window.set(projection,model,pose);
        assert window.outside(0,0,-4900,1)==0;
        assert window.outside(0,0,200,1)!=0;
        assert (window.outside(-330,0,-20,1)&window.outside(330,0,-20,1))==0;
        for(int i=0;i<10000;i++){
            pose.rotationXYZ(rng.nextFloat()*6,rng.nextFloat()*6,rng.nextFloat()*6);
            window.set(projection,model,pose);
            var clip=new Matrix4f(projection).mul(model).mul(pose);
            var a=new Vector4f(rng.nextInt(8000)-4000,rng.nextInt(8000)-4000,rng.nextInt(8000)-4000,1);
            var b=new Vector4f(rng.nextInt(8000)-4000,rng.nextInt(8000)-4000,rng.nextInt(8000)-4000,1);
            if((window.outside(a.x,a.y,a.z,36)&window.outside(b.x,b.y,b.z,36))==0)continue;
            for(int j=0;j<=20;j++){
                var mid=new Vector4f(a).lerp(b,j*.05f).mul(clip);
                assert Math.abs(mid.x)>mid.w || Math.abs(mid.y)>mid.w;
            }
        }
        System.out.println("PASS trail projection, crossing segments, 10000 rotations and far plane");
    }
}
