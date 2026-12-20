package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Destruction and the AI hull callback can describe the same burst in either order.
 * A null-source rack burst has no shared UUID. Match those callbacks one-to-one. */
final class BlastReceipts {
    private final Map<UUID,Long> ids=new HashMap<>();
    private final Map<Vec3,Integer> unmatched=new HashMap<>();
    private long tick=Long.MIN_VALUE;

    boolean accept(long now,UUID event,Vec3 center,boolean primary){
        if(tick!=now){
            unmatched.clear();
            ids.values().removeIf(t->t>now || now-t>40);
            tick=now;
        }
        if(event!=null && ids.putIfAbsent(event,now)!=null)return false;
        if(!primary && event!=null)return true;
        int pending=unmatched.getOrDefault(center,0);
        int delta=primary?1:-1;
        unmatched.put(center,pending+delta);
        return pending*delta>=0;
    }
}
