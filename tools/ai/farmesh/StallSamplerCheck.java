package com.yourname.radaraddon.dhground.client;

public final class StallSamplerCheck {
    private static int count;
    private static void check(boolean value) {
        count++;
        if(!value) throw new AssertionError("case "+count);
    }
    private static StackTraceElement frame(String cls,String method) {
        return new StackTraceElement(cls,method,"Test.java",1);
    }
    public static void main(String[] args) {
        long start=10;
        long threshold=DhGroundStallSampler.THRESHOLD;
        long cap=DhGroundStallSampler.MAX_INTERVAL;
        int limit=DhGroundStallSampler.LIMIT;
        check(!DhGroundStallSampler.eligible(0,threshold,0));
        check(!DhGroundStallSampler.eligible(start,start+threshold-1,0));
        check(DhGroundStallSampler.eligible(start,start+threshold,0));
        check(DhGroundStallSampler.eligible(start,start+cap-1,limit-1));
        check(!DhGroundStallSampler.eligible(start,start+cap,0));
        check(!DhGroundStallSampler.eligible(start,start+threshold,limit));
        long now=start+threshold;
        check(DhGroundStallSampler.mayCapture(start,now,0,0,0,0));
        check(!DhGroundStallSampler.mayCapture(start,now,0,DhGroundStallSampler.ATTEMPT_LIMIT,0,0));
        check(!DhGroundStallSampler.mayCapture(start,now,0,0,DhGroundStallSampler.PER_INTERVAL,0));
        check(!DhGroundStallSampler.mayCapture(start,now,0,0,0,now+1));
        check(DhGroundStallSampler.mayCapture(start,now,0,0,0,now));
        check(!DhGroundStallSampler.mayCapture(0,now,0,0,0,0));
        var lock=frame("java.util.concurrent.locks.ReentrantReadWriteLock$ReadLock","lock");
        var grid=frame("com.seibel.distanthorizons.core.util.gridList.MovableGridRingList","forEachPosOrdered");
        var other=frame("example.Grid","scan");
        var write=frame("java.util.concurrent.locks.ReentrantReadWriteLock$WriteLock","lock");
        check(DhGroundStallSampler.isDhReadLock(new StackTraceElement[]{lock,grid}));
        check(!DhGroundStallSampler.isDhReadLock(new StackTraceElement[]{lock,other}));
        check(!DhGroundStallSampler.isDhReadLock(new StackTraceElement[]{write,grid}));
        check(!DhGroundStallSampler.isDhReadLock(new StackTraceElement[]{grid}));
        check(!DhGroundStallSampler.isDhReadLock(new StackTraceElement[0]));
        check(!DhGroundStallSampler.isDhReadLock(new StackTraceElement[]{frame(lock.getClassName(),"tryLock"),grid}));
        var sampler=new DhGroundStallSampler(Thread.currentThread(),System.nanoTime());
        check(sampler.report().contains("one attempt per interval"));
        sampler.start();
        sampler.stop();
        System.out.println(count+" checks PASS");
    }
}
