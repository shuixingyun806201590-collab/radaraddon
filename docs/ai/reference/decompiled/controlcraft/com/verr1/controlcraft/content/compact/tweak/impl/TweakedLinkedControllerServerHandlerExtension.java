/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler$Frequency
 *  com.simibubi.create.foundation.utility.Couple
 *  com.simibubi.create.foundation.utility.IntAttached
 *  com.simibubi.create.foundation.utility.WorldAttached
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.LevelAccessor
 */
package com.verr1.controlcraft.content.compact.tweak.impl;

import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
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
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;

public class TweakedLinkedControllerServerHandlerExtension {
    public static WorldAttached<Map<UUID, Collection<TweakedManualFrequency>>> receivedInputs = new WorldAttached($ -> new HashMap());
    public static WorldAttached<Map<UUID, ArrayList<TweakedManualAxisFrequency>>> receivedAxes = new WorldAttached($ -> new HashMap());

    public static void tick(LevelAccessor world) {
        Map map = (Map)receivedInputs.get(world);
        Iterator iterator = map.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry entry = iterator.next();
            Collection list = (Collection)entry.getValue();
            Iterator entryIterator = list.iterator();
            while (entryIterator.hasNext()) {
                TweakedManualFrequency TweakedManualFrequency2 = (TweakedManualFrequency)entryIterator.next();
                TweakedManualFrequency2.decrement();
                if (TweakedManualFrequency2.isAlive()) continue;
                ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.removeFromNetwork(world, TweakedManualFrequency2);
                entryIterator.remove();
            }
            if (!list.isEmpty()) continue;
            iterator.remove();
        }
        Map map2 = (Map)receivedAxes.get(world);
        Iterator iterator2 = map2.entrySet().iterator();
        while (iterator2.hasNext()) {
            Map.Entry entry = iterator2.next();
            ArrayList list = (ArrayList)entry.getValue();
            Iterator entryIterator = list.iterator();
            while (entryIterator.hasNext()) {
                TweakedManualAxisFrequency TweakedManualAxisFrequency2 = (TweakedManualAxisFrequency)entryIterator.next();
                TweakedManualAxisFrequency2.decrement();
                if (!TweakedManualAxisFrequency2.isAlive()) {
                    ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.removeFromNetwork(world, TweakedManualAxisFrequency2);
                    entryIterator.remove();
                    continue;
                }
                ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.updateNetworkOf(world, TweakedManualAxisFrequency2);
            }
            if (!list.isEmpty()) continue;
            iterator2.remove();
        }
    }

    public static void ReceiveAxis(LevelAccessor world, BlockPos pos, UUID uniqueID, ArrayList<Couple<RedstoneLinkNetworkHandler.Frequency>> collect, ArrayList<Float> values) {
        Map map = (Map)receivedAxes.get(world);
        ArrayList list = map.computeIfAbsent(uniqueID, $ -> new ArrayList(10));
        block0: for (int i = 0; i < collect.size(); ++i) {
            TweakedManualAxisFrequency entry;
            Iterator iterator = list.iterator();
            do {
                if (iterator.hasNext()) continue;
                TweakedManualAxisFrequency entry1 = new TweakedManualAxisFrequency(pos, values.get(i).floatValue(), collect.get(i));
                ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.addToNetwork(world, entry1);
                list.add(entry1);
                continue block0;
            } while (!((Couple)(entry = (TweakedManualAxisFrequency)iterator.next()).getSecond()).equals(collect.get(i)));
            entry.SetLevel(values.get(i).floatValue());
            entry.updatePosition(pos);
        }
    }

    public static class TweakedManualFrequency
    extends IntAttached<Couple<RedstoneLinkNetworkHandler.Frequency>>
    implements $IRedstoneLinkable {
        private BlockPos pos;

        public TweakedManualFrequency(BlockPos pos, Couple<RedstoneLinkNetworkHandler.Frequency> second) {
            super(Integer.valueOf(30), second);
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

        public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
            return (Couple)this.getSecond();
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

    public static class TweakedManualAxisFrequency
    extends IntAttached<Couple<RedstoneLinkNetworkHandler.Frequency>>
    implements $IRedstoneLinkable {
        private BlockPos pos;
        private float level = 0.0f;

        public TweakedManualAxisFrequency(BlockPos pos, float level, Couple<RedstoneLinkNetworkHandler.Frequency> second) {
            super(Integer.valueOf(30), second);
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
            float d15 = fullPrecision * 15.0f;
            return d15 - (float)((int)d15);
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

        public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
            return (Couple)this.getSecond();
        }

        @Override
        public void $setReceivedStrength(double decimal) {
        }

        @Override
        public double $getTransmittedStrength() {
            return this.isAlive() ? TweakedManualAxisFrequency.decimal2Level(this.level) : 0.0;
        }

        @Override
        public boolean isSource() {
            return true;
        }
    }
}

