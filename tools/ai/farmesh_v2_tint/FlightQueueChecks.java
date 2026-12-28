package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.util.Map;

/** No Forge launch. Run in a fresh JVM with mapped client dependencies. */
public final class FlightQueueChecks {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("check " + checks);
        checks++;
    }

    private static void add(int world, int x, int ground) {
        DhGroundTruthClient.received(new DhGroundTruthPacket(world, new int[]{x}, new int[]{0},
                new int[]{ground}, new int[]{62}, new int[]{1}));
    }

    private static DhGroundTruthApply.Column column(int x, int y) {
        return new DhGroundTruthApply.Column(x, 0, y, 62, DhGroundTruthApply.L0);
    }

    public static void main(String[] args) throws Exception {
        DhGroundTruthClient.clear();
        DhGroundTruthClient.camera(0, 0);
        add(7, 2048, 20);
        for (int i = 0; i < 1488; i++) add(7, -16, i % 128);
        add(8, -16, 31);
        add(7, 0, 24);
        add(7, 16, 28);
        Object[] first = DhGroundTruthClient.next();
        check(first[0].equals(7) && first[1].equals(column(-16, 1487 % 128)));
        check(DhGroundTruthClient.next()[0].equals(8));
        check(DhGroundTruthClient.next()[1].equals(column(0, 24)));
        check(DhGroundTruthClient.next()[1].equals(column(2048, 20)));
        check(DhGroundTruthClient.next()[1].equals(column(16, 28)));
        check(DhGroundTruthClient.next() == null);
        add(7, 3000, 1);
        DhGroundTruthClient.camera(3000, 0);
        add(7, 3000, 2);
        check(DhGroundTruthClient.next()[1].equals(column(3000, 2)));
        check(DhGroundTruthClient.next() == null);
        for (int i = 0; i < DhGroundTruthClient.MOST + 32; i++) add(7, i, 0);
        check(DhGroundTruthClient.droppedOver == 32);
        DhGroundTruthClient.clear();
        check(DhGroundTruthClient.next() == null);
        for (int x = -1024; x <= 1024; x += 4) for (int z = -80; z <= 80; z += 4) {
            var c = new DhGroundTruthApply.Column(x, z, -59, 62, DhGroundTruthApply.L0);
            int mask = DhGroundMeshWait.sampleTiers(c);
            for (int t = 0; t < DhGroundTile.TIERS; t++) {
                boolean[] hit = {false};
                DhGroundMeshTruthLay.tiles(c, t, key -> hit[0] = true);
                check(hit[0] == ((mask & (1 << t)) != 0));
            }
        }
        var wait = DhGroundMeshTruth.class.getDeclaredMethod("waitFor", DhGroundTruthApply.Column.class, int.class);
        wait.setAccessible(true);
        var field = DhGroundMeshTruth.class.getDeclaredField("WAITING");
        field.setAccessible(true);
        Map<?,?> queue = (Map<?,?>)field.get(null);
        wait.invoke(null, column(0, 1), 0);
        DhGroundMeshWait inflight = (DhGroundMeshWait)queue.values().iterator().next();
        wait.invoke(null, column(0, 2), 0);
        inflight.tiers = 0;
        wait.invoke(null, column(0, 1), 2);
        var latest = (DhGroundMeshWait)queue.values().iterator().next();
        check(queue.size() == 1 && latest.column.ground() == 2 && latest.tiers == (1 << DhGroundTile.TIERS)-1);
        wait.invoke(null, new DhGroundTruthApply.Column(0,0,8,62,DhGroundTruthApply.L1), 0);
        check(queue.size() == 2);
        String[] ids = {"minecraft:stone", "test:brick", "a:blue_slab[axis=x]", "a:log[foo=concrete]", "minecraft:water"};
        var raw = new DhGroundObjectChunk(0,0,-64,320,1,new int[257],new short[0],new short[0],
                new int[0],new byte[0],ids,new byte[ids.length],new short[0],new byte[0]);
        var flags = raw.builtPalette();
        check(flags == raw.builtPalette());
        for (int i=0;i<ids.length;i++) check(flags.test(i) == (i == 1 || i == 2));
        System.out.println("FlightQueueChecks passed " + checks);
    }
}
