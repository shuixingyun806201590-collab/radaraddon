package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraft.core.BlockPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Random;

/** Check a partial queue with appends, journal reconstruction and height ties. */
public final class ScarBatchCheck {
    private static void check(boolean v) { if (!v) throw new AssertionError(); }

    public static void main(String[] args) {
        Random random = new Random(82);
        int checked = 0;
        for (int iteration = 0; iteration < 80; iteration++) {
            CampaignScarBatch b = new CampaignScarBatch();
            ArrayList<Integer> ids = new ArrayList<>();
            long[] positions = new long[800];
            for (int round = 0; round < 4; round++) {
                for (int j = 0; j < 200; j++) {
                    int i = round * 200 + j;
                    positions[i] = BlockPos.asLong(-176 + j % 16, random.nextInt(82) - 64, 96);
                    b.add(positions[i], i, ~i);
                    ids.add(i);
                }
                ids.sort(Comparator.comparingInt(i -> BlockPos.getY(positions[i])));
                int steps = round == 3 ? ids.size() : 20 + random.nextInt(150);
                for (int j = 0; j < steps; j++) {
                    int index = b.take(), expected = ids.get(j);
                    check(!b.outstanding(index) && b.prior.getInt(index) == expected
                            && b.placed.getInt(index) == ~expected && b.pos.getLong(index) == positions[expected]);
                    checked++;
                }
                ids.subList(0, steps).clear();
                check(b.remaining() == ids.size());
                if ((round & 1) == 0) {
                    CampaignScarBatch restored = new CampaignScarBatch();
                    for (int i = 0; i < b.pos.size(); i++) if (b.outstanding(i))
                        restored.add(b.pos.getLong(i), b.prior.getInt(i), b.placed.getInt(i));
                    check(restored.remaining() == ids.size());
                    b = restored;
                }
            }
        }
        check(CombatPerfProbe.DETAIL_CSV.split(",").length == CombatPerfProbe.DETAIL_WIDTH);
        CombatPerfProbe.enable(true);
        CombatPerfProbe.count(CombatPerfProbe.CAMPAIGN_NEW);
        CombatPerfProbe.add(CombatPerfProbe.SCAR_NOT_READY, 33);
        long[] data = new long[CombatPerfProbe.WIDTH + CombatPerfProbe.DETAIL_WIDTH];
        CombatPerfProbe.drainDetails(data, CombatPerfProbe.WIDTH);
        check(data[CombatPerfProbe.CAMPAIGN_NEW] == 1 && data[CombatPerfProbe.SCAR_NOT_READY] == 33);
        CombatPerfProbe.drainDetails(data, CombatPerfProbe.WIDTH);
        for (long v : data) check(v == 0);
        System.out.println("PASS " + checked + " terrain rows and probe columns");
    }
}
