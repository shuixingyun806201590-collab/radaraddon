package com.yourname.radaraddon.observer.record;

import java.util.concurrent.ThreadFactory;

/** The single daemon IO thread of server recordings (OBS-07). Top-level class. */
final class ReplayRecordThreads implements ThreadFactory {
    static final String NAME = "radaraddon-server-replay-io";

    @Override
    public Thread newThread(Runnable r) {
        Thread t = new Thread(r, NAME);
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    }
}
