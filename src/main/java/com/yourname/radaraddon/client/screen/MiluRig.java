package com.yourname.radaraddon.client.screen;

/** Pose in the original 1200 x 1600 artwork space. No world or render state. */
final class MiluRig {
    static final int EAR=1, GLASSES=2, FACE=3, PIN=4, HAIR=5, HEAD=6;
    private long last=-1, touched=-10000, nextBlink=1800, blinkStart=-500;
    private int target, side=1;
    private double time, gazeX,gazeY, turn,nod, roll, chest, curl, trail, flick, stroke, push;
    double openness=1, mouth, smile, pupilX,pupilY, shine;
    double x,y;

    private static double clamp(double v) { return Math.max(-1,Math.min(1,v)); }
    private static double ramp(double v) {
        v=Math.max(0,Math.min(1,v));
        return v*v*(3-2*v);
    }
    private static double bell(double dx,double dy) {
        double w=Math.max(0,1-dx*dx-dy*dy);
        return w*w;
    }

    int hit(double mx,double my) {
        // Invert the current displacement before testing the rest-pose landmarks.
        double u=mx,v=my;
        for (int i=0;i<4;i++) {
            pose(u,v);
            u+=mx-x;
            v+=my-y;
        }
        if (bell((u-396)/78,(v-186)/82)>0 || bell((u-660)/71,(v-121)/84)>0) return EAR;
        if (bell((u-580)/128,(v-432+.207*(u-580))/44)>0) return GLASSES;
        if (bell((u-594)/103,(v-483)/92)>0) return FACE;
        if (bell((u-609)/44,(v-726)/54)>0) return PIN;
        if (bell((u-560)/170,(v-270)/164)>0) return HEAD;
        double d=Math.abs(u-595);
        if (v>290 && v<770 && d>111 && d<218+(v-290)*.30) return HAIR;
        if (v>=770 && v<1270 && d>262+(v-770)*.26 && d<302+(v-770)*.51) return HAIR;
        return 0;
    }

    void touch(int part,double mx) {
        touched=last;
        target=part;
        side=mx<550 ? -1 : 1;
    }

    int advance(long now,double mx,double my,boolean pet) {
        double dt=last<0 ? 0 : Math.min(.1,Math.max(0,now-last)*.001);
        last=now;
        time+=dt;
        double age=(now-touched)*.001;
        int part=age<2.75 ? target : 0;
        double relax=1-Math.exp(-dt*6);
        double fast=1-Math.exp(-dt*17);
        stroke+=((pet ? 1 : 0)-stroke)*relax;
        double beat=part==0 ? 0 : Math.sin(13*age)*Math.exp(-age*3.1);
        double hold=part==0 ? 0 : ramp(age*5)*ramp((2.75-age)*2);
        gazeX+=(clamp((mx-580)/530)-gazeX)*fast;
        gazeY+=(clamp((my-430)/610)-gazeY)*fast;
        turn+=(gazeX*.86+.13*Math.sin(time*.88)-turn)*relax;
        nod+=(gazeY-nod)*relax;
        trail+=(turn-trail)*(1-Math.exp(-dt*3));
        chest=Math.sin(time*1.66)+.15*Math.sin(time*3.32);
        roll=.045*turn+.014*Math.sin(time*1.32)+beat*.068*side+stroke*.052*Math.sin(time*5);
        push=beat*(part==FACE ? 22 : 10)+stroke*9;
        flick=part==EAR ? beat*48 : 0;
        curl=(part==HAIR ? 46*beat*side : 0)+stroke*16*Math.sin(time*4);
        pupilX=3.3*gazeX;
        pupilY=2.1*gazeY;
        long ms=(long)(time*1000);
        if (ms>=nextBlink) {
            blinkStart=ms;
            nextBlink=ms+2600+(ms*73L%2311);
        }
        double b=ms-blinkStart;
        double blink=ramp(b/77)*ramp((208-b)/104);
        double squeeze=(part==GLASSES || part==EAR || part==HEAD) ? ramp(age*12)*ramp((.56-age)*5) : 0;
        openness=1-Math.max(stroke,Math.max(blink,squeeze));
        smile=.32+.65*Math.max(stroke,hold*(part==GLASSES ? -.35 : 1));
        mouth=hold*ramp((1.94-age)*3)*(.5+.5*Math.sin(27*age+.95*Math.sin(12*age)));
        shine=part==PIN ? hold*(.6+.4*Math.sin(age*10)) : 0;
        return part;
    }

    void pose(double u,double v) {
        double dx=u-580;
        double head=ramp((695-v)/230)*ramp((345-Math.abs(dx))/150);
        double body=ramp((1170-v)/550);
        double face=bell(dx/206,(v-416)/219);
        double hair=ramp((Math.abs(dx)-195)/153)*ramp((v-370)/420);
        double tip=hair*ramp((v-700)/590);
        double earL=bell((u-365)/130,(v-145)/140);
        double earR=bell((u-665)/112,(v-90)/131);
        double sway=8*Math.sin(time*.94)+turn*8;
        double wave=14*Math.sin(time*1.91-v*.004+u*.003)+42*(trail-turn);
        x=u+body*sway+head*(turn*19-roll*(v-460))+face*turn*11;
        y=v+body*(-7*chest)+head*(nod*13+roll*dx+push)+face*nod*6;
        x+=hair*wave+tip*(curl+13*Math.sin(time*2.33-v*.005));
        y+=tip*6*Math.sin(time*1.84+u*.007);
        double left=earL*(side<0 ? flick : -flick*.24);
        double right=earR*(side>0 ? flick : -flick*.24);
        x+=left-right+(earL-earR)*5*Math.sin(time*3.3);
        y+=left+right+4*(earL-earR)*Math.sin(time*2.04);
        x+=bell((u-610)/59,(v-729)/82)*(5*Math.sin(time*1.66-.8)+shine*7);
        // Eyelid bands follow the tilt of the original drawing. Anchor the
        // glasses outside each band so they stay rigid during a blink.
        if (v>352 && v<492 && u>440 && u<712) {
            double ex=u<578 ? 510 : 651;
            double ey=u<578 ? 444 : 413;
            double t=(u-ex)/53;
            double dist=v-ey+.22*(u-ex);
            double w=ramp((1.23-Math.abs(t))/.55)*ramp((44-Math.abs(dist))/21);
            // Let the iris travel with the pupil, tapering out before the frames.
            double iris=ramp((36-Math.abs(u-ex))/16)*ramp((22-Math.abs(dist))/13);
            x+=iris*pupilX*.88*openness;
            y+=iris*(pupilY-.19*pupilX)*.55*openness;
            y+=w*(1-openness)*(3-8*t*t-dist)*.94;
        }
    }
}

