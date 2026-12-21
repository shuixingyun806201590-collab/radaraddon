package com.yourname.radaraddon.campaign.soldier;

/** Local render transforms in soldier mesh units. No entities or dropped items are spawned. */
public final class TowPose {
    public static final String[] MESH={"field_tow_mount","field_tow_leg","field_tow_foot","field_tow_tube"};
    private TowPose() {}
    @FunctionalInterface public interface Parts {
        void draw(int id,double x,double y,double z,double yaw,double pitch);
    }
    private static double s(double v,double a,double b){return KitShape.smooth((v-a)/(b-a));}
    private static double peak(double v,double a,double b,double c,double d){return s(v,a,b)-s(v,c,d);}

    public static void pose(KitShape.Joint j,double t,double r) {
        if(t<.999)r=0;
        double spread=peak(t,0,.2,.45,.79),reach=peak(t,.21,.53,.68,.97);
        double left=peak(r,.02,.16,.23,.41),right=peak(r,.53,.69,.8,.96);
        double release=peak(r,.18,.29,.38,.47),take=peak(r,.45,.52,.62,.71);
        j.rotate(0,8+41*t+28*reach+26*left-27*release,-18*t,-52*spread-31*release);
        j.rotate(1,10+26*t+7*left,0,8*t);
        j.rotate(2,7+44*t+31*reach+24*right-26*take,20*t,54*spread+27*take);
        j.rotate(3,13+24*t+9*right,0,-9*t);
        j.rotate(4,-11*s(t,.5,.95)-6*(take+release),5*(right-left),0);
    }

    public static void draw(Parts p,double t,double r) {
        double front=s(t,.18,.58),join=s(t,.48,.83),out=peak(t,0,.19,.46,.8);
        double x=7*(1-join)+15*out,z=16-48*front;
        double deploy=s(t,.5,.88),pitch=32*deploy;
        double h=24+13*(1-s(t,.56,.91))+5*peak(t,.04,.24,.39,.83);
        p.draw(0,x,h,z,0,0);
        for(int k=0;k<3;k++){
            double yaw=120*k,rad=Math.toRadians(yaw);
            double dx=-Math.sin(rad),dz=-Math.cos(rad),length=2.35+25.5*Math.sin(Math.toRadians(pitch));
            p.draw(1,x+dx*2.35,h,z+dz*2.35,yaw,pitch);
            p.draw(2,x+dx*length,Math.max(0,h-25.5*Math.cos(Math.toRadians(pitch))-2.375),z+dz*length,yaw,0);
        }
        double turn=s(t,.45,.82);
        if(t<.999){
            p.draw(3,-x,37+10*peak(t,.05,.33,.65,1),z,0,90*(1-turn));
            return;
        }
        // Lift clear of the cradle, carry outboard and let the old tube fall.
        if(r<=.66){
            double slide=s(r,.11,.35),fall=s(r,.29,.51);
            p.draw(3,-24*slide,37+10*peak(r,.02,.13,.23,.42)-32.2*fall,
                    z+12*slide,24*slide,11*peak(r,.14,.3,.37,.51));
        }
        // Replacement approaches from the opposite side, then seats vertically.
        if(r>=.46){
            double off=1-s(r,.59,.84);
            p.draw(3,23*off,37-12*(1-s(r,.46,.65))+10*peak(r,.52,.68,.81,.96),
                    z+15*off,-25*off,-17*off);
        }
    }
}
