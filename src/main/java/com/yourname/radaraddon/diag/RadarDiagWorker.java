package com.yourname.radaraddon.diag;

/** 名叫 radar-diag 的后台线程。开关关掉且没有打包任务时退出。 */
public final class RadarDiagWorker {

    private static volatile Thread thread;
    private static volatile boolean stop;
    private static int foldTick;
    private static volatile boolean profile;

    private RadarDiagWorker() {}

    public static void ensure() {
        Thread t = thread;
        if (t != null && t.isAlive()) return;
        synchronized (RadarDiagWorker.class) {
            t = thread;
            if (t != null && t.isAlive()) return;
            stop = false;
            Thread n = new Thread(RadarDiagWorker::loop, "radar-diag");
            n.setDaemon(true);
            thread = n;
            n.start();
        }
    }

    public static void poke() {
        Thread t = thread;
        if (t != null) t.interrupt();
    }

    public static void stop() {
        stop = true;
        poke();
    }

    public static void requestProfile() {
        profile = true;
        ensure();
        poke();
    }

    private static void loop() {
        try {
            while (!stop && thread == Thread.currentThread()) {
                boolean doProfile = profile;
                if (doProfile) profile = false;
                if (doProfile && RadarDiagGate.on()) {
                    RadarDiagHealth.profile(RadarDiagFiles.debugDir().resolve("profile.txt"));
                    RadarDiagPack.requestBuild();
                }
                if (RadarDiagPack.takeBuild()) {
                    RadarDiagPack.build();
                }
                if (RadarDiagGate.on()) {
                    foldTick++;
                    if (foldTick % 5 == 0) RadarDiagHealth.fold();
                    RadarDiagWeapons.drain();
                    if (foldTick % 120 == 0) RadarDiagWeapons.writeSummary();
                }
                if (!RadarDiagGate.on() && !RadarDiagPack.wantsBuild() && !profile) {
                    RadarDiagWeapons.drain();
                    RadarDiagWeapons.writeSummary();
                    break;
                }
                try {
                    Thread.sleep(1000L);
                } catch (InterruptedException ex) {
                    if (!RadarDiagGate.on() && !RadarDiagPack.wantsBuild() && !profile) {
                        RadarDiagWeapons.drain();
                        RadarDiagWeapons.writeSummary();
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (thread == Thread.currentThread()) thread = null;
        }
    }
}
