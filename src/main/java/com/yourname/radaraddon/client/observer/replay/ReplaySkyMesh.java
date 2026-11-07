package com.yourname.radaraddon.client.observer.replay;

import java.util.Arrays;
import java.util.Random;

/** Bounded, deterministic unit sphere, sun/moon and stars. No world, textures or particles. */
public final class ReplaySkyMesh {
    public static final int STRIDE=7, MAX_VERTICES=8192;
    private final float[] vertices=new float[MAX_VERTICES*STRIDE];
    private int cursor;

    public static float[] build(ReplaySkyStyle style) {
        if(style==ReplaySkyStyle.OFF)return new float[0];
        ReplaySkyMesh mesh=new ReplaySkyMesh();
        for(int lat=0;lat<24;lat++)for(int lon=0;lon<48;lon++) {
            mesh.point(style,lat,lon);mesh.point(style,lat+1,lon);mesh.point(style,lat,lon+1);
            mesh.point(style,lat,lon+1);mesh.point(style,lat+1,lon);mesh.point(style,lat+1,lon+1);
        }
        if(style==ReplaySkyStyle.NIGHT) {
            Random random=new Random(0x5A17C0DEL);
            for(int i=0;i<64;i++) {
                double y=.12+random.nextDouble()*.87,azimuth=random.nextDouble()*Math.PI*2;
                double h=Math.sqrt(1-y*y),radius=.0009+random.nextDouble()*.001;
                mesh.disc(h*Math.cos(azimuth),y,h*Math.sin(azimuth),radius,4,0xd7e5ff,.45f+random.nextFloat()*.4f,false);
            }
        }
        double y=style==ReplaySkyStyle.DUSK?.075:style==ReplaySkyStyle.NIGHT?.55:.62;
        double h=Math.sqrt(1-y*y),azimuth=-.8;
        double x=Math.cos(azimuth)*h,z=Math.sin(azimuth)*h;
        int tint=style==ReplaySkyStyle.NIGHT?0xd7e5ff:style==ReplaySkyStyle.DUSK?0xffbc78:0xfff4d1;
        mesh.disc(x,y,z,.13,48,tint,.12f,true);
        mesh.disc(x,y,z,.045,48,tint,.22f,true);
        mesh.disc(x,y,z,style==ReplaySkyStyle.NIGHT?.009:.011,48,tint,1,false);
        return Arrays.copyOf(mesh.vertices,mesh.cursor);
    }
    private void point(ReplaySkyStyle style,int lat,int lon) {
        double elevation=-Math.PI/2+lat*Math.PI/24,azimuth=lon*Math.PI/24;
        double y=Math.sin(elevation),h=Math.cos(elevation);
        vertex(h*Math.cos(azimuth),y,h*Math.sin(azimuth),color(style,y),1);
    }
    private static int color(ReplaySkyStyle style,double y) {
        int zenith,horizon,below;
        switch(style) {
            case DUSK -> {zenith=0x253755;horizon=0xe9aa82;below=0x8f929e;}
            case NIGHT -> {zenith=0x081325;horizon=0x39495e;below=0x202e40;}
            default -> {zenith=0x3869ab;horizon=0xc4d9e5;below=0x889da9;}
        }
        double t=y>=0?Math.pow(Math.min(1,y),.55):Math.min(1,-y*2);
        int end=y>=0?zenith:below;
        return (mix(horizon>>16,end>>16,t)<<16)|(mix(horizon>>8,end>>8,t)<<8)|mix(horizon,end,t);
    }
    private static int mix(int a,int b,double t) { return (int)Math.round((a&255)*(1-t)+(b&255)*t); }
    /** Tangent-space fan avoids equirectangular seams; outer halo vertices have zero alpha. */
    private void disc(double x,double y,double z,double radius,int segments,int color,float alpha,boolean fade) {
        double h=Math.hypot(x,z),ux=z/h,uz=-x/h,vx=y*uz,vy=h,vz=-y*ux;
        for(int i=0;i<segments;i++) {
            vertex(x*.96,y*.96,z*.96,color,alpha);
            for(int j=i;j<=i+1;j++) {
                double a=j*Math.PI*2/segments,u=Math.cos(a)*radius,v=Math.sin(a)*radius;
                vertex(x*.96+ux*u+vx*v,y*.96+vy*v,z*.96+uz*u+vz*v,color,fade?0:alpha);
            }
        }
    }
    private void vertex(double x,double y,double z,int color,float alpha) {
        if(cursor+STRIDE>vertices.length)throw new IllegalStateException("replay sky vertex budget");
        vertices[cursor++]=(float)x;vertices[cursor++]=(float)y;vertices[cursor++]=(float)z;
        vertices[cursor++]=((color>>16)&255)/255f;vertices[cursor++]=((color>>8)&255)/255f;
        vertices[cursor++]=(color&255)/255f;vertices[cursor++]=alpha;
    }
}
