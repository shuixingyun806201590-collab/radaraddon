/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.Create
 *  com.simibubi.create.content.redstone.link.IRedstoneLinkable
 *  com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler
 *  com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler$Frequency
 *  com.simibubi.create.foundation.utility.Couple
 *  com.simibubi.create.foundation.utility.WorldHelper
 *  net.minecraft.world.level.LevelAccessor
 */
package com.verr1.controlcraft.foundation.redstone;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.WorldHelper;
import com.verr1.controlcraft.foundation.redstone.$IRedstoneLinkable;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.LevelAccessor;

public class RedstoneLinkNetworkHandlerExtension {
    static final Map<LevelAccessor, Map<Couple<RedstoneLinkNetworkHandler.Frequency>, Set<$IRedstoneLinkable>>> connections = new IdentityHashMap<LevelAccessor, Map<Couple<RedstoneLinkNetworkHandler.Frequency>, Set<$IRedstoneLinkable>>>();
    public final AtomicInteger globalPowerVersion = new AtomicInteger();

    public void onLoadWorld(LevelAccessor world) {
        connections.put(world, new HashMap());
        Create.LOGGER.debug("Prepared Redstone Network Space for {}", (Object)WorldHelper.getDimensionID((LevelAccessor)world));
    }

    public void onUnloadWorld(LevelAccessor world) {
        connections.remove(world);
        Create.LOGGER.debug("Removed Redstone Network Space for {}", (Object)WorldHelper.getDimensionID((LevelAccessor)world));
    }

    public Set<$IRedstoneLinkable> getNetworkOf(LevelAccessor world, $IRedstoneLinkable actor) {
        Couple key;
        Map<Couple<RedstoneLinkNetworkHandler.Frequency>, Set<$IRedstoneLinkable>> networksInWorld = this.networksIn(world);
        if (!networksInWorld.containsKey(key = actor.getNetworkKey())) {
            networksInWorld.put((Couple<RedstoneLinkNetworkHandler.Frequency>)key, new LinkedHashSet());
        }
        return networksInWorld.get(key);
    }

    public void addToNetwork(LevelAccessor world, $IRedstoneLinkable actor) {
        this.getNetworkOf(world, actor).add(actor);
        this.updateNetworkOf(world, actor);
    }

    public void removeFromNetwork(LevelAccessor world, $IRedstoneLinkable actor) {
        Set<$IRedstoneLinkable> network = this.getNetworkOf(world, actor);
        network.remove(actor);
        if (network.isEmpty()) {
            this.networksIn(world).remove(actor.getNetworkKey());
            return;
        }
        this.updateNetworkOf(world, actor);
    }

    public void updateNetworkOf(LevelAccessor world, $IRedstoneLinkable actor) {
        Set<$IRedstoneLinkable> network = this.getNetworkOf(world, actor);
        this.globalPowerVersion.incrementAndGet();
        network.stream().filter(o -> !o.isAlive()).toList().forEach(network::remove);
        double power = network.stream().filter(other -> other.isSource() && other.isAlive() && RedstoneLinkNetworkHandler.withinRange((IRedstoneLinkable)other, (IRedstoneLinkable)actor)).map($IRedstoneLinkable::$getTransmittedStrength).max(Double::compare).orElse(0.0);
        for ($IRedstoneLinkable other2 : network) {
            if (other2 == actor || !other2.isListening() || !RedstoneLinkNetworkHandler.withinRange((IRedstoneLinkable)actor, (IRedstoneLinkable)other2)) continue;
            other2.$setReceivedStrength(power);
        }
    }

    public Map<Couple<RedstoneLinkNetworkHandler.Frequency>, Set<$IRedstoneLinkable>> networksIn(LevelAccessor world) {
        if (!connections.containsKey(world)) {
            Create.LOGGER.warn("Tried to Access unprepared network space of " + String.valueOf(WorldHelper.getDimensionID((LevelAccessor)world)));
            return new HashMap<Couple<RedstoneLinkNetworkHandler.Frequency>, Set<$IRedstoneLinkable>>();
        }
        return connections.get(world);
    }

    public boolean hasAnyLoadedPower(Couple<RedstoneLinkNetworkHandler.Frequency> frequency) {
        for (Map<Couple<RedstoneLinkNetworkHandler.Frequency>, Set<$IRedstoneLinkable>> map : connections.values()) {
            Set<$IRedstoneLinkable> set = map.get(frequency);
            if (set == null || set.isEmpty()) continue;
            for ($IRedstoneLinkable link : set) {
                if (!(link.$getTransmittedStrength() > 0.0)) continue;
                return true;
            }
        }
        return false;
    }
}

