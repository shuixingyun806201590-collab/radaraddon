package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.RegionGoal;
import com.yourname.radaraddon.ai.coordination.RegionTask;
import java.util.*;

public final class ArmorOrdersCheck {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("armour order lost");
    }

    public static void main(String[] args) {
        var goal = new RegionGoal(20, 30, -1, -1);
        var order = new RegionTask(UUID.randomUUID(), UUID.randomUUID(), "Blue", goal, RegionTask.ADVANCE);
        check(order.allowsArmorPush());
        check(order.complete(true, true, () -> null));
        check(order.order == RegionTask.HOLD && order.allowsArmorPush());
        var saved = RegionPlanData.save(Map.of(order.id, order));
        Map<UUID, RegionTask> restored = new HashMap<>();
        RegionPlanData.load(saved, restored);
        check(restored.get(order.id).allowsArmorPush());
        saved.getCompound(0).remove("completedAdvance");
        restored.clear();
        RegionPlanData.load(saved, restored);
        check(!restored.get(order.id).allowsArmorPush()); // Explicit or legacy hold.
        for (int mode : new int[]{RegionTask.HOLD, RegionTask.GATHER, RegionTask.RETURN}) {
            order.move(goal, mode);
            check(!order.allowsArmorPush());
        }
        order.direct("T1", goal, RegionTask.ADVANCE, false, UUID.randomUUID());
        check(order.route("T1").allowsArmorPush());
        order.direct("T1", goal, RegionTask.HOLD, false, UUID.randomUUID());
        check(!order.route("T1").allowsArmorPush());
        System.out.println("PASS armour orders, arrival, save/load and explicit hold");
    }
}
