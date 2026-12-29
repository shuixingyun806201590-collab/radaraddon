package com.yourname.radaraddon.logistics;

import java.util.UUID;
import net.minecraft.core.BlockPos;

/** Exercise the actual supply ledger including incomplete, disabled and mobile posts. */
public final class TerrainRestorePostChecks {
    private static int count;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("site coverage " + count);
        count++;
    }

    public static void main(String[] args) {
        var book = new SupplyBook();
        var front = new SupplyPost(UUID.randomUUID(), UUID.randomUUID(), true);
        front.core = new BlockPos(-22_000, 69, 22_000);
        front.hp = 0;
        book.posts.put(front.id, front);
        check(TerrainRestoreSites.reserved(book, -22_000, 22_000));
        check(TerrainRestoreSites.reserved(book, -22_000 + SupplyRules.RADIUS, 22_000));
        check(!TerrainRestoreSites.reserved(book, -22_000 + SupplyRules.RADIUS, 22_001));
        var rear = new SupplyPost(UUID.randomUUID(), front.owner, false);
        rear.barracks = new BlockPos(36_000, 100, -65_000);
        rear.airport = rear.barracks.offset(96, 0, 0);
        book.posts.put(rear.id, rear);
        check(TerrainRestoreSites.reserved(book, 36_000 - SupplyRules.AIRFIELD, -65_000));
        check(TerrainRestoreSites.reserved(book, 36_096 + SupplyRules.AIRFIELD, -65_000));
        check(!TerrainRestoreSites.reserved(book, 36_097 + SupplyRules.AIRFIELD, -65_000));
        rear.ship = 123;
        check(!TerrainRestoreSites.reserved(book, 36_000, -65_000));
        System.out.println("terrain site coverage passed " + count);
    }
}
