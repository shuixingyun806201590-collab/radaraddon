package com.yourname.radaraddon.client;

import java.util.Arrays;
import java.util.Locale;

/** Identical constant-speed game flight under controlled delay, bursts, loss and lower server TPS. */
public final class FlightPlayoutChecks {
    private static volatile double checksum;
    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static double percentile(double[] samples, int n, double fraction) {
        double[] copy = Arrays.copyOf(samples, n);
        Arrays.sort(copy);
        return copy[(int)((n-1)*fraction)];
    }

    private static double run(int rttMs, int tps, boolean disturbed) {
        return run(rttMs,tps,disturbed,10);
    }

    private static double run(int rttMs, int tps, boolean disturbed, double speed) {
        double msPerTick = 1000.0 / tps;
        int count = 120;
        long[] arrival = new long[count];
        int[] stamps = new int[count];
        int sent = 0;
        int[] jitter = {0, 0, 95, 0, 40, 0, 140, 5};
        for (int i=0; i<count; i++) {
            if (disturbed && i>=30 && i<70 && i%11==0) continue;
            double extra = disturbed && i>=30 && i<70 ? jitter[i%jitter.length] : 0;
            long t = Math.round((i*2*msPerTick + rttMs*.5 + extra)*1e6);
            arrival[sent] = sent==0 ? t : Math.max(t,arrival[sent-1]);
            stamps[sent++] = i*2;
        }
        var flight = new NativeFlightSamples();
        var buffer = new FlightPlayout(2,6);
        double[] out = new double[3], age = new double[5000], error = new double[5000];
        int next = 0, measured = 0;
        long frame = 8_333_333, previousNanos = -1;
        double lastX = 0, previousCursor = Double.NaN, maxReserve = 0, maxLead = 0;
        for (long wall=0; wall<arrival[sent-1]; wall+=frame) {
            while (next<sent && arrival[next]<=wall) {
                int tick=stamps[next];
                flight.add(tick,arrival[next],tps/20.0,tick*speed,0,0,speed,0,0);
                buffer.observe(tick,arrival[next],tps/20.0);
                next++;
            }
            if (next==0) continue;
            // Isolate the per-track policy: the shared clock is already anchored to the first remote receipt.
            // The RTT supplied to this harness is never fed to FlightPlayout or NativeFlightSamples.
            double serverNow = wall*1e-6/msPerTick, clock = (wall-arrival[0])*1e-6/msPerTick;
            double cursor = buffer.sample(clock);
            if (Double.isFinite(previousCursor)) {
                double ratio=(cursor-previousCursor)/(frame*1e-6/msPerTick);
                check(ratio>.799 && ratio<1.081,"playback clock speed "+ratio);
            }
            previousCursor=cursor;
            if (!flight.sample(clock,out,false)) continue;
            if (previousNanos>=0) {
                check(out[0]>=lastX-1e-5,"constant-speed trajectory reversed");
                double velocityRatio=(out[0]-lastX)/((wall-previousNanos)*1e-6/msPerTick*speed);
                if (serverNow>=25) {
                    age[measured]=(serverNow-out[0]/speed)*msPerTick;
                    error[measured++]=Math.abs(velocityRatio-1);
                    maxReserve=Math.max(maxReserve,buffer.delay());
                    maxLead=Math.max(maxLead,out[0]/speed-stamps[next-1]);
                }
            }
            previousNanos=wall; lastX=out[0];
        }
        double median=percentile(age,measured,.5), e95=percentile(error,measured,.95);
        System.out.printf(Locale.ROOT,"RTT=%d ms TPS=%d speed=%.0f burst_loss=%b pairs=%d age_p50=%.2f ms speed_error_p95=%.2f%% max_reserve=%.2f ticks max_lead=%.2f ticks%n",
                rttMs,tps,speed,disturbed,measured,median,100*e95,maxReserve,maxLead);
        check(maxLead<=1.001,"extrapolation horizon");
        check(Math.abs(buffer.delay()-1.25)<.025,"steady delivery did not recover its short reserve");
        if (disturbed) check(maxReserve>2.25 && e95<.25,"burst reserve/trajectory");
        else check(e95<.001 && Math.abs(median-(rttMs*.5+1.25*msPerTick))<.15,"stable flight latency");
        return median;
    }

    private static void renderLoop(NativeFlightSamples flight, double[] out, int begin, int end) {
        double sum=0;
        for (int frame=begin;frame<end;frame++) {
            double time=frame/6.0;
            if (frame%12==0) flight.add(frame/6,(long)(frame*1e9/120),1,time*10,100,0,10,0,0);
            if (flight.sample(time,out,false)) sum+=out[0];
        }
        checksum=sum;
    }

