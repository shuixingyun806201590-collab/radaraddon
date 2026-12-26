package com.yourname.radaraddon.dhground.client;

import java.nio.file.Files;
import java.lang.reflect.Field;

/** java -ea on the mapped classpath. Exercise page, ring and streaming export boundaries. */
public final class TracePagesCheck {
    private static Field field(String name) throws Exception {
        Field f = DhGroundFrameTrace.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    public static void main(String[] args) throws Exception {
        var trace = DhGroundFrameTrace.class;
        var writable = trace.getDeclaredMethod("writablePage", int.class);
        var at = trace.getDeclaredMethod("at", int.class, int.class);
        writable.setAccessible(true);
        at.setAccessible(true);
        int width = field("W").getInt(null), count = field("PAGE").getInt(null);
        int cap = DhGroundFrameTrace.CAP;
        long[][] pages = (long[][])field("pages").get(null);
        int queue = field("C_QUEUE").getInt(null);
        DhGroundFrameTrace.release();
        for (int i=0; i<cap+17; ++i) {
            int slot = i % cap;
            long[] page = (long[])writable.invoke(null, slot);
            page[slot % count * width + queue] = i;
            field("n").setInt(null,i+1);
            if (i == 13223) {
                long bytes=0;
                for (long[] p:pages) if (p != null) bytes+=p.length*8L;
                System.out.println("width="+width+" oldBytes="+((width-4)*cap*8L)+" traceBytes="+bytes);
                assert bytes == (13224+count-1)/count * count * width * 8L;
            }
            if (i == count+1) {
                var file = Files.createTempFile("trace-pages", ".csv");
                try {
                    DhGroundFrameTrace.writeCsv(file);
                    String csv = Files.readString(file);
                    assert csv.equals(DhGroundFrameTrace.csv());
                    var rows = csv.lines().toList();
                    assert rows.size()==i+2 && rows.get(0).endsWith(",request_keys_pending,build_dirty_tiers,building_tiers,resident_tiles");
                    assert rows.get(i+1).endsWith(","+i+",0,0,0");
                } finally { Files.deleteIfExists(file); }
            }
        }
        assert DhGroundFrameTrace.frames()==cap;
        for(int i=0;i<cap;i++) assert (long)at.invoke(null,i,queue)==17+i;
        DhGroundFrameTrace.release();
        assert DhGroundFrameTrace.frames()==0;
        for (long[] p : pages) assert p==null;
        System.out.println("PASS ring rollover, bounded CSV writer, trailing gauges and release");
    }
}
