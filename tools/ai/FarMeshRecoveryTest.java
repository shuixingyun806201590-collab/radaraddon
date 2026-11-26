package com.yourname.radaraddon.dhground.client;
public final class FarMeshRecoveryTest {
    private static void check(boolean pass) { if(!pass) throw new AssertionError(); }
    public static void main(String[] args) {
        final long m=1000000L;
        check(DhGroundUploadPacer.recoveryHold(80*m,10*m,0,0)==160*m);
        check(DhGroundUploadPacer.recoveryHold(33*m,12*m,300,1)==60*m);
        check(DhGroundUploadPacer.recoveryHold(32*m,12*m,300,1)==0);
        check(DhGroundUploadPacer.recoveryHold(33*m,30*m,300,1)==0);
        check(DhGroundUploadPacer.recoveryHold(33*m,12*m,240,1)==0);
        check(DhGroundUploadPacer.recoveryHold(33*m,12*m,300,0)==0);
        check(DhGroundUploadPacer.recoveryHold(33*m,0,300,1)==0);
        check(DhGroundUploadPacer.recoveryHold(0,12*m,300,1)==0);
        int lane=0; for(int i=0;i<300;i++) {check(lane==i%3);lane=DhGroundUploadPacer.next(lane);}
        check(DhGroundUploadPacer.budget(2000000L,0)==1000000L);
        check(DhGroundUploadPacer.budget(2000000L,1200000L)==250000L);
        System.out.println("PASS recovery boundaries and fairness");
    }
}
