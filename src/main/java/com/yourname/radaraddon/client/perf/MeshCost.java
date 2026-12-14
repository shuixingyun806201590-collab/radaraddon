package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.RadarAddonMod;

/** Render-thread counters. Mesh preparation counts include empty sections. Wait is part of update. */
public final class MeshCost {
    private static long update, waitNs, upload, peakUpdate, peakWait, peakUpload;
    private static int terrain, ship, yields, worldFrames, shipFrames, slowWorld, slowShip, slowBoth;
    private static int worldNow, shipNow;
    private MeshCost() {}

    public static void prepare(boolean vs) {
        if (vs) shipNow++;
        else worldNow++;
    }
    public static void deferred() { yields++; }
    public static void update(long total, long wait) { update += total; waitNs += wait; }
    public static void upload(long total) { upload += total; }

    public static void frame(long delta) {
        boolean slow = delta >= 50_000_000L;
        if (worldNow > 0) { worldFrames++; if (slow) slowWorld++; }
        if (shipNow > 0) { shipFrames++; if (slow) slowShip++; }
        if (worldNow > 0 && shipNow > 0 && slow) slowBoth++;
        terrain += worldNow;
        ship += shipNow;
        peakUpdate = Math.max(peakUpdate, update);
        peakWait = Math.max(peakWait, waitNs);
        peakUpload = Math.max(peakUpload, upload);
        clearFrame();
    }

    private static void clearFrame() {
        worldNow = shipNow = 0;
        update = waitNs = upload = 0;
    }

    public static void finish(int frames) {
        if (frames > 0 && (peakUpdate > 0 || peakUpload > 0))
            RadarAddonMod.LOGGER.info("[MeshCost] frames={} terrain={} ship={} yieldQueues={} terrainFrames={} shipFrames={} slowTerrain={} slowShip={} slowBoth={} peakUpdateUs={} peakWaitUs={} peakUploadUs={}",
                    frames, terrain, ship, yields, worldFrames, shipFrames, slowWorld, slowShip, slowBoth,
                    peakUpdate / 1000, peakWait / 1000, peakUpload / 1000);
        clearFrame();
        terrain = ship = yields = worldFrames = shipFrames = slowWorld = slowShip = slowBoth = 0;
        peakUpdate = peakWait = peakUpload = 0;
    }
}
