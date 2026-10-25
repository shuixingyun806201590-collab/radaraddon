/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.analog;

import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import kotlin.Pair;

public class Fifo
extends Temporal<FifoQueue> {
    public Fifo(int n) {
        super(ArrayUtils.SINGLE_INPUT, ArrayUtils.createOutputNames(n), () -> new FifoQueue(n));
    }

    @Override
    protected Pair<List<Double>, FifoQueue> transit(List<Double> input, FifoQueue state) {
        double in = input.get(0);
        state.shift(in);
        List<Double> out = state.values();
        return new Pair(out, (Object)state);
    }

    public static class FifoQueue {
        private final int N;
        private final Queue<Double> queue;

        public FifoQueue(int size) {
            this.N = size;
            this.queue = new ArrayDeque<Double>(size);
            while (this.queue.size() < this.N) {
                this.queue.add(0.0);
            }
        }

        public void shift(double value) {
            if (this.queue.size() >= this.N) {
                this.queue.poll();
            }
            this.queue.add(value);
        }

        public List<Double> values() {
            return List.copyOf(this.queue);
        }
    }
}

