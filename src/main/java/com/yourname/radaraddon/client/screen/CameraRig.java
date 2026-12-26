package com.yourname.radaraddon.client.screen;

/** Time-based room projection. A held destination can be dispatched exactly once. */
final class CameraRig {
    private enum Phase { WIDE, PUSH, HOLD, PULL }
    private Phase phase=Phase.WIDE;
    private HallDeskHotspot target,highlight;
    private long started,entered,previous,barAt;
    private double cx,cy,zoom,from,fold,parallaxX,parallaxY;
    private String job;
    private float bar;

    boolean active() { return phase!=Phase.WIDE; }
    boolean held() { return phase==Phase.HOLD; }
    boolean pushing() { return phase==Phase.PUSH; }
    HallDeskHotspot target() { return target; }

    boolean push(HallDeskHotspot part,long now) {
        if(active() || part==null) return false;
        switch(part) {
            case FOLDER -> aim(.180,.835,2.8);
            case TERMINAL -> aim(.159,.532,4.8);
            case MAP -> aim(.519,.796,2.4);
            case NEWS -> aim(.870,.690,2.6);
            default -> { return false; }
        }
        target=part;
        started=now;
        phase=Phase.PUSH;
        highlight=null;
        return true;
    }
    private void aim(double x,double y,double z) { cx=x;cy=y;zoom=z; }

    HallDeskHotspot dispatch(long now) {
        if(!pushing() || now-started<480) return null;
        phase=Phase.HOLD;
        return target;
    }

    void pull(long now) {
        if(phase==Phase.PULL || !active()) return;
        from=progress(now);
        fold=unfold(now);
        started=now;
        phase=Phase.PULL;
    }

    // Invert the x(t) component before sampling y(t) of cubic-bezier(.22,1,.36,1).
    static double ease(double x) {
        if(x<=0) return 0;
        if(x>=1) return 1;
        double lo=0,hi=1,t=.5;
        for(int i=0;i<22;i++) {
            t=.5*(lo+hi);
            double u=1-t;
            if(3*u*u*t*.22+3*u*t*t*.36+t*t*t<x) lo=t; else hi=t;
        }
        return 1-(1-t)*(1-t)*(1-t);
    }

    double progress(long now) {
        return switch(phase) {
            case WIDE -> 0;
            case HOLD -> 1;
            case PUSH -> ease((now-started)/480.);
            case PULL -> from*(1-ease((now-started)/400.));
        };
    }

    double unfold(long now) {
        return switch(phase) {
            case WIDE -> 0;
            case HOLD -> 1;
            case PUSH -> Math.max(0,Math.min(1,(now-started-60)/420.));
            case PULL -> fold*Math.max(0,1-(now-started)/250.);
        };
    }

    HallCanvas view(HallCanvas base,int mx,int my,long now) {
        if(phase==Phase.PULL && now-started>=400) {
            phase=Phase.WIDE;
            target=null;
        }
        double dt=previous==0?0:Math.max(0,Math.min(now-previous,100));
        previous=now;
        double t=progress(now);
        double dx=0,dy=0;
        if(!active()) {
            dx=Math.min(1,Math.max(-1,2.*mx/base.width()-1));
            dy=Math.min(1,Math.max(-1,2.*my/base.height()-1));
        }
        double smooth=1-Math.exp(-dt/70.);
        parallaxX+=(dx-parallaxX)*smooth;
        parallaxY+=(dy-parallaxY)*smooth;
        // Slight overscan pays for the pan. HUD and mouse stay in screen coordinates.
        double rest=1+.005*Math.max(Math.abs(parallaxX),Math.abs(parallaxY));
        double z=rest+(zoom-rest)*t;
        float scale=(float)(base.scale()*z);
        // Interpolate the projected translation. Interpolating centre and zoom independently
        // pushes the CRT beyond the left edge halfway through its 4.8x zoom.
        double shift=t*zoom/z, pan=.0023*(1-t)*rest/z;
        double x=.5+(cx-.5)*shift+parallaxX*pan;
        double y=.5+(cy-.5)*shift+parallaxY*pan;
        return new HallCanvas(base.width(),base.height(),
                (float)(base.width()*.5-x*HallCanvas.W*scale),
                (float)(base.height()*.5-y*HallCanvas.H*scale),scale);
    }
    void hover(HallDeskHotspot next,long now) {
        if(next!=highlight) { highlight=next; entered=now; }
    }
    double bracket(long now) { return 1-ease((now-entered)/120.); }

    float research(String key,float real,long now) {
        if(job==null || !job.equals(key)) { job=key; bar=real; }
        else bar+=(real-bar)*(float)(1-Math.exp(-Math.max(0,now-barAt)/180.));
        barAt=now;
        return bar;
    }
}
