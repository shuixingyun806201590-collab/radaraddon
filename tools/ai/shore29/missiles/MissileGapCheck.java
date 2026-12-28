package com.yourname.radaraddon.client;

import com.yourname.radaraddon.weaponecho.WeaponEchoRow;
import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import java.util.List;
import java.util.UUID;

public final class MissileGapCheck {
    private static void require(boolean ok){if(!ok)throw new AssertionError();}
    private static void close(double x,double y){if(Math.abs(x-y)>1e-6)throw new AssertionError(x+" vs "+y);}
    public static void main(String[] args) {
        for (int i=0;i<=500;i++) {
            double t=i/20d, lead=FlightPlayout.missileLead(t);
            if(t<=5)close(t,lead);
            if(t>=8)close(6.5,lead);
            else require(FlightPlayout.missileLead(t+.01)>lead);
        }
        var track=new MunitionTrack();
        track.missile=true;
        long t=1_000_000_000L;
        double[] pos=new double[3];
        track.seed(0,0,0,11,0,0,0,0,0,t);
        for(int i=1;i<=64;i++) {
            track.display(t+i*6_250_000L,pos);
            close(pos[0],11*FlightPlayout.missileLead(i/8d));
        }
        track.server(88,0,0,t+400_000_000L);
        track.display(t+400_000_000L,pos);
        close(pos[0],71.5);
        var stamped=new NativeFlightSamples();
        stamped.missile=true;
        stamped.add(0,t,1,0,0,0,11,0,0);
        stamped.add(2,t+100_000_000L,1,22,0,0,11,0,0);
        require(stamped.sample(2,pos,false));
        require(stamped.sample(14,pos,false));
        close(pos[0],93.5);
        var turn=new NativeFlightSamples();
        turn.missile=true;
        turn.add(0,t,1,0,0,0,11,0,0);
        turn.add(2,t+100_000_000L,1,22,0,0,11,2,0);
        require(turn.sample(4,pos,false));
        close(pos[1],0);
        require(turn.sample(5,pos,false));
        require(pos[1] > 1.95);
        var id=new UUID(0,4);
        var echo=new WeaponEchoTrack();
        echo.missile=true;
        echo.update(new WeaponEchoRow(id,1,0,0,0,11,0,0,0,0,(byte)0),0,0,0,t,1);
        echo.sample(14);
        double x=echo.x;
        echo.sample(20);
        close(echo.x,x);
        echo.update(new WeaponEchoRow(id,1,220,0,0,11,0,0,0,0,(byte)0),20,20,20,t+1_000_000_000L,1);
        echo.sample(20);
        close(echo.x,x);
        var delayed=new WeaponEchoTrack();
        delayed.missile=true;
        delayed.update(new WeaponEchoRow(id,1,0,0,0,11,0,0,0,0,(byte)0),0,0,18,t,1);
        delayed.sample(18);close(delayed.x,0);
        delayed.sample(21);close(delayed.x,33);
        for(int kind:new int[]{3,5}) {
            var managed=new MunitionDisplayTrack();
            managed.update(new MunitionSnapshot(id,1,kind,-1,true,0,0,0,220,0,0,0,0,0,1,List.of()),0,0,0,t,1);
            managed.sample(5);close(managed.x,55);
            managed.sample(8);close(managed.x,71.5);
            managed.sample(25);close(managed.x,71.5);
        }
        System.out.println("PASS 501 lead samples, 64 frames, 400 ms recovery, stamped, echo, managed 3 and 5");
    }
}
