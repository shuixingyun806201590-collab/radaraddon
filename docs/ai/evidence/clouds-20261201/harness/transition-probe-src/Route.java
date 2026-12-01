package hsebench;

/** Distances from the same seed's spawn. Same boundaries for a fast or slow integrated server. */
final class Route {
    static final int START=3072, DOWN=440, LOW=320, UP=440, HIGH=1400;
    static final int LENGTH=DOWN+LOW+UP+HIGH;
    static final double SLOW=20, FAST=210;
    static final String[] NAMES={"approach","down1","low1","up1","high1","down2","low2","up2","high2","ended"};
    static int phase(double north) {
        if(north<START)return 0;
        if(north>=START+2*LENGTH)return 9;
        double d=north-START;
        int offset=d>=LENGTH ? 4 : 0;
        double part=d%LENGTH;
        return offset+(part<DOWN?1:part<DOWN+LOW?2:part<DOWN+LOW+UP?3:4);
    }
    static double target(double north) {
        int p=phase(north);
        if(p==0||p==4||p==8||p==9)return FAST;
        if(p==2||p==6)return SLOW;
        double local=(north-START)%LENGTH;
        double f=(p==1||p==5)?1-local/DOWN:(local-DOWN-LOW)/UP;
        return Math.sqrt(SLOW*SLOW+f*(FAST*FAST-SLOW*SLOW));
    }
}

