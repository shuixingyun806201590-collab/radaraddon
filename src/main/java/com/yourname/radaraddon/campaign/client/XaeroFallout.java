package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignNuke;
import com.yourname.radaraddon.client.FalloutTint;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.ListTag;

import java.util.ArrayList;

/** The public campaign snapshot owns grey zones. A separate, server-timed heartbeat supplies
 * active radiation clocks only. A missing heartbeat must never declare a zone safe. */
final class XaeroFallout {
    private final ArrayList<XaeroFalloutDisc> discs=new ArrayList<>();
    private ListTag snapshot;

    void clear() {
        discs.clear();
        snapshot=null;
    }

    void update(ListTag ruins) {
        if (ruins.equals(snapshot)) return;
        clear();
        snapshot=ruins.copy();
        for (int i=0;i<Math.min(ruins.size(),CampaignNuke.MAX_GRAY);i++) {
            var zone=ruins.getCompound(i);
            double x=zone.getDouble("x"),z=zone.getDouble("z"),radius=zone.getDouble("r");
            if (radius>0 && Double.isFinite(x) && Double.isFinite(z) && Double.isFinite(radius))
                discs.add(new XaeroFalloutDisc(x,z,radius,zone.getBoolean("active")));
        }
        // Paint active hatching last. Where another blast overlaps an old centre,
        // never print an "advance" message on top of its contamination.
        discs.sort((a,b)->Boolean.compare(a.active,b.active));
        for (var d:discs) {
            if (d.active) break;
            for (int i=discs.size()-1;i>=0;i--) {
                var other=discs.get(i);
                if (!other.active) break;
                if (Math.hypot(d.x-other.x,d.z-other.z)<other.radius) {
                    d.obscured=true;
                    break;
                }
            }
        }
    }

    void draw(ThreatCanvas c,XaeroViewport view) {
        for (int i=0;i<discs.size();i++) {
            var d=discs.get(i);
            double x=view.x(d.x),y=view.y(d.z),r=view.pixels(d.radius);
            if (!(r>=1 && Double.isFinite(r) && view.near(x,y,r))) continue;
            double dx=view.w()*.5-x,dy=view.h()*.5-y;
            double dist=Math.hypot(dx,dy),half=Math.hypot(view.w(),view.h())*.5+2;
            if (dist>r+half) continue;
            wash(c,view,x,y,r,d.active,r>dist+half);
            hatch(c,view,x,y,r,d.active);
            if (r<=dist+half) ring(c,view,x,y,r,d.active,dist,half,Math.atan2(dy,dx));
        }
    }

    // A faint continuous wash beneath the hatching. Adjacent trapezoids share
    // their edges. Cosine spacing keeps the tangent ends round at any zoom.
    private static void wash(ThreatCanvas c,XaeroViewport v,double x,double y,double r,boolean active,boolean full) {
        int color=active?0x8B814D:0x6F8395;
        float opacity=active?.18f:.14f;
        if (full) {
            c.mapLine(0,v.h()*.5,v.w(),v.h()*.5,v.h(),color,opacity);
            return;
        }
        double left=Math.max(0,x-r),right=Math.min(v.w(),x+r);
        if (left>=right) return;
        int pieces=Math.max(6,Math.min(128,(int)Math.ceil(2*Math.sqrt(right-left))));
        double a=left,top=0,bottom=0;
        for (int i=0;i<=pieces;i++) {
            double b=left+(right-left)*(.5-.5*Math.cos(i*Math.PI/pieces));
            double d=Math.abs(b-x),half=Math.sqrt(Math.max(0,(r-d)*(r+d)));
            double t=Math.min(v.h(),Math.max(0,y-half)),u=Math.min(v.h(),Math.max(0,y+half));
            if (i>0 && bottom>top) c.mapTriangle(a,top,a,bottom,b,t,color,opacity);
            if (i>0 && u>t) c.mapTriangle(a,bottom,b,u,b,t,color,opacity);
            a=b; top=t; bottom=u;
        }
    }

    // Chords of constant x+y, fixed to the disc centre. Limit their index range to
    // the viewport before drawing, even if the projected radius is millions of pixels.
    private static void hatch(ThreatCanvas c,XaeroViewport v,double x,double y,double r,boolean active) {
        double pitch=active?10:12, width=active?2.2:1.8;
        double centre=x+y, extent=r*Math.sqrt(2);
        double start=Math.max(0,centre-extent), end=Math.min(v.w()+(double)v.h(),centre+extent);
        double first=start+(centre-start)%pitch;
        if (first<start) first+=pitch;
        for (double s=first;s<=end;s+=pitch) {
            double mid=x+(s-centre)*.5, d=Math.abs(s-centre)*Math.sqrt(.5);
            double half=Math.sqrt(Math.max(0,(r-d)*(r+d)*.5));
            double a=Math.max(Math.max(0,s-v.h()),mid-half);
            double b=Math.min(Math.min(v.w(),s),mid+half);
            if (b>a) c.mapLine(a,s-a,b,s-b,width,active?0xB5A254:0x8296A9,active?.38f:.29f);
        }
    }

    // Bound dashes by the visible arc like XaeroRange. Use an integral period count
    // so the pattern stays fixed during panning and has no east-facing seam.
    private static void ring(ThreatCanvas c,XaeroViewport v,double x,double y,double r,boolean active,
                             double distance,double half,double angle) {
        double arc=distance<=half?Math.PI:Math.asin(half/distance);
        double turn=2*Math.PI, periods=Math.max(6,Math.rint(turn*r/10)), step=turn/periods;
        double first=Math.floor((angle-arc)/step)*step;
        int count=(int)Math.min(2048,Math.min(periods,Math.ceil((angle+arc-first)/step)));
        for (int i=0;i<count;i++) {
            double a=first+i*step, b=a+step*.58;
            double px=x+r*Math.cos(a),py=y+r*Math.sin(a);
            if (!v.near(px,py,8)) continue;
            c.mapLine(px,py,x+r*Math.cos(b),y+r*Math.sin(b),active?1.35:1.1,
                    active?0xDAC468:0xABC1D3,active?.90f:.78f);
        }
    }

    void labels(GuiGraphics g,Font font,XaeroViewport view) {
        for (int i=discs.size()-1;i>=0;i--) {
            var d=discs.get(i);
            double x=view.x(d.x),y=view.y(d.z),r=view.pixels(d.radius);
            if (d.obscured || !(r>=1 && Double.isFinite(r))) continue;
            if (!view.near(x,y,0)) {
                // Keep a radiation warning visible when zoomed inside a disc whose centre has left the map.
                if (!d.active || Math.hypot(x-view.w()*.5,y-view.h()*.5)>=r) continue;
                x=Math.max(0,Math.min(view.w(),x));
                y=Math.max(0,Math.min(view.h(),y));
            }
            String text=d.active ? d.timer(FalloutTint.remaining(d.x,d.z,d.radius))
                    : r<9 ? "战术灰区" : "战术灰区 · 无野战拦截，可推进";
            XaeroLabels.current().priority(g,font,text,(int)x,(int)y,14);
        }
    }
}
