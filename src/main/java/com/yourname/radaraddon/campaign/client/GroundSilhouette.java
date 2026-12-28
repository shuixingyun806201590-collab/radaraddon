package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.farshell.GroundImage;
import org.joml.Matrix4f;

/** Opaque hulls, not billboards. All lengths in blocks, origin at the centre of the pad.
 * Cross sections, silhouettes and radar pivots follow the corresponding authored models. */
final class GroundSilhouette {
    private static final int TREAD=0x323832, DARK=0x404a42, GLASS=0x263d46, STEEL=0x91968a;
    private final Matrix4f local=new Matrix4f();
    private final GroundPaint palette;
    private VertexConsumer out;
    private final int shell, band;

    private GroundSilhouette(GroundPaint p) {
        palette=p;
        shell=p.paint;
        band=p.band;
        out=p.body;
    }

    static void build(GroundPaint paint,int type,boolean detail) {
        GroundSilhouette rig=new GroundSilhouette(paint);
        if (type<=GroundImage.PAC3) rig.patriot(type==GroundImage.PAC3,detail);
        else if (type==GroundImage.SMERCH) rig.rockets();
        else rig.tracked(type);
    }

    private void patriot(boolean sixteen,boolean detail) {
        box(0,1.07,.74,3.0,.43,7.75,shell);
        box(0,.87,-3.45,.9,.35,1.55,DARK);
        box(0,1.78,3.65,2.73,1.10,1.6,shell);
        box(0,2.36,3.65,2.74,.1,1.6,band);
        for (int side : new int[]{-1,1}) {
            for(int axle=0;axle<3;++axle)
                box(side*1.21,.52,3.8-axle*1.21,.57,1.04,1.02,TREAD);
            box(side*1.7,.62,-2.35,.4,1.24,.45,DARK);
            box(side*1.3,1.18,-2.35,1.3,.34,.43,shell);
        }
        box(0,1.85,-1.63,2.8,1.1,2.05,DARK);
        local.translate(0,2.28f,-2.25f).rotateX(.92f);
        int n=sixteen && detail?4:2;
        double s=2.72/n;
        for(int row=0;row<n;++row) for(int col=0;col<n;++col) {
            double x=(col+.5)*s-1.36,z=(row+.5)*s-1.36;
            box(x,2.94,z,s*.95,5.88,s*.95,shell);
            box(x,5.88,z,s*.91,.13,s*.91,sixteen?DARK:STEEL);
            box(x,5.45,z,s,.22,s,band);
            if(detail){
                box(x,1.2,z,s,.14,s,DARK);
                box(x,4.25,z,s,.14,s,DARK);
            }
        }
    }

    private void rockets() {
        box(0,1.04,-.20,3.45,1.02,12.4,DARK);
        for(int i=0;i<4;++i) for(int side=-1;side<=1;side+=2)
            box(side*1.51,.76,i*2.6-3.65,.72,1.52,1.48,TREAD);
        box(0,2.04,4.59,3.46,1.85,2.9,shell);
        box(0,2.48,6.06,3.18,.66,.1,GLASS);
        box(0,2.99,4.59,3.44,.12,1.08,band);
        box(0,1.91,-2.31,3.45,1.46,3.9,shell);
        local.translate(0,2.85f,-4.37f).rotateX(-.54f);
        for(int row=-1;row<=1;++row) for(int col=0;col<4;++col) {
            double x=(col-1.5)*.79,y=row*.78;
            box(x,y,3.52,.72,.72,7.04,shell);
            box(x,y,7.06,.58,.58,.08,TREAD);
        }
        box(0,0,6.33,3.2,2.36,.28,band);
    }

    private void tracked(int type) {
        boolean tor=type==GroundImage.TOR, gun=type==GroundImage.GEPARD;
        double width=tor?3.24:3.62;
        box(0,1.07,-.09,width,1.42,7.63,shell);
        for(int side=-1;side<=1;side+=2)
            box(side*(width*.5-.38),.58,-.12,.8,1.16,7.46,TREAD);
        box(0,1.79,2.58,width,.17,.54,band);
        if(tor){
            box(0,2.67,-.25,2.97,1.95,4.02,shell);
            box(0,2.95,1.9,2.42,1.46,.56,STEEL);
            box(0,3.67,.36,2.4,.13,1.9,DARK);
            box(0,3.99,-1.8,.4,1,.43,DARK);
            radar(-1.8,4.83,2.79,1.24);
        } else if(gun){
            box(0,2.28,.43,2.72,1.26,3.32,shell);
            box(0,2.93,1.92,1.28,1.04,.68,STEEL);
            for(int side=-1;side<=1;side+=2){
                box(side*1.52,2.54,1.22,.63,.72,2.92,DARK);
                box(side*1.52,2.54,3.66,.27,.28,2.2,TREAD);
            }
            box(0,3.08,-1.95,.31,1.56,.31,DARK);
            radar(-2.12,4.31,2.49,1.35);
        } else {
            box(0,2.08,.42,3.08,.92,3.31,shell);
            box(0,2.62,.42,2.42,.21,2.56,shell);
            box(0,2.29,3.82,.35,.34,4.43,TREAD);
            box(.7,2.99,.28,.23,.72,.23,DARK);
            box(.7,3.38,.61,.21,.18,1.6,TREAD);
        }
    }

    private void radar(double z,double y,double width,double height){
        out=palette.radar;
        palette.pivotZ=(float)z;
        box(0,y,z,width,height,.33,DARK);
        box(0,y,z+.18,width*.93,height*.84,.05,STEEL);
        box(0,y,z-.18,width*.93,height*.84,.05,band);
    }

    private void box(double x,double y,double z,double width,double height,double length,int rgb) {
        float a=(float)(x-width*.5), b=(float)(x+width*.5);
        float c=(float)(y-height*.5), d=(float)(y+height*.5);
        float e=(float)(z-length*.5), f=(float)(z+length*.5);
        face(rgb,.73f,a,c,e,b,c,e,b,d,e,a,d,e);
        face(rgb,.81f,a,c,f,b,c,f,b,d,f,a,d,f);
        face(rgb,.66f,a,c,e,a,c,f,a,d,f,a,d,e);
        face(rgb,.87f,b,c,e,b,c,f,b,d,f,b,d,e);
        face(rgb,.54f,a,c,e,b,c,e,b,c,f,a,c,f);
        face(rgb,1f,a,d,e,b,d,e,b,d,f,a,d,f);
    }

    private void face(int rgb,float shade,float ax,float ay,float az,float bx,float by,float bz,
                      float cx,float cy,float cz,float dx,float dy,float dz){
        int r=(int)((rgb>>16)*shade),g=(int)((rgb>>8&255)*shade),b=(int)((rgb&255)*shade);
        out.vertex(local,ax,ay,az).color(r,g,b,255).endVertex();
        out.vertex(local,bx,by,bz).color(r,g,b,255).endVertex();
        out.vertex(local,cx,cy,cz).color(r,g,b,255).endVertex();
        out.vertex(local,dx,dy,dz).color(r,g,b,255).endVertex();
    }
}
