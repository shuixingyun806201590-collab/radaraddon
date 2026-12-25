package com.yourname.radaraddon.client.screen;

/** The image and pointer always use the same letterbox transform. */
record HallCanvas(int x,int y,int w,int h) {
    static HallCanvas fit(int width,int height) {
        int w=Math.min(width,height*16/9),h=Math.min(height,width*9/16);
        return new HallCanvas((width-w)/2,(height-h)/2,w,h);
    }
    int x(double u) { return x+(int)Math.round(w*u); }
    int y(double v) { return y+(int)Math.round(h*v); }
    HallDeskHotspot hit(double mx,double my) {
        return HallDeskHotspot.at((mx-x)/w,(my-y)/h);
    }
}
