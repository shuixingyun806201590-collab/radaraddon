package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;

/** Single record per hull, no per-block log or persistent sample buffers. */
final class AssemblyTrace {
    final long start=System.nanoTime();
    long preAt, placedAt, loadedAt, gluedAt, postAt;
    long first, worst, devices, plain;
    int count;
    void placed(long begin,boolean device) {
        long elapsed=System.nanoTime()-begin;
        if (count++==0) first=elapsed;
        worst=Math.max(worst,elapsed);
        if (device) devices+=elapsed;
        else plain+=elapsed;
    }
    private static long us(long end,long begin) { return begin==0 || end==0 ? -1 : (end-begin)/1000; }
    void finish(long id,boolean ok) {
        long end=System.nanoTime();
        RadarAddonMod.LOGGER.info("[Assembly89] ship={} ok={} cells={} us total={} pre={} install={} first={} worst={} deviceWrites={} plainWrites={} load={} glue={} post={} activate={}",
            id,ok,count,us(end,start),us(preAt,start),us(placedAt,preAt),first/1000,worst/1000,
            devices/1000,plain/1000,us(loadedAt,placedAt),us(gluedAt,loadedAt),us(postAt,gluedAt),us(end,postAt));
    }
}
