package com.yourname.radaraddon.array;

/** Immutable, bounded cosmetic transform; degrees and block units, no weapon parameters. */
public record ArrayPose(float yaw, float pitch, float roll, float x, float y, float z, float width, float height, float headYaw, float headPitch) {
    public ArrayPose(float yaw,float pitch,float roll,float x,float y,float z,float width,float height){this(yaw,pitch,roll,x,y,z,width,height,0,15);}
    public static final ArrayPose DEFAULT = new ArrayPose(0,0,0,0,0,0,1,1);
    public boolean valid() {
        return finite(yaw,180) && finite(pitch,180) && finite(roll,180)
                && finite(x,2) && finite(y,2) && finite(z,2)
                && Float.isFinite(width) && width>=.25f && width<=2
                && Float.isFinite(height) && height>=.25f && height<=2
                && finite(headYaw,180) && finite(headPitch,90);
    }
    private static boolean finite(float v, float max) { return Float.isFinite(v) && Math.abs(v)<=max; }
    /** R = Ry(yaw) Rx(pitch) Rz(roll), also used verbatim by the renderer. */
    public double[] rotate(double a, double b, double c) {
        double rz=Math.toRadians(roll), rx=Math.toRadians(pitch), ry=Math.toRadians(yaw);
        double u=a*Math.cos(rz)-b*Math.sin(rz), v=a*Math.sin(rz)+b*Math.cos(rz);
        double w=v*Math.cos(rx)-c*Math.sin(rx), q=v*Math.sin(rx)+c*Math.cos(rx);
        return new double[]{u*Math.cos(ry)+q*Math.sin(ry),w,-u*Math.sin(ry)+q*Math.cos(ry)};
    }
    /** New block adjacent to source: snap to the closest local panel edge, preserving a single plane. */
    public ArrayPose adjacent(int dx,int dy,int dz) {
        double[] u=rotate(1,0,0), v=rotate(0,1,0);
        double du=dx*u[0]+dy*u[1]+dz*u[2], dv=dx*v[0]+dy*v[1]+dz*v[2];
        if(Math.max(Math.abs(du),Math.abs(dv))<.1) return this;
        boolean horizontal=Math.abs(du)>=Math.abs(dv);
        double[] delta=horizontal?rotate(Math.copySign(width,du),0,0):rotate(0,Math.copySign(height,dv),0);
        ArrayPose result=new ArrayPose(yaw,pitch,roll,(float)(x+delta[0]-dx),(float)(y+delta[1]-dy),(float)(z+delta[2]-dz),width,height,headYaw,headPitch);
        return result.valid()?result:null;
    }
}
