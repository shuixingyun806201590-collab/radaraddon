/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.analog;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;

public class AsyncShifter
extends Temporal<AsyncShifterQueue> {
    private final int delay;
    private final int parallel;

    public AsyncShifter(int delay, int parallel) {
        super(ArrayUtils.flatten(ArrayUtils.createInputNames(parallel), List.of("clk")), ArrayUtils.createOutputNames(parallel), () -> new AsyncShifterQueue(delay, parallel));
        this.delay = delay;
        this.parallel = parallel;
    }

    public int clk() {
        return this.n() - 1;
    }

    public ComponentPortName __dat(int i) {
        ArrayUtils.AssertRange(i, this.n() - 1);
        return this.__in(i);
    }

    public ComponentPortName __clk() {
        return this.__in(this.clk());
    }

    @Override
    protected Pair<List<Double>, AsyncShifterQueue> transit(List<Double> input, AsyncShifterQueue state) {
        List<Double> inputs = input.subList(0, this.n() - 1);
        boolean clk = input.get(this.clk()) > 0.5;
        boolean lastClk = state.lastClk;
        state.lastClk = clk;
        if (clk && !lastClk) {
            state.shift(inputs);
            List<Double> out = state.values();
            return new Pair(out, (Object)state);
        }
        return new Pair(state.values(), (Object)state);
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("delay", SerializeUtils.INT.serialize(this.delay)).withCompound("parallel", SerializeUtils.INT.serialize(this.parallel)).build();
    }

    public static AsyncShifter deserialize(CompoundTag tag) {
        return new AsyncShifter(SerializeUtils.INT.deserializeOrElse(tag.m_128469_("delay"), 0), SerializeUtils.INT.deserializeOrElse(tag.m_128469_("parallel"), 1));
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.ASYNC_SHIFTER;
    }

    public static class AsyncShifterQueue {
        private final List<Queue<Double>> storage = new ArrayList<Queue<Double>>();
        private final int N;
        private final int M;
        private boolean lastClk;

        public AsyncShifterQueue(int delay, int parallel) {
            this.N = delay;
            this.M = parallel;
            for (int i = 0; i < this.M; ++i) {
                ArrayDeque<Double> dq = new ArrayDeque<Double>(this.N + 2);
                while (dq.size() <= this.N) {
                    dq.add(0.0);
                }
                this.storage.add(dq);
            }
        }

        public void shift(List<Double> values) {
            if (values.size() != this.M) {
                throw new IllegalArgumentException("Values size: " + values.size() + " must match the number of registers : " + this.M);
            }
            for (int i = 0; i < this.M; ++i) {
                Queue<Double> queue = this.storage.get(i);
                queue.poll();
                queue.add(values.get(i));
            }
        }

        public List<Double> values() {
            return this.storage.stream().map(q -> Optional.ofNullable((Double)q.peek()).orElse(0.0)).toList();
        }
    }
}

