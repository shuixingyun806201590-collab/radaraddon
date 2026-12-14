package com.yourname.radaraddon.client.screen;

/** Rest-space iris contours under the two lashes of broker_idle, in art pixels.
 * Each column follows its own upper and lower border through the blink. */
final class MiluIris {
    private static final int[][] TOP={
        {-10,-10,-10,-11,-11,-11,-12,-12,-12,-12,-12,-13,-13,-13,-13,-13,-13,-14,-14,-14,-14,-14,-14,-14,-14,-14,-14,-14,-14,-14,-14,-13,-13,-13,-13,-13,-13,-12,-12,-9},
        {1,-5,-6,-7,-7,-8,-8,-9,-9,-10,-10,-11,-11,-12,-12,-12,-12,-13,-13,-13,-14,-14,-14,-14,-15,-15,-15,-15,-16,-16,-16,-16,-16,-16,-16,-16,-16,-16,-16,-16,-16,-13}
    };
    private static final int[][] BOTTOM={
        {-1,2,5,7,9,11,12,13,14,14,15,16,17,17,16,16,16,15,15,15,14,14,14,13,13,13,12,12,12,12,11,11,11,10,10,10,9,9,6,2},
        {7,12,13,15,16,17,17,17,17,16,16,16,16,16,15,15,15,15,14,14,14,14,14,14,13,13,13,13,13,13,12,12,12,12,12,12,12,11,8,6,3,-1}
    };
    static final int ROWS=26;
    final int columns;
    final double[] u,v;
    final int[] rgb;
    final int ex,ey;
    private final double[] base;

    MiluIris(int side) {
        ex=side==0 ? 510 : 651;
        ey=side==0 ? 444 : 413;
        columns=TOP[side].length;
        int size=columns*ROWS;
        u=new double[size];
        v=new double[size];
        rgb=new int[size];
        base=new double[size];
        for(int i=0;i<columns;i++) {
            double top=TOP[side][i]-.25, bottom=BOTTOM[side][i]+1.25;
            for(int j=0;j<ROWS;j++) {
                int k=i*ROWS+j;
                u[k]=i-columns/2.0+i/(columns-1.);
                base[k]=j/(ROWS-1.);
                v[k]=top+(bottom-top)*base[k];
            }
        }
    }

    private static double fade(double f) {
        f=Math.max(0,Math.min(1,f));
        return f*f*(3-2*f);
    }

    private static int blend(int a,int b,double f) {
        int r=(int)((a>>16)*(1-f)+(b>>16)*f);
        int g=(int)(((a>>8)&255)*(1-f)+((b>>8)&255)*f);
        int blue=(int)((a&255)*(1-f)+(b&255)*f);
        return (r<<16)|(g<<8)|blue;
    }

    private static double sq(double v) { return v*v; }

    void shade(double gazeX,double gazeY,double open) {
        for(int k=0;k<u.length;k++) {
            double x=u[k]-gazeX, y=v[k]+.19*u[k]-gazeY;
            double depth=base[k];
            double radius=sq(x/20)+sq(y/21);
            double light=fade((depth-.08)/.80)*(1-.64*fade(radius));
            int c=blend(0x032517,0x24e86a,light);
            c=blend(c,0xa0ff9c,fade(1-sq(x/14)-sq((y-11)/8))*.93);
            c=blend(c,0x063d27,.68*fade((radius-.70)*2.8));
            // Small upright pupil and a shared upper-right light source.
            c=blend(c,0x011e13,fade((1.32-sq(x/3.6)-sq(y/5.6))*1.55));
            c=blend(c,0x2e9251,fade(1-sq(x/2.5)-sq((y-2)/3))*.60);
            double glint=fade((1.45-sq((x-9)/3.65)-sq((y+6)/3.35))*1.15);
            double bounce=fade(1.45-sq((x+10)/2.2)-sq((y-6)/1.8));
            rgb[k]=blend(c,0xecfff3,Math.max(glint,.83*bounce)*fade(open*2));
        }
    }
}

