package com.yourname.radaraddon.client.screen;

/** The 1080p room, framebuffer art and GUI input share one centred projection. */
record HallCanvas(int width,int height,float left,float top,float scale) {
    static final int W=1920,H=1080;
    static final double DESK_Y=.6648, CRT_L=.1031, CRT_T=.4509, CRT_R=.2156, CRT_B=.6130;

    static HallCanvas fit(int width,int height) {
        float sx=width/(float)W,sy=height/(float)H;
        float cover=Math.max(sx,sy);
        // Keep the whole console when cover would crop its outer handles or the HUD would hide them.
        boolean safe=width>=W*cover*.95f && height-2*bottomBar(height)>=H*cover*.83f
                && height-40>=H*cover*.824f;
        float s=safe ? cover : Math.min(sx,sy);
        return new HallCanvas(width,height,(width-W*s)*.5f,(height-H*s)*.5f,s);
    }
    static int bottomBar(int height) { return height<280 ? 19 : 23; }
    float x(double nx) { return left+(float)(W*scale*nx); }
    float y(double ny) { return top+(float)(H*scale*ny); }
    HallDeskHotspot hit(double x,double y) {
        if(y<20 || y>=height-bottomBar(height)) return null;
        return HallDeskHotspot.at((x-left)/(scale*W),(y-top)/(scale*H));
    }

    static double mapX(double u,double v) {
        double left=.350+(.265-.350)*v, right=.655+(.745-.655)*v;
        return left+(right-left)*u;
    }
    static double mapY(double v) { return .690+.210*v; }
}
