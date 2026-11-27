package com.yourname.radaraddon.dhground.client;

public final class UploadRecoveryCheck {
    private static int count;
    private static void check(boolean ok) {
        count++;
        if (!ok) throw new AssertionError("case "+count);
    }
    public static void main(String[] args) {
        check(DhGroundUploadRecovery.cpu(false,false)==DhGroundUploadRecovery.Cpu.RELEASE_AND_RECYCLE);
        check(DhGroundUploadRecovery.cpu(true,false)==DhGroundUploadRecovery.Cpu.QUARANTINE);
        check(DhGroundUploadRecovery.cpu(true,true)==DhGroundUploadRecovery.Cpu.RECYCLE);
        check(DhGroundUploadRecovery.drain(false));
        check(!DhGroundUploadRecovery.drain(true));
        check(DhGroundUploadRecovery.retryReady(0,1));
        long[] starts={1,100,-100,Long.MAX_VALUE-500,Long.MIN_VALUE+500};
        for(long start:starts) {
            long deadline=start+DhGroundUploadRecovery.RETRY_NS;
            check(!DhGroundUploadRecovery.retryReady(deadline,start));
            check(!DhGroundUploadRecovery.retryReady(deadline,deadline-1));
            check(DhGroundUploadRecovery.retryReady(deadline,deadline));
            check(DhGroundUploadRecovery.retryReady(deadline,deadline+1));
        }
        System.out.println(count+" checks PASS");
    }
}