    private static void measureCost() {
        var flight=new NativeFlightSamples();
        double[] out=new double[3];
        renderLoop(flight,out,0,240_000);
        if (!(java.lang.management.ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean meter)
                || !meter.isThreadAllocatedMemorySupported()) return;
        meter.setThreadAllocatedMemoryEnabled(true);
        long id=Thread.currentThread().getId();
        long rawBytes=meter.getThreadAllocatedBytes(id),start=System.nanoTime();
        renderLoop(flight,out,240_000,840_000);
        long elapsed=System.nanoTime()-start,bytes=meter.getThreadAllocatedBytes(id)-rawBytes;
        System.out.printf(Locale.ROOT,"native flight CPU smoke test: 600000 frames, 50000 packets, %.1f ns/frame,"
                +" %d thread-allocated bytes in measured loop%n",elapsed/600_000.0,bytes);
        check(bytes<1024,"per-frame allocation in warmed track");
    }

    private static void localRelease(int rtt, double rate, double expectedLead) {
        var release=new ReleaseAnimationTime(1_000_000,rtt,rate);
        long start=2_000_000;
        check(release.sample(start,rate,1,30)==0,"first frame must coincide with pylon");
        double prior=0, age=0;
        for(int i=1;i<=120;i++){
            long frame=start+Math.round(i*1e9/120);
            age=release.sample(frame,rate,1,30);
            check(release.sample(frame,rate,99,30)==age,"multiple draw passes / pause changed launch age");
            check(age>prior && age-prior<=1.201*20*rate/120,"launch time jumped between frames");
            prior=age;
        }
        double offset=age-20*rate;
        check(Math.abs(offset-expectedLead)<.00001,"unexpected latency allowance");
        System.out.printf(Locale.ROOT,"fresh launch: RTT=%d ms TPS=%.0f first_frame=0 extra_age_after_1s=%.2f ticks%n",
                rtt,20*rate,offset);
    }

    private static void variableTps() {
        var flight = new NativeFlightSamples();
        double[] out = new double[3], speeds = new double[2400];
        long start = 0;
        int n = 0;
        double previous = 0, maxLead = 0;
        int[] rates = {20,19,18,17,16,17,18,19};
        for (int tick=0;tick<400;tick++) {
            int tps = rates[(tick/10)%rates.length];
            long period = Math.round(1e9/tps);
            if ((tick & 1)==0) flight.add(tick,start,tps/20.0,tick*18,0,0,18,0,0);
            for (int f=0;f<6;f++) {
                if (!flight.sample(tick + f/6.0,out,false)) continue;
                if (tick>=30) {
                    double step = out[0] - previous;
                    check(step>0 && step<=3.61,"variable TPS stalled or surged: "+step);
                    speeds[n++]=Math.abs(step/3-1);
                    maxLead=Math.max(maxLead,out[0]/18-(tick&~1));
                }
                previous=out[0];
            }
            start+=period;
        }
        check(maxLead<=1.0001 && percentile(speeds,n,.95)<.10,"16-20 TPS trajectory");
        System.out.printf(Locale.ROOT,"18 blocks/tick variable TPS 16..20 steps=%d speed_error_p95=%.3f%% max_lead=%.2f ticks%n",
                n,percentile(speeds,n,.95)*100,maxLead);
    }

    public static void main(String[] args) {
        variableTps();
        double local=run(0,20,false), moderate=run(80,20,false), remote=run(180,20,false);
        check(Math.abs(moderate-local-40)<.2 && Math.abs(remote-local-90)<.2,"constant latency counted twice");
        run(180,20,true);
        run(80,8,false);
        run(180,8,true);
        for (int tps=16; tps<=20; tps++) {
            run(80,tps,false,18);
            run(180,tps,true,18);
        }
        var track=new FlightPlayout(2,6);
        track.observe(10,0,1);track.sample(10);
        double cursor=track.sample(12);
        track.observe(8,200_000_000L,1);
        check(track.sample(12)==cursor && track.sample(11)==cursor,"paused/reordered cursor moved");
        localRelease(0,1,0);localRelease(80,1,.8);localRelease(180,1,1.5);
        localRelease(2000,1,1.5);localRelease(180,.4,.72);
        check(!Double.isFinite(new ReleaseAnimationTime(0,80,1).sample(105_000_000,1,0,10)) &&
                !Double.isFinite(new ReleaseAnimationTime(0,80,1).sample(1,1,10,10)),
                "late release replayed a stale rail pose");
        measureCost();
    }
}
