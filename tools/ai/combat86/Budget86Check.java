package com.yourname.radaraddon.world;

import java.util.concurrent.atomic.AtomicInteger;

public final class Budget86Check {
    static final long M = 1L<<20, H = 500_000_000L;
    static void check(boolean result) {
        if (!result) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        BackgroundBudget b = new BackgroundBudget();
        check(b.admit(Long.MAX_VALUE) && b.charge(100)==0 && b.farJobs(500)==500);
        b.update(H,0,0,200*M,1024*M,100*M);
        b.update(2*H,0,1,200*M,1024*M,400*M);
        check(b.band()==0 && b.rateMiB()==600);
        b.update(3*H,0,1,200*M,1024*M,700*M);
        check(b.band()==1 && b.cacheLimit(64)==48 && b.farJobs(300)==256);
        check(b.admit(79*M) && b.charge(3*M)==2*M && !b.admit(1));
        b.update(4*H,2,1,970*M,1024*M,-1);
        check(b.band()==2 && b.cacheLimit(64)==32 && b.farJobs(300)==96 && b.rateMiB()==-1);
        AtomicInteger admitted=new AtomicInteger();
        Thread[] workers=new Thread[8];
        for (int i=0;i<workers.length;i++) {
            workers[i]=new Thread(()->{
                for(int j=0;j<2000;j++) if(b.admit(32768)) admitted.incrementAndGet();
            });
            workers[i].start();
        }
        for(Thread worker:workers) worker.join();
        check(admitted.get()==768 && b.remainingKiB()==0);
        b.update(20*H,0,0,100*M,1024*M,-1);
        check(b.band()==2 && b.remainingKiB()==24576);
        for(int i=21;i<=32;i++) {
            b.update(i*H,0,0,100*M,1024*M,-1);
            check(b.band()==(i<26?2:i<32?1:0));
        }
        b.update(33*H,1,0,0,0,-1);
        check(b.band()==1);
        // OS reserve must work even with a cold heap, no timing signal and no allocation counter.
        b.update(34*H,3,0,1*M,1024*M,-1);
        check(b.band()==2 && b.remainingKiB()==8192 && b.cacheLimit(64)==16);
        check(b.farJobs(300)==24 && b.farJobs(6)==6 && b.admit(8*M) && !b.admit(1));
        b.update(35*H,3,0,1*M,1024*M,-1);
        check(b.charge(10*M)==2*M);
        b.update(36*H,2,0,1*M,1024*M,-1);
        check(b.remainingKiB()==24576 && b.cacheLimit(64)==32 && b.farJobs(300)==96);
        b.update(37*H,3,0,1*M,1024*M,-1);
        b.reset();
        check(b.cacheLimit(64)==64 && b.farJobs(300)==300);
        check(b.band()==0 && b.admit(Long.MAX_VALUE));
        System.out.println("PASS budget, 8 producers, recovery, counter fallback and restart");
    }
}
