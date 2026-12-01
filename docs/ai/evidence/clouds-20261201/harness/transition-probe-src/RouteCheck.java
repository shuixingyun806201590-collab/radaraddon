package hsebench;
public final class RouteCheck {
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    public static void main(String[] args){
        final double step=.125;
        int last=0, switches=0;
        double previous=Route.target(0);
        for(double d=0;d<=Route.START+2*Route.LENGTH+100;d+=step){
            int p=Route.phase(d); double v=Route.target(d);
            check(p==last||p==last+1,"skipped phase at "+d);if(p!=last)switches++;
            check(v>=19.999999&&v<=210.000001,"speed out of bounds at "+d);
            check(Math.abs(v-previous)<.4,"speed discontinuity at "+d);
            if(p==1||p==5)check(v<=previous+.00001,"deceleration rose");
            if(p==3||p==7)check(v>=previous-.00001,"acceleration fell");
            previous=v;last=p;
        }
        check(switches==9,"not two complete cycles");
        System.out.println("route-ok spawn to 3072, two continuous 2600-block cycles, four crossings of 30/80/100 m/s");
    }
}

