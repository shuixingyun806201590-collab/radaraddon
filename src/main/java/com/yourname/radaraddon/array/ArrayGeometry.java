package com.yourname.radaraddon.array;

/** The same base/turntable/trunnion transforms used by ArrayRenderer, expressed without client classes. */
public final class ArrayGeometry {
    private ArrayGeometry(){}
    public static float lift(float progress){return 2.8f*Math.max(0,Math.min(1,(1-progress)/.6f));}
    public static double[] normal(ArrayPose pose,boolean patriot,float yaw,float pitch){
        double t=patriot?Math.toRadians(pitch):0,b=patriot?Math.toRadians(yaw):0;
        // Normals use inverse scale; positions use forward scale.
        double[] n=pose.rotate(-Math.sin(b)*Math.cos(t)/pose.width(),Math.sin(t)/pose.height(),-Math.cos(b)*Math.cos(t));
        double len=Math.sqrt(n[0]*n[0]+n[1]*n[1]+n[2]*n[2]);
        return new double[]{n[0]/len,n[1]/len,n[2]/len};
    }
    public static double[] center(ArrayPose pose,boolean patriot,float yaw,float pitch){
        return center(pose,patriot,yaw,pitch,0);
    }
    public static double[] center(ArrayPose pose,boolean patriot,float yaw,float pitch,float lift){
        double t=Math.toRadians(pitch),b=Math.toRadians(yaw),z=2.18*Math.sin(t)-.06*Math.cos(t);
        double[] c=patriot?pose.rotate(z*Math.sin(b)*pose.width(),(.71+lift+2.18*Math.cos(t)+.06*Math.sin(t))*pose.height(),-2.5+z*Math.cos(b)):new double[]{0,0,0};
        return new double[]{c[0]+pose.x(),c[1]+pose.y(),c[2]+pose.z()};
    }
}
