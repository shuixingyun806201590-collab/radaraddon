package com.yourname.radaraddon.testflight.craft;

public final class EventFlightCheck {
    public static void main(String[] args) {
        var hp = AirframeHealth.board(123,1000);
        hp.damage(40,false,16);
        if(!hp.heavy() || hp.thrustScale()>=1) throw new AssertionError();
        hp.restore(990);
        if(hp.hp()!=1 || hp.heavy() || hp.recent(41) || hp.thrustScale()!=1) throw new AssertionError();
        var d=new DistressWindow();
        d.damage(40,.6);
        d.clear();
        if(d.recent(41) || d.sample(41,1000)) throw new AssertionError();
        for(int cap=120;cap<=400;cap++) if(FlightLaw.adjust(1000,1,5,cap)!=cap)throw new AssertionError();
        System.out.println("PASS repair, smoke, thrust, distress reset, 281 speed caps");
    }
}
