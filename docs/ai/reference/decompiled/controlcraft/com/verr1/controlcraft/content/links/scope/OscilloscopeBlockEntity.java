/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.fml.DistExecutor
 */
package com.verr1.controlcraft.content.links.scope;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.CimulinkRenderer;
import com.verr1.controlcraft.foundation.cimulink.game.port.inout.MultiOutputLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.ConnectionStatus;
import com.verr1.controlcraft.foundation.data.links.ValueStatus;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

public class OscilloscopeBlockEntity
extends CimulinkBlockEntity<MultiOutputLinkPort> {
    public static final int MAX_CHANNELS = 4;
    public final Channels clientReceivedData = new Channels();
    public static final NetworkKey ADD_CHANNEL = NetworkKey.create("add_channel");
    public static final NetworkKey REMOVE_CHANNEL = NetworkKey.create("remove_channel");
    private int mainChannel = 0;

    public OscilloscopeBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.panel().registerUnit(ADD_CHANNEL, this::addChannel);
        this.panel().registerUnit(REMOVE_CHANNEL, this::removeChannel);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> () -> ((CimulinkRenderer)this.renderer()).setSocketRenderOffset(-0.5));
    }

    public double peekMain() {
        return this.clientReceivedData.peek();
    }

    @Override
    protected MultiOutputLinkPort create() {
        return new MultiOutputLinkPort();
    }

    public void setSize(int size) {
        if (size > 4 || size <= 0) {
            return;
        }
        ((MultiOutputLinkPort)this.linkPort()).setSize(size);
        this.m_6596_();
    }

    public int size() {
        return ((MultiOutputLinkPort)this.linkPort()).size();
    }

    public void addChannel() {
        this.setSize(this.size() + 1);
    }

    public void removeChannel() {
        this.setSize(this.size() - 1);
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.clientReceivedData.tick();
    }

    public class Channels {
        public List<Plots> plots = new ArrayList<Plots>();
        public boolean nothingChanged = false;

        public void tick() {
            this.nothingChanged = OscilloscopeBlockEntity.this.isValueStatusDirty();
            if (this.nothingChanged) {
                return;
            }
            OscilloscopeBlockEntity.this.setValueStatueDirty();
            ConnectionStatus cs = OscilloscopeBlockEntity.this.readClientConnectionStatus();
            ValueStatus vs = OscilloscopeBlockEntity.this.readClientValueStatus();
            if (cs == null || vs == null) {
                return;
            }
            int validSize = Math.min(vs.inputValues.size(), cs.inputs.size());
            this.setSize(validSize);
            for (int i = 0; i < validSize; ++i) {
                this.plots.get(i).receive(vs.inputValues.get(i));
            }
        }

        public double peek() {
            return !this.plots.isEmpty() ? this.plots.get(0).peek() : 0.0;
        }

        private void setSize(int n) {
            if (this.plots.size() == n) {
                return;
            }
            if (this.plots.size() < n) {
                for (int i = this.plots.size(); i < n; ++i) {
                    this.plots.add(new Plots());
                }
            } else {
                this.plots = this.plots.subList(0, n);
            }
        }
    }

    public static class Plots {
        public static final int PLOT_SIZE = 32;
        Queue<Double> values = new ArrayDeque<Double>(33);
        private double latest = 0.0;

        public void receive(double value) {
            if (this.values.size() >= 32) {
                this.values.poll();
            }
            this.latest = value;
            this.values.offer(value);
        }

        public double peek() {
            return this.latest;
        }

        public void clear() {
            this.values.clear();
        }

        public List<Double> valuesCopy() {
            return List.copyOf(this.values);
        }

        public Stream<Double> stream() {
            return this.values.stream();
        }
    }
}

