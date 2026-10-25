/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.ApiStatus$Internal
 */
package com.verr1.controlcraft.foundation.cimulink.core.components;

import java.util.List;
import java.util.stream.IntStream;
import org.jetbrains.annotations.ApiStatus;

public abstract class Component {
    private final List<Port> inputs;
    private final List<Port> outputs;

    public Component(int n, int m) {
        this.inputs = IntStream.range(0, n).mapToObj(name -> new Port()).toList();
        this.outputs = IntStream.range(0, m).mapToObj(name -> new Port()).toList();
    }

    public abstract List<Integer> propagateTo(int var1);

    public abstract void onInputChange(Integer ... var1);

    public abstract void onPositiveEdge();

    public List<Integer> changedOutput() {
        return IntStream.range(0, this.outputs.size()).filter(i -> this.outputs.get(i).dirty()).boxed().toList();
    }

    public List<Double> retrieveOutput() {
        return this.outputs.stream().mapToDouble(Port::retrieve).boxed().toList();
    }

    public List<Double> peekOutput() {
        return this.outputs.stream().mapToDouble(Port::peek).boxed().toList();
    }

    public double peekOutput(int index) {
        return this.outputs.get(index).peek();
    }

    public double peekInput(int index) {
        return this.inputs.get(index).peek();
    }

    public List<Integer> changedInput() {
        return IntStream.range(0, this.inputs.size()).filter(i -> this.inputs.get(i).dirty()).boxed().toList();
    }

    public boolean anyInputChanged() {
        return this.inputs.stream().anyMatch(Port::dirty);
    }

    public boolean outputChanged(int index) {
        return this.outputs.get(index).dirty();
    }

    public boolean inputChanged(int index) {
        return this.inputs.get(index).dirty();
    }

    public boolean anyOutputChanged() {
        return this.outputs.stream().anyMatch(Port::dirty);
    }

    protected List<Double> retrieveInput() {
        return this.inputs.stream().mapToDouble(Port::retrieve).boxed().toList();
    }

    public List<Double> peekInput() {
        return this.inputs.stream().mapToDouble(Port::peek).boxed().toList();
    }

    protected void updateOutput(List<Double> outputValues) {
        if (outputValues.size() != this.outputs.size()) {
            throw new IllegalArgumentException("update values size mismatch! expect: " + this.m() + " got: " + outputValues.size());
        }
        for (int i = 0; i < outputValues.size(); ++i) {
            this.updateOutput(i, outputValues.get(i));
        }
    }

    @ApiStatus.Internal
    public void updateOutput(int index, double value) {
        this.outputs.get(index).update(value);
    }

    public Component input(int index, double value) {
        this.inputs.get(index).update(value);
        return this;
    }

    public double output(int index) {
        return this.outputs.get(index).peek();
    }

    public double retrieveOutput(int index) {
        return this.outputs.get(index).retrieve();
    }

    public double retrieveInput(int index) {
        return this.inputs.get(index).retrieve();
    }

    public int n() {
        return this.inputs.size();
    }

    public int m() {
        return this.outputs.size();
    }

    public void reset() {
    }

    public static class Port {
        private double cachedValue;
        private boolean dirty;

        public double retrieve() {
            this.dirty = false;
            return this.cachedValue;
        }

        public void update(double value) {
            this.cachedValue = value;
            this.dirty = true;
        }

        public boolean dirty() {
            return this.dirty;
        }

        public double peek() {
            return this.cachedValue;
        }
    }
}

