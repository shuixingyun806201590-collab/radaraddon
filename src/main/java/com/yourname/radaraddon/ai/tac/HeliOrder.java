package com.yourname.radaraddon.ai.tac;

/** Short-lived lease. A task owns the slot, never the VS body. */
public record HeliOrder(long id, TacV point, String action, int slot, int count, double bearing,
                        double landingY, double pace, long until) {
    public boolean landing(){return Double.isFinite(landingY);}
    public TacV destination(boolean tight) {
        if(count<2 || landing())return point;
        double x=0,z=0;
        if(tight)z=-slot*62;
        else if(count==2)x=slot==0?-32:32;
        else if(count==3){x=slot==0?0:slot==1?-36:36;z=slot==0?38:-22;}
        else {
            double a=slot*2*Math.PI/count,r=Math.max(48,32/Math.sin(Math.PI/count));
            x=r*Math.sin(a);z=r*Math.cos(a);
        }
        double c=Math.cos(bearing),s=Math.sin(bearing);
        return point.add(new TacV(x*c+z*s,0,z*c-x*s));
    }
    public String formation(boolean tight){
        return count<2?"":(tight?"纵队":count==2?"并列":count==3?"三角":count==4?"菱形":"环形")+(slot+1);
    }
}
