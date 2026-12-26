package com.yourname.radaraddon.campaign.city;

import java.util.*;

/** No Minecraft. Exercise collision-heavy column order, removal and reuse across different streets. */
public final class ColumnsCheck {
    public static void main(String[] args) {
        var set = new CityColumns.SetView();
        var map = new CityColumns.IntMap();
        var expected = new HashMap<Long, Integer>();
        var ordered = new HashSet<Long>();
        var random = new Random(97);
        for (int i = 0; i < 20000; i++) {
            int x = random.nextInt(700) - 350;
            long key = switch (i % 11) {
                case 0 -> 0;
                case 1 -> Long.MIN_VALUE;
                case 2 -> Long.MAX_VALUE;
                default -> CityPlan.cell(x, x ^ (i & 3));
            };
            assert set.add(key) == ordered.add(key);
            assert set.contains(key);
            if ((i % 5) == 0) assert Objects.equals(map.remove(key), expected.remove(key));
            else assert Objects.equals(map.putValue(key, i), expected.put(key, i));
            assert map.containsKey(key) == expected.containsKey(key);
            assert Objects.equals(map.value(key), expected.get(key));
            assert map.size() == expected.size();
        }
        CityPlan.runWorker(() -> {
            assert new ArrayList<>(set).equals(new ArrayList<>(ordered));
            assert new ArrayList<>(map.entrySet()).equals(new ArrayList<>(expected.entrySet()));
        }, () -> { throw new AssertionError("parked during view publication"); });
        set.remove(0L); ordered.remove(0L);
        map.put(0L, null); expected.put(0L, null);
        assert set.equals(ordered) && map.equals(expected);

        CityRoadCells cells = new CityRoadCells();
        for (int count : new int[]{0, 55, 8192, 1, 0, 333}) {
            cells.reset();
            for (int i = 0; i < count; i++) {
                long k = CityPlan.cell(i, -i);
                cells.sample(k, 3, 71, .25);
                cells.sample(k, 1, 69, .75);
            }
            cells.finishSamples();
            assert cells.size() == count;
            for (int i = 0; i < count; i++) {
                int id = cells.find(CityPlan.cell(i, -i));
                assert id == i && cells.average(id) == 70 && cells.lateral(id) == .5;
                assert cells.live[id] && !cells.reached[id];
                cells.live[id] = false;
                cells.reached[id] = true;
                cells.push(id);
                if ((i & 1) == 1) assert cells.pop() == i / 2;
            }
            for (int i = count / 2; i < count; i++) assert cells.pop() == i;
            assert cells.empty();
        }
        CityWrites writes = new CityWrites();
        int[] cursor = {0, 0};
        CityPlan.runWorker(() -> {
            for (; cursor[0] < 150000; cursor[0]++) writes.put(cursor[0] % 1234, cursor[0]);
        }, () -> {
            assert cursor[0] - cursor[1] <= 2048;
            cursor[1] = cursor[0];
        });
        assert cursor[1] >= 150000 - 2048 && writes.size() == 1234;
        for (int i = 150000 - 1234; i < 150000; i++) assert writes.get(i % 1234) == i;
        assert CityPlan.WORKER.get() == null;
        System.out.println("PASS collision order, removals, scratch reuse, FIFO and write checkpoints");
    }
}
