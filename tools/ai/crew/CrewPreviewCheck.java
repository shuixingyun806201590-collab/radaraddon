package com.yourname.radaraddon.crew.client;

import java.util.Random;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Headless checks against the client's actual JOML dependency. */
public final class CrewPreviewCheck {
    private static void require(boolean ok,String name) {
        if (!ok) throw new AssertionError(name);
    }
    private static Matrix4d sample(Matrix4d m) {
        return CrewPreviewMath.basis(new Vector3d().mulPosition(m),new Vector3d(1,0,0).mulPosition(m),
                new Vector3d(0,1,0).mulPosition(m),new Vector3d(0,0,1).mulPosition(m));
    }
    public static void main(String[] args) {
        require(CrewPreviewMath.basis(null,null,null,null)==null,"unloaded");
        require(sample(new Matrix4d().scale(1,0,1))==null,"singular");
        require(sample(new Matrix4d().translation(Double.NaN,0,0))==null,"nan");
        require(CrewPreviewMath.relative(null,new Matrix4d())==null,"missing root");
        require(CrewPreviewMath.stride(0,5,9,30)==0 && CrewPreviewMath.stride(20,30,4,0)==0,"empty budget");
        require(CrewPreviewMath.stride(50,50,20,50000)==1,"exact fit");
        require(CrewPreviewMath.stride(100000,1,1,50000)==2,"long thin model");
        Vector3f center=new Vector3f(3,-6,8);
        Matrix4f camera=CrewPreviewMath.camera(10,44,300,200,25,40,1,center,24);
        require(new Vector3f(center).mulPosition(camera).distance(160,148,200)<.001f,"centered");
        Random random=new Random(20261217);
        for (int i=0;i<512;i++) {
            Matrix4d parent=new Matrix4d().translation(28_000_000+i*3,-72, -29_000_000+i)
                    .rotateXYZ(i*.01,i*.021,i*.001).scale(.5+random.nextDouble());
            Matrix4d door=new Matrix4d().translation(2.3,1,4).rotateY(i*.15).translate(0,0,-1.5);
            var frame=CrewPreviewMath.relative(sample(parent).invert(),sample(new Matrix4d(parent).mul(door)));
            require(frame!=null,"pose "+i);
            Vector3f marker=new Vector3f(.5f,1.5f,2.5f).mulPosition(frame).mulPosition(camera);
            Vector3f expected=new Vector3f(.5f,1.5f,2.5f).mulPosition(new Matrix4f(door)).mulPosition(camera);
            require(marker.distance(expected)<.002f,"marker drift "+i);
            int x=1+random.nextInt(4096), y=1+random.nextInt(512), z=1+random.nextInt(64);
            int budget=1+random.nextInt(50000), step=CrewPreviewMath.stride(x,y,z,budget);
            require(reads(x,y,z,step)<=budget && (step==1 || reads(x,y,z,step-1)>budget),"budget "+i);
        }
        System.out.println("Crew preview: 512 moving poses, 512 scan budgets and edge cases passed");
    }
    static long reads(int x,int y,int z,int step) {
        return (1L+(x-1)/step)*(1+(y-1)/step)*(1+(z-1)/step);
    }
}
