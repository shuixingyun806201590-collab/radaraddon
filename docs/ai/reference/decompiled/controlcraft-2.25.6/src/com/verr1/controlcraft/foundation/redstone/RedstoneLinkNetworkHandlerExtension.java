package com.verr1.controlcraft.foundation.redstone;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.WorldHelper;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.LevelAccessor;

public class RedstoneLinkNetworkHandlerExtension {
   static final Map<LevelAccessor, Map<Couple<Frequency>, Set<$IRedstoneLinkable>>> connections = new IdentityHashMap<>();
   public final AtomicInteger globalPowerVersion = new AtomicInteger();

   public void onLoadWorld(LevelAccessor world) {
      connections.put(world, new HashMap<>());
      Create.LOGGER.debug("Prepared Redstone Network Space for {}", WorldHelper.getDimensionID(world));
   }

   public void onUnloadWorld(LevelAccessor world) {
      connections.remove(world);
      Create.LOGGER.debug("Removed Redstone Network Space for {}", WorldHelper.getDimensionID(world));
   }

   public Set<$IRedstoneLinkable> getNetworkOf(LevelAccessor world, $IRedstoneLinkable actor) {
      Map<Couple<Frequency>, Set<$IRedstoneLinkable>> networksInWorld = this.networksIn(world);
      Couple<Frequency> key = actor.getNetworkKey();
      if (!networksInWorld.containsKey(key)) {
         networksInWorld.put(key, new LinkedHashSet<>());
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
      } else {
         this.updateNetworkOf(world, actor);
      }
   }

   public void updateNetworkOf(LevelAccessor world, $IRedstoneLinkable actor) {
      Set<$IRedstoneLinkable> network = this.getNetworkOf(world, actor);
      this.globalPowerVersion.incrementAndGet();
      network.stream().filter(o -> !o.isAlive()).toList().forEach(network::remove);
      double power = network.stream()
         .filter(otherx -> otherx.isSource() && otherx.isAlive() && RedstoneLinkNetworkHandler.withinRange(otherx, actor))
         .map($IRedstoneLinkable::$getTransmittedStrength)
         .max(Double::compare)
         .orElse(0.0);

      for ($IRedstoneLinkable other : network) {
         if (other != actor && other.isListening() && RedstoneLinkNetworkHandler.withinRange(actor, other)) {
            other.$setReceivedStrength(power);
         }
      }
   }

   public Map<Couple<Frequency>, Set<$IRedstoneLinkable>> networksIn(LevelAccessor world) {
      if (!connections.containsKey(world)) {
         Create.LOGGER.warn("Tried to Access unprepared network space of " + WorldHelper.getDimensionID(world));
         return new HashMap<>();
      } else {
         return connections.get(world);
      }
   }

   public boolean hasAnyLoadedPower(Couple<Frequency> frequency) {
      for (Map<Couple<Frequency>, Set<$IRedstoneLinkable>> map : connections.values()) {
         Set<$IRedstoneLinkable> set = map.get(frequency);
         if (set != null && !set.isEmpty()) {
            for ($IRedstoneLinkable link : set) {
               if (link.$getTransmittedStrength() > 0.0) {
                  return true;
               }
            }
         }
      }

      return false;
   }
}
