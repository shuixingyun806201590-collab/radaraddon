package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.campaign.SurveyStrip;

/** All times in seconds. Captures are anchored to distances, never to screen pixels. */
final class RadioReconFilm {
    static final double WIDTH=16.0*SurveyStrip.WIDTH, LIFE=3.6;
    final int frames;
    final double spacing;
    private final double[] exposed;
    private double last=-1,finish=-1;
    private int next;
    private double flightProgress;
    double progress(){return flightProgress;}

    RadioReconFilm(double length){
        frames=Math.max(2,(int)Math.round(length/Math.max(48,WIDTH*0.92)));
        spacing=length/frames;
        exposed=new double[frames];
    }

    // Ease towards the last delivered position. Never fly ahead on a cold or stalled window.
    void advance(double now,double delivered){
        double dt=last<0?0:Math.max(0,now-last);
        last=now;
        if(delivered<=flightProgress || finish>=0)return;
        double gap=delivered-flightProgress;
        double step=Math.min(dt*Math.min(0.55,3.0/frames),gap*(-Math.expm1(-dt/0.18)));
        flightProgress+=step;
        if(delivered>=1 && (1-flightProgress)*frames<0.002){
            flightProgress=1;finish=now;
        }
        while(next<frames && next+0.5<=flightProgress*frames)exposed[next++]=now;
    }

    double exit(double now){return finish<0?0:Math.min(1,(now-finish)/0.95);}
    boolean done(double now){return finish>=0 && now-finish>=LIFE;}
    int count(){return next;}
    double age(int i,double now){return now-exposed[i];}
    static int width(double stepPx){return Math.max(0,(int)Math.floor(stepPx-2));}
    static double fade(double age){
        double t=Math.max(0,Math.min(1,(age-1.7)/(LIFE-1.7)));
        return 1-t*t*(3-2*t);
    }
}
