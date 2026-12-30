package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.eventplatform.air.client.AirMark;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Same north-up and rotated transforms as the host maps. Never add persistent waypoints. */
public final class EventAirLayer {
    private static final int[] X=new int[128],Y=new int[128];
    private EventAirLayer() {}

    public static void draw(GuiGraphics g,int w,int h,double x,double z,double div,double cos,double sin,
                            double zoom,boolean mini,AirMark[] nodes, AirMark[] flights) {
        if (!(zoom>0 && div>0 && Double.isFinite(zoom+x+z+sin+cos+div))) return;
        var view=new XaeroViewport(w,h,x,z,zoom,div);
        var mc=Minecraft.getInstance();
        var c=new ThreatCanvas(g.pose().last().pose(),(float)(1/mc.getWindow().getGuiScale()));
        double turn=Math.atan2(sin,cos);
        c.begin();
        try {
            for (var site:nodes) {
                double dx=(site.x()/div-x)*zoom,dz=(site.z()/div-z)*zoom;
                double u=w*.5+cos*dx-sin*dz,v=h*.5+sin*dx+cos*dz;
                new XaeroRange(u,v,view.pixels(site.radius()),false,0).draw(c,view,false,site.rgb());
                if (!view.near(u,v,4)) continue;
                c.mapLine(u-3,v,u+3,v,6,0x09111b,.93f);
                c.mapLine(u-3,v,u+3,v,1.4,site.rgb(),1);
                c.mapLine(u,v-3,u,v+3,1.4,site.rgb(),1);
            }
            for (int i=0;i<flights.length;i++) {
                var mark=flights[i];
                double dx=(mark.x()/div-x)*zoom,dz=(mark.z()/div-z)*zoom;
                double u=w*.5+cos*dx-sin*dz,v=h*.5+sin*dx+cos*dz;
                X[i]=-1;
                if (!view.near(u,v,0)) continue;
                double a=Math.cos(turn+mark.yaw()),b=Math.sin(turn+mark.yaw());
                arrow(c,u,v,a,b,mini?5:8,0x07101a);
                arrow(c,u,v,a,b,mini?3.5:6,mark.rgb());
                if (u<4 || v<4 || u+mc.font.width(mark.label())+13>=w) continue;
                int left=(int)Math.round(u)+11,top=(int)Math.round(v)-4;
                if (mini && Math.hypot(left+mc.font.width(mark.label())-w*.5,Math.abs(top-h*.5)+9)>w*.5-2) continue;
                boolean clear=true;
                for (int k=0;k<i && clear;k++)
                    if (X[k]>=0 && Math.abs(top-Y[k])<11 && Math.abs(left-X[k])<94) clear=false;
                if (clear) {X[i]=left;Y[i]=top;}
            }
        } finally {c.end();}
        for (int i=0;i<flights.length;i++) if (X[i]>=0)
            g.drawString(mc.font,flights[i].label(),X[i],Y[i],0xff000000|flights[i].rgb(),true);
    }

    private static void arrow(ThreatCanvas c,double x,double y,double a,double b,double size,int color) {
        double tipX=x+a*size,tipY=y+b*size,backX=x-a*size*.72,backY=y-b*size*.72;
        c.mapTriangle(tipX,tipY,backX-b*size*.64,backY+a*size*.64,x-a*size*.3,y-b*size*.3,color,1);
        c.mapTriangle(tipX,tipY,backX+b*size*.64,backY-a*size*.64,x-a*size*.3,y-b*size*.3,color,1);
    }
}
