package com.yourname.radaraddon.campaign.client;

/** All lengths here are scaled GUI pixels. Camera coordinates are in the displayed dimension. */
record XaeroViewport(int w,int h,double camX,double camZ,double scale,double div) {
    double x(double world) { return w*.5+(world/div-camX)*scale; }
    double y(double world) { return h*.5+(world/div-camZ)*scale; }
    double worldX(double px) { return (camX+(px-w*.5)/scale)*div; }
    double worldZ(double py) { return (camZ+(py-h*.5)/scale)*div; }
    double pixels(double blocks) { return blocks/div*scale; }
    boolean near(double x,double y,double margin) { return x>=-margin && x<=w+margin && y>=-margin && y<=h+margin; }

    static void front(ThreatCanvas c,double x,double y,double u,double v,int color) {
        c.mapLine(x,y,u,v,3.2,color,.22f);
        c.mapLine(x,y,u,v,1.5,color,.90f);
    }

    /** Clip before dashing. A single zoomed-in province edge may be millions of pixels long. */
    void border(ThreatCanvas c,double x,double y,double u,double v,int color,boolean strong) {
        double dx=u-x,dy=v-y;
        double begin=0,end=1;
        if (dx==0) {
            if (x<-2 || x>w+2) return;
        } else {
            double a=(-2-x)/dx,b=(w+2-x)/dx;
            begin=Math.max(begin,Math.min(a,b)); end=Math.min(end,Math.max(a,b));
        }
        if (dy==0) {
            if (y<-2 || y>h+2) return;
        } else {
            double a=(-2-y)/dy,b=(h+2-y)/dy;
            begin=Math.max(begin,Math.min(a,b)); end=Math.min(end,Math.max(a,b));
        }
        if (end<=begin) return;
        if (strong) {
            front(c,x+dx*begin,y+dy*begin,x+dx*end,y+dy*end,color);
            return;
        }
        double length=Math.hypot(dx,dy);
        if (length<.25) return;
        double step=9/length,first=Math.floor(begin/step)*step;
        int count=(int)Math.min(2048,Math.ceil((end-first)/step));
        for (int i=0;i<count;i++) {
            double k=first+step*i;
            double a=Math.max(begin,k), b=Math.min(end,k+step*.54);
            if (b>a) c.mapLine(x+dx*a,y+dy*a,x+dx*b,y+dy*b,.85,color,.22f);
        }
    }
}
