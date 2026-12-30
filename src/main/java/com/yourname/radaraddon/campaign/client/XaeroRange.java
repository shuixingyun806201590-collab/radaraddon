package com.yourname.radaraddon.campaign.client;

/** Angles are clipped against the viewport's circumscribed circle before subdividing.
 * Pattern phase is tied to north/east, so moving the map does not make the dashes crawl. */
record XaeroRange(double x,double y,double radius,boolean asm,double distance) {
    static final int SAM=0xe8963a, ASM=0x4aa8e8;
    int color() { return asm?ASM:SAM; }

    /** Returns the most north-easterly visible arc point when focused. */
    double[] draw(ThreatCanvas c,XaeroViewport v,boolean focus) {
        return draw(c,v,focus,color());
    }
    double[] draw(ThreatCanvas c,XaeroViewport v,boolean focus,int ink) {
        if (!(radius>=1 && Double.isFinite(radius))) return null;
        double dx=v.w()*.5-x,dy=v.h()*.5-y;
        double d=Math.hypot(dx,dy), half=Math.hypot(v.w(),v.h())*.5+2;
        if (d>radius+half) return null;
        if (focus) fill(c,v,radius>d+half);
        if (radius>d+half) return null;

        double angle=Math.atan2(dy,dx);
        double arc=d<=half ? Math.PI : Math.asin(half/d);
        double turn=2*Math.PI;
        // Round to a whole number of periods so the seam is invisible.
        double target=focus ? Math.min(12,Math.sqrt(radius)) : asm ? 14 : 10;
        double count=Math.max(focus?20:4,Math.round(turn*radius/target));
        double step=turn/count;
        double start=Math.floor((angle-arc)/step)*step;
        int n=(int)Math.min(2048,Math.min(count,Math.ceil((angle+arc-start)/step)));
        double best=Double.NEGATIVE_INFINITY,bx=0,by=0;
        for(int i=0;i<n;i++) {
            double a=start+i*step;
            double px=x+radius*Math.cos(a),py=y+radius*Math.sin(a);
            if (!v.near(px,py,18)) continue;
            double b=a+step*(focus?1:asm?.43:.56);
            c.mapLine(px,py,x+radius*Math.cos(b),y+radius*Math.sin(b),1,ink,focus?.82f:ink!=color()?.83f:asm?.26f:.32f);
            if (asm && !focus) {
                double u=a+.65*step,t=a+.77*step;
                c.mapLine(x+radius*Math.cos(u),y+radius*Math.sin(u),
                        x+radius*Math.cos(t),y+radius*Math.sin(t),1,color(),.26f);
            }
            if (focus && v.near(px,py,-10) && px-py>best) { best=px-py; bx=px; by=py; }
        }
        return best==Double.NEGATIVE_INFINITY ? null : new double[]{bx,by};
    }

    private void fill(ThreatCanvas c,XaeroViewport v,boolean full) {
        if (full) {
            c.mapLine(0,v.h()*.5,v.w(),v.h()*.5,v.h(),color(),.06f);
            return;
        }
        int start=Math.max(0,(int)Math.floor(y-radius)),end=Math.min(v.h(),(int)Math.ceil(y+radius));
        int pitch=Math.max(1,(end-start+539)/540);
        for (int row=start;row<end;row+=pitch) {
            int h=Math.min(end-row,pitch);
            double cy=row+h*.5,dy=cy-y;
            double half=Math.sqrt(Math.max(0,(radius-dy)*(radius+dy)));
            double left=Math.max(0,x-half),right=Math.min(v.w(),x+half);
            if (right>left) c.mapLine(left,cy,right,cy,h,color(),.06f);
        }
    }
}
