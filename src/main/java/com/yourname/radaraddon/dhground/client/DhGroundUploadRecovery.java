package com.yourname.radaraddon.dhground.client;

/** Pure ownership and retry policy; no OpenGL or game dependencies. */
final class DhGroundUploadRecovery {
    static final long RETRY_NS=1_000_000_000L;
    enum Cpu { RELEASE_AND_RECYCLE, RECYCLE, QUARANTINE }
    private DhGroundUploadRecovery() {}
    static Cpu cpu(boolean entered,boolean completed) {
        return completed ? Cpu.RECYCLE : entered ? Cpu.QUARANTINE : Cpu.RELEASE_AND_RECYCLE;
    }
    static boolean drain(boolean lastPart) { return !lastPart; }
    static boolean retryReady(long deadline,long now) {
        return deadline==0 || now-deadline>=0;
    }
}
