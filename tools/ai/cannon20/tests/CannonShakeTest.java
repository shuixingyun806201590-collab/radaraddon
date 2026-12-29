package com.yourname.radaraddon.cannon;

import static com.yourname.radaraddon.cannon.CannonShake.*;

public final class CannonShakeTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void equal(double actual, double expected) {
        if (!(Math.abs(actual-expected) < 1e-8))
            throw new AssertionError(actual+" != "+expected);
    }

    public static void main(String[] args) {
        int[] mm = {12, 20, 20, 30, 30, 30, 40, 57, 75};
        int[] shots = {1, 1, 2, 1, 2, 3, 1, 1, 1};
        int[] close = {4,6,6,8,8,8,12,16,20}, cutoff = {16,24,24,36,36,36,52,68,88};
        int[] ticks = {1,2,2,3,3,3,5,7,10};
        double[] frontal = {.22,.45,.65,.9,1.15,1.4,2,3,4.2};
        double[] side = {.30,.45,.65,.9,1.15,1.4,2.4,3.5,5};
        for (int i=0; i<mm.length; i++) {
            int c = mm[i], n = shots[i];
            if (i>0) check(strength(c,n,false,0,0) > strength(mm[i-1],shots[i-1],false,0,0));
            System.out.printf(java.util.Locale.ROOT,
                    "%dmm volley=%d [%d..%d] near=%.3f halfway=%.3f outside=%.3f cabin=%.3f sight=%.3f%n",
                    c,n,close[i],cutoff[i],side[i],strength(c,n,false,(close[i]+cutoff[i])/2.0,1),
                    strength(c,n,false,cutoff[i]+1,1),side[i]*cabinGain(true,true,false),side[i]*cabinGain(true,true,true));
            equal(near(c),close[i]);
            equal(far(c),cutoff[i]);
            equal(duration(c,false),ticks[i]);
            equal(strength(c,n,false,0,0),frontal[i]);
            equal(strength(c,n,false,close[i],1),side[i]);
            equal(strength(c,n,false,(close[i]+cutoff[i])/2.0,1),side[i]*.5);
            equal(strength(c,n,false,cutoff[i],1),0);
            equal(strength(c,n,false,cutoff[i]+1,1),0);
            double previous = side[i];
            for (double d=0; d<=cutoff[i]; d+=.125) {
                double a = strength(c,n,false,d,1);
                check(a >= 0 && a <= previous);
                previous=a;
                if (d<=close[i]) equal(a,side[i]);
                if (c>=40) equal(strength(c,n,true,d,1),.7*a);
                check(d<=20 ? delay(d)==0 : delay(d)>=1 && delay(d)<=3);
            }
            if (c>=40) check(duration(c,true) > 0 && duration(c,true) < ticks[i]);
            CannonShake pulse = new CannonShake();
            pulse.push(42,ticks[i],side[i]);
            equal(pulse.sample(41.9),0);
            equal(pulse.sample(42),0);
            double top = Math.min(.85, ticks[i]*.3);
            equal(pulse.sample(42+top),side[i]);
            previous=side[i];
            for (double a=top; a<=ticks[i]; a+=.025) {
                double now = pulse.sample(42+a);
                check(now>=0 && now<=previous+1e-10);
                previous=now;
            }
            check(!pulse.expired(42) && pulse.expired(42+ticks[i]));
            equal(pulse.sample(42+ticks[i]),0);
        }
        equal(delay(20),0); equal(delay(20.01),1); equal(delay(45),2); equal(delay(70),3);
        equal(strength(75,1,false,Double.NaN,1),0);
        equal(strength(75,1,false,-1,1),0);
        equal(cabinGain(false,false,false),1);
        equal(cabinGain(true,false,false),1); // orbit camera on the firing aircraft
        equal(cabinGain(true,true,false),.22);
        equal(cabinGain(true,true,true),.065);
        CannonShake wave = new CannonShake();
        wave.push(100+delay(70),10,5);
        equal(wave.sample(102.95),0);
        equal(wave.sample(103.85),5);
        wave.clear();
        equal(wave.sample(103.85),0);
        wave.push(2,10,.15);
        wave.push(2,2,.65);
        equal(wave.sample(2.6),.65);
        check(wave.sample(4.1)>0 && wave.sample(4.1)<.15);
        wave.clear();
        for (int t=0; t<320; t++) {
            for (int salvo=0; salvo<48; salvo++) wave.push(t,3,salvo%2==0?1.4:.45);
            equal(wave.sample(t+.85),1.4);
            check(wave.sample(t+.35)<=1.4);
        }
        wave.push(320,3,500);
        equal(wave.sample(320.85),6);
        check(roll(1,1)>0 && roll(2,1)<0);
        for (int k=0; k<512; k++) check(Math.abs(roll(k*.125,6))<=.96);
        equal(wave.sample(323),0);
        System.out.println("CannonShakeTest PASS 9 profiles, VT, range, delay, cabin, roll and 15360 rapid pulses.");
    }
}
