package com.yourname.radaraddon.logistics;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Read and write the actual route ledger. No Forge startup or chunk queries. */
public final class FreightRouteCheck {
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Freight route invariant");
    }

    public static void main(String[] args) {
        UUID owner = UUID.randomUUID();
        SupplyPost home = new SupplyPost(UUID.randomUUID(), owner, false);
        home.barracks = new BlockPos(120,64,110);
        home.airport = new BlockPos(132,64,125);
        FreightOrder task = new FreightOrder(UUID.randomUUID(), owner, home.id, UUID.randomUUID(),
                "truck", new Vec3(11,64,25));
        task.carrier = new SupplyUnit("truck",false);
        task.item = SupplyRules.FUEL;
        task.amount = 5;
        task.path = new long[]{1,2,3,4,5,6};
        task.index = 3;
        task.road.cursor = 4;
        task.road.blocked = 5;
        task.motion.putDouble("deckY",64);
        task.motion.putFloat("structureHp",26);
        FreightOrder restored = FreightOrder.load(task.save());
        require(restored.road.cursor == 4 && restored.road.blocked == 5);
        DispatchRoutes.recall(restored,true);
        DispatchRoutes.recall(restored,true);
        require(restored.index == 2 && restored.road.blocked < 0 && restored.leg.equals(task.leg));
        require(restored.returning && !restored.arrived && restored.motion.getBoolean("redirectHome"));
        require(restored.motion.getFloat("structureHp") == 26 && restored.position.equals(task.position));
        require(!DispatchRoutes.dock(home,restored) && home.pool.isEmpty() && home.stock.isEmpty());
        restored.arrived = true;
        home.stock.put(task.item,SupplyRules.STOCK);
        require(!DispatchRoutes.dock(home,restored) && home.pool.isEmpty() && restored.amount == 5);
        restored = FreightOrder.load(restored.save());
        home.stock.clear();
        require(DispatchRoutes.dock(home,restored));
        require(!DispatchRoutes.dock(home,restored));
        require(home.pool.size() == 1 && home.get(task.item) == 5 && restored.amount == 0);
        System.out.println("Freight route recall, warehouse retry and single credit passed");
    }
}
