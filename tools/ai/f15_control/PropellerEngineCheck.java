package com.yourname.radaraddon.testflight.craft;

public final class PropellerEngineCheck {
    private static int checks;
    private static void check(boolean ok){
        if(!ok)throw new AssertionError("engine check "+checks);
        checks++;
    }
    public static void main(String[] args){
        var engine=new PropellerEngine();
        check(!PropellerEngine.resumeFlight(0,0));
        check(!PropellerEngine.resumeFlight(.2,.15));
        check(PropellerEngine.resumeFlight(0,12));
        check(PropellerEngine.resumeFlight(50,.5));
        check(PropellerEngine.resumeFlight(50,Double.NaN));
        engine.start(PropellerEngine.resumeFlight(0,80));
        check(engine.on() && engine.phase()==PropellerEngine.DURATION);
        check(!engine.toggle(0,80));
        check(!engine.toggle(12,.1));
        check(!engine.toggle(0,Double.NaN));
        check(engine.on() && engine.demand(1)==1);
        check(engine.toggle(.75,.4));
        check(!engine.on() && engine.demand(1)==0 && engine.speed()==1);
        engine.start(false);
        check(engine.stopped() && engine.speed()==0);
        check(engine.demand(1)==0);
        check(engine.toggle(0,Double.NaN));
        for(int i=1;i<=200;i++){
            double old=engine.speed();
            engine.tick();
            check(engine.speed()>old && engine.speed()<=1);
            check(engine.demand(.4)==.4*engine.speed());
            check(engine.phase()==i);
            if(i==100)check(engine.speed()==.5);
        }
        check(engine.speed()==1 && engine.on());
        check(engine.toggle(0,0));
        for(int i=1;i<=200;i++){
            double old=engine.speed();
            engine.tick();
            check(engine.speed()<old && engine.speed()>=0);
            check(engine.demand(1)==0);
            check(engine.stopped()==(i==200));
            if(i==100)check(engine.speed()==.5);
        }
        for(int i=0;i<400;i++)engine.tick();
        check(engine.stopped() && engine.speed()==0);
        for(int n=1;n<200;n++){
            engine.start(true);
            check(engine.speed()==1);
            check(engine.toggle(0,0));
            for(int i=0;i<n;i++)engine.tick();
            double rpm=engine.speed();
            check(engine.toggle(0,0));
            check(engine.speed()==rpm);
            for(int i=0;i<n;i++)engine.tick();
            check(engine.speed()==1);
        }
        check((PropellerEngine.TOGGLE & 2047)==0 && (PropellerEngine.TOGGLE & 4095)!=0);
        System.out.println("engine checks "+checks+" PASS");
    }
}
