package com.yourname.radaraddon.testflight.craft;

/** Game animation time in ticks. All transforms pivot about the seat cushion. */
public final class EscapeMotion {
    public static final int BURN=11, RELEASE=32;
    private EscapeMotion(){}
    // Absolute displacements keep the same curve after a dropped frame or a burst of network updates.
    private static final double[] RISE=new double[RELEASE+1],DRIFT=new double[RELEASE+1];
    static {
        double dy=0,dx=1;
        for(int i=1;i<=RELEASE;i++){
            dy=vertical(i,dy);
            dx*=drag(i);
            RISE[i]=RISE[i-1]+dy;
            DRIFT[i]=DRIFT[i-1]+dx;
        }
    }
    public static double drift(int age){return DRIFT[Math.max(0,Math.min(age,RELEASE))];}
    public static double rise(int age){return RISE[Math.max(0,Math.min(age,RELEASE))];}
    private static double ease(double t){
        t=Math.max(0,Math.min(1,t));
        return t*t*(3-2*t);
    }
    public static double cameraClipWeight(double age){return ease((age-4)/4);}
    public static double vertical(int tick,double last){
        if(tick<=5)return .28+1.84*ease(tick/5d);
        if(tick<=BURN)return last*.982;
        return Math.max(-2.8,last*.973-.084);
    }
    public static double drag(int tick){return tick<6?.976:tick<18?.917:.885;}
    public static float pitch(double age,float initial){
        return (float)(initial*(1-ease(age/12))-13*ease(age/7)*(1-ease((age-10)/14))
            +4*ease((age-21)/10));
    }
    public static float bank(double age,float initial){
        return (float)(initial*(1-ease(age/13))+4*Math.sin(age*.31)*ease(age/6)*(1-ease((age-13)/16)));
    }
    public static double impulse(double age){
        return ease(age/3)*(1-ease((age-6)/10));
    }
}
