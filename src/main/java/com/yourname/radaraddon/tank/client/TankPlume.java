package com.yourname.radaraddon.tank.client;

/** CPU-generated once per atlas. All sprites have transparent gutters, including the jet. */
final class TankPlume {
    static final int FLAME=0, SMOKE=1, JET=2, STREAK=3, SOOT=4, BELL=5, AIR=6, METAL=7;
    static final int SIDE=128, COLS=4, ROWS=2;
    static final double FLASH_TICKS=2.5, JET_TICKS=1.65, SMOKE_TICKS=40;
    static final double PETAL_LENGTH=.22/3, PETAL_WIDTH=.06/3, PETAL_DEPTH=.04/3;
    static final double CORE_OPACITY=.65;
    // Stable per shot. 20 ticks/s gives a minimum angular speed of one turn/s on every axis.
    static double spin(int i) {
        double speed=(2*Math.PI/20)+.2+noise(i)*1.17;
        return noise(i+83)>.5?speed:-speed;
    }
    static final int SPARKS=24;
    private TankPlume() {}

    static double noise(int n) {
        n ^= n >>> 16;
        n *= 0x7feb352d;
        n ^= n >>> 15;
        n *= 0x846ca68b;
        return ((n ^ (n >>> 16)) & 0x7fffffff) / 2147483648.;
    }
    static double clamp(double x) { return Math.min(1,Math.max(0,x)); }
    static double smooth(double f) { f=clamp(f); return f*f*(3-2*f); }
    private static double mix(double x,double y,double t) { return x+(y-x)*t; }
    private static double field(double x,double y) {
        int i=(int)Math.floor(x),j=(int)Math.floor(y);
        double u=smooth(x-i),v=smooth(y-j);
        int k=i*307+j*977;
        return mix(mix(noise(k),noise(k+307),u),mix(noise(k+977),noise(k+1284),u),v);
    }
    static int tint(int a,int b,double f) {
        f=clamp(f);
        return ((int)mix(a>>16,b>>16,f)<<16) | ((int)mix(a>>8&255,b>>8&255,f)<<8) | (int)mix(a&255,b&255,f);
    }
    // Input in [0,1]. Flash uses one bounded source-over layer, never additive discs.
    static int argb(int tile,double u,double v) {
        if(tile==METAL) return 0xffffffff;
        double x=u*2-1,y=v*2-1,r=Math.sqrt(x*x+y*y);
        double edge=smooth((1-Math.max(Math.abs(x),Math.abs(y)))*13);
        if(edge==0) return 0;
        double f=field(5*x+21,5*y+9)*.5+field(11*x+13,11*y+7)*.29
                +field(23*x+4,23*y)*.15+field(47*x,47*y)*.06;
        double a;
        int color=0xffffff;
        if(tile==BELL) {
            // Side elevation: narrow dark throat, swelling rim, rounded forward cap (figure 5).
            double hull=Math.sqrt(Math.max(0,1-(x-.09)*(x-.09)*1.17));
            double height=(.12+.78*hull)*(.64+.36*smooth(u*2.6));
            double depth=Math.abs(y)/height;
            double tongue=field(x*4+19,y*17-4*x)+.3*field(x*14,y*38+6*x)-.65;
            double fringe=depth+(f-.5)*.32+tongue*.095;
            double hot=clamp(.43+.15*x-.27*depth+.8*(f-.5)+.45*tongue
                    +.48*smooth((fringe-.71)*6)+.74*smooth((u-.68)*3.1));
            color=hot<.56?tint(0xfff6c8,0xff7b1c,smooth(hot/.56)):tint(0xff7b1c,0x7a1f0a,smooth((hot-.56)/.44));
            color=tint(0x291c19,color,smooth(u*7+depth*.5));
            a=smooth((1.05-fringe)*4.9)*smooth((1.01-u+(f-.5)*.14)*8.4)*(.97-.14*hot);
        } else if(tile==FLAME || tile==JET) {
            double t=tile==JET ? .74*Math.abs(y)+.51*u : r*1.18;
            t=clamp(t+(f-.5)*(.32+.68*t)+.12*(field(x*15+4,y*19+1)-.5));
            color=t<.48?tint(0xfff6c8,0xff7b1c,smooth(t/.48)):tint(0xff7b1c,0x7a1f0a,smooth((t-.48)/.52));
            a=(1-smooth((t-.51)/.49))*(.98-.16*t);
            if(tile==JET) a*=smooth(5*u)*smooth((1-u)*6)*smooth(4*(1-Math.abs(y)));
        } else if(tile==STREAK || tile==AIR) {
            a=smooth(u*1.25)*smooth((1-u)*12)*Math.pow(1-Math.abs(y),2);
            if(tile==AIR) a*=smooth(f*2-.35);
        } else {
            double t=r+(f-.5)*.46;
            double m=tile==SOOT ? .95 : .42+.58*f;
            int shade=(int)(255*clamp(m));
            color=shade*0x010101;
            a=(1-smooth((t-.17)/.83))*(tile==SOOT ? .98 : .43+.57*field(x*7+3,y*7+7));
        }
        return (int)(255*clamp(a*edge))<<24 | color;
    }

    static double bellCenter(double radius) { return .78*radius; }
    static double bellHalfWidth(double radius,double alignment) {
        // Horizontal support projected onto the bore must never extend behind the muzzle.
        double projection=Math.sqrt(Math.max(0,1-alignment*alignment));
        return Math.min(radius*(.78+.32*alignment*alignment),bellCenter(radius)/Math.max(.001,projection));
    }
    static double glintLength(int caliber) { return caliber==105?2.1:caliber==120?2.45:2.85; }

    static final int DART_STREAKS=46;
    static final double NEEDLE_WIDTH=.048, WAKE_OPACITY=.15, CONTACT_DIAMETER=.82, SCAR_DIAMETER=.25;
    static double contactOpacity(double age) { return 1-smooth(age/1.65); }
    static double streakWidth(int seed) { return .018+.007*noise(seed); }
    static double streakLength(double speed,double width) { return Math.max(11*width,.46*speed); }
    static int streakColor(double phase) {
        return phase<.38?tint(0xffffff,0xffcf45,smooth(phase/.38)):tint(0xffcf45,0xc44a0c,smooth((phase-.38)/.62));
    }
    // Two pointed ends. The hot cross-section sits behind the forward point.
    static double needleProfile(double f) { return f<.36?smooth(f/.36):smooth((1-f)/.64); }

    static double sparkHeight(double t,double vy,double floor) {
        double g=.083, y=vy*t-.5*g*t*t;
        if(y>=floor) return y;
        double speed=Math.sqrt(vy*vy-2*g*floor);
        double after=t-(vy+speed)/g;
        return Math.max(floor,floor+.39*speed*after-.5*g*after*after);
    }
}
