package com.yourname.radaraddon.campaign.soldier;

/** Independent reference uses a geometric-series closed form, not the production integration loop. */
public final class GrenadeBallisticsChecks {
    private static int checks, solutions, rejected;
    private static final double D=(double)0.99F, G=(double)0.05F;
    private static void require(boolean ok,String why) { checks++; if(!ok)throw new AssertionError(why); }
    private static void near(double a,double b,double error,String why) { require(Math.abs(a-b)<=error,why+": "+a+" vs "+b); }
    private static double sum(int n) { return (1-Math.pow(D,n))/(1-D); }
    private static double x(double vx,int n) { return vx*sum(n); }
    private static double y(double vy,int n) { return (vy+G/(1-D))*sum(n)-G*n/(1-D); }
    private static double between(double a,double b,double fraction) { return a+(b-a)*fraction; }
    private static double[] reference(double vx,double vy,double height) {
        for(int n=0;n<50;n++) {
            double top=y(vy,n),bottom=y(vy,n+1);
            if(top>height && bottom<=height) {
                double fraction=(top-height)/(top-bottom);
                return new double[]{between(x(vx,n),x(vx,n+1),fraction),n+fraction};
            }
        }
        return null;
    }
    public static void main(String[] args) {
        near(SoldierGrenadeBallistics.DRAG,D,0,"native drag float promotion");
        near(SoldierGrenadeBallistics.GRAVITY,G,0,"native gravity float promotion");
        require(SoldierGrenadeBallistics.MAX_FLIGHT<SoldierGrenadeBallistics.FUSE,"arrival before fuse");
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,0,-1,65}) {
            require(SoldierGrenadeBallistics.lob(bad,0,false)==null,"invalid horizontal "+bad);
            require(SoldierGrenadeBallistics.lob(bad,0,true)==null,"invalid horizontal high "+bad);
        }
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,-65,65})
            require(SoldierGrenadeBallistics.lob(12,bad,false)==null,"invalid height "+bad);
        for(int si=1;si<=29;si++) for(int angle=5;angle<=80;angle+=5) for(int height=-8;height<=12;height+=2) {
            double speed=si*0.05, pitch=Math.toRadians(angle),vx=speed*Math.cos(pitch),vy=speed*Math.sin(pitch);
            double[] got=SoldierGrenadeBallistics.land(vx,vy,height), want=reference(vx,vy,height);
            require((got==null)==(want==null),"crossing existence speed="+speed+" pitch="+angle+" dy="+height);
            if(got!=null) {
                near(got[0],want[0],1e-8,"analytic range");
                near(got[1],want[1],1e-8,"analytic time");
            }
        }
        for(int h=2;h<=40;h++) for(int dy=-12;dy<=12;dy++) for(boolean high:new boolean[]{false,true}) {
            double[] shot=SoldierGrenadeBallistics.lob(h,dy,high);
            if(shot==null) { rejected++;continue; }
            solutions++;
            require(shot.length==3,"solver result shape");
            require(Math.hypot(shot[0],shot[1])<=1.45+1e-10,"throw speed limit");
            require(shot[2]>0&&shot[2]<=50,"bounded arrival");
            int n=(int)Math.floor(shot[2]);double fraction=shot[2]-n;
            near(between(x(shot[0],n),x(shot[0],n+1),fraction),h,0.0200001,"target range");
            near(between(y(shot[1],n),y(shot[1],n+1),fraction),dy,1e-8,"target height");
            require(y(shot[1],n+1)<y(shot[1],n),"descending arrival");
            near(Math.toDegrees(Math.atan2(shot[1],shot[0])),high?55:35,1e-10,"requested arc");
        }
        for(boolean high:new boolean[]{false,true}) {
            require(SoldierGrenadeBallistics.lob(12,-1,high)!=null,"practical throw");
            require(SoldierGrenadeBallistics.lob(64,0,high)==null,"unreachable flat target");
            require(SoldierGrenadeBallistics.lob(2,20,high)==null,"unreachable high target");
        }
        require(SoldierGrenadeBallistics.land(-1,1,0)==null,"backward horizontal rejected");
        require(SoldierGrenadeBallistics.land(2,0,0)==null,"overspeed rejected");
        require(SoldierGrenadeBallistics.land(1,Double.NaN,0)==null,"nan rejected");
        System.out.println("GrenadeBallisticsChecks PASS assertions="+checks+" solved="+solutions+" unreachable="+rejected);
    }
}
