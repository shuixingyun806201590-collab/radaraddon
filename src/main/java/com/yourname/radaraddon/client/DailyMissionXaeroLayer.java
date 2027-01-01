package com.yourname.radaraddon.client;

import com.yourname.radaraddon.campaign.client.ThreatCanvas;
import com.yourname.radaraddon.campaign.client.ThreatRecording;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.DailyMissionKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Owner-only temporary map ink. No global waypoints or map files. */
final class DailyMissionXaeroLayer {
    private static final int RED=0xf35648, AMBER=0xf8ae50, CYAN=0x62dfda, GRAY=0x898e8d;
    private static ThreatRecording cached;
    private static double scale;
    private static float pixel;

    private DailyMissionXaeroLayer() {}

    static boolean moving(DailyMission m) {
        return m.kind==DailyMissionKind.INTERCEPT || m.kind==DailyMissionKind.HVT_CONVOY;
    }

    static void invalidate() { cached=null; }

    static void paint(GuiGraphics g,int w,int h,double camX,double camZ,double px,double div) {
        var m=DailyMissionHudCue.current();
        if (m==null || !(px>0 && div>0)) return;
        float min=(float)(1/Minecraft.getInstance().getWindow().getGuiScale());
        if (cached==null || scale!=px/div || pixel!=min) {
            scale=px/div;
            pixel=min;
            cached=record(m,scale,min);
        }
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(w*.5+(m.x/div-camX)*px,h*.5+(m.z/div-camZ)*px,0);
            g.flush();
            ThreatCanvas.replay(pose.last().pose(),cached);
        } finally {
            pose.popPose();
        }
    }

    static ThreatRecording record(DailyMission m,double k,float min) {
        var c=ThreatCanvas.recorder(min);
        double r=Math.max(4,m.radius*k);
        switch (m.kind) {
            case CAP -> circle(c,r,CYAN,true);
            case CAS_FRONTLINE -> box(c,-r,-r,r,r,AMBER);
            case SEAD -> {
                circle(c,r,RED,false);
                double[] triangle={0,-7,7,6,-7,6};
                c.fill(triangle,RED,.6f);
                c.stroke(triangle,true,1.3,RED,1);
            }
            case BASE_DESTROY -> {
                polygon(c,m,k,r);
                for (int i=0;i<Math.min(6,m.marks.length-1);i+=2)
                    diamond(c,(m.marks[i]-m.x)*k,(m.marks[i+1]-m.z)*k,
                            (m.mask&(1<<(i/2)))!=0 ? GRAY : RED);
            }
            case CITY_BOMBING -> {
                polygon(c,m,k,r);
                var t=m.strike==null ? null : m.strike.target;
                double x=t==null ? 0 : (t.cx-m.x)*k,z=t==null ? 0 : (t.cz-m.z)*k;
                c.line(x-5,z,x+5,z,1.4,RED,1);
                c.line(x,z-5,x,z+5,1.4,RED,1);
            }
            case INTERCEPT,HVT_CONVOY -> route(c,m,k);
        }
        return c.recording();
    }

    private static void polygon(ThreatCanvas c,DailyMission m,double k,double r) {
        if (m.strike==null) {
            box(c,-r,-r,r,r,RED);
            return;
        }
        var t=m.strike.target;
        double[] p=new double[t.verts()*2];
        for (int i=0;i<t.verts();i++) {
            p[2*i]=(t.px[i]-m.x)*k;
            p[2*i+1]=(t.pz[i]-m.z)*k;
        }
        c.fill(p,RED,.2f);
        c.stroke(p,true,1.4,RED,1);
    }

    private static void route(ThreatCanvas c,DailyMission m,double k) {
        int ink=m.kind.fighter() ? CYAN : AMBER;
        double x=(m.endX-m.x)*k,z=(m.endZ-m.z)*k,len=Math.hypot(x,z);
        if (len>1) {
            double ux=x/len,uz=z/len;
            int spans=Math.min(96,Math.max(1,(int)Math.ceil(len/10)));
            for (int i=0;i<spans;i++) c.line(i*x/spans,i*z/spans,(i+.63)*x/spans,(i+.63)*z/spans,1.4,ink,.9f);
            c.fill(new double[]{x,z,x-ux*9-uz*4,z-uz*9+ux*4,x-ux*9+uz*4,z-uz*9-ux*4},ink,1);
        }
        diamond(c,(m.movingX-m.x)*k,(m.movingZ-m.z)*k,RED);
    }

    private static void circle(ThreatCanvas c,double r,int ink,boolean filled) {
        double[] p=new double[128];
        for (int i=0;i<64;i++) {
            double t=Math.PI*i/32;
            p[2*i]=r*Math.cos(t);
            p[2*i+1]=r*Math.sin(t);
        }
        if (filled) c.fill(p,ink,.13f);
        for (int i=0;i<p.length;i+=4) c.line(p[i],p[i+1],p[i+2],p[i+3],1.25,ink,filled ? .94f : .55f);
    }

    private static void diamond(ThreatCanvas c,double x,double y,int ink) {
        double[] shape={x,y-4,x+4,y,x,y+4,x-4,y};
        c.fill(shape,ink,1f);
        c.stroke(shape,true,1,0x3d3730,.95f);
    }

    private static void box(ThreatCanvas c,double x,double y,double x1,double y1,int ink) {
        double[] shape={x,y,x1,y,x1,y1,x,y1};
        c.fill(shape,ink,.17f);
        c.stroke(shape,true,1.45,ink,1f);
    }
}
