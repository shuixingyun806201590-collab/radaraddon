/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.components.Component;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.PlaceHolder;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPort;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class Circuit
extends NamedComponent {
    List<Component> components;
    List<ComponentPort> wireId2outputComponentPort;
    List<List<ComponentPort>> wireId2inputComponentPorts;
    List<Integer> ordinal2wireId;
    List<List<Integer>> propagateMap;
    CircuitNbt circuitNbt;

    Circuit(List<String> inputNames, List<String> outputNames, int inputId, int outputId, List<Component> components, List<ComponentPort> wireId2outputComponentPort, List<List<ComponentPort>> wireId2inputComponentPorts, List<Integer> ordinal2wireId) {
        super(inputNames, outputNames);
        this.components = new ArrayList<Component>(components);
        this.components.set(inputId, new CircuitInputComponent(inputNames));
        this.components.set(outputId, new CircuitOutputComponent(outputNames));
        this.wireId2outputComponentPort = wireId2outputComponentPort;
        this.wireId2inputComponentPorts = wireId2inputComponentPorts;
        this.ordinal2wireId = ordinal2wireId;
        this.propagateMap = new ArrayList<List<Integer>>();
        this.computePropagateMap();
    }

    public CompoundTag serialize() {
        if (this.circuitNbt == null) {
            throw new RuntimeException("circuit is not built with nbt context!");
        }
        return this.circuitNbt.serialize();
    }

    public static Circuit deserialize(CompoundTag tag) {
        return CircuitNbt.deserialize(tag).buildCircuit();
    }

    public Circuit withBuildContext(CircuitNbt nbt) {
        this.circuitNbt = nbt;
        return this;
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.CIRCUIT;
    }

    public List<String> inputNamesValid() {
        return this.inputs().stream().filter(s -> !s.contains("@")).toList();
    }

    public List<Integer> inputsValid() {
        return this.inputNamesValid().stream().map(n -> this.namedInputs().get(n)).toList();
    }

    private void computePropagateMap() {
        for (int i = 0; i < this.n(); ++i) {
            this.input(i, 0.0);
            this.onInputChange(i);
            this.propagateMap.add(this.changedOutput());
            this.retrieveOutput();
        }
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return this.propagateMap.get(inputIndex);
    }

    @Override
    public void onInputChange(Integer ... indexes) {
        this.propagate();
    }

    private void propagate() {
        for (int wid : this.ordinal2wireId) {
            if (!this.needPropagate(wid)) continue;
            this.retrieveAndPropagate(wid);
        }
    }

    private boolean needPropagate(int wireId) {
        ComponentPort cp = this.wireId2outputComponentPort.get(wireId);
        return this.components.get(cp.componentId()).outputChanged(cp.portId());
    }

    private void retrieveAndPropagate(int wireId) {
        ComponentPort cpo = this.wireId2outputComponentPort.get(wireId);
        double value = this.components.get(cpo.componentId()).retrieveOutput(cpo.portId());
        Map<Integer, ArrayList<Integer>> affected = Circuit.split(this.wireId2inputComponentPorts.get(wireId));
        for (Integer cp : affected.keySet()) {
            List affectedPort = affected.get(cp);
            affectedPort.forEach(portId -> this.components.get(cp).input((int)portId, value));
            this.components.get(cp).onInputChange(affectedPort.toArray(new Integer[0]));
        }
    }

    private static Map<Integer, ArrayList<Integer>> split(List<ComponentPort> cps) {
        HashMap<Integer, ArrayList<Integer>> result = new HashMap<Integer, ArrayList<Integer>>();
        cps.forEach(cp -> result.computeIfAbsent(cp.componentId(), $ -> new ArrayList()).add(cp.portId()));
        return result;
    }

    @Override
    public void reset() {
        this.components.forEach(Component::reset);
        this.onPositiveEdge();
    }

    @Override
    public void onPositiveEdge() {
        this.components.forEach(Component::onPositiveEdge);
        this.propagate();
    }

    public void cycle() {
        this.onInputChange(0);
        this.onPositiveEdge();
    }

    private class CircuitInputComponent
    extends PlaceHolder {
        public CircuitInputComponent(List<String> inputs) {
            super(List.of(), inputs);
        }

        @Override
        public String name() {
            return Circuit.this.name();
        }

        @Override
        public boolean outputChanged(int index) {
            return Circuit.this.inputChanged(index);
        }

        @Override
        public boolean anyInputChanged() {
            return Circuit.this.anyInputChanged();
        }

        @Override
        public List<Integer> changedOutput() {
            return Circuit.this.changedInput();
        }

        @Override
        public List<Double> retrieveOutput() {
            return Circuit.this.retrieveInput();
        }

        @Override
        public double retrieveOutput(int index) {
            return Circuit.this.retrieveInput(index);
        }
    }

    private class CircuitOutputComponent
    extends PlaceHolder {
        public CircuitOutputComponent(List<String> outputs) {
            super(outputs, List.of());
        }

        @Override
        public String name() {
            return Circuit.this.name();
        }

        @Override
        public Component input(int index, double value) {
            Circuit.this.updateOutput(index, value);
            return this;
        }

        @Override
        public boolean anyOutputChanged() {
            return false;
        }
    }

    static class NamedOutput
    extends PlaceHolder {
        public NamedOutput(List<String> inputs) {
            super(inputs, List.of());
        }
    }

    static class NamedInput
    extends PlaceHolder {
        public NamedInput(List<String> outputs) {
            super(List.of(), outputs);
        }
    }
}

