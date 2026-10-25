package com.verr1.controlcraft.content.compact.tweak.impl;

import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.IntAttached;
import com.simibubi.create.foundation.utility.WorldAttached;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.redstone.$IRedstoneLinkable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;

public class TweakedLinkedControllerServerHandlerExtension {
   public static WorldAttached<Map<UUID, Collection<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency>>> receivedInputs = new WorldAttached(
      $ -> new HashMap()
   );
   public static WorldAttached<Map<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>>> receivedAxes = new WorldAttached(
      $ -> new HashMap()
   );

   public static void tick(LevelAccessor world) {
      Map<UUID, Collection<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency>> map = (Map<UUID, Collection<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency>>)receivedInputs.get(
         world
      );
      Iterator<Entry<UUID, Collection<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency>>> iterator = map.entrySet().iterator();

      while (iterator.hasNext()) {
         Entry<UUID, Collection<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency>> entry = iterator.next();
         Collection<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency> list = entry.getValue();
         Iterator<TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency> entryIterator = list.iterator();

         while (entryIterator.hasNext()) {
            TweakedLinkedControllerServerHandlerExtension.TweakedManualFrequency TweakedManualFrequency = entryIterator.next();
            TweakedManualFrequency.decrement();
            if (!TweakedManualFrequency.isAlive()) {
               ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.removeFromNetwork(world, TweakedManualFrequency);
               entryIterator.remove();
            }
         }

         if (list.isEmpty()) {
            iterator.remove();
         }
      }

      Map<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>> map2 = (Map<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>>)receivedAxes.get(
         world
      );
      Iterator<Entry<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>>> iterator2 = map2.entrySet().iterator();

      while (iterator2.hasNext()) {
         Entry<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>> entry = iterator2.next();
         ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency> list = entry.getValue();
         Iterator<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency> entryIterator = list.iterator();

         while (entryIterator.hasNext()) {
            TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency TweakedManualAxisFrequency = entryIterator.next();
            TweakedManualAxisFrequency.decrement();
            if (!TweakedManualAxisFrequency.isAlive()) {
               ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.removeFromNetwork(world, TweakedManualAxisFrequency);
               entryIterator.remove();
            } else {
               ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.updateNetworkOf(world, TweakedManualAxisFrequency);
            }
         }

         if (list.isEmpty()) {
            iterator2.remove();
         }
      }
   }

   public static void ReceiveAxis(LevelAccessor world, BlockPos pos, UUID uniqueID, ArrayList<Couple<Frequency>> collect, ArrayList<Float> values) {
      Map<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>> map = (Map<UUID, ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency>>)receivedAxes.get(
         world
      );
      ArrayList<TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency> list = map.computeIfAbsent(uniqueID, $ -> new ArrayList<>(10));

      label24:
      for (int i = 0; i < collect.size(); i++) {
         for (TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency entry : list) {
            if (((Couple)entry.getSecond()).equals(collect.get(i))) {
               entry.SetLevel(values.get(i));
               entry.updatePosition(pos);
               continue label24;
            }
         }

         TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency entry1 = new TweakedLinkedControllerServerHandlerExtension.TweakedManualAxisFrequency(
            pos, values.get(i), collect.get(i)
         );
         ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.addToNetwork(world, entry1);
         list.add(entry1);
      }
   }

   public static class TweakedManualAxisFrequency extends IntAttached<Couple<Frequency>> implements $IRedstoneLinkable {
      private BlockPos pos;
      private float level = 0.0F;

      public TweakedManualAxisFrequency(BlockPos pos, float level, Couple<Frequency> second) {
         super(30, second);
         this.pos = pos;
         this.level = level;
      }

      public void updatePosition(BlockPos pos) {
         this.pos = pos;
         this.setFirst(30);
      }

      public void SetLevel(float level) {
         this.level = level;
      }

      public int getTransmittedStrength() {
         throw new UnsupportedOperationException("This should not be called");
      }

      private static double decimal2Level(float fullPrecision) {
         float d15 = fullPrecision * 15.0F;
         return (double)(d15 - (float)((int)d15));
      }

      public boolean isAlive() {
         return (Integer)this.getFirst() > 0;
      }

      public BlockPos getLocation() {
         return this.pos;
      }

      public void setReceivedStrength(int power) {
      }

      public boolean isListening() {
         return false;
      }

      public Couple<Frequency> getNetworkKey() {
         return (Couple<Frequency>)this.getSecond();
      }

      @Override
      public void $setReceivedStrength(double decimal) {
      }

      @Override
      public double $getTransmittedStrength() {
         return this.isAlive() ? decimal2Level(this.level) : 0.0;
      }

      @Override
      public boolean isSource() {
         return true;
      }
   }

   public static class TweakedManualFrequency extends IntAttached<Couple<Frequency>> implements $IRedstoneLinkable {
      private BlockPos pos;

      public TweakedManualFrequency(BlockPos pos, Couple<Frequency> second) {
         super(30, second);
         this.pos = pos;
      }

      public void updatePosition(BlockPos pos) {
         this.pos = pos;
         this.setFirst(30);
      }

      public int getTransmittedStrength() {
         throw new UnsupportedOperationException("This should not be called");
      }

      public boolean isAlive() {
         return (Integer)this.getFirst() > 0;
      }

      public BlockPos getLocation() {
         return this.pos;
      }

      public void setReceivedStrength(int power) {
      }

      public boolean isListening() {
         return false;
      }

      public Couple<Frequency> getNetworkKey() {
         return (Couple<Frequency>)this.getSecond();
      }

      @Override
      public void $setReceivedStrength(double decimal) {
      }

      @Override
      public double $getTransmittedStrength() {
         return this.isAlive() ? 15.0 : 0.0;
      }

      @Override
      public boolean isSource() {
         return true;
      }
   }
}
