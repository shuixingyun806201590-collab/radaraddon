/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components;

import com.verr1.controlcraft.foundation.cimulink.core.components.Component;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public abstract class NamedComponent
extends Component {
    private final Map<String, Integer> namedInputs;
    private final Map<String, Integer> namedOutputs;
    private String name = "unnamed";
    private final List<String> inputs;
    private final List<String> outputs;

    public NamedComponent(List<String> inputs, List<String> outputs) {
        super(inputs.size(), outputs.size());
        String name;
        int i;
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
        HashMap<String, Integer> namedInputs = new HashMap<String, Integer>();
        HashMap<String, Integer> namedOutputs = new HashMap<String, Integer>();
        for (i = 0; i < inputs.size(); ++i) {
            name = inputs.get(i);
            namedInputs.put(name, i);
        }
        for (i = 0; i < outputs.size(); ++i) {
            name = outputs.get(i);
            namedOutputs.put(name, i);
        }
        this.namedInputs = Collections.unmodifiableMap(namedInputs);
        this.namedOutputs = Collections.unmodifiableMap(namedOutputs);
        ArrayUtils.AssertDifferent(inputs);
        ArrayUtils.AssertDifferent(outputs);
        ArrayUtils.AssertDifferent(this.namedOutputs.keySet(), this.namedInputs.keySet());
    }

    public NamedComponent withName(String name) {
        ArrayUtils.checkName(name);
        this.name = name;
        return this;
    }

    public String in(int index) {
        ArrayUtils.AssertRange(index, this.n());
        return this.inputs().get(index);
    }

    public String out(int index) {
        ArrayUtils.AssertRange(index, this.m());
        return this.outputs().get(index);
    }

    public NamedComponent input(String name, double value) {
        ArrayUtils.AssertPresence(this.namedInputs.keySet(), name);
        this.input(this.namedInputs.get(name), value);
        return this;
    }

    public double output(String name) {
        ArrayUtils.AssertPresence(this.namedOutputs.keySet(), name);
        return this.output(this.namedOutputs.get(name));
    }

    public ComponentPortName __in(int index) {
        return new ComponentPortName(this.name(), this.in(index));
    }

    public ComponentPortName __out(int index) {
        return new ComponentPortName(this.name(), this.out(index));
    }

    public ComponentPortName __in(String index) {
        ArrayUtils.AssertPresence(this.namedInputs.keySet(), index);
        return new ComponentPortName(this.name(), index);
    }

    public ComponentPortName __out(String index) {
        ArrayUtils.AssertPresence(this.namedOutputs.keySet(), index);
        return new ComponentPortName(this.name(), index);
    }

    public String in() {
        return this.in(0);
    }

    public String out() {
        return this.out(0);
    }

    public String name() {
        return this.name;
    }

    public List<String> inputs() {
        return this.inputs;
    }

    public List<String> outputs() {
        return this.outputs;
    }

    public Map<String, Integer> namedInputs() {
        return this.namedInputs;
    }

    public boolean hasInput(String name) {
        return this.namedInputs.containsKey(name);
    }

    public boolean hasOutput(String name) {
        return this.namedOutputs.containsKey(name);
    }

    public Map<String, Integer> namedOutputs() {
        return this.namedOutputs;
    }

    public List<String> inputsExcludeSignals() {
        return this.inputs().stream().filter(s -> !s.contains("@")).toList();
    }

    public double retrieveOutput(String name) {
        ArrayUtils.AssertPresence(this.outputs, name);
        return super.retrieveOutput(this.namedOutputs.get(name));
    }

    public double peekOutput(String name) {
        ArrayUtils.AssertPresence(this.outputs, name);
        return super.peekOutput(this.namedOutputs.get(name));
    }

    public double retrieveInput(String name) {
        ArrayUtils.AssertPresence(this.inputs, name);
        return super.retrieveInput(this.namedInputs.get(name));
    }

    public double peekInput(String name) {
        ArrayUtils.AssertPresence(this.inputs, name);
        return super.peekInput(this.namedInputs.get(name));
    }

    public List<String> propagateTo(String name) {
        if (!this.namedInputs.containsKey(name)) {
            throw new IllegalArgumentException("Output name '" + name + "' does not exist in component '" + String.valueOf(this.outputs()) + "'");
        }
        return this.propagateTo(this.namedInputs.get(name)).stream().map(p -> this.outputs().get((int)p)).toList();
    }

    public void onInputChange(String ... changedInputs) {
        for (String name : changedInputs) {
            if (this.namedInputs.containsKey(name)) continue;
            throw new IllegalArgumentException("Input name '" + name + "' does not exist in component '" + String.valueOf(this.inputs()) + "'");
        }
        this.onInputChange(Arrays.stream(changedInputs).map(this.namedInputs::get).toList().toArray(new Integer[0]));
    }

    public List<String> changedOutputName() {
        return super.changedOutput().stream().map(this.outputs::get).toList();
    }

    public List<String> changedInputName() {
        return super.changedInput().stream().map(this.inputs::get).toList();
    }

    public int outputId(String name) {
        return this.namedOutputs.getOrDefault(name, -1);
    }

    public int in(String name) {
        ArrayUtils.AssertPresence(this.namedInputs.keySet(), name);
        return this.namedInputs.getOrDefault(name, -1);
    }

    public int out(String name) {
        ArrayUtils.AssertPresence(this.namedOutputs.keySet(), name);
        return this.namedOutputs.getOrDefault(name, -1);
    }

    public static NamedComponent combinational(Component raw) {
        return null;
    }

    public Factory<? extends NamedComponent> factory() {
        throw new UnsupportedOperationException("Factory method not implemented for " + this.getClass().getSimpleName());
    }

    public Summary summary() {
        return this.factory().summarize(this);
    }
}

