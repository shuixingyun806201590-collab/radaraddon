package com.yourname.radaraddon.ai.ground.ifv;

import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.core.BlockPos;

/** No level or VS instance needed. Exercise the same per-world map and expiry path as END tick. */
public final class IfvHeartbeatCheck {
    public static void main(String[] args) {
        var units = new HashMap<Long, GroundIfvCombatState>();
        var state = new GroundIfvCombatState(null, 82, new BlockPos(1, 2, 3), 100);
        units.put(state.shipId, state);
        var log = new ArrayList<String>();
        state.lastTick = 100;
        for (long now = 101; now <= 110; now++)
            GroundIfvCombat.expire(units, now, s -> log.add(s.status));
        if (units.get(82L) != state || !log.isEmpty()) throw new AssertionError("10-tick pause");
        state.lastTick = 111;
        GroundIfvCombat.expire(units, 171, s -> log.add(s.status));
        if (units.size()!=1) throw new AssertionError("60-tick boundary after recovery");
        GroundIfvCombat.expire(units, 172, s -> log.add(s.status));
        GroundIfvCombat.expire(units, 173, s -> log.add(s.status));
        if (!units.isEmpty() || log.size()!=1 || !log.get(0).equals("核心心跳丢失"))
            throw new AssertionError("timeout "+log);
        var loss=new GroundIfvLoss(state.core);
        if (loss.confirmed(180,true,true) || loss.confirmed(200,false,true)
                || loss.confirmed(220,true,true) || loss.confirmed(240,true,false)
                || loss.confirmed(260,true,true) || loss.confirmed(279,true,true)
                || !loss.confirmed(280,true,true)) throw new AssertionError("unloaded/recovered/missing");
        System.out.println("PASS IFV8 pause/recovery, 60/61 boundary, one removal reason");
    }
}
