package com.yourname.radaraddon.client.screen;

/** A 960 x 480 drafting area between the live status bars. Geometry and input share the transform. */
record HallCanvas(int width,int height,int left,int top,float scale) {
    static HallCanvas fit(int width,int height) {
        float scale=Math.min((width-6)/960f,(height-46)/480f);
        return new HallCanvas(width,height,Math.round((width-960*scale)*.5f),
                Math.round((height-480*scale)*.5f)-2,scale);
    }
    float x(double x) { return left+(float)x*scale; }
    float y(double y) { return top+(float)y*scale; }
    HallDeskHotspot hit(double x,double y) {
        return HallDeskHotspot.at((x-left)/scale,(y-top)/scale);
    }
}
