package com.yourname.radaraddon.dhground.client;

/** Standalone check: compile with DhGroundUploadPacer.java. */
public final class RegressionR3Check {
    public static void main(String[] args) {
        int cases=0;
        for (int last=0; last<=250; last++) for (int median=0; median<=250; median++) {
            boolean limited=DhGroundUploadPacer.limitedDh(last*1_000_000L,median*1_000_000L);
            if(limited != (last>=50 || median>=33)) throw new AssertionError("threshold");
            if(DhGroundUploadPacer.dhInterval(limited)!=(limited?2_000_000_000L:1_000_000_000L)) throw new AssertionError("interval");
            if(DhGroundUploadPacer.dhBudget(limited)!=(limited?40_000_000L:250_000_000L)) throw new AssertionError("budget");
            if(DhGroundUploadPacer.dhColumns(limited)!=(limited?64:1024)) throw new AssertionError("columns");
            cases++;
        }
        System.out.println("RegressionR3Check PASS: "+cases+" frame-time pairs");
    }
}
